import { watch } from 'vue'
import { createRouter, createWebHistory, type RouterHistory } from 'vue-router'
import type { useSessionStore } from '@/stores/session'

const userPage = {
  name: 'SystemUser',
  path: '/system/user',
  component: () => import('@/views/system/user/index.vue'),
}

function returnPath(value: unknown) {
  if (typeof value !== 'string') return '/'
  const [path] = value.split(/[?#]/, 1)
  return path === userPage.path || path === '/' ? value : '/'
}

export function createAppRouter(
  session: ReturnType<typeof useSessionStore>,
  history: RouterHistory = createWebHistory(),
) {
  const notFound = () => import('@/views/not-found/index.vue')
  const router = createRouter({
    history,
    routes: [
      { path: '/login', name: 'Login', meta: { public: true }, component: () => import('@/views/login/index.vue') },
      { path: '/403', name: 'Forbidden', meta: { public: true }, component: () => import('@/views/forbidden/index.vue') },
      {
        path: '/unavailable', name: 'Unavailable', meta: { public: true },
        component: () => import('@/views/unavailable/index.vue'),
        props: route => ({ target: returnPath(route.query.redirect), timedOut: route.query.reason === 'timeout' }),
      },
      { path: '/404', name: 'NotFound', meta: { public: true }, component: notFound },
      { path: '/', component: notFound },
      { path: '/:pathMatch(.*)*', component: notFound },
    ],
  })

  // The layout reads getRoutes() when identity changes; route records aren't reactive.
  watch(() => session.user, user => {
    if (router.hasRoute(userPage.name)) router.removeRoute(userPage.name)
    if (!user) return
    const menu = session.menus.find(entry => entry.routeName === userPage.name)
    if (menu) router.addRoute({ ...userPage, meta: { title: menu.title } })
  }, { flush: 'sync', immediate: true })

  router.beforeEach(async to => {
    if (to.name === 'Login' && session.token) return returnPath(to.query.redirect)
    if (to.meta.public) return true
    const token = session.token
    if (!token) return { path: '/login', query: { redirect: returnPath(to.fullPath) } }

    try {
      if (!await session.initialize() || token !== session.token) return false
    } catch (error) {
      if (token !== session.token) return false
      if (error && typeof error === 'object' && 'status' in error && error.status === 403) return '/403'
      const reason = error instanceof Error && 'kind' in error && error.kind === 'timeout' ? 'timeout' : undefined
      return { path: '/unavailable', query: { redirect: returnPath(to.fullPath), reason } }
    }

    const authorized = router.hasRoute(userPage.name)
    if (to.path === '/') return authorized ? userPage.path : '/403'
    if (to.path !== userPage.path) return '/404'
    if (!authorized) return '/403'
    return to.name === userPage.name ? true : to.fullPath
  })

  return router
}
