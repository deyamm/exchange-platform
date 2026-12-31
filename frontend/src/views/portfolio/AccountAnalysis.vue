<template>
  <section data-testid="account-analysis">
    <h3>账户结构、实际表现与贡献</h3>
    <p>
      选择已保存的H原收益区间；本页读取原事实并保存P分析，不生成H收益。实际收益与成分行情表现分别展示。
    </p>
    <el-table :data="returns" row-key="id">
      <el-table-column prop="startDate" label="起点日终" />
      <el-table-column prop="endDate" label="终点日终" />
      <el-table-column prop="status" label="H原依据状态" />
      <el-table-column label="分析"
        ><template #default="s"
          ><el-button :disabled="busy" @click="analyze(s.row.id)">读取此原收益</el-button></template
        ></el-table-column
      >
    </el-table>
    <el-pagination
      v-model:current-page="returnPage"
      :page-size="20"
      :total="returnTotal"
      layout="total, prev, pager, next"
      @current-change="loadReturns"
    />
    <el-alert v-if="error" type="error" :title="error" :closable="false" />
    <div v-if="report?.result" v-loading="busy">
      <p data-testid="account-analysis-basis">
        P原件 {{ report.id }} · H原收益 {{ report.returnId }} · {{ report.fromDate }} 至
        {{ report.toDate }} · {{ report.result.sourceStatus }}
      </p>
      <el-alert
        v-if="report.result.sourceDiagnostic"
        type="warning"
        :title="report.result.sourceDiagnostic"
        :closable="false"
      />
      <el-descriptions :column="3" border>
        <el-descriptions-item label="实际区间收益">{{
          percent(report.result.metrics.intervalReturn)
        }}</el-descriptions-item>
        <el-descriptions-item label="投资盈亏（元）">{{
          formatMoney(report.result.summary.intervalInvestmentPnl)
        }}</el-descriptions-item>
        <el-descriptions-item label="外部净入金（元）">{{
          formatMoney(report.result.summary.intervalNetFlow)
        }}</el-descriptions-item>
        <el-descriptions-item label="最大回撤">{{
          percent(report.result.metrics.maxDrawdown)
        }}</el-descriptions-item>
        <el-descriptions-item label="年化波动率">{{
          percent(report.result.metrics.annualizedVolatility)
        }}</el-descriptions-item>
        <el-descriptions-item label="夏普">{{
          report.result.metrics.sharpe?.value == null
            ? report.result.metrics.sharpe?.reason
            : formatDecimal(report.result.metrics.sharpe.value)
        }}</el-descriptions-item>
      </el-descriptions>
      <p>
        基准 {{ report.result.benchmark.code || '未设置' }} · {{ report.result.benchmark.status }} ·
        {{ report.result.benchmark.diagnostic }}
      </p>
      <p>
        共同日期 {{ report.result.benchmark.commonDates.join('、') }}；账户
        {{ ratio(report.result.benchmark.accountReturn) }} / 基准
        {{ ratio(report.result.benchmark.benchmarkReturn) }} / 超额
        {{ ratio(report.result.benchmark.excessReturn) }}
      </p>
      <el-table :data="report.result.points" row-key="tradeDate">
        <el-table-column prop="tradeDate" label="原日期" />
        <el-table-column prop="snapshotId" label="H原日终ID" />
        <el-table-column prop="status" label="原状态" />
        <el-table-column prop="nav" label="原净值"
          ><template #default="{ row }">{{ formatNav(row.nav) }}</template></el-table-column
        >
        <el-table-column label="实际日收益"
          ><template #default="s">{{ ratio(s.row.dailyReturn) }}</template></el-table-column
        >
      </el-table>
      <h4>实际资产结构</h4>
      <p>
        {{
          report.result.structure.reason || report.result.structure.classificationDiagnostic
        }}；原日终 {{ report.result.structure.snapshotId }} / 修订
        {{ report.result.structure.revision }} / 账务 {{ report.result.structure.accountVersion }}
      </p>
      <p>
        现金 {{ formatMoney(report.result.structure.cash) }}；现金占比
        {{ percent(report.result.structure.cashWeight) }}；前5大证券占比
        {{ percent(report.result.structure.topWeight) }}
      </p>
      <el-table :data="report.result.structure.members" row-key="assetCode">
        <el-table-column prop="assetCode" label="标的" />
        <el-table-column prop="quantity" label="实际数量"
          ><template #default="{ row }">{{
            formatQuantity(row.quantity)
          }}</template></el-table-column
        >
        <el-table-column prop="marketValue" label="原市值"
          ><template #default="{ row }">{{
            formatMoney(row.marketValue)
          }}</template></el-table-column
        >
        <el-table-column label="资产占比"
          ><template #default="s">{{ percent(s.row.weight) }}</template></el-table-column
        >
      </el-table>
      <div v-for="(rows, key) in report.result.structure.distributions" :key="key">
        <p>{{ key }}</p>
        <el-table :data="rows" row-key="label"
          ><el-table-column prop="label" label="原分类" /><el-table-column
            prop="marketValue"
            label="原市值"
            ><template #default="{ row }">{{
              formatMoney(row.marketValue)
            }}</template></el-table-column
          ><el-table-column label="占比"
            ><template #default="s">{{ percent(s.row.weight) }}</template></el-table-column
          ></el-table
        >
      </div>
      <h4>实际标的贡献（元）</h4>
      <p data-testid="account-contribution">
        {{
          report.result.contributions.reason || report.result.contributions.feeTreatment
        }}；贡献合计 {{ formatMoney(report.result.contributions.contributionSum) }} / 投资盈亏
        {{ formatMoney(report.result.contributions.investmentPnl) }} / 差额
        {{ formatMoney(report.result.contributions.reconciliationDifference) }}
      </p>
      <el-table :data="report.result.contributions.members" row-key="assetCode">
        <el-table-column prop="assetCode" label="标的" /><el-table-column
          prop="beginValue"
          label="期初估值"
          ><template #default="{ row }">{{
            formatMoney(row.beginValue)
          }}</template></el-table-column
        ><el-table-column prop="endValue" label="期末估值"
          ><template #default="{ row }">{{ formatMoney(row.endValue) }}</template></el-table-column
        ><el-table-column prop="netInvestmentCash" label="实际净现金"
          ><template #default="{ row }">{{
            formatMoney(row.netInvestmentCash)
          }}</template></el-table-column
        ><el-table-column prop="feesIncluded" label="已含费用"
          ><template #default="{ row }">{{
            formatMoney(row.feesIncluded)
          }}</template></el-table-column
        ><el-table-column prop="contribution" label="贡献"
          ><template #default="{ row }">{{
            formatMoney(row.contribution)
          }}</template></el-table-column
        >
      </el-table>
      <h4>资产类别及行业贡献（原币种金额）</h4>
      <p>行业缺少历史依据时单列UNKNOWN；旧原件未保存分类汇总时不补算。</p>
      <el-table
        :data="report.result.contributions.assetTypes || []"
        row-key="label"
        empty-text="原件未提供资产类别汇总"
      >
        <el-table-column prop="label" label="资产类别" /><el-table-column
          prop="contribution"
          label="贡献"
          ><template #default="{ row }">{{
            formatMoney(row.contribution)
          }}</template></el-table-column
        >
      </el-table>
      <el-table
        :data="report.result.contributions.industries || []"
        row-key="label"
        empty-text="原件未提供行业汇总"
      >
        <el-table-column prop="label" label="原行业" /><el-table-column
          prop="contribution"
          label="贡献"
          ><template #default="{ row }">{{
            formatMoney(row.contribution)
          }}</template></el-table-column
        >
      </el-table>
      <h4>成分行情表现与相关性</h4>
      <p>{{ report.result.componentMarketPerformance.diagnostic }}</p>
      <el-table :data="report.result.componentMarketPerformance.daily" row-key="tradeDate"
        ><el-table-column prop="tradeDate" label="原日期" /><el-table-column
          label="成分行情加权表现"
          ><template #default="s">{{ percent(s.row.value) }}</template></el-table-column
        ></el-table
      >
      <p>{{ report.result.componentMarketPerformance.correlation.reason }}</p>
      <el-table :data="report.result.componentMarketPerformance.correlation.pairs"
        ><el-table-column prop="left" label="标的1" /><el-table-column
          prop="right"
          label="标的2"
        /><el-table-column prop="sampleCount" label="共同样本" /><el-table-column label="相关系数"
          ><template #default="s">{{
            s.row.coefficient.value == null
              ? s.row.coefficient.reason
              : formatDecimal(s.row.coefficient.value)
          }}</template></el-table-column
        ></el-table
      >
    </div>
    <h4>P账户分析原件</h4>
    <el-table :data="history" row-key="id" @row-click="open"
      ><el-table-column prop="id" label="原件ID" /><el-table-column
        prop="fromDate"
        label="起始日" /><el-table-column prop="toDate" label="终止日" /><el-table-column
        prop="returnId"
        label="H原收益"
    /></el-table>
    <el-pagination
      v-model:current-page="historyPage"
      :page-size="20"
      :total="historyTotal"
      layout="total, prev, pager, next"
      @current-change="loadHistory"
    />
  </section>
</template>

<script setup lang="ts">
import { formatDecimal, formatMoney, formatNav, formatQuantity } from '/@/utils/investmentDisplay';
import { onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { getAccountReturns } from '/@/api/account/accountApi';
import {
  createAccountAnalysis,
  getAccountAnalysis,
  pageAccountAnalyses,
} from '/@/api/portfolio/portfolioApi';
import type { AccountReturnView } from '/@/types/account';
import type { AccountAnalysisReport, AnalysisMetric } from '/@/types/portfolio/accountAnalysis';
import { valuationPercent } from '/@/utils/portfolioValuation';

const props = defineProps<{ portfolioId: string; accountId: string }>();
const route = useRoute();
const router = useRouter();
const returns = ref<AccountReturnView[]>([]);
const history = ref<AccountAnalysisReport[]>([]);
const report = ref<AccountAnalysisReport | null>(null);
const returnPage = ref(1),
  returnTotal = ref(0),
  historyPage = ref(1),
  historyTotal = ref(0);
const error = ref(''),
  busy = ref(false);
let serial = 0,
  returnSerial = 0,
  historySerial = 0;
const ratio = (value?: string | null) => (value == null ? '不可用' : `${valuationPercent(value)}%`);
const percent = (value?: AnalysisMetric) =>
  value?.value == null ? value?.reason || '不可用' : ratio(value.value);

/** 原收益与历史各有响应代次，分页/身份切换后迟到响应不可覆盖。 */
async function loadReturns() {
  const n = ++returnSerial;
  try {
    const page = await getAccountReturns(props.accountId, returnPage.value);
    if (n === returnSerial) {
      returns.value = page.records;
      returnTotal.value = page.total;
    }
  } catch (failure) {
    if (n === returnSerial)
      error.value = failure instanceof Error ? failure.message : 'H原收益读取失败';
  }
}
async function loadHistory() {
  const n = ++historySerial;
  try {
    const page = await pageAccountAnalyses(props.portfolioId, historyPage.value);
    if (n === historySerial) {
      history.value = page.records;
      historyTotal.value = page.total;
    }
  } catch (failure) {
    if (n === historySerial)
      error.value = failure instanceof Error ? failure.message : 'P原分析历史读取失败';
  }
}
/** 显式提交原收益ID副本，失败保留上次成功原件及其区间。 */
async function analyze(returnId: string) {
  const n = ++serial;
  const id = props.portfolioId;
  busy.value = true;
  error.value = '';
  try {
    const value = await createAccountAnalysis(
      id,
      returnId,
      `account-analysis-${Date.now()}-${Math.random().toString(16).slice(2, 10)}`,
    );
    if (n !== serial) return;
    report.value = value;
    await router.replace({ query: { ...route.query, accountAnalysis: value.id } });
    void loadHistory();
  } catch (failure) {
    if (n === serial)
      error.value = `账户分析失败；保留上次成功原件：${
        failure instanceof Error ? failure.message : '服务暂不可用'
      }`;
  } finally {
    if (n === serial) busy.value = false;
  }
}
/** 记录编号可跨整页重载；只调用原件GET，不重算H/P。 */
async function open(row: Pick<AccountAnalysisReport, 'id'>) {
  const n = ++serial;
  busy.value = true;
  error.value = '';
  try {
    const value = await getAccountAnalysis(props.portfolioId, row.id);
    if (n !== serial) return;
    report.value = value;
    await router.replace({ query: { ...route.query, accountAnalysis: value.id } });
  } catch (failure) {
    if (n === serial) error.value = failure instanceof Error ? failure.message : '原件读取失败';
  } finally {
    if (n === serial) busy.value = false;
  }
}
watch(
  () => [props.portfolioId, props.accountId],
  () => {
    serial++;
    returnSerial++;
    historySerial++;
    returns.value = [];
    history.value = [];
    report.value = null;
    busy.value = false;
    error.value = '';
    returnPage.value = 1;
    historyPage.value = 1;
    returnTotal.value = 0;
    historyTotal.value = 0;
    void loadReturns();
    void loadHistory();
    if (typeof route.query.accountAnalysis === 'string')
      void open({ id: route.query.accountAnalysis });
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  serial++;
  returnSerial++;
  historySerial++;
});
watch(
  () => route.query.accountAnalysis,
  (id) => {
    if (typeof id === 'string' && id !== report.value?.id) void open({ id });
  },
);
</script>

<style scoped>
section {
  margin-top: 24px;
}
h4 {
  margin-top: 20px;
}
</style>
