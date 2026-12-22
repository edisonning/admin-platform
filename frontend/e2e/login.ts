import { expect, type Locator, type Page } from '@playwright/test'
import { bootstrap, login, setting, type Session } from './observe'

export const button = (scope: Page | Locator, name: string) => scope.getByRole('button', { name, exact: true })
export const field = (scope: Page | Locator, name: string) => scope.getByLabel(name, { exact: true })
export const heading = (page: Page) => page.getByRole('heading', { name: '用户管理', level: 1 })

export async function password(scope: Page | Locator, valid = true) {
  const input = field(scope, '密码')
  await expect(input).toHaveAttribute('type', 'password')
  await expect(input).toBeEditable()
  // Playwright includes the value in the title of a fill() or keyboard.insertText() step.
  await input.evaluate((element, value) => {
    if (!(element instanceof HTMLInputElement)) throw new Error('Expected a password input')
    element.value = value
    element.dispatchEvent(new Event('input', { bubbles: true }))
  }, valid ? setting('E2E_PASSWORD') : crypto.randomUUID())
}

export async function signedOut(page: Page) {
  await expect(button(page, '登录')).toBeVisible()
  await expect(heading(page)).toHaveCount(0)
  expect(await page.evaluate(() => sessionStorage.getItem('session.token') === null)).toBe(true)
}

export async function signIn({ page, run }: Session, username = 'admin') {
  await field(page, '用户名').fill(username)
  await password(page)
  const ids = await run('登录并加载本人、菜单、用户列表', [{ method: 'POST', path: login }, ...bootstrap],
    () => button(page, '登录').click())
  await expect(page).toHaveURL(new URL('/system/user', page.url()).href)
  await expect(heading(page)).toBeVisible()
  const id = ids.get('/api/v1/auth/me')
  if (!id) throw new Error('Missing authenticated ID')
  return id
}
