import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { cpSync, mkdirSync, mkdtempSync, readFileSync, realpathSync, rmSync, symlinkSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { dirname, join, relative } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = fileURLToPath(new URL('../../', import.meta.url))
const sandbox = realpathSync(mkdtempSync(join(tmpdir(), 'admin-gates-')))
const cwd = join(sandbox, 'frontend')
const put = (path, source) => {
  mkdirSync(dirname(join(cwd, path)), { recursive: true })
  writeFileSync(join(cwd, path), source)
}
const read = path => readFileSync(join(cwd, path), 'utf8')

function run(command, args, expectedExit = 1) {
  const result = spawnSync(command, args, { cwd, encoding: 'utf8', timeout: 120_000,
    env: { ...process.env, NO_COLOR: '1' } })
  if (result.error) throw result.error
  const output = result.stdout + result.stderr
  assert.equal(result.status, expectedExit, `${command} ${args.join(' ')}\n${output.slice(-3500)}`)
  return result.stdout
}

function skippedUnitCase() {
  const path = 'tests/skip-probe.test.ts'
  put(path, `import { expect, it } from 'vitest'
it('runs', () => expect(1).toBe(1))
it.skip('skipped sentinel', () => expect(1).toBe(2))`)
  const result = spawnSync('npm', ['run', 'test:unit', '--', path], { cwd, encoding: 'utf8', timeout: 30000 })
  assert.equal(result.status, 1, result.stdout + result.stderr)
  assert.match(result.stdout + result.stderr, /Skipped tests are forbidden: tests\/skip-probe\.test\.ts/)
  rmSync(join(cwd, path))
  console.log('✓ Vitest: a passing test cannot hide a skipped case')
}

function typeCases() {
  const cases = [
    ["request('/api/v1/absent', 'get', {})", '2345'],
    ["request('/api/v1/health', 'post')", '2345'],
    ["request('/api/v1/system/users/{id}', 'get')", '2554'],
    ["request('/api/v1/system/users/{id}', 'get', { path: { id: 123 } })", '2322'],
    ["request('/api/v1/system/users', 'get', { query: { pageNum: 1, typo: 1 } })", '2322|2353'],
    ["request('/api/v1/auth/login', 'post', { body: { username: 'test' } })", '2741|2322'],
    ["request('/api/v1/system/users', 'post', { body: { username: 'u', nickname: 'n', password: 'p', roleIds: [1] } })", '2322'],
    ["request('/api/v1/system/users/{id}', 'delete', { path: { id: '1' }, header: { Authorization: 'custom' } })", '2322|2353|2559'],
    ["export const result: Promise<number> = request('/api/v1/system/users', 'get').then(page => page.total)", '2322'],
    ["request<number>('/api/v1/health', 'get')", '2558|2344'],
    ['export function implicit(value) { return value }', '7006'],
  ]
  put('tests/bad-contract.ts', `import { request } from '@/utils/request'\n${cases.map(([line]) => line).join('\n')}\n`)
  put('src/components/BadTemplate.vue', `<script setup lang="ts">const item = { id: '1' }</script>\n<template>{{ item.absent }}</template>`)
  const valid = [
    "import { userApi } from '@/api/system/user'",
    "import { authApi } from '@/api/auth'",
    'const query = { pageNum: 1, enabled: false }',
    "const login = { username: 'u', password: 'fixture' }",
    "const edit = { nickname: 'name', roleIds: ['1'] }",
    "const status = { enabled: false }",
    'const extra = { typo: true }',
    'const badQuery = { ...query, ...extra }',
    'const badEdit = { ...edit, ...extra }',
    'declare const validUnion: { pageNum: number } | { enabled: boolean }',
    'declare const badUnion: { pageNum: number } | { pageNum: number; typo: boolean }',
    'userApi.list({})',
    'userApi.list(query)',
    'userApi.list(validUnion)',
    'authApi.login(login)',
    'userApi.create({ ...login, ...edit })',
    "userApi.update('1', { nickname: 'n' })",
    "userApi.update('1', { ...edit, roleIds: [] })",
    "userApi.status('1', status)",
    // Structural typing accepts extra fields from variables and spreads. HTTP tests verify filtering.
    'userApi.list(badQuery)',
    'userApi.list(badUnion)',
    'userApi.list({ ...extra, ...query })',
    'authApi.login({ ...login, ...extra })',
    'userApi.create({ ...login, ...badEdit })',
    "userApi.update('1', badEdit)",
    "userApi.status('1', { ...extra, ...status })",
  ]
  const invalid = [
    'userApi.list({ pageNum: 1, typo: true })',
    "userApi.list({ pageNum: '1' })",
    "authApi.login({ username: 'u' })",
    'authApi.login({ ...login, typo: true })',
    'userApi.create(login)',
    'userApi.create({ ...login, ...edit, roleIds: [1] })',
    "userApi.update('1', { nickname: false })",
    "userApi.status('1', { enabled: 1 })",
  ]
  put('tests/api-wrappers.ts', [...valid, ...invalid].join('\n'))
  const output = run('vue-tsc', ['--noEmit', '--pretty', 'false'], 2)
  assert.match(output, /BadTemplate\.vue\(2,\d+\): error TS2339:.*absent/)
  cases.forEach(([, codes], i) => assert.match(output, new RegExp(`bad-contract\\.ts\\(${i + 2},\\d+\\): error TS(${codes}):`)))
  const diagnostics = [...output.matchAll(/api-wrappers\.ts\((\d+),\d+\): error TS(\d+):/g)]
  const lines = diagnostics.map(match => Number(match[1]))
  assert.ok(lines.every(line => line > valid.length), `Valid API call rejected:\n${output}`)
  const missing = invalid.filter((_, i) => !diagnostics.some(([, line, code]) =>
    Number(line) === valid.length + i + 1 && ['2322', '2345', '2353'].includes(code)))
  assert.deepEqual(missing, [], 'API wrappers must reject invalid types, missing fields and unknown literal keys')
  console.log(`✓ vue-tsc: template + ${cases.length} strict contract/type cases + ${invalid.length} API wrapper cases`)
}

function lintCases() {
  const expected = []
  function fixture(path, cases, vue = false) {
    const lines = cases.map(([line, rule], i) => {
      if (rule) expected.push({ path, line: i + (vue ? 2 : 1), rule })
      return line
    })
    if (vue) {
      lines.unshift('<script setup lang="ts">')
      lines.push('</script><template><div /></template>')
    }
    put(`src/${path}`, lines.join('\n') + '\n')
  }
  const unsafe = [
    ['const explicit: any = 1', '@typescript-eslint/no-explicit-any'],
    ["const value = JSON.parse('1')", '@typescript-eslint/no-unsafe-assignment'],
    ['Math.abs(value)', '@typescript-eslint/no-unsafe-argument'],
    ['value.read', '@typescript-eslint/no-unsafe-member-access'],
    ['value()', '@typescript-eslint/no-unsafe-call'],
    ['function leak() { return value }', '@typescript-eslint/no-unsafe-return'],
    ['function cast(input: unknown) { return input as number }', '@typescript-eslint/no-unsafe-type-assertion'],
    ['// @ts-ignore', '@typescript-eslint/ban-ts-comment'],
    ['void explicit'],
    ['// @ts-expect-error', '@typescript-eslint/ban-ts-comment'],
    ['void explicit'],
  ]
  fixture('utils/unsafe.ts', unsafe)
  fixture('components/UnsafePanel.vue', unsafe, true)
  fixture('utils/escape.ts', [
    ['// @ts-nocheck', '@typescript-eslint/ban-ts-comment'],
    ['/* eslint-disable */', null],
    ["import 'axios'", 'no-restricted-imports'],
    ["import 'axios/lib/axios.js'", 'no-restricted-imports'],
    ["export * from 'axios'", 'no-restricted-imports'],
    ["void import('axios')", 'no-restricted-syntax'],
    ["require('axios')", 'no-restricted-syntax'],
    ["fetch('/')", 'no-restricted-syntax'],
    ["window.fetch('/')", 'no-restricted-syntax'],
    ["globalThis['fetch']('/')", 'no-restricted-syntax'],
    ['new XMLHttpRequest()', 'no-restricted-syntax'],
    ["import 'ky'", 'no-restricted-imports'],
  ])
  const boundary = 'boundaries/dependencies'
  fixture('stores/reverse.ts', [["import '@/router'", boundary], ["import '../router'", boundary]])
  fixture('api/reverse.ts', [["import '@/stores/session'", boundary]])
  fixture('components/PrivatePanel.vue', [["import '@/views/system/user/index.vue'", boundary]], true)
  put('src/components/LazyPanel.vue', `<template>
  <ElButton @click="import('@/views/login/index.vue')">Load</ElButton>
  <div :title="String(import('../views/system/user/index.vue'))" />
</template>`)
  for (const line of [2, 3]) {
    expected.push({ path: 'components/LazyPanel.vue', line, rule: 'vue/no-restricted-syntax' })
  }
  put('src/views/system/user/LocalLoader.vue', `<script setup lang="ts">
import { ElButton } from 'element-plus/es/components/button/index'
const load = () => import('./components/LocalWidget.vue')
</script>
<template><section><ElButton @click="load">Load</ElButton></section></template>`)
  const controls = [
    ['<form></form>', 'ElForm'],
    ['<input type="text">', 'ElInput'],
    ['<textarea></textarea>', 'ElInput'],
    ['<select></select>', 'ElSelect'],
    ['<button>Save</button>', 'ElButton'],
    ['<table></table>', 'ElTable'],
    ['<dialog></dialog>', 'ElDialog'],
  ]
  const panels = ['views/login/LoginPanel.vue', 'views/system/user/components/EditPanel.vue', 'components/SharedPanel.vue']
  for (const path of panels) {
    put(`src/${path}`, ['<template><section>', ...controls.map(([tag]) => tag), '</section></template>'].join('\n'))
  }
  put('src/layouts/SidebarToggle.vue', '<template><nav><button>Toggle</button></nav></template>')
  put('src/views/login/SuppressedPanel.vue', `<template>
  <!-- eslint-disable vue/no-restricted-html-elements -->
  <input>
  <!-- eslint-disable-next-line -->
  <button @click="import('@/views/login/index.vue')">Load</button>
  <select></select> <!-- eslint-disable-line -->
</template>`)
  for (const line of [3, 5, 6]) {
    expected.push({ path: 'views/login/SuppressedPanel.vue', line, rule: 'vue/no-restricted-html-elements' })
  }
  expected.push({ path: 'views/login/SuppressedPanel.vue', line: 5, rule: 'vue/no-restricted-syntax' })
  put('src/views/system/user/hooks/private.ts', 'export const secret = true')
  put('src/views/system/user/components/LocalWidget.vue', '<template><div /></template>')
  fixture('views/other/OtherView.vue', [
    ["import '@/views/system/user/hooks/private'", boundary],
    ["import '../system/user/components/LocalWidget.vue'", boundary],
  ], true)
  fixture('utils/a.ts', [["import { b } from './b'", 'import/no-cycle'], ['export const a = () => b()']])
  fixture('utils/b.ts', [["import { a } from '@/utils/a'"], ['export const b = () => a()']])
  fixture('components/LoopPanel.vue', [["void import('@/components/barrel')", 'import/no-cycle']], true)
  fixture('components/barrel.ts', [["export { default as Panel } from './LoopPanel.vue'", 'import/no-cycle']])
  fixture('components/missing.ts', [["import './not-here.vue'", 'import/no-unresolved']])
  put('src/utils/example.json', '{}')
  fixture('utils/asset.ts', [["void import('./example.json')", 'import/no-restricted-paths']])
  fixture('utils/self.ts', [["import './self'", 'import/no-self-import']])
  fixture('utils/inline.ts', [["export type T = import('./left').Left", 'no-restricted-syntax']])
  fixture('utils/left.ts', [["import type { Right } from './right'", 'import/no-cycle'], ['export type Left = { right: Right }']])
  fixture('utils/right.ts', [["import type { Left } from './left'", 'import/no-cycle'], ['export type Right = { left: Left }']])
  put('scripts/direct.mjs', "import 'axios'\n")
  expected.push({ path: '../scripts/direct.mjs', line: 1, rule: 'no-restricted-imports' })
  const reports = JSON.parse(run('eslint', ['src', 'scripts/direct.mjs', '--format', 'json', '--max-warnings', '0']))
  const messages = new Map(reports.map(report => [relative(join(cwd, 'src'), report.filePath), report.messages]))
  assert.deepEqual(messages.get('views/system/user/LocalLoader.vue'), [], 'Same-page script import must remain legal')
  for (const [file, issues] of messages) assert.ok(!issues.some(issue => issue.fatal), `Parse failure: ${file}`)
  for (const { path, line, rule } of expected) {
    const issues = messages.get(path) ?? []
    assert.ok(issues.some(issue => issue.line === line && issue.ruleId === rule && issue.severity === 2),
      `${path}:${line} missing ${rule}: ${JSON.stringify(issues.filter(issue => issue.line === line))}`)
  }
  assert.deepEqual(messages.get('layouts/SidebarToggle.vue'), [], 'Layout navigation must remain legal')
  const directives = messages.get('views/login/SuppressedPanel.vue').filter(issue => issue.ruleId === 'vue/comment-directive')
  assert.equal(directives.length, 3, 'Reject block, next-line and same-line Vue template exemptions')
  for (const path of panels) {
    const issues = messages.get(path)
    assert.equal(issues?.length, controls.length, `${path}: expected one error per native control`)
    controls.forEach(([, replacement], i) => {
      const issue = issues[i]
      assert.equal(issue.line, i + 2, path)
      assert.equal(issue.severity, 2, path)
      assert.equal(issue.ruleId, 'vue/no-restricted-html-elements', path)
      assert.ok(issue.message.includes(replacement), `${path}:${issue.line} should suggest ${replacement}`)
    })
  }
  console.log(`✓ Vue: ${controls.length} native controls rejected in ${panels.length} scopes; Element Plus and layout allowed`)
  assert.ok(messages.get('utils/escape.ts').some(issue => issue.line === 2 && /noInlineConfig/.test(issue.message)))
  console.log(`✓ ESLint: ${expected.length} typed, transport, layer and cycle cases + inline config ban`)
}

function unsupportedSourceCases() {
  const files = ['orphan.mts', 'orphan.cts', 'orphan.tsx', 'orphan.js', 'orphan.jsx', 'orphan.mjs', 'orphan.cjs']
  for (const file of files) put(`src/utils/nested/${file}`, "import 'axios'\n")
  put('src/components/PlainScript.vue', '<script>export default {}</script>')
  put('src/components/ExternalScript.vue', '<script lang="ts" src="./other.ts"></script>')
  const result = spawnSync(process.execPath, ['scripts/check-sources.mjs'], { cwd, encoding: 'utf8', timeout: 30000 })
  assert.equal(result.status, 1, result.stderr)
  for (const name of ['PlainScript', 'ExternalScript']) {
    assert.ok(result.stderr.includes(`${name}.vue: expected inline TypeScript`), result.stderr)
  }
  for (const file of files) {
    assert.ok(result.stderr.includes(`src/utils/nested/${file}: unsupported source script`), result.stderr)
  }
  console.log(`✓ Source inventory: ${files.length} unsupported script extensions, including unreferenced files`)
}

function knipCases() {
  put('src/utils/orphan.ts', 'export const orphan = 1')
  put('src/api/health.ts', read('src/api/health.ts') + "\nimport 'lodash-es'\nexport const unusedProbe = true\n")
  const pkg = JSON.parse(read('package.json'))
  pkg.dependencies.picomatch = '4.0.0'
  put('package.json', JSON.stringify(pkg))
  const report = JSON.parse(run('knip', ['--reporter', 'json']))
  assert.ok(report.issues.some(issue => issue.file === 'src/utils/orphan.ts' && issue.files?.length), 'Knip missed orphan.ts')
  for (const [group, name] of [['exports', 'unusedProbe'], ['dependencies', 'picomatch'], ['unlisted', 'lodash-es']]) {
    assert.ok(report.issues.some(issue => issue[group]?.some(item => item.name === name)), `Knip missed ${name}`)
  }
  console.log('✓ Knip: unused file, export, dependency and undeclared import')
}

function contractCases() {
  const spec = JSON.parse(read('../contracts/openapi.json'))
  spec.paths['/api/v1/health'].get.security = [{ bearerAuth: [] }]
  put('../contracts/openapi.json', JSON.stringify(spec))
  const changed = spawnSync(process.execPath, ['scripts/contract.mjs', 'check'], { cwd, encoding: 'utf8' })
  assert.equal(changed.status, 1, 'Changing only operation security must invalidate the snapshot')
  assert.match(changed.stderr, /OpenAPI drift: security.ts/)
  cpSync(join(root, '../contracts/openapi.json'), join(sandbox, 'contracts/openapi.json'))
  const path = 'src/api/generated/openapi.d.ts'
  put(path, read(path) + '\n// drift')
  for (const expected of ['OpenAPI drift', 'Missing openapi.d.ts']) {
    const result = spawnSync(process.execPath, ['scripts/contract.mjs', 'check'], { cwd, encoding: 'utf8', timeout: 30000 })
    assert.equal(result.status, 1)
    assert.ok(result.stderr.includes(expected), result.stderr)
    if (expected === 'OpenAPI drift') {
      assert.ok(read(path).endsWith('// drift'))
      rmSync(join(cwd, path))
    }
  }
  console.log('✓ OpenAPI: security change, missing and modified snapshot, no overwrite')
}

try {
  cpSync(root, cwd, { recursive: true, filter: path => !['node_modules', 'dist', 'coverage'].includes(relative(root, path)) && !path.endsWith('.local') })
  cpSync(join(root, '../contracts/openapi.json'), join(sandbox, 'contracts/openapi.json'))
  symlinkSync(join(root, 'node_modules'), join(cwd, 'node_modules'), 'junction')
  run('npm', ['run', 'verify'], 0)
  console.log('✓ Unmodified isolated copy passes verify')
  for (const check of [skippedUnitCase, contractCases, knipCases, unsupportedSourceCases, typeCases, lintCases]) {
    check()
    rmSync(join(cwd, 'src'), { recursive: true })
    cpSync(join(root, 'src'), join(cwd, 'src'), { recursive: true })
    cpSync(join(root, 'package.json'), join(cwd, 'package.json'))
  }
} finally {
  rmSync(sandbox, { recursive: true, force: true })
}
