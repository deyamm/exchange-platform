<template>
  <div class="backtest-page">
    <header class="page-heading">
      <h2>回测任务</h2>
      <div class="actions">
        <el-button @click="router.push('/backtest/results')">回测结果</el-button>
        <el-button type="primary" data-testid="create-task" @click="openCreate">创建回测</el-button>
      </div>
    </header>
    <el-alert
      v-if="error && !createVisible"
      :title="error"
      type="error"
      :closable="false"
      show-icon
    />
    <el-alert
      v-if="savedMessage"
      :title="savedMessage"
      type="success"
      closable
      @close="savedMessage = ''"
    />
    <section class="surface">
      <div class="section-heading">
        <h3>
          任务列表 <span class="muted">{{ total }} 个任务</span>
        </h3>
        <el-button :loading="listLoading" @click="loadTasks">刷新</el-button>
      </div>
      <el-table
        :data="tasks"
        v-loading="listLoading"
        row-key="id"
        empty-text="暂无任务，点击右上角创建回测"
        @row-click="openTask"
      >
        <el-table-column label="任务 / 策略" min-width="240">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="openTask(row)">{{ row.id }}</el-button>
            <div class="subline">{{ row.request.strategyId }} · v{{ row.request.version }}</div>
          </template>
        </el-table-column>
        <el-table-column label="回测区间" min-width="210">
          <template #default="{ row }"
            >{{ row.request.startDate }} ～ {{ row.request.endDate }}</template
          >
        </el-table-column>
        <el-table-column label="初始资金（元）" min-width="165" align="right">
          <template #default="{ row }">{{ formatMoney(row.request.initialCapital) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }"
            ><el-tag :type="statusType(row.status)" effect="light">{{
              statusText(row.status)
            }}</el-tag></template
          >
        </el-table-column>
        <el-table-column label="创建时间" min-width="170">
          <template #default="{ row }">{{ row.createdAt?.replace('T', ' ') }}</template>
        </el-table-column>
        <el-table-column label="操作" min-width="150" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="openTask(row)">查看详情</el-button>
            <el-button
              v-if="['SUCCEEDED', 'FAILED', 'CANCELLED'].includes(row.status)"
              link
              type="primary"
              @click.stop="router.push({ path: '/backtest/results', query: { taskId: row.id } })"
              >查看结果</el-button
            >
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        class="pagination"
        :current-page="pageNo"
        :page-size="20"
        :total="total"
        layout="total, prev, pager, next"
        :pager-count="5"
        @current-change="changePage"
      />
    </section>

    <el-dialog
      v-model="createVisible"
      title="创建回测"
      width="720px"
      class="backtest-create-dialog"
      :style="{ maxWidth: 'calc(100vw - 24px)' }"
      :close-on-click-modal="false"
      :close-on-press-escape="!busy"
      :show-close="!busy"
      :before-close="closeCreate"
      append-to-body
    >
      <el-alert
        v-if="error"
        :title="error"
        type="error"
        :closable="false"
        show-icon
        class="form-error"
      />
      <el-form label-position="top" :disabled="busy" @submit.prevent="create">
        <div class="form-grid">
          <el-form-item label="策略" required>
            <div class="field-control">
              <el-select
                v-model="form.strategyId"
                filterable
                placeholder="请选择策略"
                @change="selectStrategy"
              >
                <el-option
                  v-if="
                    selectedStrategy && !strategies.some((item) => item.id === selectedStrategy?.id)
                  "
                  :key="selectedStrategy.id"
                  :label="`${selectedStrategy.code} · ${selectedStrategy.name}`"
                  :value="selectedStrategy.id"
                />
                <el-option
                  v-for="item in strategies"
                  :key="item.id"
                  :label="`${item.code} · ${item.name}`"
                  :value="item.id"
                />
              </el-select>
              <el-pagination
                v-if="strategyTotal > 20"
                small
                :current-page="strategyPage"
                :page-size="20"
                :total="strategyTotal"
                layout="total, prev, next"
                aria-label="策略分页"
                @current-change="loadStrategies"
              />
            </div>
          </el-form-item>
          <el-form-item label="发布版本" required>
            <div class="field-control">
              <el-select
                v-model="form.version"
                :disabled="!form.strategyId || versionsLoading"
                placeholder="请选择已发布版本"
                @change="selectVersion"
              >
                <el-option
                  v-if="
                    selectedVersion &&
                    !versions.some((item) => item.version === selectedVersion?.version)
                  "
                  :label="selectedVersion.version"
                  :value="selectedVersion.version"
                />
                <el-option
                  v-for="item in versions"
                  :key="item.id"
                  :label="item.version"
                  :value="item.version"
                />
              </el-select>
              <el-pagination
                v-if="versionTotal > 20"
                small
                :current-page="versionPage"
                :page-size="20"
                :total="versionTotal"
                :disabled="versionsLoading"
                layout="total, prev, next"
                aria-label="版本分页"
                @current-change="loadVersions"
              />
            </div>
          </el-form-item>
          <el-form-item label="回测区间" required class="wide-field">
            <div class="date-range">
              <el-date-picker
                v-model="form.startDate"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="开始日期"
              />
              <span class="muted">至</span>
              <el-date-picker
                v-model="form.endDate"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="结束日期"
              />
            </div>
          </el-form-item>
          <el-form-item label="初始资金（元）" required>
            <el-input
              v-model="form.initialCapital"
              inputmode="decimal"
              placeholder="请输入金额，最多两位小数"
            />
          </el-form-item>
          <el-form-item label="比较基准">
            <el-input v-model="form.benchmarkCode" placeholder="指数代码，可留空" />
          </el-form-item>
        </div>
      </el-form>
      <el-collapse v-if="selectedVersion">
        <el-collapse-item title="版本配置" name="selected">
          <pre>{{ pretty(selectedVersion.snapshot) }}</pre>
        </el-collapse-item>
      </el-collapse>
      <template #footer>
        <el-button :disabled="busy" @click="createVisible = false">取消</el-button>
        <el-button
          type="primary"
          data-testid="save-task"
          :loading="busy"
          :disabled="busy || !selectedVersion"
          @click="create"
          >保存任务</el-button
        >
      </template>
    </el-dialog>

    <el-drawer
      :model-value="detailVisible"
      title="任务详情"
      size="min(1100px, 100vw)"
      destroy-on-close
      @update:model-value="closeDetail"
    >
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <el-alert
        v-else-if="!detail"
        :title="error || '任务未能加载'"
        type="error"
        :closable="false"
      />
      <div v-if="detail" class="detail-stack" data-testid="task-detail">
        <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
        <section class="detail-section">
          <div class="section-heading">
            <div>
              <h3>任务概览</h3>
              <div class="subline" data-testid="task-id">{{ detail.id }}</div>
            </div>
            <el-tag :type="statusType(detail.status)">{{ statusText(detail.status) }}</el-tag>
          </div>
          <div class="summary-grid">
            <div class="summary-item">
              <span>策略版本</span><strong>v{{ detail.request.version }}</strong>
              <div class="subline">{{ detail.request.strategyId }}</div>
            </div>
            <div class="summary-item">
              <span>回测区间</span><b>{{ detail.request.startDate }}</b>
              <div class="subline">至 {{ detail.request.endDate }}</div>
            </div>
            <div class="summary-item">
              <span>初始资金（元）</span
              ><strong>{{ formatMoney(detail.request.initialCapital) }}</strong>
            </div>
          </div>
          <div class="subline">
            创建于 {{ detail.createdAt?.replace('T', ' ') }} · 基准
            {{ detail.request.benchmarkCode || '未设置' }}
          </div>
        </section>
        <el-tabs v-model="detailTab" class="detail-tabs">
          <el-tab-pane label="执行记录" name="execution">
            <BacktestExecutionPanel
              v-if="detailTab === 'execution'"
              :key="detail.id"
              :task-id="detail.id"
              :attempt-id="typeof route.query.attemptId === 'string' ? route.query.attemptId : ''"
              @select-attempt="selectAttempt"
              @status-change="updateStatus"
            />
          </el-tab-pane>
          <el-tab-pane label="任务配置" name="configuration">
            <div class="detail-stack">
              <div class="toolbar">
                <h3>依赖检查</h3>
                <el-button :loading="checking" :disabled="checking" @click="check"
                  >复查依赖</el-button
                >
              </div>
              <el-alert
                v-if="currentObservation"
                :title="
                  currentObservation.dependenciesAvailable ? '当前依赖可用' : '当前依赖不可用'
                "
                :type="currentObservation.dependenciesAvailable ? 'success' : 'warning'"
                :closable="false"
              />
              <div v-if="currentObservation">
                <p v-for="item in currentObservation.diagnostics" :key="item" class="muted">
                  {{ item }}
                </p>
              </div>
              <el-collapse>
                <el-collapse-item title="策略配置与交易规则" name="plan">
                  <pre>{{ pretty(detail.plan) }}</pre>
                </el-collapse-item>
                <el-collapse-item title="创建时校验记录" name="observation">
                  <pre>{{ pretty(detail.observation) }}</pre>
                </el-collapse-item>
              </el-collapse>
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts" name="backtestTasks">
import { formatMoney } from '/@/utils/investmentDisplay';
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { statusText, statusType, requestMessage } from '/@/utils/backtestDisplay';
import BacktestExecutionPanel from './BacktestExecutionPanel.vue';
import { listStrategies } from '/@/api/strategy/strategyApi';
import { getStrategyVersion, listStrategyVersions } from '/@/api/strategy/versionApi';
import type { StrategyVersionView } from '/@/api/strategy/versionApi';
import type { StrategyView } from '/@/types/strategy';
import type {
  BacktestTaskRequest,
  BacktestTaskSummaryView,
  BacktestTaskView,
  BacktestObservation,
} from '/@/types/backtest';
import {
  createBacktestTask,
  getBacktestTask,
  listBacktestTasks,
  checkBacktestTask,
} from '/@/api/backtest/taskApi';

const createVisible = ref(false);
const savedMessage = ref('');
const detailLoading = ref(false);
const detailTab = ref('execution');
const route = useRoute();
const detailVisible = computed(
  () => typeof route.query.taskId === 'string' && !!route.query.taskId,
);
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
const selectedStrategy = ref<StrategyView | null>(null);
const strategyPage = ref(1);
const strategyTotal = ref(0);
const versions = ref<StrategyVersionView[]>([]);
const versionPage = ref(1);
const versionTotal = ref(0);
const versionsLoading = ref(false);
const selectedVersion = ref<StrategyVersionView | null>(null);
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
const message = requestMessage;

/** A failed/uncertain write retains its key. A genuine input edit starts a different creation request. */
function newKey(): string {
  return crypto.randomUUID();
}
watch(
  form,
  () => {
    requestKey = newKey();
    formEpoch++;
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
  selectedStrategy.value = strategies.value.find((item) => item.id === form.strategyId) || null;
  versionPage.value = 1;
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
/** 保存时由后端完成全部校验；失败保留输入及幂等键。 */
async function create(): Promise<void> {
  if (busy.value) return;
  busy.value = true;
  error.value = '';
  const epoch = formEpoch;
  const selection = detailEpoch;
  const captured = request();
  try {
    const result = await createBacktestTask(captured);
    if (!active || epoch !== formEpoch) return;
    createVisible.value = false;
    savedMessage.value = '任务已保存，可在详情中启动回测。';
    pageNo.value = 1;
    if (selection === detailEpoch) {
      detailTab.value = 'execution';
      await router.replace({ query: { ...route.query, taskId: result.id, attemptId: undefined } });
    }
    await loadTasks();
  } catch (failure) {
    if (active && epoch === formEpoch) error.value = message(failure);
  } finally {
    if (active) busy.value = false;
  }
}
/** 每次主动创建使用新表单；关闭失败弹窗不会提交任务。 */
function openCreate(): void {
  error.value = '';
  savedMessage.value = '';
  ++versionDetailEpoch;
  ++versionListEpoch;
  selectedVersion.value = null;
  selectedStrategy.value = null;
  versions.value = [];
  versionsLoading.value = false;
  versionPage.value = 1;
  versionTotal.value = 0;
  Object.assign(form, {
    strategyId: '',
    version: '',
    startDate: '',
    endDate: '',
    initialCapital: '',
    benchmarkCode: '',
  });
  requestKey = newKey();
  createVisible.value = true;
  void loadStrategies(1);
}
function closeCreate(done: () => void): void {
  if (!busy.value) done();
}
function changePage(page: number): void {
  pageNo.value = page;
  void loadTasks();
}
async function closeDetail(visible: boolean): Promise<void> {
  if (visible) return;
  await router.replace({ query: { ...route.query, taskId: undefined, attemptId: undefined } });
}
/** 只更新执行状态摘要，不重载并打断正在操作的详情。 */
function updateStatus(status: BacktestTaskView['status']): void {
  if (!detail.value) return;
  detail.value.status = status;
  const row = tasks.value.find((item) => item.id === detail.value?.id);
  if (row) row.status = status;
}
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
  detailTab.value = 'execution';
  error.value = '';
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
  detailLoading.value = !!id;
  if (!id) return;
  try {
    const result = await getBacktestTask(id);
    if (active && epoch === detailEpoch) detail.value = result;
  } catch (failure) {
    if (active && epoch === detailEpoch) error.value = message(failure);
  } finally {
    if (active && epoch === detailEpoch) detailLoading.value = false;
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
  loadTasks();
});
onBeforeUnmount(() => {
  active = false;
});
</script>

<style scoped src="/@/theme/backtest.css"></style>
<style scoped>
.form-error {
  margin-bottom: 20px;
}
</style>
