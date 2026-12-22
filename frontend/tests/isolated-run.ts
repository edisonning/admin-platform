import { lstatSync, readFileSync, realpathSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { basename, dirname, join } from 'node:path'

// Playwright cleans its output before globalSetup. Only ever hand it a new, private directory.
export default function validateRun() {
  const { E2E_DIR, E2E_RUN_ID, E2E_PASSWORD, E2E_READER, E2E_BASE_URL } = process.env
  if (!E2E_DIR || !E2E_RUN_ID || !/^e2e-[a-f0-9]{16}$/.test(E2E_RUN_ID) || !E2E_PASSWORD
    || !E2E_BASE_URL || E2E_READER !== `${E2E_RUN_ID}-reader`
    || !/^http:\/\/127\.0\.0\.1:\d{4,5}$/.test(E2E_BASE_URL)
    || !basename(E2E_DIR).startsWith(`${E2E_RUN_ID}-`) || !lstatSync(E2E_DIR).isDirectory()
    || dirname(realpathSync(E2E_DIR)) !== realpathSync(tmpdir())
    || readFileSync(join(E2E_DIR, 'ready'), 'utf8') !== `${E2E_RUN_ID}\n${E2E_BASE_URL}`) {
    throw new Error('E2E requires a fresh isolated stack. Run bash scripts/verify-all.sh from the repository root.')
  }
}
