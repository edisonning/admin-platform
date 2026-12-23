import js from '@eslint/js'
import { defineConfig } from 'eslint/config'
import { createTypeScriptImportResolver } from 'eslint-import-resolver-typescript'
import boundaries from 'eslint-plugin-boundaries'
import { importX } from 'eslint-plugin-import-x'
import vue from 'eslint-plugin-vue'
import ts from 'typescript-eslint'
import vueParser from 'vue-eslint-parser'

const resolver = {
  project: './tsconfig.json',
  extensions: ['.ts', '.vue', '.d.ts', '.js', '.mjs', '.json'],
}
const file = (category, pattern, capture) => ({ category, pattern: `src/${pattern}`, capture, stopMatching: true })
// First match wins: private subtrees share their page's key, not their own directory.
const files = [
  file('main', 'main.ts'), file('app', 'App.vue'), file('style', 'style.css'),
  file('request', 'utils/request.ts'), file('generated', 'api/generated/openapi.d.ts'),
  file('security', 'api/generated/security.ts'),
  file('view', 'views/**/{components,hooks}/**', ['page']),
  file('view', 'views/**/*', ['page']),
  ...['layouts', 'router', 'components', 'stores', 'utils', 'api'].map(layer => file(layer, `${layer}/**`)),
]
const layer = (...categories) => ({ file: { categories } })
const allow = (from, ...to) => ({
  from: layer(from), allow: { to: layer(...to) },
})
const external = (...source) => ({ to: { origin: 'external' }, dependency: { source } })
const policies = [
  { allow: external('vue', 'pinia', 'element-plus', 'element-plus/**') },
  { from: layer('main', 'app', 'router', 'view', 'layouts'), allow: external('vue-router') },
  { from: layer('request'), allow: external('axios') },
  allow('main', 'app', 'style', 'router', 'stores', 'request'),
  allow('app', 'layouts', 'router', 'stores'),
  allow('layouts', 'layouts', 'components', 'stores', 'router', 'utils'),
  allow('router', 'router', 'stores', 'layouts', 'view', 'utils'),
  allow('view', 'stores', 'router', 'api', 'components', 'utils'),
  {
    from: layer('view'),
    allow: { to: { file: { categories: 'view', captured: { page: '{{ from.file.captured.page }}' } } } },
  },
  allow('components', 'components', 'utils'),
  allow('stores', 'stores', 'api', 'utils'),
  allow('api', 'api', 'request', 'generated', 'utils'),
  allow('utils', 'utils'),
  allow('request', 'security'),
  {
    from: layer('request'),
    allow: { to: layer('generated'), dependency: { kind: 'type' } },
  },
]

const clients = 'ky|ofetch|got|superagent|undici|node-fetch|cross-fetch|isomorphic-fetch|whatwg-fetch|wretch|redaxios|xhr|(?:node:)?https?2?'
const message = 'Use the contract client in src/utils/request.ts.'
function transportRules(request = false) {
  const pattern = `^(?:${request ? '' : 'axios|'}${clients})(?:[/?#]|$)`
  return {
    'no-restricted-imports': ['error', { patterns: [{ regex: pattern, message }] }],
    'no-restricted-syntax': ['error',
      { selector: `ImportExpression[source.value=/${pattern.replace('/', '\\/')}/]`, message },
      { selector: 'MemberExpression[object.type="MetaProperty"][property.name="glob"]', message: 'Use literal imports so dependencies can be checked.' },
      { selector: 'ImportExpression[source.type!="Literal"], TSImportEqualsDeclaration, Identifier[name="require"]', message: 'Use literal ES module imports.' },
      { selector: 'TSImportType', message: 'Use a top-level import type so import/no-cycle can check the dependency.' },
      { selector: 'Identifier[name=/^(fetch|XMLHttpRequest)$/], MemberExpression[property.value=/^(fetch|XMLHttpRequest)$/], Property[key.value=/^(fetch|XMLHttpRequest)$/]', message },
      { selector: 'MemberExpression[object.name=/^(window|globalThis|self)$/][computed=true][property.type!="Literal"]', message },
    ],
  }
}

export default defineConfig(
  { ignores: ['dist/**', 'coverage/**'] },
  { linterOptions: { noInlineConfig: true } },
  {
    files: ['**/*.{js,cjs,mjs}'],
    extends: [js.configs.recommended],
    rules: transportRules(),
    languageOptions: { globals: { process: 'readonly', console: 'readonly', URL: 'readonly', Buffer: 'readonly' } },
  },
  {
    files: ['**/*.{ts,vue}'],
    extends: [ts.configs.recommendedTypeChecked],
    languageOptions: {
      parserOptions: { parser: ts.parser, project: './tsconfig.json', tsconfigRootDir: import.meta.dirname, extraFileExtensions: ['.vue'] },
    },
    plugins: { import: importX },
    settings: {
      'import/resolver': { typescript: resolver },
      'import-x/resolver-next': [createTypeScriptImportResolver(resolver)],
      'import-x/extensions': ['.ts', '.vue'],
      'import-x/parsers': { '@typescript-eslint/parser': ['.ts'], 'vue-eslint-parser': ['.vue'] },
    },
    rules: {
      'import/no-cycle': ['error', { ignoreExternal: true, includeTypes: true }],
      '@typescript-eslint/no-unsafe-type-assertion': 'error',
      ...transportRules(),
    },
  },
  {
    files: ['**/*.vue'],
    extends: [vue.configs['flat/essential']],
    languageOptions: { parser: vueParser },
    // Vue applies HTML comment directives after ESLint's noInlineConfig check.
    // Keep lint errors and report disable markers instead of applying them.
    processor: {
      ...vue.processors.vue,
      postprocess(blocks) {
        return blocks.flat().flatMap(issue => {
          if (issue.ruleId !== 'vue/comment-directive') return [issue]
          if (!issue.messageId.startsWith('disable')) return []
          return [{ ...issue, column: Math.max(1, issue.column), message: 'Vue 模板不允许使用 eslint-disable 行内豁免。' }]
        })
      },
    },
    rules: {
      'vue/no-restricted-syntax': [
        ...transportRules()['no-restricted-syntax'],
        { selector: 'ImportExpression', message: 'Move dynamic imports to a TypeScript script block for dependency checks.' },
      ],
    },
  },
  {
    files: ['src/{views,components}/**/*.vue'],
    rules: {
      'vue/no-restricted-html-elements': ['error',
        { element: 'form', message: '业务表单使用 ElForm 和 ElFormItem。' },
        { element: 'input', message: '按输入类型使用 ElInput、ElInputNumber、ElCheckbox 等 Element Plus 控件。' },
        { element: 'textarea', message: '多行文本使用 ElInput type="textarea"。' },
        { element: 'select', message: '下拉选择使用 ElSelect 和 ElOption。' },
        { element: 'button', message: '业务按钮使用 ElButton。' },
        { element: 'table', message: '数据表格使用 ElTable 和 ElTableColumn。' },
        { element: 'dialog', message: '业务弹窗使用 ElDialog。' },
      ],
    },
  },
  {
    files: ['src/**/*.{ts,vue}'],
    plugins: { boundaries },
    settings: { 'boundaries/files': files },
    rules: {
      'import/no-unresolved': 'error',
      'import/no-self-import': 'error',
      'import/no-restricted-paths': ['error', {
        zones: [{ target: './src', from: './src/**/!(*.ts|*.vue|*.css)' }],
      }],
      'boundaries/no-unknown-files': 'error',
      'boundaries/no-unknown-dependencies': 'error',
      'boundaries/dependencies': ['error', { default: 'disallow', checkAllOrigins: true, checkInternals: true, policies }],
    },
  },
  { files: ['src/utils/request.ts'], rules: transportRules(true) },
)
