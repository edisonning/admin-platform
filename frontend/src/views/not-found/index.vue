<script setup lang="ts">
import { RouterLink } from 'vue-router'

defineOptions({ name: 'NotFoundPage' })
</script>

<template>
  <section class="notice" aria-labelledby="not-found-title">
    <h1 id="not-found-title"><span class="eyebrow">404</span> 页面不存在</h1>
    <p>链接可能已失效。请检查网址，或返回首页重新查找。</p>
    <RouterLink to="/">返回首页</RouterLink>
  </section>
</template>
