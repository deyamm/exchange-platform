<template>
  <div class="strategies layout-padding">
    <header class="list-header">
      <div>
        <h1>策略列表</h1>
        <p>管理策略草稿，查看配置并维护发布版本。</p>
      </div>
      <el-button type="primary" :disabled="saving" @click="startNew">新建策略</el-button>
    </header>
    <el-card shadow="never" class="filters-card">
      <div class="filter-scroll">
        <el-form class="filter-form" label-position="top" @submit.prevent="search">
          <el-form-item label="关键词" class="filter-field filter-field--keyword">
            <el-input
              v-model="filters.keyword"
              maxlength="100"
              placeholder="策略编码或名称"
              clearable
            />
          </el-form-item>
          <el-form-item label="状态" class="filter-field filter-field--status">
            <el-select v-model="filters.status" clearable placeholder="全部状态">
              <el-option label="启用" value="ACTIVE" />
              <el-option label="停用" value="INACTIVE" />
            </el-select>
          </el-form-item>
          <el-form-item label="配置方式" class="filter-field filter-field--mode">
            <el-select v-model="filters.mode" clearable placeholder="全部方式">
              <el-option label="阶段组合" value="STAGE" />
              <el-option label="完整模板" value="COMPLETE" />
            </el-select>
          </el-form-item>
          <el-form-item label="风格标签" class="filter-field filter-field--tag">
            <el-input v-model="filters.styleTag" maxlength="40" />
          </el-form-item>
          <el-form-item label="方法标签" class="filter-field filter-field--tag">
            <el-input v-model="filters.methodTag" maxlength="40" />
          </el-form-item>
          <div class="filter-actions">
            <el-button type="primary" :loading="loading" native-type="submit">查询</el-button>
          </div>
        </el-form>
      </div>
    </el-card>
    <el-card shadow="never" class="strategy-list">
      <template #header
        ><div class="section-heading">
          <h2>
            全部策略 <span>共 {{ total }} 项</span>
          </h2>
        </div></template
      >
      <el-alert
        v-if="listError"
        :title="listError"
        type="error"
        :closable="false"
        class="list-error"
      />
      <el-table
        :data="rows"
        row-key="id"
        v-loading="loading"
        stripe
        class="strategy-table"
        empty-text="暂无符合条件的策略"
      >
        <el-table-column prop="code" label="策略编码" min-width="150" />
        <el-table-column label="策略" min-width="220">
          <template #default="{ row }">
            <div class="strategy-name">{{ row.name }}</div>
            <div class="strategy-description">{{ row.description || '暂无说明' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="配置方式" width="130">
          <template #default="{ row }">
            {{ row.mode === 'STAGE' ? '四阶段组合' : '完整模板' }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag
              :type="row.status === 'ACTIVE' ? 'success' : 'info'"
              effect="light"
              size="small"
            >
              {{ row.status === 'ACTIVE' ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="草稿" min-width="130">
          <template #default="{ row }">
            <span class="draft-progress" :class="{ 'is-pending': row.validation.length }">
              {{ row.validation.length ? `待配置 · ${row.validation.length} 项` : '配置已补齐' }}
            </span>
            <div class="strategy-description">修订 {{ row.revision }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="240" fixed="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button link type="primary" :disabled="saving" @click="open(row.id)"
                >编辑草稿</el-button
              >
              <el-button link :disabled="saving" @click="copy(row)">复制</el-button>
              <el-button link :disabled="saving" @click="toggle(row)">
                {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <div class="capability-panel">
        <el-form label-position="top">
          <el-form-item label="操作密钥">
            <el-input
              v-model="capability"
              type="password"
              autocomplete="off"
              placeholder="复制自定义策略时填写；仅在本页临时使用"
            />
          </el-form-item>
        </el-form>
      </div>

      <div class="pagination-wrap">
        <el-pagination
          :current-page="pageNo"
          :page-size="20"
          :total="total"
          layout="prev, pager, next"
          :pager-count="5"
          @current-change="changePage"
        />
      </div>
    </el-card>

    <el-alert v-if="actionError" :title="actionError" type="error" :closable="false" show-icon />
    <StrategyDraftEditor
      v-if="creating"
      modal
      :initial-capability="capability"
      @saved="created"
      @cancel="creating = false"
    />
  </div>
</template>

<script setup lang="ts" name="strategies">
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { strategyText } from '/@/utils/strategyWording';
import { useRoute, useRouter } from 'vue-router';
import { ElMessageBox } from 'element-plus';
import { copyStrategy, listStrategies, setStrategyActive } from '/@/api/strategy/strategyApi';
import StrategyDraftEditor from './StrategyDraftEditor.vue';
import type { StrategyView } from '/@/types/strategy';

const capability = ref('');
const route = useRoute();
const router = useRouter();
const rows = ref<StrategyView[]>([]);
const loading = ref(false);
const saving = ref(false);
const creating = ref(false);
const listError = ref('');
const actionError = ref('');
const pageNo = ref(Math.max(1, Math.floor(Number(route.query.pageNo) || 1)));
const total = ref(0);
const filters = reactive({
  keyword: typeof route.query.keyword === 'string' ? route.query.keyword : '',
  status: typeof route.query.status === 'string' ? route.query.status : '',
  mode: typeof route.query.mode === 'string' ? route.query.mode : '',
  styleTag: typeof route.query.styleTag === 'string' ? route.query.styleTag : '',
  methodTag: typeof route.query.methodTag === 'string' ? route.query.methodTag : '',
});
let alive = true;
let listEpoch = 0;
function message(failure: unknown): string {
  return strategyText(
    typeof failure === 'object' && failure !== null && 'message' in failure
      ? String(failure.message)
      : String(failure),
  );
}
/** List responses cannot overwrite a newer filter request. */
async function load(): Promise<void> {
  const epoch = ++listEpoch;
  loading.value = true;
  listError.value = '';
  try {
    const result = await listStrategies({
      ...Object.fromEntries(Object.entries(filters).filter(([, value]) => value)),
      pageNo: pageNo.value,
      pageSize: 20,
    });
    if (alive && epoch === listEpoch) {
      rows.value = result.records;
      total.value = result.total;
    }
  } catch (failure) {
    if (alive && epoch === listEpoch) listError.value = message(failure);
  } finally {
    if (alive && epoch === listEpoch) loading.value = false;
  }
}
function search(): void {
  pageNo.value = 1;
  void router.replace({ query: listQuery() });
  void load();
}
function changePage(page: number): void {
  pageNo.value = page;
  void router.replace({ query: listQuery() });
  void load();
}
/** Keep non-sensitive filters in the URL so returning from a draft restores the list. */
function listQuery() {
  return {
    ...Object.fromEntries(Object.entries(filters).filter(([, value]) => value)),
    pageNo: String(pageNo.value),
  };
}
async function open(id: string): Promise<void> {
  await router.push({ path: '/strategies/config/draft', query: { ...listQuery(), id } });
}
function startNew(): void {
  creating.value = true;
  actionError.value = '';
}
async function created(result: StrategyView): Promise<void> {
  creating.value = false;
  await open(result.id);
}
async function copy(item: StrategyView): Promise<void> {
  let submitted = false;
  try {
    const { value } = await ElMessageBox.prompt('为副本填写新策略编码', '复制当前草稿', {
      inputPattern: /^[a-z][a-z0-9-]{0,63}$/,
      inputErrorMessage: '小写字母开头，最多64个字母、数字或连字符',
    });
    if (saving.value || !alive) return;
    saving.value = true;
    submitted = true;
    actionError.value = '';
    const result = await copyStrategy(
      item.id,
      {
        code: value,
        name: `${item.name.slice(0, 96)} 副本`,
      },
      capability.value,
    );
    if (alive) {
      await open(result.id);
    }
  } catch (failure) {
    if (alive && failure !== 'cancel' && failure !== 'close') actionError.value = message(failure);
  } finally {
    if (alive && submitted) saving.value = false;
  }
}
async function toggle(item: StrategyView): Promise<void> {
  if (saving.value) return;
  saving.value = true;
  actionError.value = '';
  try {
    await setStrategyActive(item.id, item.status !== 'ACTIVE');
    if (alive) await load();
  } catch (failure) {
    if (alive) actionError.value = message(failure);
  } finally {
    if (alive) saving.value = false;
  }
}
/** Restore browser / menu navigation as well as older draft bookmarks. */
watch(
  () => route.query,
  (query) => {
    if (route.path === '/strategies/config/draft') return;
    if (typeof query.id === 'string' && query.id) {
      void router.replace({ path: '/strategies/config/draft', query: { ...query } });
      return;
    }
    if (route.path !== '/strategies/config') return;
    let changed = false;
    for (const field of Object.keys(filters) as (keyof typeof filters)[]) {
      const value = typeof query[field] === 'string' ? String(query[field]) : '';
      if (filters[field] !== value) changed = true;
      filters[field] = value;
    }
    const page = Math.max(1, Math.floor(Number(query.pageNo) || 1));
    if (pageNo.value !== page) changed = true;
    pageNo.value = page;
    if (changed) void load();
  },
  { immediate: true },
);
onMounted(() => {
  if (!route.query.id) void load();
});
onBeforeUnmount(() => {
  alive = false;
  ++listEpoch;
});
</script>

<style scoped>
.strategies.layout-padding {
  overflow-y: auto;
  overflow-x: hidden;
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-width: 0;
}
.strategies > * {
  flex-shrink: 0;
}
.filters-card,
.strategy-list {
  border-radius: 10px;
}
.list-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.list-header h1 {
  margin: 0;
  font-size: 24px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.capability-panel {
  padding: 14px 16px;
  margin-top: 20px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background: var(--el-fill-color-light);
}
.capability-panel :deep(.el-form-item) {
  max-width: 580px;
  margin-bottom: 0;
}
/* Keep usable control widths; only the filter region scrolls on narrow screens. */
.filter-scroll {
  overflow-x: auto;
  padding-bottom: 4px;
}
.strategy-name {
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.strategy-description {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  margin-top: 4px;
  overflow-wrap: anywhere;
}
.draft-progress {
  color: var(--el-color-success);
  font-size: 13px;
}
.draft-progress.is-pending {
  color: var(--el-color-warning-dark-2);
}
.filter-form {
  display: flex;
  flex-wrap: nowrap;
  min-width: 870px;
  align-items: flex-end;
  gap: 20px;
  margin-bottom: 0;
}
.filter-form :deep(.filter-field) {
  flex: 1 0 var(--filter-width, 112px);
  width: var(--filter-width, 112px);
  max-width: 100%;
  min-width: 0;
  margin: 0;
}
.filter-field--keyword {
  --filter-width: 220px;
}
.filter-field--status {
  --filter-width: 120px;
}
.filter-field--mode {
  --filter-width: 120px;
}
.filter-field--tag {
  --filter-width: 120px;
}
.filter-form :deep(.el-form-item__content) {
  min-width: 0;
}
.filter-form :deep(.el-select),
.filter-form :deep(.el-input) {
  width: 100%;
}
.filter-actions {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
  margin-left: auto;
}
.list-error {
  margin-bottom: 16px;
}
.strategy-table {
  width: 100%;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  overflow: hidden;
}
.row-actions {
  display: flex;
  align-items: center;
  gap: 14px;
}
.row-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.pagination-wrap {
  display: flex;
  justify-content: flex-end;
  padding-top: 18px;
  overflow-x: auto;
}
.list-header p {
  margin: 8px 0 0;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}
.section-heading h2 {
  margin: 0;
  font-size: 16px;
}
.section-heading span {
  margin-left: 12px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  font-weight: 400;
}
@media (max-width: 600px) {
  .list-header {
    align-items: flex-start;
  }
  .pagination-wrap {
    justify-content: flex-start;
  }
}
</style>
