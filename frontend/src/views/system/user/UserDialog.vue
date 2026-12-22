<script setup lang="ts">
import { computed, onMounted, ref, type FormHTMLAttributes } from 'vue'
import { ElButton } from 'element-plus/es/components/button/index'
import { ElCheckbox, ElCheckboxGroup } from 'element-plus/es/components/checkbox/index'
import { ElDialog } from 'element-plus/es/components/dialog/index'
import { ElForm, ElFormItem } from 'element-plus/es/components/form/index'
import { ElInput } from 'element-plus/es/components/input/index'
import { userApi } from '@/api/system/user'
import { useSessionStore } from '@/stores/session'
import { failure, type UserAction } from './users'

const { action } = defineProps<{ action: UserAction }>()
const emit = defineEmits<{ close: []; saved: [] }>()
const session = useSessionStore()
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
function selectRoles(ids: (string | number)[]) {
  if (ids.every(id => typeof id === 'string')) selected.value = ids
}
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
onMounted(initialize)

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
const formAttrs = {
  novalidate: true,
  onSubmit(event: Event) {
    event.preventDefault()
    void submit()
  },
} satisfies FormHTMLAttributes

function cancel() {
  if (!saving.value) emit('close')
}
</script>

<template>
  <ElDialog :model-value="true" :title="title" width="min(460px, calc(100vw - 32px))" align-center
            :append-to-body="false" :show-close="false" :close-on-click-modal="false" :before-close="cancel">
    <ElForm label-position="top" v-bind="formAttrs">
      <p v-if="!allowed" role="alert">无权执行此操作</p>
      <p v-else-if="loading" role="status">正在加载…</p>
      <p v-else-if="loadError" role="alert">{{ loadError }} <ElButton @click="initialize">重试</ElButton></p>
      <template v-else-if="isEditor">
        <ElFormItem label="用户名">
          <ElInput v-if="action.kind === 'add'" v-model="username" name="username" autocomplete="off" placeholder="请输入用户名" />
          <ElInput v-else :model-value="detail?.username" readonly />
        </ElFormItem>
        <ElFormItem label="昵称">
          <ElInput v-model="nickname" name="nickname" autocomplete="off" placeholder="请输入昵称" />
        </ElFormItem>
        <ElFormItem v-if="action.kind === 'add'" label="密码">
          <ElInput v-model="password" name="password" type="password" autocomplete="new-password" aria-describedby="password-hint" />
          <small id="password-hint">12–72 个 UTF-8 字节</small>
        </ElFormItem>
        <ElFormItem v-if="canAssign" label="角色">
          <ElCheckboxGroup v-if="roles.length" :model-value="selected" @update:model-value="selectRoles">
            <ElCheckbox v-for="role in roles" :key="role.id" :value="role.id" :disabled="isSelf && role.code === 'admin'">
              {{ role.name }}
            </ElCheckbox>
          </ElCheckboxGroup>
          <span v-else>暂无可分配角色</span>
        </ElFormItem>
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
        <ElButton :disabled="saving" @click="cancel">{{ action.kind === 'query' ? '关闭' : '取消' }}</ElButton>
        <ElButton v-if="allowed && action.kind !== 'query' && !loadError" native-type="submit"
                  :type="action.kind === 'delete' ? 'danger' : 'primary'" :disabled="loading || saving">
          {{ isEditor ? '保存' : '确认' }}
        </ElButton>
      </footer>
    </ElForm>
  </ElDialog>
</template>

<style scoped>
form { overflow-wrap: anywhere; --muted: var(--el-text-color-regular); }
small { color: var(--muted); }
p { margin: 8px 0 0; color: var(--muted); }
[role=alert] { background: #fff3f3; padding: 10px 12px; border-radius: 8px; color: #ac3439; }
dl { display: grid; grid-template-columns: 72px minmax(0, 1fr); gap: 18px; margin: 0; }
dt { color: var(--muted); }
dd { margin: 0; }
footer { display: flex; justify-content: flex-end; border-top: 1px solid var(--el-border-color-lighter); padding-top: 18px; margin-top: 20px; }
</style>
