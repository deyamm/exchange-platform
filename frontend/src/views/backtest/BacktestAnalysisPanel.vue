<template>
  <section data-testid="backtest-analysis">
    <h3>原绩效与交易持仓分析</h3>
    <p>仅完整成功尝试形成正式分析。回看和筛选读取已保存原结果。</p>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-button :loading="loading" :disabled="writing" @click="reload">重载原分析</el-button>
    <el-button
      v-if="analysis?.status !== 'SUCCEEDED'"
      data-testid="form-analysis"
      type="primary"
      :loading="writing"
      :disabled="loading || writing"
      @click="form"
      >计算并保存正式分析</el-button
    >
    <p v-if="analysis?.status === 'NOT_FORMED'">尚未形成原分析。</p>
    <el-alert
      v-if="analysis?.diagnostic"
      :title="analysis.diagnostic"
      type="warning"
      :closable="false"
    />
    <div v-if="analysis?.result" data-testid="analysis-result">
      <p>
        原分析身份：<span data-testid="analysis-id">{{ analysis.id }}</span> ·
        {{ analysis.calculationVersion }} · {{ analysis.createdAt }}
      </p>
      <p>
        原H账户 {{ analysis.accountId }}；原收益 {{ analysis.returnId }}；输入摘要
        {{ analysis.inputDigest }}
      </p>
      <p>
        计算区间：原INITIAL（净值1）至 {{ resultPoints.at(-1)?.tradeDate }}；有效日收益样本
        {{ resultPoints.length }}
        个。年化252交易日，样本标准差；年化及风险指标至少两个有效日收益。金额CNY，收益及权重为小数比率。
      </p>
      <p>
        无风险日收益配置：{{ analysis.result.rules.riskFreeConfigId || '未配置' }}；{{
          analysis.result.rules.riskFreeDaily || '不可用'
        }}
      </p>
      <el-table :data="metricRows" row-key="key">
        <el-table-column prop="label" label="指标" />
        <el-table-column label="数值"
          ><template #default="s"
            ><span :data-testid="`metric-${s.row.key}`">{{
              metricText(s.row, s.row.key)
            }}</span></template
          ></el-table-column
        >
        <el-table-column prop="reason" label="计算条件与不可用原因" min-width="220" />
      </el-table>
      <div ref="curve" class="chart" data-testid="analysis-chart" />
      <p>
        净值/收益/回撤包含真实INITIAL基线，横轴标明日期；基准另以共同首日归一，不能与INITIAL曲线混用起点。
      </p>
      <p>
        基准：{{ analysis.result.benchmark.status }} · {{ analysis.result.benchmark.seriesType }} /
        {{ analysis.result.benchmark.returnBasis }} · {{ analysis.result.benchmark.diagnostic }}
      </p>
      <p v-if="analysis.result.benchmark.status === 'AVAILABLE'">
        共同日期 {{ analysis.result.benchmark.commonDates.join('、') }}；账户
        {{ formatRatio(analysis.result.benchmark.accountReturn) }}；基准
        {{ formatRatio(analysis.result.benchmark.benchmarkReturn) }}；超额
        {{ formatRatio(analysis.result.benchmark.excessReturn) }}
      </p>
      <div
        v-if="analysis.result.benchmark.status === 'AVAILABLE'"
        ref="benchmarkCurve"
        class="chart"
      />
      <h4>实际成交及盈亏</h4>
      <p data-testid="analysis-statistics">
        成交 {{ analysis.result.statistics.fillCount }} 次，成交额
        {{ formatMoney(analysis.result.statistics.grossAmount) }}，费用
        {{ formatMoney(analysis.result.statistics.fees) }}；已实现
        {{ formatMoney(analysis.result.statistics.realizedPnl) }}，未实现
        {{ formatMoney(analysis.result.statistics.unrealizedPnl) }}，分红
        {{ formatMoney(analysis.result.statistics.dividends) }}；投资盈亏
        {{ formatMoney(analysis.result.statistics.investmentPnl) }}，构成核对差额
        {{ formatMoney(analysis.result.statistics.reconciliationDifference) }}。
      </p>
      <p>
        卖出样本 {{ analysis.result.statistics.sellSampleCount }}；胜率
        {{ metricText(analysis.result.statistics.winRate) }}；盈亏比
        {{
          metricText(analysis.result.statistics.profitLossRatio, 'profitLossRatio')
        }}。每笔实际卖出按H移动平均成本确认，未售数量不进入已实现样本，费用不重复扣减。
      </p>
      <el-form inline @submit.prevent="filter">
        <el-form-item label="原事实"
          ><el-select v-model="draft.kind"
            ><el-option
              v-for="(label, key) in factLabels"
              :key="key"
              :value="key"
              :label="label" /></el-select
        ></el-form-item>
        <el-form-item label="标的"
          ><el-input v-model="draft.assetCode" placeholder="完整标的编码"
        /></el-form-item>
        <el-form-item label="日期"
          ><el-input v-model="draft.tradeDate" placeholder="YYYY-MM-DD"
        /></el-form-item>
        <el-form-item label="方向"
          ><el-select v-model="draft.side" clearable
            ><el-option value="BUY" label="买入" /><el-option
              value="SELL"
              label="卖出" /></el-select
        ></el-form-item>
        <el-button :disabled="factsLoading" @click="filter">查询原事实</el-button>
      </el-form>
      <el-alert v-if="factsError" :title="factsError" type="error" :closable="false" />
      <p>{{ factLabels[committed.kind] }} · 共 {{ total }} 行</p>
      <el-table :data="rows" v-loading="factsLoading" data-testid="analysis-facts">
        <el-table-column
          v-for="column in columns"
          :key="column.key"
          :prop="column.key"
          :formatter="(_row, _column, value) => factText(column.key, value)"
          :label="column.label"
          min-width="140"
        />
        <el-table-column label="原行依据" min-width="160"
          ><template #default="s"
            ><details>
              <summary>查看原行</summary>
              <pre>{{ pretty(s.row) }}</pre>
            </details></template
          ></el-table-column
        >
      </el-table>
      <el-pagination
        v-model:current-page="page"
        :total="total"
        :page-size="20"
        layout="prev, pager, next"
        @current-change="loadFacts"
      />
      <details>
        <summary>原规则及成交环境</summary>
        <pre>{{ pretty(analysis.result.rules) }}</pre>
      </details>
    </div>
  </section>
</template>

<script setup lang="ts">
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

const props = defineProps<{ taskId: string; attemptId: string }>();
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
const message = (failure: unknown) =>
  failure instanceof Error ? failure.message : '原分析请求失败';
const metricText = (metric: BacktestMetric, key = '') =>
  metric.value == null
    ? `不可用：${metric.reason}`
    : ['sharpe', 'profitLossRatio'].includes(key)
    ? formatDecimal(metric.value)
    : formatRatio(metric.value);
const resultPoints = computed(() => analysis.value?.result?.points || []);
const metricLabels: Record<string, string> = {
  cumulativeReturn: '累计收益',
  intervalReturn: 'INITIAL区间收益',
  annualizedReturn: '年化收益',
  maxDrawdown: '最大回撤',
  annualizedVolatility: '年化波动率',
  sharpe: 'Sharpe',
};
const metricRows = computed(() =>
  Object.entries(analysis.value?.result?.metrics || {}).map(([key, value]) => ({
    key,
    label: metricLabels[key] || key,
    ...value,
  })),
);
const factLabels: Record<BacktestFactKind, string> = {
  orders: '原委托',
  fills: '实际成交',
  ledger: '原资金',
  positions: '历史持仓',
  assets: '原日终资产',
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
    id: '原身份',
    orderId: '原委托',
    snapshotId: '原快照',
    tradeDate: '交易日',
    businessTime: '业务时点',
    assetCode: '标的',
    side: '方向',
    status: '状态',
    quantity: '数量',
    effectiveDate: '生效日',
    referencePrice: '原参考价',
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
    xAxis: { type: 'category', data: ['INITIAL', ...points.map((point) => point.tradeDate)] },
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
      : await getBacktestAnalysis(task, attempt);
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
  if (writing.value || loading.value) return Promise.resolve();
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

<style scoped>
.chart {
  width: 100%;
  height: 320px;
}
pre {
  max-height: 360px;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
