import { readdirSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { parse } from '@vue/compiler-sfc'

function fail(message) {
  console.error(message)
  process.exitCode = 1
}

// Include unreferenced scripts that ESLint's TypeScript and Vue globs would miss.
let found = false
for (const entry of readdirSync('src', { recursive: true, withFileTypes: true })) {
  if (entry.isDirectory()) continue
  const file = join(entry.parentPath, entry.name)
  if (!/\.(?:[cm]?[jt]sx?|vue)$/i.test(file)) continue
  if (!/\.(ts|vue)$/.test(file)) {
    fail(`${file}: unsupported source script, use .ts or .vue`)
    continue
  }
  found = true
  if (!file.endsWith('.vue')) continue
  const { descriptor, errors } = parse(readFileSync(file, 'utf8'), { filename: file })
  for (const error of errors) fail(`${file}: ${error}`)
  for (const block of [descriptor.script, descriptor.scriptSetup]) {
    if (block && (block.src || block.lang !== 'ts')) fail(`${file}: expected inline TypeScript`)
  }
}
if (!found) fail('No source files in src')
