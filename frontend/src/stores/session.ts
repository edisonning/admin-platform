import { defineStore } from 'pinia'
import { ref } from 'vue'
import { authApi } from '@/api/auth'

const tokenKey = 'session.token'

type SessionApi = Pick<typeof authApi, 'me' | 'menus' | 'logout'>

export function defineSessionStore(api: SessionApi) {
  return defineStore('session', () => {
    const token = ref(sessionStorage.getItem(tokenKey))
    const user = ref<Awaited<ReturnType<typeof authApi.me>> | null>(null)
    const menus = ref<Awaited<ReturnType<typeof authApi.menus>>>([])
    const initializing = ref(false)
    let generation = 0
    let loginAttempt = 0
    let loading: Promise<boolean> | undefined

    function beginLogin() {
      const attempt = ++loginAttempt
      return () => attempt === loginAttempt
    }

    function replaceSession(next: string | null) {
      loginAttempt++
      generation++
      loading = undefined
      initializing.value = false
      user.value = null
      menus.value = []
      token.value = next
      if (next === null) sessionStorage.removeItem(tokenKey)
      else sessionStorage.setItem(tokenKey, next)
    }

    function clear() {
      replaceSession(null)
    }

    function setToken(value: string) {
      if (value !== token.value) replaceSession(value || null)
    }

    function can(code: string) {
      return user.value?.permissions.includes(code) ?? false
    }

    async function load(current: number) {
      initializing.value = true
      try {
        const [identity, entries] = await Promise.all([api.me(), api.menus()])
        if (current !== generation) return false
        menus.value = entries
        user.value = identity
        return true
      } catch (error) {
        if (current !== generation) return false
        throw error
      } finally {
        if (current === generation) {
          loading = undefined
          initializing.value = false
        }
      }
    }

    async function initialize() {
      if (!token.value) return false
      if (user.value) return true
      loading ??= load(generation)
      return loading
    }

    async function logout() {
      const current = generation
      try {
        if (!await api.logout()) throw new Error('退出登录失败')
      } catch (error) {
        // A 401 already cleared the session and started its own redirect.
        if (current !== generation) return false
        clear()
        throw error
      }
      if (current !== generation) return false
      clear()
      return true
    }

    return { token, user, menus, initializing, can, beginLogin, setToken, clear, initialize, logout }
  })
}

export const useSessionStore = defineSessionStore(authApi)
