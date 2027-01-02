<template>
  <el-tab-pane label="组合结构" name="structure">
    <section class="account-analysis-panel" data-testid="account-structure" v-loading="busy">
      <div class="section-toolbar analysis-toolbar">
        <div>
          <h3>组合结构</h3>
          <p class="subtle">
            {{ report ? `${report.fromDate} 至 ${report.toDate}` : '尚未选择收益区间'
            }}<template v-if="report">
              · {{ accountStatusText(report.result?.sourceStatus) }}</template
            >
          </p>
        </div>
        <el-button type="primary" :disabled="busy" @click="chooseReturns('structure')"
          >选择收益区间</el-button
        >
        <el-button :disabled="busy || !report || !!report.id" @click="analyze(true)"
          >保存报告</el-button
        >
      </div>
      <el-alert
        v-if="error"
        type="error"
        :title="accountMessage(error)"
        :closable="false"
        show-icon
      />
      <el-alert
        v-if="report?.result?.sourceDiagnostic"
        type="warning"
        :title="accountMessage(report.result.sourceDiagnostic)"
        :closable="false"
        show-icon
      />
      <template v-if="report?.result">
        <p v-if="report.result.structure.reason" class="status-note">
          {{ accountMessage(report.result.structure.reason) }}
        </p>
        <div class="metric-grid structure-metrics">
          <div class="metric-card">
            <span>日终现金（元）</span>
            <strong>{{ formatMoney(report.result.structure.cash) }}</strong>
          </div>
          <div class="metric-card">
            <span>现金占比</span>
            <strong :title="accountMessage(report.result.structure.cashWeight?.reason)">{{
              metricPercent(report.result.structure.cashWeight)
            }}</strong>
          </div>
          <div class="metric-card">
            <span>前五大持仓占比</span>
            <strong :title="accountMessage(report.result.structure.topWeight?.reason)">{{
              metricPercent(report.result.structure.topWeight)
            }}</strong>
          </div>
        </div>
        <div class="panel-block">
          <h4>
            持仓分布
            <span class="subtle">{{ report.result.structure.tradeDate || report.toDate }}</span>
          </h4>
          <el-table
            :data="report.result.structure.members"
            row-key="assetCode"
            empty-text="暂无持仓分布"
            stripe
          >
            <el-table-column label="股票" min-width="170">
              <template #default="{ row }">
                <div class="security-cell">
                  <strong>{{ row.assetName || row.assetCode }}</strong>
                  <small>{{ row.assetCode }}</small>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="持仓数量" min-width="120" align="right">
              <template #default="{ row }">{{ formatQuantity(row.quantity) }}</template>
            </el-table-column>
            <el-table-column label="市值（元）" min-width="150" align="right">
              <template #default="{ row }">{{ formatMoney(row.marketValue) }}</template>
            </el-table-column>
            <el-table-column label="持仓占比" min-width="120" align="right">
              <template #default="{ row }">{{ percent(row.weight) }}</template>
            </el-table-column>
          </el-table>
        </div>
        <div class="distribution-grid">
          <div
            v-for="(rows, key) in report.result.structure.distributions"
            :key="key"
            class="panel-block"
          >
            <h4>{{ distributionText(String(key)) }}</h4>
            <el-table :data="rows" row-key="label" empty-text="暂无分类数据" stripe>
              <el-table-column label="分类" min-width="100">
                <template #default="{ row }">{{ classificationText(row.label) }}</template>
              </el-table-column>
              <el-table-column prop="count" label="数量" width="70" align="right" />
              <el-table-column label="市值（元）" min-width="120" align="right">
                <template #default="{ row }">{{ formatMoney(row.marketValue) }}</template>
              </el-table-column>
              <el-table-column label="占比" min-width="110" align="right">
                <template #default="{ row }">{{ percent(row.weight) }}</template>
              </el-table-column>
            </el-table>
          </div>
        </div>
        <details class="basis-details">
          <summary>分析依据</summary>
          <p v-if="report.id">分析编号：{{ report.id }}</p>
          <p>
            日终编号：{{ report.result.structure.snapshotId || '暂无' }} · 修订
            {{ report.result.structure.revision ?? '暂无' }} · 账务版本
            {{ report.result.structure.accountVersion ?? '暂无' }}
          </p>
          <p v-if="report.result.structure.classificationDiagnostic">
            {{ accountMessage(report.result.structure.classificationDiagnostic) }}
          </p>
        </details>
      </template>
      <el-empty v-else description="选择交易日区间，查看组合结构" />
    </section>
  </el-tab-pane>
  <el-tab-pane label="组合表现" name="performance" lazy>
    <section class="account-analysis-panel" data-testid="account-analysis" v-loading="busy">
      <div class="section-toolbar analysis-toolbar">
        <div>
          <h3>组合表现</h3>
          <p class="subtle" data-testid="account-analysis-basis">
            {{ report ? `${report.fromDate} 至 ${report.toDate}` : '尚未选择收益区间'
            }}<template v-if="report">
              · {{ accountStatusText(report.result?.sourceStatus) }}</template
            >
          </p>
        </div>
        <el-button type="primary" :disabled="busy" @click="chooseReturns('performance')"
          >选择收益区间</el-button
        >
        <el-button :disabled="busy || !report || !!report.id" @click="analyze(true)"
          >保存报告</el-button
        >
      </div>
      <el-alert
        v-if="error"
        type="error"
        :title="accountMessage(error)"
        :closable="false"
        show-icon
      />
      <el-alert
        v-if="report?.result?.sourceDiagnostic"
        type="warning"
        :title="accountMessage(report.result.sourceDiagnostic)"
        :closable="false"
        show-icon
      />
      <template v-if="report?.result">
        <div class="metric-grid performance-metrics">
          <div class="metric-card featured">
            <span>区间收益率</span>
            <strong :title="accountMessage(report.result.metrics.intervalReturn?.reason)">{{
              metricPercent(report.result.metrics.intervalReturn)
            }}</strong>
          </div>
          <div class="metric-card">
            <span>投资盈亏（元）</span>
            <strong>{{ formatMoney(report.result.summary.intervalInvestmentPnl) }}</strong>
          </div>
          <div class="metric-card">
            <span>净入金（元）</span>
            <strong>{{ formatMoney(report.result.summary.intervalNetFlow) }}</strong>
          </div>
          <div class="metric-card">
            <span>最大回撤</span>
            <strong :title="accountMessage(report.result.metrics.maxDrawdown?.reason)">{{
              metricPercent(report.result.metrics.maxDrawdown)
            }}</strong>
          </div>
          <div class="metric-card">
            <span>年化波动率</span>
            <strong :title="accountMessage(report.result.metrics.annualizedVolatility?.reason)">{{
              metricPercent(report.result.metrics.annualizedVolatility)
            }}</strong>
          </div>
          <div class="metric-card">
            <span>夏普比率</span>
            <strong :title="accountMessage(report.result.metrics.sharpe?.reason)">{{
              report.result.metrics.sharpe?.value == null
                ? '—'
                : formatDecimal(report.result.metrics.sharpe.value)
            }}</strong>
          </div>
        </div>
        <div class="panel-block">
          <h4>净值走势</h4>
          <TargetEcharts v-if="report.result.points.length" :option="navCurve" height="300px" />
          <el-empty v-else description="暂无净值数据" />
        </div>
        <div class="panel-block">
          <div class="section-toolbar compact">
            <h4>基准比较</h4>
            <span class="subtle">{{
              report.result.benchmark.code
                ? `${report.result.benchmark.code} · ${accountStatusText(
                    report.result.benchmark.status,
                  )}`
                : '未设置基准'
            }}</span>
          </div>
          <p v-if="report.result.benchmark.diagnostic" class="status-note">
            {{ accountMessage(report.result.benchmark.diagnostic) }}
          </p>
          <p v-if="report.result.benchmark.commonDates.length" class="subtle">
            比较日期 {{ report.result.benchmark.commonDates[0] || '暂无' }} 至
            {{
              report.result.benchmark.commonDates[report.result.benchmark.commonDates.length - 1] ||
              '暂无'
            }}
            · {{ report.result.benchmark.commonDates.length }} 个共同交易日
          </p>
          <div v-if="report.result.benchmark.commonDates.length" class="comparison-row">
            <span
              >账户收益 <b>{{ ratio(report.result.benchmark.accountReturn) }}</b>
            </span>
            <span
              >基准收益 <b>{{ ratio(report.result.benchmark.benchmarkReturn) }}</b>
            </span>
            <span
              >超额收益 <b>{{ ratio(report.result.benchmark.excessReturn) }}</b>
            </span>
          </div>
        </div>
        <div class="panel-block">
          <h4>持仓盈亏贡献（元）</h4>
          <p v-if="report.result.contributions.reason" class="status-note">
            {{ accountMessage(report.result.contributions.reason) }}
          </p>
          <p class="info-strip" data-testid="account-contribution">
            贡献合计 {{ formatMoney(report.result.contributions.contributionSum) }} · 投资盈亏
            {{ formatMoney(report.result.contributions.investmentPnl) }} · 差额
            {{ formatMoney(report.result.contributions.reconciliationDifference) }}
          </p>
          <el-table
            :data="report.result.contributions.members"
            row-key="assetCode"
            empty-text="暂无贡献明细"
            stripe
          >
            <el-table-column prop="assetCode" label="股票" min-width="140" />
            <el-table-column label="期初市值" min-width="130" align="right">
              <template #default="{ row }">{{ formatMoney(row.beginValue) }}</template>
            </el-table-column>
            <el-table-column label="期末市值" min-width="130" align="right">
              <template #default="{ row }">{{ formatMoney(row.endValue) }}</template>
            </el-table-column>
            <el-table-column label="交易及分红净现金" min-width="160" align="right">
              <template #default="{ row }">{{ formatMoney(row.netInvestmentCash) }}</template>
            </el-table-column>
            <el-table-column label="已含费用" min-width="110" align="right">
              <template #default="{ row }">{{ formatMoney(row.feesIncluded) }}</template>
            </el-table-column>
            <el-table-column label="盈亏贡献" min-width="130" align="right">
              <template #default="{ row }">{{ formatMoney(row.contribution) }}</template>
            </el-table-column>
          </el-table>
          <details class="basis-details">
            <summary>费用说明</summary>
            <p>{{ report.result.contributions.feeTreatment || '暂无费用说明' }}</p>
          </details>
        </div>
        <div class="distribution-grid">
          <div class="panel-block">
            <h4>资产类别贡献（元）</h4>
            <el-table
              :data="report.result.contributions.assetTypes || []"
              row-key="label"
              empty-text="记录未提供资产类别汇总"
              stripe
            >
              <el-table-column label="资产类别">
                <template #default="{ row }">{{ classificationText(row.label) }}</template>
              </el-table-column>
              <el-table-column label="盈亏贡献" align="right">
                <template #default="{ row }">{{ formatMoney(row.contribution) }}</template>
              </el-table-column>
            </el-table>
          </div>
          <div class="panel-block">
            <h4>行业贡献（元）</h4>
            <el-table
              :data="report.result.contributions.industries || []"
              row-key="label"
              empty-text="记录未提供行业汇总"
              stripe
            >
              <el-table-column label="行业">
                <template #default="{ row }">{{ classificationText(row.label) }}</template>
              </el-table-column>
              <el-table-column label="盈亏贡献" align="right">
                <template #default="{ row }">{{ formatMoney(row.contribution) }}</template>
              </el-table-column>
            </el-table>
          </div>
        </div>
        <el-collapse class="report-details">
          <el-collapse-item title="每日净值与收益" name="daily">
            <el-table :data="report.result.points" row-key="tradeDate" stripe>
              <el-table-column prop="tradeDate" label="日期" min-width="130" />
              <el-table-column label="净值" align="right">
                <template #default="{ row }">{{ formatNav(row.nav) }}</template>
              </el-table-column>
              <el-table-column label="日收益率" align="right">
                <template #default="{ row }">{{ ratio(row.dailyReturn) }}</template>
              </el-table-column>
              <el-table-column label="保存时状态">
                <template #default="{ row }">{{ accountStatusText(row.status) }}</template>
              </el-table-column>
              <el-table-column
                prop="snapshotId"
                label="日终编号"
                min-width="180"
                show-overflow-tooltip
              />
            </el-table>
          </el-collapse-item>
          <el-collapse-item title="成分股行情与相关性" name="market">
            <p class="status-note">按日终持仓占比加权，仅反映成分股行情。</p>
            <el-table
              :data="report.result.componentMarketPerformance.daily"
              row-key="tradeDate"
              empty-text="暂无成分股行情"
              stripe
            >
              <el-table-column prop="tradeDate" label="日期" />
              <el-table-column label="加权涨跌幅" align="right">
                <template #default="{ row }">{{ percent(row.value) }}</template>
              </el-table-column>
            </el-table>
            <p
              v-if="report.result.componentMarketPerformance.correlation.reason"
              class="status-note"
            >
              {{ accountMessage(report.result.componentMarketPerformance.correlation.reason) }}
            </p>
            <el-table
              :data="report.result.componentMarketPerformance.correlation.pairs"
              empty-text="暂无相关性数据"
              stripe
            >
              <el-table-column prop="left" label="股票一" />
              <el-table-column prop="right" label="股票二" />
              <el-table-column prop="sampleCount" label="共同样本数" align="right" />
              <el-table-column label="相关系数" align="right">
                <template #default="{ row }">{{
                  row.coefficient.value == null
                    ? accountMessage(row.coefficient.reason)
                    : formatDecimal(row.coefficient.value)
                }}</template>
              </el-table-column>
            </el-table>
          </el-collapse-item>
          <el-collapse-item title="分析依据" name="basis">
            <p v-if="report.id">分析编号：{{ report.id }}</p>
            <p>保存时间：{{ report.createdAt }}</p>
            <p v-if="report.result.componentMarketPerformance.diagnostic">
              {{ accountMessage(report.result.componentMarketPerformance.diagnostic) }}
            </p>
          </el-collapse-item>
        </el-collapse>
      </template>
      <el-empty v-else description="选择交易日区间，查看组合表现" />
    </section>
  </el-tab-pane>
  <el-tab-pane label="分析历史" name="analysis-history">
    <section class="account-analysis-panel" data-testid="account-analysis-history">
      <div class="section-toolbar">
        <h3>分析历史</h3>
        <el-button :loading="historyLoading" @click="loadHistory">刷新历史</el-button>
      </div>
      <el-alert
        v-if="historyError"
        type="error"
        :title="accountMessage(historyError)"
        :closable="false"
        show-icon
      />
      <el-alert
        v-if="error"
        type="error"
        :title="accountMessage(error)"
        :closable="false"
        show-icon
      />
      <el-table
        :data="history"
        row-key="id"
        v-loading="historyLoading || busy"
        empty-text="暂无分析记录"
        stripe
      >
        <el-table-column prop="fromDate" label="开始日期" min-width="130" />
        <el-table-column prop="toDate" label="结束日期" min-width="130" />
        <el-table-column prop="createdAt" label="保存时间" min-width="180" />
        <el-table-column prop="id" label="分析编号" min-width="170" show-overflow-tooltip />
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="busy" @click="open(row)">查看结果</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        v-model:current-page="historyPage"
        :page-size="20"
        :total="historyTotal"
        layout="total, prev, pager, next"
        @current-change="loadHistory"
      />
    </section>
  </el-tab-pane>
  <el-dialog
    v-model="returnsOpen"
    title="选择交易日区间"
    width="min(640px, 95vw)"
    :close-on-click-modal="!busy"
  >
    <el-alert v-if="error" type="error" :title="accountMessage(error)" :closable="false" />
    <el-form label-position="top" @submit.prevent="analyze()">
      <el-form-item label="起始交易日">
        <el-date-picker v-model="fromDate" value-format="YYYY-MM-DD" :disabled="busy" />
      </el-form-item>
      <el-form-item label="结束交易日">
        <el-date-picker v-model="toDate" value-format="YYYY-MM-DD" :disabled="busy" />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="busy">查询分析</el-button>
    </el-form>
  </el-dialog>
</template>

<script setup lang="ts">
import { formatDecimal, formatMoney, formatNav, formatQuantity } from '/@/utils/investmentDisplay';
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import TargetEcharts from '/@/components/common/TargetEcharts.vue';
import type { EChartsOption } from 'echarts';
import {
  accountMessage,
  accountStatusText,
  classificationText,
  distributionText,
} from '/@/utils/accountPortfolioDisplay';
import { useRoute, useRouter } from 'vue-router';
import { getAccountSnapshots } from '/@/api/account/accountApi';
import {
  createAccountAnalysis,
  queryAccountAnalysis,
  getAccountAnalysis,
  pageAccountAnalyses,
} from '/@/api/portfolio/portfolioApi';
import type { AccountAnalysisReport, AnalysisMetric } from '/@/types/portfolio/accountAnalysis';
import { valuationPercent } from '/@/utils/portfolioValuation';

/** 结构、表现和历史共用一份结果，切换页签不会发起重算。 */
const props = defineProps<{ portfolioId: string; accountId: string }>();
const emit = defineEmits<{ (event: 'select-tab', tab: string): void }>();
const returnsOpen = ref(false);
const targetTab = ref('performance');
const historyLoading = ref(false);
const historyError = ref('');
const route = useRoute();
const router = useRouter();
const fromDate = ref('');
const toDate = ref('');
let committed: { from: string; to: string } | null = null;
const history = ref<AccountAnalysisReport[]>([]);
const report = ref<AccountAnalysisReport | null>(null);
const historyPage = ref(1),
  historyTotal = ref(0);
const error = ref(''),
  busy = ref(false);

/** 选择入口记住所在页签，生成分析后仍留在相同视图。 */
function chooseReturns(tab: string) {
  targetTab.value = tab;
  returnsOpen.value = true;
  void setDefaultDates();
}

/** 仅绘图时转近似数；缺失点保留断线，表格继续使用精确文本。 */
const navCurve = computed<EChartsOption>(() => {
  const points = [...(report.value?.result?.points || [])].sort((a, b) =>
    a.tradeDate.localeCompare(b.tradeDate),
  );
  return {
    color: ['#3b72d9'],
    tooltip: { trigger: 'axis' },
    grid: { left: 60, right: 24, top: 24, bottom: 32 },
    xAxis: { type: 'category', data: points.map((point) => point.tradeDate), boundaryGap: false },
    yAxis: { type: 'value', scale: true },
    series: [
      {
        name: '账户净值',
        type: 'line',
        showSymbol: false,
        connectNulls: false,
        data: points.map((point) => (point.nav == null ? null : Number(point.nav))),
      },
    ],
  };
});

let serial = 0,
  dateSerial = 0,
  historySerial = 0;
const ratio = (value?: string | null) => (value == null ? '不可用' : `${valuationPercent(value)}%`);
const metricPercent = (value?: AnalysisMetric) => (value?.value == null ? '—' : ratio(value.value));
const percent = (value?: AnalysisMetric) =>
  value?.value == null ? accountMessage(value?.reason) || '不可用' : ratio(value.value);

/** 日期默认取已维护的最新日终，不依赖收益报告。 */
async function setDefaultDates() {
  const n = ++dateSerial;
  try {
    const page = await getAccountSnapshots(props.accountId);
    if (n !== dateSerial || !page.records.length) return;
    if (!toDate.value) toDate.value = page.records[0].tradeDate;
    if (!fromDate.value) fromDate.value = page.records[page.records.length - 1].tradeDate;
  } catch (failure) {
    if (n === dateSerial)
      error.value = failure instanceof Error ? failure.message : '日终记录读取失败';
  }
}
async function loadHistory() {
  const n = ++historySerial;
  historyLoading.value = true;
  historyError.value = '';
  try {
    const page = await pageAccountAnalyses(props.portfolioId, historyPage.value);
    if (n === historySerial) {
      history.value = page.records;
      historyTotal.value = page.total;
    }
  } catch (failure) {
    if (n === historySerial)
      historyError.value = failure instanceof Error ? failure.message : '分析历史读取失败';
  } finally {
    if (n === historySerial) historyLoading.value = false;
  }
}
/** 日期筛选直接查询，成功后固定保存所用区间。 */
async function analyze(save = false) {
  if (busy.value) return;
  const from = save ? committed?.from : fromDate.value;
  const to = save ? committed?.to : toDate.value;
  if (!from || !to || from > to) {
    error.value = '请选择有效起止交易日';
    return;
  }
  const n = ++serial;
  busy.value = true;
  error.value = '';
  try {
    const key = 'p-account-analysis:' + JSON.stringify([props.portfolioId, from, to]);
    const eventId = save ? localStorage.getItem(key) || crypto.randomUUID() : '';
    if (save) localStorage.setItem(key, eventId);
    const value = save
      ? await createAccountAnalysis(props.portfolioId, from, to, eventId, report.value?.result)
      : await queryAccountAnalysis(props.portfolioId, from, to);
    if (save) localStorage.removeItem(key);
    if (n !== serial) return;
    report.value = value;
    committed = { from, to };
    returnsOpen.value = false;
    emit('select-tab', targetTab.value);
    if (save) {
      await router.replace({ query: { ...route.query, accountAnalysis: value.id } });
      void loadHistory();
    }
  } catch (failure) {
    if (n === serial) error.value = failure instanceof Error ? failure.message : '账户分析失败';
  } finally {
    if (n === serial) busy.value = false;
  }
}
/** 按记录编号恢复已保存分析，不重新计算。 */
async function open(row: Pick<AccountAnalysisReport, 'id'>) {
  if (!row.id) return;
  const n = ++serial;
  busy.value = true;
  error.value = '';
  try {
    const value = await getAccountAnalysis(props.portfolioId, row.id);
    if (n !== serial) return;
    report.value = value;
    emit('select-tab', 'performance');
    await router.replace({ query: { ...route.query, accountAnalysis: value.id } });
  } catch (failure) {
    if (n === serial) error.value = failure instanceof Error ? failure.message : '分析记录读取失败';
  } finally {
    if (n === serial) busy.value = false;
  }
}
watch(
  () => [props.portfolioId, props.accountId],
  () => {
    serial++;
    dateSerial++;
    historySerial++;
    history.value = [];
    report.value = null;
    committed = null;
    fromDate.value = '';
    toDate.value = '';
    returnsOpen.value = false;
    targetTab.value = 'performance';
    busy.value = false;
    error.value = '';
    historyPage.value = 1;
    historyTotal.value = 0;
    void setDefaultDates();
    void loadHistory();
    if (typeof route.query.accountAnalysis === 'string')
      void open({ id: route.query.accountAnalysis });
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  serial++;
  dateSerial++;
  historySerial++;
});
watch(
  () => route.query.accountAnalysis,
  (id) => {
    if (typeof id === 'string' && id !== report.value?.id) void open({ id });
  },
);
</script>
