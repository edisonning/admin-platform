import { readdirSync } from 'node:fs'
import { expect, test as base, type APIResponse, type Page, type Request, type Response } from '@playwright/test'

export function setting(name: 'E2E_BASE_URL' | 'E2E_PASSWORD' | 'E2E_READER' | 'E2E_RUN_ID') {
  const value = process.env[name]
  if (!value) throw new Error(`Missing ${name}`)
  return value
}

export const users = '/api/v1/system/users'
export const login = '/api/v1/auth/login'
export const list = (pageNum = 1, pageSize = 20, username?: string, enabled?: boolean) => ({
  method: 'GET', path: users, query: { pageNum, pageSize, username, enabled },
})
export const bootstrap = [{ method: 'GET', path: '/api/v1/auth/me' }, { method: 'GET', path: '/api/v1/auth/menus' }, list()]

type Call = {
  method: string
  path: string
  query?: ReturnType<typeof list>['query']
  error?: 40101 | 40102 | 40301 | 40901
}

function object(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

// Never pass raw bodies, headers or request objects to the assertion reporter.
async function inspect(response: Response | APIResponse, call: Call) {
  const { path, method, error, query } = call
  const status = response.status()
  const traceId = response.headers()['x-trace-id']
  if (!traceId || !/^[a-f0-9]{32}$/.test(traceId)) throw new Error('Missing server trace')
  const body: unknown = await response.json().catch(() => null)
  const code = object(body) && typeof body.code === 'number' ? body.code : 'invalid'
  console.info(`${method} ${path} HTTP ${status} code=${code} traceId=${traceId}`)
  expect(status).toBe(error ? Math.floor(error / 100) : 200)
  expect(response.headers()['content-type']?.split(';')[0] === 'application/json').toBe(true)
  if (!object(body) || body.traceId !== traceId || body.code !== (error ?? 0)
    || typeof body.message !== 'string' || !body.message.trim()) throw new Error('Invalid API envelope')
  const data = body.data
  if (error) expect(data === null).toBe(true)
  else if (query) {
    expect(object(data) && data.pageNum === query.pageNum && data.pageSize === query.pageSize
      && Array.isArray(data.records) && typeof data.total === 'string').toBe(true)
  } else if (path === login) expect(object(data) && typeof data.token === 'string' && !!data.token).toBe(true)
  else if (path === users && method === 'POST') {
    if (typeof data !== 'string' || !/^\d+$/.test(data)) throw new Error('Invalid created user ID')
    return data
  } else if (method !== 'GET') expect(data === true).toBe(true)
  else if (path.endsWith('/menus') || path.endsWith('/role-options')) expect(Array.isArray(data)).toBe(true)
  else {
    if (!object(data) || typeof data.id !== 'string' || !/^\d+$/.test(data.id) || 'password' in data) {
      throw new Error('Invalid user response')
    }
    if (path.startsWith(users)) expect(path).toBe(`${users}/${data.id}`)
    return data.id
  }
}

export async function deniedEdit(page: Page, id: string) {
  const path = `${users}/${id}`
  const token = await page.evaluate(() => sessionStorage.getItem('session.token'))
  if (!token) throw new Error('Missing reader session')
  const url = new URL(path, setting('E2E_BASE_URL')).href
  const response = await page.request.put(url, {
    headers: { Authorization: `Bearer ${token}`, 'Idempotency-Key': crypto.randomUUID() },
    data: { nickname: '禁止越权修改' }, maxRedirects: 0,
  }).catch(() => { throw new Error('Reader PUT failed before receiving a response') })
  expect(response.url() === url).toBe(true)
  await inspect(response, { method: 'PUT', path, error: 40301 })
}

const assets = new Set(readdirSync('dist/assets').map(file => `/assets/${file}`))
const documents = new Set(['/system/user', '/system/user?history=1', '/login', '/login?redirect=/system/user'])

function expectedResource(request: Request, url: URL, fullChromium: boolean) {
  if (request.method() !== 'GET') return false
  const type = request.resourceType()
  if (type === 'document') return documents.has(url.pathname + url.search)
    || (fullChromium && url.pathname + url.search === '/system/user?bfcache=1')
  if (url.search) return false
  // Chrome for Testing reports the favicon declared in index.html as "other".
  if (fullChromium && type === 'other' && url.pathname === '/mark.svg') return true
  if (type === 'image') return url.pathname === '/mark.svg' || url.pathname === '/layers.svg'
  return assets.has(url.pathname) && ((type === 'script' && url.pathname.endsWith('.js'))
    || (type === 'stylesheet' && url.pathname.endsWith('.css')))
}

function observe(page: Page, origin: string, fullChromium: boolean) {
  const issues: string[] = []
  const pending = new Map<Request, Call>()
  const keys = new Set<string>()
  const diagnostics: string[] = []
  const expectedDiagnostics: string[] = []
  const ids = new Map<string, string>()
  let remaining: Call[] = []
  page.on('pageerror', () => issues.push('Uncaught page error'))
  page.on('crash', () => issues.push('Page crashed'))
  page.on('requestfailed', request => issues.push(`Failed ${request.resourceType()}`))
  page.on('websocket', () => issues.push('Unexpected WebSocket'))
  page.on('popup', () => issues.push('Unexpected popup'))
  page.on('console', message => {
    if (message.type() === 'warning') issues.push('Console warning')
    if (message.type() === 'error') diagnostics.push(`${message.location().url} ${message.text()}`)
  })
  page.on('request', request => {
    const url = new URL(request.url())
    if (url.origin !== origin) return issues.push('Off-origin request')
    if (expectedResource(request, url, fullChromium)) return
    const index = remaining.findIndex(call => call.method === request.method() && call.path === url.pathname)
    const call = index >= 0 ? remaining.splice(index, 1)[0] : undefined
    if (!call) return issues.push(`Unexpected ${request.method()} request`)
    const params = new URLSearchParams()
    for (const [key, value] of Object.entries(call.query ?? {})) {
      if (value !== undefined) params.set(key, String(value))
    }
    params.sort()
    url.searchParams.sort()
    if (url.searchParams.toString() !== params.toString()) issues.push(`Incorrect query: ${call.path}`)
    if (call.path.startsWith(users) && call.method !== 'GET') {
      const key = request.headers()['idempotency-key']
      if (!key || keys.has(key)) issues.push('Missing or reused Idempotency-Key')
      else keys.add(key)
    }
    pending.set(request, call)
  })
  page.on('response', response => {
    const request = response.request()
    const call = pending.get(request)
    if (!call) {
      if (response.status() !== 200) issues.push(`Unexpected ${request.resourceType()} HTTP ${response.status()}`)
      return
    }
    if (call.error) {
      expectedDiagnostics.push(`${response.url()} Failed to load resource: the server responded with a status of ${response.status()} (${response.statusText()})`)
    }
    void inspect(response, call).then(id => {
      if (id) ids.set(call.path, id)
    }).catch(() => issues.push(`Invalid ${call.method} ${call.path} HTTP ${response.status()} envelope or status`))
      .finally(() => pending.delete(request))
  })

  function check() {
    expect(issues).toEqual([])
    expect(remaining).toEqual([])
    expect(pending.size).toBe(0)
    // Compare exact Chromium resource diagnostics, without printing arbitrary console output.
    expect(diagnostics.length).toBe(expectedDiagnostics.length)
    expect(diagnostics.every((entry, index) => entry === expectedDiagnostics[index])).toBe(true)
  }
  async function run(label: string, calls: Call[], act: () => Promise<unknown>) {
    return base.step(label, async () => {
      check()
      remaining = [...calls]
      ids.clear()
      await act()
      await expect.poll(() => issues.length > 0 || (!remaining.length && !pending.size
        && diagnostics.length >= expectedDiagnostics.length)).toBe(true)
      check()
      return new Map(ids)
    })
  }
  return { page, run, check }
}

export type Session = ReturnType<typeof observe>
export const test = base.extend<{ openSession: () => Promise<Session> }>({
  openSession: async ({ browser, channel }, use) => {
    const origin = setting('E2E_BASE_URL')
    if (!/^http:\/\/127\.0\.0\.1:\d+$/.test(origin)) throw new Error('Expected isolated loopback origin')
    const sessions: Session[] = []
    try {
      await use(async () => {
        const session = observe(await browser.newPage(), origin, channel === 'chromium')
        sessions.push(session)
        await session.run('未登录访问受保护入口', [], async () => {
          await session.page.goto(`${origin}/system/user`)
          await expect(session.page.getByRole('button', { name: '登录', exact: true })).toBeVisible()
        })
        return session
      })
    } finally {
      await Promise.all(sessions.map(async session => {
        try {
          await session.page.waitForLoadState('networkidle')
        } finally {
          await session.page.close()
          session.check()
        }
      }))
    }
  },
})
