import { fileURLToPath } from 'node:url'
import vue from '@vitejs/plugin-vue'
import { loadEnv } from 'vite'
import { defineConfig } from 'vitest/config'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'DEV_PROXY_')
  const report = process.env.ADMIN_VITEST_XML
  return {
    plugins: [vue()],
    resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
    server: {
      host: '127.0.0.1',
      port: 5173,
      strictPort: true,
      proxy: mode === 'dev' ? { '/api/': { target: env.DEV_PROXY_TARGET } } : undefined,
    },
    test: {
      environment: 'jsdom',
      include: ['tests/**/*.test.ts'],
      allowOnly: false,
      outputFile: report ? { junit: report } : undefined,
      reporters: ['default', ...(report ? ['junit' as const] : []), {
        onTestRunEnd(modules) {
          for (const file of modules) {
            if (!file.children.allTests('skipped').next().done) {
              throw new Error(`Skipped tests are forbidden: ${file.relativeModuleId}`)
            }
          }
        },
      }],
    },
  }
})
