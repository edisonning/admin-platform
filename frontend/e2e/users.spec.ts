import { expect, type Locator, type Page } from '@playwright/test'
import { bootstrap, deniedEdit, list, login, setting, test, users, type Session } from './observe'
import { button, field, heading, password, signedOut, signIn } from './login'

const options = { method: 'GET', path: `${users}/role-options` }
const row = (page: Page, name: string) => page.getByRole('row').filter({
  has: page.getByText(name, { exact: true }),
})

async function unavailable(scope: Page | Locator, ...names: string[]) {
  for (const name of names) {
    const control = button(scope, name)
    if (await control.isVisible()) await expect(control).toBeDisabled()
    else await expect(control).toBeHidden()
  }
}

async function refresh({ page, run }: Session) {
  await run('刷新恢复身份与默认列表', bootstrap, () => page.reload())
  await expect(heading(page)).toBeVisible()
}

async function choose(page: Page, label: string, option: string) {
  const combo = page.getByRole('combobox', { name: label, exact: true })
  await combo.press('Enter')
  await page.getByRole('option', { name: option, exact: true }).click()
  await expect(combo).toHaveAttribute('aria-expanded', 'false')
}

async function search({ page, run }: Session, name: string, pageSize = 20, enabled?: boolean) {
  await field(page, '用户名').fill(name)
  if (enabled !== undefined) await choose(page, '状态', enabled ? '启用' : '停用')
  await run('按条件回首页查询', [list(1, pageSize, name, enabled)], () => button(page, '查询').click())
  await expect(page.getByText('正在加载用户…')).toBeHidden()
  return row(page, name)
}

test('错误密码不挤掉已有会话；成功登录替换旧会话；退出后刷新和后退均不可访问', async ({ openSession }) => {
  const first = await openSession()
  await signIn(first)
  const second = await openSession()
  const { page, run } = second
  await field(page, '用户名').fill('admin')
  await password(page, false)
  await run('错误密码', [{ method: 'POST', path: login, error: 40102 }], () => button(page, '登录').click())
  await expect(page.getByText('账号或密码错误', { exact: false })).toBeVisible()
  await signedOut(page)
  await expect(await search(first, 'admin')).toBeVisible()
  await signIn(second)
  await first.run('旧会话下一次查询失效', [{ ...list(1, 20, 'admin'), error: 40101 }],
    () => button(first.page, '查询').click())
  await signedOut(first.page)
  await refresh(second)
  await run('保留受保护的历史记录', bootstrap, () => page.goto(new URL('/system/user?history=1', page.url()).href))
  await expect(heading(page)).toBeVisible()
  await run('退出', [{ method: 'POST', path: '/api/v1/auth/logout' }], () => button(page, '退出登录').click())
  await signedOut(page)
  await run('后退', [], () => page.goBack())
  await signedOut(page)
  await run('退出后刷新', [], () => page.reload())
  await signedOut(page)
  await run('直接访问受保护入口', [], () => page.goto(new URL('/system/user', page.url()).href))
  await signedOut(page)
})

test('被替换的会话主动退出时只提示一次失效并保留回跳地址', async ({ openSession }) => {
  const first = await openSession()
  await signIn(first)
  const second = await openSession()
  await signIn(second)
  const { page, run } = first
  await run('已失效会话退出', [{ method: 'POST', path: '/api/v1/auth/logout', error: 40101 }],
    () => button(page, '退出登录').click())
  await signedOut(page)
  await expect(page.getByRole('alert')).toHaveCount(1)
  await expect(page.getByRole('alert')).toContainText('登录已失效')
  expect(new URL(page.url()).searchParams.get('redirect')).toBe('/system/user')
  await expect(await search(second, 'admin')).toBeVisible()
})

test('分页、筛选与重置；本人不可停用、删除或移除管理员角色', async ({ openSession }) => {
  const session = await openSession()
  const { page, run } = session
  const id = await signIn(session)
  const rows = page.locator('table tbody tr')
  await expect(rows).toHaveCount(20)
  await run('下一页', [list(2)], () => button(page, '下一页').click())
  await expect(button(page, '上一页')).toBeEnabled()
  await expect(rows.first()).toBeVisible()
  await expect(rows).not.toHaveCount(20)
  await run('切换页大小回首页', [list(1, 10)], () => choose(page, '每页条数', '10 条/页'))
  await expect(rows).toHaveCount(10)
  await run('第二页', [list(2, 10)], () => button(page, '下一页').click())
  await run('上一页', [list(1, 10)], () => button(page, '上一页').click())
  await run('再次翻页', [list(2, 10)], () => button(page, '下一页').click())
  await expect(await search(session, 'admin', 10, false)).toHaveCount(0)
  await expect(page.getByText('暂无用户数据')).toBeVisible()
  const self = await search(session, 'admin', 10, true)
  await expect(self).toBeVisible()
  await unavailable(self, '停用', '删除')
  const dialog = page.getByRole('dialog')
  await run('编辑本人', [options, { method: 'GET', path: `${users}/${id}` }], () => button(self, '编辑').click())
  await expect(field(dialog, '管理员')).toBeChecked()
  await expect(field(dialog, '管理员')).toBeDisabled()
  await run('取消本人编辑', [], () => button(dialog, '取消').click())
  await expect(dialog).toHaveCount(0)
  await run('重置保留页大小', [list(1, 10)], () => button(page, '重置').click())
  await expect(field(page, '用户名')).toHaveValue('')
  const status = page.getByRole('combobox', { name: '状态', exact: true })
  await status.press('Enter')
  await expect(page.getByRole('option', { selected: true })).toHaveText('全部')
  await status.press('Escape')
  await expect(rows).toHaveCount(10)
})

test('只读账号可查看详情，禁用写入口；同一会话越权编辑 403 且刷新后数据不变', async ({ openSession }) => {
  const session = await openSession()
  const { page, run } = session
  const name = setting('E2E_READER')
  const id = await signIn(session, name)
  const reader = await search(session, name)
  await expect(reader).toBeVisible()
  await unavailable(page, '新增用户')
  await unavailable(reader, '编辑', '启用', '停用', '删除')
  const admin = await search(session, 'admin')
  await expect(admin).toBeVisible()
  await unavailable(admin, '编辑', '启用', '停用', '删除')
  const detail = async () => {
    await search(session, name)
    await run('查看只读账号', [{ method: 'GET', path: `${users}/${id}` }], () => button(reader, '详情').click())
    const dialog = page.getByRole('dialog')
    await expect(dialog).toContainText(name)
    await expect(dialog.locator('input[type=password]')).toHaveCount(0)
    const text = await dialog.innerText()
    await run('关闭详情', [], () => button(dialog, '关闭').click())
    return text
  }
  const before = await detail()
  expect(before).not.toContain('禁止越权修改')
  await deniedEdit(page, id)
  await refresh(session)
  expect(await detail()).toBe(before)
})

test('受托人有编辑权限但不能修改管理员；保留失败表单和列表原值', async ({ openSession }) => {
  const session = await openSession()
  const { page, run } = session
  await signIn(session, `${setting('E2E_RUN_ID')}-operator`)
  const admin = await search(session, 'admin')
  await expect(admin.getByText('管理员', { exact: true })).toBeVisible()
  const dialog = page.getByRole('dialog')
  const path = `${users}/1`
  await run('受托编辑不取角色选项', [{ method: 'GET', path }], () => button(admin, '编辑').click())
  await expect(dialog.getByRole('checkbox')).toHaveCount(0)
  await field(dialog, '昵称').fill('拒绝改名')
  await run('目标管理员由服务端保护', [{ method: 'PUT', path, error: 40301 }], () => button(dialog, '保存').click())
  await expect(dialog).toContainText(/无权执行此操作.*traceId.*[a-f0-9]{32}/)
  await expect(field(dialog, '昵称')).toHaveValue('拒绝改名')
  await run('放弃修改', [], () => button(dialog, '取消').click())
  await expect(admin.getByText('管理员', { exact: true })).toBeVisible()
  await refresh(session)
  await expect((await search(session, 'admin')).getByText('管理员', { exact: true })).toBeVisible()
})

test('新增、详情、编辑角色多选、启停和删除持久化；取消不写，删除后不可复用用户名', async ({ openSession }) => {
  const session = await openSession()
  const { page, run } = session
  await signIn(session)
  const name = `${setting('E2E_RUN_ID')}_user`
  const dialog = page.getByRole('dialog')
  const cancel = async () => {
    await run('取消不写入', [], () => button(dialog, '取消').click())
    await expect(dialog).toHaveCount(0)
  }
  const toggleRole = async (role: string, checked: boolean) => {
    const checkbox = dialog.getByRole('checkbox', { name: role, exact: true })
    await expect(checkbox).toBeEnabled()
    await expect(checkbox).toBeChecked({ checked: !checked })
    await dialog.getByText(role, { exact: true }).click()
    await expect(checkbox).toBeChecked({ checked })
  }
  const add = async () => {
    await run('新增加载角色选项', [options], () => button(page, '新增用户').click())
    await expect(field(dialog, '用户名')).toHaveValue('')
    await field(dialog, '用户名').fill(name)
    await field(dialog, '昵称').fill('初始昵称')
    await password(dialog)
    await toggleRole('只读用户', true)
  }
  await add()
  await cancel()
  await add()
  const created = await run('保存新增', [{ method: 'POST', path: users }, list()], () => button(dialog, '保存').click())
  await expect(dialog).toHaveCount(0)
  const id = created.get(users)
  if (!id) throw new Error('Missing created ID')
  const path = `${users}/${id}`
  const detail = { method: 'GET', path }
  const filtered = list(1, 20, name)
  await refresh(session)
  const user = await search(session, name)
  await expect(user).toContainText('初始昵称')
  await run('按新增 ID 查详情', [detail], () => button(user, '详情').click())
  await expect(dialog).toContainText(name)
  await expect(dialog).toContainText('初始昵称')
  await expect(dialog.locator('input[type=password]')).toHaveCount(0)
  await run('关闭详情', [], () => button(dialog, '关闭').click())
  const edit = async (nickname: string, admin: boolean) => {
    await run('编辑加载详情和角色选项', [detail, options], () => button(user, '编辑').click())
    await expect(field(dialog, '昵称')).toHaveValue(nickname)
    await expect(field(dialog, '只读用户')).toBeChecked()
    await expect(field(dialog, '管理员')).toBeChecked({ checked: admin })
  }
  await edit('初始昵称', false)
  await field(dialog, '昵称').fill('不应保存')
  await toggleRole('只读用户', false)
  await cancel()
  await edit('初始昵称', false)
  await field(dialog, '昵称').fill('更新昵称')
  await toggleRole('管理员', true)
  await run('保存多选角色', [{ method: 'PUT', path }, filtered], () => button(dialog, '保存').click())
  await expect(dialog).toHaveCount(0)
  await refresh(session)
  await search(session, name)
  await expect(user).toContainText('更新昵称')
  await edit('更新昵称', true)
  await cancel()
  const target = await openSession()
  expect(await signIn(target, name)).toBe(id)
  for (const action of ['停用', '启用', '删除']) {
    await run(`打开${action}确认`, [], () => button(user, action).click())
    await cancel()
    await run(`重新打开${action}确认`, [], () => button(user, action).click())
    const write = action === '删除' ? { method: 'DELETE', path } : { method: 'PATCH', path: `${path}/status` }
    await run(`确认${action}`, [write, filtered], () => button(dialog, '确认').click())
    await expect(dialog).toHaveCount(0)
    if (action === '停用') {
      await target.run('停用使目标账号的会话失效', [{ ...list(), error: 40101 }],
        () => button(target.page, '查询').click())
      await signedOut(target.page)
    }
    await refresh(session)
    await search(session, name)
    if (action === '删除') {
      await expect(page.getByText('暂无用户数据')).toBeVisible()
      await expect(user).toHaveCount(0)
    } else {
      await expect(user.getByRole('cell', { name: action, exact: true })).toBeVisible()
      await expect(button(user, action === '停用' ? '启用' : '停用')).toBeVisible()
    }
  }
  await add()
  await run('删除后同名冲突', [{ method: 'POST', path: users, error: 40901 }], () => button(dialog, '保存').click())
  await expect(dialog).toContainText('用户名已存在')
  await expect(dialog).toContainText(/traceId.*[a-f0-9]{32}/)
  await expect(field(dialog, '用户名')).toHaveValue(name)
  await cancel()
  await expect(await search(session, name)).toHaveCount(0)
})
