<script setup lang="ts">
import { RouterLink } from 'vue-router'

defineOptions({ name: 'ForbiddenPage' })
</script>

<template>
  <section class="notice">
    <span class="eyebrow">403</span>
    <h1>没有访问权限</h1>
    <p>请联系管理员确认访问权限。</p>
    <RouterLink to="/">重新进入</RouterLink>
  </section>
</template>
