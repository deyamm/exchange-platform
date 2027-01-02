<template>
  <section class="returns" data-testid="account-returns">
    <div class="workarea-title">
      <div>
        <h3>收益分析</h3>
        <p>区间收益包含首日收益</p>
      </div>
      <el-button :disabled="busy" @click="historyVisible = true">已保存报告</el-button>
    </div>
    <div class="analysis-controls">
      <div>
        <label>起始交易日</label
        ><el-input
          v-model="startDate"
          data-testid="return-start"
          placeholder="YYYY-MM-DD"
          :disabled="busy"
        />
      </div>
      <span class="date-separator">至</span>
      <div>
        <label>结束交易日</label
        ><el-input
          v-model="endDate"
          data-testid="return-end"
          placeholder="YYYY-MM-DD"
          :disabled="busy"
        />
      </div>
      <div class="control-actions">
        <el-button type="primary" :loading="busy" @click="calculate()">查询收益</el-button
        ><el-button :disabled="busy || loading" @click="reload">刷新</el-button>
        <el-button :disabled="busy || !detail || !!detail.id" @click="save">保存报告</el-button>
      </div>
    </div>
    <el-alert
      v-if="error"
      :title="error + (detail ? '；下方保留上次读取结果，当前有效性尚未确认' : '')"
      type="error"
      :closable="false"
    />
    <el-skeleton v-if="loading && !detail" :rows="5" animated />
    <div v-if="detail" data-testid="return-detail" class="result-region">
      <div class="result-heading">
        <div>
          <span class="eyebrow">收益结果</span>
          <h4>{{ detail.startDate }} 至 {{ detail.endDate }} · 账户收益</h4>
          <p>更新时间 {{ detail.createdAt }}</p>
        </div>
        <el-tag :type="detail.status === 'STALE' || error ? 'warning' : 'info'">{{
          error
            ? '有效性待确认'
            : detail.status === 'STALE'
            ? '依据已变化，待重算'
            : detail.id
            ? '已保存'
            : '当前查询'
        }}</el-tag>
      </div>
      <el-alert
        v-if="detail.diagnostic"
        :title="detail.diagnostic"
        type="warning"
        :closable="false"
      />
      <template v-if="result">
        <el-alert
          v-if="result.summary.diagnostic"
          :title="result.summary.diagnostic"
          type="warning"
          :closable="false"
        />
        <div class="result-metrics">
          <article class="lead-metric">
            <span>区间收益</span
            ><strong :class="pnlClass(result.summary.intervalReturn)">{{
              formatRatio(
                result.summary.status === 'AVAILABLE' ? result.summary.intervalReturn : null,
              )
            }}</strong>
          </article>
          <article>
            <span>期间投资盈亏（元）</span
            ><strong :class="pnlClass(result.summary.intervalInvestmentPnl)">{{
              formatMoney(result.summary.intervalInvestmentPnl)
            }}</strong>
          </article>
          <article>
            <span>期间净入金（元）</span
            ><strong>{{ formatMoney(result.summary.intervalNetFlow) }}</strong>
          </article>
          <article>
            <span>终点当前段累计收益</span
            ><strong>{{ formatRatio(result.summary.currentSegmentReturn) }}</strong>
          </article>
        </div>
        <div class="result-meta">
          <span
            >有效净值样本 <strong>{{ result.summary.validSamples }}</strong></span
          ><span>日终快照 / 份额法 / CNY</span><span>费用已包含在成本及已实现盈亏中</span>
        </div>
        <AccountReturnCharts :result="result" />
        <div class="daily-region">
          <div class="section-heading">
            <h4>逐日明细</h4>
            <span>累计收益从当前净值段初值 1 计算</span>
          </div>
          <el-tabs v-model="dailyGroup"
            ><el-tab-pane label="基础收益" name="base" /><el-tab-pane
              label="资产构成"
              name="assets" /><el-tab-pane label="盈亏分析" name="pnl" /><el-tab-pane
              label="核算依据"
              name="basis"
          /></el-tabs>
          <el-table :data="result.points" row-key="tradeDate" size="small" max-height="480">
            <el-table-column prop="tradeDate" label="交易日" width="110" fixed />
            <el-table-column label="状态 / 说明" min-width="210"
              ><template #default="s">{{ pointStatus(s.row) }}</template></el-table-column
            >
            <el-table-column v-if="dailyGroup === 'base'" prop="nav" label="净值" min-width="145"
              ><template #default="{ row }">{{ formatNav(row.nav) }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'base'"
              prop="dailyReturn"
              label="日收益"
              min-width="145"
              ><template #default="{ row }">{{
                formatRatio(row.dailyReturn)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'base'"
              prop="segmentReturn"
              label="当前段累计收益"
              min-width="145"
              ><template #default="{ row }">{{
                formatRatio(row.segmentReturn)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'assets'"
              prop="cash"
              label="现金（元）"
              min-width="110"
              ><template #default="{ row }">{{ formatMoney(row.cash) }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'assets'"
              prop="frozen"
              label="其中冻结（元）"
              min-width="120"
              ><template #default="{ row }">{{
                formatMoney(row.frozen)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'assets'"
              prop="marketValue"
              label="市值（元）"
              min-width="110"
              ><template #default="{ row }">{{
                formatMoney(row.marketValue)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'assets'"
              prop="totalAssets"
              label="总资产（元）"
              min-width="120"
              ><template #default="{ row }">{{
                formatMoney(row.totalAssets)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'assets'"
              prop="netContributions"
              label="累计净投入（含初始）"
              min-width="165"
              ><template #default="{ row }">{{
                formatMoney(row.netContributions)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'pnl'"
              prop="investmentPnl"
              label="累计投资盈亏（元）"
              min-width="155"
              ><template #default="{ row }">{{
                formatMoney(row.investmentPnl)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'pnl'"
              prop="realizedPnl"
              label="已实现盈亏（元）"
              min-width="140"
              ><template #default="{ row }">{{
                formatMoney(row.realizedPnl)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'pnl'"
              prop="unrealizedPnl"
              label="未实现盈亏（元）"
              min-width="140"
              ><template #default="{ row }">{{
                formatMoney(row.unrealizedPnl)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'pnl'"
              prop="dividends"
              label="累计分红（元）"
              min-width="125"
              ><template #default="{ row }">{{
                formatMoney(row.dividends)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'pnl'"
              prop="fees"
              label="累计费用（元）"
              min-width="125"
              ><template #default="{ row }">{{ formatMoney(row.fees) }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'basis'"
              prop="segment"
              label="净值段"
              width="75"
            />
            <el-table-column
              v-if="dailyGroup === 'basis'"
              prop="reconciliationDifference"
              label="构成核对差额（元）"
              min-width="150"
              ><template #default="{ row }">{{
                formatMoney(row.reconciliationDifference)
              }}</template></el-table-column
            >
            <el-table-column
              v-if="dailyGroup === 'basis'"
              prop="shares"
              label="资金份额"
              min-width="180"
              ><template #default="{ row }">{{
                formatQuantity(row.shares)
              }}</template></el-table-column
            >
          </el-table>
        </div>
      </template>
      <el-alert
        v-else
        title="已保存结果格式不可识别，计算依据仍可查看"
        type="error"
        :closable="false"
      />
      <details class="evidence">
        <summary>查看计算依据</summary>
        <h4>原始输入</h4>
        <pre>{{ detail.inputJson }}</pre>
        <h4>保存结果</h4>
        <pre>{{ detail.resultJson }}</pre>
      </details>
    </div>
    <el-empty v-else-if="!loading" description="暂无日终收益" :image-size="80"
      ><el-button @click="historyVisible = true">查看已保存报告</el-button></el-empty
    >
    <el-drawer v-model="historyVisible" title="已保存收益报告" size="min(1080px, 96vw)"
      ><p class="history-note"></p>
      <el-table
        :data="rows"
        row-key="id"
        v-loading="loading"
        empty-text="暂无已保存收益记录"
        @row-click="open"
      >
        <el-table-column prop="startDate" label="开始日期" width="120" />
        <el-table-column prop="endDate" label="结束日期" width="120" />
        <el-table-column prop="createdAt" label="计算时间" min-width="200" />
        <el-table-column label="依据状态" min-width="140">
          <template #default="s">{{
            s.row.status === 'STALE' ? '源已变化，待重算' : '历史结果可查'
          }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110">
          <template #default="s"
            ><el-button link type="primary" :disabled="busy" @click.stop="open(s.row)"
              >查看收益</el-button
            ></template
          >
        </el-table-column>
      </el-table>
      <el-pagination
        v-model:current-page="pageNo"
        :page-size="20"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="load()"
      />
    </el-drawer>
  </section>
</template>

<script setup lang="ts">
import { formatMoney, formatNav, formatQuantity, formatRatio } from '/@/utils/investmentDisplay';
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import AccountReturnCharts from './AccountReturnCharts.vue';
import { readReturnResult, pnlClass } from '/@/utils/accountPresentation';
import {
  calculateAccountReturns,
  queryAccountReturns,
  getAccountReturn,
  getAccountReturns,
} from '/@/api/account/accountApi';
import type { AccountReturnPoint, AccountReturnView } from '/@/types/account';

const props = defineProps<{ accountId: string; refreshToken?: number }>();
const emit = defineEmits<{ (e: 'changed'): void }>();
const historyVisible = ref(false);
const dailyGroup = ref('base');
const startDate = ref('');
const endDate = ref('');
const rows = ref<AccountReturnView[]>([]);
const detail = ref<AccountReturnView | null>(null);
const result = computed(() => readReturnResult(detail.value?.resultJson));
const pageNo = ref(1);
const total = ref(0);
const loading = ref(false);
const busy = ref(false);
const error = ref('');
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
      INCONSISTENT: '账务未核对',
      SEGMENT_ENDED: '净值段结束',
    }[point.status]
  );
}

/** 已保存结果在失败后仍保留，只补充操作失败说明。 */
function message(failure: unknown) {
  return failure instanceof Error ? failure.message : '收益操作失败，请重试';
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

/** 回看只查询指定已保存结果，用户输入区间不会重写已显示结果的标签。 */
async function open(row: AccountReturnView) {
  if (busy.value || !row.id) return;
  const serial = ++detailSerial;
  const epoch = generation;
  try {
    const value = await getAccountReturn(props.accountId, row.id);
    if (epoch !== generation || serial !== detailSerial) return;
    detail.value = value;
    historyVisible.value = false;
    error.value = '';
  } catch (failure) {
    if (epoch === generation && serial === detailSerial) error.value = message(failure);
  }
}

/** 默认读取日终区间，保持日期控件与显示结果一致。 */
async function latest() {
  const epoch = generation;
  const serial = ++detailSerial;
  try {
    const value = await queryAccountReturns(props.accountId);
    if (epoch !== generation || serial !== detailSerial) return;
    detail.value = value;
    startDate.value = value?.startDate || '';
    endDate.value = value?.endDate || '';
  } catch (failure) {
    if (epoch === generation && serial === detailSerial) error.value = message(failure);
  }
}

/** 当前查询刷新所显示区间，历史报告仍按编号回看。 */
async function reload() {
  if (detail.value?.id) await open(detail.value);
  else if (detail.value) await calculate(detail.value.startDate, detail.value.endDate);
  else await latest();
}

/** 查询区间不新增报告，输入修改不会重写已展示区间。 */
async function calculate(selectedStart?: string, selectedEnd?: string) {
  if (busy.value) return;
  const start = selectedStart || startDate.value.trim();
  const end = selectedEnd || endDate.value.trim();
  if (![start, end].every((value) => /^\d{4}-\d{2}-\d{2}$/.test(value)) || start > end) {
    error.value = '请选择有效起止交易日';
    return;
  }
  const epoch = generation;
  const serial = ++detailSerial;
  busy.value = true;
  error.value = '';
  try {
    const value = await queryAccountReturns(props.accountId, start, end);
    if (epoch === generation && serial === detailSerial) detail.value = value;
  } catch (failure) {
    if (epoch === generation && serial === detailSerial) error.value = message(failure);
  } finally {
    if (epoch === generation && serial === detailSerial) busy.value = false;
  }
}

/** 丢响应/重载后重用未决请求身份，成功后才允许创建新的显式计算。 */
async function save() {
  if (busy.value || !detail.value) return;
  const start = detail.value.startDate;
  const end = detail.value.endDate;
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
      expectedResult: JSON.parse(detail.value.resultJson!),
    });
    localStorage.removeItem(key);
    if (epoch !== generation) return;
    detail.value = value;
    pageNo.value = 1;
    await load();
    if (epoch === generation) emit('changed');
  } catch (failure) {
    if (epoch === generation) error.value = message(failure);
  } finally {
    if (epoch === generation) busy.value = false;
  }
}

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
    historyVisible.value = false;
    dailyGroup.value = 'base';
    void latest();
    void load();
  },
  { immediate: true },
);

const refreshPending = ref(false);
watch(
  () => props.refreshToken,
  () => {
    if (busy.value) refreshPending.value = true;
    else void reload();
  },
);
watch(busy, (value) => {
  if (!value && refreshPending.value) {
    refreshPending.value = false;
    void reload();
  }
});

/** 离开时失效所有请求。 */
onBeforeUnmount(() => {
  generation++;
  listSerial++;
  detailSerial++;
});
</script>

<style scoped>
.returns {
  display: grid;
  gap: 20px;
  min-width: 0;
}
.workarea-title,
.result-heading,
.section-heading {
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
p,
.history-note {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.8;
  margin-top: 6px;
}
.analysis-controls {
  display: flex;
  align-items: flex-end;
  flex-wrap: wrap;
  gap: 12px;
  background: var(--el-fill-color-light);
  padding: 18px;
  border-radius: 10px;
}
.analysis-controls label {
  display: block;
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--el-text-color-regular);
}
.analysis-controls .el-input {
  width: 200px;
}
.date-separator {
  line-height: 32px;
  color: var(--el-text-color-secondary);
}
.control-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.control-actions .el-button {
  margin-left: 0;
}
.result-region {
  display: grid;
  gap: 20px;
}
.eyebrow {
  font-size: 11px;
  letter-spacing: 1px;
  color: var(--el-color-primary);
}
.result-heading h4 {
  font-size: 18px;
  margin-top: 8px;
}
.result-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}
.result-metrics article {
  padding: 20px;
  background: var(--el-fill-color-light);
  border-radius: 10px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
}
.result-metrics .lead-metric {
  background: #edf4ff;
}
.result-metrics span {
  font-size: 12px;
  color: var(--el-text-color-regular);
}
.result-metrics strong {
  font-size: 24px;
  overflow-wrap: anywhere;
  font-variant-numeric: tabular-nums;
}
.result-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 12px 24px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.daily-region {
  padding: 18px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  min-width: 0;
}
.section-heading span {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.evidence {
  border-top: 1px solid var(--el-border-color-lighter);
  padding-top: 18px;
}
summary {
  cursor: pointer;
  color: var(--el-color-primary);
  font-size: 13px;
}
.evidence h4 {
  margin-top: 18px;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 360px;
  overflow: auto;
  background: var(--el-fill-color-light);
  border-radius: 8px;
  padding: 14px;
  font-size: 12px;
  line-height: 1.7;
}
.history-note {
  margin-bottom: 18px;
}
.gain {
  color: #d44848;
}
.loss {
  color: #21936a;
}
@media (max-width: 1100px) {
  .result-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 600px) {
  .result-metrics {
    grid-template-columns: minmax(0, 1fr);
  }
  .analysis-controls .el-input {
    width: 160px;
  }
}
</style>
