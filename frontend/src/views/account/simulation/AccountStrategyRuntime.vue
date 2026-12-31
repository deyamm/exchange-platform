<template>
  <section class="account-strategy">
    <div class="heading">
      <div>
        <h3>策略运行与投资执行</h3>
        <p class="section-note">固定策略、运行安排和账户方案集中管理</p>
      </div>
      <el-button :disabled="busy" @click="load">刷新运行与方案</el-button>
    </div>
    <el-alert
      title="策略管理与自主买卖互斥。方案在权益处理后生成，确认复核当日参考价及实际资产；已成交记录保留。更换策略可保留持仓，切回自定义须无持仓、未完成委托及活动任务。"
      type="info"
      :closable="false"
    />
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <div v-loading="loading" class="runtime-summary">
      <p v-if="binding">
        策略绑定：{{ binding.id }} · 固定版本 {{ binding.version }} ·
        {{ binding.confirmationMode === 'AUTO' ? '自动执行' : '人工确认' }}
      </p>
      <p v-else>尚无策略绑定；可在下方选择已发布固定版本与运行安排。</p>
      <template v-if="binding?.instance">
        <p>
          运行实例：{{ binding.instance.id }} ·
          <el-tag
            :type="binding.instance.status === 'RUNNING' ? 'success' : 'warning'"
            size="small"
            >{{ binding.instance.status }}</el-tag
          >
        </p>
        <el-button :disabled="busy || loading" @click="control">
          {{ binding.instance.status === 'RUNNING' ? '暂停策略运行' : '恢复策略运行' }}
        </el-button>
        <el-button
          v-for="event in Object.keys(binding.arrangement)"
          :key="event"
          :disabled="busy || loading || binding.instance.status !== 'RUNNING'"
          @click="trigger(event)"
          >{{ event === 'DECISION' ? '受理决策事件' : '受理风险事件' }}</el-button
        >
        <el-button link @click="openOriginals">查看运行记录</el-button>
      </template>
      <el-button v-else-if="binding" :disabled="busy || loading" @click="admit">
        建立 / 重试实例准入
      </el-button>
      <el-button
        v-if="account.managementMode === 'STRATEGY'"
        :disabled="busy || loading"
        @click="custom"
        >切回自定义管理</el-button
      >
      <p v-if="accepted">{{ accepted }}</p>
    </div>
    <el-collapse class="binding-panel">
      <el-collapse-item
        :title="binding ? '带仓更换固定策略 / 安排' : '绑定策略管理'"
        name="binding"
      >
        <el-form label-width="150px">
          <PortfolioStrategyPicker :key="account.id" @selected="selectVersion" />
          <el-form-item v-for="event in eventNames" :key="event" :label="event">
            <el-time-picker
              v-model="arrangement[event]"
              value-format="HH:mm:ss"
              format="HH:mm:ss"
              :disabled="busy"
            />
          </el-form-item>
          <el-form-item label="执行确认">
            <el-radio-group v-model="confirmationMode" :disabled="busy">
              <el-radio label="MANUAL">人工预览确认</el-radio>
              <el-radio label="AUTO">按安排自动执行</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-button
            type="primary"
            :loading="busy"
            :disabled="busy || loading || !ready || account.status !== 'ENABLED'"
            @click="bind"
            >{{
              binding ? '确认带仓更换（停止旧实例并取消未执行方案）' : '保存固定策略与安排'
            }}</el-button
          >
        </el-form>
      </el-collapse-item>
    </el-collapse>
    <div class="history-heading">
      <h4>决策采用与账户方案</h4>
      <span>方案、执行与成交按各自状态展示</span>
    </div>
    <el-table :data="history?.records || []" row-key="id" empty-text="暂无采用记录">
      <el-table-column prop="decisionId" label="策略决策" min-width="180" />
      <el-table-column prop="adoptionStatus" label="采用" />
      <el-table-column label="执行状态" min-width="140"
        ><template #default="{ row }"
          ><el-tag
            :type="
              ['PENDING_WINDOW', 'READY'].includes(row.executionStatus)
                ? 'warning'
                : row.executionStatus === 'COMPLETED'
                ? 'success'
                : 'info'
            "
            size="small"
            >{{ row.executionStatus }}</el-tag
          ></template
        ></el-table-column
      >
      <el-table-column prop="effectiveDate" label="生效日" width="120" />
      <el-table-column prop="reason" label="原因" min-width="180" />
      <el-table-column label="操作 / 保存记录" min-width="260">
        <template #default="{ row }">
          <el-button link :disabled="busy" @click="readExecution(row)">调仓方案</el-button>
          <el-button link :disabled="busy" @click="readFeedback(row)">执行反馈</el-button>
          <el-button
            v-if="['PENDING_WINDOW', 'READY'].includes(row.executionStatus)"
            link
            :disabled="busy || loading"
            @click="execute(row, 'preview')"
            >生成 / 刷新权益后预览</el-button
          >
          <el-button
            v-if="['PENDING_WINDOW', 'READY'].includes(row.executionStatus)"
            link
            type="danger"
            :disabled="busy || loading"
            @click="execute(row, 'cancel')"
            >取消方案</el-button
          >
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
    <el-collapse v-if="history?.bindings.length">
      <el-collapse-item title="策略绑定与更换历史（只读）" name="history">
        <p v-for="item in history.bindings" :key="item.id">
          {{ item.id }} ← {{ item.previousBindingId || '首次绑定' }} · {{ item.strategyId }} /
          {{ item.version }} · {{ item.endedAt || '当前绑定' }}
        </p>
      </el-collapse-item>
    </el-collapse>
    <el-dialog v-model="detailVisible" title="调仓方案 / 执行反馈" width="80%">
      <el-button
        v-if="selectedExecution?.executionStatus === 'READY'"
        type="primary"
        :disabled="busy || loading"
        :loading="busy"
        @click="execute(selectedExecution, 'confirm')"
        >确认此方案并执行</el-button
      >
      <pre>{{ JSON.stringify(detail, null, 2) }}</pre>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import type { AccountView } from '/@/types/account';
import type { StrategyVersionView } from '/@/api/strategy/versionApi';
import PortfolioStrategyPicker from '/@/views/portfolio/PortfolioStrategyPicker.vue';
import {
  admitDailyStrategy,
  bindDailyStrategy,
  changeDailyExecution,
  controlDailyStrategy,
  getDailyBinding,
  getDailyExecution,
  getDailyHistory,
  useCustomManagement,
} from '/@/api/account/strategyRuntimeApi';
import type { DailyBinding, DailyExecution, DailyHistory } from '/@/api/account/strategyRuntimeApi';
import { getRuntimeFeedback, triggerRuntime } from '/@/api/strategy/runtimeApi';

/** Account identity, writes and original detail reads have independent request generations. */
const props = defineProps<{ account: AccountView; refreshToken?: number }>();
const emit = defineEmits<{ (event: 'changed'): void }>();
const router = useRouter();
const binding = ref<DailyBinding | null>(null);
const history = ref<DailyHistory | null>(null);
const fixed = ref<StrategyVersionView | null>(null);
const arrangement = reactive<Record<string, string>>({});
const confirmationMode = ref<'MANUAL' | 'AUTO'>('MANUAL');
const loading = ref(false);
const busy = ref(false);
const error = ref('');
const accepted = ref('');
const pageNo = ref(1);
const detailVisible = ref(false);
const detail = ref<unknown>(null);
const selectedExecution = ref<DailyExecution | null>(null);
let generation = 0;
let loadGeneration = 0;
let writeGeneration = 0;
let detailGeneration = 0;

const eventNames = computed(() => {
  const effective = fixed.value?.snapshot.effective;
  if (!effective || typeof effective !== 'object' || !('events' in effective)) return [];
  const events = effective.events;
  return events && typeof events === 'object' ? Object.keys(events) : [];
});
const ready = computed(
  () =>
    fixed.value && eventNames.value.length > 0 && eventNames.value.every((key) => arrangement[key]),
);

function message(failure: unknown): string {
  return failure && typeof failure === 'object' && 'message' in failure
    ? String(failure.message)
    : '请求失败，请刷新记录后重试';
}

/** Version selection is a draft; it never changes the bound original until an explicit save. */
function selectVersion(value: StrategyVersionView | null) {
  fixed.value = value;
  Object.keys(arrangement).forEach((key) => delete arrangement[key]);
  eventNames.value.forEach((key) => (arrangement[key] = '09:14:00'));
}

async function load() {
  const identity = generation;
  const token = ++loadGeneration;
  const id = props.account.id;
  loading.value = true;
  try {
    const [current, originals] = await Promise.all([
      getDailyBinding(id),
      getDailyHistory(id, pageNo.value),
    ]);
    if (identity !== generation || token !== loadGeneration) return;
    binding.value = current;
    history.value = originals;
  } catch (failure) {
    if (identity === generation && token === loadGeneration) error.value = message(failure);
  } finally {
    if (identity === generation && token === loadGeneration) loading.value = false;
  }
}

/** A stale response cannot write into a different account or release a newer write's busy state. */
async function mutate(operation: (id: string) => Promise<unknown>) {
  if (busy.value) return;
  const identity = generation;
  const token = ++writeGeneration;
  const id = props.account.id;
  busy.value = true;
  error.value = '';
  try {
    await operation(id);
    if (identity !== generation || token !== writeGeneration) return;
    emit('changed');
    await load();
  } catch (failure) {
    if (identity === generation && token === writeGeneration) error.value = message(failure);
  } finally {
    if (identity === generation && token === writeGeneration) busy.value = false;
  }
}

async function bind() {
  if (!fixed.value || !ready.value) return;
  const request = {
    expectedVersion: props.account.version,
    strategyId: fixed.value.strategyId,
    version: fixed.value.version,
    arrangement: { ...arrangement },
    confirmationMode: confirmationMode.value,
  };
  await mutate((id) => bindDailyStrategy(id, request));
}

async function admit() {
  await mutate((id) => admitDailyStrategy(id));
}

async function control() {
  const instance = binding.value?.instance;
  if (!instance) return;
  await mutate((id) => controlDailyStrategy(id, instance.revision, instance.status !== 'RUNNING'));
}

async function custom() {
  const version = props.account.version;
  await mutate((id) => useCustomManagement(id, version));
}

async function trigger(event: string) {
  const instance = binding.value?.instance;
  const identity = generation;
  if (!instance) return;
  await mutate(async () => {
    await triggerRuntime(instance.id, event);
    if (identity === generation) accepted.value = '事件已受理，请刷新运行与方案查看处理结果';
  });
}

async function execute(row: DailyExecution, action: 'preview' | 'confirm' | 'cancel') {
  const identity = generation;
  const token = ++detailGeneration;
  const original = { ...row };
  await mutate(async (id) => {
    const result = await changeDailyExecution(id, original, action);
    if (identity !== generation || token !== detailGeneration) return;
    selectedExecution.value = result;
    detail.value = result;
    detailVisible.value = true;
  });
}

async function readExecution(row: DailyExecution) {
  const identity = generation;
  const token = ++detailGeneration;
  try {
    const result = await getDailyExecution(props.account.id, row.id);
    if (identity !== generation || token !== detailGeneration) return;
    selectedExecution.value = result;
    detail.value = result;
    detailVisible.value = true;
  } catch (failure) {
    if (identity === generation && token === detailGeneration) error.value = message(failure);
  }
}

async function readFeedback(row: DailyExecution) {
  const identity = generation;
  const token = ++detailGeneration;
  try {
    const result = await getRuntimeFeedback(row.decisionId);
    if (identity !== generation || token !== detailGeneration) return;
    selectedExecution.value = null;
    detail.value = result;
    detailVisible.value = true;
  } catch (failure) {
    if (identity === generation && token === detailGeneration) error.value = message(failure);
  }
}

function openOriginals() {
  if (binding.value?.instanceId)
    void router.push({
      path: '/strategies/runtime',
      query: { instanceId: binding.value.instanceId },
    });
}

function changePage(page: number) {
  pageNo.value = page;
  void load();
}

watch(
  () => props.account.id,
  () => {
    generation++;
    loadGeneration++;
    writeGeneration++;
    detailGeneration++;
    binding.value = null;
    history.value = null;
    fixed.value = null;
    detailVisible.value = false;
    selectedExecution.value = null;
    busy.value = false;
    error.value = '';
    accepted.value = '';
    pageNo.value = 1;
    void load();
  },
  { immediate: true },
);
const refreshPending = ref(false);
watch(
  () => props.refreshToken,
  () => {
    if (busy.value) refreshPending.value = true;
    else void load();
  },
);
watch(busy, (value) => {
  if (!value && refreshPending.value) {
    refreshPending.value = false;
    void load();
  }
});
onBeforeUnmount(() => {
  generation++;
  detailGeneration++;
});
</script>

<style scoped>
.account-strategy {
  display: grid;
  gap: 20px;
  min-width: 0;
}
.heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
}
h3,
h4,
p {
  margin: 0;
}
h3 {
  font-size: 18px;
}
.section-note {
  margin-top: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.runtime-summary {
  padding: 20px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  background: var(--el-fill-color-light);
  line-height: 1.8;
  overflow-wrap: anywhere;
}
.runtime-summary p {
  font-size: 13px;
  margin-bottom: 14px;
}
.runtime-summary .el-button {
  margin: 4px 8px 4px 0;
}
.binding-panel {
  padding: 0 18px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
}
.binding-panel :deep(.el-form) {
  padding: 12px 0;
}
.history-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.history-heading span {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
pre {
  max-height: 65vh;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  background: var(--el-fill-color-light);
  padding: 18px;
  border-radius: 8px;
  font-size: 12px;
  line-height: 1.7;
}
</style>
