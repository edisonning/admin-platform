import axios from 'axios'
import type { paths } from '@/api/generated/openapi'
import { authenticatedOperations } from '@/api/generated/security'

type Path = keyof paths
type Method<P extends Path> = {
  [M in keyof paths[P]]-?: paths[P][M] extends { responses: object } ? M : never
}[keyof paths[P]] & string

type Json<T> = T extends { content: { 'application/json': infer Value } } ? Value : never
type Responses<Op> = Op extends { responses: infer R } ? { [S in keyof R]: Json<R[S]> } : never
type Success<Op> = Responses<Op> extends { 200: infer Result extends { code: number; data: unknown } }
  ? Result : never

type ParametersOf<Op> = Op extends { parameters: infer Params } ? {
  [K in keyof Params as Params[K] extends undefined ? never : K]: Params[K]
} : never

type Options<Op> = ParametersOf<Op> & (Op extends { requestBody: infer Body }
  ? { body: Json<Body> } : unknown)

// Infer caller keys before an API wrapper narrows the input to its generated shape.
// Plain keyof on a union would only inspect keys shared by every branch.
type InputKeys<T> = T extends unknown ? keyof T : never
type NoExtraKeys<Shape, Input> = Record<Exclude<InputKeys<Input>, keyof Shape>, never>
export type ExactInput<Shape, Input extends Shape> = Input & NoExtraKeys<Shape, Input>

// Check keys on variables as well as object literals, including each parameter group.
type Exact<Shape, Input> = Input & {
  [K in keyof Input]: K extends keyof Shape
    ? NoExtraKeys<NonNullable<Shape[K]>, NonNullable<Input[K]>>
    : never
}
type ArgumentsFor<Shape, Input> = keyof Shape extends never ? []
  : object extends Shape ? [options?: Exact<Shape, Input>] : [options: Exact<Shape, Input>]

interface WireOptions {
  path?: Record<string, string>
  query?: object
  header?: Record<string, string>
  body?: unknown
}

interface RequestConfig {
  getToken: () => string | null
  onUnauthorized: () => void
  notify: (message: string) => void
}

let config: RequestConfig

export function configureRequest(callbacks: RequestConfig) {
  config = callbacks
}

class RequestError extends Error {
  constructor(
    readonly kind: 'network' | 'timeout' | 'http' | 'business',
    message: string,
    readonly status?: number,
    readonly code?: number,
    readonly traceId?: string,
  ) {
    super(message)
  }
}

function responseError(status: number, value: unknown) {
  const result = typeof value === 'object' && value !== null ? value : {}
  const code = 'code' in result && typeof result.code === 'number' ? result.code : undefined
  const message = 'message' in result && typeof result.message === 'string' ? result.message : '请求失败'
  const traceId = 'traceId' in result && typeof result.traceId === 'string' ? result.traceId : undefined
  return new RequestError(status === 200 ? 'business' : 'http', message, status, code, traceId)
}

export async function request<
  P extends Path,
  M extends Method<P>,
  Input extends Options<paths[P][M]> & WireOptions,
>(path: P, method: M, ...args: ArgumentsFor<Options<paths[P][M]>, Input>): Promise<Success<paths[P][M]>['data']> {
  const options: WireOptions | undefined = args[0]
  const url = path.replace(/\{([^}]+)\}/g, (_, key: string) => {
    const value = options?.path?.[key]
    if (value === undefined) throw new Error(`缺少路径参数 ${key}`)
    return encodeURIComponent(value)
  })
  const token = authenticatedOperations.has(`${method} ${path}`) ? config.getToken() : null
  const headers = token ? { ...options?.header, Authorization: `Bearer ${token}` } : options?.header
  let error: RequestError
  try {
    const { status, data } = await axios.request<Success<paths[P][M]>>({
      url, method, headers, params: options?.query, data: options?.body, timeout: 15_000,
    })
    if (status === 200 && data?.code === 0 && 'data' in data) return data.data
    error = responseError(status, data)
  } catch (cause: unknown) {
    const transport = axios.isAxiosError<unknown>(cause) ? cause : undefined
    if (transport?.code === 'ECONNABORTED' || transport?.code === 'ETIMEDOUT') {
      throw new RequestError('timeout', method === 'get' ? '请求超时，请重试' : '请求超时，操作结果未知，请先核对后再操作')
    }
    const response = transport?.response
    error = response ? responseError(response.status, response.data) : new RequestError('network', '网络异常')
  }

  // The callback clears the token synchronously, so concurrent failures become stale.
  if (token && token === config.getToken()) {
    if (error.status === 401) config.onUnauthorized()
    if (error.status === 401 || error.status === 403) {
      const message = error.status === 403 ? '无权访问' : '登录已失效'
      config.notify(error.traceId ? `${message}（traceId: ${error.traceId}）` : message)
    }
  }
  throw error
}
