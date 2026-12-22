import { createPinia } from 'pinia'
import { expect, it, onTestFinished } from 'vitest'
import { createApp } from 'vue'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import { createAppRouter } from '@/router'
import { useSessionStore } from '@/stores/session'

it('访客可以通过 404 标题定位提示区域并找到返回首页的链接', async () => {
  const pinia = createPinia()
  const router = createAppRouter(useSessionStore(pinia), createMemoryHistory())
  await router.push('/404')
  const root = document.createElement('div')
  const app = createApp(App).use(pinia).use(router)
  app.mount(root)
  onTestFinished(() => app.unmount())

  const notice = root.querySelector('section[aria-labelledby]')
  const heading = notice?.querySelector('h1')
  expect(heading?.textContent).toMatch(/404\s*页面不存在/)
  expect(heading?.id).toBeTruthy()
  expect(notice?.getAttribute('aria-labelledby')).toBe(heading?.id)
  expect(notice?.querySelector('p')?.textContent).toContain('检查网址')
  expect(notice?.querySelector('a[href="/"]')?.textContent).toBe('返回首页')
})
