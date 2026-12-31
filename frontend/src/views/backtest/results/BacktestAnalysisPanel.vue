<template>
  <section class="detail-stack" data-testid="backtest-analysis">
    <div class="section-heading">
      <h3>绩效分析</h3>
      <div class="actions">
        <el-button :loading="loading" :disabled="writing" @click="reload">刷新分析</el-button>
        <el-button
          v-if="!readOnly && analysis?.status !== 'SUCCEEDED'"
          data-testid="form-analysis"
          type="primary"
          :loading="writing"
          :disabled="loading || writing"
          @click="form"
          >生成分析</el-button
        >
      </div>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
    <el-empty
      v-if="analysis?.status === 'NOT_FORMED'"
      description="尚未生成分析"
      :image-size="64"
    />
    <el-alert
      v-if="analysis?.diagnostic"
      :title="analysis.diagnostic"
      type="warning"
      :closable="false"
      show-icon
    />
    <div v-if="analysis?.result" class="analysis-content" data-testid="analysis-result">
      <div class="summary-grid">
        <div v-for="metric in metricRows" :key="metric.key" class="summary-item">
          <span>{{ metric.label }}</span>
          <strong :data-testid="`metric-${metric.key}`">{{
            metricText(metric, metric.key)
          }}</strong>
        </div>
      </div>
      <section>
        <h4>净值与收益走势</h4>
        <div ref="curve" class="chart" data-testid="analysis-chart" />
      </section>
      <section v-if="analysis.result.benchmark.status === 'AVAILABLE'">
        <h4>基准比较</h4>
        <div class="summary-grid">
          <div class="summary-item">
            <span>同期策略收益</span
            ><strong>{{ formatRatio(analysis.result.benchmark.accountReturn) }}</strong>
          </div>
          <div class="summary-item">
            <span>基准收益</span
            ><strong>{{ formatRatio(analysis.result.benchmark.benchmarkReturn) }}</strong>
          </div>
          <div class="summary-item">
            <span>超额收益</span
            ><strong>{{ formatRatio(analysis.result.benchmark.excessReturn) }}</strong>
          </div>
        </div>
        <div ref="benchmarkCurve" class="chart" />
      </section>
      <p v-else class="muted">
        基准比较：{{ analysis.result.benchmark.diagnostic || '未配置或暂无数据' }}
      </p>
      <section>
        <h4>交易与盈亏 <span class="muted">金额单位：元</span></h4>
        <el-descriptions :column="2" border data-testid="analysis-statistics">
          <el-descriptions-item label="成交次数">{{
            analysis.result.statistics.fillCount
          }}</el-descriptions-item>
          <el-descriptions-item label="成交额">{{
            formatMoney(analysis.result.statistics.grossAmount)
          }}</el-descriptions-item>
          <el-descriptions-item label="交易费用">{{
            formatMoney(analysis.result.statistics.fees)
          }}</el-descriptions-item>
          <el-descriptions-item label="分红">{{
            formatMoney(analysis.result.statistics.dividends)
          }}</el-descriptions-item>
          <el-descriptions-item label="已实现盈亏">{{
            formatMoney(analysis.result.statistics.realizedPnl)
          }}</el-descriptions-item>
          <el-descriptions-item label="未实现盈亏">{{
            formatMoney(analysis.result.statistics.unrealizedPnl)
          }}</el-descriptions-item>
          <el-descriptions-item label="投资盈亏">{{
            formatMoney(analysis.result.statistics.investmentPnl)
          }}</el-descriptions-item>
          <el-descriptions-item label="核对差额">{{
            formatMoney(analysis.result.statistics.reconciliationDifference)
          }}</el-descriptions-item>
          <el-descriptions-item label="卖出胜率">{{
            metricText(analysis.result.statistics.winRate)
          }}</el-descriptions-item>
          <el-descriptions-item label="盈亏比">{{
            metricText(analysis.result.statistics.profitLossRatio, 'profitLossRatio')
          }}</el-descriptions-item>
        </el-descriptions>
      </section>
      <section class="detail-section">
        <h4>交易与持仓明细</h4>
        <el-form label-position="top" class="filter-grid" @submit.prevent="filter">
          <el-form-item label="记录类型"
            ><el-select v-model="draft.kind"
              ><el-option
                v-for="(label, key) in factLabels"
                :key="key"
                :value="key"
                :label="label" /></el-select
          ></el-form-item>
          <el-form-item label="标的代码"
            ><el-input v-model="draft.assetCode" placeholder="请输入完整代码" clearable
          /></el-form-item>
          <el-form-item label="交易日期"
            ><el-date-picker
              v-model="draft.tradeDate"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="选择日期"
              clearable
          /></el-form-item>
          <el-form-item label="买卖方向"
            ><el-select v-model="draft.side" clearable placeholder="全部"
              ><el-option value="BUY" label="买入" /><el-option
                value="SELL"
                label="卖出" /></el-select
          ></el-form-item>
          <div class="actions wide-field">
            <el-button type="primary" :loading="factsLoading" @click="filter">查询</el-button>
          </div>
        </el-form>
        <el-alert v-if="factsError" :title="factsError" type="error" :closable="false" show-icon />
        <p class="muted">{{ factLabels[committed.kind] }} · 共 {{ total }} 条</p>
        <el-table
          :data="rows"
          v-loading="factsLoading"
          empty-text="暂无匹配记录"
          data-testid="analysis-facts"
        >
          <el-table-column
            v-for="column in columns"
            :key="column.key"
            :prop="column.key"
            :formatter="(_row, _column, value) => factText(column.key, value)"
            :label="column.label"
            min-width="140"
          />
          <el-table-column label="数据详情" min-width="120"
            ><template #default="s"
              ><details>
                <summary>查看</summary>
                <pre>{{ pretty(s.row) }}</pre>
              </details></template
            ></el-table-column
          >
        </el-table>
        <el-pagination
          class="pagination"
          v-model:current-page="page"
          :total="total"
          :page-size="20"
          :pager-count="5"
          layout="total, prev, pager, next"
          @current-change="loadFacts"
        />
      </section>
      <details>
        <summary>计算口径与数据依据</summary>
        <p class="muted">
          收益从期初净值 1 计算，年化按
          {{ analysis.result.rules.annualTradingDays }} 个交易日；风险指标使用样本标准差，至少需要
          {{ analysis.result.rules.minimumReturns }} 个日收益。基准曲线按共同首日归一。
        </p>
        <p class="muted">
          胜率与盈亏比使用
          {{ analysis.result.statistics.sellSampleCount }} 笔卖出，成本按移动平均法计算。
        </p>
        <el-descriptions :column="1" border>
          <el-descriptions-item label="分析编号"
            ><span data-testid="analysis-id">{{ analysis.id }}</span></el-descriptions-item
          >
          <el-descriptions-item label="计算版本">{{
            analysis.calculationVersion
          }}</el-descriptions-item>
          <el-descriptions-item label="生成时间">{{
            analysis.createdAt?.replace('T', ' ')
          }}</el-descriptions-item>
          <el-descriptions-item label="日收益样本"
            >{{ resultPoints.length }} 个</el-descriptions-item
          >
          <el-descriptions-item label="无风险日收益">{{
            analysis.result.rules.riskFreeDaily ?? '未配置'
          }}</el-descriptions-item>
          <el-descriptions-item label="数据摘要">{{ analysis.inputDigest }}</el-descriptions-item>
        </el-descriptions>
        <pre>{{ pretty(analysis.result.rules) }}</pre>
        <p
          v-for="metric in metricRows.filter((item) => item.reason)"
          :key="metric.key"
          class="muted"
        >
          {{ metric.label }}：{{ metric.reason }}
        </p>
      </details>
    </div>
  </section>
</template>

<script setup lang="ts">
import { metricLabels, requestMessage } from '/@/utils/backtestDisplay';
import {
  formatMoney,
  formatNav,
  formatRatio,
  formatDecimal,
  formatPrice,
  formatQuantity,
} from '/@/utils/investmentDisplay';
import { computed, nextTick, onBeforeUnmount, reactive, ref, watch } from 'vue';
import * as echarts from 'echarts';
import type {
  BacktestAnalysis,
  BacktestFactFilter,
  BacktestFactKind,
  BacktestMetric,
} from '/@/types/backtest';
import {
  formBacktestAnalysis,
  getBacktestAnalysis,
  listBacktestAnalysisFacts,
} from '/@/api/backtest/taskApi';

const props = defineProps<{
  taskId: string;
  attemptId: string;
  analysisId?: string;
  readOnly?: boolean;
}>();
const analysis = ref<BacktestAnalysis | null>(null);
const loading = ref(false);
const writing = ref(false);
const error = ref('');
const factsError = ref('');
const rows = ref<Record<string, unknown>[]>([]);
const total = ref(0);
const page = ref(1);
const factsLoading = ref(false);
const draft = reactive({
  kind: 'fills' as BacktestFactKind,
  assetCode: '',
  tradeDate: '',
  side: '' as '' | 'BUY' | 'SELL',
});
const committed = ref<BacktestFactFilter>({ kind: 'fills', pageNo: 1, pageSize: 20 });
const curve = ref<HTMLElement>();
const benchmarkCurve = ref<HTMLElement>();
let chart: echarts.ECharts | undefined;
let benchmarkChart: echarts.ECharts | undefined;
let active = true;
let generation = 0;
let readEpoch = 0;
let factsEpoch = 0;
const pretty = (value: unknown) => JSON.stringify(value, null, 2);
const message = requestMessage;
const metricText = (metric: BacktestMetric, key = '') =>
  metric.value == null
    ? `不可用：${metric.reason}`
    : ['sharpe', 'profitLossRatio'].includes(key)
    ? formatDecimal(metric.value)
    : formatRatio(metric.value);
const resultPoints = computed(() => analysis.value?.result?.points || []);
const metricRows = computed(() =>
  Object.entries(analysis.value?.result?.metrics || {}).map(([key, value]) => ({
    key,
    label: metricLabels[key] || key,
    ...value,
  })),
);
const factLabels: Record<BacktestFactKind, string> = {
  orders: '委托记录',
  fills: '实际成交',
  ledger: '资金流水',
  positions: '历史持仓',
  assets: '日终资产',
};
const columns = computed(() => {
  const fields: Record<BacktestFactKind, string[]> = {
    orders: [
      'id',
      'assetCode',
      'side',
      'status',
      'quantity',
      'effectiveDate',
      'referencePrice',
      'fee',
    ],
    fills: [
      'orderId',
      'tradeDate',
      'assetCode',
      'side',
      'quantity',
      'price',
      'grossAmount',
      'fee',
      'realizedPnl',
    ],
    ledger: [
      'id',
      'businessTime',
      'eventType',
      'cashBefore',
      'cashDelta',
      'cashAfter',
      'frozenDelta',
    ],
    positions: [
      'tradeDate',
      'assetCode',
      'quantity',
      'price',
      'averageCost',
      'marketValue',
      'weight',
      'realizedPnl',
      'unrealizedPnl',
    ],
    assets: [
      'tradeDate',
      'snapshotId',
      'cash',
      'frozen',
      'marketValue',
      'totalAssets',
      'nav',
      'dailyReturn',
    ],
  };
  const labels: Record<string, string> = {
    id: '编号',
    orderId: '委托记录',
    snapshotId: '快照编号',
    tradeDate: '交易日',
    businessTime: '业务时点',
    assetCode: '标的',
    side: '方向',
    status: '状态',
    quantity: '数量',
    effectiveDate: '生效日',
    referencePrice: '参考价',
    fee: '费用',
    price: '价格',
    grossAmount: '成交额',
    realizedPnl: '已实现盈亏',
    eventType: '资金分类',
    cashBefore: '账前现金',
    cashDelta: '现金变化',
    cashAfter: '账后现金',
    frozenDelta: '冻结变化',
    averageCost: '平均成本',
    marketValue: '市值',
    weight: '权重',
    unrealizedPnl: '未实现盈亏',
    cash: '现金',
    frozen: '冻结',
    totalAssets: '总资产',
    nav: '净值',
    dailyReturn: '日收益',
  };
  return fields[committed.value.kind].map((key) => ({ key, label: labels[key] }));
});

/** 按事实字段的单位格式化，不更改保存的证据。 */
function factText(key: string, value: string | null): string {
  if (key === 'side') return value === 'BUY' ? '买入' : value === 'SELL' ? '卖出' : value ?? '—';
  if (['referencePrice', 'price', 'averageCost'].includes(key)) return formatPrice(value);
  if (['quantity', 'availableQuantity', 'shares'].includes(key)) return formatQuantity(value);
  if (['nav', 'netValue'].includes(key)) return formatNav(value);
  if (['weight', 'dailyReturn'].includes(key)) return formatRatio(value);
  if (
    [
      'grossAmount',
      'fee',
      'fees',
      'realizedPnl',
      'unrealizedPnl',
      'cashBefore',
      'cashDelta',
      'cashAfter',
      'frozenDelta',
      'cash',
      'frozen',
      'marketValue',
      'totalAssets',
    ].includes(key)
  )
    return formatMoney(value);
  return value ?? '—';
}

/** Only chart coordinates use Number. Exact metric and fact text is never converted. */
async function renderCharts(current: number): Promise<void> {
  await nextTick();
  if (!active || current !== generation) return;
  chart?.dispose();
  benchmarkChart?.dispose();
  chart = undefined;
  benchmarkChart = undefined;
  if (!analysis.value?.result || !curve.value) return;
  const points = resultPoints.value;
  chart = echarts.init(curve.value);
  chart.setOption({
    tooltip: { trigger: 'axis', valueFormatter: (value: unknown) => formatNav(String(value)) },
    legend: { data: ['净值', '区间收益', '回撤'] },
    xAxis: { type: 'category', data: ['期初', ...points.map((point) => point.tradeDate)] },
    yAxis: [
      {
        type: 'value',
        name: '净值',
        scale: true,
        axisLabel: { formatter: (value: number) => formatNav(value) },
      },
      {
        type: 'value',
        name: '收益 / 回撤',
        scale: true,
        axisLabel: { formatter: (value: number) => formatRatio(value) },
      },
    ],
    series: [
      ['净值', 'nav', 1],
      ['区间收益', 'intervalReturn', 0],
      ['回撤', 'drawdown', 0],
    ].map(([name, key, initial]) => ({
      name,
      yAxisIndex: key === 'nav' ? 0 : 1,
      type: 'line',
      showSymbol: false,
      tooltip: {
        valueFormatter: (value: unknown) =>
          key === 'nav' ? formatNav(String(value)) : formatRatio(String(value)),
      },
      data: [initial, ...points.map((point) => Number(point[String(key)]))],
    })),
  });
  if (benchmarkCurve.value && analysis.value.result.benchmark.status === 'AVAILABLE') {
    const comparison = analysis.value.result.benchmark.points;
    benchmarkChart = echarts.init(benchmarkCurve.value);
    benchmarkChart.setOption({
      tooltip: { trigger: 'axis', valueFormatter: (value: unknown) => formatNav(String(value)) },
      legend: { data: ['共同日期账户', '共同日期基准'] },
      xAxis: { type: 'category', data: comparison.map((point) => point.tradeDate) },
      yAxis: {
        type: 'value',
        scale: true,
        axisLabel: { formatter: (value: number) => formatNav(value) },
      },
      series: ['accountNav', 'benchmarkNav'].map((key, index) => ({
        name: index ? '共同日期基准' : '共同日期账户',
        type: 'line',
        data: comparison.map((point) => Number(point[key as 'accountNav' | 'benchmarkNav'])),
      })),
    });
  }
}
const resize = () => {
  chart?.resize();
  benchmarkChart?.resize();
};
window.addEventListener('resize', resize);

/** Task/attempt generation and operation epoch isolate old reads, writes and failures. */
async function load(forming: boolean): Promise<void> {
  const task = props.taskId;
  const attempt = props.attemptId;
  const current = generation;
  const epoch = ++readEpoch;
  ++factsEpoch;
  factsLoading.value = false;
  if (forming) writing.value = true;
  else loading.value = true;
  error.value = '';
  try {
    const result = forming
      ? await formBacktestAnalysis(task, attempt)
      : await getBacktestAnalysis(task, attempt, props.analysisId);
    if (!active || current !== generation || epoch !== readEpoch) return;
    analysis.value = result;
    rows.value = [];
    total.value = 0;
    page.value = 1;
    await renderCharts(current);
    if (!active || current !== generation || epoch !== readEpoch) return;
    if (result.status === 'SUCCEEDED') await loadFacts();
  } catch (failure) {
    if (active && current === generation && epoch === readEpoch) error.value = message(failure);
  } finally {
    if (active && current === generation && epoch === readEpoch) {
      loading.value = false;
      writing.value = false;
    }
  }
}
function reload(): Promise<void> {
  return load(false);
}
function form(): Promise<void> {
  if (props.readOnly || writing.value || loading.value) return Promise.resolve();
  return load(true);
}

/** Draft filters commit together; changing a draft cannot relabel a visible original page. */
function filter(): void {
  committed.value = {
    kind: draft.kind,
    pageNo: 1,
    pageSize: 20,
    ...(draft.assetCode ? { assetCode: draft.assetCode.trim() } : {}),
    ...(draft.tradeDate ? { tradeDate: draft.tradeDate.trim() } : {}),
    ...(draft.side ? { side: draft.side } : {}),
  };
  page.value = 1;
  rows.value = [];
  total.value = 0;
  loadFacts();
}

/** Paging captures calculation identity and filter, with its own latest-response guard. */
async function loadFacts(): Promise<void> {
  const id = analysis.value?.id;
  if (!id || analysis.value?.status !== 'SUCCEEDED') return;
  const task = props.taskId;
  const attempt = props.attemptId;
  const current = generation;
  const epoch = ++factsEpoch;
  const query = { ...committed.value, pageNo: page.value };
  factsLoading.value = true;
  factsError.value = '';
  rows.value = [];
  try {
    const result = await listBacktestAnalysisFacts(task, attempt, id, query);
    if (!active || current !== generation || epoch !== factsEpoch || analysis.value?.id !== id)
      return;
    rows.value = result.records;
    total.value = result.total;
  } catch (failure) {
    if (active && current === generation && epoch === factsEpoch)
      factsError.value = message(failure);
  } finally {
    if (active && current === generation && epoch === factsEpoch) factsLoading.value = false;
  }
}
watch(
  () => [props.taskId, props.attemptId],
  () => {
    ++generation;
    ++readEpoch;
    ++factsEpoch;
    analysis.value = null;
    rows.value = [];
    total.value = 0;
    page.value = 1;
    loading.value = false;
    writing.value = false;
    factsLoading.value = false;
    error.value = '';
    factsError.value = '';
    Object.assign(draft, { kind: 'fills', assetCode: '', tradeDate: '', side: '' });
    committed.value = { kind: 'fills', pageNo: 1, pageSize: 20 };
    chart?.dispose();
    benchmarkChart?.dispose();
    reload();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  active = false;
  ++generation;
  ++factsEpoch;
  chart?.dispose();
  benchmarkChart?.dispose();
  window.removeEventListener('resize', resize);
});
</script>

<style scoped src="/@/theme/backtest.css"></style>
<style scoped>
.chart {
  width: 100%;
  height: 340px;
}
h4 {
  margin: 0 0 16px;
}
.filter-grid {
  margin-top: 16px;
}
.summary-item > strong {
  font-size: 21px;
}
</style>
