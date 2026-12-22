<script setup lang="ts">
import { RouterView, useRoute } from 'vue-router'
import AdminLayout from '@/layouts/AdminLayout.vue'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
const route = useRoute()
</script>

<template>
  <AdminLayout v-if="session.token">
    <p v-if="session.initializing" class="notice" role="status">正在验证登录状态…</p>
    <RouterView v-else-if="session.user || route.meta.public" />
  </AdminLayout>
  <RouterView v-else-if="route.meta.public" />
</template>
