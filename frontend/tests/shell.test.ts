import { createPinia } from 'pinia'
import { ElMessage } from 'element-plus/es/components/message/index'
import { expect, it, onTestFinished, vi } from 'vitest'
import { createApp, nextTick } from 'vue'
import { createMemoryHistory } from 'vue-router'
import { configureRequest } from '@/utils/request'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { defineSessionStore, useSessionStore } from '@/stores/session'

async function mountLogin() {
  const pinia = createPinia()
  const session = useSessionStore(pinia)
  const router = createAppRouter(session, createMemoryHistory())
  const target = '/system/user?page=2#list'
  await router.push(target)
  const root = document.createElement('div')
  const app = createApp(App).use(pinia).use(router)
  const requests: Transport[] = []
  class Transport {
    url = ''
    method = ''
    headers = new Headers()
    body: unknown
    status = 0
    responseText = ''
    onloadend: (() => void) | null = null
    onerror: (() => void) | null = null
    ontimeout: (() => void) | null = null
    open(method: string, url: string) { this.method = method; this.url = url }
    setRequestHeader(name: string, value: string) { this.headers.set(name, value) }
    send(body: unknown) { this.body = body; requests.push(this) }
    respond(data: unknown, status = 200, code = 0, message = '成功') {
      this.status = status
      this.responseText = JSON.stringify({ code, message, data, traceId: 'login-trace' })
      this.onloadend?.()
    }
  }
  function take(url: string) {
    const request = requests.shift()
    if (!request) throw new Error(`未发送请求：${url}`)
    expect(request.url).toBe(url)
    return request
  }
  configureRequest({
    getToken: () => session.token,
    onUnauthorized() {
      const redirect = router.currentRoute.value.fullPath
      session.clear()
      void router.replace({ path: '/login', query: { redirect } })
    },
    notify: message => { ElMessage.error(message) },
  })
  vi.stubGlobal('XMLHttpRequest', Transport)
  app.mount(root)
  onTestFinished(() => {
    ElMessage.closeAll()
    app.unmount()
    session.clear()
    vi.unstubAllGlobals()
  })
  await nextTick()
  function loginForm() {
    const form = root.querySelector('form')
    const username = root.querySelector('input[name="username"]')
    const password = root.querySelector('input[type="password"]')
    const submit = root.querySelector('button[type="submit"]')
    if (!form || !(username instanceof HTMLInputElement) || !(password instanceof HTMLInputElement)
      || !(submit instanceof HTMLButtonElement)) throw new Error('缺少登录表单')
    const send = () => form.dispatchEvent(new Event('submit', { cancelable: true }))
    return { username, password, submit, send }
  }
  function fill(input: HTMLInputElement, value: string) {
    input.value = value
    input.dispatchEvent(new Event('input'))
  }
  function submitLogin(name: string) {
    const form = loginForm()
    fill(form.username, name)
    fill(form.password, 'test-only')
    form.send()
    return take('/api/v1/auth/login')
  }
  async function signIn() {
    submitLogin('beta').respond({ token: 'second', expiresIn: '28800' })
    await vi.waitFor(() => expect(requests).toHaveLength(2))
    take('/api/v1/auth/me').respond({ id: '2', username: 'beta', nickname: '乙', roles: [], permissions: [] })
    take('/api/v1/auth/menus').respond([{ id: '2', routeName: 'SystemUser', title: '乙的菜单' }])
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(target))
  }
  return { root, router, session, target, requests, take, ...loginForm(), fill, submitLogin, signIn }
}

it('收起侧栏仍能定位已授权菜单，展开后保留原页面和深链', async () => {
  const { signIn, root, router, target, requests } = await mountLogin()
  await signIn()
  const toggle = root.querySelector<HTMLButtonElement>('button[aria-label="收起侧栏"]')
  expect(toggle?.getAttribute('aria-expanded')).toBe('true')
  const page = root.querySelector('main h1')
  expect(page?.textContent).toBe('用户管理')
  toggle?.click()
  await nextTick()
  expect(toggle?.getAttribute('aria-expanded')).toBe('false')
  expect(root.querySelector('nav a[aria-current="page"]')?.getAttribute('aria-label')).toBe('乙的菜单')
  expect(root.querySelector('[aria-label="面包屑"]')?.textContent).toContain('乙的菜单')
  toggle?.click()
  await nextTick()
  expect(toggle?.getAttribute('aria-expanded')).toBe('true')
  expect(root.querySelector('main h1')).toBe(page)
  expect(router.currentRoute.value.fullPath).toBe(target)
  expect(requests).toHaveLength(0)
})

it('窄屏导航默认关闭，可用 Escape 收起并返回开关', async () => {
  const { signIn, root } = await mountLogin()
  await signIn()
  const toggle = root.querySelector<HTMLButtonElement>('button[aria-label="切换导航"]')
  expect(toggle?.getAttribute('aria-expanded')).toBe('false')
  toggle?.click()
  await nextTick()
  expect(toggle?.getAttribute('aria-expanded')).toBe('true')
  root.querySelector('nav a')?.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
  await nextTick()
  expect(toggle?.getAttribute('aria-expanded')).toBe('false')
})

it('登录超时明确提示结果未知，保留表单且不自动重放', async () => {
  const { root, session, submitLogin, requests, submit } = await mountLogin()
  submitLogin('beta').ontimeout?.()
  await vi.waitFor(() => expect(root.querySelector('[role="alert"]')?.textContent).toContain('结果未知'))
  expect(session.token).toBeNull()
  expect(submit.disabled).toBe(false)
  expect(requests).toHaveLength(0)
})

it('身份加载中不显示私有内容，断网后显式重试返回原深链', async () => {
  const { root, router, requests, target, submitLogin, take } = await mountLogin()
  submitLogin('beta').respond({ token: 'current', expiresIn: '28800' })
  await vi.waitFor(() => expect(requests).toHaveLength(2))
  expect.soft(root.textContent).toContain('正在验证登录状态')
  expect(root.textContent).not.toContain('用户管理')
  take('/api/v1/auth/me').onerror?.()
  take('/api/v1/auth/menus').respond([])
  await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/unavailable'))
  expect(root.textContent).not.toContain('403')
  expect(requests).toHaveLength(0)
  const retry = root.querySelector('main a')
  expect(retry?.textContent).toContain('重试')
  retry?.dispatchEvent(new MouseEvent('click', { button: 0, cancelable: true }))
  await vi.waitFor(() => expect(requests).toHaveLength(2))
  take('/api/v1/auth/me').respond({ id: '2', username: 'beta', nickname: '乙', roles: [], permissions: [] })
  take('/api/v1/auth/menus').respond([{ id: '2', routeName: 'SystemUser', title: '用户管理' }])
  await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(target))
})

it('离开登录页后，旧登录成功不能恢复令牌、初始化身份或改变导航', async () => {
  const { router, session, requests, submitLogin } = await mountLogin()
  const first = submitLogin('alpha')
  await router.push('/404')
  first.respond({ token: 'first', expiresIn: '28800' })
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(session.token).toBeNull()
  expect(sessionStorage.getItem('session.token')).toBeNull()
  expect(router.currentRoute.value.path).toBe('/404')
  expect(requests).toHaveLength(0)
})

it('会话已清理时，仍挂载的表单忽略迟到的登录失败并允许重试', async () => {
  const { root, session, submitLogin, submit, signIn } = await mountLogin()
  const first = submitLogin('alpha')
  session.clear()
  first.respond(null, 401, 40102, '账号或密码错误')
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(root.querySelector('[role="alert"]')).toBeNull()
  expect(submit.disabled).toBe(false)
  await signIn()
  expect(session.user?.id).toBe('2')
})

it.each(['成功', '失败'])('登录页重新挂载后，先前账号迟到的%s响应不能覆盖新会话', async outcome => {
  const { root, router, session, target, requests, submitLogin, signIn } = await mountLogin()
  const first = submitLogin('alpha')
  await router.push('/404')
  await router.push(target)
  await nextTick()
  await signIn()
  if (outcome === '成功') first.respond({ token: 'first', expiresIn: '28800' })
  else first.respond(null, 401, 40102, '账号或密码错误')
  await new Promise(resolve => setTimeout(resolve, 0))
  expect(session.token).toBe('second')
  expect(sessionStorage.getItem('session.token')).toBe('second')
  expect(session.user?.id).toBe('2')
  expect(root.querySelector('nav')?.textContent).toContain('乙的菜单')
  expect(root.querySelector('[role="alert"]')).toBeNull()
  expect(router.currentRoute.value.fullPath).toBe(target)
  expect(requests).toHaveLength(0)
})

it('退出遇到 401 只提示一次、回跳一次，并保留原站内目标', async () => {
  const { root, router, session, target, requests, signIn, take } = await mountLogin()
  await signIn()
  const navigations: string[] = []
  router.afterEach(to => { navigations.push(to.path) })
  root.querySelector<HTMLButtonElement>('header button')?.click()
  take('/api/v1/auth/logout').respond(null, 401, 40101, '登录已失效')
  await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/login'))
  const alerts = document.querySelectorAll('[role="alert"]')
  expect.soft(alerts).toHaveLength(1)
  expect.soft(alerts[0]?.textContent).toContain('登录已失效')
  expect.soft(navigations).toEqual(['/login'])
  expect(router.currentRoute.value.query.redirect).toBe(target)
  expect(session.token).toBeNull()
  expect(sessionStorage.getItem('session.token')).toBeNull()
  expect(root.querySelector('nav')).toBeNull()
  expect(requests).toHaveLength(0)
})

it.each(['成功', '断网'])('退出%s时清理本地会话并直接回登录页，仅断网时提示', async outcome => {
  const { root, router, session, requests, signIn, take } = await mountLogin()
  await signIn()
  root.querySelector<HTMLButtonElement>('header button')?.click()
  const logout = take('/api/v1/auth/logout')
  if (outcome === '成功') logout.respond(true)
  else logout.onerror?.()
  await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/login'))
  const alerts = document.querySelectorAll('[role="alert"]')
  expect(alerts).toHaveLength(outcome === '成功' ? 0 : 1)
  if (outcome === '断网') expect(alerts[0]?.textContent).toContain('已清除本地会话')
  expect(session.token).toBeNull()
  expect(sessionStorage.getItem('session.token')).toBeNull()
  expect(root.querySelector('nav')).toBeNull()
  expect(requests).toHaveLength(0)
})

it('未经认证的深链只显示登录表单，手动检查才发送健康请求', async () => {
  const { root, username, password, submit, requests, take } = await mountLogin()
  expect(root.querySelector('h1')?.textContent).toBe('管理员登录')
  expect(root.querySelector('nav')).toBeNull()
  expect(root.textContent).not.toContain('用户管理')
  expect(username.labels?.[0]?.textContent).toBe('用户名')
  expect(password.labels?.[0]?.textContent).toBe('密码')
  expect(submit.textContent?.trim()).toBe('登录')
  expect(requests).toHaveLength(0)
  const probe = Array.from(root.querySelectorAll('button')).find(button => button.textContent?.includes('检查服务连接'))
  probe?.click()
  take('/api/v1/health').respond({ status: 'UP' })
  await vi.waitFor(() => expect(root.textContent).toContain('服务连接正常'))
  expect(requests).toHaveLength(0)
})

it('Element Plus 登录表单保留自动填充和必填语义，提交期间禁用两个输入框', async () => {
  const { root, username, password, submitLogin } = await mountLogin()
  const fields = root.querySelectorAll('form.el-form[novalidate] .el-form-item .el-input input')
  expect(fields).toHaveLength(2)
  expect(fields[0]).toBe(username)
  expect(fields[1]).toBe(password)
  expect(username.autocomplete).toBe('username')
  expect(password.autocomplete).toBe('current-password')
  expect(password.name).toBe('password')
  expect(username.required).toBe(true)
  expect(password.required).toBe(true)
  const login = submitLogin('beta')
  await nextTick()
  expect(username.disabled).toBe(true)
  expect(password.disabled).toBe(true)
  login.respond(null, 401, 40102)
  await vi.waitFor(() => expect(username.disabled).toBe(false))
  expect(password.disabled).toBe(false)
})

it('用户名或密码为空白或超长时提示并阻止提交', async () => {
  const { root, username, password, requests, fill, send } = await mountLogin()
  for (const [name, secret] of [[' ', 'x'], ['a'.repeat(65), 'x'], ['a', ' '], ['a', 'x'.repeat(73)]] as const) {
    fill(username, name)
    fill(password, secret)
    send()
    await nextTick()
    expect(root.querySelector('[role="alert"]')?.textContent).toBeTruthy()
    expect(requests).toHaveLength(0)
  }
})

it('登录按 UTF-8 校验 72 字节上限，不套用新增账号的密码下限', async () => {
  const { root, username, password, fill, send, requests, take } = await mountLogin()
  fill(username, 'beta')
  fill(password, '密'.repeat(25))
  send()
  await nextTick()
  expect(requests).toHaveLength(0)
  expect(root.textContent).toContain('72 个 UTF-8 字节')
  fill(password, '密'.repeat(24))
  send()
  take('/api/v1/auth/login').respond(null, 401, 40102)
  await vi.waitFor(() => expect(root.textContent).toContain('账号或密码错误'))
  fill(password, 'x')
  send()
  take('/api/v1/auth/login').respond(null, 401, 40102)
})

it('登录仅提交一次，失败保留输入，重试后加载身份和菜单并回跳', async () => {
  const { root, router, session, target, requests, take, username, password, submit, fill, send } = await mountLogin()
  fill(username, 'a'.repeat(64))
  fill(password, ' x'.repeat(36))
  send()
  send()
  await nextTick()
  expect(submit.disabled).toBe(true)
  const login = take('/api/v1/auth/login')
  expect(requests).toHaveLength(0)
  expect(login.method).toBe('POST')
  expect(login.body).toBe(JSON.stringify({ username: username.value, password: password.value }))
  login.respond(null, 401, 40102, '账号已禁用')
  await vi.waitFor(() => expect(submit.disabled).toBe(false))
  expect(root.textContent).toContain('账号或密码错误')
  expect(root.textContent).toContain('login-trace')
  expect(root.textContent).not.toContain('账号已禁用')
  expect(username.value).toBe('a'.repeat(64))
  expect(password.value).toBe(' x'.repeat(36))
  expect(session.token).toBeNull()
  expect(router.currentRoute.value.path).toBe('/login')
  fill(password, 'x')
  send()
  take('/api/v1/auth/login').respond({ token: 'new', expiresIn: '28800' })
  await vi.waitFor(() => expect(requests).toHaveLength(2))
  expect(session.token).toBe('new')
  for (const request of requests) expect(request.headers.get('Authorization')).toBe('Bearer new')
  take('/api/v1/auth/me').respond({ id: '1', username: username.value, nickname: '测试', roles: [], permissions: [] })
  take('/api/v1/auth/menus').respond([{ id: '1', routeName: 'SystemUser', title: '用户管理' }])
  await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe(target))
  expect(root.querySelector('nav')?.textContent).toContain('用户管理')
  expect(requests).toHaveLength(0)
})

it('失效后即使登录路由还没加载，也不能继续显示旧账号的页面', async () => {
  const pinia = createPinia()
  const session = defineSessionStore({
    me: () => Promise.resolve({ id: '1', username: 'user', nickname: '测试', roles: [], permissions: [] }),
    menus: () => Promise.resolve([{ id: '1', routeName: 'SystemUser', title: '用户管理' }]),
    logout: () => Promise.resolve(true),
  })(pinia)
  const router = createAppRouter(session, createMemoryHistory())
  session.setToken('session')
  await router.push('/system/user')
  const root = document.createElement('div')
  const app = createApp(App).use(pinia).use(router)
  app.mount(root)
  try {
    expect(root.querySelector('nav')?.textContent).toContain('用户管理')
    expect(root.querySelector('h1')?.textContent).toBe('用户管理')
    session.clear()
    await nextTick()
    expect(root.textContent).not.toContain('用户管理')
  } finally {
    app.unmount()
    session.clear()
  }
})
