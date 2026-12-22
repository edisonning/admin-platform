import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { authApi } from '@/api/auth'
import { userApi, type UserQuery } from '@/api/system/user'
import { configureRequest, request } from '@/utils/request'

const pending: Transport[] = []

class Transport {
  headers = new Headers()
  url = ''
  method = ''
  body: unknown
  status = 0
  timeout = 0
  ontimeout: (() => void) | null = null
  responseText = ''
  onloadend: (() => void) | null = null
  onerror: (() => void) | null = null

  open(method: string, url: string) {
    this.method = method
    this.url = url
  }

  setRequestHeader(name: string, value: string) {
    this.headers.set(name, value)
  }

  send(body: unknown) {
    this.body = body
    pending.push(this)
  }

  respond(status: number, data: unknown, code = 0, message = '操作成功') {
    this.status = status
    this.responseText = JSON.stringify({ data, code, message, traceId: 'trace-42' })
    this.onloadend?.()
  }
}

function nextRequest() {
  const transport = pending.shift()
  if (!transport) throw new Error('未发送 HTTP 请求')
  return transport
}

let token: string | null
const notify = vi.fn<(message: string) => void>()
const onUnauthorized = vi.fn(() => { token = null })

beforeEach(() => {
  vi.stubGlobal('XMLHttpRequest', Transport)
  token = 'current'
  configureRequest({ getToken: () => token, notify, onUnauthorized })
})

afterEach(() => {
  vi.unstubAllGlobals()
  vi.clearAllMocks()
  expect(pending.splice(0)).toHaveLength(0)
})

it('登录和健康检查不携带旧令牌，按操作解包响应', async () => {
  const login = authApi.login({ username: 'user', password: 'test' })
  const transport = nextRequest()
  expect(transport.url).toBe('/api/v1/auth/login')
  expect(transport.headers.has('Authorization')).toBe(false)
  const session = { token: 'new', expiresIn: '28800' }
  transport.respond(200, session)
  expect(await login).toEqual(session)

  const health = request('/api/v1/health', 'get')
  const probe = nextRequest()
  expect(probe.headers.has('Authorization')).toBe(false)
  probe.respond(200, { status: 'UP' })
  expect((await health).status).toBe('UP')
})

it('编码路径，传递幂等键和 JSON，只有受保护请求携带令牌', async () => {
  const result = request('/api/v1/system/users/{id}/status', 'patch', {
    path: { id: 'a/b?#' }, header: { 'Idempotency-Key': 'once' }, body: { enabled: false },
  })
  const transport = nextRequest()
  expect(transport.method).toBe('PATCH')
  expect(transport.url).toBe('/api/v1/system/users/a%2Fb%3F%23/status')
  expect(transport.headers.get('Authorization')).toBe('Bearer current')
  expect(transport.headers.get('Idempotency-Key')).toBe('once')
  expect(transport.body).toBe('{"enabled":false}')
  transport.respond(200, true)
  expect(await result).toBe(true)
})

it('传递可选分页查询，保留字符串总数', async () => {
  const users = request('/api/v1/system/users', 'get', { query: { pageNum: 2, enabled: false } })
  const transport = nextRequest()
  const params = new URL(transport.url, location.origin).searchParams
  expect(params.get('pageNum')).toBe('2')
  expect(params.get('enabled')).toBe('false')
  transport.respond(200, { records: [], total: '20', pageNum: 2, pageSize: 20 })
  expect((await users).total).toBe('20')
})

it('包装层只发送契约字段，即使变量被提前声明为较窄的类型', async () => {
  const raw = { pageNum: 2, enabled: false, nickname: '测试', roleIds: ['1'], typo: true }
  const query: UserQuery = raw
  const edit: Parameters<typeof userApi.update>[1] = raw
  const list = userApi.list(query)
  const get = nextRequest()
  const params = new URL(get.url, location.origin).searchParams
  get.respond(200, { records: [], total: '0', pageNum: 2, pageSize: 20 })
  await list
  expect.soft(Object.fromEntries(params)).toEqual({ pageNum: '2', enabled: 'false' })

  const save = userApi.update('5', edit)
  const put = nextRequest()
  put.respond(200, true)
  await save
  expect(JSON.parse(String(put.body))).toEqual({ nickname: '测试', roleIds: ['1'] })
})

it('登录、新增和启停复用同一数据源时各自只提交允许的字段', async () => {
  const raw = { username: 'u', password: 'fixture-only', nickname: 'n', enabled: false, typo: 1 }
  const login: Parameters<typeof authApi.login>[0] = raw
  const create: Parameters<typeof userApi.create>[0] = raw
  const status: Parameters<typeof userApi.status>[1] = raw

  const signedIn = authApi.login(login)
  const signInRequest = nextRequest()
  signInRequest.respond(200, { token: 'new', expiresIn: '28800' })
  await signedIn
  expect(JSON.parse(String(signInRequest.body))).toEqual({ username: 'u', password: 'fixture-only' })

  const created = userApi.create(create)
  const createRequest = nextRequest()
  createRequest.respond(200, '5')
  await created
  expect(JSON.parse(String(createRequest.body))).toEqual({ username: 'u', password: 'fixture-only', nickname: 'n' })

  const disabled = userApi.status('5', status)
  const statusRequest = nextRequest()
  statusRequest.respond(200, true)
  await disabled
  expect(JSON.parse(String(statusRequest.body))).toEqual({ enabled: false })
})

it('并发 401 均拒绝，只失效和提示一次', async () => {
  const results = Promise.allSettled([authApi.me(), authApi.menus()])
  nextRequest().respond(401, null, 40101, '失效')
  nextRequest().respond(401, null, 40101, '失效')
  expect(await results).toMatchObject([
    { status: 'rejected', reason: { status: 401, code: 40101 } },
    { status: 'rejected', reason: { status: 401, code: 40101 } },
  ])
  expect(token).toBeNull()
  expect(onUnauthorized).toHaveBeenCalledOnce()
  expect(notify).toHaveBeenCalledOnce()
})

it.each([401, 403])('换号后旧响应 %i 不影响新会话', async (status) => {
  const old = authApi.me()
  token = 'new'
  nextRequest().respond(status, null, 123, '旧请求')
  await expect(old).rejects.toMatchObject({ status })
  expect(token).toBe('new')
  expect(onUnauthorized).not.toHaveBeenCalled()
  expect(notify).not.toHaveBeenCalled()
})

it('登录 401 仅交给表单', async () => {
  const login = authApi.login({ username: 'user', password: 'wrong' })
  nextRequest().respond(401, null, 40102, '登录失败')
  await expect(login).rejects.toMatchObject({ status: 401, message: '登录失败' })
  expect(onUnauthorized).not.toHaveBeenCalled()
  expect(notify).not.toHaveBeenCalled()
})

it('403 保留身份并提示拒绝访问与 traceId，不重放', async () => {
  const result = authApi.menus()
  nextRequest().respond(403, null, 40301, '无权访问')
  await expect(result).rejects.toMatchObject({ status: 403, code: 40301, traceId: 'trace-42' })
  expect(token).toBe('current')
  expect(notify).toHaveBeenCalledWith(expect.stringMatching(/无权.*trace-42/))
})

it('HTTP 成功仍校验业务码', async () => {
  const result = authApi.logout()
  nextRequest().respond(200, null, 50001, '退出失败')
  await expect(result).rejects.toMatchObject({
    kind: 'business', status: 200, code: 50001, message: '退出失败', traceId: 'trace-42',
  })
})

it('读取有超时，写入超时提示结果未知且不自动重放', async () => {
  const read = authApi.me()
  const first = nextRequest()
  expect.soft(first.timeout).toBeGreaterThan(0)
  first.ontimeout?.()
  await expect(read).rejects.toMatchObject({ kind: 'timeout', message: '请求超时，请重试' })
  const write = userApi.remove('3')
  const second = nextRequest()
  expect(second.timeout).toBeGreaterThan(0)
  second.ontimeout?.()
  await expect(write).rejects.toMatchObject({ kind: 'timeout', message: '请求超时，操作结果未知，请先核对后再操作' })
  expect(pending).toHaveLength(0)
  expect(onUnauthorized).not.toHaveBeenCalled()
})

it('网络异常不伪造 HTTP 状态，不清理会话', async () => {
  const result = authApi.me()
  nextRequest().onerror?.()
  await expect(result).rejects.toMatchObject({ kind: 'network', status: undefined })
  expect(token).toBe('current')
})
