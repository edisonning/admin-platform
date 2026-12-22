import type { components, operations } from '@/api/generated/openapi'
import { request, type ExactInput } from '@/utils/request'

export type User = components['schemas']['UserVO']
export type UserQuery = NonNullable<operations['listUsers']['parameters']['query']>
type CreateUser = components['schemas']['CreateUserDTO']
type UpdateUser = components['schemas']['UpdateUserDTO']
type UserStatus = components['schemas']['UserStatusDTO']

function writeHeader() {
  return { 'Idempotency-Key': crypto.randomUUID() }
}

export const userApi = {
  list: <T extends UserQuery>({ username, enabled, pageNum, pageSize }: ExactInput<UserQuery, T>) =>
    request('/api/v1/system/users', 'get', { query: { username, enabled, pageNum, pageSize } }),
  detail: (id: User['id']) => request('/api/v1/system/users/{id}', 'get', { path: { id } }),
  roleOptions: () => request('/api/v1/system/users/role-options', 'get'),
  create: <T extends CreateUser>({ username, nickname, password, roleIds }: ExactInput<CreateUser, T>) =>
    request('/api/v1/system/users', 'post', { header: writeHeader(), body: { username, nickname, password, roleIds } }),
  update: <T extends UpdateUser>(id: User['id'], { nickname, roleIds }: ExactInput<UpdateUser, T>) =>
    request('/api/v1/system/users/{id}', 'put', { path: { id }, header: writeHeader(), body: { nickname, roleIds } }),
  status: <T extends UserStatus>(id: User['id'], { enabled }: ExactInput<UserStatus, T>) =>
    request('/api/v1/system/users/{id}/status', 'patch', { path: { id }, header: writeHeader(), body: { enabled } }),
  remove: (id: User['id']) =>
    request('/api/v1/system/users/{id}', 'delete', { path: { id }, header: writeHeader() }),
}
