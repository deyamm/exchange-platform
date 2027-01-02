<template>
  <section data-testid="portfolio-performance" v-loading="loading" class="performance">
    <h3>组合表现与收益贡献</h3>
    <div class="query-panel">
      <el-form inline label-position="top" size="default" @submit.prevent="load">
        <el-form-item label="观察区间" class="query-field query-field--date-range">
          <el-date-picker v-model="form.fromDate" value-format="YYYY-MM-DD" :clearable="false" />
          至
          <el-date-picker v-model="form.toDate" value-format="YYYY-MM-DD" :clearable="false" />
        </el-form-item>
        <el-form-item label="截止估值记录ID（可选）" class="query-field query-field--snapshot">
          <el-input v-model="form.endSnapshotId" placeholder="留空使用当前有效记录" />
        </el-form-item>
        <el-form-item class="query-field query-field--actions">
          <el-button type="primary" native-type="submit" data-testid="performance-query">
            查询表现
          </el-button>
          <el-button :disabled="!result || loading || !!reportId" @click="save">保存报告</el-button>
        </el-form-item>
      </el-form>
      <p class="hint">基于已生成的组合净值分析，与账户实际收益分开计算。</p>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <template v-if="result">
      <div class="analysis-panel">
        <p data-testid="performance-basis" class="result-heading">
          {{ result.fromDate }} 至 {{ result.toDate }} · {{ reportId ? '已保存报告' : '当前查询' }}
        </p>
        <el-collapse class="basis"
          ><el-collapse-item title="计算口径与数据覆盖" name="basis">
            <p>
              区间起点：{{ result.rules.baselineDate }}，净值
              {{ formatNav(result.rules.baselineNetValue) }}；前序记录
              {{ result.rules.baselineSnapshotId || '初始净值1.0' }}。
            </p>
            <p>
              预期交易日 {{ result.rules.expectedDates.length }}；加权样本
              {{ result.weighted.validSamples }}；等权样本 {{ result.equal.validSamples }}；缺失日期
              {{ result.rules.missingDates.join('、') || '无' }}。年化按252交易日，无风险配置
              {{ result.rules.riskFreeConfigId || '缺失，夏普不可用' }}。
            </p>
          </el-collapse-item></el-collapse
        >
        <el-alert
          v-for="message in result.diagnostics"
          :key="message"
          :title="message"
          type="info"
          :closable="false"
        />
      </div>
      <div class="analysis-panel">
        <h4>核心表现指标与净值走势</h4>
        <el-table :data="metricRows" row-key="key" border>
          <el-table-column prop="label" label="指标" />
          <el-table-column label="按配置权重计算"
            ><template #default="{ row }">{{
              metric(result.weighted.metrics[row.key], row.key)
            }}</template></el-table-column
          >
          <el-table-column label="等权参考（含零权重成员）"
            ><template #default="{ row }">{{
              metric(result.equal.metrics[row.key], row.key)
            }}</template></el-table-column
          >
        </el-table>
        <TargetEcharts :option="curve" height="340px" />
      </div>
      <div class="analysis-panel">
        <h4>可选基准比较</h4>
        <p>
          {{ result.benchmark.code || '未配置' }} · {{ result.benchmark.status }} ·
          {{ result.benchmark.diagnostic }} {{ result.benchmark.seriesType }} /
          {{ result.benchmark.returnBasis }}
        </p>
        <p>
          共同有效日期 {{ result.benchmark.commonDates.join('、') || '无' }}；排除日期
          {{ result.benchmark.excludedDates.join('、') || '无' }}。 区间收益包含首日。组合
          {{ ratio(result.benchmark.portfolioReturn) }}， 基准
          {{ ratio(result.benchmark.benchmarkReturn) }}，超额差值
          {{ ratio(result.benchmark.excessReturn) }}。
        </p>
        <TargetEcharts
          v-if="result.benchmark.points.length"
          :option="benchmarkCurve"
          height="260px"
        />
      </div>
      <div class="analysis-panel">
        <h4>成分收益贡献</h4>
        <p data-testid="performance-reconciliation" class="info-strip">
          状态 {{ result.contributions.status }}；现金收益
          {{ ratio(result.contributions.cashContribution) }}； 贡献合计
          {{ metric(result.contributions.sum) }}；区间收益
          {{ metric(result.contributions.intervalReturn) }}； 差异
          {{ metric(result.contributions.difference) }}。
          贡献为组合归一价值的收益贡献，不表示账户实际盈亏。
        </p>
        <p v-if="result.contributions.status !== 'AVAILABLE'">
          区间不完整：下列成分/分类仅为可读日的部分贡献和，用于诊断，不表示完整区间贡献。
        </p>
        <el-table :data="result.contributions.members" row-key="assetCode" border>
          <el-table-column prop="assetCode" label="区间标的（含已退出成员）" />
          <el-table-column label="收益贡献"
            ><template #default="{ row }">{{ ratio(row.contribution) }}</template></el-table-column
          >
        </el-table>
        <p>
          行业：{{
            result.contributions.industries
              .map((x) => `${x.label}: ${ratio(x.contribution)}`)
              .join('；')
          }}； 资产类别：{{
            result.contributions.assetTypes
              .map((x) => `${x.label}: ${ratio(x.contribution)}`)
              .join('；')
          }}。 分类按当时配置；UNKNOWN表示缺少历史行业依据。
        </p>
      </div>
      <div class="analysis-panel">
        <el-collapse>
          <el-collapse-item title="每日净值、贡献与计算依据" name="original">
            <el-table :data="visiblePoints" row-key="snapshotId" border>
              <el-table-column prop="tradeDate" label="交易日" width="120" />
              <el-table-column prop="snapshotId" label="估值记录ID" min-width="220" />
              <el-table-column prop="revision" label="修订" width="65" />
              <el-table-column prop="configurationId" label="配置ID" min-width="220" />
              <el-table-column prop="nav" label="组合净值" min-width="220"
                ><template #default="{ row }">{{ formatNav(row.nav) }}</template></el-table-column
              >
              <el-table-column prop="equalNav" label="等权参考净值" min-width="220"
                ><template #default="{ row }">{{
                  formatNav(row.equalNav)
                }}</template></el-table-column
              >
              <el-table-column prop="drawdown" label="区间回撤" min-width="210"
                ><template #default="{ row }">{{
                  formatRatio(row.drawdown)
                }}</template></el-table-column
              >
            </el-table>
            <el-pagination
              :current-page="pointPage"
              :page-size="50"
              :total="result.points.length"
              layout="prev,pager,next,total"
              @current-change="pointPage = $event"
            />
            <el-table :data="visibleDays" row-key="snapshotId" border>
              <el-table-column prop="tradeDate" label="交易日" />
              <el-table-column label="净值变化"
                ><template #default="{ row }">{{
                  formatNav(row.netChange)
                }}</template></el-table-column
              >
              <el-table-column prop="contribution" label="正常日贡献"
                ><template #default="{ row }">{{
                  formatRatio(row.contribution)
                }}</template></el-table-column
              >
              <el-table-column label="归一价值差异"
                ><template #default="{ row }">{{
                  formatNav(row.difference)
                }}</template></el-table-column
              >
            </el-table>
            <details>
              <summary>查看完整计算依据</summary>
              <pre>{{ JSON.stringify(visibleDays, null, 2) }}</pre>
            </details>
          </el-collapse-item>
        </el-collapse>
      </div>
    </template>
    <div class="analysis-panel">
      <div class="panel-heading">
        <h4>已保存分析结果</h4>
        <el-button @click="loadHistory">刷新历史</el-button>
      </div>
      <el-table :data="history" row-key="id" border>
        <el-table-column prop="id" label="结果ID" min-width="220" />
        <el-table-column prop="fromDate" label="起日" />
        <el-table-column prop="toDate" label="止日" />
        <el-table-column prop="createdAt" label="保存时间" min-width="220" />
        <el-table-column label="回看"
          ><template #default="{ row }"
            ><el-button link @click="openReport(row.id)">查看结果</el-button></template
          ></el-table-column
        >
      </el-table>
      <el-pagination
        :current-page="historyPage"
        :page-size="20"
        :total="historyTotal"
        layout="prev,pager,next,total"
        @current-change="changeHistoryPage"
      />
    </div>
  </section>
</template>

<script setup lang="ts">
import { formatDecimal, formatNav, formatRatio } from '/@/utils/investmentDisplay';
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import type { EChartsOption } from 'echarts';
import TargetEcharts from '/@/components/common/TargetEcharts.vue';
import {
  createPortfolioPerformance,
  queryPortfolioPerformance,
  getPortfolioPerformanceHistory,
  getPortfolioPerformanceReport,
} from '/@/api/portfolio/portfolioApi';
import type {
  PortfolioPerformanceReport,
  PortfolioPerformanceResult,
  PerformanceRequest,
} from '/@/types/portfolio/performance';
import type { StructureMetric } from '/@/types/portfolio/structure';
import { valuationPercent } from '/@/utils/portfolioValuation';

/** 查询条件、已保存结果及历史列表各自隔离请求代次。 */
const props = defineProps<{ portfolioId: string; latestDate: string | null }>();
const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Shanghai' }).format(new Date());
const form = reactive<PerformanceRequest>({
  fromDate: props.latestDate || today,
  toDate: props.latestDate || today,
  endSnapshotId: '',
});
const result = ref<PortfolioPerformanceResult | null>(null);
const reportId = ref('');
const loading = ref(false);
const error = ref('');
const pointPage = ref(1);
const history = ref<PortfolioPerformanceReport[]>([]);
const historyTotal = ref(0);
const historyPage = ref(1);
let generation = 0;
let historyGeneration = 0;
const metricRows = [
  { key: 'cumulativeReturn', label: '累计收益（初始净值1.0）' },
  { key: 'intervalReturn', label: '区间收益（含首日正常收益）' },
  { key: 'maxDrawdown', label: '最大回撤' },
  { key: 'annualizedReturn', label: '年化收益' },
  { key: 'annualizedVolatility', label: '年化波动' },
  { key: 'sharpe', label: '夏普比率' },
];
const visiblePoints = computed(
  () => result.value?.points.slice((pointPage.value - 1) * 50, pointPage.value * 50) || [],
);
const visibleDays = computed(
  () =>
    result.value?.contributions.days.slice((pointPage.value - 1) * 50, pointPage.value * 50) || [],
);

/** 计算保留精确文本，图形允许近似显示；缺口前补null以断线。 */
const curve = computed<EChartsOption>(() => {
  const points = result.value?.points || [];
  const data: { date: string; nav: number | null; equal: number | null }[] = [];
  if (result.value?.rules.baselineNetValue && result.value.rules.baselineDate) {
    data.push({
      date: `${result.value.rules.baselineDate} 前收起点`,
      nav: Number(result.value.rules.baselineNetValue),
      equal: result.value.equal.validSamples
        ? Number(result.value.rules.baselineEqualNetValue)
        : null,
    });
  }
  for (const point of points) {
    if (!point.linked) data.push({ date: `${point.tradeDate} 缺口`, nav: null, equal: null });
    data.push({
      date: point.tradeDate,
      nav: Number(point.nav),
      equal: point.equalObservation ? Number(point.equalNav) : null,
    });
  }
  return {
    tooltip: { trigger: 'axis', valueFormatter: (value) => formatNav(String(value)) },
    legend: { data: ['组合净值', '等权参考净值'] },
    xAxis: { type: 'category', data: data.map((p) => p.date) },
    yAxis: {
      type: 'value',
      scale: true,
      axisLabel: { formatter: (value: number) => formatNav(value) },
    },
    dataZoom: [{ type: 'inside' }, { type: 'slider' }],
    series: [
      {
        name: '组合净值',
        type: 'line',
        connectNulls: false,
        showSymbol: false,
        data: data.map((p) => p.nav ?? '-'),
      },
      {
        name: '等权参考净值',
        type: 'line',
        connectNulls: false,
        showSymbol: false,
        data: data.map((p) => p.equal ?? '-'),
      },
    ],
  };
});
const benchmarkCurve = computed<EChartsOption>(() => {
  const points = result.value?.benchmark.points || [];
  return {
    tooltip: { trigger: 'axis', valueFormatter: (value) => formatNav(String(value)) },
    legend: { data: ['组合同起点', '基准同起点'] },
    xAxis: { type: 'category', data: points.map((p) => p.tradeDate) },
    yAxis: {
      type: 'value',
      scale: true,
      axisLabel: { formatter: (value: number) => formatNav(value) },
    },
    series: [
      { name: '组合同起点', type: 'line', data: points.map((p) => Number(p.portfolioNav)) },
      { name: '基准同起点', type: 'line', data: points.map((p) => Number(p.benchmarkNav)) },
    ],
  };
});

/** 比例转百分数只发生一次，不把未知补零。 */
function ratio(value: string | null): string {
  return value === null ? '不可用' : `${valuationPercent(value)}%`;
}
function metric(value?: StructureMetric, key?: string): string {
  return value?.value == null
    ? `不可用：${value?.reason || '无样本'}`
    : key === 'sharpe'
    ? formatDecimal(value.value)
    : ratio(value.value);
}
function message(failure: unknown): string {
  return failure &&
    typeof failure === 'object' &&
    'message' in failure &&
    typeof failure.message === 'string'
    ? failure.message
    : '表现分析失败';
}

/** 创建请求和回看共享结果代次，编辑或迟到响应不能改写已保存结果。 */
async function execute(read: (id: string) => Promise<PortfolioPerformanceReport>) {
  const token = ++generation;
  const id = props.portfolioId;
  loading.value = true;
  error.value = '';
  try {
    const report = await read(id);
    if (token !== generation || id !== props.portfolioId) return;
    if (!report.result || report.portfolioId !== id) throw Error('分析结果所属组合或内容不一致');
    result.value = report.result;
    reportId.value = report.id;
    pointPage.value = 1;
    return true;
  } catch (failure) {
    if (token === generation)
      error.value = `${message(failure)}${result.value ? '；保留上次成功结果' : ''}`;
  } finally {
    if (token === generation) loading.value = false;
  }
}
let committed: PerformanceRequest | null = null;
/** 查询条件与成功结果一同固定，保存不读取后续编辑。 */
async function load() {
  const request = { ...form };
  if (
    await execute(async (id) => {
      const value = await queryPortfolioPerformance(id, request);
      return {
        id: '',
        eventId: '',
        portfolioId: id,
        fromDate: value.fromDate,
        toDate: value.toDate,
        createdAt: '',
        endSnapshotId: value.endSnapshotId,
        result: value,
      };
    })
  )
    committed = request;
}

/** 用户需要留存时才新增报告。 */
async function save() {
  if (!committed || loading.value) return;
  const key = 'p-performance:' + JSON.stringify([props.portfolioId, committed]);
  const eventId = localStorage.getItem(key) || crypto.randomUUID();
  localStorage.setItem(key, eventId);
  const request = { ...committed, eventId, expectedResult: result.value };
  if (await execute((id) => createPortfolioPerformance(id, request))) {
    localStorage.removeItem(key);
    void loadHistory();
  }
}
async function openReport(id: string) {
  await execute((portfolioId) => getPortfolioPerformanceReport(portfolioId, id));
}
async function loadHistory() {
  const token = ++historyGeneration;
  const id = props.portfolioId;
  try {
    const page = await getPortfolioPerformanceHistory(id, historyPage.value);
    if (token !== historyGeneration || id !== props.portfolioId) return;
    history.value = page.records;
    historyTotal.value = page.total;
  } catch (failure) {
    if (token === historyGeneration) error.value = message(failure);
  }
}
function changeHistoryPage(value: number) {
  historyPage.value = value;
  void loadHistory();
}
watch(
  () => props.portfolioId,
  () => {
    generation++;
    historyGeneration++;
    result.value = null;
    reportId.value = '';
    error.value = '';
    loading.value = false;
    history.value = [];
    historyPage.value = 1;
    historyTotal.value = 0;
    committed = null;
    void loadHistory();
    if (props.latestDate) void load();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  generation++;
  historyGeneration++;
});
</script>

<style scoped>
.performance {
  --panel-border: var(--el-border-color-light);
  --panel-bg: var(--el-bg-color);
  --soft-bg: var(--el-fill-color-light);
  --muted: var(--el-text-color-secondary);
  margin-top: 24px;
  min-width: 0;
  color: var(--el-text-color-primary);
  line-height: 1.65;
  font-size: 14px;
}

h3 {
  margin: 0 0 18px;
  font-size: 22px;
  font-weight: 650;
  letter-spacing: 0.02em;
  line-height: 1.4;
}

h4 {
  margin: 0 0 16px;
  font-size: 16px;
  font-weight: 650;
  line-height: 1.5;
}

p {
  margin: 10px 0;
  overflow-wrap: anywhere;
}

.query-panel,
.analysis-panel {
  box-sizing: border-box;
  min-width: 0;
  padding: 22px 24px;
  border: 1px solid var(--panel-border);
  border-radius: 12px;
  background: var(--panel-bg);
  margin-bottom: 18px;
}

.query-panel {
  --query-label-height: 22px;
  --query-label-gap: 7px;
  --query-control-height: 32px;
}

.query-panel :deep(.el-form) {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 16px 20px;
}

.query-panel :deep(.el-form-item.query-field) {
  display: flex;
  flex: 0 0 auto;
  flex-direction: column;
  align-items: flex-start;
  min-width: 0;
  max-width: 100%;
  margin: 0;
}

.query-panel :deep(.el-form-item__label) {
  box-sizing: border-box;
  height: auto;
  min-height: var(--query-label-height);
  line-height: var(--query-label-height);
  margin: 0 0 var(--query-label-gap);
  padding: 0;
  font-weight: 550;
}

.query-panel :deep(.el-form-item__content) {
  display: flex;
  flex: none;
  align-items: center;
  flex-wrap: wrap;
  width: 100%;
  min-width: 0;
  max-width: 100%;
  min-height: var(--query-control-height);
  line-height: var(--query-control-height);
  gap: 8px;
  margin-left: 0;
}

.query-panel :deep(.query-field--date-range) {
  width: 336px;
}

.query-panel :deep(.el-date-editor) {
  flex: 0 0 auto;
  width: 148px;
  max-width: 100%;
}

.query-panel :deep(.query-field--snapshot) {
  width: 220px;
}

.query-panel :deep(.query-field--snapshot .el-input) {
  width: 100%;
}

/* 无标签的操作项预留与其他表单项相同的标签区域。 */
.query-panel :deep(.el-form-item.query-field--actions) {
  box-sizing: border-box;
  padding-top: calc(var(--query-label-height) + var(--query-label-gap));
}

.query-panel :deep(.query-field--actions .el-button) {
  flex: 0 0 auto;
  margin: 0;
  padding-inline: 22px;
}

.result-heading,
.info-strip {
  padding: 14px 16px;
  border-radius: 8px;
  background: var(--soft-bg);
  border-left: 3px solid var(--el-color-primary);
  font-weight: 500;
  margin: 0 0 16px;
}

.hint,
.note {
  color: var(--muted);
  font-size: 13px;
}

.hint {
  margin: 14px 0 0;
}

.basis {
  margin: 0 0 16px;
}

:deep(.el-alert) {
  margin: 10px 0 14px;
  border-radius: 8px;
}

:deep(.el-table) {
  width: 100%;
  margin: 12px 0 16px;
  border-radius: 8px;
  --el-table-header-bg-color: var(--soft-bg);
}

:deep(.el-table th.el-table__cell) {
  font-weight: 600;
  color: var(--el-text-color-regular);
}

:deep(.el-table .el-table__cell) {
  padding: 10px 0;
}

:deep(.el-table .cell) {
  overflow-wrap: anywhere;
  line-height: 1.6;
}

:deep(.el-pagination) {
  justify-content: flex-end;
  flex-wrap: wrap;
  margin: 14px 0;
}

:deep(.el-collapse) {
  border-radius: 8px;
  overflow: hidden;
}

:deep(.el-collapse-item__header) {
  padding: 0 12px;
  font-weight: 550;
  background: var(--soft-bg);
}

:deep(.el-collapse-item__content) {
  padding: 12px;
}

details {
  padding: 12px 16px;
  background: var(--soft-bg);
  border-radius: 8px;
}

summary {
  cursor: pointer;
  font-weight: 550;
}

pre {
  margin: 12px 0 0;
  padding: 14px;
  background: var(--el-fill-color);
  border-radius: 8px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 420px;
  overflow: auto;
  font-size: 12px;
}

@media (max-width: 640px) {
  .query-panel,
  .analysis-panel {
    padding: 16px 12px;
  }

  h3 {
    font-size: 19px;
  }

  .query-panel :deep(.el-form) {
    gap: 12px;
  }

  .query-panel :deep(.el-form-item.query-field) {
    width: 100%;
  }

  .query-panel :deep(.el-form-item.query-field--actions) {
    padding-top: 0;
  }

  .query-panel :deep(.el-date-editor) {
    width: 132px;
  }

  :deep(.el-pagination) {
    justify-content: flex-start;
  }
}

.panel-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.panel-heading h4 {
  margin: 0;
}
</style>
