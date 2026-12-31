<template>
  <div class="strategy-draft-page layout-padding">
    <header class="page-heading">
      <el-button @click="backToList">返回列表</el-button>
      <div>
        <h1>策略草稿</h1>
        <p>编辑策略配置，保存后可发布为独立版本。</p>
      </div>
    </header>
    <StrategyDraftEditor v-if="strategyId" :strategy-id="strategyId" @cancel="backToList" />
    <el-card v-else shadow="never">
      <el-empty description="缺少策略编号，请从列表选择草稿" />
    </el-card>
  </div>
</template>

<script setup lang="ts" name="strategyDraft">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import StrategyDraftEditor from './StrategyDraftEditor.vue';

/** The URL identifies the draft; the editor can also be used without a router. */
const route = useRoute();
const router = useRouter();
const strategyId = computed(() => (typeof route.query.id === 'string' ? route.query.id : ''));

function backToList(): void {
  const { id, ...query } = route.query;
  void router.push({ path: '/strategies', query });
}
</script>

<style scoped>
.strategy-draft-page.layout-padding {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-width: 0;
  overflow-y: auto;
  overflow-x: hidden;
}
.strategy-draft-page > * {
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
