<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { ElButton } from 'element-plus/es/components/button/index'
import { ElMessage } from 'element-plus/es/components/message/index'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
const router = useRouter()
const links = computed(() => session.user
  ? router.getRoutes().filter(route => typeof route.meta.title === 'string')
  : [])
const current = computed(() => links.value.find(link => link.name === router.currentRoute.value.name))
const collapsed = ref(false)
const mobileOpen = ref(false)
const mobileToggle = ref<HTMLButtonElement>()

function closeNavigation() {
  if (!mobileOpen.value) return
  mobileOpen.value = false
  mobileToggle.value?.focus()
}

const signingOut = ref(false)

async function signOut() {
  signingOut.value = true
  try {
    if (!await session.logout()) return
  } catch {
    if (!session.token) ElMessage.error('未能确认服务端退出，已清除本地会话')
  } finally {
    signingOut.value = false
  }
  if (!session.token) await router.replace('/login')
}
</script>

<template>
  <div class="admin-shell" :class="{ collapsed }">
    <aside class="sidebar" @keydown.esc="closeNavigation">
      <button ref="mobileToggle" class="mobile-toggle" aria-label="切换导航" aria-controls="admin-nav"
              :aria-expanded="mobileOpen" @click="mobileOpen = !mobileOpen">
        <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M3 5h18M3 12h18M3 19h18"/></svg>
      </button>
      <div class="brand"><img src="/mark.svg" alt="管理平台"><span aria-hidden="true">管理平台</span></div>
      <nav id="admin-nav" aria-label="主导航" :class="{ open: mobileOpen }">
        <div v-if="links.length" class="group-title">系统管理</div>
        <RouterLink v-for="link in links" :key="link.path" :to="link.path" @click="closeNavigation"
                    :aria-label="String(link.meta.title)" :title="String(link.meta.title)">
          <svg aria-hidden="true" viewBox="0 0 24 24">
            <circle cx="9" cy="8" r="3.5"/><path d="M2.5 20v-1a5 5 0 0 1 5-5h3a5 5 0 0 1 5 5v1M16 5a3.5 3.5 0 0 1 0 6.5M18 14a5 5 0 0 1 3.5 5v1"/>
          </svg>
          <span>{{ link.meta.title }}</span>
        </RouterLink>
      </nav>
      <button class="rail-toggle" aria-controls="admin-nav" :aria-expanded="!collapsed"
              :aria-label="collapsed ? '展开侧栏' : '收起侧栏'" @click="collapsed = !collapsed">
        <svg aria-hidden="true" viewBox="0 0 24 24">
          <rect x="3" y="4" width="18" height="16" rx="2"/><path d="M10 4v16m6-11-3 3 3 3"/>
        </svg>
        <span>收起侧栏</span>
      </button>
    </aside>
    <div class="admin-body">
      <header class="topbar">
        <div v-if="current" class="crumbs" role="group" aria-label="面包屑">
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M3 3h7v7H3zm11 0h7v7h-7zM3 14h7v7H3zm11 0h7v7h-7z"/></svg>
          系统管理 <span aria-hidden="true">/</span> <strong>{{ current.meta.title }}</strong>
        </div>
        <div class="account" v-if="session.user">
          <span class="avatar" aria-hidden="true">{{ Array.from(session.user.nickname)[0] }}</span>
          <span class="nickname">{{ session.user.nickname }}</span>
        </div>
        <ElButton text :loading="signingOut" @click="signOut">
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M10 4H4v16h6m-1-8h12m-5-5 5 5-5 5"/></svg>退出登录
        </ElButton>
      </header>
      <main class="workspace"><slot /></main>
    </div>
  </div>
</template>
