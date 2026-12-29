<template>
  <section class="returns" data-testid="account-returns">
    <el-divider content-position="left">账户收益</el-divider>
    <p>区间以起止交易日日终为端点。资金出入不计收益，缺失估值和净值段断点不连接。</p>
    <div class="controls">
      <el-input
        v-model="startDate"
        data-testid="return-start"
        placeholder="起始交易日 YYYY-MM-DD"
        :disabled="busy"
      />
      <el-input
        v-model="endDate"
        data-testid="return-end"
        placeholder="结束交易日 YYYY-MM-DD"
        :disabled="busy"
      />
      <el-button type="primary" :loading="busy" @click="calculate">计算并保存收益</el-button>
      <el-button :disabled="busy || loading" @click="reload">重载原收益</el-button>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-table :data="rows" row-key="id" v-loading="loading" @row-click="open">
      <el-table-column prop="startDate" label="起点日终" width="120" />
      <el-table-column prop="endDate" label="终点日终" width="120" />
      <el-table-column prop="createdAt" label="计算时间" min-width="200" />
      <el-table-column label="依据状态" min-width="140">
        <template #default="s">{{
          s.row.status === 'STALE' ? '源已变化，待重算' : '原结果可查'
        }}</template>
      </el-table-column>
      <el-table-column label="操作" width="110">
        <template #default="s"
          ><el-button link type="primary" :disabled="busy" @click.stop="open(s.row)"
            >查看原收益</el-button
          ></template
        >
      </el-table-column>
    </el-table>
    <el-pagination
      v-model:current-page="pageNo"
      :page-size="20"
      :total="total"
      layout="total, prev, pager, next"
      @current-change="load"
    />
    <div v-if="detail && result" data-testid="return-detail">
      <h4>{{ detail.startDate }} 至 {{ detail.endDate }} · 原账户收益</h4>
      <el-alert
        v-if="detail.diagnostic"
        :title="detail.diagnostic"
        type="warning"
        :closable="false"
      />
      <el-alert
        v-if="result.summary.diagnostic"
        :title="result.summary.diagnostic"
        type="warning"
        :closable="false"
      />
      <el-descriptions :column="3" border>
        <el-descriptions-item label="区间收益">{{
          formatRatio(result.summary.intervalReturn)
        }}</el-descriptions-item>
        <el-descriptions-item label="期间净入金（元）">{{
          formatMoney(result.summary.intervalNetFlow)
        }}</el-descriptions-item>
        <el-descriptions-item label="期间投资盈亏（元）">{{
          formatMoney(result.summary.intervalInvestmentPnl)
        }}</el-descriptions-item>
        <el-descriptions-item label="终点当前段累计收益">{{
          formatRatio(result.summary.currentSegmentReturn)
        }}</el-descriptions-item>
        <el-descriptions-item label="有效净值样本">{{
          result.summary.validSamples
        }}</el-descriptions-item>
        <el-descriptions-item label="估值口径">日终原快照 / 份额法 / CNY</el-descriptions-item>
      </el-descriptions>
      <p>累计收益从当前净值段初值 1 计算；费用已包含在成本及已实现盈亏中。</p>
      <div ref="navChart" class="chart" data-testid="return-chart" />
      <el-table :data="result.points" row-key="tradeDate" size="small">
        <el-table-column prop="tradeDate" label="交易日" width="110" fixed />
        <el-table-column label="状态 / 说明" min-width="210"
          ><template #default="s">{{ pointStatus(s.row) }}</template></el-table-column
        >
        <el-table-column prop="segment" label="净值段" width="75" />
        <el-table-column prop="cash" label="现金（元）" min-width="110"
          ><template #default="{ row }">{{ formatMoney(row.cash) }}</template></el-table-column
        >
        <el-table-column prop="frozen" label="其中冻结（元）" min-width="120"
          ><template #default="{ row }">{{ formatMoney(row.frozen) }}</template></el-table-column
        >
        <el-table-column prop="marketValue" label="市值（元）" min-width="110"
          ><template #default="{ row }">{{
            formatMoney(row.marketValue)
          }}</template></el-table-column
        >
        <el-table-column prop="totalAssets" label="总资产（元）" min-width="120"
          ><template #default="{ row }">{{
            formatMoney(row.totalAssets)
          }}</template></el-table-column
        >
        <el-table-column prop="netContributions" label="累计净投入（含初始）" min-width="165"
          ><template #default="{ row }">{{
            formatMoney(row.netContributions)
          }}</template></el-table-column
        >
        <el-table-column prop="investmentPnl" label="累计投资盈亏（元）" min-width="155"
          ><template #default="{ row }">{{
            formatMoney(row.investmentPnl)
          }}</template></el-table-column
        >
        <el-table-column prop="realizedPnl" label="已实现盈亏（元）" min-width="140"
          ><template #default="{ row }">{{
            formatMoney(row.realizedPnl)
          }}</template></el-table-column
        >
        <el-table-column prop="unrealizedPnl" label="未实现盈亏（元）" min-width="140"
          ><template #default="{ row }">{{
            formatMoney(row.unrealizedPnl)
          }}</template></el-table-column
        >
        <el-table-column prop="dividends" label="累计分红（元）" min-width="125"
          ><template #default="{ row }">{{ formatMoney(row.dividends) }}</template></el-table-column
        >
        <el-table-column prop="fees" label="累计费用（元）" min-width="125"
          ><template #default="{ row }">{{ formatMoney(row.fees) }}</template></el-table-column
        >
        <el-table-column prop="reconciliationDifference" label="构成核对差额（元）" min-width="150"
          ><template #default="{ row }">{{
            formatMoney(row.reconciliationDifference)
          }}</template></el-table-column
        >
        <el-table-column prop="shares" label="原资金份额" min-width="220"
          ><template #default="{ row }">{{ formatQuantity(row.shares) }}</template></el-table-column
        >
        <el-table-column prop="nav" label="净值" min-width="215"
          ><template #default="{ row }">{{ formatNav(row.nav) }}</template></el-table-column
        >
        <el-table-column prop="dailyReturn" label="日收益" min-width="215"
          ><template #default="{ row }">{{
            formatRatio(row.dailyReturn)
          }}</template></el-table-column
        >
        <el-table-column prop="segmentReturn" label="当前段累计收益" min-width="215"
          ><template #default="{ row }">{{
            formatRatio(row.segmentReturn)
          }}</template></el-table-column
        >
      </el-table>
      <h4>可选基准</h4>
      <p v-if="result.benchmark.status !== 'AVAILABLE'" data-testid="return-benchmark-diagnostic">
        {{ result.benchmark.diagnostic || '基准比较不可用' }}
      </p>
      <template v-else>
        <p>
          {{ result.benchmark.name }} · {{ result.benchmark.code }} ·
          {{ result.benchmark.seriesType }} / {{ result.benchmark.returnBasis }}
        </p>
        <p>
          共同有效日期 {{ result.benchmark.commonDates[0] }} 至
          {{ result.benchmark.commonDates[result.benchmark.commonDates.length - 1] }}，共
          {{ result.benchmark.commonDates.length }} 日，同起点归一为 1。
        </p>
        <p>
          共同区间账户收益：{{ formatRatio(result.benchmark.accountReturn) }}；基准收益：{{
            formatRatio(result.benchmark.benchmarkReturn)
          }}；超额收益：{{ formatRatio(result.benchmark.excessReturn) }}。
        </p>
        <div ref="benchmarkChart" class="chart" />
      </template>
      <details>
        <summary>查看原计算依据</summary>
        <pre>{{ detail.inputJson }}</pre>
        <pre>{{ detail.resultJson }}</pre>
      </details>
    </div>
  </section>
</template>

<script setup lang="ts">
import { formatMoney, formatNav, formatQuantity, formatRatio } from '/@/utils/investmentDisplay';
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue';
import * as echarts from 'echarts';
import {
  calculateAccountReturns,
  getAccountReturn,
  getAccountReturns,
} from '/@/api/account/accountApi';
import type { AccountReturnPoint, AccountReturnResult, AccountReturnView } from '/@/types/account';

const props = defineProps<{ accountId: string }>();
const startDate = ref('');
const endDate = ref('');
const rows = ref<AccountReturnView[]>([]);
const detail = ref<AccountReturnView | null>(null);
const result = computed<AccountReturnResult | null>(() => {
  if (!detail.value?.resultJson) return null;
  const value: unknown = JSON.parse(detail.value.resultJson);
  if (
    !value ||
    typeof value !== 'object' ||
    !('schemaVersion' in value) ||
    value.schemaVersion !== 1 ||
    !('points' in value) ||
    !Array.isArray(value.points) ||
    !('summary' in value) ||
    !('benchmark' in value)
  )
    return null;
  return value as AccountReturnResult;
});
const pageNo = ref(1);
const total = ref(0);
const loading = ref(false);
const busy = ref(false);
const error = ref('');
const navChart = ref<HTMLElement>();
const benchmarkChart = ref<HTMLElement>();
let chart: echarts.ECharts | undefined;
let comparison: echarts.ECharts | undefined;
let generation = 0;
let listSerial = 0;
let detailSerial = 0;

/** 业务异常解释优先于技术状态。 */
function pointStatus(point: AccountReturnPoint) {
  return (
    point.diagnostic ||
    {
      VALID: '有效',
      MISSING: '缺少快照',
      INVALIDATED: '快照待复核',
      INCONSISTENT: '原账未核对',
      SEGMENT_ENDED: '净值段结束',
    }[point.status]
  );
}

/** 原结果在失败后仍保留，只补充操作失败说明。 */
function message(failure: unknown) {
  return failure instanceof Error ? failure.message : '收益操作失败，请重试';
}

/** 只有绘图坐标转Number；正式金额和收益不在浏览器计算。 */
async function draw() {
  await nextTick();
  chart?.dispose();
  comparison?.dispose();
  chart = undefined;
  comparison = undefined;
  const value = result.value;
  if (!value || !navChart.value) return;
  chart = echarts.init(navChart.value);
  const blocks = [
    ...new Set(
      value.points.map((point) => point.block).filter((block): block is number => block !== null),
    ),
  ];
  chart.setOption({
    tooltip: { trigger: 'axis', valueFormatter: (value: unknown) => formatNav(String(value)) },
    legend: {},
    xAxis: { type: 'category', data: value.points.map((point) => point.tradeDate) },
    yAxis: {
      type: 'value',
      scale: true,
      axisLabel: { formatter: (value: number) => formatNav(value) },
    },
    series: blocks.map((block) => ({
      name: `有效区间 ${block}`,
      type: 'line',
      connectNulls: false,
      data: value.points.map((point) =>
        point.block === block && point.nav !== null ? Number(point.nav) : null,
      ),
    })),
  });
  if (value.benchmark.status === 'AVAILABLE' && benchmarkChart.value) {
    comparison = echarts.init(benchmarkChart.value);
    comparison.setOption({
      tooltip: { trigger: 'axis', valueFormatter: (value: unknown) => formatNav(String(value)) },
      legend: {},
      xAxis: { type: 'category', data: value.benchmark.points.map((point) => point.tradeDate) },
      yAxis: {
        type: 'value',
        scale: true,
        axisLabel: { formatter: (value: number) => formatNav(value) },
      },
      series: [
        {
          name: '账户（共同区间）',
          type: 'line',
          data: value.benchmark.points.map((point) => Number(point.accountNav)),
        },
        {
          name: '基准',
          type: 'line',
          data: value.benchmark.points.map((point) => Number(point.benchmarkNav)),
        },
      ],
    });
  }
}

/** 列表查询有独立序号，迟到的原账户响应不得覆盖新选择。 */
async function load() {
  const serial = ++listSerial;
  const epoch = generation;
  loading.value = true;
  try {
    const value = await getAccountReturns(props.accountId, pageNo.value);
    if (epoch !== generation || serial !== listSerial) return;
    rows.value = value.records;
    total.value = value.total;
  } catch (failure) {
    if (epoch === generation && serial === listSerial) error.value = message(failure);
  } finally {
    if (epoch === generation && serial === listSerial) loading.value = false;
  }
}

/** 回看只查询指定原结果，用户输入区间不会重写已显示结果的标签。 */
async function open(row: AccountReturnView) {
  if (busy.value) return;
  const serial = ++detailSerial;
  const epoch = generation;
  try {
    const value = await getAccountReturn(props.accountId, row.id);
    if (epoch !== generation || serial !== detailSerial) return;
    detail.value = value;
    error.value = '';
  } catch (failure) {
    if (epoch === generation && serial === detailSerial) error.value = message(failure);
  }
}

/** 明确重载原结果和源有效性，不隐式计算。 */
function reload() {
  error.value = '';
  void load();
  if (detail.value) void open(detail.value);
}

/** 丢响应/重载后重用未决请求身份，成功后才允许创建新的显式计算。 */
async function calculate() {
  if (busy.value) return;
  const start = startDate.value.trim();
  const end = endDate.value.trim();
  if (![start, end].every((value) => /^\d{4}-\d{2}-\d{2}$/.test(value)) || start > end) {
    error.value = '请填写有效起止交易日，格式为 YYYY-MM-DD';
    return;
  }
  const epoch = generation;
  const accountId = props.accountId;
  const key = 'h-return:' + JSON.stringify([accountId, start, end]);
  busy.value = true;
  detailSerial++;
  error.value = '';
  try {
    const eventId = localStorage.getItem(key) || crypto.randomUUID();
    localStorage.setItem(key, eventId);
    const value = await calculateAccountReturns(accountId, {
      eventId,
      startDate: start,
      endDate: end,
    });
    localStorage.removeItem(key);
    if (epoch !== generation) return;
    detail.value = value;
    pageNo.value = 1;
    await load();
  } catch (failure) {
    if (epoch === generation) error.value = message(failure);
  } finally {
    if (epoch === generation) busy.value = false;
  }
}

watch(detail, () => {
  void draw();
});
watch(
  () => props.accountId,
  () => {
    generation++;
    listSerial++;
    detailSerial++;
    rows.value = [];
    detail.value = null;
    startDate.value = '';
    endDate.value = '';
    error.value = '';
    busy.value = false;
    pageNo.value = 1;
    void load();
  },
  { immediate: true },
);

/** 离开或切换账户面板时失效所有请求并释放ECharts资源。 */
onBeforeUnmount(() => {
  generation++;
  listSerial++;
  detailSerial++;
  chart?.dispose();
  comparison?.dispose();
});
</script>

<style scoped>
.returns {
  margin-top: 24px;
}
.controls {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin: 14px 0;
}
.controls .el-input {
  width: 250px;
}
.chart {
  height: 300px;
  width: 100%;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 300px;
  overflow: auto;
}
</style>
