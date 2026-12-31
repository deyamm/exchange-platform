<template>
  <div class="strategy-runtime runtime-list-page layout-padding">
    <header class="page-heading">
      <div>
        <h1>策略运行与决策</h1>
      </div>
    </header>
    <el-card shadow="never">
      <el-form class="runtime-filters" label-position="top" @submit.prevent="search">
        <el-form-item label="记录类型" class="filter-kind">
          <el-select v-model="kind" @change="changeKind">
            <el-option v-for="(label, value) in kinds" :key="value" :label="label" :value="value" />
          </el-select>
        </el-form-item>
        <el-form-item
          v-for="field in filterFields"
          :key="field.key"
          :label="field.label"
          :class="`filter-${field.key}`"
        >
          <el-input
            v-model="filters[field.key]"
            :maxlength="field.key === 'version' ? 20 : 40"
            clearable
          />
        </el-form-item>
        <el-form-item v-if="kind !== 'instances'" label="事件编号" class="filter-eventId"
          ><el-input v-model="filters.eventId" clearable
        /></el-form-item>
        <el-form-item label="状态" class="filter-status">
          <el-select v-model="filters.status" placeholder="全部状态" clearable>
            <el-option
              v-for="status in statuses[kind]"
              :key="status"
              :label="statusLabel(status)"
              :value="status"
            />
          </el-select>
        </el-form-item>
        <div class="filter-actions">
          <el-button type="primary" data-action="search" :loading="loading" @click="search"
            >查询</el-button
          >
        </div>
      </el-form>
      <el-alert v-if="listError" :title="listError" type="error" :closable="false" />
      <section v-if="overview" class="overview" aria-label="运行概况">
        <div v-for="key in overviewKeys" :key="key" class="overview-item">
          <span>{{ kinds[key] }}</span
          ><strong>{{
            Object.values(overview[key] || {}).reduce((sum, value) => sum + value, 0)
          }}</strong>
        </div>
      </section>
      <el-table :data="rows" row-key="id" v-loading="loading" empty-text="暂无运行记录">
        <el-table-column prop="id" label="记录编号" min-width="180" />
        <el-table-column prop="strategyId" label="策略编号" min-width="160" />
        <el-table-column prop="version" label="策略版本" width="100" />
        <el-table-column prop="instanceId" label="实例编号" min-width="160" />
        <el-table-column label="状态" min-width="150"
          ><template #default="{ row }"
            ><el-tag :type="statusType(row.status)" effect="light">{{
              statusLabel(row.status)
            }}</el-tag></template
          ></el-table-column
        >
        <el-table-column prop="logicalTime" label="计划执行时间" min-width="180" />
        <el-table-column prop="recordedAt" label="记录时间" min-width="180" />
        <el-table-column label="操作" width="90" fixed="right"
          ><template #default="{ row }"
            ><el-button link @click="open(listKind, row.id)">详情</el-button></template
          ></el-table-column
        >
      </el-table>
      <el-pagination
        class="list-pagination"
        :current-page="pageNo"
        :page-size="pageSize"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="page"
      />
    </el-card>
  </div>
</template>

<script setup lang="ts" name="strategyRuntime">
import { onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { getRuntimeOverview, listRuntime } from '/@/api/strategy/runtimeApi';
import type {
  RuntimeKind,
  RuntimeOverview,
  RuntimeQuery,
  RuntimeRow,
} from '/@/types/strategyRuntime';
import { runtimeKinds as kinds, statusLabel, statusType } from '/@/utils/strategyRuntimePresentation';

const route = useRoute();
const router = useRouter();
const statuses: Record<RuntimeKind, string[]> = {
  instances: ['STOPPED', 'RUNNING'],
  events: ['PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED'],
  runs: ['RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED', 'EXPIRED'],
  decisions: ['VALID', 'HOLD', 'NO_DECISION'],
};
const overviewKeys: RuntimeKind[] = ['instances', 'events', 'runs', 'decisions'];
const filterFields = [
  { key: 'strategyId', label: '策略编号' },
  { key: 'version', label: '策略版本' },
  { key: 'instanceId', label: '实例编号' },
] as const;
const filters = reactive({
  strategyId: '',
  version: '',
  instanceId: '',
  eventId: '',
  status: '',
});
const kind = ref<RuntimeKind>('decisions');
const rows = ref<RuntimeRow[]>([]);
const listKind = ref<RuntimeKind>('decisions');
const overview = ref<RuntimeOverview>();
const pageNo = ref(1);
const pageSize = ref(20);
const total = ref(0);
const loading = ref(false);
const listError = ref('');
let listToken = 0;
/** Route values are the persistent original-id/list checkpoint on refresh. */
function text(value: unknown): string {
  return typeof value === 'string' ? value : '';
}
/** Search snapshots editable filters; existing detail remains fixed by its original id. */
function query(): RuntimeQuery {
  return {
    ...Object.fromEntries(Object.entries(filters).filter(([, value]) => !!value)),
    pageNo: pageNo.value,
    pageSize: pageSize.value,
  };
}
/** 翻页使用已提交筛选，详情导航保存列表查询以支持返回。 */
async function navigate(values: Record<string, string>) {
  delete values.from;
  delete values.until;
  ++listToken;
  loading.value = false;
  const previous = route.fullPath;
  await router.push({ path: '/strategies/runtime', query: values });
  if (route.fullPath === previous) await loadRoute();
}
/** Filtering starts from page one and drops an incompatible original selection. */
async function search() {
  pageNo.value = 1;
  await navigate({
    ...Object.fromEntries(Object.entries(query()).map(([key, value]) => [key, String(value)])),
    kind: kind.value,
  });
}
/** Kind changes cannot reuse a status from another fact dimension. */
async function changeKind() {
  filters.status = '';
  filters.eventId = '';
  await search();
}
/** Page changes use the last submitted route filters, not an unsaved form edit. */
async function page(value: number) {
  await navigate({ ...(route.query as Record<string, string>), pageNo: String(value) });
}
async function open(value: RuntimeKind, id: string) {
  const listQuery = { ...route.query };
  delete listQuery.returnTo;
  delete listQuery.from;
  delete listQuery.until;
  await router.push({
    path: '/strategies/runtime/detail',
    query: { kind: value, id, returnTo: JSON.stringify(listQuery) },
  });
}
/** List and overview commit together; a late page cannot finish a newer page's loading state. */
async function loadList() {
  const token = ++listToken;
  const requestedKind = kind.value;
  const params = query();
  loading.value = true;
  listError.value = '';
  try {
    const { status: _status, eventId: _eventId, ...overviewQuery } = params;
    const [result, summary] = await Promise.all([
      listRuntime(requestedKind, params),
      getRuntimeOverview(overviewQuery),
    ]);
    if (token !== listToken) return;
    listKind.value = requestedKind;
    rows.value = result.records;
    total.value = result.total;
    overview.value = summary;
  } catch (error) {
    if (token === listToken)
      listError.value = `查询失败，当前保留上次成功列表：${
        error instanceof Error ? error.message : String(error)
      }`;
  } finally {
    if (token === listToken) loading.value = false;
  }
}
/** 兼容旧详情链接；列表页不加载详情和环境数据。 */
async function loadRoute() {
  if (text(route.query.id)) {
    await router.replace({ path: '/strategies/runtime/detail', query: { ...route.query } });
    return;
  }
  kind.value = Object.prototype.hasOwnProperty.call(kinds, text(route.query.kind))
    ? (text(route.query.kind) as RuntimeKind)
    : 'decisions';
  for (const key of Object.keys(filters) as Array<keyof typeof filters>)
    filters[key] = text(route.query[key]);
  pageNo.value = Number(text(route.query.pageNo) || '1');
  pageSize.value = Number(text(route.query.pageSize) || '20');
  await loadList();
}
watch(
  () => route.query,
  () => {
    void loadRoute();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  ++listToken;
});
</script>

<style scoped>
.runtime-list-page.layout-padding {
  display: flex;
  flex-direction: column;
  gap: 14px;
  overflow: auto;
}
.runtime-list-page > * {
  flex-shrink: 0;
  min-width: 0;
}
.page-heading h1 {
  margin: 0;
  font-size: 24px;
  color: var(--el-text-color-primary);
}
:deep(.el-card) {
  border-radius: 12px;
}
.runtime-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px;
  margin-bottom: 16px;
}
.runtime-filters :deep(.el-form-item) {
  flex: 1 1 132px;
  min-width: 0;
  max-width: 190px;
  margin: 0;
}
.runtime-filters :deep(.filter-kind),
.runtime-filters :deep(.filter-status) {
  flex: 0 1 124px;
}
.runtime-filters :deep(.filter-version) {
  flex: 0 1 100px;
}
.runtime-filters :deep(.el-select) {
  width: 100%;
}
.runtime-filters :deep(.el-form-item__label) {
  margin-bottom: 6px;
  font-weight: 500;
}
.filter-actions {
  flex: 0 0 auto;
}
.overview {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 24px;
  margin-bottom: 16px;
  padding: 10px 14px;
  border-radius: 8px;
  background: var(--el-fill-color-lighter);
}
.overview-item {
  display: flex;
  align-items: baseline;
  gap: 10px;
}
.overview-item > span {
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.overview-item strong {
  font-size: 20px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  line-height: 1.2;
}
.list-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 18px;
}
@media (max-width: 600px) {
  .runtime-filters :deep(.el-form-item) {
    flex: 1 1 calc(50% - 12px);
    max-width: none;
  }
  .overview {
    gap: 8px 18px;
  }
  .list-pagination {
    justify-content: flex-start;
  }
}
</style>
