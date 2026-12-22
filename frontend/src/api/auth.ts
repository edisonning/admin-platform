import type { components } from '@/api/generated/openapi'
import { request, type ExactInput } from '@/utils/request'

type Login = components['schemas']['LoginDTO']

export const authApi = {
  login: <T extends Login>({ username, password }: ExactInput<Login, T>) =>
    request('/api/v1/auth/login', 'post', { body: { username, password } }),
  logout: () => request('/api/v1/auth/logout', 'post'),
  me: () => request('/api/v1/auth/me', 'get'),
  menus: () => request('/api/v1/auth/menus', 'get'),
}
