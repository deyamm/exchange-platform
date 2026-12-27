<template>
  <section data-testid="backtest-execution">
    <h3>历史执行</h3>
    <el-alert v-if="error" type="error" :title="error" :closable="false" />
    <el-button
      data-testid="start-backtest"
      type="primary"
      :loading="writing"
      :disabled="writing || loading || !canStart"
      @click="start"
    >
      {{ latest ? '从头重试' : '启动回测' }}
    </el-button>
    <el-button :loading="loading" :disabled="writing" @click="refresh">刷新进度</el-button>
    <p v-if="ready && !latest && !loading">尚无执行尝试。</p>
    <p v-if="latest">最新尝试：{{ latest.attemptNo }} · {{ statusText(latest.status) }}</p>
    <el-table :data="attempts" row-key="id" empty-text="暂无执行尝试" @row-click="select">
      <el-table-column prop="attemptNo" label="尝试" width="80" />
      <el-table-column label="状态"
        ><template #default="scope">{{ statusText(scope.row.status) }}</template></el-table-column
      >
      <el-table-column label="已完成交易日"
        ><template #default="scope"
          >{{ scope.row.completedDays }} / {{ scope.row.totalDays }}</template
        ></el-table-column
      >
      <el-table-column prop="logicalTime" label="历史时点（上海）" min-width="190" />
      <el-table-column prop="phase" label="当前环节" />
      <el-table-column label="操作"
        ><template #default="scope"
          ><el-button @click.stop="select(scope.row)">查看尝试</el-button></template
        ></el-table-column
      >
    </el-table>
    <el-pagination
      v-model:current-page="attemptPage"
      :page-size="20"
      :total="attemptTotal"
      layout="prev, pager, next"
      @current-change="refresh"
    />
    <div v-if="selected" data-testid="backtest-attempt">
      <p>
        尝试身份：{{ selected.id }}；{{ statusText(selected.status) }}；完成
        {{ selected.completedDays }} / {{ selected.totalDays }} 个交易日
      </p>
      <p>历史时点：{{ selected.logicalTime }}；环节：{{ selected.phase }}</p>
      <p>
        历史账户：{{ selected.accountId || '尚未初始化' }}；策略实例：{{
          selected.instanceId || '尚未初始化'
        }}
      </p>
      <el-button
        v-if="['QUEUED', 'RUNNING', 'CANCEL_REQUESTED'].includes(selected.status)"
        data-testid="cancel-backtest"
        :disabled="writing"
        :loading="writing"
        @click="cancel"
        >取消执行</el-button
      >
      <p v-if="selected.status === 'SUCCEEDED'">历史执行已完成。</p>
      <BacktestAnalysisPanel
        v-if="selected.status === 'SUCCEEDED'"
        :task-id="taskId"
        :attempt-id="selected.id"
      />
      <p v-if="['FAILED', 'CANCELLED'].includes(selected.status)">
        本次尝试的中间事实保留供排查；重试从起始日期创建新账户和策略状态。
      </p>
      <pre v-if="Object.keys(selected.diagnostic).length">{{ pretty(selected.diagnostic) }}</pre>
      <h4>原事件与事实引用</h4>
      <p v-if="!events.length">当前页暂无事件。</p>
      <div v-for="event in events" :key="event.id" class="receipt">
        <p>
          {{ event.sequenceNo }} · {{ event.logicalTime }} · {{ event.phase }} · {{ event.status }}
        </p>
        <details>
          <summary>查看原证据引用</summary>
          <pre>{{ pretty(event.evidence) }}</pre>
        </details>
      </div>
      <el-pagination
        v-model:current-page="eventPage"
        :page-size="20"
        :total="eventTotal"
        layout="prev, pager, next"
        @current-change="loadEvents"
      />
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import BacktestAnalysisPanel from './BacktestAnalysisPanel.vue';
import type { BacktestAttempt, BacktestAttemptStatus, BacktestEvent } from '/@/types/backtest';
import {
  startBacktestAttempt,
  cancelBacktestAttempt,
  listBacktestAttempts,
  getBacktestAttempt,
  listBacktestEvents,
} from '/@/api/backtest/taskApi';

const props = defineProps<{ taskId: string; attemptId?: string }>();
const emit = defineEmits<{ (event: 'select-attempt', id: string): void }>();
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
const labels: Record<BacktestAttemptStatus, string> = {
  QUEUED: '排队中',
  RUNNING: '执行中',
  CANCEL_REQUESTED: '取消中',
  TERMINATING: '终结处理中',
  SUCCEEDED: '执行完成',
  FAILED: '执行失败',
  CANCELLED: '已取消',
};
const statusText = (status: BacktestAttemptStatus) => labels[status] || status;
const message = (failure: unknown) =>
  failure instanceof Error ? failure.message : '回测执行请求失败';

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

<style scoped>
.receipt {
  border-bottom: 1px solid var(--el-border-color);
  padding: 8px 0;
}
pre {
  max-height: 400px;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
