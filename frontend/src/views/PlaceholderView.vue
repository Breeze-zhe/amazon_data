<script setup lang="ts">
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

<template>
  <div class="placeholder-view">
    <el-empty :description="`${route.meta.title ?? '该功能'}暂未接入，敬请期待`" />
  </div>
</template>

<style scoped>
.placeholder-view {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 60vh;
  background: #fff;
  border: 1px dashed #dcdfe6;
  border-radius: 8px;
}
</style>