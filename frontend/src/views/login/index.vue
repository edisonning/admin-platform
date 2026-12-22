<script setup lang="ts">
import { computed, onBeforeUnmount, ref, type FormHTMLAttributes, type InputHTMLAttributes } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElButton } from 'element-plus/es/components/button/index'
import { ElForm, ElFormItem } from 'element-plus/es/components/form/index'
import { ElInput } from 'element-plus/es/components/input/index'
import { authApi } from '@/api/auth'
import { useSessionStore } from '@/stores/session'
import { checkHealth } from '@/api/health'

defineOptions({ name: 'LoginPage' })

const session = useSessionStore()
const route = useRoute()
const router = useRouter()
const username = ref('')
const password = ref('')
const submitting = ref(false)
const busy = computed(() => submitting.value || !!session.token)
const error = ref('')
let disposed = false
onBeforeUnmount(() => { disposed = true })

function loginError(cause: unknown) {
  if (!(cause instanceof Error)) return '登录失败，请稍后重试'
  if ('kind' in cause && cause.kind === 'timeout') return '登录超时，结果未知，请检查网络连接后再试'
  const status = 'status' in cause ? cause.status : undefined
  const message = status === 401 ? '账号或密码错误'
    : status === 400 ? '请检查用户名和密码格式'
    : '登录失败，请检查服务连接后重试'
  return 'traceId' in cause && typeof cause.traceId === 'string' && cause.traceId
    ? `${message}（traceId: ${cause.traceId}）` : message
}

async function login() {
  if (busy.value) return
  if (!username.value.trim() || username.value.length > 64) {
    error.value = '请输入 1 至 64 个字符的用户名'
    return
  }
  if (!password.value.trim() || new TextEncoder().encode(password.value).length > 72) {
    error.value = '请输入非空白密码，最多 72 个 UTF-8 字节'
    return
  }
  error.value = ''
  submitting.value = true
  const isCurrent = session.beginLogin()
  try {
    const result = await authApi.login({ username: username.value, password: password.value })
    if (disposed || !isCurrent()) return
    session.setToken(result.token)
    await router.replace({ path: '/login', query: route.query, force: true })
  } catch (cause: unknown) {
    if (!disposed && isCurrent()) error.value = loginError(cause)
  } finally {
    submitting.value = false
  }
}

const formAttrs = {
  novalidate: true,
  onSubmit(event: Event) {
    event.preventDefault()
    void login()
  },
} satisfies FormHTMLAttributes
const inputAttrs = { required: true } satisfies InputHTMLAttributes

const checking = ref(false)
const online = ref<boolean | null>(null)
async function probe() {
  checking.value = true
  online.value = null
  try {
    online.value = (await checkHealth()).status === 'UP'
  } catch {
    online.value = false
  } finally {
    checking.value = false
  }
}
</script>

<template>
  <main class="entry">
    <section class="gateway">
      <div class="cover">
        <div class="brand"><img src="/mark.svg" alt="">Admin Platform</div>
        <img class="illustration" src="/layers.svg" alt="">
      </div>
      <div class="access">
        <span class="eyebrow">管理平台</span>
        <h1>管理员登录</h1>
        <ElForm label-position="top" size="large" v-bind="formAttrs" :disabled="busy">
          <ElFormItem label="用户名" for="username">
            <ElInput id="username" v-model="username" name="username" autocomplete="username"
              placeholder="请输入用户名" v-bind="inputAttrs" />
          </ElFormItem>
          <ElFormItem label="密码" for="password">
            <ElInput id="password" v-model="password" type="password" name="password" autocomplete="current-password"
              placeholder="请输入密码" v-bind="inputAttrs" />
          </ElFormItem>
          <div v-if="error" role="alert" class="offline">{{ error }}</div>
          <ElButton type="primary" native-type="submit" :loading="busy">登录</ElButton>
        </ElForm>
        <ElButton class="probe" text :loading="checking" @click="probe">
          {{ checking ? '正在检查' : '检查服务连接' }}
        </ElButton>
        <div role="status" class="status" :class="{ online, offline: online === false }">
          <template v-if="online !== null">{{ online ? '服务连接正常' : '连接失败，请检查后台服务后重试' }}</template>
        </div>
      </div>
    </section>
  </main>
</template>

<style scoped>
.access { min-width: 0; padding-top: 48px; }
form { margin: 24px 0 12px; }
form :deep(.el-form-item__label) { color: inherit; font-weight: 600; }
form :deep(.el-input__wrapper) {
  min-height: 46px;
  border-radius: 10px;
  background: #fbfdff;
}
form :deep(.el-input__wrapper.is-focus) { outline: 3px solid var(--el-color-primary-light-8); }
[role="alert"] { margin-bottom: 16px; font-size: 14px; overflow-wrap: anywhere; }
form .el-button { margin-top: 6px; font-weight: 600; }
.access .probe { color: #52647b; font-size: 14px; min-height: 36px; }
.status { min-height: 28px; padding-top: 4px; text-align: center; }
@media (max-width: 720px) {
  .access { padding: 28px 24px 12px; }
  .brand { position: relative; z-index: 1; }
}
</style>
