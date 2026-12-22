import { expect } from '@playwright/test'
import { bootstrap, test } from './observe'
import { button, signedOut, signIn } from './login'

test.use({ channel: 'chromium', launchOptions: { ignoreDefaultArgs: ['--disable-back-forward-cache'] } })

test('退出后后退真实命中 BFCache，恢复时不显示上一份文档的用户列表', async ({ openSession }) => {
  const session = await openSession()
  const { page, run } = session
  await signIn(session)
  await run('完整加载受保护文档', bootstrap, () => page.goto(new URL('/system/user?bfcache=1', page.url()).href))
  await expect(page.locator('table tbody tr').first()).toBeVisible()
  const restored: string[] = []
  page.on('console', message => {
    if (message.text().startsWith('bfcache:')) restored.push(message.text())
  })
  await page.evaluate(() => {
    window.addEventListener('pageshow', event => {
      if (event.persisted) console.info(document.querySelector('table')?.getClientRects().length ? 'bfcache:visible' : 'bfcache:hidden')
    })
  })
  await run('打开第二份文档', bootstrap, () => page.goto(new URL('/system/user?history=1', page.url()).href))
  await run('在新文档退出', [{ method: 'POST', path: '/api/v1/auth/logout' }], () => button(page, '退出登录').click())
  await signedOut(page)
  await run('恢复上一份文档', [], () => page.evaluate(() => history.back()))
  await expect.poll(() => restored).toEqual(['bfcache:hidden'])
  await signedOut(page)
})
