import { request } from '@/utils/request'

export function checkHealth() {
  return request('/api/v1/health', 'get')
}
