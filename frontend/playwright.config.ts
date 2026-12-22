import { randomUUID } from 'node:crypto'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { defineConfig } from '@playwright/test'
import validateRun from './tests/isolated-run'

// Knip loads this module without a running stack. Playwright also checks before executing tests.
if (process.env.E2E_DIR) validateRun()

export default defineConfig({
  testDir: './e2e',
  globalSetup: './tests/isolated-run.ts',
  outputDir: join(process.env.E2E_DIR ?? tmpdir(), `results-${randomUUID()}`),
  reporter: process.env.E2E_DIR
    ? [['list'], ['junit', { outputFile: join(process.env.E2E_DIR, 'playwright.xml') }]]
    : 'list',
  workers: 1,
  retries: 0,
  forbidOnly: true,
  timeout: 60_000,
  use: {
    baseURL: process.env.E2E_BASE_URL,
    browserName: 'chromium',
    locale: 'zh-CN',
    trace: 'off',
    screenshot: 'off',
    video: 'off',
    actionTimeout: 8_000,
  },
})
