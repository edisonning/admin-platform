<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { userApi, type UserQuery } from '@/api/system/user'
import { useSessionStore } from '@/stores/session'
import UserDialog from './UserDialog.vue'
import { failure, type UserAction } from './users'

defineOptions({ name: 'SystemUserPage' })

const session = useSessionStore()
const canList = computed(() => session.can('system:user:list'))
const canQuery = computed(() => session.can('system:user:query'))
const action = ref<UserAction>()
const username = ref('')
const enabled = ref('')
let filters: UserQuery = {}
const pageNum = ref(1)
const pageSize = ref(20)
const page = ref<Awaited<ReturnType<typeof userApi.list>>>()
const loading = ref(false)
const error = ref('')
let sequence = 0

function pages(total: string) {
  const size = BigInt(pageSize.value)
  return (BigInt(total) + size - 1n) / size || 1n
}
const pageCount = computed(() => pages(page.value?.total ?? '0'))

async function load(num: number) {
  if (!canList.value) return
  const current = ++sequence
  loading.value = true
  error.value = ''
  pageNum.value = num
  try {
    const result = await userApi.list({ ...filters, pageNum: num, pageSize: pageSize.value })
    if (current !== sequence) return
    const last = pages(result.total)
    if (num > last) return load(Number(last))
    page.value = result
  } catch (cause) {
    if (current === sequence) error.value = failure(cause)
  } finally {
    if (current === sequence) loading.value = false
  }
}

function search() {
  filters = { username: username.value || undefined, enabled: enabled.value === '' ? undefined : enabled.value === 'true' }
  void load(1)
}
function reset() {
  username.value = ''
  enabled.value = ''
  search()
}
function refresh() {
  const back = action.value?.kind === 'delete' && page.value?.records.length === 1 && pageNum.value > 1
  action.value = undefined
  void load(back ? pageNum.value - 1 : pageNum.value)
}
watch([canList, () => session.user?.id], () => {
  sequence++
  action.value = undefined
  page.value = undefined
  pageSize.value = 20
  reset()
}, { immediate: true })
</script>

<template>
  <section class="users">
    <header>
      <h1>用户管理</h1>
      <button v-if="session.can('system:user:add')" class="primary add" @click="action = { kind: 'add' }">
        <svg aria-hidden="true" viewBox="0 0 16 16"><path d="M8 2v12M2 8h12" /></svg>新增用户
      </button>
    </header>
    <div v-if="canList" class="panel">
      <form @submit.prevent="search">
        <label>用户名<input v-model="username" name="filter" placeholder="请输入用户名" maxlength="64"></label>
        <label>状态<select v-model="enabled" aria-label="状态" name="enabled">
          <option value="">全部</option><option value="true">启用</option><option value="false">停用</option>
        </select></label>
        <button class="primary">查询</button>
        <button type="button" @click="reset">重置</button>
      </form>
      <div class="scroll" :aria-busy="loading">
        <table>
          <thead><tr><th>用户名</th><th>昵称</th><th>状态</th><th>操作</th></tr></thead>
          <tbody v-if="!loading && !error && page?.records.length">
            <tr v-for="user in page.records" :key="user.id">
              <td><strong>{{ user.username }}</strong><small v-if="user.id === session.user?.id" aria-hidden="true">本人</small></td>
              <td>{{ user.nickname }}</td>
              <td><span class="badge" :class="{ active: user.enabled }">{{ user.enabled ? '启用' : '停用' }}</span></td>
              <td><div class="actions">
                <button v-if="canQuery" @click="action = { kind: 'query', user }">详情</button>
                <button v-if="canQuery && session.can('system:user:edit')" @click="action = { kind: 'edit', user }">编辑</button>
                <button v-if="session.can('system:user:status')" :disabled="user.enabled && user.id === session.user?.id"
                        @click="action = { kind: 'status', user }">{{ user.enabled ? '停用' : '启用' }}</button>
                <button v-if="session.can('system:user:delete')" class="danger" :disabled="user.id === session.user?.id"
                        @click="action = { kind: 'delete', user }">删除</button>
              </div></td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-if="loading" role="status" class="notice-line">正在加载用户…</div>
      <div v-else-if="error" role="alert" class="notice-line danger">{{ error }} <button @click="load(pageNum)">重试</button></div>
      <div v-else-if="!page?.records.length" class="notice-line">暂无用户数据</div>
      <footer>
        <span v-if="page && !loading && !error">共 {{ page.total }} 条</span>
        <select v-model.number="pageSize" name="size" aria-label="每页条数" @change="load(1)">
          <option v-for="size in [10, 20, 50, 100, 200]" :key="size" :value="size">{{ size }} 条/页</option>
        </select>
        <button :disabled="loading || pageNum <= 1" @click="load(pageNum - 1)">上一页</button>
        <span>{{ pageNum }} / {{ pageCount }}</span>
        <button :disabled="loading || pageNum >= pageCount" @click="load(pageNum + 1)">下一页</button>
      </footer>
    </div>
    <div v-else class="panel notice-line">当前账号没有查看用户列表的权限。</div>
    <UserDialog v-if="action" :action="action" @close="action = undefined" @saved="refresh" />
  </section>
</template>

<style scoped>
.users { --line: #e4ebef; --muted: #58707e; --brand: var(--el-color-primary); font-size: 14px; min-width: 0; }
header, form, footer, .actions, label { display: flex; align-items: center; gap: 10px; }
header { justify-content: space-between; margin-bottom: 22px; }
h1 { font-size: clamp(22px, 3vw, 27px); }
.users :deep(button), .users :deep(input:not([type=checkbox])), select {
  border: 1px solid #cddae1; border-radius: 8px; background: white; color: inherit;
  font: inherit; min-height: 38px; padding: 7px 13px; transition: border-color .16s, background .16s;
}
.users :deep(button), select { cursor: pointer; white-space: nowrap; }
.users :deep(button:hover:not(:disabled)) { color: var(--brand); border-color: var(--brand); background: #f2fbfa; }
.users :deep(button:disabled) { color: #97a7b0; cursor: not-allowed; }
.users :deep(:focus-visible) { outline: 3px solid #08776f33; outline-offset: 1px; }
.users :deep(button.primary) { color: white; border-color: transparent; background: var(--brand); padding-inline: 19px; font-weight: 550; }
.users :deep(button.primary:hover:not(:disabled)) { color: white; background: var(--el-color-primary-dark-2); border-color: transparent; }
.users :deep(button.primary:disabled) { opacity: .6; }
.add { display: flex; align-items: center; gap: 7px; box-shadow: 0 3px 7px #07615c18; }
.add svg { width: 16px; stroke: currentColor; stroke-width: 1.7; stroke-linecap: round; }
.panel { background: white; border-radius: 16px; border: 1px solid var(--line); box-shadow: 0 5px 22px #183e5106; overflow: hidden; }
form { flex-wrap: wrap; padding: 22px 24px; }
label { margin-right: 10px; }
input { width: clamp(160px, 20vw, 260px); }
select { min-width: 112px; }
.scroll { overflow-x: auto; }
table { width: 100%; border-collapse: collapse; text-align: left; }
th, td { padding: 13px 24px; border-bottom: 1px solid var(--line); }
th { background: #f5f8fa; color: var(--muted); font-size: 13px; font-weight: 550; white-space: nowrap; }
td:first-child, td:nth-child(2) { min-width: 130px; max-width: 320px; overflow-wrap: anywhere; }
strong { font-weight: 580; }
small { display: inline-block; margin-left: 8px; color: var(--muted); font-size: 12px; }
tbody tr:hover { background: #f8fbfc; }
.badge { display: inline-flex; gap: 6px; align-items: center; padding: 4px 10px; border-radius: 20px; color: #647380; background: #eff3f6; white-space: nowrap; font-size: 12px; }
.badge::before { content: ''; width: 6px; height: 6px; background: currentColor; border-radius: 50%; }
.active { color: #057465; background: #e5f7f0; }
.actions { gap: 16px; }
.users .actions button { background: none; padding: 4px 0; border: 0; color: var(--brand); min-height: 30px; }
.users .actions button:disabled { color: #99abb5; }
.users .actions button:hover:not(:disabled) { text-decoration: underline; text-underline-offset: 4px; background: transparent; }
.notice-line { text-align: center; padding: 60px 16px; color: var(--muted); }
.users .danger, .users .actions .danger:not(:disabled) { color: #b73b40; }
footer { flex-wrap: wrap; justify-content: flex-end; padding: 17px 24px; color: var(--muted); font-size: 13px; }
footer span:first-child { margin-right: auto; }
footer select, .users footer button { min-height: 33px; min-width: 0; padding: 6px 10px; }
@media (max-width: 760px) {
  form, footer { padding: 16px; }
  label { width: 100%; margin: 0 0 4px; }
  label input, label select { width: calc(100% - 58px); margin-left: auto; }
  th, td { padding-inline: 16px; }
  footer { gap: 7px; }
}
</style>
