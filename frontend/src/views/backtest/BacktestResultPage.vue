<template>
  <div class="result-page">
    <h2>回测原结果</h2>
    <router-link to="/backtest-tasks">创建任务与执行进度</router-link>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-form inline @submit.prevent="filter">
      <el-form-item label="原任务"><el-input v-model="draft.taskId" /></el-form-item>
      <el-form-item label="策略身份"><el-input v-model="draft.strategyId" /></el-form-item>
      <el-form-item label="固定版本身份"><el-input v-model="draft.versionId" /></el-form-item>
      <el-form-item label="自动标签原文"
        ><el-input v-model="draft.automaticLabel" placeholder="可复制下方自动标签"
      /></el-form-item>
      <el-form-item label="用户标签"><el-input v-model="draft.label" /></el-form-item>
      <el-form-item label="状态">
        <el-select v-model="draft.status" clearable>
          <el-option label="执行成功" value="SUCCEEDED" />
          <el-option label="失败诊断" value="FAILED" />
          <el-option label="取消诊断" value="CANCELLED" />
        </el-select>
      </el-form-item>
      <el-button :loading="loading" data-testid="filter-results" @click="filter"
        >筛选原结果</el-button
      >
    </el-form>
    <el-table :data="rows" row-key="attemptId" empty-text="暂无匹配的终结尝试">
      <el-table-column prop="taskId" label="原任务" min-width="200" />
      <el-table-column prop="attemptNo" label="尝试" width="70" />
      <el-table-column prop="status" label="原执行状态" />
      <el-table-column label="固定配置">
        <template #default="{ row }"
          >{{ row.request.version }} · {{ row.request.startDate }}～{{
            row.request.endDate
          }}</template
        >
      </el-table-column>
      <el-table-column label="用户标签">
        <template #default="{ row }">{{ row.userLabels.join('、') || '未设置' }}</template>
      </el-table-column>
      <el-table-column label="原结果操作" min-width="190">
        <template #default="{ row }">
          <el-button :data-testid="`open-${row.attemptId}`" @click="open(row)">回看</el-button>
          <el-button
            v-if="row.analysisId && row.status === 'SUCCEEDED'"
            :data-testid="`pick-${row.attemptId}`"
            @click="pick(row)"
          >
            {{
              selected.some((item) => item.attemptId === row.attemptId) ? '移出比较' : '加入比较'
            }}
          </el-button>
          <span v-else>无正式绩效</span>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      :current-page="page"
      :page-size="20"
      :total="total"
      layout="prev, pager, next, total"
      @current-change="loadList"
    />

    <el-card
      v-if="detail"
      header="原任务 / 尝试回看"
      data-testid="result-detail"
      :key="detail.attemptId"
    >
      <p data-testid="result-identity">{{ detail.taskId }} / {{ detail.attemptId }}</p>
      <el-button @click="loadDetail(detail.taskId, detail.attemptId)"
        >重新读取原结果与标签</el-button
      >
      <p>{{ detail.notice }}</p>
      <p>
        自动标签：<el-tag v-for="tag in detail.automaticLabels" :key="tag">{{ tag }}</el-tag>
      </p>
      <p>用户标签（每行一个，最多20个）：</p>
      <el-input
        v-model="labelDraft"
        type="textarea"
        :rows="3"
        data-testid="result-labels"
        :disabled="writing"
      />
      <el-button data-testid="save-result-labels" :loading="writing" @click="saveLabels"
        >保存用户标签</el-button
      >
      <p v-if="labelMessage" data-testid="label-message">{{ labelMessage }}</p>
      <el-alert
        v-if="detail.analysis.status !== 'SUCCEEDED'"
        title="此尝试没有正式成功绩效；以下原记录仅供诊断。"
        type="warning"
        :closable="false"
      />
      <p v-if="detail.analysis.id">
        原分析：<span data-testid="result-analysis-id">{{ detail.analysis.id }}</span>
      </p>
      <p>
        原H账户：{{ detail.attempt.accountId || '未创建' }}；原收益：{{
          detail.attempt.returnId || '未形成'
        }}
      </p>
      <router-link
        :to="{
          path: '/backtest-tasks',
          query: { taskId: detail.taskId, attemptId: detail.attemptId },
        }"
        >查看原曲线、成交、资金及持仓</router-link
      >
      <el-table
        v-if="detail.analysis.result"
        :data="
          Object.entries(detail.analysis.result.metrics).map(([name, value]) => ({
            name,
            ...value,
          }))
        "
      >
        <el-table-column prop="name" label="指标" />
        <el-table-column label="数值 / 不可用原因">
          <template #default="{ row }">{{ metricText(row, row.name) }}</template>
        </el-table-column>
      </el-table>
      <el-collapse>
        <el-collapse-item title="固定版本、原参数、环境、日历与数据依据" name="configuration">
          <pre>{{ pretty(detail.configuration) }}</pre>
        </el-collapse-item>
        <el-collapse-item title="执行原状态、异常及S/H引用" name="attempt">
          <pre>{{ pretty(detail.attempt) }}</pre>
        </el-collapse-item>
      </el-collapse>
      <h4>原执行事件与数据依据</h4>
      <el-button :loading="eventsLoading" @click="loadEvents(eventPage)">刷新原事件</el-button>
      <pre data-testid="result-events">{{ pretty(events) }}</pre>
      <el-pagination
        :current-page="eventPage"
        :page-size="20"
        :total="eventTotal"
        layout="prev, pager, next, total"
        @current-change="loadEvents"
      />
    </el-card>

    <el-card header="已选原结果比较">
      <p>已选 {{ selected.length }} / 4；翻页或编辑筛选不会改变已选原身份。</p>
      <p v-for="item in selected" :key="item.attemptId">
        {{ item.taskId }} / {{ item.attemptId }}
        <el-button @click="remove(item.attemptId)">移出</el-button>
      </p>
      <el-button
        data-testid="compare-results"
        :disabled="selected.length < 2"
        :loading="comparing"
        @click="compare"
        >读取原比较矩阵</el-button
      >
      <div v-if="comparison" data-testid="comparison">
        <p>{{ comparison.notice }}</p>
        <p>
          差异：{{
            comparison.differences
              .filter((item) => item.different)
              .map((item) => dimensionName(item.dimension))
              .join('、') || '所列维度相同'
          }}
        </p>
        <el-table :data="metricNames.map((name) => ({ name }))">
          <el-table-column prop="name" label="指标（小数）" />
          <el-table-column
            v-for="column in comparison.columns"
            :key="column.identity.attemptId"
            :label="column.identity.taskId"
            min-width="220"
          >
            <template #default="{ row }">{{
              metricText(column.metrics[row.name], row.name)
            }}</template>
          </el-table-column>
        </el-table>
        <el-table :data="comparison.differences">
          <el-table-column label="口径维度"
            ><template #default="{ row }"
              >{{ dimensionName(row.dimension) }}{{ row.different ? '（不同）' : '' }}</template
            ></el-table-column
          >
          <el-table-column
            v-for="column in comparison.columns"
            :key="column.identity.attemptId"
            :label="column.identity.analysisId"
            min-width="240"
          >
            <template #default="{ row }">
              <pre>{{ pretty(column.basis[row.dimension]) }}</pre>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { formatDecimal, formatRatio } from '/@/utils/investmentDisplay';
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import {
  compareBacktestResults,
  getBacktestResult,
  listBacktestEvents,
  listBacktestResults,
  saveBacktestResultLabels,
} from '/@/api/backtest/taskApi';
import type {
  BacktestComparison,
  BacktestEvent,
  BacktestMetric,
  BacktestResultDetail,
  BacktestResultFilter,
  BacktestResultIdentity,
  BacktestResultSummary,
} from '/@/types/backtest';

const route = useRoute();
const router = useRouter();
const draft = reactive({
  taskId: '',
  strategyId: '',
  versionId: '',
  label: '',
  automaticLabel: '',
  status: '',
});
const committed = ref<BacktestResultFilter>({ pageNo: 1, pageSize: 20 });
const rows = ref<BacktestResultSummary[]>([]);
const page = ref(1);
const total = ref(0);
const detail = ref<BacktestResultDetail>();
const labelDraft = ref('');
const labelMessage = ref('');
const selected = ref<BacktestResultIdentity[]>([]);
const comparison = ref<BacktestComparison>();
const loading = ref(false);
const writing = ref(false);
const comparing = ref(false);
const eventsLoading = ref(false);
const events = ref<BacktestEvent[]>([]);
const eventPage = ref(1);
const eventTotal = ref(0);
const error = ref('');
const metricNames = computed(() =>
  Array.from(
    new Set(comparison.value?.columns.flatMap((column) => Object.keys(column.metrics)) || []),
  ),
);
let active = true;
let listEpoch = 0;
let detailEpoch = 0;
let labelEpoch = 0;
let comparisonEpoch = 0;
let eventEpoch = 0;

/** Exact server values stay text, including null/unavailable reasons. */
function metricText(metric?: BacktestMetric, key = ''): string {
  return metric?.status === 'AVAILABLE'
    ? metric.value == null
      ? '不可用'
      : key === 'sharpe'
      ? formatDecimal(metric.value)
      : formatRatio(metric.value)
    : `不可用：${metric?.reason || '无原指标'}`;
}
/** Friendly dimension names; the original basis itself remains unmodified. */
function dimensionName(name: string): string {
  return (
    (
      {
        interval: '区间',
        version: '固定版本',
        parameters: '原参数及模型',
        capital: '初始资金',
        benchmark: '原基准',
        dailyRules: '日级交易规则',
        calculationVersion: '计算版本',
        metricRules: '绩效规则',
        samples: '样本',
        availability: '指标可用性',
      } as Record<string, string>
    )[name] || name
  );
}
/** Read-only original evidence is never parsed into editable business input. */
function pretty(value: unknown): string {
  return JSON.stringify(value, null, 2) ?? '未保存';
}
/** Error messages are scoped by the caller's request generation. */
function message(cause: unknown): string {
  return cause instanceof Error ? cause.message : '原结果请求失败';
}
/** Commit a copy of filters; later draft edits cannot mutate displayed result context. */
function filter(): void {
  const next: BacktestResultFilter = { pageNo: 1, pageSize: 20 };
  for (const key of Object.keys(draft) as Array<keyof typeof draft>) {
    if (draft[key]) next[key] = draft[key];
  }
  committed.value = next;
  void loadList(1);
}
/** List, detail, labels, events and comparison have separate generations. */
async function loadList(next: number): Promise<void> {
  const token = ++listEpoch;
  loading.value = true;
  error.value = '';
  try {
    const result = await listBacktestResults({ ...committed.value, pageNo: next });
    if (!active || token !== listEpoch) return;
    rows.value = result.records;
    total.value = result.total;
    page.value = next;
  } catch (cause) {
    if (active && token === listEpoch) error.value = `列表未更新，保留上次结果：${message(cause)}`;
  } finally {
    if (active && token === listEpoch) loading.value = false;
  }
}
/** Persist explicit original identity for refresh/back navigation. */
async function open(row: Pick<BacktestResultSummary, 'taskId' | 'attemptId'>): Promise<void> {
  await router.replace({ query: { ...route.query, taskId: row.taskId, attemptId: row.attemptId } });
}
/** A new detail invalidates pending writes and event reads before network work. */
async function loadDetail(task: string, attempt: string): Promise<void> {
  const token = ++detailEpoch;
  ++labelEpoch;
  ++eventEpoch;
  writing.value = false;
  detail.value = undefined;
  events.value = [];
  eventTotal.value = 0;
  eventsLoading.value = false;
  labelMessage.value = '';
  error.value = '';
  try {
    const result = await getBacktestResult(task, attempt);
    if (!active || token !== detailEpoch) return;
    detail.value = result;
    labelDraft.value = result.annotation.labels.join('\n');
    void loadEvents(1);
  } catch (cause) {
    if (active && token === detailEpoch) error.value = message(cause);
  }
}
/** Annotation failure keeps the editable draft; a conflict requires an explicit reread. */
async function saveLabels(): Promise<void> {
  if (!detail.value || writing.value) return;
  const original = detail.value;
  const token = ++labelEpoch;
  const generation = detailEpoch;
  const labels = labelDraft.value === '' ? [] : labelDraft.value.split('\n');
  writing.value = true;
  labelMessage.value = '';
  try {
    const result = await saveBacktestResultLabels(original.taskId, original.attemptId, {
      revision: original.annotation.revision,
      labels,
    });
    if (!active || generation !== detailEpoch || token !== labelEpoch) return;
    original.annotation = result;
    labelDraft.value = result.labels.join('\n');
    labelMessage.value = '用户标签已保存，原配置与绩效保持原值。';
    void loadList(page.value);
  } catch (cause) {
    if (active && generation === detailEpoch && token === labelEpoch)
      labelMessage.value = message(cause);
  } finally {
    if (active && generation === detailEpoch && token === labelEpoch) writing.value = false;
  }
}
/** Read only the selected attempt's original event pages. */
async function loadEvents(next: number): Promise<void> {
  if (!detail.value) return;
  const original = detail.value;
  const token = ++eventEpoch;
  eventsLoading.value = true;
  try {
    const result = await listBacktestEvents(original.taskId, original.attemptId, next);
    if (!active || token !== eventEpoch) return;
    events.value = result.records;
    eventTotal.value = result.total;
    eventPage.value = next;
  } catch (cause) {
    if (active && token === eventEpoch) error.value = `原事件未更新：${message(cause)}`;
  } finally {
    if (active && token === eventEpoch) eventsLoading.value = false;
  }
}
/** Selection changes invalidate in-flight comparisons and the previous displayed matrix. */
function remove(attempt: string): void {
  selected.value = selected.value.filter((item) => item.attemptId !== attempt);
  invalidateComparison();
}
/** Compare only explicit success analysis identities supplied by the server list. */
function pick(row: BacktestResultSummary): void {
  if (selected.value.some((item) => item.attemptId === row.attemptId)) return remove(row.attemptId);
  if (!row.analysisId || row.status !== 'SUCCEEDED' || selected.value.length >= 4) return;
  selected.value = [
    ...selected.value,
    { taskId: row.taskId, attemptId: row.attemptId, analysisId: row.analysisId },
  ];
  invalidateComparison();
}
/** Retain the chosen original identities in the URL for an offline reload. */
function invalidateComparison(): void {
  ++comparisonEpoch;
  comparing.value = false;
  comparison.value = undefined;
  void router.replace({ query: { ...route.query, results: JSON.stringify(selected.value) } });
}
/** Request copies the selection; a late success/failure cannot replace another matrix. */
async function compare(): Promise<void> {
  if (selected.value.length < 2) return;
  const token = ++comparisonEpoch;
  comparing.value = true;
  error.value = '';
  try {
    const result = await compareBacktestResults(selected.value.map((item) => ({ ...item })));
    if (active && token === comparisonEpoch) comparison.value = result;
  } catch (cause) {
    if (active && token === comparisonEpoch) error.value = `矩阵未更新：${message(cause)}`;
  } finally {
    if (active && token === comparisonEpoch) comparing.value = false;
  }
}
/** Validate retained UI identities locally; server repeats all ownership and success checks. */
watch(
  () => route.query.results,
  (value) => {
    try {
      const parsed: unknown = JSON.parse(typeof value === 'string' ? value : '[]');
      if (
        !Array.isArray(parsed) ||
        parsed.length > 4 ||
        parsed.some(
          (item) =>
            !item ||
            ['taskId', 'attemptId', 'analysisId'].some(
              (key) => typeof item[key] !== 'string' || !/^[A-Za-z0-9-]{1,40}$/.test(item[key]),
            ),
        )
      )
        throw new Error('无效原身份');
      if (JSON.stringify(parsed) === JSON.stringify(selected.value)) return;
      ++comparisonEpoch;
      comparing.value = false;
      comparison.value = undefined;
      selected.value = parsed;
      if (selected.value.length >= 2) void compare();
    } catch {
      ++comparisonEpoch;
      comparing.value = false;
      comparison.value = undefined;
      selected.value = [];
      error.value = '比较原身份不合法，请重新选择。';
    }
  },
  { immediate: true },
);
watch(
  [() => route.query.taskId, () => route.query.attemptId],
  ([task, attempt]) => {
    if (typeof task === 'string' && typeof attempt === 'string') void loadDetail(task, attempt);
    else {
      ++detailEpoch;
      ++labelEpoch;
      ++eventEpoch;
      detail.value = undefined;
      writing.value = false;
      eventsLoading.value = false;
    }
  },
  { immediate: true },
);
void loadList(1);
onBeforeUnmount(() => {
  active = false;
  ++listEpoch;
  ++detailEpoch;
  ++labelEpoch;
  ++eventEpoch;
  ++comparisonEpoch;
});
</script>

<style scoped>
.result-page {
  padding: 20px;
}
.el-card,
.el-form,
.el-pagination {
  margin-top: 16px;
}
.el-tag {
  margin: 4px;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 480px;
  overflow: auto;
}
</style>
