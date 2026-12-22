import { createPinia } from 'pinia'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { createApp, h, nextTick, type App } from 'vue'
import { ElConfigProvider } from 'element-plus/es/components/config-provider/index'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { useSessionStore } from '@/stores/session'
import { configureRequest } from '@/utils/request'
import Users from '@/views/system/user/index.vue'

const pending: Transport[] = []
class Transport {
  headers = new Headers()
  url = ''
  method = ''
  body: unknown
  status = 0
  responseText = ''
  onloadend: (() => void) | null = null

  open(method: string, url: string) { this.method = method; this.url = url }
  setRequestHeader(name: string, value: string) { this.headers.set(name, value) }
  send(body: unknown) { this.body = body; pending.push(this) }
  async respond(data: unknown, status = 200, code = 0) {
    this.status = status
    this.responseText = JSON.stringify({ data, code, message: '响应', traceId: 'trace-42' })
    this.onloadend?.()
    await new Promise(resolve => setTimeout(resolve, 0))
  }
}

const base = '/api/v1/system/users'
const me = { id: '9007199254740992', username: 'operator', nickname: '本人', enabled: true }
const other = { ...me, id: '9007199254740993', username: 'admin', nickname: '同事' }
const roles = [{ id: '11', code: 'admin', name: '管理员' }, { id: '12', code: 'reader', name: '只读用户' }]
const page = { pageNum: 1, pageSize: 20, total: '2', records: [me, other] }
const root = document.createElement('div')
let app: App
beforeEach(() => {
  vi.stubGlobal('XMLHttpRequest', Transport)
  configureRequest({ getToken: () => 'token', notify: vi.fn(), onUnauthorized: vi.fn() })
})
afterEach(() => {
  app.unmount()
  root.remove()
  vi.unstubAllGlobals()
  expect(pending.splice(0)).toHaveLength(0)
})
function mount(actions = ['list', 'query', 'add', 'edit', 'status', 'delete'], admin = true) {
  const pinia = createPinia()
  const session = useSessionStore(pinia)
  session.user = { ...me, roles: admin ? ['admin'] : [], permissions: actions.map(a => `system:user:${a}`) }
  app = createApp({ render: () => h(ElConfigProvider, { locale: zhCn }, () => h(Users)) }).use(pinia)
  document.body.append(root)
  app.mount(root)
  return session
}
function take(method = 'GET', suffix = '') {
  const req = pending.shift()
  if (!req) throw new Error(`Expected ${method} ${suffix}`)
  expect(req.method).toBe(method)
  expect(req.url.split('?')[0]).toBe(base + suffix)
  if (method !== 'GET') expect(req.headers.get('Idempotency-Key')).toMatch(/^[\w-]{1,64}$/)
  return req
}
function button(name: string, scope = '') {
  return [...root.querySelectorAll<HTMLButtonElement>(`${scope} button`)].find(b => (b.getAttribute('aria-label') ?? b.textContent?.trim()) === name)
}
async function click(name: string, scope = '') {
  const target = button(name, scope)
  if (!target || target.disabled) throw new Error(`Unavailable: ${name}`)
  target.click()
  await nextTick()
}
function fill(name: string, value: string) {
  const input = root.querySelector<HTMLInputElement>(`[name="${name}"]`)
  if (!input) throw new Error(`Missing ${name}`)
  input.value = value
  input.dispatchEvent(new Event('input'))
}
async function choose(label: string, text: string) {
  const combo = root.querySelector<HTMLInputElement>(`[role=combobox][aria-label="${label}"]`)
  if (!combo) throw new Error(`Missing ${label}`)
  combo.click()
  await nextTick()
  const listbox = document.getElementById(combo.getAttribute('aria-controls') ?? '')
  const option = [...listbox?.querySelectorAll<HTMLElement>('[role=option]') ?? []]
    .find(element => element.textContent?.trim() === text)
  if (!option) throw new Error(`Missing ${label} option ${text}`)
  option.click()
  await nextTick()
}
const last = 'tbody tr:last-child'

it('筛选区和用户列表分别命名，列表操作不提交查询表单', async () => {
  mount()
  await take().respond(page)
  const filters = root.querySelector('form[aria-label="筛选用户"]')
  expect(filters?.querySelector('[name=filter]')).toBeInstanceOf(HTMLInputElement)
  expect(filters?.querySelector('[role=combobox][aria-label="状态"]')).toBeInstanceOf(HTMLInputElement)
  expect(root.querySelector('[aria-label="用户列表"] tbody tr')).not.toBeNull()
  expect(button('新增用户')?.form).toBeNull()
  expect(button('下一页')?.form).toBeNull()
})

it('无列表权限不发请求，新增独立授权；无 query 不读详情或角色', async () => {
  const session = mount(['add', 'edit'])
  expect(root.querySelector('h1')?.textContent).toBe('用户管理')
  await click('新增用户')
  expect(root.querySelector('.el-dialog[role=dialog], [role=dialog] .el-dialog')).not.toBeNull()
  expect(root.querySelector('fieldset')).toBeNull()
  await click('取消')
  session.user?.permissions.push('system:user:list')
  await nextTick()
  await take().respond(page)
  for (const action of ['详情', '编辑', '停用', '删除']) expect(button(action)).toBeUndefined()
})

it('筛选、重置、切换每页条数回首页，丢弃过期响应并可重试', async () => {
  mount()
  const slow = take()
  fill('filter', 'alpha')
  await choose('状态', '停用')
  await click('查询')
  const req = take()
  expect(Object.fromEntries(new URL(req.url, location.origin).searchParams)).toEqual({ username: 'alpha', enabled: 'false', pageNum: '1', pageSize: '20' })
  await req.respond({ ...page, records: [], total: '0' })
  await slow.respond(page)
  expect(root.textContent).toContain('暂无')
  expect(root.textContent).not.toContain(other.nickname)
  await click('重置')
  const reset = take()
  expect(reset.url).not.toMatch(/username|enabled/)
  await reset.respond(null, 403, 40301)
  expect(root.textContent).toContain('trace-42')
  await click('重试')
  await take().respond({ ...page, total: '21' })
  await click('下一页')
  expect(take().url).toContain('pageNum=2')
  await choose('每页条数', '10 条/页')
  await nextTick()
  expect(Object.fromEntries(new URL(take().url, location.origin).searchParams)).toEqual({ pageNum: '1', pageSize: '10' })
})

it('按 UTF-8 校验新增，避免重复提交；错误保留输入并为下次独立提交换键', async () => {
  mount(['list', 'add', 'query'], false)
  await take().respond(page)
  await click('新增用户')
  fill('username', 'x'.repeat(65))
  fill('nickname', '员工')
  fill('password', '好'.repeat(4))
  await click('保存')
  fill('username', 'new')
  fill('nickname', 'x'.repeat(81))
  await click('保存')
  fill('nickname', '员工')
  for (const invalid of ['好好好12', '好'.repeat(24) + '1', ' '.repeat(12)]) {
    fill('password', invalid)
    await click('保存')
  }
  expect(pending).toHaveLength(0)
  const keys = new Set<string | null>()
  for (const [code, text] of [[40901, '用户名已存在'], [40902, '重复'], [42901, '频繁'], [40301, '无权']] as const) {
    fill('password', '好'.repeat(4))
    await click('保存')
    expect(button('保存')?.disabled).toBe(true)
    const write = take('POST')
    keys.add(write.headers.get('Idempotency-Key'))
    expect(JSON.parse(String(write.body))).toEqual({ username: 'new', nickname: '员工', password: '好'.repeat(4) })
    await write.respond(null, Math.floor(code / 100), code)
    expect(root.textContent).toContain(text)
    expect(root.textContent).toContain('trace-42')
    expect(pending).toHaveLength(0)
  }
  expect(keys.size).toBe(4)
  fill('password', '好'.repeat(24))
  await click('保存')
  await take('POST').respond('55')
  expect(root.querySelector('[role=dialog]')).toBeNull()
  await take().respond(page)
})

it('非 admin 编辑只提交昵称；查看详情不请求角色且不显示密码', async () => {
  mount(undefined, false)
  await take().respond(page)
  await click('详情', last)
  await take('GET', `/${other.id}`).respond({ ...other, roleIds: ['11'] })
  expect(root.querySelector('[role=dialog]')?.textContent).not.toContain('密码')
  await click('关闭')
  await click('编辑', last)
  await take('GET', `/${other.id}`).respond({ ...other, roleIds: ['11'] })
  fill('nickname', '修改')
  await click('保存')
  const write = take('PUT', `/${other.id}`)
  expect(JSON.parse(String(write.body))).toEqual({ nickname: '修改' })
  await write.respond(true)
  await take().respond(page)
})

it('管理员不能自锁；编辑默认保留角色，只有明确取消全部时才发空数组', async () => {
  mount()
  await take().respond(page)
  for (const action of ['停用', '删除']) expect(button(action, 'tbody tr:first-child')?.disabled ?? true).toBe(true)
  for (const row of [me, other]) {
    await click('编辑', row === me ? 'tbody tr:first-child' : last)
    await take('GET', `/${row.id}`).respond({ ...row, roleIds: ['11'] })
    await take('GET', '/role-options').respond(roles)
    const admin = root.querySelector<HTMLInputElement>('[role=dialog] input[type=checkbox]')
    expect(admin?.checked).toBe(true)
    expect(admin?.disabled).toBe(row === me)
    admin?.click()
    await click('保存')
    const write = take('PUT', `/${row.id}`)
    expect(JSON.parse(String(write.body))).toEqual(row === me ? { nickname: row.nickname } : { nickname: row.nickname, roleIds: [] })
    await write.respond(true)
    await take().respond(page)
  }
})

it('启停取消及失败不变更，删除后回退有效页', async () => {
  mount()
  await take().respond({ ...page, total: '21' })
  await click('下一页')
  await take().respond({ ...page, pageNum: 2, total: '21', records: [other] })
  await click('停用', last)
  await click('取消')
  await click('停用', last)
  await click('确认')
  const write = take('PATCH', `/${other.id}/status`)
  expect(write.body).toBe('{"enabled":false}')
  await write.respond(null, 403, 40301)
  expect(root.textContent).toContain('trace-42')
  await click('取消')
  expect(button('停用', last)).toBeDefined()
  await click('删除', last)
  await click('确认')
  await take('DELETE', `/${other.id}`).respond(true)
  const refresh = take()
  expect(refresh.url).toContain('pageNum=1')
  await refresh.respond(page)
})

it('关闭加载中的编辑，迟到响应不污染新增；角色多选只提交一次', async () => {
  mount()
  await take().respond(page)
  await click('编辑', last)
  const oldRecord = take('GET', `/${other.id}`)
  const oldOptions = take('GET', '/role-options')
  await click('取消')
  await click('新增用户')
  await take('GET', '/role-options').respond(roles)
  await oldRecord.respond({ ...other, roleIds: ['11'] })
  await oldOptions.respond([])
  expect(root.querySelector<HTMLInputElement>('[name=nickname]')?.value).toBe('')
  const checkboxes = root.querySelectorAll<HTMLInputElement>('[role=dialog] input[type=checkbox]')
  expect(checkboxes.length).toBe(2)
  for (const checkbox of checkboxes) {
    expect(checkbox.checked).toBe(false)
    checkbox.click()
    await nextTick()
  }
  fill('username', 'new')
  fill('nickname', '员工')
  fill('password', '好'.repeat(4))
  const save = button('保存')
  save?.click()
  save?.click()
  const write = take('POST')
  expect(JSON.parse(String(write.body))).toMatchObject({ roleIds: ['11', '12'] })
  expect(pending).toHaveLength(0)
  await write.respond('55')
  await take().respond(page)
})

it('状态只在确认查询后生效，重置保留条数；总数缩小时回退最后一页', async () => {
  mount()
  await take().respond(page)
  await choose('每页条数', '10 条/页')
  await take().respond({ ...page, pageSize: 10, total: '9007199254740993' })
  expect(root.textContent).toContain('9007199254740993')
  await choose('状态', '启用')
  await nextTick()
  expect(pending).toHaveLength(0)
  await click('下一页')
  const next = take()
  expect(next.url).not.toContain('enabled')
  await next.respond({ ...page, pageNum: 2, pageSize: 10, records: [] })
  const back = take()
  expect(back.url).toContain('pageNum=1')
  await back.respond({ ...page, pageSize: 10 })
  await click('查询')
  const filtered = take()
  expect(filtered.url).toContain('enabled=true')
  await filtered.respond({ ...page, pageSize: 10 })
  await click('重置')
  const reset = take()
  expect(reset.url).not.toContain('enabled')
  expect(reset.url).toContain('pageSize=10')
  await reset.respond({ ...page, pageSize: 10 })
})
