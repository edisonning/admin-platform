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
  <header class="topbar">
    <div class="brand"><img src="/mark.svg" alt="">管理平台</div>
    <nav aria-label="主导航">
      <RouterLink v-for="link in links" :key="link.path" :to="link.path">{{ link.meta.title }}</RouterLink>
    </nav>
    <span>{{ session.user?.nickname }}</span>
    <ElButton :loading="signingOut" @click="signOut">退出登录</ElButton>
  </header>
  <main class="workspace"><slot /></main>
</template>
