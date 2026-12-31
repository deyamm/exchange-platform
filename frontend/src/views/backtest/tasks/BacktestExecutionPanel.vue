<template>
  <section class="detail-stack" data-testid="backtest-execution">
    <div class="section-heading">
      <h3>执行记录</h3>
      <div class="actions">
        <el-button :loading="loading" :disabled="writing" @click="refresh">刷新进度</el-button>
        <el-button
          v-if="canStart"
          data-testid="start-backtest"
          type="primary"
          :loading="writing"
          :disabled="writing || loading"
          @click="start"
          >{{ latest ? '重新执行' : '启动回测' }}</el-button
        >
      </div>
    </div>
    <el-alert v-if="error" type="error" :title="error" :closable="false" show-icon />
    <div>
      <el-table
        :data="attempts"
        v-loading="loading"
        row-key="id"
        empty-text="尚未执行，点击“启动回测”开始"
        highlight-current-row
        :current-row-key="selected?.id"
        @row-click="select"
      >
        <el-table-column label="执行记录" width="100"
          ><template #default="{ row }">第 {{ row.attemptNo }} 次</template></el-table-column
        >
        <el-table-column label="状态" width="110"
          ><template #default="{ row }"
            ><el-tag :type="statusType(row.status)">{{ statusText(row.status) }}</el-tag></template
          ></el-table-column
        >
        <el-table-column label="交易日进度" min-width="150"
          ><template #default="{ row }"
            ><el-progress :percentage="progress(row)" :show-text="false" />
            <div class="subline">{{ row.completedDays }} / {{ row.totalDays }} 天</div></template
          ></el-table-column
        >
        <el-table-column label="回测时点" min-width="165"
          ><template #default="{ row }">{{
            row.logicalTime?.replace('T', ' ') || '—'
          }}</template></el-table-column
        >
        <el-table-column label="环节" min-width="100"
          ><template #default="{ row }">{{ phaseText(row.phase) }}</template></el-table-column
        >
        <el-table-column label="操作" width="100" fixed="right"
          ><template #default="{ row }"
            ><el-button link type="primary" @click.stop="select(row)">查看详情</el-button></template
          ></el-table-column
        >
      </el-table>
      <el-pagination
        class="pagination"
        v-model:current-page="attemptPage"
        :page-size="20"
        :total="attemptTotal"
        :pager-count="5"
        layout="total, prev, pager, next"
        @current-change="refresh"
      />
    </div>
    <div v-if="selected" class="detail-section" data-testid="backtest-attempt">
      <div class="section-heading">
        <div>
          <h4>第 {{ selected.attemptNo }} 次执行</h4>
          <div class="subline">
            {{ statusText(selected.status) }} · {{ selected.completedDays }} /
            {{ selected.totalDays }} 个交易日
          </div>
        </div>
        <div class="actions">
          <el-button
            v-if="['QUEUED', 'RUNNING', 'CANCEL_REQUESTED'].includes(selected.status)"
            data-testid="cancel-backtest"
            type="danger"
            plain
            :disabled="writing || selected.status === 'CANCEL_REQUESTED'"
            :loading="writing"
            @click="cancel"
            >取消执行</el-button
          >
          <el-button
            v-if="['SUCCEEDED', 'FAILED', 'CANCELLED'].includes(selected.status)"
            type="primary"
            plain
            @click="
              router.push({ path: '/backtest/results', query: { taskId, attemptId: selected.id } })
            "
            >查看结果</el-button
          >
        </div>
      </div>
      <el-alert
        v-if="['FAILED', 'CANCELLED'].includes(selected.status)"
        title="重新执行将从起始日期开始。"
        type="info"
        :closable="false"
      />
      <pre v-if="Object.keys(selected.diagnostic).length">{{ pretty(selected.diagnostic) }}</pre>
      <el-tabs v-model="activeTab" class="panel-tabs">
        <el-tab-pane v-if="selected.status === 'SUCCEEDED'" label="绩效分析" name="analysis">
          <BacktestAnalysisPanel
            v-if="activeTab === 'analysis'"
            :task-id="taskId"
            :attempt-id="selected.id"
          />
        </el-tab-pane>
        <el-tab-pane label="执行日志" name="events">
          <el-empty v-if="!events.length" description="暂无日志" :image-size="64" />
          <div v-for="event in events" :key="event.id" class="receipt">
            <div class="toolbar">
              <b>{{ event.sequenceNo }} · {{ phaseText(event.phase) }}</b
              ><span class="muted"
                >{{ event.logicalTime?.replace('T', ' ') }} · {{ statusText(event.status) }}</span
              >
            </div>
            <details>
              <summary>数据依据</summary>
              <pre>{{ pretty(event.evidence) }}</pre>
            </details>
          </div>
          <el-pagination
            class="pagination"
            v-model:current-page="eventPage"
            :page-size="20"
            :total="eventTotal"
            :pager-count="5"
            layout="total, prev, pager, next"
            @current-change="loadEvents"
          />
        </el-tab-pane>
        <el-tab-pane label="关联信息" name="references">
          <el-descriptions :column="1" border>
            <el-descriptions-item label="执行编号">{{ selected.id }}</el-descriptions-item>
            <el-descriptions-item label="回测账户">{{
              selected.accountId || '尚未初始化'
            }}</el-descriptions-item>
            <el-descriptions-item label="策略实例">{{
              selected.instanceId || '尚未初始化'
            }}</el-descriptions-item>
          </el-descriptions>
        </el-tab-pane>
      </el-tabs>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { statusText, statusType, phaseText, requestMessage } from '/@/utils/backtestDisplay';
import BacktestAnalysisPanel from '../results/BacktestAnalysisPanel.vue';
import type { BacktestAttempt, BacktestEvent } from '/@/types/backtest';
import {
  startBacktestAttempt,
  cancelBacktestAttempt,
  listBacktestAttempts,
  getBacktestAttempt,
  listBacktestEvents,
} from '/@/api/backtest/taskApi';

const router = useRouter();
const activeTab = ref('events');
const progress = (attempt: BacktestAttempt) =>
  attempt.totalDays
    ? Math.min(100, Math.round((attempt.completedDays / attempt.totalDays) * 100))
    : 0;
const props = defineProps<{ taskId: string; attemptId?: string }>();
const emit = defineEmits<{
  (event: 'select-attempt', id: string): void;
  (event: 'status-change', status: BacktestAttempt['status']): void;
}>();
const attempts = ref<BacktestAttempt[]>([]);
const latest = ref<BacktestAttempt | null>(null);
const selected = ref<BacktestAttempt | null>(null);
const events = ref<BacktestEvent[]>([]);
const attemptPage = ref(1);
const eventPage = ref(1);
const attemptTotal = ref(0);
const eventTotal = ref(0);
const loading = ref(false);
const ready = ref(false);
const writing = ref(false);
const error = ref('');
let active = true;
let generation = 0;
let listEpoch = 0;
let selectionEpoch = 0;
let eventEpoch = 0;
let startKey = crypto.randomUUID();
let keyPrevious = '';
const pretty = (value: unknown) => JSON.stringify(value, null, 2);
const canStart = computed(
  () => ready.value && (!latest.value || ['FAILED', 'CANCELLED'].includes(latest.value.status)),
);
const message = requestMessage;
watch(
  () => latest.value?.status,
  (status) => {
    if (status) emit('status-change', status);
  },
);

/** A read captures both task generation and page; old responses cannot replace a new selection. */
async function refresh(): Promise<void> {
  const task = props.taskId;
  const current = generation;
  const epoch = ++listEpoch;
  const page = attemptPage.value;
  const selection = selectionEpoch;
  loading.value = true;
  error.value = '';
  try {
    const [result, head] = await Promise.all([
      listBacktestAttempts(task, page),
      page === 1 ? Promise.resolve(null) : listBacktestAttempts(task, 1),
    ]);
    if (!active || current !== generation || epoch !== listEpoch) return;
    attempts.value = result.records;
    attemptTotal.value = result.total;
    latest.value = (head || result).records[0] || null;
    ready.value = true;
    if (selection === selectionEpoch && !selected.value && props.attemptId)
      await readOriginal(props.attemptId);
    else if (selection === selectionEpoch && !selected.value && result.records.length)
      await select(result.records[0]);
    else if (selected.value && selection === selectionEpoch) {
      const id = selected.value.id;
      const original = await getBacktestAttempt(task, id);
      if (
        active &&
        current === generation &&
        epoch === listEpoch &&
        selection === selectionEpoch &&
        selected.value?.id === id
      ) {
        selected.value = original;
        await loadEvents();
      }
    }
  } catch (failure) {
    if (active && current === generation && epoch === listEpoch) {
      ready.value = false;
      error.value = message(failure);
    }
  } finally {
    if (active && current === generation && epoch === listEpoch) loading.value = false;
  }
}

/** Original attempts remain independently selectable after retry. */
async function select(row: BacktestAttempt): Promise<void> {
  ++selectionEpoch;
  activeTab.value = row.status === 'SUCCEEDED' ? 'analysis' : 'events';
  selected.value = row;
  eventPage.value = 1;
  events.value = [];
  eventTotal.value = 0;
  if (props.attemptId !== row.id) emit('select-attempt', row.id);
  await loadEvents();
}

/** Resolve URL identity directly, even when the original attempt is outside the visible page. */
async function readOriginal(id: string): Promise<void> {
  const task = props.taskId;
  const current = generation;
  const epoch = ++selectionEpoch;
  ++eventEpoch;
  selected.value = null;
  events.value = [];
  eventTotal.value = 0;
  eventPage.value = 1;
  error.value = '';
  try {
    const original = await getBacktestAttempt(task, id);
    if (!active || current !== generation || epoch !== selectionEpoch) return;
    await select(original);
  } catch (failure) {
    if (active && current === generation && epoch === selectionEpoch)
      error.value = message(failure);
  }
}

/** Scope every receipt page to the exact selected attempt. */
async function loadEvents(): Promise<void> {
  if (!selected.value) return;
  const task = props.taskId;
  const id = selected.value.id;
  const current = generation;
  const epoch = ++eventEpoch;
  try {
    const result = await listBacktestEvents(task, id, eventPage.value);
    if (!active || current !== generation || epoch !== eventEpoch || selected.value?.id !== id)
      return;
    events.value = result.records;
    eventTotal.value = result.total;
  } catch (failure) {
    if (active && current === generation && epoch === eventEpoch) error.value = message(failure);
  }
}

/** Preserve request identity after uncertain transport; previous attempt is explicit and server-checked. */
async function start(): Promise<void> {
  if (writing.value || loading.value || !canStart.value) return;
  const task = props.taskId;
  const current = generation;
  const previous = latest.value?.id || '';
  if (keyPrevious !== previous) {
    keyPrevious = previous;
    startKey = crypto.randomUUID();
  }
  writing.value = true;
  error.value = '';
  ++listEpoch;
  const selection = ++selectionEpoch;
  try {
    const result = await startBacktestAttempt(task, {
      requestKey: startKey,
      ...(previous ? { previousAttemptId: previous } : {}),
    });
    if (!active || current !== generation) return;
    latest.value = result;
    if (selection === selectionEpoch) await select(result);
    attemptPage.value = 1;
    await refresh();
  } catch (failure) {
    if (active && current === generation) error.value = message(failure);
  } finally {
    if (active && current === generation) {
      writing.value = false;
      loading.value = false;
    }
  }
}

/** Cancel the captured attempt; a late response cannot overwrite another task/attempt. */
async function cancel(): Promise<void> {
  if (!selected.value || writing.value) return;
  const task = props.taskId;
  const id = selected.value.id;
  const current = generation;
  const selection = ++selectionEpoch;
  ++listEpoch;
  writing.value = true;
  try {
    const result = await cancelBacktestAttempt(task, id);
    if (!active || current !== generation) return;
    if (selection === selectionEpoch && selected.value?.id === id) selected.value = result;
    await refresh();
  } catch (failure) {
    if (active && current === generation) error.value = message(failure);
  } finally {
    if (active && current === generation) {
      writing.value = false;
      loading.value = false;
    }
  }
}

watch(
  () => props.attemptId,
  (id) => {
    if (id && id !== selected.value?.id) readOriginal(id);
    else if (!id) {
      ++selectionEpoch;
      ++eventEpoch;
      selected.value = null;
      events.value = [];
      eventTotal.value = 0;
      eventPage.value = 1;
      void refresh();
    }
  },
);
watch(
  () => props.taskId,
  () => {
    ++generation;
    ++listEpoch;
    ++selectionEpoch;
    ++eventEpoch;
    attempts.value = [];
    latest.value = null;
    selected.value = null;
    events.value = [];
    attemptPage.value = 1;
    eventPage.value = 1;
    attemptTotal.value = 0;
    eventTotal.value = 0;
    writing.value = false;
    loading.value = false;
    ready.value = false;
    error.value = '';
    startKey = crypto.randomUUID();
    keyPrevious = '';
    refresh();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  active = false;
  ++generation;
});
</script>

<style scoped src="/@/theme/backtest.css"></style>
<style scoped>
.receipt {
  border-bottom: 1px solid var(--el-border-color-lighter);
  padding: 12px 0;
}
</style>
