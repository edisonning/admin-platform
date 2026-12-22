<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElButton } from 'element-plus/es/components/button/index'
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
        <form novalidate @submit.prevent="login">
          <label for="username">用户名</label>
          <input id="username" v-model="username" name="username" autocomplete="username"
            placeholder="请输入用户名" required :disabled="busy">
          <label for="password">密码</label>
          <input id="password" v-model="password" type="password" name="password" autocomplete="current-password"
            placeholder="请输入密码" required :disabled="busy">
          <div v-if="error" role="alert" class="offline">{{ error }}</div>
          <ElButton type="primary" native-type="submit" size="large" :loading="busy" :disabled="busy">登录</ElButton>
        </form>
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
form { display: grid; gap: 8px; margin: 24px 0 12px; }
label { font-size: 14px; font-weight: 600; }
input {
  width: 100%;
  min-width: 0;
  height: 46px;
  padding: 0 14px;
  border: 1px solid #c9d7de;
  border-radius: 10px;
  background: #fbfdfe;
  color: inherit;
  font: inherit;
}
input:focus { outline: 3px solid #08776f20; border-color: var(--el-color-primary); }
input + label { margin-top: 10px; }
[role="alert"] { font-size: 14px; overflow-wrap: anywhere; }
form .el-button { margin-top: 16px; }
.access .probe { color: #546a77; font-size: 14px; min-height: 36px; }
.status { min-height: 28px; padding-top: 4px; text-align: center; }
@media (max-width: 720px) {
  .access { padding: 28px 24px 12px; }
  .brand { position: relative; z-index: 1; }
}
</style>
