<script setup lang="ts">
import { RouterLink } from 'vue-router'

defineOptions({ name: 'UnavailablePage' })
defineProps<{ target: string; timedOut: boolean }>()
</script>

<template>
  <section class="notice" role="alert">
    <h1>{{ timedOut ? '验证登录状态超时' : '暂时无法验证登录状态' }}</h1>
    <p>请检查网络连接后重试。</p>
    <RouterLink :to="target" replace>重试</RouterLink>
  </section>
</template>
