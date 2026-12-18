// NFR-PER-02: the JavaScript a phone loads for the mobile pages (/m/*) must stay under 250 KB gzip.
// Counts the entry chunk and the chunks of every src/routes/m/ route, with everything they import statically.
// Lazy imports (the iOS QR decoder) are left out: they load only when needed. Run after `vite build`.
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { gzipSync } from 'node:zlib'

const LIMIT = 250 * 1024
const dist = process.argv[2] ?? 'dist'
const manifest = JSON.parse(readFileSync(join(dist, '.vite/manifest.json'), 'utf8'))

const roots = Object.entries(manifest)
  .filter(([key, chunk]) => chunk.isEntry || /^src\/routes\/m[./]/.test(key))
  .map(([key]) => key)
if (!roots.some((key) => key.startsWith('src/routes/m'))) {
  console.error('No chunks for src/routes/m found in the manifest; has the routes folder moved?')
  process.exit(1)
}

const files = new Set()
const visit = (key) => {
  const chunk = manifest[key]
  if (!chunk || files.has(chunk.file)) return
  files.add(chunk.file)
  for (const imported of chunk.imports ?? []) visit(imported)
}
roots.forEach(visit)

const sizes = [...files]
  .filter((file) => file.endsWith('.js'))
  .map((file) => ({ file, gzip: gzipSync(readFileSync(join(dist, file))).length }))
  .sort((a, b) => b.gzip - a.gzip)
const total = sizes.reduce((sum, s) => sum + s.gzip, 0)
const kb = (bytes) => `${(bytes / 1024).toFixed(1)} KB`

for (const s of sizes.slice(0, 8)) console.log(`${kb(s.gzip).padStart(9)}  ${s.file}`)
console.log(`Mobile pages: ${kb(total)} gzip in ${sizes.length} files (limit ${kb(LIMIT)})`)
if (total > LIMIT) {
  console.error('Over the NFR-PER-02 limit.')
  process.exit(1)
}
