<template>
  <div class="strategy-implementations layout-padding">
    <header class="page-heading">
      <div>
        <h1>策略实现</h1>
        <p>查询已登记的实现版本，或接入新的策略代码。</p>
      </div>
      <el-tag effect="plain" size="large">共 {{ total }} 个版本</el-tag>
    </header>

    <el-card shadow="never" class="versions-card">
      <template #header>
        <div class="section-heading">
          <h2>版本列表</h2>
          <el-button :loading="loading" @click="loadList">刷新列表</el-button>
        </div>
      </template>
      <el-form class="filters" label-position="top" @submit.prevent="search">
        <el-form-item label="关键词">
          <el-input
            v-model="filters.keyword"
            maxlength="100"
            clearable
            placeholder="实现编码或名称"
          />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="filters.kind" clearable placeholder="全部类型">
            <el-option label="阶段型" value="STAGE" />
            <el-option label="完整型" value="COMPLETE" />
          </el-select>
        </el-form-item>
        <el-form-item label="阶段">
          <el-select v-model="filters.stage" clearable placeholder="全部阶段">
            <el-option
              v-for="(label, value) in stages"
              :key="value"
              :label="label"
              :value="value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="来源">
          <el-select v-model="filters.source" clearable placeholder="全部来源">
            <el-option
              v-for="(label, value) in sources"
              :key="value"
              :label="label"
              :value="value"
            />
          </el-select>
        </el-form-item>
        <div class="filter-actions">
          <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </div>
      </el-form>
      <el-alert v-if="listError" :title="listError" type="error" :closable="false" show-icon />
      <el-table
        v-loading="loading"
        :data="records"
        :row-key="identityKey"
        stripe
        empty-text="暂无已登记版本"
      >
        <el-table-column prop="name" label="实现名称" min-width="190" show-overflow-tooltip />
        <el-table-column
          prop="implementationCode"
          label="实现编码"
          min-width="190"
          show-overflow-tooltip
        />
        <el-table-column label="版本" width="120">
          <template #default="{ row }"
            ><el-tag type="info" effect="plain">{{ row.version }}</el-tag></template
          >
        </el-table-column>
        <el-table-column label="类型 / 阶段" min-width="180">
          <template #default="{ row }">{{ kindLabel(row) }}</template>
        </el-table-column>
        <el-table-column label="来源" width="125">
          <template #default="{ row }">{{ sources[row.source] || row.source }}</template>
        </el-table-column>
        <el-table-column label="文件状态" min-width="180">
          <template #default="{ row }">
            <el-tag :type="row.artifactStatus === 'PRESENT' ? 'success' : 'warning'" effect="light">
              {{ statusLabel(row.artifactStatus) }}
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
          layout="prev, pager, next, total"
          @current-change="changePage"
        />
      </div>
    </el-card>

    <el-card shadow="never" class="admission-card">
      <template #header>
        <div class="section-heading">
          <h2>接入登记</h2>
        </div>
      </template>
      <el-alert v-if="actionError" :title="actionError" type="error" :closable="false" show-icon />
      <section class="builtin-registration">
        <div>
          <h3>系统内置</h3>
          <p class="hint">选择系统提供的实现版本并登记。</p>
        </div>
        <el-form inline @submit.prevent="registerBuiltin">
          <el-form-item label="内置版本">
            <el-select
              v-model="builtinKey"
              :loading="catalogLoading"
              placeholder="选择内置版本"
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
          <el-form-item>
            <el-button type="primary" native-type="submit" :loading="saving" :disabled="!builtinKey"
              >登记所选版本</el-button
            >
          </el-form-item>
        </el-form>
      </section>
      <el-alert
        v-if="catalogError"
        :title="catalogError"
        type="warning"
        :closable="false"
        show-icon
      />
      <el-collapse class="source-admission">
        <el-collapse-item title="单文件上传 / 开发端接入" name="admission">
          <el-form label-position="top" class="capability-form" @submit.prevent>
            <el-form-item label="操作密钥">
              <el-input
                v-model="capability"
                type="password"
                show-password
                autocomplete="off"
                placeholder="用于上传与自定义检查，仅在当前页面保留"
              />
            </el-form-item>
          </el-form>
          <StrategySourceAdmission
            :capability="capability"
            :detail-epoch="detailEpoch"
            @admitted="admitted"
          />
        </el-collapse-item>
      </el-collapse>
    </el-card>
  </div>
</template>

<script setup lang="ts" name="strategyImplementations">
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  getStrategyBuiltins,
  queryStrategyImplementations,
  registerStrategyImplementation,
} from '/@/api/strategy/implementationApi';
import type { StrategyBuiltin, StrategyImplementationView } from '/@/types/strategyImplementation';
import StrategySourceAdmission from './StrategySourceAdmission.vue';
import {
  failureMessage,
  identityKey,
  implementationSources as sources,
  implementationStages as stages,
  kindLabel,
  statusLabel,
} from './implementationPresentation';

/** 列表只负责筛选与接入；详情以编码、版本独立导航。 */
const route = useRoute();
const router = useRouter();
const textQuery = (key: string): string =>
  typeof route.query[key] === 'string' ? (route.query[key] as string) : '';
const filters = reactive({
  keyword: textQuery('keyword'),
  kind: textQuery('kind'),
  stage: textQuery('stage'),
  source: textQuery('source'),
});
const initialPage = Number(textQuery('pageNo'));
const pageNo = ref(Number.isSafeInteger(initialPage) && initialPage > 0 ? initialPage : 1);
const records = ref<StrategyImplementationView[]>([]);
const builtins = ref<StrategyBuiltin[]>([]);
const builtinKey = ref('');
const capability = ref('');
const total = ref(0);
const loading = ref(false);
const catalogLoading = ref(false);
const saving = ref(false);
const listError = ref('');
const catalogError = ref('');
const actionError = ref('');
const detailEpoch = ref(0);
let active = true;
let listEpoch = 0;

/** 只接收当前查询结果；查询失败时保留上次列表供重试。 */
async function loadList(): Promise<void> {
  const epoch = ++listEpoch;
  loading.value = true;
  listError.value = '';
  try {
    const result = await queryStrategyImplementations({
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

/** 携带当前筛选和页码，供返回列表时恢复。 */
function listQuery(): Record<string, string> {
  return { ...filters, pageNo: String(pageNo.value) };
}

/** 新查询从第一页开始。 */
function search(): void {
  pageNo.value = 1;
  void loadList();
}

/** 重置后立即显示全部版本。 */
function resetFilters(): void {
  Object.assign(filters, { keyword: '', kind: '', stage: '', source: '' });
  search();
}

/** 翻页保持当前筛选。 */
function changePage(value: number): void {
  pageNo.value = value;
  void loadList();
}

/** 离开列表立即失效接入回调，迟到登记不能覆盖用户的新导航。 */
async function openDetail(item: StrategyBuiltin): Promise<void> {
  detailEpoch.value++;
  await router.push({
    path: '/strategy-implementations/detail',
    query: { ...listQuery(), code: item.implementationCode, version: item.version },
  });
}

/** 兼容原列表页的详情链接，不丢失精确版本。 */
watch(
  () => [route.query.code, route.query.version],
  () => {
    if (typeof route.query.code === 'string' && typeof route.query.version === 'string') {
      void router.replace({ path: '/strategy-implementations/detail', query: { ...route.query } });
    }
  },
  { immediate: true },
);

/** 登记只发送服务端目录提供的标识。 */
async function registerBuiltin(): Promise<void> {
  const selected = builtins.value.find(
    (item) => identityKey(item) === builtinKey.value
  );
  if (!selected || saving.value) return;

  const epoch = detailEpoch.value;
  saving.value = true;
  actionError.value = '';

  try {
    await registerStrategyImplementation(selected);

    if (active && epoch === detailEpoch.value) {
      // 清空当前登记选项
      builtinKey.value = '';

      // 原地刷新策略实现列表和内置版本目录
      await Promise.all([loadList(), loadCatalog()]);
    }
  } catch (failure) {
    if (active && epoch === detailEpoch.value) {
      actionError.value = failureMessage(failure);
    }
  } finally {
    if (active) saving.value = false;
  }
}

/** 仅当前接入结果可跳转；失效回调只刷新仍在显示的列表。 */
async function admitted(item: StrategyImplementationView, epoch: number): Promise<void> {
  if (!active) return;
  // if (epoch === detailEpoch.value) await openDetail(item);
  if (active) await loadList();
}

/** 内置目录查询失败不影响已登记列表。 */
async function loadCatalog(): Promise<void> {
  catalogLoading.value = true;
  catalogError.value = '';
  try {
    const result = await getStrategyBuiltins();
    if (active) builtins.value = result;
  } catch (failure) {
    if (active) catalogError.value = failureMessage(failure);
  } finally {
    if (active) catalogLoading.value = false;
  }
}

onMounted(() => {
  void loadList();
  void loadCatalog();
});
onBeforeUnmount(() => {
  active = false;
  capability.value = '';
  listEpoch++;
  detailEpoch.value++;
});
</script>

<style scoped>
.strategy-implementations.layout-padding {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-width: 0;
  overflow-y: auto;
  overflow-x: hidden;
}
.page-heading {
  flex-shrink: 0;
}
.page-heading,
.section-heading,
.builtin-registration {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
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
h3 {
  margin: 0 0 8px;
  font-size: 15px;
}
p {
  margin: 8px 0 0;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}
.hint {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.el-card {
  flex-shrink: 0;
  border-radius: 12px;
}
.filters {
  display: grid;
  grid-template-columns: minmax(200px, 1.5fr) repeat(3, minmax(130px, 1fr)) auto;
  gap: 16px;
}
.filters :deep(.el-select) {
  width: 100%;
}
.filter-actions {
  display: flex;
  align-items: flex-end;
  padding-bottom: 18px;
}
.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 20px;
  overflow-x: auto;
}
.builtin-registration {
  padding: 4px 0 18px;
  flex-wrap: wrap;
}
.builtin-registration .el-form-item {
  margin-bottom: 0;
}
.builtin-registration :deep(.el-select) {
  width: 300px;
}
.capability-form {
  max-width: 620px;
  padding-top: 14px;
}
.el-alert {
  margin-bottom: 16px;
}
.source-admission :deep(.el-collapse-item__header) {
  font-weight: 600;
}
@media (max-width: 1100px) {
  .filters {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .filter-actions {
    padding-bottom: 0;
    margin-bottom: 18px;
  }
}
@media (max-width: 600px) {
  .filters {
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
  }
  .page-heading,
  .section-heading {
    align-items: flex-start;
    flex-wrap: wrap;
  }
  .builtin-registration :deep(.el-select) {
    width: 100%;
  }
  .builtin-registration :deep(.el-form-item) {
    display: flex;
    margin: 0 0 12px;
  }
}
</style>
