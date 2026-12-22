import { createHash } from 'node:crypto'
import { readFileSync, writeFileSync } from 'node:fs'
import elementPlus from 'element-plus/package.json' with { type: 'json' }

// Element Plus 2.14.10 passes Vue interfaces to Record-constrained generics.
// Map only the declared keys; never add a global string index to Vue's types.
if (elementPlus.version !== '2.14.10') {
  throw new Error('Recheck the Element Plus declaration fix against the installed version')
}
const sources = {
  'select/src/select.vue.d.ts': '5409ad463f47367e484b53101b0d49f5d8a8b283f57b5cf0ee63bf436e8cf131',
  'select-v2/src/select.vue.d.ts': '0a4ee1cac01f2aa8c0438243bb37ddf7a8f92a5b6e8b79588fbc9209edb3b30f',
  'table/src/table-header/index.d.ts': '3f5ab7cc87a72f3a63d5a3fb801ac3469186726e23bf6762dde08e5184a5e561',
}
const original = '_$vue.GlobalComponents, _$vue.GlobalDirectives,'
const mapped = 'Pick<_$vue.GlobalComponents, keyof _$vue.GlobalComponents>, Pick<_$vue.GlobalDirectives, keyof _$vue.GlobalDirectives>,'
const updates = new Map()
for (const [name, hash] of Object.entries(sources)) {
  const file = new URL(`../node_modules/element-plus/es/components/${name}`, import.meta.url)
  const installed = readFileSync(file, 'utf8')
  const source = installed.replaceAll(mapped, original)
  if (createHash('sha256').update(source).digest('hex') !== hash) {
    throw new Error(`Unexpected Element Plus declaration: ${name}`)
  }
  const fixed = source.replaceAll(original, mapped)
  if (installed !== fixed) updates.set(file, fixed)
}
for (const [file, fixed] of updates) writeFileSync(file, fixed)
