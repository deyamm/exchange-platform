<template>
  <div class="strategy-templates layout-padding">
    <el-card shadow="never">
      <template #header><strong>固定策略模板</strong></template>
      <el-alert
        title="上传及开发端接入会同时生成固定模板；内置模板在登记实现后选择明确版本。检查不代表收益或全历史可运行。"
        type="info"
        :closable="false"
      />
      <el-form-item label="本次受限操作授权密钥"
        ><el-input v-model="capability" type="password" autocomplete="off"
      /></el-form-item>
      <el-form inline class="filters" @submit.prevent="search">
        <el-form-item label="关键词"
          ><el-input v-model="filters.keyword" maxlength="100" placeholder="编码或名称"
        /></el-form-item>
        <el-form-item label="类型"
          ><el-select v-model="filters.kind" clearable
            ><el-option label="阶段模板" value="STAGE" /><el-option
              label="完整模板"
              value="COMPLETE" /></el-select
        ></el-form-item>
        <el-form-item label="阶段"
          ><el-select v-model="filters.stage" clearable
            ><el-option
              v-for="(label, key) in stages"
              :key="key"
              :label="label"
              :value="key" /></el-select
        ></el-form-item>
        <el-form-item label="来源"
          ><el-select v-model="filters.source" clearable
            ><el-option label="系统内置" value="BUILTIN" /><el-option
              label="文件上传"
              value="UPLOAD" /><el-option label="开发端注册" value="DEVELOPMENT" /></el-select
        ></el-form-item>
        <el-form-item label="能力"
          ><el-select v-model="filters.capability" clearable
            ><el-option label="股票" value="STOCK" /><el-option
              label="指数"
              value="INDEX" /><el-option label="独立组合" value="INDEPENDENT_PORTFOLIO" /><el-option
              label="模拟账户"
              value="DAILY_ACCOUNT" /><el-option
              label="历史回测声明"
              value="HISTORICAL_BACKTEST" /><el-option
              label="退出风控事件"
              value="EXIT_RISK" /></el-select
        ></el-form-item>
        <el-form-item><el-button :loading="loading" @click="search">查询</el-button></el-form-item>
      </el-form>
      <el-alert v-if="listError" :title="listError" type="error" :closable="false" />
      <el-table
        v-loading="loading"
        :data="records"
        :row-key="identityKey"
        empty-text="暂无已登记模板版本"
      >
        <el-table-column prop="templateCode" label="模板编码" min-width="180" /><el-table-column
          prop="name"
          label="名称"
          min-width="180"
        /><el-table-column prop="version" label="固定版本" width="110" />
        <el-table-column label="类型 / 阶段" min-width="150"
          ><template #default="{ row }">{{ kindLabel(row) }}</template></el-table-column
        >
        <el-table-column label="来源" width="100"
          ><template #default="{ row }">{{
            sources[row.source] || row.source
          }}</template></el-table-column
        >
        <el-table-column label="引用状态" width="130"
          ><template #default="{ row }">{{
            row.availability === 'REFERENCEABLE' ? '可供引用' : '不可用'
          }}</template></el-table-column
        >
        <el-table-column label="操作" width="130"
          ><template #default="{ row }"
            ><el-button link type="primary" :disabled="saving" @click="openDetail(row)"
              >查看原版本</el-button
            ></template
          ></el-table-column
        >
      </el-table>
      <el-pagination
        :current-page="pageNo"
        :page-size="20"
        :total="total"
        layout="prev, pager, next, total"
        @current-change="changePage"
      />
      <el-divider /><el-alert
        v-if="catalogError"
        :title="catalogError"
        type="warning"
        :closable="false"
      />
      <el-form inline @submit.prevent="registerBuiltin"
        ><el-form-item label="内置固定版本"
          ><el-select v-model="builtinKey" :loading="catalogLoading" placeholder="选择明确版本"
            ><el-option
              v-for="item in builtins"
              :key="identityKey(item)"
              :label="identityKey(item)"
              :value="identityKey(item)" /></el-select
        ></el-form-item>
        <el-form-item
          ><el-button
            type="primary"
            :loading="saving"
            :disabled="!builtinKey"
            @click="registerBuiltin"
            >登记所选版本</el-button
          ></el-form-item
        ></el-form
      >
      <el-alert v-if="actionError" :title="actionError" type="error" :closable="false" />
    </el-card>
    <el-card v-if="route.query.code" v-loading="detailLoading" shadow="never" class="detail">
      <template #header><strong>模板原版本详情</strong></template>
      <el-alert v-if="detailError" :title="detailError" type="error" :closable="false" />
      <template v-if="detail">
        <el-alert
          :title="detail.diagnostic"
          :type="detail.availability === 'REFERENCEABLE' ? 'success' : 'warning'"
          :closable="false"
        />
        <el-descriptions :column="2" border>
          <el-descriptions-item label="来源">{{ sources[detail.source] }}</el-descriptions-item>
          <el-descriptions-item label="固定身份">{{ identityKey(detail) }}</el-descriptions-item
          ><el-descriptions-item label="类型 / 阶段">{{ kindLabel(detail) }}</el-descriptions-item>
          <el-descriptions-item label="固定实现"
            ><router-link
              :to="{
                path: '/strategy-implementations',
                query: { code: detail.implementationCode, version: detail.implementationVersion },
              }"
              >{{ detail.implementationCode }}@{{ detail.implementationVersion }}</router-link
            ></el-descriptions-item
          >
          <el-descriptions-item label="实现摘要"
            ><code>{{ detail.implementationDigest }}</code></el-descriptions-item
          ><el-descriptions-item label="说明" :span="2">{{
            detail.description
          }}</el-descriptions-item>
        </el-descriptions>
        <h3>固定只读参数定义</h3>
        <el-table :data="detail.parameters" row-key="code"
          ><el-table-column prop="code" label="编码" /><el-table-column
            prop="name"
            label="名称"
          /><el-table-column prop="type" label="类型" /><el-table-column
            prop="required"
            label="必填"
          /><el-table-column prop="missingPolicy" label="缺省处理" /><el-table-column label="默认值"
            ><template #default="{ row }">{{
              Object.prototype.hasOwnProperty.call(row, 'defaultValue')
                ? JSON.stringify(row.defaultValue)
                : '未声明'
            }}</template></el-table-column
          ></el-table
        >
        <el-collapse
          ><el-collapse-item title="递归参数约束及依赖" name="parameters">
            <pre>{{ JSON.stringify(detail.parameters, null, 2) }}</pre></el-collapse-item
          ><el-collapse-item title="能力与输入输出声明" name="capabilities">
            <pre>{{ JSON.stringify(detail.capabilities, null, 2) }}</pre>
          </el-collapse-item></el-collapse
        >
        <el-button :loading="saving" :disabled="detailLoading" @click="recheck"
          >复查固定实现</el-button
        >
      </template>
    </el-card>
  </div>
</template>

<script setup lang="ts" name="strategyTemplates">
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  checkStrategyTemplate,
  getStrategyTemplateBuiltins,
  getStrategyTemplate,
  queryStrategyTemplates,
  registerStrategyTemplate,
} from '/@/api/strategy/templateApi';
import type { StrategyTemplateBuiltin, StrategyTemplateView } from '/@/types/strategyTemplate';

/** 固定版本目录及原读详情；操作身份隔离迟到响应。 */
const route = useRoute();
const router = useRouter();
const records = ref<StrategyTemplateView[]>([]);
const detail = ref<StrategyTemplateView | null>(null);
const builtins = ref<StrategyTemplateBuiltin[]>([]);
const builtinKey = ref('');
const sources: Record<string, string> = {
  BUILTIN: '系统内置',
  UPLOAD: '文件上传',
  DEVELOPMENT: '开发端注册',
};
const capability = ref('');
const filters = reactive({ keyword: '', kind: '', stage: '', capability: '', source: '' });
const pageNo = ref(1);
const total = ref(0);
const loading = ref(false);
const detailLoading = ref(false);
const catalogLoading = ref(false);
const saving = ref(false);
const listError = ref('');
const detailError = ref('');
const catalogError = ref('');
const actionError = ref('');
const stages: Record<string, string> = {
  SELECTION: '标的选择',
  TIMING: '择时',
  POSITION: '仓位管理',
  EXIT_RISK: '退出风控',
};
let active = true;
let listEpoch = 0;
let detailEpoch = 0;

/** 固定逻辑身份用于行键、目录选择和刷新恢复。 */
function identityKey(item: StrategyTemplateBuiltin): string {
  return `${item.templateCode}@${item.version}`;
}

/** 类型展示不把完整型强制拆为四阶段。 */
function kindLabel(item: StrategyTemplateView): string {
  return item.kind === 'COMPLETE' ? '完整型' : `阶段型 / ${stages[item.stage || ''] || item.stage}`;
}

/** HTTP拦截器已有统一错误，页面保留此次操作失败状态。 */
function message(failure: unknown): string {
  if (failure instanceof Error) return failure.message;
  if (typeof failure === 'object' && failure !== null && 'message' in failure)
    return String(failure.message);
  return '请求失败，请重试';
}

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
    if (active && epoch === listEpoch) listError.value = message(failure);
  } finally {
    if (active && epoch === listEpoch) loading.value = false;
  }
}

/** 新筛选重置页码。 */
function search(): void {
  pageNo.value = 1;
  void loadList();
}

/** 翻页不改变固定版本详情身份。 */
function changePage(value: number): void {
  pageNo.value = value;
  void loadList();
}

/** URL保存原code/version，整页刷新仍查同一版本。 */
async function openDetail(item: StrategyTemplateBuiltin): Promise<void> {
  await router.replace({
    query: { ...route.query, code: item.templateCode, version: item.version },
  });
}

/** 切换详情先失效旧数据，避免迟到原版本覆盖新身份。 */
async function loadDetail(): Promise<void> {
  const epoch = ++detailEpoch;
  detail.value = null;
  detailError.value = '';
  detailLoading.value = false;
  if (typeof route.query.code !== 'string' || typeof route.query.version !== 'string') return;
  detailLoading.value = true;
  try {
    const result = await getStrategyTemplate({
      templateCode: route.query.code,
      version: route.query.version,
    });
    if (active && epoch === detailEpoch) detail.value = result;
  } catch (failure) {
    if (active && epoch === detailEpoch) detailError.value = message(failure);
  } finally {
    if (active && epoch === detailEpoch) detailLoading.value = false;
  }
}

/** 登记仅发送从服务端目录选出的精确身份。 */
async function registerBuiltin(): Promise<void> {
  const selected = builtins.value.find((item) => identityKey(item) === builtinKey.value);
  if (!selected || saving.value) return;
  saving.value = true;
  actionError.value = '';
  try {
    const result = await registerStrategyTemplate(selected);
    if (!active) return;
    await openDetail(result);
    await Promise.all([loadList(), loadDetail()]);
  } catch (failure) {
    if (active) actionError.value = message(failure);
  } finally {
    if (active) saving.value = false;
  }
}

/** 显式检查只更新当前身份，登记时原检查由后端保留。 */
async function recheck(): Promise<void> {
  if (!detail.value || saving.value) return;
  const epoch = detailEpoch;
  const original = detail.value;
  saving.value = true;
  actionError.value = '';
  try {
    const result = await checkStrategyTemplate(original, capability.value);
    if (active && epoch === detailEpoch) detail.value = result;
    if (active) await loadList();
  } catch (failure) {
    if (active) actionError.value = message(failure);
  } finally {
    if (active) saving.value = false;
  }
}

/** 目录失败与已登记元数据查询相互独立。 */
async function loadCatalog(): Promise<void> {
  catalogLoading.value = true;
  try {
    const result = await getStrategyTemplateBuiltins();
    if (active) builtins.value = result;
  } catch (failure) {
    if (active) catalogError.value = message(failure);
  } finally {
    if (active) catalogLoading.value = false;
  }
}

watch(() => [route.query.code, route.query.version], loadDetail, { immediate: true });
onMounted(() => {
  void loadList();
  void loadCatalog();
});
onBeforeUnmount(() => {
  active = false;
  capability.value = '';
  listEpoch++;
  detailEpoch++;
});
</script>

<style scoped>
.filters {
  margin-top: 20px;
}
.strategy-templates :deep(.el-select) {
  width: 240px;
}
.detail {
  margin-top: 20px;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
code {
  overflow-wrap: anywhere;
}
.el-pagination {
  margin-top: 16px;
}
</style>
