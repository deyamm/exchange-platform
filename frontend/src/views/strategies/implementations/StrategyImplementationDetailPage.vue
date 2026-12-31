<template>
  <div class="implementation-detail-page layout-padding">
    <header class="page-heading">
      <el-button @click="backToList">返回列表</el-button>
      <div>
        <h1>实现详情</h1>
        <p>查看指定版本的定义、检查记录与源文件。</p>
      </div>
    </header>
    <StrategyImplementationDetail :implementation-code="implementationCode" :version="version" />
  </div>
</template>

<script setup lang="ts" name="strategyImplementationDetail">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import StrategyImplementationDetail from './StrategyImplementationDetail.vue';

/** 路由层仅负责导航与版本定位，详情组件可独立使用。 */
const route = useRoute();
const router = useRouter();
const implementationCode = computed(() =>
  typeof route.query.code === 'string' ? route.query.code : '',
);
const version = computed(() =>
  typeof route.query.version === 'string' ? route.query.version : '',
);

/** 明确返回列表，直接打开详情链接时也可使用。 */
function backToList(): void {
  const query = { ...route.query };
  delete query.code;
  delete query.version;
  void router.push({ path: '/strategies/implementations', query });
}
</script>

<style scoped>
.implementation-detail-page.layout-padding {
  display: flex;
  flex-direction: column;
  gap: 20px;
  overflow-y: auto;
  overflow-x: hidden;
}
.implementation-detail-page > * {
  flex-shrink: 0;
}
.page-heading {
  display: flex;
  align-items: center;
  gap: 20px;
}
h1 {
  margin: 0;
  font-size: 24px;
  color: var(--el-text-color-primary);
}
p {
  margin: 8px 0 0;
  color: var(--el-text-color-secondary);
  font-size: 14px;
  line-height: 1.6;
}
@media (max-width: 600px) {
  .page-heading {
    align-items: flex-start;
    flex-wrap: wrap;
  }
}
</style>
