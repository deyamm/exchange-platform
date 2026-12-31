<template>
  <div class="strategy-runtime runtime-detail-page layout-padding">
    <header class="page-heading">
      <el-button @click="backToList">返回列表</el-button>
      <div>
        <h1>运行记录详情</h1>
        <p>查看决策依据、执行反馈与已保存的表现分析。</p>
      </div>
    </header>
    <StrategyRuntimeDetail />
  </div>
</template>

<script setup lang="ts" name="strategyRuntimeDetail">
import { useRoute, useRouter } from 'vue-router';
import type { LocationQueryRaw } from 'vue-router';
import StrategyRuntimeDetail from './StrategyRuntimeDetail.vue';

/** 路由页负责返回导航，详情组件独立维护读取和运行控制。 */
const route = useRoute();
const router = useRouter();
function backToList(): void {
  let query: LocationQueryRaw = {};
  try {
    const saved =
      typeof route.query.returnTo === 'string' ? JSON.parse(route.query.returnTo) : null;
    if (saved && typeof saved === 'object' && !Array.isArray(saved)) {
      // 仅接收本页的筛选字段，避免任意查询值变成导航参数。
      const allowed = [
        'kind',
        'strategyId',
        'version',
        'instanceId',
        'eventId',
        'status',
        'pageNo',
        'pageSize',
      ];
      query = Object.fromEntries(
        Object.entries(saved).filter(
          ([key, value]) => allowed.includes(key) && typeof value === 'string',
        ),
      ) as LocationQueryRaw;
    }
  } catch {
    /* 旧链接或无效的返回参数使用当前记录范围。 */
  }
  if (!Object.keys(query).length) {
    for (const key of [
      'kind',
      'strategyId',
      'version',
      'instanceId',
      'eventId',
      'status',
      'pageNo',
      'pageSize',
    ]) {
      if (typeof route.query[key] === 'string') query[key] = route.query[key];
    }
  }
  void router.push({ path: '/strategies/runtime', query });
}
</script>

<style scoped>
.runtime-detail-page.layout-padding {
  display: flex;
  flex-direction: column;
  gap: 22px;
  overflow: auto;
}
.runtime-detail-page > * {
  flex-shrink: 0;
  min-width: 0;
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
  margin: 7px 0 0;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}
@media (max-width: 600px) {
  .page-heading {
    align-items: flex-start;
    flex-wrap: wrap;
    gap: 12px;
  }
}
</style>
