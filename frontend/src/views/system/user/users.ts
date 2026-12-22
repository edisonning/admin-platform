import type { User } from '@/api/system/user'

export type UserAction = { kind: 'add' } | { kind: 'query' | 'edit' | 'status' | 'delete'; user: User }

export function failure(error: unknown) {
  if (!(error instanceof Error)) return '请求失败，请稍后再试'
  let message = error.message
  if ('status' in error && error.status === 403) message = '无权执行此操作'
  if ('code' in error) {
    switch (error.code) {
      case 40901: message = '用户名已存在，请更换用户名'; break
      case 40902: message = '重复提交，请先核对操作结果'; break
      case 42901: message = '操作过于频繁，请稍后再试'; break
    }
  }
  return 'traceId' in error && typeof error.traceId === 'string' && error.traceId
    ? `${message}（traceId: ${error.traceId}）` : message
}
