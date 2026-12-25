<template>
  <div class="strategy-runtime layout-padding">
    <el-card shadow="never">
      <template #header><strong>策略运行与原决策</strong></template>
      <el-form inline @submit.prevent="search">
        <el-form-item label="记录类型">
          <el-select v-model="kind" @change="changeKind">
            <el-option v-for="(label, value) in kinds" :key="value" :label="label" :value="value" />
          </el-select>
        </el-form-item>
        <el-form-item v-for="field in filterFields" :key="field.key" :label="field.label">
          <el-input
            v-model="filters[field.key]"
            :maxlength="field.key === 'version' ? 20 : 40"
            clearable
          />
        </el-form-item>
        <el-form-item v-if="kind !== 'instances'" label="事件ID"
          ><el-input v-model="filters.eventId" clearable
        /></el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" clearable>
            <el-option
              v-for="status in statuses[kind]"
              :key="status"
              :label="statusLabel(status)"
              :value="status"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="记录起时（上海）"
          ><el-date-picker
            v-model="filters.from"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
        /></el-form-item>
        <el-form-item label="记录止时（不含）"
          ><el-date-picker
            v-model="filters.until"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
        /></el-form-item>
        <el-button data-action="search" :loading="loading" @click="search">查询</el-button>
      </el-form>
      <el-alert v-if="listError" :title="listError" type="error" :closable="false" />
      <p v-if="listScope" class="list-scope">当前列表：{{ listScope }}</p>
      <section v-if="overview" class="overview">
        <span v-for="key in overviewKeys" :key="key"
          >{{ kinds[key] }}：{{ counts(overview[key]) }}</span
        >
        <p>
          最近事件：{{ overview.recentEvents[0]?.id || '暂无' }}；最近决策：{{
            overview.recentDecisions[0]?.id || '暂无'
          }}
        </p>
      </section>
      <el-table :data="rows" row-key="id" v-loading="loading" empty-text="暂无原记录">
        <el-table-column prop="id" label="原ID" min-width="180" />
        <el-table-column prop="strategyId" label="策略ID" min-width="160" />
        <el-table-column prop="version" label="固定版本" width="100" />
        <el-table-column prop="instanceId" label="实例ID" min-width="160" />
        <el-table-column label="状态" min-width="150"
          ><template #default="{ row }">{{ statusLabel(row.status) }}</template></el-table-column
        >
        <el-table-column prop="logicalTime" label="逻辑时间" min-width="180" />
        <el-table-column prop="recordedAt" label="记录时间" min-width="180" />
        <el-table-column label="操作" width="100"
          ><template #default="{ row }"
            ><el-button link @click="open(listKind, row.id)">查看原记录</el-button></template
          ></el-table-column
        >
      </el-table>
      <el-pagination
        :current-page="pageNo"
        :page-size="pageSize"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="page"
      />
    </el-card>
    <el-card class="original" shadow="never" v-loading="detailLoading">
      <template #header><strong>原记录详情</strong></template>
      <el-form inline @submit.prevent="open(kind, originalId)">
        <el-form-item label="原ID"><el-input v-model="originalId" maxlength="40" /></el-form-item>
        <el-button data-action="original" @click="open(kind, originalId)">按原ID读取</el-button>
      </el-form>
      <el-alert v-if="detailError" :title="detailError" type="error" :closable="false" />
      <template v-if="selected">
        <p class="original-identity">
          {{ selected.record.id }} · {{ selected.record.strategyId }} @
          {{ selected.record.version }} · {{ statusLabel(selected.record.status) }}
        </p>
        <p>
          环境 {{ selected.instance.environment }} / 对象
          {{ selected.instance.executionObjectId }} / 环境尝试
          {{ selected.instance.environmentAttemptId }}
        </p>
        <p>
          逻辑时点 {{ selected.record.logicalTime || '不适用' }}；实际执行
          {{ selected.event?.actualTime || '未记录' }}；记录时点
          {{ selected.record.recordedAt }}；结束
          {{ selected.record.finishedAt || '尚未结束或不适用' }}
        </p>
        <p v-if="selected.record.attemptNo">
          worker 尝试 {{ selected.record.attemptNo }}；尝试状态与原输出状态分别保留。
        </p>
        <div class="original-links">
          <el-button
            v-if="selected.record.eventId"
            link
            @click="related('runs', { eventId: selected.record.eventId })"
            >本事件全部尝试</el-button
          >
          <el-button link @click="related('events', { instanceId: selected.record.instanceId })"
            >本实例事件</el-button
          >
          <el-button
            v-if="selected.record.decisionId && kind !== 'decisions'"
            link
            @click="open('decisions', selected.record.decisionId)"
            >原提交决策</el-button
          >
          <el-button
            v-if="selected.record.runId && kind === 'decisions'"
            link
            @click="open('runs', selected.record.runId)"
            >原计算尝试</el-button
          >
        </div>
        <div v-if="selected.productControlsSupported" class="controls">
          <el-button :disabled="working || detailLoading" @click="control('status')">{{
            selected.instance.status === 'RUNNING' ? '停止实例' : '启动实例'
          }}</el-button>
          <template v-if="selected.instance.status === 'RUNNING'">
            <el-button
              v-for="eventType in Object.keys(selected.instance.arrangement)"
              :key="eventType"
              :disabled="working || detailLoading"
              @click="control('trigger', eventType)"
              >触发 {{ eventType }}</el-button
            >
          </template>
          <el-button
            v-if="kind === 'events' && ['PENDING', 'RUNNING'].includes(selected.record.status)"
            :disabled="working || detailLoading"
            @click="control('cancel')"
            >取消事件</el-button
          >
          <el-button
            v-if="kind === 'events' && selected.record.status === 'FAILED'"
            :disabled="working || detailLoading"
            @click="control('retry')"
            >重试事件</el-button
          >
        </div>
        <p v-else>此实例仅供原读；历史实例由所属受信任务控制。</p>
        <template v-if="selected.result">
          <p>
            原输出：{{ statusLabel(String(selected.result.status || 'UNKNOWN')) }}；{{
              selected.record.decisionId
                ? '已保存原决策，采用与成交见环境反馈。'
                : '无原提交决策引用；保留输出不表示可采用。'
            }}
          </p>
          <section v-if="configuration" class="configuration">
            <h3>{{ configuration.allCash ? '显式全现金配置' : '原投资配置' }}</h3>
            <p>绝对比例（1 = 100%），按原十进制文本展示。</p>
            <p>总仓位 {{ configuration.exposure }}；现金比例 {{ configuration.cashWeight }}</p>
            <el-table :data="weights" row-key="targetCode"
              ><el-table-column prop="targetCode" label="标的" /><el-table-column
                prop="weight"
                label="绝对权重"
            /></el-table>
          </section>
          <el-alert
            v-else
            title="原输出无配置；保持、无有效决策或失败均不能解释为清仓。"
            type="info"
            :closable="false"
          />
          <el-collapse>
            <el-collapse-item v-if="isStage" title="原阶段结果与依据" name="stages">
              <pre>{{ pretty(calculation) }}</pre>
            </el-collapse-item>
            <el-collapse-item v-else title="完整实现 / 综合子决策与合并依据" name="complete">
              <pre>{{ pretty(calculation) }}</pre>
            </el-collapse-item>
            <el-collapse-item title="原诊断与异常" name="diagnostics">
              <pre>{{
                pretty({
                  diagnostic: selected.diagnostic,
                  diagnostics: selected.result.diagnostics,
                })
              }}</pre>
            </el-collapse-item>
          </el-collapse>
        </template>
        <p v-else>
          尚无已留存原输出。计划 {{ selected.planAvailability }}；结果
          {{ selected.resultAvailability }}。
        </p>
        <el-alert
          v-if="selected.diagnostic"
          :title="pretty(selected.diagnostic)"
          type="warning"
          :closable="false"
        />
        <section v-if="selected.record.decisionId" class="feedback" v-loading="feedbackLoading">
          <h3>执行环境原反馈</h3>
          <el-alert v-if="feedbackError" :title="feedbackError" type="error" :closable="false" />
          <p v-if="feedback && feedback.status !== 'AVAILABLE'">
            尚无执行反馈{{
              feedback.status === 'NOT_CONNECTED' ? '（环境反馈尚未接通）' : '（等待环境反馈）'
            }}；计算成功不表示采用或成交。
          </p>
          <div v-for="item in feedback?.records" :key="`${item.source}:${item.feedbackId}`">
            <p>
              {{ item.source }} / {{ item.feedbackId }} @ {{ item.revision }}；采用
              {{ item.adoptionStatus }}；处理 {{ item.executionStatus }}；生效
              {{ item.effectiveAt || '未生效' }}
            </p>
            <p>{{ item.reason }}</p>
            <pre>{{ pretty(item.references) }}</pre>
          </div>
          <el-button :disabled="feedbackLoading" @click="loadFeedback(selected.record.decisionId)"
            >刷新原反馈</el-button
          >
        </section>
        <el-collapse>
          <el-collapse-item title="固定原版本、参数及事件" name="publication">
            <pre>{{
              pretty({
                publication: selected.publication,
                identity: selected.identity,
                event: selected.event,
              })
            }}</pre>
          </el-collapse-item>
          <el-collapse-item title="原计划、来源及指标证据" name="evidence">
            <pre>{{ pretty({ plan: selected.plan, evidence: selected.result?.evidence }) }}</pre>
          </el-collapse-item>
          <el-collapse-item title="原只读投资状态及前态" name="state">
            <pre>{{
              pretty({ investmentState: selected.investmentState, priorState: selected.priorState })
            }}</pre>
          </el-collapse-item>
        </el-collapse>
      </template>
      <el-empty v-else-if="!detailLoading" description="选择原记录或输入原ID" />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessageBox } from 'element-plus';
import {
  changeRuntimeEvent,
  controlRuntime,
  getRuntime,
  getRuntimeFeedback,
  getRuntimeOverview,
  listRuntime,
  triggerRuntime,
} from '/@/api/strategy/runtimeApi';
import type {
  RuntimeDetail,
  RuntimeFeedback,
  RuntimeKind,
  RuntimeOverview,
  RuntimeQuery,
  RuntimeRow,
} from '/@/types/strategyRuntime';

const route = useRoute();
const router = useRouter();
const kinds = { instances: '实例', events: '事件', runs: '执行尝试', decisions: '原决策' };
const statuses: Record<RuntimeKind, string[]> = {
  instances: ['STOPPED', 'RUNNING'],
  events: ['PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED'],
  runs: ['RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED', 'EXPIRED'],
  decisions: ['VALID', 'HOLD', 'NO_DECISION'],
};
const overviewKeys: RuntimeKind[] = ['instances', 'events', 'runs', 'decisions'];
const filterFields = [
  { key: 'strategyId', label: '策略ID' },
  { key: 'version', label: '固定版本' },
  { key: 'instanceId', label: '实例ID' },
] as const;
const filters = reactive({
  strategyId: '',
  version: '',
  instanceId: '',
  eventId: '',
  status: '',
  from: '',
  until: '',
});
const kind = ref<RuntimeKind>('decisions');
const rows = ref<RuntimeRow[]>([]);
const listKind = ref<RuntimeKind>('decisions');
const listScope = ref('');
const overview = ref<RuntimeOverview>();
const selected = ref<RuntimeDetail>();
const feedback = ref<RuntimeFeedback>();
const originalId = ref('');
const pageNo = ref(1);
const pageSize = ref(20);
const total = ref(0);
const loading = ref(false);
const detailLoading = ref(false);
const feedbackLoading = ref(false);
const working = ref(false);
const listError = ref('');
const detailError = ref('');
const feedbackError = ref('');
let listToken = 0;
let detailToken = 0;
let feedbackToken = 0;
let controlToken = 0;

/** Guard unknown original JSON without coercing Decimal strings through JavaScript Number. */
function object(value: unknown): Record<string, unknown> | undefined {
  return value && typeof value === 'object' && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : undefined;
}
const configuration = computed(() => object(selected.value?.result?.configuration));
const weights = computed(() =>
  Object.entries(object(configuration.value?.weights) || {}).map(([targetCode, weight]) => ({
    targetCode,
    weight,
  })),
);
const isStage = computed(() => object(selected.value?.publication?.identity)?.mode === 'STAGE');
const calculation = computed(() => object(selected.value?.result?.evidence)?.calculation);
/** Saved statuses are separate from environment adoption/processing states. */
function statusLabel(status: string): string {
  const labels: Record<string, string> = {
    STOPPED: '已停止',
    PENDING: '待执行',
    RUNNING: '运行中',
    SUCCEEDED: '计算成功',
    FAILED: '失败',
    CANCELLED: '已取消',
    EXPIRED: '租约过期',
    VALID: '有效配置',
    HOLD: '保持',
    NO_DECISION: '无有效决策',
  };
  return `${labels[status] || status} (${status})`;
}
/** Display only, preserving all recorded decimal text. */
function pretty(value: unknown): string {
  return JSON.stringify(value ?? null, null, 2);
}
/** Count scopes follow the submitted identity and recorded-time filters. */
function counts(value: Record<string, number>): string {
  return (
    Object.entries(value)
      .map(([status, count]) => `${statusLabel(status)} ${count}`)
      .join(' / ') || '暂无'
  );
}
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
/** Navigation invalidates all old reads synchronously, before the next route is committed. */
function invalidate() {
  ++listToken;
  ++detailToken;
  ++feedbackToken;
  ++controlToken;
  loading.value = false;
  detailLoading.value = false;
  feedbackLoading.value = false;
  working.value = false;
}
/** Every route stores one explicit fact kind and original id. */
async function navigate(values: Record<string, string>) {
  invalidate();
  const previous = route.fullPath;
  await router.push({ query: values });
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
/** Original-id links survive reload and never derive identity from a name. */
async function open(value: RuntimeKind, id: string) {
  if (!id.trim()) return;
  await navigate({
    ...(route.query as Record<string, string>),
    kind: value,
    id: id.trim(),
    status: value === kind.value ? text(route.query.status) : '',
  });
}
/** Related records query the saved event/instance rather than the current editable form. */
async function related(value: RuntimeKind, scope: { eventId?: string; instanceId?: string }) {
  await navigate({ kind: value, ...scope, pageNo: '1' });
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
    listScope.value = `${kinds[requestedKind]} · ${params.strategyId || '全部策略'} · ${
      params.version || '全部版本'
    } · ${params.instanceId || '全部实例'} · 第 ${params.pageNo} 页`;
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
/** Original S read does not depend on successful environment feedback. */
async function loadDetail(value: RuntimeKind, id: string) {
  const token = ++detailToken;
  ++feedbackToken;
  feedback.value = undefined;
  feedbackError.value = '';
  feedbackLoading.value = false;
  if (selected.value?.record.id !== id) selected.value = undefined;
  detailLoading.value = true;
  detailError.value = '';
  try {
    const result = await getRuntime(value, id);
    if (token !== detailToken) return;
    selected.value = result;
    if (result.record.decisionId) void loadFeedback(result.record.decisionId);
  } catch (error) {
    if (token === detailToken)
      detailError.value = `原记录读取失败${selected.value ? '，保留上次原记录' : ''}：${
        error instanceof Error ? error.message : String(error)
      }`;
  } finally {
    if (token === detailToken) detailLoading.value = false;
  }
}
/** Isolates source failure/late feedback from the original result and another decision's references. */
async function loadFeedback(id: string) {
  const token = ++feedbackToken;
  feedbackLoading.value = true;
  feedbackError.value = '';
  try {
    const result = await getRuntimeFeedback(id);
    if (token === feedbackToken) feedback.value = result;
  } catch (error) {
    if (token === feedbackToken)
      feedbackError.value = `执行反馈暂不可用：${
        error instanceof Error ? error.message : String(error)
      }`;
  } finally {
    if (token === feedbackToken) feedbackLoading.value = false;
  }
}
/** Control uses only the selected saved revision; navigation or a stale confirmation invalidates it. */
async function control(action: 'status' | 'trigger' | 'cancel' | 'retry', eventType?: string) {
  if (!selected.value?.productControlsSupported || working.value || detailLoading.value) return;
  const original = selected.value;
  const originalKind = kind.value;
  const token = ++controlToken;
  working.value = true;
  try {
    await ElMessageBox.confirm(
      `确认操作原实例 ${original.instance.id}（修订 ${original.instance.revision}）？`,
      '运行控制',
      { confirmButtonText: '确定', cancelButtonText: '取消' },
    );
    if (token !== controlToken) return;
    if (action === 'status')
      await controlRuntime(
        original.instance.id,
        original.instance.revision,
        original.instance.status !== 'RUNNING',
      );
    else if (action === 'trigger' && eventType)
      await triggerRuntime(original.instance.id, eventType);
    else if (action === 'cancel' || action === 'retry')
      await changeRuntimeEvent(original.record.id, action);
    if (token !== controlToken) return;
    await Promise.all([loadList(), loadDetail(originalKind, original.record.id)]);
  } catch (error) {
    if (token === controlToken && error !== 'cancel' && error !== 'close')
      detailError.value = `控制失败：${error instanceof Error ? error.message : String(error)}`;
  } finally {
    if (token === controlToken) working.value = false;
  }
}
/** Restore submitted filters before loading; old results are never relabeled as a new original identity. */
async function loadRoute() {
  invalidate();
  kind.value = Object.prototype.hasOwnProperty.call(kinds, text(route.query.kind))
    ? (text(route.query.kind) as RuntimeKind)
    : 'decisions';
  for (const key of Object.keys(filters) as Array<keyof typeof filters>)
    filters[key] = text(route.query[key]);
  pageNo.value = Number(text(route.query.pageNo) || '1');
  pageSize.value = Number(text(route.query.pageSize) || '20');
  originalId.value = text(route.query.id);
  const work: Promise<void>[] = [loadList()];
  if (originalId.value) work.push(loadDetail(kind.value, originalId.value));
  else {
    selected.value = undefined;
    feedback.value = undefined;
    detailError.value = '';
  }
  await Promise.all(work);
}
watch(
  () => route.query,
  () => {
    void loadRoute();
  },
  { immediate: true },
);
onBeforeUnmount(invalidate);
</script>

<style scoped>
.strategy-runtime {
  display: grid;
  gap: 16px;
}
.overview {
  padding: 12px 0;
}
.overview span {
  display: inline-block;
  margin: 0 20px 8px 0;
}
.original p {
  overflow-wrap: anywhere;
}
.original pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 480px;
  overflow: auto;
}
.controls,
.original-links {
  margin: 12px 0;
}
</style>
