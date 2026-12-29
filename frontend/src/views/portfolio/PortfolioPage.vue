<template>
  <div class="portfolio-page">
    <el-card shadow="never">
      <div class="toolbar">
        <div>
          <h2>组合</h2>
          <p>统一查询独立组合与日常账户组合；账户来源只读，资产及日终事实由H账户提供。</p>
        </div>
        <el-button type="primary" @click="openCreate">新建组合</el-button>
      </div>
      <el-form inline class="search-form" @submit.prevent="search">
        <el-form-item label="名称或编码">
          <el-input v-model="filters.keyword" clearable @keyup.enter="search" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="filters.portfolioType" clearable
            ><el-option label="自定义" value="CUSTOM" /><el-option label="策略" value="STRATEGY"
          /></el-select>
        </el-form-item>
        <el-form-item label="来源">
          <el-select v-model="filters.source" clearable
            ><el-option label="独立" value="INDEPENDENT" /><el-option label="账户" value="ACCOUNT"
          /></el-select>
        </el-form-item>
        <el-form-item label="资产类别">
          <el-select v-model="filters.assetType" clearable>
            <el-option
              v-for="item in capabilities"
              :key="item.assetType"
              :label="item.displayName"
              :value="item.assetType"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" clearable>
            <el-option label="草稿" value="DRAFT" />
            <el-option label="已发布" value="PUBLISHED" />
            <el-option label="已归档" value="ARCHIVED" />
            <el-option label="账户启用" value="ENABLED" />
            <el-option label="账户停用" value="DISABLED" />
          </el-select>
        </el-form-item>
        <el-form-item><el-button @click="search">查询</el-button></el-form-item>
      </el-form>
      <el-alert v-if="loadError" type="error" :closable="false" :title="loadError" />
      <el-table v-loading="loading" :data="rows" row-key="id" empty-text="当前条件下无组合">
        <el-table-column prop="code" label="编码" min-width="150" />
        <el-table-column prop="name" label="名称" min-width="160" />
        <el-table-column label="类型 / 固定版本" min-width="160"
          ><template #default="{ row }">{{
            row.portfolioType === 'STRATEGY' ? `策略 · ${row.strategyVersion}` : '自定义'
          }}</template></el-table-column
        >
        <el-table-column label="来源" width="130">
          <template #default="{ row }">{{
            row.source === 'ACCOUNT' ? 'H账户 · 只读' : '独立'
          }}</template>
        </el-table-column>
        <el-table-column label="资产类别" min-width="140">
          <template #default="{ row }">{{ categoryText(row.assetTypes) }}</template>
        </el-table-column>
        <el-table-column label="成员数量" width="100">
          <template #default="{ row }">{{ row.memberCount }}</template>
        </el-table-column>
        <el-table-column label="最新净值" min-width="170">
          <template #default="{ row }">
            {{ row.latestNavDate || '暂无' }} ·
            {{ row.netValue == null ? row.valuationUnavailableReason : formatNav(row.netValue) }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }"
            ><el-tag :type="statusColor(row.status)">{{ statusText(row.status) }}</el-tag></template
          >
        </el-table-column>
        <el-table-column label="操作" width="310" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button v-if="row.capabilities.canEdit" link type="primary" @click="openEdit(row)"
              >编辑</el-button
            >
            <el-button v-if="row.capabilities.canCopy" link type="primary" @click="openCopy(row)"
              >复制</el-button
            >
            <el-button v-if="row.capabilities.canArchive" link type="warning" @click="archive(row)"
              >归档</el-button
            >
            <el-button v-if="row.capabilities.canDelete" link type="danger" @click="remove(row)"
              >删除</el-button
            >
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        v-model:current-page="pageNo"
        v-model:page-size="pageSize"
        class="pagination"
        :total="total"
        :page-sizes="[10, 20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        @current-change="load"
        @size-change="resize"
      />
    </el-card>

    <el-dialog v-model="dialogOpen" :title="dialogTitle" width="620px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px" :disabled="saving">
        <el-form-item v-if="dialogMode === 'create'" label="组合类型">
          <el-radio-group v-model="form.portfolioType"
            ><el-radio label="CUSTOM">自定义</el-radio
            ><el-radio label="STRATEGY">策略组合</el-radio></el-radio-group
          >
        </el-form-item>
        <PortfolioStrategyPicker
          v-if="dialogOpen && dialogMode === 'create' && form.portfolioType === 'STRATEGY'"
          :key="dialogEpoch"
          @selected="selectedStrategy = $event"
        />
        <el-form-item
          v-if="dialogMode === 'edit' && form.portfolioType === 'STRATEGY'"
          label="固定策略"
        >
          {{ source?.strategyId }} · {{ source?.strategyVersion }}（不可更换）
        </el-form-item>
        <el-form-item v-if="dialogMode !== 'edit'" label="组合编码" prop="code">
          <el-input v-model="form.code" maxlength="64" :disabled="dialogMode === 'edit'" />
        </el-form-item>
        <el-form-item label="组合名称" prop="name">
          <el-input v-model="form.name" maxlength="100" />
        </el-form-item>
        <el-form-item label="说明" prop="description">
          <el-input
            v-model="form.description"
            type="textarea"
            maxlength="1000"
            show-word-limit
            :disabled="dialogMode === 'copy'"
          />
        </el-form-item>
        <el-form-item v-if="form.portfolioType === 'STRATEGY'" label="资产类别"
          >STOCK（继承固定版本，只读）</el-form-item
        >
        <el-form-item v-else label="资产类别">
          <el-select
            v-model="form.assetTypes"
            multiple
            clearable
            placeholder="不限定"
            style="width: 100%"
            :disabled="dialogMode === 'copy' || (dialogMode === 'edit' && !!source?.fixedAssetType)"
          >
            <el-option
              v-for="item in supportedCapabilities"
              :key="item.assetType"
              :label="item.displayName"
              :value="item.assetType"
            />
          </el-select>
          <small>股票与指数不可混选；留空表示暂不限定类别。</small>
        </el-form-item>
        <el-form-item label="可选基准">
          <el-select
            v-model="form.benchmark"
            filterable
            remote
            clearable
            reserve-keyword
            :remote-method="searchBenchmarks"
            :loading="benchmarkLoading"
            value-key="targetCode"
            placeholder="输入指数代码或名称"
            :disabled="dialogMode === 'copy'"
          >
            <el-option
              v-for="item in benchmarkOptions"
              :key="item.targetCode"
              :label="`${item.targetCode} ${item.targetName}`"
              :value="item"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogOpen = false">取消</el-button>
        <el-button
          type="primary"
          :loading="saving"
          :disabled="
            saving ||
            (dialogMode === 'create' && form.portfolioType === 'STRATEGY' && !selectedStrategy)
          "
          @click="save"
          >保存</el-button
        >
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { targetTypeText } from '/@/utils/marketUtils';
import { formatNav } from '/@/utils/investmentDisplay';
import PortfolioStrategyPicker from './PortfolioStrategyPicker.vue';
import type { StrategyVersionView } from '/@/api/strategy/versionApi';
import { useRouter } from 'vue-router';
import { useRoute } from 'vue-router';
import { ElMessage, ElMessageBox } from 'element-plus';
import type { FormInstance, FormRules } from 'element-plus';
import {
  archivePortfolio,
  copyPortfolio,
  createPortfolio,
  deletePortfolio,
  getPortfolio,
  queryPortfolioCapabilities,
  queryPortfolioPage,
  searchPortfolioBenchmarks,
  updatePortfolio,
} from '/@/api/portfolio/portfolioApi';
import type {
  PortfolioAssetCapability,
  PortfolioBenchmark,
  PortfolioSaveRequest,
  PortfolioView,
} from '/@/types/portfolio';

/** G1主档页仅提交可编辑副本，成员/发布/净值均不造假。 */
const router = useRouter();
const route = useRoute();
const rows = ref<PortfolioView[]>([]);
const capabilities = ref<PortfolioAssetCapability[]>([]);
const loading = ref(false);
const saving = ref(false);
const loadError = ref('');
const total = ref(0);
const pageNo = ref(1);
const pageSize = ref(20);
const serial = ref(0);
const filters = reactive({
  keyword: '',
  portfolioType: undefined as string | undefined,
  source: undefined as string | undefined,
  assetType: undefined as string | undefined,
  status: undefined as string | undefined,
});
const dialogOpen = ref(false);
const dialogEpoch = ref(0);
const selectedStrategy = ref<StrategyVersionView | null>(null);
const dialogMode = ref<'create' | 'edit' | 'copy'>('create');
const source = ref<PortfolioView | null>(null);
const formRef = ref<FormInstance>();
const form = reactive({
  portfolioType: 'CUSTOM' as 'CUSTOM' | 'STRATEGY',
  code: '',
  name: '',
  description: '',
  assetTypes: [] as string[],
  benchmark: null as PortfolioBenchmark | null,
});
const benchmarkOptions = ref<Array<{ targetCode: string; targetName: string }>>([]);
const benchmarkLoading = ref(false);
const supportedCapabilities = computed(() =>
  capabilities.value.filter((item) => item.portfolioSupported),
);
const dialogTitle = computed(
  () =>
    ({ create: '新建独立组合', edit: '编辑组合基础信息', copy: '复制为新自定义组合' }[
      dialogMode.value
    ]),
);
const rules: FormRules = {
  code: [
    { required: true, message: '请输入组合编码', trigger: 'blur' },
    {
      pattern: /^[A-Za-z0-9_-]{1,64}$/,
      message: '仅允许1至64位字母、数字、下划线和连字符',
      trigger: 'blur',
    },
  ],
  name: [
    { required: true, whitespace: true, message: '请输入组合名称', trigger: 'blur' },
    { max: 100, message: '组合名称不能超过100字符', trigger: 'blur' },
  ],
  description: [{ max: 1000, message: '说明不能超过1000字符', trigger: 'blur' }],
};

/** 拉取能力与列表；序号使条件切换后的迟到响应失效。 */
async function load() {
  const current = ++serial.value;
  loading.value = true;
  loadError.value = '';
  rows.value = [];
  try {
    const page = await queryPortfolioPage({
      ...filters,
      pageNo: pageNo.value,
      pageSize: pageSize.value,
    });
    if (current !== serial.value) return;
    rows.value = page.records || [];
    total.value = page.total || 0;
  } catch (error) {
    if (current === serial.value)
      loadError.value = error instanceof Error ? error.message : '组合列表加载失败';
  } finally {
    if (current === serial.value) loading.value = false;
  }
}

/** 查询条件改变返回第一页。 */
function search() {
  pageNo.value = 1;
  void load();
}

/** 修改每页条数后重新取数。 */
function resize() {
  pageNo.value = 1;
  void load();
}

/** 独立生命周期与H账户启停状态分别展示。 */
function statusText(status: string) {
  return (
    (
      {
        DRAFT: '未发布',
        PUBLISHED: '已发布',
        ARCHIVED: '已归档',
        ENABLED: '账户启用',
        DISABLED: '账户停用',
      } as Record<string, string>
    )[status] || status
  );
}

/** 类别为空明示未限定。 */
function categoryText(types: string[]) {
  return types.length ? types.map(targetTypeText).join('、') : '不限定';
}

function statusColor(status: string): 'success' | 'warning' | 'info' | 'danger' {
  if (status === 'PUBLISHED' || status === 'ENABLED') return 'success';
  if (status === 'DRAFT') return 'warning';
  if (status === 'DISABLED') return 'danger';
  return 'info';
}

/** 展开主档详情。 */
function openDetail(row: PortfolioView) {
  void router.push(`/portfolio/${encodeURIComponent(row.id)}`);
}

/** 初始化新建编辑副本。 */
function openCreate() {
  begin('create', null);
}

/** 编辑只从原对象复制字段到表单。 */
function openEdit(row: PortfolioView) {
  begin('edit', row);
}

/** 复制仅复制当前主档基础信息。 */
function openCopy(row: PortfolioView) {
  begin('copy', row);
}

function begin(mode: 'create' | 'edit' | 'copy', row: PortfolioView | null) {
  if (row?.source === 'ACCOUNT') return;
  dialogEpoch.value++;
  selectedStrategy.value = null;
  dialogMode.value = mode;
  source.value = row;
  Object.assign(form, {
    portfolioType: row?.portfolioType || 'CUSTOM',
    code: mode === 'create' ? '' : `${row?.code || ''}-COPY`,
    name: mode === 'create' ? '' : mode === 'edit' ? row?.name || '' : `${row?.name || ''}（副本）`,
    description: row?.description || '',
    assetTypes: [...(row?.assetTypes || [])],
    benchmark: row?.benchmark ? { ...row.benchmark } : null,
  });
  benchmarkOptions.value = form.benchmark ? [form.benchmark] : [];
  dialogOpen.value = true;
}

/** 查询A已发布指数候选，不吞掉选定身份以外的行情/绩效。 */
async function searchBenchmarks(keyword: string) {
  if (!keyword.trim()) {
    benchmarkOptions.value = [];
    return;
  }
  benchmarkLoading.value = true;
  try {
    benchmarkOptions.value = await searchPortfolioBenchmarks(keyword.trim());
  } finally {
    benchmarkLoading.value = false;
  }
}

/** 保存创建/编辑/复制；服务端仍复核所有规则与状态。 */
async function save() {
  if (!formRef.value || saving.value) return;
  const token = dialogEpoch.value;
  await formRef.value.validate();
  if (token !== dialogEpoch.value || !dialogOpen.value) return;
  if (form.portfolioType === 'STRATEGY' && dialogMode.value === 'create' && !selectedStrategy.value)
    return;
  saving.value = true;
  try {
    const base: PortfolioSaveRequest = {
      code: form.code.trim().toUpperCase(),
      name: form.name.trim(),
      description: form.description.trim() || null,
      portfolioType: form.portfolioType,
      source: 'INDEPENDENT',
      strategyId:
        form.portfolioType === 'STRATEGY'
          ? source.value?.strategyId || selectedStrategy.value?.strategyId
          : null,
      strategyVersion:
        form.portfolioType === 'STRATEGY'
          ? source.value?.strategyVersion || selectedStrategy.value?.version
          : null,
      assetTypes:
        form.portfolioType === 'STRATEGY'
          ? ['STOCK']
          : ([...form.assetTypes] as PortfolioSaveRequest['assetTypes']),
      benchmark: form.benchmark,
    };
    if (dialogMode.value === 'edit' && source.value)
      await updatePortfolio(source.value.id, {
        ...base,
        code: source.value.code,
        version: source.value.version,
      });
    else if (dialogMode.value === 'copy' && source.value)
      await copyPortfolio(source.value.id, {
        code: base.code,
        name: base.name,
        version: source.value.version,
      });
    else await createPortfolio(base);
    if (token !== dialogEpoch.value) return;
    ElMessage.success(dialogMode.value === 'copy' ? '已复制为新草稿' : '组合主档已保存');
    dialogOpen.value = false;
    await load();
  } catch {
    /* HTTP 层已显示业务错误；保留编辑副本供用户修正。 */
  } finally {
    if (token === dialogEpoch.value) saving.value = false;
  }
}

/** 后端状态守卫是最终依据。 */
async function archive(row: PortfolioView) {
  try {
    await ElMessageBox.confirm(
      `归档组合“${row.name}”？归档后仅保留适用查询与历史，不能恢复运行。`,
      '归档确认',
    );
    await archivePortfolio(row.id, row.version);
    ElMessage.success('组合已归档');
    await load();
  } catch {
    /* 取消或错误不改变列表状态。 */
  }
}

/** 仅删除未发布主档。 */
async function remove(row: PortfolioView) {
  try {
    await ElMessageBox.confirm(`删除组合“${row.name}”？此操作不可恢复。`, '删除确认', {
      type: 'warning',
    });
    await deletePortfolio(row.id, row.version);
    ElMessage.success('组合已删除');
    await load();
  } catch {
    /* 取消或错误不改变列表状态。 */
  }
}

watch(dialogOpen, (open) => {
  if (!open) {
    dialogEpoch.value++;
    saving.value = false;
  }
});
watch(
  () => form.portfolioType,
  () => {
    selectedStrategy.value = null;
  },
);
onBeforeUnmount(() => {
  serial.value++;
  dialogEpoch.value++;
});

onMounted(async () => {
  try {
    capabilities.value = await queryPortfolioCapabilities();
    await load();
    const editId = typeof route.query.edit === 'string' ? route.query.edit : '';
    if (editId) {
      const token = dialogEpoch.value;
      const original = await getPortfolio(editId);
      if (token === dialogEpoch.value) openEdit(original);
    }
  } catch {
    loadError.value = '组合能力暂不可用';
  }
});
</script>

<style scoped>
.search-form {
  display: grid;
  grid-template-columns: minmax(160px, 1.5fr) repeat(4, minmax(110px, 1fr)) auto;
  gap: 10px;
}
.search-form :deep(.el-form-item) {
  margin-right: 0;
  min-width: 0;
}
.search-form :deep(.el-form-item__content) {
  min-width: 0;
}
.search-form :deep(.el-input),
.search-form :deep(.el-select) {
  width: 100%;
  min-width: 0;
}
@media (max-width: 1150px) {
  .search-form {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
.portfolio-page {
  padding: 18px;
}

.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 18px;
}

.toolbar h2 {
  margin: 0 0 6px;
  color: var(--el-text-color-primary);
}

.toolbar p,
small {
  margin: 0;
  color: var(--el-text-color-secondary);
}

.pagination {
  justify-content: flex-end;
  margin-top: 18px;
}
</style>
