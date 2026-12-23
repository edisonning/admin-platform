import type { components, operations } from '@/api/generated/openapi'
import { request } from '@/utils/request'

export type User = components['schemas']['UserVO']
export type UserQuery = NonNullable<operations['listUsers']['parameters']['query']>
type CreateUser = components['schemas']['CreateUserDTO']
type UpdateUser = components['schemas']['UpdateUserDTO']
type UserStatus = components['schemas']['UserStatusDTO']

function writeHeader() {
  return { 'Idempotency-Key': crypto.randomUUID() }
}

export const userApi = {
  list: ({ username, enabled, pageNum, pageSize }: UserQuery) =>
    request('/api/v1/system/users', 'get', { query: { username, enabled, pageNum, pageSize } }),
  detail: (id: User['id']) => request('/api/v1/system/users/{id}', 'get', { path: { id } }),
  roleOptions: () => request('/api/v1/system/users/role-options', 'get'),
  create: ({ username, nickname, password, roleIds }: CreateUser) =>
    request('/api/v1/system/users', 'post', { header: writeHeader(), body: { username, nickname, password, roleIds } }),
  update: (id: User['id'], { nickname, roleIds }: UpdateUser) =>
    request('/api/v1/system/users/{id}', 'put', { path: { id }, header: writeHeader(), body: { nickname, roleIds } }),
  status: (id: User['id'], { enabled }: UserStatus) =>
    request('/api/v1/system/users/{id}/status', 'patch', { path: { id }, header: writeHeader(), body: { enabled } }),
  remove: (id: User['id']) =>
    request('/api/v1/system/users/{id}', 'delete', { path: { id }, header: writeHeader() }),
}
