<template>
  <div class="result-page">
    <header class="page-heading">
      <h2>回测结果</h2>
      <el-button @click="router.push('/backtest/tasks')">回测任务</el-button>
    </header>
    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    <section class="surface">
      <el-form label-position="top" @submit.prevent="filter">
        <div class="result-filters">
          <el-form-item label="任务编号"
            ><el-input v-model="draft.taskId" clearable placeholder="全部任务"
          /></el-form-item>
          <el-form-item label="用户标签"
            ><el-input v-model="draft.label" clearable placeholder="输入标签"
          /></el-form-item>
          <el-form-item label="执行状态">
            <el-select v-model="draft.status" clearable placeholder="全部状态">
              <el-option label="已完成" value="SUCCEEDED" /><el-option
                label="执行失败"
                value="FAILED"
              /><el-option label="已取消" value="CANCELLED" />
            </el-select>
          </el-form-item>
          <div class="filter-actions actions">
            <el-button
              type="primary"
              :loading="loading"
              data-testid="filter-results"
              @click="filter"
              >查询</el-button
            >
            <el-button @click="resetFilters">重置</el-button>
            <el-button link type="primary" @click="advanced = !advanced">{{
              advanced ? '收起筛选' : '更多筛选'
            }}</el-button>
          </div>
        </div>
        <div v-if="advanced" class="result-filters">
          <el-form-item label="策略编号"
            ><el-input v-model="draft.strategyId" clearable
          /></el-form-item>
          <el-form-item label="版本编号"
            ><el-input v-model="draft.versionId" clearable
          /></el-form-item>
          <el-form-item label="系统标签"
            ><el-input v-model="draft.automaticLabel" clearable placeholder="输入完整标签"
          /></el-form-item>
        </div>
      </el-form>
      <div class="section-heading">
        <h3>
          结果列表 <span class="muted">{{ total }} 条记录</span>
        </h3>
        <el-button :loading="loading" @click="loadList(page)">刷新</el-button>
      </div>
      <el-table
        :data="rows"
        v-loading="loading"
        row-key="attemptId"
        empty-text="暂无匹配结果"
        @row-click="open"
      >
        <el-table-column label="任务 / 执行记录" min-width="235"
          ><template #default="{ row }"
            ><el-button
              link
              type="primary"
              :data-testid="`open-${row.attemptId}`"
              @click.stop="open(row)"
              >{{ row.taskId }}</el-button
            >
            <div class="subline">
              第 {{ row.attemptNo }} 次执行 · {{ row.request.strategyId }}
            </div></template
          ></el-table-column
        >
        <el-table-column label="策略版本" min-width="90"
          ><template #default="{ row }">v{{ row.request.version }}</template></el-table-column
        >
        <el-table-column label="回测区间" min-width="210"
          ><template #default="{ row }"
            >{{ row.request.startDate }} ～ {{ row.request.endDate }}</template
          ></el-table-column
        >
        <el-table-column label="状态" min-width="110"
          ><template #default="{ row }"
            ><el-tag :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag>
            <div v-if="row.status === 'SUCCEEDED' && !row.analysisId" class="subline">
              待生成分析
            </div></template
          ></el-table-column
        >
        <el-table-column label="用户标签" min-width="150"
          ><template #default="{ row }"
            ><div v-if="row.userLabels.length" class="tags">
              <el-tag v-for="tag in row.userLabels" :key="tag" size="small" type="info">{{
                tag
              }}</el-tag>
            </div>
            <span v-else class="muted">—</span></template
          ></el-table-column
        >
        <el-table-column label="操作" min-width="190" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="open(row)">查看结果</el-button>
            <el-button
              v-if="row.analysisId && row.status === 'SUCCEEDED'"
              link
              type="primary"
              :disabled="
                selected.length >= 4 && !selected.some((item) => item.attemptId === row.attemptId)
              "
              :data-testid="`pick-${row.attemptId}`"
              @click.stop="pick(row)"
              >{{
                selected.some((item) => item.attemptId === row.attemptId) ? '取消比较' : '加入比较'
              }}</el-button
            >
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        class="pagination"
        :current-page="page"
        :page-size="20"
        :total="total"
        :pager-count="5"
        layout="total, prev, pager, next"
        @current-change="loadList"
      />
    </section>

    <section v-if="selected.length" class="surface compare-bar">
      <div>
        <b>已选 {{ selected.length }} / 4</b>
        <div class="tags">
          <el-tag
            v-for="item in selected"
            :key="item.attemptId"
            closable
            @close="remove(item.attemptId)"
            >{{ item.taskId }} / {{ item.attemptId }}</el-tag
          >
        </div>
      </div>
      <el-button
        data-testid="compare-results"
        type="primary"
        :disabled="selected.length < 2"
        :loading="comparing"
        @click="compare"
        >比较结果</el-button
      >
    </section>

    <el-drawer
      :model-value="detailVisible"
      title="回测结果"
      size="min(1180px, 100vw)"
      destroy-on-close
      @update:model-value="closeDetail"
    >
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <el-alert
        v-else-if="!detail"
        :title="error || '结果未能加载'"
        type="error"
        :closable="false"
      />
      <div v-if="detail" :key="detail.attemptId" class="detail-stack" data-testid="result-detail">
        <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
        <section class="detail-section">
          <div class="section-heading">
            <div>
              <h3>第 {{ detail.attempt.attemptNo }} 次执行</h3>
              <div class="subline" data-testid="result-identity">
                {{ detail.taskId }} / {{ detail.attemptId }}
              </div>
            </div>
            <div class="actions">
              <el-tag :type="statusType(detail.attempt.status)">{{
                statusText(detail.attempt.status)
              }}</el-tag
              ><el-button
                :loading="detailLoading"
                @click="loadDetail(detail.taskId, detail.attemptId)"
                >刷新结果</el-button
              >
            </div>
          </div>
          <div class="summary-grid">
            <div class="summary-item">
              <span>策略版本</span><strong>v{{ detail.configuration.request.version }}</strong>
            </div>
            <div class="summary-item">
              <span>回测区间</span><b>{{ detail.configuration.request.startDate }}</b>
              <div class="subline">至 {{ detail.configuration.request.endDate }}</div>
            </div>
            <div class="summary-item">
              <span>初始资金（元）</span
              ><strong>{{ formatMoney(detail.configuration.request.initialCapital) }}</strong>
            </div>
          </div>
          <div class="toolbar labels-heading">
            <span class="muted">用户标签</span
            ><el-button link type="primary" @click="editLabels">编辑标签</el-button>
          </div>
          <div class="tags">
            <el-tag v-for="tag in detail.annotation.labels" :key="tag">{{ tag }}</el-tag
            ><span v-if="!detail.annotation.labels.length" class="muted">未设置</span>
          </div>
        </section>
        <el-alert
          v-if="detail.attempt.status !== 'SUCCEEDED'"
          title="执行未完成，以下保留排错记录。"
          type="warning"
          :closable="false"
          show-icon
        />
        <el-alert
          v-else-if="detail.analysis.status !== 'SUCCEEDED'"
          title="尚未生成绩效分析，可前往任务详情生成。"
          type="info"
          :closable="false"
        />
        <el-button v-if="detail.analysis.status !== 'SUCCEEDED'" @click="openExecution"
          >查看执行详情</el-button
        >
        <el-tabs v-model="detailTab">
          <el-tab-pane
            v-if="detail.analysis.status === 'SUCCEEDED'"
            label="绩效与明细"
            name="analysis"
          >
            <BacktestAnalysisPanel
              v-if="detailTab === 'analysis'"
              :task-id="detail.taskId"
              :attempt-id="detail.attemptId"
              :analysis-id="detail.analysis.id"
              read-only
            />
          </el-tab-pane>
          <el-tab-pane label="执行日志" name="events">
            <div class="section-heading">
              <h4>执行日志</h4>
              <el-button :loading="eventsLoading" @click="loadEvents(eventPage)"
                >刷新日志</el-button
              >
            </div>
            <div data-testid="result-events">
              <el-table :data="events" v-loading="eventsLoading" empty-text="暂无日志">
                <el-table-column prop="sequenceNo" label="序号" width="70" />
                <el-table-column label="回测时点" min-width="165"
                  ><template #default="{ row }">{{
                    row.logicalTime?.replace('T', ' ')
                  }}</template></el-table-column
                >
                <el-table-column label="环节" min-width="100"
                  ><template #default="{ row }">{{
                    phaseText(row.phase)
                  }}</template></el-table-column
                >
                <el-table-column label="状态" min-width="100"
                  ><template #default="{ row }">{{
                    statusText(row.status)
                  }}</template></el-table-column
                >
                <el-table-column label="数据依据" min-width="120"
                  ><template #default="{ row }"
                    ><details>
                      <summary>查看</summary>
                      <pre>{{ pretty(row) }}</pre>
                    </details></template
                  ></el-table-column
                >
              </el-table>
            </div>
            <el-pagination
              class="pagination"
              :current-page="eventPage"
              :page-size="20"
              :total="eventTotal"
              :pager-count="5"
              layout="total, prev, pager, next"
              @current-change="loadEvents"
            />
          </el-tab-pane>
          <el-tab-pane label="配置与依据" name="configuration">
            <el-descriptions :column="1" border>
              <el-descriptions-item label="分析编号"
                ><span data-testid="result-analysis-id">{{
                  detail.analysis.id || '尚未生成'
                }}</span></el-descriptions-item
              >
              <el-descriptions-item label="回测账户">{{
                detail.attempt.accountId || '未创建'
              }}</el-descriptions-item>
              <el-descriptions-item label="收益编号">{{
                detail.attempt.returnId || '尚未生成'
              }}</el-descriptions-item>
            </el-descriptions>
            <div class="tags">
              <el-tag v-for="tag in detail.automaticLabels" :key="tag" type="info">{{
                tag
              }}</el-tag>
            </div>
            <el-collapse>
              <el-collapse-item title="任务配置与交易规则" name="configuration">
                <pre>{{ pretty(detail.configuration) }}</pre>
              </el-collapse-item>
              <el-collapse-item title="执行诊断与关联信息" name="attempt">
                <pre>{{ pretty(detail.attempt) }}</pre>
              </el-collapse-item>
            </el-collapse>
          </el-tab-pane>
        </el-tabs>
      </div>
    </el-drawer>

    <el-dialog
      v-model="labelsVisible"
      title="编辑标签"
      width="480px"
      :style="{ maxWidth: 'calc(100vw - 24px)' }"
      :close-on-click-modal="false"
      :close-on-press-escape="!writing"
      :show-close="!writing"
      append-to-body
    >
      <el-form label-position="top"
        ><el-form-item label="用户标签（每行一个，最多 20 个）"
          ><el-input
            v-model="labelDraft"
            type="textarea"
            :rows="5"
            data-testid="result-labels"
            :disabled="writing" /></el-form-item
      ></el-form>
      <p v-if="labelMessage" data-testid="label-message">{{ labelMessage }}</p>
      <template #footer
        ><el-button :disabled="writing" @click="labelsVisible = false">取消</el-button
        ><el-button
          data-testid="save-result-labels"
          type="primary"
          :loading="writing"
          @click="saveLabels"
          >保存标签</el-button
        ></template
      >
    </el-dialog>

    <el-dialog
      v-model="comparisonVisible"
      title="结果比较"
      width="1200px"
      :style="{ maxWidth: 'calc(100vw - 24px)' }"
      append-to-body
    >
      <el-alert v-if="error" :title="error" type="error" :closable="false" />
      <el-skeleton v-if="comparing" :rows="6" animated />
      <div v-if="comparison" data-testid="comparison">
        <el-alert
          v-if="comparison.differences.some((item) => item.different)"
          :title="
            '比较口径存在差异：' +
            comparison.differences
              .filter((item) => item.different)
              .map((item) => dimensionName(item.dimension))
              .join('、')
          "
          type="warning"
          :closable="false"
          show-icon
        />
        <el-table :data="metricNames.map((name) => ({ name }))">
          <el-table-column label="指标" min-width="120"
            ><template #default="{ row }">{{
              metricLabels[row.name] || row.name
            }}</template></el-table-column
          >
          <el-table-column
            v-for="column in comparison.columns"
            :key="column.identity.attemptId"
            :label="`${column.identity.taskId} / ${column.identity.attemptId}`"
            min-width="220"
            ><template #default="{ row }">{{
              metricText(column.metrics[row.name], row.name)
            }}</template></el-table-column
          >
        </el-table>
        <details>
          <summary>查看比较口径</summary>
          <el-table :data="comparison.differences">
            <el-table-column label="比较项" min-width="140"
              ><template #default="{ row }"
                >{{ dimensionName(row.dimension) }}{{ row.different ? '（不同）' : '' }}</template
              ></el-table-column
            >
            <el-table-column
              v-for="column in comparison.columns"
              :key="column.identity.attemptId"
              :label="column.identity.attemptId"
              min-width="220"
              ><template #default="{ row }">
                <pre>{{ pretty(column.basis[row.dimension]) }}</pre>
              </template></el-table-column
            >
          </el-table>
        </details>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import BacktestAnalysisPanel from './BacktestAnalysisPanel.vue';
import { statusText, statusType, phaseText, metricLabels, requestMessage } from '/@/utils/backtestDisplay';
import { formatMoney, formatDecimal, formatRatio } from '/@/utils/investmentDisplay';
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
const advanced = ref(false);
const detailLoading = ref(false);
const detailVisible = computed(
  () => typeof route.query.taskId === 'string' && typeof route.query.attemptId === 'string',
);
const detailTab = ref('analysis');
const labelsVisible = ref(false);
const comparisonVisible = ref(false);
const draft = reactive({
  taskId: typeof route.query.taskId === 'string' ? route.query.taskId : '',
  strategyId: '',
  versionId: '',
  label: '',
  automaticLabel: '',
  status: '',
});
const committed = ref<BacktestResultFilter>({
  pageNo: 1,
  pageSize: 20,
  ...(draft.taskId ? { taskId: draft.taskId } : {}),
});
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
    : `不可用：${metric?.reason || '暂无指标'}`;
}
/** Friendly dimension names; the original basis itself remains unmodified. */
function dimensionName(name: string): string {
  return (
    (
      {
        interval: '区间',
        version: '固定版本',
        parameters: '策略参数',
        capital: '初始资金',
        benchmark: '比较基准',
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
  return requestMessage(cause);
}
/** 标签采用编辑副本，取消不修改列表或保存记录。 */
function editLabels(): void {
  if (!detail.value) return;
  labelDraft.value = detail.value.annotation.labels.join('\n');
  labelMessage.value = '';
  labelsVisible.value = true;
}
function resetFilters(): void {
  Object.assign(draft, {
    taskId: '',
    strategyId: '',
    versionId: '',
    label: '',
    automaticLabel: '',
    status: '',
  });
  filter();
}
async function closeDetail(visible: boolean): Promise<void> {
  if (visible) return;
  await router.replace({ query: { ...route.query, taskId: undefined, attemptId: undefined } });
}
function openExecution(): void {
  if (!detail.value) return;
  void router.push({
    path: '/backtest/tasks',
    query: { taskId: detail.value.taskId, attemptId: detail.value.attemptId },
  });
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
  detailLoading.value = true;
  labelsVisible.value = false;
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
    detailTab.value = result.analysis.status === 'SUCCEEDED' ? 'analysis' : 'events';
    labelDraft.value = result.annotation.labels.join('\n');
    void loadEvents(1);
  } catch (cause) {
    if (active && token === detailEpoch) error.value = message(cause);
  } finally {
    if (active && token === detailEpoch) detailLoading.value = false;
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
    labelMessage.value = '标签已保存';
    labelsVisible.value = false;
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
    if (active && token === eventEpoch) error.value = `日志未更新：${message(cause)}`;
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
  comparisonVisible.value = true;
  comparing.value = true;
  error.value = '';
  try {
    const result = await compareBacktestResults(selected.value.map((item) => ({ ...item })));
    if (active && token === comparisonEpoch) comparison.value = result;
  } catch (cause) {
    if (active && token === comparisonEpoch) error.value = `比较结果未更新：${message(cause)}`;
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
        throw new Error('无效记录编号');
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
      error.value = '比较记录编号不合法，请重新选择。';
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
      labelsVisible.value = false;
      detailLoading.value = false;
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

<style scoped src="/@/theme/backtest.css"></style>
<style scoped>
.result-filters {
  display: grid;
  grid-template-columns: repeat(3, minmax(140px, 1fr)) auto;
  gap: 16px;
}
.result-filters :deep(.el-select) {
  width: 100%;
}
.filter-actions {
  padding-top: 28px;
  align-self: start;
}
.compare-bar {
  position: sticky;
  bottom: 16px;
  z-index: 5;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  box-shadow: var(--el-box-shadow-light);
}
.labels-heading {
  margin-top: 16px;
}
@media (max-width: 1050px) {
  .result-filters {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .filter-actions {
    padding-top: 0;
  }
}
@media (max-width: 600px) {
  .result-filters {
    grid-template-columns: 1fr;
  }
  .compare-bar {
    flex-direction: column;
    align-items: stretch;
  }
}
</style>
