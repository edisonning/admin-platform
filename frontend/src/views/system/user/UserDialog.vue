<script setup lang="ts">
import { computed, onMounted, ref, useTemplateRef } from 'vue'
import { userApi } from '@/api/system/user'
import { useSessionStore } from '@/stores/session'
import { failure, type UserAction } from './users'

const { action } = defineProps<{ action: UserAction }>()
const emit = defineEmits<{ close: []; saved: [] }>()
const session = useSessionStore()
const dialog = useTemplateRef<HTMLDialogElement>('dialog')
const isSelf = computed(() => action.kind !== 'add' && action.user.id === session.user?.id)
const isEditor = action.kind === 'edit' || action.kind === 'add'
const canAssign = computed(() => isEditor && session.can('system:user:query') && session.user?.roles.includes('admin'))
const allowed = computed(() => {
  if (!session.can(`system:user:${action.kind}`)) return false
  if (action.kind === 'edit') return session.can('system:user:query')
  if (action.kind === 'delete' || (action.kind === 'status' && action.user.enabled)) return !isSelf.value
  return true
})
const title = action.kind === 'status' ? (action.user.enabled ? '停用用户' : '启用用户')
  : { add: '新增用户', edit: '编辑用户', query: '用户详情', delete: '删除用户' }[action.kind]
const username = ref('')
const nickname = ref('')
const password = ref('')
const detail = ref<Awaited<ReturnType<typeof userApi.detail>>>()
const roles = ref<Awaited<ReturnType<typeof userApi.roleOptions>>>([])
const selected = ref<string[]>([])
const loading = ref(false)
const loadError = ref('')
const saving = ref(false)
const error = ref('')

async function initialize() {
  if (!allowed.value) return
  if (action.kind !== 'query' && action.kind !== 'edit' && !canAssign.value) return
  loading.value = true
  loadError.value = ''
  try {
    const [record, options] = await Promise.all([
      action.kind === 'query' || action.kind === 'edit' ? userApi.detail(action.user.id) : undefined,
      canAssign.value ? userApi.roleOptions() : [],
    ])
    detail.value = record
    nickname.value = record?.nickname ?? ''
    selected.value = [...(record?.roleIds ?? [])]
    roles.value = options
  } catch (cause) {
    loadError.value = failure(cause)
  } finally {
    loading.value = false
  }
}
onMounted(() => {
  dialog.value?.showModal()
  void initialize()
})

function validate() {
  if (action.kind === 'add') {
    if (!username.value.trim() || username.value.length > 64) return '请输入 1–64 个字符的用户名'
    const bytes = new TextEncoder().encode(password.value).length
    if (!password.value.trim() || bytes < 12 || bytes > 72) return '密码须为 12–72 个 UTF-8 字节，且不能全为空白'
  }
  if (!nickname.value.trim() || nickname.value.length > 80) return '请输入 1–80 个字符的昵称'
  return ''
}

async function write() {
  if (action.kind === 'status') return userApi.status(action.user.id, { enabled: !action.user.enabled })
  if (action.kind === 'delete') return userApi.remove(action.user.id)
  const original = detail.value?.roleIds ?? []
  const changed = original.length !== selected.value.length || original.some(id => !selected.value.includes(id))
  const fields: Parameters<typeof userApi.update>[1] = { nickname: nickname.value }
  if (canAssign.value && changed) {
    if (isSelf.value && !roles.value.some(role => role.code === 'admin' && selected.value.includes(role.id))) {
      throw new Error('不能移除本人的管理员角色')
    }
    fields.roleIds = selected.value
  }
  if (action.kind === 'edit') return userApi.update(action.user.id, fields)
  if (action.kind === 'add') return userApi.create({ ...fields, username: username.value, password: password.value })
}

async function submit() {
  if (!allowed.value || action.kind === 'query' || loading.value || loadError.value || saving.value) return
  error.value = isEditor ? validate() : ''
  if (error.value) return
  saving.value = true
  try {
    if (!await write()) throw new Error('操作未完成，请核对后重试')
    emit('saved')
  } catch (cause) {
    error.value = failure(cause)
  } finally {
    saving.value = false
  }
}
function cancel() {
  if (!saving.value) emit('close')
}
</script>

<template>
  <dialog ref="dialog" role="dialog" aria-labelledby="dialog-title" @cancel.prevent="cancel">
    <form @submit.prevent="submit">
      <h2 id="dialog-title">{{ title }}</h2>
      <p v-if="!allowed" role="alert">无权执行此操作</p>
      <p v-else-if="loading" role="status">正在加载…</p>
      <p v-else-if="loadError" role="alert">{{ loadError }} <button type="button" @click="initialize">重试</button></p>
      <template v-else-if="isEditor">
        <label v-if="action.kind === 'add'">用户名<input v-model="username" name="username" autocomplete="off" placeholder="请输入用户名"></label>
        <label v-else>用户名<input :value="detail?.username" readonly></label>
        <label>昵称<input v-model="nickname" name="nickname" autocomplete="off" placeholder="请输入昵称"></label>
        <template v-if="action.kind === 'add'">
          <label>密码<input v-model="password" name="password" type="password" autocomplete="new-password" aria-describedby="password-hint"></label>
          <small id="password-hint">12–72 个 UTF-8 字节</small>
        </template>
        <fieldset v-if="canAssign">
          <legend>角色</legend>
          <label v-for="role in roles" :key="role.id">
            <input v-model="selected" type="checkbox" :value="role.id" :disabled="isSelf && role.code === 'admin'">{{ role.name }}
          </label>
          <span v-if="!roles.length">暂无可分配角色</span>
        </fieldset>
      </template>
      <dl v-else-if="action.kind === 'query' && detail">
        <dt>用户名</dt><dd>{{ detail.username }}</dd>
        <dt>昵称</dt><dd>{{ detail.nickname }}</dd>
        <dt>状态</dt><dd>{{ detail.enabled ? '启用' : '停用' }}</dd>
        <dt>用户 ID</dt><dd>{{ detail.id }}</dd>
        <dt>角色 ID</dt><dd>{{ detail.roleIds.join('、') || '未分配' }}</dd>
      </dl>
      <div v-else-if="action.kind === 'delete' || action.kind === 'status'">
        确认{{ title }} <strong>{{ action.user.username }}</strong>？
        <p v-if="action.kind === 'delete'">删除后该用户名仍不可复用。</p>
        <p v-else-if="action.user.enabled">停用后该用户将无法继续访问系统。</p>
      </div>
      <div v-if="error" role="alert">{{ error }}</div>
      <footer>
        <button type="button" :disabled="saving" @click="cancel">{{ action.kind === 'query' ? '关闭' : '取消' }}</button>
        <button v-if="allowed && action.kind !== 'query' && !loadError" class="primary" :class="{ destructive: action.kind === 'delete' }"
                :disabled="loading || saving">{{ isEditor ? '保存' : '确认' }}</button>
      </footer>
    </form>
  </dialog>
</template>

<style scoped>
dialog {
  width: min(460px, calc(100vw - 32px)); padding: 0; color: inherit; border: 0; border-radius: 18px;
  max-height: calc(100svh - 40px); box-shadow: 0 18px 72px #102b4040; overflow-wrap: anywhere;
}
dialog::backdrop { background: #0a233e61; backdrop-filter: blur(2px); }
form { display: grid; gap: 19px; padding: 26px; }
h2 { margin: 0 0 4px; font-size: 20px; }
label { display: grid; gap: 8px; }
input { min-width: 0; accent-color: var(--brand); }
dialog form input[readonly] { background: #f5f8fa; color: var(--muted); }
small { margin-top: -13px; color: var(--muted); }
fieldset { display: flex; flex-wrap: wrap; gap: 12px 22px; margin: 0; border: 0; padding: 0; min-width: 0; }
legend { padding: 0; margin-bottom: 10px; }
fieldset label { display: flex; align-items: center; cursor: pointer; }
input[type=checkbox] { margin: 0; width: 16px; height: 16px; }
p { margin: 8px 0 0; color: var(--muted); }
[role=alert] { background: #fff3f3; padding: 10px 12px; border-radius: 8px; color: #ac3439; }
dl { display: grid; grid-template-columns: 72px minmax(0, 1fr); gap: 18px; margin: 0; }
dt { color: var(--muted); }
dd { margin: 0; }
footer { display: flex; justify-content: flex-end; gap: 10px; border-top: 1px solid var(--line); padding-top: 18px; margin-top: 6px; }
.destructive { --brand: #b73b40; --el-color-primary-dark-2: #97282c; }
</style>
