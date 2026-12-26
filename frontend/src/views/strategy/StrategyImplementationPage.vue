<template>
  <div class="strategy-implementations layout-padding">
    <el-card shadow="never">
      <template #header>
        <strong>策略实现与固定版本</strong>
      </template>
      <el-alert
        title="内置、单文件上传及开发端注册生成固定版本。检查通过仅证明契约与有界样例；正式运行还须通过固定版本及运行准入。"
        type="info"
        :closable="false"
      />
      <el-form-item label="本次受限操作授权密钥"
        ><el-input
          v-model="capability"
          type="password"
          show-password
          autocomplete="off"
          placeholder="仅保存在本页内存，用于自定义检查、原文件读取及代码清理"
      /></el-form-item>
      <el-form inline class="filters" @submit.prevent="search">
        <el-form-item label="关键词">
          <el-input v-model="filters.keyword" maxlength="100" placeholder="编码或名称" />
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
        <el-form-item label="来源"
          ><el-select v-model="filters.source" clearable
            ><el-option
              v-for="(label, key) in sources"
              :key="key"
              :label="label"
              :value="key" /></el-select
        ></el-form-item>
        <el-form-item>
          <el-button :loading="loading" @click="search">查询</el-button>
        </el-form-item>
      </el-form>
      <el-alert v-if="listError" :title="listError" type="error" :closable="false" />
      <el-table
        v-loading="loading"
        :data="records"
        :row-key="identityKey"
        empty-text="暂无已登记版本"
      >
        <el-table-column prop="implementationCode" label="实现编码" min-width="180" />
        <el-table-column prop="name" label="名称" min-width="180" />
        <el-table-column prop="version" label="固定版本" width="110" />
        <el-table-column label="来源" width="100">
          <template #default="{ row }">{{ sources[row.source] || row.source }}</template>
        </el-table-column>
        <el-table-column label="类型 / 阶段" min-width="160">
          <template #default="{ row }">{{ kindLabel(row) }}</template>
        </el-table-column>
        <el-table-column label="制品状态" width="140">
          <template #default="{ row }">{{ statusLabel(row.artifactStatus) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="saving" @click="openDetail(row)"
              >查看原版本</el-button
            >
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        :current-page="pageNo"
        :page-size="20"
        :total="total"
        layout="prev, pager, next, total"
        @current-change="changePage"
      />
      <el-divider />
      <el-alert v-if="catalogError" :title="catalogError" type="warning" :closable="false" />
      <el-form inline @submit.prevent="registerBuiltin">
        <el-form-item label="受信内置版本">
          <el-select v-model="builtinKey" :loading="catalogLoading" placeholder="选择明确版本">
            <el-option
              v-for="item in builtins"
              :key="identityKey(item)"
              :label="identityKey(item)"
              :value="identityKey(item)"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button
            type="primary"
            :loading="saving"
            :disabled="!builtinKey"
            @click="registerBuiltin"
            >登记所选版本</el-button
          >
        </el-form-item>
      </el-form>
      <el-collapse
        ><el-collapse-item title="单文件上传 / 开发端接入" name="admission"
          ><StrategySourceAdmission
            :capability="capability"
            :detail-epoch="detailEpoch"
            @admitted="admitted" /></el-collapse-item
      ></el-collapse>
      <el-alert v-if="actionError" :title="actionError" type="error" :closable="false" />
    </el-card>

    <el-card v-if="route.query.code" v-loading="detailLoading" shadow="never" class="detail">
      <template #header>
        <strong>原版本详情</strong>
      </template>
      <el-alert v-if="detailError" :title="detailError" type="error" :closable="false" />
      <template v-if="detail">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="固定身份">{{ identityKey(detail) }}</el-descriptions-item>
          <el-descriptions-item label="来源 / 类型"
            >{{ sources[detail.source] }} / {{ kindLabel(detail) }}</el-descriptions-item
          >
          <el-descriptions-item label="SHA-256" :span="2"
            ><code>{{ detail.digest }}</code></el-descriptions-item
          >
          <el-descriptions-item label="登记状态">已登记</el-descriptions-item>
          <el-descriptions-item label="制品状态">{{
            statusLabel(detail.artifactStatus)
          }}</el-descriptions-item>
          <el-descriptions-item label="运行能力">{{ detail.artifactStatus === 'CLEANED' ? '代码已清理，不可执行' : '按固定发布版本及运行准入判断' }}</el-descriptions-item>
          <el-descriptions-item label="登记时间"
            >{{ detail.createdAt }}（上海）</el-descriptions-item
          >
          <el-descriptions-item label="环境声明">{{
            detail.declaration.environments.join(' / ')
          }}</el-descriptions-item>
          <el-descriptions-item label="事件 / 资产"
            >{{ detail.declaration.events.join(' / ') }} /
            {{ detail.declaration.assetTypes.join(' / ') }}</el-descriptions-item
          >
          <el-descriptions-item label="协议">{{
            detail.declaration.protocolVersion
          }}</el-descriptions-item>
          <el-descriptions-item label="输入 / 输出"
            >{{ detail.declaration.inputContract }} /
            {{ detail.declaration.outputContract }}</el-descriptions-item
          >
        </el-descriptions>
        <el-button :disabled="contentLoading || detail.artifactStatus === 'CLEANED'" @click="readContent(false)">查看原文件</el-button>
        <el-button :disabled="contentLoading || detail.artifactStatus === 'CLEANED'" @click="readContent(true)">下载原文件</el-button>
        <el-alert v-if="contentError" :title="contentError" type="error" :closable="false" />
        <pre v-if="originalContent">{{ originalContent }}</pre>
        <StrategyArtifactCleanup :identity="detail" :capability="capability" :detail-epoch="detailEpoch" @cleaned="cleaned" />
        <h3>固定参数定义</h3>
        <el-table :data="detail.declaration.parameters" row-key="code" empty-text="无参数">
          <el-table-column prop="code" label="编码" min-width="160" />
          <el-table-column prop="name" label="名称" min-width="160" />
          <el-table-column prop="type" label="类型" />
          <el-table-column label="必填">
            <template #default="{ row }">{{ row.required ? '是' : '否' }}</template>
          </el-table-column>
          <el-table-column prop="missingPolicy" label="缺省规则" />
          <el-table-column label="默认值">
            <template #default="{ row }">{{
              Object.prototype.hasOwnProperty.call(row, 'defaultValue')
                ? JSON.stringify(row.defaultValue)
                : '未声明'
            }}</template>
          </el-table-column>
        </el-table>
        <el-collapse>
          <el-collapse-item title="完整参数约束及依赖声明" name="definition">
            <pre>{{ JSON.stringify(detail.declaration, null, 2) }}</pre>
          </el-collapse-item>
        </el-collapse>
        <h3>检查依据</h3>
        <el-descriptions :column="2" border>
          <el-descriptions-item label="登记声明检查">{{
            statusLabel(detail.registrationCheck.declarationStatus)
          }}</el-descriptions-item>
          <el-descriptions-item label="登记检查时间"
            >{{ detail.registrationCheck.checkedAt }}（上海）</el-descriptions-item
          >
          <el-descriptions-item label="最近声明检查">{{
            statusLabel(detail.latestCheck?.declarationStatus)
          }}</el-descriptions-item>
          <el-descriptions-item label="最近运行依赖">{{
            statusLabel(detail.latestCheck?.dependencyStatus)
          }}</el-descriptions-item>
          <el-descriptions-item label="最近检查时间"
            >{{ detail.latestCheck?.checkedAt || '未检查' }}（上海）</el-descriptions-item
          >
        </el-descriptions>
        <el-table :data="detail.latestCheck?.diagnostics || []" empty-text="最近检查无失败诊断">
          <el-table-column prop="code" label="诊断编码" min-width="180" />
          <el-table-column prop="path" label="字段" min-width="160" />
          <el-table-column prop="message" label="原因" min-width="220" />
        </el-table>
        <el-button :loading="saving" :disabled="detailLoading || detail.artifactStatus === 'CLEANED'" @click="recheck"
          >重新检查原字节与依赖</el-button
        >
      </template>
    </el-card>
  </div>
</template>

<script setup lang="ts" name="strategyImplementations">
import StrategyArtifactCleanup from './StrategyArtifactCleanup.vue';
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  checkStrategyImplementation,
  getStrategyContent,
  getStrategyBuiltins,
  getStrategyImplementation,
  queryStrategyImplementations,
  registerStrategyImplementation,
} from '/@/api/strategy/implementationApi';
import type { StrategyBuiltin, StrategyImplementationView } from '/@/types/strategyImplementation';

import StrategySourceAdmission from './StrategySourceAdmission.vue';

/** 固定版本目录及原读详情；操作身份隔离迟到响应。 */
const route = useRoute();
const router = useRouter();
const records = ref<StrategyImplementationView[]>([]);
const detail = ref<StrategyImplementationView | null>(null);
const builtins = ref<StrategyBuiltin[]>([]);
const builtinKey = ref('');
const filters = reactive({ keyword: '', kind: '', stage: '', source: '' });
const capability = ref('');
const originalContent = ref('');
const contentError = ref('');
const contentLoading = ref(false);
const sources: Record<string, string> = {
  BUILTIN: '系统内置',
  UPLOAD: '文件上传',
  DEVELOPMENT: '开发端注册',
};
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
const detailEpoch = ref(0);

/** 固定逻辑身份用于行键、目录选择和刷新恢复。 */
function identityKey(item: StrategyBuiltin): string {
  return `${item.implementationCode}@${item.version}`;
}

/** 类型展示不把完整型强制拆为四阶段。 */
function kindLabel(item: StrategyImplementationView): string {
  return item.kind === 'COMPLETE' ? '完整型' : `阶段型 / ${stages[item.stage || ''] || item.stage}`;
}

/** 分层状态使用明确中文，未知值保持可见。 */
function statusLabel(status?: string): string {
  const labels: Record<string, string> = {
    PASSED: '通过',
    FAILED: '失败',
    NOT_CHECKED: '未检查',
    PRESENT: '原字节完整',
    CLEANED: '已清理，历史保留',
    MISSING: '缺失',
    DIGEST_MISMATCH: '内容不符',
    SATISFIED: '版本满足',
    INCOMPATIBLE: '不兼容',
  };
  return status ? labels[status] || status : '未检查';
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
    const result = await queryStrategyImplementations({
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
async function openDetail(item: StrategyBuiltin): Promise<void> {
  await router.replace({
    query: { ...route.query, code: item.implementationCode, version: item.version },
  });
}

/** 切换详情先失效旧数据，避免迟到原版本覆盖新身份。 */
async function loadDetail(): Promise<void> {
  const epoch = ++detailEpoch.value;
  detail.value = null;
  originalContent.value = '';
  contentError.value = '';
  contentLoading.value = false;
  detailError.value = '';
  detailLoading.value = false;
  if (typeof route.query.code !== 'string' || typeof route.query.version !== 'string') return;
  detailLoading.value = true;
  try {
    const result = await getStrategyImplementation({
      implementationCode: route.query.code,
      version: route.query.version,
    });
    if (active && epoch === detailEpoch.value) detail.value = result;
  } catch (failure) {
    if (active && epoch === detailEpoch.value) detailError.value = message(failure);
  } finally {
    if (active && epoch === detailEpoch.value) detailLoading.value = false;
  }
}

/** 登记仅发送从服务端目录选出的精确身份。 */
async function registerBuiltin(): Promise<void> {
  const selected = builtins.value.find((item) => identityKey(item) === builtinKey.value);
  if (!selected || saving.value) return;
  saving.value = true;
  actionError.value = '';
  try {
    const result = await registerStrategyImplementation(selected);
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
  const epoch = detailEpoch.value;
  const original = detail.value;
  saving.value = true;
  actionError.value = '';
  try {
    const result = await checkStrategyImplementation(original, capability.value);
    if (active && epoch === detailEpoch.value) detail.value = result;
    if (active) await loadList();
  } catch (failure) {
    if (active) actionError.value = message(failure);
  } finally {
    if (active) saving.value = false;
  }
}

/** A committed cleanup clears original source and invalidates outstanding downloads before refreshing. */
async function cleaned(epoch: number, uncertain = false): Promise<void> {
  if (!active || epoch !== detailEpoch.value) return;
  actionError.value = uncertain ? '清理响应未确认，已丢弃缓存原文并重新核对原身份状态；请以刷新结果为准。' : '';
  await loadDetail();
  await loadList();
}

/** Admission refreshes exact identities without starting a strategy. */
async function admitted(item: StrategyImplementationView, epoch: number): Promise<void> {
  if (!active) return;
  if (epoch === detailEpoch.value) await openDetail(item);
  await loadList();
}

/** Original reads use the selected identity; late content cannot cross a route change. */
async function readContent(download: boolean): Promise<void> {
  if (!detail.value || contentLoading.value) return;
  const original = detail.value;
  const epoch = detailEpoch.value;
  contentLoading.value = true;
  contentError.value = '';
  try {
    const blob = await getStrategyContent(original, capability.value);
    const text = download ? '' : await blob.text();
    if (!active || epoch !== detailEpoch.value) return;
    if (download) {
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = `${identityKey(original)}.${original.source === 'BUILTIN' ? 'json' : 'py'}`;
      link.click();
      URL.revokeObjectURL(url);
    } else originalContent.value = text;
  } catch (failure) {
    if (active && epoch === detailEpoch.value) contentError.value = message(failure);
  } finally {
    if (active && epoch === detailEpoch.value) contentLoading.value = false;
  }
}

/** 目录失败与已登记元数据查询相互独立。 */
async function loadCatalog(): Promise<void> {
  catalogLoading.value = true;
  try {
    const result = await getStrategyBuiltins();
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
  originalContent.value = '';
  listEpoch++;
  detailEpoch.value++;
});
</script>

<style scoped>
.filters {
  margin-top: 20px;
}
.strategy-implementations :deep(.el-select) {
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
