import type { components } from '@/api/generated/openapi'
import { request } from '@/utils/request'

type Login = components['schemas']['LoginDTO']

export const authApi = {
  login: ({ username, password }: Login) =>
    request('/api/v1/auth/login', 'post', { body: { username, password } }),
  logout: () => request('/api/v1/auth/logout', 'post'),
  me: () => request('/api/v1/auth/me', 'get'),
  menus: () => request('/api/v1/auth/menus', 'get'),
}
