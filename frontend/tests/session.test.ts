import { createPinia } from 'pinia'
import { beforeEach, expect, it, vi } from 'vitest'
import { computed, watchEffect } from 'vue'
import { createMemoryHistory } from 'vue-router'
import type { components } from '@/api/generated/openapi'
import { createAppRouter } from '@/router'
import { defineSessionStore } from '@/stores/session'

type User = components['schemas']['CurrentUserVO']
const user: User = {
  id: '1', username: 'admin', nickname: 'Alice', roles: [], permissions: ['user:add'],
}
const menu = { id: '1', routeName: 'SystemUser', title: '用户管理' }

function pendingIdentity() {
  let finish: (value: User) => void = () => { throw new Error('me not requested') }
  const request = () => new Promise<User>(resolve => { finish = resolve })
  return { request, complete: () => finish(user) }
}

function setup() {
  const api = {
    me: vi.fn<() => Promise<User>>().mockResolvedValue(user),
    menus: vi.fn<() => Promise<components['schemas']['MenuVO'][]>>().mockResolvedValue([menu]),
    logout: vi.fn<() => Promise<boolean>>().mockResolvedValue(true),
  }
  const session = defineSessionStore(api)(createPinia())
  const router = createAppRouter(session, createMemoryHistory())
  return { api, session, router, route: router.currentRoute }
}

beforeEach(() => {
  sessionStorage.clear()
  localStorage.clear()
})

it('restores only the tab token, then shares identity and menu loading before matching the deep link', async () => {
  const first = setup()
  first.session.setToken('token')
  await first.router.push('/')
  expect(first.route.value.path).toBe('/system/user')
  expect(localStorage.length).toBe(0)
  expect(sessionStorage.getItem('session.token')).toBe('token')

  const { session, api, router, route } = setup()
  expect(session.token).toBe('token')
  const allowed = computed(() => session.can('user:add'))
  expect(allowed.value).toBe(false)
  expect(router.hasRoute('SystemUser')).toBe(false)
  const pending = pendingIdentity()
  api.me.mockImplementationOnce(pending.request)
  const loading = session.initialize()
  const concurrent = session.initialize()
  expect(api.me).toHaveBeenCalledOnce()
  expect(api.menus).toHaveBeenCalledOnce()
  const deepLink = '/system/user?page=2#list'
  const navigation = router.push(deepLink)
  pending.complete()
  await Promise.all([loading, concurrent, navigation])
  expect(api.me).toHaveBeenCalledOnce()
  expect(api.menus).toHaveBeenCalledOnce()
  expect(route.value.name).toBe('SystemUser')
  expect(route.value.fullPath).toBe(deepLink)
  expect(allowed.value).toBe(true)
  expect(session.can('user')).toBe(false)
  expect(session.can('user:delete')).toBe(false)
  session.clear()
  expect(allowed.value).toBe(false)
  expect(session.user).toBeNull()
  expect(session.menus).toEqual([])
  expect(router.hasRoute('SystemUser')).toBe(false)
  expect(setup().session.token).toBeNull()
})

it('returns to an internal deep link after login without loading private data as a guest', async () => {
  const { session, api, router, route } = setup()
  const target = '/system/user?page=2#list'
  await router.push(target)
  expect(route.value.path).toBe('/login')
  expect(route.value.query.redirect).toBe(target)
  expect(api.me).not.toHaveBeenCalled()
  session.setToken('token')
  await router.replace({ path: '/login', query: { redirect: target }, force: true })
  expect(route.value.fullPath).toBe(target)
})

it.each(['//example.com', 'https://example.com', '/\\example.com', '/%2fexample.com', '/login?redirect=/login', ['/', '/404']].map(redirect => ({ redirect })))(
  'falls back to the authorized home for unsafe redirect $redirect', async ({ redirect }) => {
    const { session, router, route } = setup()
    session.setToken('token')
    await router.push({ path: '/login', query: { redirect } })
    expect(route.value.path).toBe('/system/user')
  },
)

it('makes the menu available on the first layout render with identity', async () => {
  const { session, router } = setup()
  const titles: unknown[] = []
  const stop = watchEffect(() => {
    if (session.user) titles.push(...router.getRoutes().map(record => record.meta.title).filter(Boolean))
  })
  session.setToken('token')
  await router.push('/')
  stop()
  expect(titles).toEqual([menu.title])
})

it('does not redirect to 403 over a concurrent 401 login redirect', async () => {
  const { session, api, router, route } = setup()
  session.setToken('expired')
  api.me.mockImplementationOnce(async () => {
    await Promise.resolve()
    session.clear()
    await router.replace('/login')
    throw new Error('expired')
  })
  await router.push('/system/user')
  expect(route.value.path).toBe('/login')
  expect(session.user).toBeNull()
  expect(router.hasRoute('SystemUser')).toBe(false)
})

it('only installs the local SystemUser route once and removes it synchronously on account switch', async () => {
  const { session, api, router, route } = setup()
  api.menus.mockResolvedValueOnce([menu, menu, { ...menu, routeName: 'constructor' }])
  session.setToken('one')
  await router.push('/system/user')
  expect(router.getRoutes().filter(record => record.name === 'SystemUser')).toMatchObject([
    { path: '/system/user', meta: { title: menu.title } },
  ])
  expect(router.hasRoute('constructor')).toBe(false)
  session.setToken('two')
  expect(router.hasRoute('SystemUser')).toBe(false)
  expect(session.user).toBeNull()
  expect(session.menus).toEqual([])
  expect(session.can('user:add')).toBe(false)
  api.me.mockResolvedValue({ ...user, permissions: [] })
  await router.push('/')
  expect(route.value.path).toBe('/system/user')
  expect(session.can('user:add')).toBe(false)
})

it.each([[], [{ ...menu, routeName: 'Unknown' }]].map(menus => ({ menus })))(
  'denies home and known but unauthorized pages, distinguishing unknown paths: $menus', async ({ menus }) => {
    const { session, api, router, route } = setup()
    api.menus.mockResolvedValue(menus)
    session.setToken('token')
    await router.push('/')
    expect(route.value.path).toBe('/403')
    await router.push('/unknown')
    expect(route.value.path).toBe('/404')
    await router.push('/system/user')
    expect(route.value.path).toBe('/403')
    expect(router.hasRoute('SystemUser')).toBe(false)
    expect(api.me).toHaveBeenCalledOnce()
  },
)

it.each(['me', 'menus'] as const)('fails closed on %s failure and allows an explicit retry', async endpoint => {
  const { session, api, router, route } = setup()
  session.setToken('token')
  api[endpoint].mockRejectedValueOnce(new Error('offline'))
  const target = '/system/user?page=2#list'
  await router.push(target)
  expect(route.value.path).toBe('/unavailable')
  expect(route.value.query.redirect).toBe(target)
  expect(session.user).toBeNull()
  expect(session.menus).toEqual([])
  expect(router.hasRoute('SystemUser')).toBe(false)
  expect(api.me).toHaveBeenCalledOnce()
  await router.push(target)
  expect(route.value.fullPath).toBe(target)
  expect(api.me).toHaveBeenCalledTimes(2)
})

it('a real permission denial still goes to 403 with no private routes', async () => {
  const { session, api, router, route } = setup()
  session.setToken('token')
  api.menus.mockRejectedValueOnce({ status: 403 })
  await router.push('/system/user')
  expect(route.value.path).toBe('/403')
  expect(session.user).toBeNull()
  expect(router.hasRoute('SystemUser')).toBe(false)
})

it('ignores a stale failure without releasing the next account’s pending initialization', async () => {
  const { session, api } = setup()
  session.setToken('old')
  api.me.mockRejectedValueOnce(new Error('expired'))
  const stale = session.initialize()
  session.setToken('new')
  const pending = pendingIdentity()
  api.me.mockImplementationOnce(pending.request)
  const current = session.initialize()
  expect(await stale).toBe(false)
  const concurrent = session.initialize()
  expect(api.me).toHaveBeenCalledTimes(2)
  pending.complete()
  expect(await current).toBe(true)
  expect(await concurrent).toBe(true)
})

it('discards identity and menus arriving after invalidation and a new login', async () => {
  const { session, api, router, route } = setup()
  const pending = pendingIdentity()
  api.me.mockImplementationOnce(pending.request)
  session.setToken('old')
  const stale = session.initialize()
  session.clear()
  session.setToken('new')
  api.me.mockResolvedValue({ ...user, id: '2', permissions: [] })
  api.menus.mockResolvedValue([])
  await router.push('/')
  pending.complete()
  expect(await stale).toBe(false)
  expect(route.value.path).toBe('/403')
  expect(session.user?.id).toBe('2')
  expect(session.can('user:add')).toBe(false)
  expect(session.menus).toEqual([])
  expect(router.hasRoute('SystemUser')).toBe(false)
})

it.each(['success', 'rejected', 'false'])('clears local state on logout: %s', async result => {
  const { session, api, router } = setup()
  session.setToken('token')
  await router.push('/')
  if (result === 'rejected') api.logout.mockRejectedValue(new Error('offline'))
  if (result === 'false') api.logout.mockResolvedValue(false)
  if (result === 'success') await session.logout()
  else await expect(session.logout()).rejects.toThrow()
  expect(api.logout).toHaveBeenCalledOnce()
  expect(session.token).toBeNull()
  expect(session.user).toBeNull()
  expect(session.menus).toEqual([])
  expect(router.hasRoute('SystemUser')).toBe(false)
  expect(setup().session.token).toBeNull()
})

it('does not let a late logout clear the next account', async () => {
  const { session } = setup()
  session.setToken('old')
  const logout = session.logout()
  session.setToken('new')
  await logout
  expect(session.token).toBe('new')
})
