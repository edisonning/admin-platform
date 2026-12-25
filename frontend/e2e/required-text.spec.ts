import { expect, type Locator, type Page } from '@playwright/test'
import { button, field, signIn, signedOut } from './login'
import { list, login, setting, test, users, type Session } from './observe'

// Never include password values in Playwright step names or assertion diffs.
async function enter(input: Locator, value: string) {
  const retained = await input.evaluate((element, text) => {
    if (!(element instanceof HTMLInputElement)) return false
    element.value = text
    element.dispatchEvent(new Event('input', { bubbles: true }))
    return element.value === text
  }, value)
  expect(retained).toBe(true)
}

async function blocked({ run }: Session, scope: Page | Locator, action: string, label: string, valid: string,
  extra: string[] = []) {
  const input = field(scope, label)
  // Single-line inputs strip line breaks; null and missing keys are HTTP-only cases too.
  for (const value of ['', ' ', '\t', '\u3000', '\u00a0'.repeat(6), ...extra]) {
    await enter(input, value)
    await run(`${action}：${label}本地拒绝`, [], async () => {
      await button(scope, action).click()
      await expect(scope.getByRole('alert')).toContainText(label)
    })
  }
  await enter(input, valid)
}

function checkWire(page: Page, path: string, expected: Record<string, string>) {
  return page.waitForRequest(request => new URL(request.url()).pathname === path && request.method() !== 'GET')
    .then(request => {
      const body: unknown = request.postDataJSON()
      return typeof body === 'object' && body !== null && Object.keys(body).length === Object.keys(expected).length
        && Object.entries(expected).every(([key, value]) => Reflect.get(body, key) === value)
    })
}

function mixed(bytes: number) {
  const value = ` 汉😀${crypto.randomUUID().repeat(2).slice(0, bytes - 9)} `
  expect(new TextEncoder().encode(value).length).toBe(bytes)
  return value
}

test('登录逐字段拒绝空白与超限；短密码到认证分支，原值发送', async ({ openSession }) => {
  const session = await openSession()
  const { page, run } = session
  const username = 'admin'
  await enter(field(page, '密码'), setting('E2E_PASSWORD'))
  await blocked(session, page, '登录', '用户名', username)
  await blocked(session, page, '登录', '密码', mixed(12), [mixed(73)])
  for (const size of [11, 12, 13, 71, 72]) {
    const password = mixed(size)
    await enter(field(page, '密码'), password)
    const sent = checkWire(page, login, { username, password })
    await run(`登录 ${size} 字节`, [{ method: 'POST', path: login, error: 40102 }], () => button(page, '登录').click())
    expect(await sent).toBe(true)
    await signedOut(page)
  }
  await signIn(session)
})

test('新增与编辑逐字段拦截；原值发送且不误传角色', async ({ openSession }) => {
  const session = await openSession()
  const { page, run } = session
  await signIn(session)
  const dialog = page.getByRole('dialog')
  const options = { method: 'GET', path: `${users}/role-options` }
  const nickname = ' 初始昵称 '
  for (const size of [12, 13, 71, 72]) {
    const username = `${setting('E2E_RUN_ID')}_${size}`
    const password = mixed(size)
    await run('加载新增', [options], () => button(page, '新增用户').click())
    await enter(field(dialog, '用户名'), username)
    await enter(field(dialog, '昵称'), nickname)
    await enter(field(dialog, '密码'), password)
    if (size === 12) {
      await blocked(session, dialog, '保存', '用户名', username)
      await blocked(session, dialog, '保存', '昵称', nickname)
      await blocked(session, dialog, '保存', '密码', password, [' '.repeat(12), mixed(11), mixed(73)])
    }
    const sent = checkWire(page, users, { username, nickname, password })
    const ids = await run(`新增 ${size} 字节`, [{ method: 'POST', path: users }, list()], () => button(dialog, '保存').click())
    expect(await sent).toBe(true)
    await expect(dialog).toHaveCount(0)
    if (size !== 12) continue
    const path = `${users}/${ids.get(users)}`
    const row = page.getByRole('row').filter({ hasText: username })
    await run('加载编辑', [{ method: 'GET', path }, options], () => button(row, '编辑').click())
    await expect(field(dialog, '昵称')).toHaveValue(nickname)
    const edited = ' 已编辑 '
    await blocked(session, dialog, '保存', '昵称', edited)
    const updated = checkWire(page, path, { nickname: edited })
    await run('编辑昵称', [{ method: 'PUT', path }, list()], () => button(dialog, '保存').click())
    expect(await updated).toBe(true)
    await expect(row).toContainText('已编辑')
  }
})
