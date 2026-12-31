<template>
  <div class="template-detail-page layout-padding">
    <header class="page-heading">
      <el-button @click="backToList">返回列表</el-button>
      <div>
        <h1>模板详情</h1>
        <p>查看指定版本的参数定义、适用范围与关联实现。</p>
      </div>
    </header>
    <StrategyTemplateDetail :template-code="templateCode" :version="version" />
  </div>
</template>

<script setup lang="ts" name="strategyTemplateDetail">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import StrategyTemplateDetail from './StrategyTemplateDetail.vue';

/** 页面负责路由定位；详情组件通过 props 接收精确版本。 */
const route = useRoute();
const router = useRouter();
const templateCode = computed(() => (typeof route.query.code === 'string' ? route.query.code : ''));
const version = computed(() =>
  typeof route.query.version === 'string' ? route.query.version : '',
);

/** 直接进入详情时也能返回；保留此前的筛选与页码。 */
function backToList(): void {
  const query = { ...route.query };
  delete query.code;
  delete query.version;
  void router.push({ path: '/strategies/templates', query });
}
</script>

<style scoped>
.template-detail-page.layout-padding {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-width: 0;
  overflow-y: auto;
  overflow-x: hidden;
}
.template-detail-page > * {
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
