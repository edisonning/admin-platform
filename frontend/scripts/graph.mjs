import { readdirSync, readFileSync } from 'node:fs'
import { join, relative, resolve } from 'node:path'
import { parse } from '@vue/compiler-sfc'
import { createTypeScriptImportResolver } from 'eslint-import-resolver-typescript'
import ts from 'typescript'

const resolver = createTypeScriptImportResolver({
  project: './tsconfig.json',
  extensions: ['.ts', '.vue', '.d.ts', '.js', '.mjs', '.json'],
})
const graph = new Map()

function fail(message) {
  console.error(message)
  process.exitCode = 1
}

function scripts(file) {
  const text = readFileSync(file, 'utf8')
  if (!file.endsWith('.vue')) return [text]
  const { descriptor, errors } = parse(text, { filename: file })
  for (const error of errors) fail(`${file}: ${error}`)
  const blocks = [descriptor.script, descriptor.scriptSetup].filter(Boolean)
  for (const block of blocks) {
    if (block.src || block.lang !== 'ts') fail(`${file}: expected inline TypeScript`)
  }
  return blocks.map(block => block.content)
}

function addEdge(file, specifier) {
  if (!specifier || !ts.isStringLiteralLike(specifier)) {
    fail(`${file}: unresolved non-literal import`)
    return
  }
  const result = resolver.resolve(specifier.text, resolve(file))
  if (!result.found) fail(`${file}: unresolved import ${specifier.text}`)
  if (!result.path) return
  const target = relative(process.cwd(), result.path)
  if (graph.has(target)) graph.get(file).add(target)
  else if (target.startsWith('src/') && !target.endsWith('.css')) {
    fail(`${file}: unsupported local import ${specifier.text}`)
  }
}

function collect(file, text) {
  const source = ts.createSourceFile(file, text, ts.ScriptTarget.Latest, true, ts.ScriptKind.TS)
  function visit(node) {
    if (ts.isImportDeclaration(node) || (ts.isExportDeclaration(node) && node.moduleSpecifier)) {
      addEdge(file, node.moduleSpecifier)
    } else if (ts.isCallExpression(node) && (node.expression.kind === ts.SyntaxKind.ImportKeyword ||
      (ts.isIdentifier(node.expression) && node.expression.text === 'require'))) {
      addEdge(file, node.arguments[0])
    } else if (ts.isImportTypeNode(node)) {
      addEdge(file, node.argument.literal)
    } else if (ts.isExternalModuleReference(node)) {
      addEdge(file, node.expression)
    }
    ts.forEachChild(node, visit)
  }
  visit(source)
}

// Walk the whole source tree: an unsupported orphan has no import edge to inspect.
for (const entry of readdirSync('src', { recursive: true, withFileTypes: true })) {
  if (entry.isDirectory()) continue
  const file = join(entry.parentPath, entry.name)
  if (/\.(ts|vue)$/.test(file)) graph.set(file, new Set())
  else if (/\.(?:[cm]?[jt]sx?|vue)$/i.test(file)) {
    fail(`${file}: unsupported source script, use .ts or .vue`)
  }
}
for (const file of graph.keys()) {
  for (const script of scripts(file)) collect(file, script)
}

const done = new Set()
const active = new Set()
function check(file) {
  if (done.has(file)) return
  if (active.has(file)) {
    const stack = [...active]
    fail(`cycle: ${[...stack.slice(stack.indexOf(file)), file].join(' -> ')}`)
    return
  }
  active.add(file)
  for (const target of graph.get(file)) check(target)
  active.delete(file)
  done.add(file)
}
for (const file of graph.keys()) check(file)
if (!graph.size) fail('No source files in src')
