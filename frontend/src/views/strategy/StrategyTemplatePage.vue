<template>
  <div class="strategy-templates layout-padding">
    <header class="page-heading">
      <h1>策略模板</h1>
      <p>筛选已登记的模板版本，查看参数与适用范围。</p>
    </header>
    <el-card shadow="never" class="filters-card">
      <el-form label-position="top" class="filters" @submit.prevent="search">
        <el-form-item label="关键词">
          <el-input
            v-model="filters.keyword"
            maxlength="100"
            placeholder="模板编码或名称"
            clearable
          />
        </el-form-item>
        <el-form-item label="模板类型">
          <el-select v-model="filters.kind" clearable placeholder="全部类型">
            <el-option label="阶段模板" value="STAGE" />
            <el-option label="完整模板" value="COMPLETE" />
          </el-select>
        </el-form-item>
        <el-form-item label="适用阶段">
          <el-select v-model="filters.stage" clearable placeholder="全部阶段">
            <el-option v-for="(label, key) in stages" :key="key" :label="label" :value="key" />
          </el-select>
        </el-form-item>
        <el-form-item label="来源">
          <el-select v-model="filters.source" clearable placeholder="全部来源">
            <el-option v-for="(label, key) in sources" :key="key" :label="label" :value="key" />
          </el-select>
        </el-form-item>
        <el-form-item label="适用范围">
          <el-select v-model="filters.capability" clearable placeholder="全部范围">
            <el-option label="股票" value="STOCK" />
            <el-option label="指数" value="INDEX" />
            <el-option label="独立组合" value="INDEPENDENT_PORTFOLIO" />
            <el-option label="日常账户" value="DAILY_ACCOUNT" />
            <el-option label="历史回测" value="HISTORICAL_BACKTEST" />
            <el-option label="退出风控" value="EXIT_RISK" />
          </el-select>
        </el-form-item>
        <div class="filter-actions">
          <el-button type="primary" :loading="loading" native-type="submit">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </div>
      </el-form>
    </el-card>

    <el-card shadow="never" class="versions-card">
      <template #header>
        <div class="section-heading">
          <h2>
            模板版本 <span class="record-count">共 {{ total }} 个版本</span>
          </h2>
          <el-button :loading="loading" @click="loadList">刷新</el-button>
        </div>
      </template>
      <el-alert v-if="listError" :title="listError" type="error" :closable="false" show-icon />
      <el-table
        v-loading="loading"
        :data="records"
        :row-key="identityKey"
        empty-text="暂无已登记模板版本"
      >
        <el-table-column label="模板" min-width="240">
          <template #default="{ row }">
            <div class="template-name">{{ row.name }}</div>
            <div class="template-code">{{ row.templateCode }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="version" label="版本" width="110" />
        <el-table-column label="类型 / 阶段" min-width="170">
          <template #default="{ row }">
            {{ templateKind(row)
            }}<span v-if="row.stage"> / {{ stages[row.stage] || row.stage }}</span>
          </template>
        </el-table-column>
        <el-table-column label="来源" width="120">
          <template #default="{ row }">{{ sources[row.source] || row.source }}</template>
        </el-table-column>
        <el-table-column label="引用状态" width="110">
          <template #default="{ row }">
            <el-tag
              :type="row.availability === 'REFERENCEABLE' ? 'success' : 'warning'"
              effect="light"
            >
              {{ row.availability === 'REFERENCEABLE' ? '可引用' : '不可用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pagination">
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

    <el-card shadow="never" class="registration-card">
      <div class="registration-heading">
        <h2>登记内置模板</h2>
        <p>选择模板编码与版本，登记后可用于策略配置。</p>
      </div>
      <el-alert
        v-if="catalogError"
        :title="catalogError"
        type="warning"
        :closable="false"
        show-icon
      />
      <el-form label-position="top" class="builtin-registration" @submit.prevent="registerBuiltin">
        <el-form-item label="内置模板版本">
          <el-select
            v-model="builtinKey"
            :loading="catalogLoading"
            placeholder="选择模板与版本"
            filterable
          >
            <el-option
              v-for="item in builtins"
              :key="identityKey(item)"
              :label="identityKey(item)"
              :value="identityKey(item)"
            />
          </el-select>
        </el-form-item>
        <el-button type="primary" :loading="saving" :disabled="!builtinKey" native-type="submit"
          >登记所选版本</el-button
        >
        <el-button v-if="catalogError" :loading="catalogLoading" @click="loadCatalog"
          >重试目录</el-button
        >
      </el-form>
      <el-alert v-if="actionError" :title="actionError" type="error" :closable="false" show-icon />
    </el-card>
  </div>
</template>

<script setup lang="ts" name="strategyTemplates">
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  getStrategyTemplateBuiltins,
  queryStrategyTemplates,
  registerStrategyTemplate,
} from '/@/api/strategy/templateApi';
import type { StrategyTemplateBuiltin, StrategyTemplateView } from '/@/types/strategyTemplate';
import {
  failureMessage,
  implementationSources as sources,
  implementationStages as stages,
} from './implementationPresentation';
import { templateIdentity as identityKey, templateKind } from './templatePresentation';

/** 列表负责筛选与内置登记，详情通过独立路由查看。 */
const route = useRoute();
const router = useRouter();
const records = ref<StrategyTemplateView[]>([]);
const builtins = ref<StrategyTemplateBuiltin[]>([]);
const builtinKey = ref('');
const textQuery = (key: string): string =>
  typeof route.query[key] === 'string' ? (route.query[key] as string) : '';
const filters = reactive({
  keyword: textQuery('keyword'),
  kind: textQuery('kind'),
  stage: textQuery('stage'),
  capability: textQuery('capability'),
  source: textQuery('source'),
});
const initialPage = Number(textQuery('pageNo'));
const pageNo = ref(Number.isSafeInteger(initialPage) && initialPage > 0 ? initialPage : 1);
const total = ref(0);
const loading = ref(false);
const catalogLoading = ref(false);
const saving = ref(false);
const listError = ref('');
const catalogError = ref('');
const actionError = ref('');
let active = true;
let listEpoch = 0;
let navigationEpoch = 0;

/** 只允许当前列表请求提交，失败时保留上次列表并提示。 */
async function loadList(): Promise<void> {
  const epoch = ++listEpoch;
  loading.value = true;
  listError.value = '';
  try {
    const result = await queryStrategyTemplates({
      ...filters,
      pageNo: pageNo.value,
      pageSize: 20,
    });
    if (!active || epoch !== listEpoch) return;
    records.value = result.records;
    total.value = result.total;
  } catch (failure) {
    if (active && epoch === listEpoch) listError.value = failureMessage(failure);
  } finally {
    if (active && epoch === listEpoch) loading.value = false;
  }
}

/** 新筛选重置页码。 */
function search(): void {
  pageNo.value = 1;
  void loadList();
}

/** 翻页保持当前筛选。 */
function changePage(value: number): void {
  pageNo.value = value;
  void loadList();
}

/** 列表上下文随详情链接传递，返回时恢复同一查询。 */
function listQuery(): Record<string, string> {
  return { ...filters, pageNo: String(pageNo.value) };
}

/** 重置筛选后从第一页查询。 */
function resetFilters(): void {
  Object.assign(filters, { keyword: '', kind: '', stage: '', capability: '', source: '' });
  search();
}

/** 导航立即失效未完成登记的回调，避免覆盖后续选择。 */
async function openDetail(item: StrategyTemplateBuiltin): Promise<void> {
  navigationEpoch++;
  await router.push({
    path: '/strategy-templates/detail',
    query: { ...listQuery(), code: item.templateCode, version: item.version },
  });
}

/** 登记仅发送从服务端目录选出的精确身份。 */
async function registerBuiltin(): Promise<void> {
  const selected = builtins.value.find(
    (item) => identityKey(item) === builtinKey.value
  );
  if (!selected || saving.value) return;

  const epoch = navigationEpoch;
  saving.value = true;
  actionError.value = '';

  try {
    await registerStrategyTemplate(selected);

    if (active && epoch === navigationEpoch) {
      // 清空当前登记选项
      builtinKey.value = '';

      // 同时刷新模板列表和内置模板目录
      await Promise.all([loadList(), loadCatalog()]);
    }
  } catch (failure) {
    if (active && epoch === navigationEpoch) {
      actionError.value = failureMessage(failure);
    }
  } finally {
    if (active) saving.value = false;
  }
}

/** 目录失败与已登记元数据查询相互独立。 */
async function loadCatalog(): Promise<void> {
  catalogLoading.value = true;
  catalogError.value = '';
  try {
    const result = await getStrategyTemplateBuiltins();
    if (active) builtins.value = result;
  } catch (failure) {
    if (active) catalogError.value = failureMessage(failure);
  } finally {
    if (active) catalogLoading.value = false;
  }
}

/** 旧列表详情链接继续定位原编码与版本。 */
watch(
  () => [route.query.code, route.query.version],
  () => {
    if (typeof route.query.code === 'string' && typeof route.query.version === 'string') {
      navigationEpoch++;
      void router.replace({ path: '/strategy-templates/detail', query: { ...route.query } });
    }
  },
  { immediate: true },
);
onMounted(() => {
  void loadList();
  void loadCatalog();
});
onBeforeUnmount(() => {
  active = false;
  listEpoch++;
  navigationEpoch++;
});
</script>

<style scoped>
.strategy-templates.layout-padding {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-width: 0;
  overflow-y: auto;
  overflow-x: hidden;
}
.strategy-templates > * {
  flex-shrink: 0;
}
.strategy-templates > .el-card {
  border-radius: 10px;
}
h1 {
  margin: 0;
  font-size: 24px;
  color: var(--el-text-color-primary);
}
h2 {
  margin: 0;
  font-size: 17px;
}
p {
  margin: 8px 0 0;
  font-size: 14px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}
.filters {
  display: grid;
  grid-template-columns: minmax(200px, 1.4fr) repeat(4, minmax(140px, 1fr));
  gap: 16px;
}
.filters .el-form-item {
  margin: 0;
  min-width: 0;
}
.strategy-templates :deep(.el-select) {
  width: 100%;
}
.filter-actions {
  grid-column: 1 / -1;
  display: flex;
  justify-content: flex-end;
}
.section-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.record-count {
  display: inline-block;
  margin-left: 8px;
  font-size: 13px;
  font-weight: normal;
  color: var(--el-text-color-secondary);
}
.template-name {
  font-weight: 500;
  color: var(--el-text-color-primary);
}
.template-code {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  overflow-wrap: anywhere;
}
.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 20px;
}
.registration-heading {
  margin-bottom: 16px;
}
.builtin-registration {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px;
  margin-bottom: 8px;
}
.builtin-registration .el-form-item {
  flex: 0 1 460px;
  min-width: 0;
  margin-bottom: 0;
}
.builtin-registration .el-button + .el-button {
  margin-left: 0;
}
.el-alert {
  margin-bottom: 16px;
}
@media (max-width: 1100px) {
  .filters {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@media (max-width: 700px) {
  .filters {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .filters .el-form-item:first-child {
    grid-column: 1 / -1;
  }
  .builtin-registration .el-form-item {
    flex-basis: 100%;
  }
  .strategy-templates :deep(.el-card__body),
  .strategy-templates :deep(.el-card__header) {
    padding: 16px;
  }
}
</style>
