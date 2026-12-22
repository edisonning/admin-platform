import { expect } from '@playwright/test'
import { button, field, signIn } from './login'
import { test } from './observe'

test('切换侧栏和窄屏导航不丢失筛选条件，横向滚动仅在列表内', async ({ openSession }) => {
  const session = await openSession()
  const { page, run } = session
  await signIn(session)
  const menu = page.getByRole('navigation', { name: '主导航' })
  const current = menu.getByRole('link', { name: '用户管理' })
  const filter = field(page, '用户名')
  const width = () => page.getByRole('main').evaluate(element => element.clientWidth)
  await run('收起并展开侧栏', [], async () => {
    await filter.fill('admin')
    const before = await width()
    await button(page, '收起侧栏').click()
    await expect(current).toHaveAttribute('aria-current', 'page')
    expect(await width()).toBeGreaterThan(before)
    await button(page, '展开侧栏').click()
    expect(await width()).toBe(before)
  })
  await run('窄屏通过键盘收起导航', [], async () => {
    await page.setViewportSize({ width: 375, height: 812 })
    const toggle = button(page, '切换导航')
    await expect(menu).toBeHidden()
    await toggle.click()
    await expect(current).toBeVisible()
    await current.press('Escape')
    await expect(menu).toBeHidden()
    await expect(toggle).toBeFocused()
    await expect(filter).toHaveValue('admin')
    const region = page.getByRole('region', { name: '用户列表滚动区域' })
    expect(await region.evaluate(el => el.scrollWidth > el.clientWidth)).toBe(true)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(375)
  })
})
