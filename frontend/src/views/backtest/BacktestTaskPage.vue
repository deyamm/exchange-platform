<template>
  <div class="backtest-page">
    <h2>回测任务配置</h2>
    <el-alert
      title="保存固定任务后可启动历史执行。执行时逐日检查必要数据，缺失会终止并保留诊断。"
      type="warning"
      :closable="false"
    />
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-card header="创建固定任务">
      <el-form label-width="110px" :disabled="busy">
        <el-form-item label="策略身份">
          <el-select
            v-model="form.strategyId"
            placeholder="选择策略，再选择已发布版本"
            @change="selectStrategy"
          >
            <el-option
              v-for="item in strategies"
              :key="item.id"
              :label="`${item.code} · ${item.name}`"
              :value="item.id"
            />
          </el-select>
          <el-button :disabled="strategyPage === 1" @click="loadStrategies(strategyPage - 1)"
            >上一页策略</el-button
          >
          <el-button
            :disabled="strategyPage * 20 >= strategyTotal"
            @click="loadStrategies(strategyPage + 1)"
            >下一页策略</el-button
          >
        </el-form-item>
        <el-form-item label="固定发布版本">
          <el-select
            v-model="form.version"
            :disabled="versionsLoading"
            placeholder="只允许明确发布版本"
            @change="selectVersion"
          >
            <el-option
              v-for="item in versions"
              :key="item.id"
              :label="item.version"
              :value="item.version"
            />
          </el-select>
          <el-button
            :disabled="versionsLoading || versionPage === 1"
            @click="loadVersions(versionPage - 1)"
            >上一页版本</el-button
          >
          <el-button
            :disabled="versionsLoading || versionPage * 20 >= versionTotal"
            @click="loadVersions(versionPage + 1)"
            >下一页版本</el-button
          >
        </el-form-item>
        <el-form-item label="历史起止日期">
          <el-date-picker
            v-model="form.startDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="开始日期"
          />
          <span> 至 </span>
          <el-date-picker
            v-model="form.endDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="结束日期"
          />
        </el-form-item>
        <el-form-item label="初始资金">
          <el-input
            v-model="form.initialCapital"
            inputmode="decimal"
            placeholder="人民币精确金额，最多两位小数"
          />
        </el-form-item>
        <el-form-item label="可选基准">
          <el-input v-model="form.benchmarkCode" placeholder="完整指数编码；留空不配置基准" />
        </el-form-item>
        <el-button :loading="busy" :disabled="busy || !selectedVersion" @click="validate"
          >检查配置</el-button
        >
        <el-button
          type="primary"
          :loading="busy"
          :disabled="busy || !selectedVersion"
          @click="create"
          >保存固定任务</el-button
        >
      </el-form>
      <el-collapse v-if="selectedVersion">
        <el-collapse-item title="所选发布版本原配置（只读）" name="selected">
          <pre>{{ pretty(selectedVersion.snapshot) }}</pre>
        </el-collapse-item>
      </el-collapse>
      <div v-if="validation" data-testid="validation">
        <p>
          配置有效：{{ validation.observation.configurationValid ? '是' : '否' }}；依赖可用：{{
            validation.observation.dependenciesAvailable ? '是' : '否'
          }}；历史执行就绪：未验证
        </p>
        <p v-for="item in validation.observation.diagnostics" :key="item">{{ item }}</p>
      </div>
    </el-card>
    <el-card header="已保存任务">
      <el-button :loading="listLoading" @click="loadTasks">刷新任务</el-button>
      <el-table :data="tasks" empty-text="暂无任务" @row-click="openTask">
        <el-table-column prop="id" label="任务身份" min-width="230" />
        <el-table-column prop="request.version" label="固定版本" />
        <el-table-column prop="request.startDate" label="开始日期" />
        <el-table-column prop="request.endDate" label="结束日期" />
        <el-table-column label="初始资金（元）"
          ><template #default="{ row }">{{
            formatMoney(row.request.initialCapital)
          }}</template></el-table-column
        >
        <el-table-column prop="status" label="状态" />
        <el-table-column label="操作"
          ><template #default="scope"
            ><el-button @click.stop="openTask(scope.row)">查看</el-button></template
          ></el-table-column
        >
      </el-table>
      <el-pagination
        v-model:current-page="pageNo"
        :page-size="20"
        :total="total"
        layout="prev, pager, next"
        @current-change="loadTasks"
      />
    </el-card>
    <el-card v-if="detail" header="原任务与依赖（不可编辑）" data-testid="task-detail">
      <p>
        任务身份：<strong data-testid="task-id">{{ detail.id }}</strong
        >；保存于 {{ detail.createdAt }}（Asia/Shanghai）
      </p>
      <p>
        初始资金：{{ formatMoney(detail.request.initialCapital) }} 元；固定版本：{{
          detail.request.version
        }}
      </p>
      <p>创建时历史执行就绪状态：未验证。实际执行逐事件核验必要数据。</p>
      <BacktestExecutionPanel
        :key="detail.id"
        :task-id="detail.id"
        :attempt-id="typeof route.query.attemptId === 'string' ? route.query.attemptId : ''"
        @select-attempt="selectAttempt"
      />
      <el-button :loading="checking" :disabled="checking" @click="check">复查当前依赖</el-button>
      <div v-if="currentObservation">
        <h4>当前观测（不改变原依据）</h4>
        <p>
          依赖可用：{{
            currentObservation.dependenciesAvailable ? '是' : '否'
          }}；历史执行就绪：未验证
        </p>
        <p v-for="item in currentObservation.diagnostics" :key="item">{{ item }}</p>
      </div>
      <el-collapse>
        <el-collapse-item title="原配置、全部固定版本与参数、日历及规则" name="plan">
          <pre>{{ pretty(detail.plan) }}</pre>
        </el-collapse-item>
        <el-collapse-item title="创建时校验依据与未验证项" name="observation">
          <pre>{{ pretty(detail.observation) }}</pre>
        </el-collapse-item>
      </el-collapse>
    </el-card>
  </div>
</template>

<script setup lang="ts" name="backtestTasks">
import { formatMoney } from '/@/utils/investmentDisplay';
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import BacktestExecutionPanel from './BacktestExecutionPanel.vue';
import { listStrategies } from '/@/api/strategy/strategyApi';
import { getStrategyVersion, listStrategyVersions } from '/@/api/strategy/versionApi';
import type { StrategyVersionView } from '/@/api/strategy/versionApi';
import type { StrategyView } from '/@/types/strategy';
import type {
  BacktestTaskRequest,
  BacktestTaskSummaryView,
  BacktestTaskView,
  BacktestValidation,
  BacktestObservation,
} from '/@/types/backtest';
import {
  createBacktestTask,
  validateBacktestTask,
  getBacktestTask,
  listBacktestTasks,
  checkBacktestTask,
} from '/@/api/backtest/taskApi';

const route = useRoute();
const router = useRouter();
const form = reactive({
  strategyId: '',
  version: '',
  startDate: '',
  endDate: '',
  initialCapital: '',
  benchmarkCode: '',
});
const strategies = ref<StrategyView[]>([]);
const strategyPage = ref(1);
const strategyTotal = ref(0);
const versions = ref<StrategyVersionView[]>([]);
const versionPage = ref(1);
const versionTotal = ref(0);
const versionsLoading = ref(false);
const selectedVersion = ref<StrategyVersionView | null>(null);
const validation = ref<BacktestValidation | null>(null);
const tasks = ref<BacktestTaskSummaryView[]>([]);
const detail = ref<BacktestTaskView | null>(null);
const currentObservation = ref<BacktestObservation | null>(null);
const error = ref('');
const busy = ref(false);
const checking = ref(false);
const listLoading = ref(false);
const pageNo = ref(1);
const total = ref(0);
let active = true;
let identityEpoch = 0;
let versionListEpoch = 0;
let versionDetailEpoch = 0;
let listEpoch = 0;
let detailEpoch = 0;
let checkEpoch = 0;
let formEpoch = 0;
let requestKey = newKey();
const pretty = (value: unknown) => JSON.stringify(value, null, 2);
const message = (failure: unknown) =>
  failure instanceof Error ? failure.message : '回测配置请求失败';

/** A failed/uncertain write retains its key. A genuine input edit starts a different creation request. */
function newKey(): string {
  return crypto.randomUUID();
}
watch(
  form,
  () => {
    requestKey = newKey();
    formEpoch++;
    validation.value = null;
  },
  { flush: 'sync' },
);

/** Reads published identities without deriving a version from a draft or assuming latest. */
async function loadStrategies(page = 1): Promise<void> {
  const epoch = ++identityEpoch;
  try {
    const result = await listStrategies({ pageNo: page, pageSize: 20 });
    if (!active || epoch !== identityEpoch) return;
    strategies.value = result.records;
    strategyTotal.value = result.total;
    strategyPage.value = page;
  } catch (failure) {
    if (active && epoch === identityEpoch) error.value = message(failure);
  }
}
async function selectStrategy(): Promise<void> {
  ++versionDetailEpoch;
  form.version = '';
  selectedVersion.value = null;
  versions.value = [];
  versionTotal.value = 0;
  await loadVersions(1);
}
async function loadVersions(page: number): Promise<void> {
  const id = form.strategyId;
  const epoch = ++versionListEpoch;
  versionsLoading.value = true;
  if (!id) {
    versionsLoading.value = false;
    return;
  }
  try {
    const result = await listStrategyVersions(id, page);
    if (!active || epoch !== versionListEpoch || form.strategyId !== id) return;
    versions.value = result.records;
    versionTotal.value = result.total;
    versionPage.value = page;
  } catch (failure) {
    if (active && epoch === versionListEpoch && form.strategyId === id)
      error.value = message(failure);
  } finally {
    if (active && epoch === versionListEpoch) versionsLoading.value = false;
  }
}
async function selectVersion(): Promise<void> {
  const id = form.strategyId;
  const version = form.version;
  const epoch = ++versionDetailEpoch;
  selectedVersion.value = null;
  try {
    const result = await getStrategyVersion(id, version);
    if (
      active &&
      epoch === versionDetailEpoch &&
      form.strategyId === id &&
      form.version === version
    )
      selectedVersion.value = result;
  } catch (failure) {
    if (
      active &&
      epoch === versionDetailEpoch &&
      form.strategyId === id &&
      form.version === version
    )
      error.value = message(failure);
  }
}
function request(): BacktestTaskRequest {
  const { benchmarkCode, ...required } = form;
  return { ...required, requestKey, ...(benchmarkCode ? { benchmarkCode } : {}) };
}
/** Capture the exact request; disabled form and generation prevent a late reply from another edit. */
async function submit(save: boolean): Promise<void> {
  if (busy.value) return;
  busy.value = true;
  error.value = '';
  const epoch = formEpoch;
  const selection = detailEpoch;
  const captured = request();
  try {
    const result = save ? await createBacktestTask(captured) : await validateBacktestTask(captured);
    if (!active || epoch !== formEpoch) return;
    validation.value = result;
    if (save && 'id' in result) {
      if (selection === detailEpoch) {
        await router.replace({
          query: { ...route.query, taskId: result.id, attemptId: undefined },
        });
      }
      await loadTasks();
    }
  } catch (failure) {
    if (active && epoch === formEpoch) error.value = message(failure);
  } finally {
    if (active) busy.value = false;
  }
}
const validate = () => submit(false);
const create = () => submit(true);
async function loadTasks(): Promise<void> {
  const epoch = ++listEpoch;
  listLoading.value = true;
  try {
    const result = await listBacktestTasks(pageNo.value);
    if (!active || epoch !== listEpoch) return;
    tasks.value = result.records;
    total.value = result.total;
  } catch (failure) {
    if (active && epoch === listEpoch) error.value = message(failure);
  } finally {
    if (active && epoch === listEpoch) listLoading.value = false;
  }
}
async function openTask(row: BacktestTaskSummaryView): Promise<void> {
  await router.replace({ query: { ...route.query, taskId: row.id, attemptId: undefined } });
}
/** Preserve the original attempt on direct links and browser reload. */
async function selectAttempt(id: string): Promise<void> {
  await router.replace({ query: { ...route.query, attemptId: id } });
}
/** The URL owns detail identity so reloading reads the same fixed task. */
async function loadDetail(id: string): Promise<void> {
  const epoch = ++detailEpoch;
  ++checkEpoch;
  checking.value = false;
  currentObservation.value = null;
  detail.value = null;
  if (!id) return;
  try {
    const result = await getBacktestTask(id);
    if (active && epoch === detailEpoch) detail.value = result;
  } catch (failure) {
    if (active && epoch === detailEpoch) error.value = message(failure);
  }
}
async function check(): Promise<void> {
  if (!detail.value || checking.value) return;
  const id = detail.value.id;
  const epoch = ++checkEpoch;
  checking.value = true;
  try {
    const result = await checkBacktestTask(id);
    if (active && epoch === checkEpoch && detail.value?.id === id)
      currentObservation.value = result;
  } catch (failure) {
    if (active && epoch === checkEpoch) error.value = message(failure);
  } finally {
    if (active && epoch === checkEpoch) checking.value = false;
  }
}
watch(
  () => route.query.taskId,
  (id) => loadDetail(typeof id === 'string' ? id : ''),
  { immediate: true },
);
onMounted(() => {
  loadStrategies();
  loadTasks();
});
onBeforeUnmount(() => {
  active = false;
});
</script>

<style scoped>
.backtest-page {
  display: grid;
  gap: 16px;
  padding: 16px;
}
.el-input {
  max-width: 460px;
}
pre {
  max-height: 440px;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
