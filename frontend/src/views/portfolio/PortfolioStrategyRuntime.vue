<template>
  <el-card class="runtime-card" v-loading="loading">
    <div class="runtime-heading">
      <h3>理论策略运行</h3>
      <el-button :disabled="busy" @click="load">刷新运行与采用</el-button>
    </div>
    <el-alert
      title="策略决策由组合独立判断采用，按实际提交时间及09:15窗口生效。暂停撤销待生效配置，原有效配置继续估值。"
      type="info"
      :closable="false"
    />
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <template v-if="!instance">
      <el-form label-width="150px">
        <el-form-item v-for="event in events" :key="event" :label="eventLabel(event)">
          <el-time-picker
            v-model="arrangement[event]"
            value-format="HH:mm:ss"
            format="HH:mm:ss"
            :disabled="busy || archived"
          />
        </el-form-item>
      </el-form>
      <el-button
        v-if="!archived"
        type="primary"
        :disabled="busy || loading || !ready || events.length === 0"
        :loading="busy"
        @click="create"
        >建立固定运行安排</el-button
      >
      <p>尚无运行实例；未生成的配置、净值和反馈均不作为零值展示。</p>
    </template>
    <template v-else>
      <p>
        原实例：{{ instance.id }}；状态：{{ instance.status === 'RUNNING' ? '运行中' : '已暂停' }}
      </p>
      <p v-for="(time, event) in instance.arrangement" :key="event">
        {{ eventLabel(String(event)) }}：{{ time }}（北京时间）
      </p>
      <div class="runtime-actions" v-if="!archived">
        <el-button type="primary" :disabled="busy || loading" :loading="busy" @click="control">{{
          instance.status === 'RUNNING' ? '暂停策略调仓' : '恢复策略调仓'
        }}</el-button>
        <el-button
          v-for="event in Object.keys(instance.arrangement)"
          :key="event"
          :disabled="busy || loading || instance.status !== 'RUNNING'"
          @click="trigger(event)"
          >{{ event === 'DECISION' ? '受理决策事件' : '受理风险事件' }}</el-button
        >
      </div>
      <p v-if="accepted">{{ accepted }}</p>
      <el-button link @click="openOriginals">查看 S 原实例、事件与决策</el-button>
    </template>
    <h4>组合采用与原反馈</h4>
    <el-table :data="history?.records || []" row-key="id" empty-text="尚无原采用记录">
      <el-table-column prop="decisionId" label="原决策" min-width="160" />
      <el-table-column prop="adoptionStatus" label="采用" />
      <el-table-column prop="executionStatus" label="配置状态" />
      <el-table-column prop="effectiveDate" label="生效日" />
      <el-table-column prop="reason" label="原因" min-width="220" />
      <el-table-column label="原事实" min-width="160">
        <template #default="{ row }">
          <el-button v-if="row.stateId" link @click="readState(row)">原理论状态</el-button>
          <el-button link @click="readFeedback(row)">S 原反馈</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      v-if="history"
      layout="prev, pager, next, total"
      :current-page="pageNo"
      :page-size="20"
      :total="history.total"
      @current-change="changePage"
    />
    <el-dialog v-model="originalVisible" title="原理论状态 / 反馈（只读）" width="75%">
      <pre class="original">{{ JSON.stringify(original, null, 2) }}</pre>
    </el-dialog>
  </el-card>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import type { RuntimeInstance } from '/@/types/strategyRuntime';
import type { PageResult } from '/@/types/common';
import type { PortfolioAdoption } from '/@/types/portfolio';
import {
  controlPortfolioRuntime,
  createPortfolioRuntime,
  getPortfolioAdoptions,
  getPortfolioRuntime,
  getPortfolioStrategyState,
} from '/@/api/portfolio/strategyRuntimeApi';
import { getRuntimeFeedback, triggerRuntime } from '/@/api/strategy/runtimeApi';

/** P runtime controls keep identity generations separate from source-independent original reads. */
const props = defineProps<{ portfolioId: string; archived: boolean; events: string[] }>();
const emit = defineEmits<{ (event: 'changed'): void }>();
const router = useRouter();
const instance = ref<RuntimeInstance | null>(null);
const history = ref<PageResult<PortfolioAdoption> | null>(null);
const arrangement = reactive<Record<string, string>>({});
const ready = computed(() => props.events.every((event) => !!arrangement[event]));
const loading = ref(false);
const busy = ref(false);
const error = ref('');
const accepted = ref('');
const pageNo = ref(1);
const originalVisible = ref(false);
const original = ref<unknown>(null);
let generation = 0;
let readGeneration = 0;
let mutationGeneration = 0;

/** Translate only the fixed event names; no schedule semantics live in the page. */
function eventLabel(event: string): string {
  return event === 'DECISION' ? '决策时间' : '风险事件时间';
}

/** The shared API error can be a plain envelope as well as an Error. */
function message(failure: unknown): string {
  return failure && typeof failure === 'object' && 'message' in failure
    ? String(failure.message)
    : '请求失败，请刷新原记录后重试';
}

/** Atomic loading prevents a half-loaded instance/history pair and rejects route-stale responses. */
async function load(): Promise<void> {
  const token = ++generation;
  loading.value = true;
  error.value = '';
  try {
    const [binding, originals] = await Promise.all([
      getPortfolioRuntime(props.portfolioId),
      getPortfolioAdoptions(props.portfolioId, pageNo.value),
    ]);
    if (token !== generation) return;
    instance.value = binding;
    history.value = originals;
  } catch (failure) {
    if (token === generation) error.value = message(failure);
  } finally {
    if (token === generation) loading.value = false;
  }
}

/** Failed creation preserves the explicit schedule and never auto-replays a write. */
async function create(): Promise<void> {
  await mutate(async () => {
    const fixed: Record<string, string> = {};
    props.events.forEach((event) => (fixed[event] = arrangement[event]));
    await createPortfolioRuntime(props.portfolioId, fixed);
  });
}

/** Revision control is shared with S; stopping also cancels future P configurations. */
async function control(): Promise<void> {
  if (!instance.value) return;
  const current = instance.value;
  await mutate(() =>
    controlPortfolioRuntime(props.portfolioId, current.revision, current.status !== 'RUNNING'),
  );
}

/** Event reception is reported separately from execution/adoption. */
async function trigger(event: string): Promise<void> {
  if (!instance.value) return;
  const owner = generation;
  await mutate(async () => {
    await triggerRuntime(instance.value!.id, event);
    if (owner === generation) accepted.value = '事件已受理；执行与采用状态请刷新原记录。';
  });
}

/** Every write is fenced by the current P identity and refreshes service-owned capabilities. */
async function mutate(action: () => Promise<unknown>): Promise<void> {
  if (busy.value) return;
  const token = generation;
  const mutation = ++mutationGeneration;
  busy.value = true;
  error.value = '';
  try {
    await action();
    if (token !== generation) return;
    emit('changed');
    await load();
  } catch (failure) {
    if (token === generation) error.value = message(failure);
  } finally {
    if (mutation === mutationGeneration) busy.value = false;
  }
}

/** A bounded page is another original read, without implicit execution. */
function changePage(page: number): void {
  pageNo.value = page;
  load();
}

/** P state IDs are resolved only through their owning P. */
async function readState(row: PortfolioAdoption): Promise<void> {
  if (row.stateId)
    await showOriginal(() => getPortfolioStrategyState(props.portfolioId, row.stateId!));
}

/** Source failures do not hide already-read adoption rows. */
async function readFeedback(row: PortfolioAdoption): Promise<void> {
  await showOriginal(() => getRuntimeFeedback(row.decisionId));
}

/** Switching P or starting another original read invalidates a late dialog response. */
async function showOriginal(read: () => Promise<unknown>): Promise<void> {
  const token = ++readGeneration;
  const owner = generation;
  try {
    const result = await read();
    if (token !== readGeneration || owner !== generation) return;
    original.value = result;
    originalVisible.value = true;
  } catch (failure) {
    if (token === readGeneration && owner === generation) error.value = message(failure);
  }
}

/** Keep the complete original instance ID in the S query navigation. */
function openOriginals(): void {
  if (instance.value)
    router.push({ path: '/strategy-runtime', query: { instanceId: instance.value.id } });
}

watch(
  () => props.events,
  (events) =>
    events.forEach(
      (event) => (arrangement[event] ??= event === 'DECISION' ? '09:00:00' : '09:10:00'),
    ),
  { immediate: true },
);
watch(
  () => props.portfolioId,
  () => {
    instance.value = null;
    history.value = null;
    pageNo.value = 1;
    originalVisible.value = false;
    accepted.value = '';
    busy.value = false;
    ++mutationGeneration;
    ++readGeneration;
    load();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  ++mutationGeneration;
  ++generation;
  ++readGeneration;
});
</script>

<style scoped>
.runtime-card {
  margin-top: 16px;
}
.runtime-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.runtime-actions {
  margin: 12px 0;
}
.original {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
