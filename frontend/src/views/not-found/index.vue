<script setup lang="ts">
import { RouterLink } from 'vue-router'

defineOptions({ name: 'NotFoundPage' })
</script>

<template>
  <section class="notice">
    <span class="eyebrow">404</span>
    <h1>页面不存在</h1>
    <p>请检查访问地址是否正确。</p>
    <RouterLink to="/">返回首页</RouterLink>
  </section>
</template>
