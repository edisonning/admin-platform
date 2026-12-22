<script setup lang="ts">
import { computed, ref, watch, type FormHTMLAttributes } from 'vue'
import { ElButton } from 'element-plus/es/components/button/index'
import { ElForm, ElFormItem } from 'element-plus/es/components/form/index'
import { ElInput } from 'element-plus/es/components/input/index'
import { ElPagination } from 'element-plus/es/components/pagination/index'
import { ElOption, ElSelect } from 'element-plus/es/components/select/index'
import { ElTable, ElTableColumn as TableColumn } from 'element-plus/es/components/table/index'
import { ElTag } from 'element-plus/es/components/tag/index'
import { userApi, type User, type UserQuery } from '@/api/system/user'
import { useSessionStore } from '@/stores/session'
import UserDialog from './UserDialog.vue'
import { failure, type UserAction } from './users'

defineOptions({ name: 'SystemUserPage' })

const ElTableColumn = TableColumn<User>
const session = useSessionStore()
const canList = computed(() => session.can('system:user:list'))
const canQuery = computed(() => session.can('system:user:query'))
const action = ref<UserAction>()
const username = ref('')
const enabled = ref<boolean | 'all'>('all')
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
const pageCount = computed(() => Number(pages(page.value?.total ?? '0')))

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
  filters = { username: username.value || undefined, enabled: enabled.value === 'all' ? undefined : enabled.value }
  void load(1)
}
const filterAttrs = {
  'aria-label': '筛选用户',
  onSubmit(event: Event) {
    event.preventDefault()
    search()
  },
} satisfies FormHTMLAttributes

function reset() {
  username.value = ''
  enabled.value = 'all'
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
    <ElForm v-if="canList" class="panel filters" v-bind="filterAttrs">
      <ElFormItem label="用户名" for="user-filter">
        <ElInput id="user-filter" v-model="username" name="filter" placeholder="请输入用户名" :maxlength="64" clearable />
      </ElFormItem>
      <ElFormItem label="状态" for="status-filter">
        <ElSelect id="status-filter" v-model="enabled" aria-label="状态">
          <ElOption label="全部" value="all" />
          <ElOption label="启用" :value="true" />
          <ElOption label="停用" :value="false" />
        </ElSelect>
      </ElFormItem>
      <div class="filter-actions">
        <ElButton type="primary" native-type="submit">
          <svg aria-hidden="true" viewBox="0 0 16 16"><circle cx="6.5" cy="6.5" r="4.8"/><path d="m10 10 4 4"/></svg>查询
        </ElButton>
        <ElButton @click="reset">
          <svg aria-hidden="true" viewBox="0 0 16 16"><path d="M2 2v4h4M2 6a6 6 0 1 1 .4 5"/></svg>重置
        </ElButton>
      </div>
    </ElForm>
    <div class="panel">
      <header>
        <h1>用户管理</h1>
        <ElButton v-if="session.can('system:user:add')" type="primary" @click="action = { kind: 'add' }">
          <svg aria-hidden="true" viewBox="0 0 16 16"><path d="M8 2v12M2 8h12"/></svg>新增用户
        </ElButton>
      </header>
      <template v-if="canList">
        <div class="scroll" :aria-busy="loading" tabindex="0" role="region" aria-label="用户列表滚动区域">
          <ElTable :data="loading || error ? [] : page?.records" row-key="id" aria-label="用户列表">
            <ElTableColumn label="用户名" min-width="200">
              <template #default="{ row }">
                <div class="identity">
                  <span class="avatar" aria-hidden="true">{{ row.username.slice(0, 1).toUpperCase() }}</span>
                  <strong>{{ row.username }}</strong>
                  <ElTag v-if="row.id === session.user?.id" size="small" aria-hidden="true">本人</ElTag>
                </div>
              </template>
            </ElTableColumn>
            <ElTableColumn prop="nickname" label="昵称" min-width="140" />
            <ElTableColumn label="状态" min-width="100">
              <template #default="{ row }">
                <ElTag :type="row.enabled ? 'success' : 'info'" effect="light" round>
                  {{ row.enabled ? '启用' : '停用' }}
                </ElTag>
              </template>
            </ElTableColumn>
            <ElTableColumn label="操作" width="220">
              <template #default="{ row }">
                <ElButton v-if="canQuery" link type="primary" @click="action = { kind: 'query', user: row }">详情</ElButton>
                <ElButton v-if="canQuery && session.can('system:user:edit')" link type="primary"
                          @click="action = { kind: 'edit', user: row }">编辑</ElButton>
                <ElButton v-if="session.can('system:user:status')" link type="primary"
                          :disabled="row.enabled && row.id === session.user?.id"
                          @click="action = { kind: 'status', user: row }">{{ row.enabled ? '停用' : '启用' }}</ElButton>
                <ElButton v-if="session.can('system:user:delete')" link type="danger" :disabled="row.id === session.user?.id"
                          @click="action = { kind: 'delete', user: row }">删除</ElButton>
              </template>
            </ElTableColumn>
            <template #empty>
              <span v-if="loading" role="status">正在加载用户…</span>
              <div v-else-if="error" role="alert">{{ error }} <ElButton link type="primary" @click="load(pageNum)">重试</ElButton></div>
              <span v-else>暂无用户数据</span>
            </template>
          </ElTable>
        </div>
        <footer>
          <span v-if="page && !loading && !error">共 {{ page.total }} 条</span>
          <ElSelect v-model="pageSize" aria-label="每页条数" @change="load(1)">
            <ElOption v-for="size in [10, 20, 50, 100, 200]" :key="size" :label="`${size} 条/页`" :value="size" />
          </ElSelect>
          <ElPagination background layout="prev, pager, next" :current-page="pageNum" :page-count="pageCount"
                        :pager-count="5" :disabled="loading" @update:current-page="load" />
        </footer>
      </template>
      <div v-else class="notice-line">当前账号没有查看用户列表的权限。</div>
    </div>
    <UserDialog v-if="action" :action="action" @close="action = undefined" @saved="refresh" />
  </section>
</template>

<style scoped>
.panel { background: white; border: 1px solid var(--el-border-color-lighter); border-radius: 10px; overflow: hidden; }
header, .filters, footer, .identity, .filter-actions, h1 { display: flex; align-items: center; }
header { justify-content: space-between; padding: 18px 22px; }
h1 { gap: 10px; font-weight: 650; font-size: 18px; }
h1::before { content: ''; width: 4px; height: 18px; border-radius: 2px; background: var(--el-color-primary); }
svg { width: 15px; height: 15px; margin-right: 6px; fill: none; stroke: currentColor; stroke-width: 1.6; stroke-linecap: round; }
.filters { flex-wrap: wrap; gap: 16px 28px; margin-bottom: 16px; padding: 22px; }
.filters .el-form-item { margin: 0; }
.filters .el-input { width: clamp(160px, 18vw, 280px); }
.filters .el-select { width: 160px; }
.filter-actions { margin-left: auto; }
.scroll { overflow-x: auto; }
.el-table { min-width: 680px; --el-table-header-bg-color: #f5f7fa; --el-table-header-text-color: #526278; }
.el-table :deep(.cell) { padding-inline: 20px; }
.el-table :deep(.el-table__cell) { padding-block: 12px; }
.el-table :deep(.el-button + .el-button) { margin-left: 8px; }
.identity { gap: 10px; }
.identity .avatar { width: 30px; height: 30px; font-size: 13px; }
.identity strong { font-weight: 550; min-width: 0; overflow-wrap: anywhere; }
[role=alert] { color: var(--el-color-danger); }
.notice-line { text-align: center; padding: 60px 16px; color: var(--el-text-color-secondary); }
footer { flex-wrap: wrap; justify-content: flex-end; gap: 12px; padding: 16px 20px; color: var(--el-text-color-regular); }
footer span { margin-right: auto; }
footer .el-select { width: 115px; }
@media (max-width: 760px) {
  .filters, footer, header { padding: 14px; }
  .filters { gap: 12px; }
  .filters .el-form-item, .filter-actions, .filters .el-input, .filters .el-select { width: 100%; }
  .filters :deep(.el-form-item__label) { width: 56px; }
  .filter-actions .el-button { flex: 1; }
  footer .el-pagination { justify-content: center; width: 100%; --el-pagination-button-width: 28px; }
  footer :deep(.el-pagination.is-background :is(.btn-prev, .btn-next, .el-pager li)) { margin: 0 2px; }
}
</style>
