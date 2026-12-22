import { preview } from 'vite'
import { readFileSync } from 'node:fs'

const { E2E_API_PORT, E2E_WEB_PORT } = process.env
if (![E2E_API_PORT, E2E_WEB_PORT].every(port => /^\d{4,5}$/.test(port))) {
  throw new Error('Use the isolated runner, not a shared backend')
}
await preview({
  configFile: false,
  envDir: false,
  plugins: [{
    name: 'bfcache-document',
    configurePreviewServer(server) {
      // A no-store document that also loads no-store data is ineligible for BFCache.
      // Serve the same compiled shell with revalidation only for this navigation.
      server.middlewares.use((req, res, next) => {
        if (req.method !== 'GET' || req.url !== '/system/user?bfcache=1') return next()
        res.setHeader('Content-Type', 'text/html; charset=utf-8')
        res.setHeader('Cache-Control', 'private, no-cache')
        res.end(readFileSync('dist/index.html'))
      })
    },
  }],
  preview: {
    host: '127.0.0.1',
    port: Number(E2E_WEB_PORT),
    strictPort: true,
    headers: { 'Cache-Control': 'no-store' },
    proxy: { '/api/': `http://127.0.0.1:${E2E_API_PORT}` },
  },
})
