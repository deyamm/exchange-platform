<template>
  <section data-testid="portfolio-performance" v-loading="loading" class="performance">
    <h3>独立组合表现与贡献</h3>
    <el-form inline @submit.prevent="load">
      <el-form-item label="观察区间">
        <el-date-picker v-model="form.fromDate" value-format="YYYY-MM-DD" :clearable="false" />
        至
        <el-date-picker v-model="form.toDate" value-format="YYYY-MM-DD" :clearable="false" />
      </el-form-item>
      <el-form-item label="末端原快照ID（可选）">
        <el-input v-model="form.endSnapshotId" placeholder="留空读取当前有效链" />
      </el-form-item>
      <el-button type="primary" native-type="submit" data-testid="performance-query"
        >分析并保存原结果</el-button
      >
    </el-form>
    <p>区间最多3660自然日；只分析已有原快照。未发布时无正式组合净值，成员行情可从成员入口查看。</p>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <template v-if="result">
      <p data-testid="performance-basis">
        已保存原结果 {{ reportId }} · {{ result.fromDate }} 至 {{ result.toDate }} · 独立理论来源；
        区间起点为首日前收 {{ result.rules.baselineDate }}，原净值
        {{ result.rules.baselineNetValue }}， 前序原件
        {{ result.rules.baselineSnapshotId || '原初始1.0基准' }}。当次原引用有效性按保存时记录。
      </p>
      <el-alert
        v-for="message in result.diagnostics"
        :key="message"
        :title="message"
        type="info"
        :closable="false"
      />
      <p>
        预期交易日 {{ result.rules.expectedDates.length }}；加权收益样本
        {{ result.weighted.validSamples }}； 等权有效收益样本
        {{ result.equal.validSamples }}；缺失日期
        {{ result.rules.missingDates.join('、') || '无' }}。 年化252交易日；无风险配置
        {{ result.rules.riskFreeConfigId || '缺失，夏普不可用' }}。
      </p>
      <el-table :data="metricRows" row-key="key" border>
        <el-table-column prop="label" label="指标" />
        <el-table-column label="原加权表现"
          ><template #default="{ row }">{{
            metric(result.weighted.metrics[row.key], row.key)
          }}</template></el-table-column
        >
        <el-table-column label="原等权表现（含零权重观察成员）"
          ><template #default="{ row }">{{
            metric(result.equal.metrics[row.key], row.key)
          }}</template></el-table-column
        >
      </el-table>
      <TargetEcharts :option="curve" height="340px" />
      <p>
        全部原点有序展示，图不抽样；原净值/峰值/回撤不丢点。缺口断线，表中保留精确值；等权无观察日断线。
      </p>
      <h4>可选基准比较</h4>
      <p>
        {{ result.benchmark.code || '未配置' }} · {{ result.benchmark.status }} ·
        {{ result.benchmark.diagnostic }} {{ result.benchmark.seriesType }} /
        {{ result.benchmark.returnBasis }}
      </p>
      <p>
        共同有效日期 {{ result.benchmark.commonDates.join('、') || '无' }}；排除日期
        {{ result.benchmark.excludedDates.join('、') || '无' }}。
        共同日终起点分别归一，可能与主区间前收起点不同。组合
        {{ ratio(result.benchmark.portfolioReturn) }}， 基准
        {{ ratio(result.benchmark.benchmarkReturn) }}，超额差值
        {{ ratio(result.benchmark.excessReturn) }}。
      </p>
      <TargetEcharts
        v-if="result.benchmark.points.length"
        :option="benchmarkCurve"
        height="260px"
      />
      <h4>理论成分贡献与核对</h4>
      <p data-testid="performance-reconciliation">
        状态 {{ result.contributions.status }}；现金收益
        {{ ratio(result.contributions.cashContribution) }}； 贡献合计
        {{ metric(result.contributions.sum) }}；区间收益
        {{ metric(result.contributions.intervalReturn) }}； 差异
        {{ metric(result.contributions.difference) }}。
        差异保留原成分收益/价值18位舍入，不调整成分强行抹平。不单列分红收益、不重复扣费；以下是归一价值，非实际金额盈亏。
      </p>
      <p v-if="result.contributions.status !== 'AVAILABLE'">
        区间不完整：下列成分/分类仅为可读日的部分贡献和，用于诊断，不表示完整区间贡献。
      </p>
      <el-table :data="result.contributions.members" row-key="assetCode" border>
        <el-table-column prop="assetCode" label="原区间标的（含已退出成员）" />
        <el-table-column label="价值链接贡献"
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
        }}。 分类按当时原配置；行业无历史版本时UNKNOWN，概念交叉分类不作总贡献对账。
      </p>
      <el-collapse>
        <el-collapse-item title="原净值、每日贡献与配置/修订依据" name="original">
          <el-table :data="visiblePoints" row-key="snapshotId" border>
            <el-table-column prop="tradeDate" label="原日期" width="120" />
            <el-table-column prop="snapshotId" label="原快照ID" min-width="220" />
            <el-table-column prop="revision" label="修订" width="65" />
            <el-table-column prop="configurationId" label="原配置ID" min-width="220" />
            <el-table-column prop="nav" label="原加权净值" min-width="220" />
            <el-table-column prop="equalNav" label="原等权参考净值" min-width="220" />
            <el-table-column prop="drawdown" label="原区间回撤" min-width="210" />
          </el-table>
          <el-pagination
            :current-page="pointPage"
            :page-size="50"
            :total="result.points.length"
            layout="prev,pager,next,total"
            @current-change="pointPage = $event"
          />
          <el-table :data="visibleDays" row-key="snapshotId" border>
            <el-table-column prop="tradeDate" label="原日期" />
            <el-table-column prop="netChange" label="原净值变化" />
            <el-table-column prop="contribution" label="正常日贡献" />
            <el-table-column prop="difference" label="归一价值差异" />
          </el-table>
          <pre>{{ JSON.stringify(visibleDays, null, 2) }}</pre>
        </el-collapse-item>
      </el-collapse>
    </template>
    <h4>已保存分析原结果</h4>
    <el-button @click="loadHistory">刷新历史</el-button>
    <el-table :data="history" row-key="id" border>
      <el-table-column prop="id" label="原结果ID" min-width="220" />
      <el-table-column prop="fromDate" label="起日" />
      <el-table-column prop="toDate" label="止日" />
      <el-table-column prop="createdAt" label="保存时间" min-width="220" />
      <el-table-column label="回看"
        ><template #default="{ row }"
          ><el-button link @click="openReport(row.id)">读取原结果</el-button></template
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
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import type { EChartsOption } from 'echarts';
import TargetEcharts from '/@/components/common/TargetEcharts.vue';
import {
  createPortfolioPerformance,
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

/** 草稿条件、已执行原件及历史列表各自隔离请求代次。 */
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
  { key: 'cumulativeReturn', label: '累计收益（原1.0起点）' },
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
    tooltip: { trigger: 'axis' },
    legend: { data: ['原加权净值', '原等权净值'] },
    xAxis: { type: 'category', data: data.map((p) => p.date) },
    yAxis: { type: 'value', scale: true },
    dataZoom: [{ type: 'inside' }, { type: 'slider' }],
    series: [
      {
        name: '原加权净值',
        type: 'line',
        connectNulls: false,
        showSymbol: false,
        data: data.map((p) => p.nav),
      },
      {
        name: '原等权净值',
        type: 'line',
        connectNulls: false,
        showSymbol: false,
        data: data.map((p) => p.equal),
      },
    ],
  };
});
const benchmarkCurve = computed<EChartsOption>(() => {
  const points = result.value?.benchmark.points || [];
  return {
    tooltip: { trigger: 'axis' },
    legend: { data: ['组合同起点', '基准同起点'] },
    xAxis: { type: 'category', data: points.map((p) => p.tradeDate) },
    yAxis: { type: 'value', scale: true },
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
    ? value.value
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

/** 创建请求和回看共享结果代次，编辑或迟到不能改写成功原件。 */
async function execute(read: (id: string) => Promise<PortfolioPerformanceReport>) {
  const token = ++generation;
  const id = props.portfolioId;
  loading.value = true;
  error.value = '';
  try {
    const report = await read(id);
    if (token !== generation || id !== props.portfolioId) return;
    if (!report.result || report.portfolioId !== id) throw Error('原结果身份或内容不一致');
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
async function load() {
  const request = { ...form, eventId: crypto.randomUUID() };
  if (await execute((id) => createPortfolioPerformance(id, request))) void loadHistory();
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
    void loadHistory();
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
  margin-top: 24px;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
