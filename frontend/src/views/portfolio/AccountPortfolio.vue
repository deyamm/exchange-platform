<template>
  <section data-testid="account-portfolio">
    <el-divider content-position="left">H账户资产（只读）</el-divider>
    <p>当前账务、原日终与原收益各按自身日期展示；配置权重及偏离无账户配置依据。</p>
    <el-button @click="refreshAll">刷新原事实</el-button>
    <el-button
      link
      type="primary"
      @click="router.push({ path: '/account', query: { account: accountId } })"
    >
      查看H原账户
    </el-button>
    <el-alert v-if="error" type="error" :title="error" :closable="false" />
    <template v-if="detail">
      <el-alert type="info" :title="detail.diagnostic" :closable="false" />
      <el-descriptions :column="2" border v-loading="loading">
        <el-descriptions-item label="H原账户ID">{{ accountId }}</el-descriptions-item>
        <el-descriptions-item label="账务时点 / 修订"
          >{{ detail.source.account.businessTime }} /
          {{ detail.source.account.version }}</el-descriptions-item
        >
        <el-descriptions-item label="现金 / 冻结（元）"
          >{{ formatMoney(detail.source.account.cash) }} /
          {{ formatMoney(detail.source.account.frozen) }}</el-descriptions-item
        >
        <el-descriptions-item label="份额">{{
          formatQuantity(detail.source.account.shares)
        }}</el-descriptions-item>
        <el-descriptions-item label="当前总资产（元）">{{
          detail.currentTotalAssets === null
            ? '未知：无同修订有效估值'
            : formatMoney(detail.currentTotalAssets)
        }}</el-descriptions-item>
        <el-descriptions-item label="当前权重价格日期">{{
          detail.valuationDate || '无日终价格依据'
        }}</el-descriptions-item>
        <el-descriptions-item label="当前现金权重">{{
          weight(detail.currentCashWeight)
        }}</el-descriptions-item>
        <el-descriptions-item label="管理方式 / 固定版本"
          >{{ detail.source.account.managementMode }} /
          {{ detail.source.strategyVersion || '未关联' }}</el-descriptions-item
        >
        <el-descriptions-item label="原策略ID">{{
          detail.source.strategyId || '未关联'
        }}</el-descriptions-item>
        <el-descriptions-item label="固定版本ID">{{
          detail.source.strategyVersionId || '未关联'
        }}</el-descriptions-item>
      </el-descriptions>
      <el-table :data="detail.positions.records" row-key="assetCode" v-loading="loading">
        <el-table-column prop="assetCode" label="股票" min-width="120" />
        <el-table-column prop="quantity" label="实际数量" min-width="120"
          ><template #default="{ row }">{{
            formatQuantity(row.quantity)
          }}</template></el-table-column
        >
        <el-table-column prop="frozenQuantity" label="冻结数量" min-width="110"
          ><template #default="{ row }">{{
            formatQuantity(row.frozenQuantity)
          }}</template></el-table-column
        >
        <el-table-column prop="averageCost" label="平均成本" min-width="130"
          ><template #default="{ row }">{{
            formatPrice(row.averageCost)
          }}</template></el-table-column
        >
        <el-table-column prop="remainingCost" label="剩余成本（元）" min-width="130" />
        <el-table-column label="当前市值（元）" min-width="140"
          ><template #default="s">{{ formatMoney(s.row.marketValue) }}</template></el-table-column
        >
        <el-table-column label="当前权重" min-width="125"
          ><template #default="s">{{ weight(s.row.weight) }}</template></el-table-column
        >
      </el-table>
      <el-pagination
        v-model:current-page="positionPage"
        :page-size="20"
        :total="detail.positions.total"
        layout="total, prev, pager, next"
        @current-change="loadSource"
      />
      <p v-if="detail.source.valuationUnavailableReason">
        {{ detail.source.valuationUnavailableReason }}
      </p>
      <p v-else>
        H原净值：{{ formatNav(detail.source.netValue) }} · 原日终：{{
          detail.source.latestSnapshot?.tradeDate
        }}
        · 原收益ID：{{ detail.source.returnId }}
      </p>
    </template>
    <h3>H原日终历史</h3>
    <el-alert v-if="historyError" type="error" :title="historyError" :closable="false" />
    <el-table :data="history" row-key="id" v-loading="historyLoading">
      <el-table-column prop="tradeDate" label="交易日" width="120" />
      <el-table-column prop="revision" label="原修订" width="80" />
      <el-table-column prop="status" label="有效性" min-width="120" />
      <el-table-column prop="totalAssets" label="原总资产（元）" min-width="140"
        ><template #default="{ row }">{{ formatMoney(row.totalAssets) }}</template></el-table-column
      >
      <el-table-column label="原ID详情" min-width="150"
        ><template #default="s"
          ><el-button link @click="openSnapshot(s.row.id)">查看原快照</el-button></template
        ></el-table-column
      >
    </el-table>
    <el-pagination
      v-model:current-page="historyPage"
      :page-size="20"
      :total="historyTotal"
      layout="total, prev, pager, next"
      @current-change="loadHistory"
    />
    <el-alert v-if="originalError" type="error" :title="originalError" :closable="false" />
    <div v-if="original" data-testid="account-portfolio-original" v-loading="originalLoading">
      <h4>{{ original.tradeDate }} · 修订 {{ original.revision }} · {{ original.status }}</h4>
      <p>
        原快照ID：{{ original.id }} · 原账务修订：{{ original.accountVersion }} · 形成于
        {{ original.formedAt }}
      </p>
      <p>
        现金 {{ formatMoney(original.cash) }} / 市值 {{ formatMoney(original.marketValue) }} /
        总资产 {{ formatMoney(original.totalAssets) }} 元
      </p>
      <el-table :data="original.positions" row-key="assetCode">
        <el-table-column prop="assetCode" label="股票" />
        <el-table-column prop="quantity" label="原数量"
          ><template #default="{ row }">{{
            formatQuantity(row.quantity)
          }}</template></el-table-column
        >
        <el-table-column prop="price" label="原价格"
          ><template #default="{ row }">{{ formatPrice(row.price) }}</template></el-table-column
        >
        <el-table-column prop="sourceDate" label="原价格日期" />
        <el-table-column prop="marketValue" label="原市值（元）"
          ><template #default="{ row }">{{
            formatMoney(row.marketValue)
          }}</template></el-table-column
        >
      </el-table>
      <details>
        <summary>H原输入与依据</summary>
        <pre>{{ original.basisJson }}</pre>
      </details>
    </div>
  </section>
</template>

<script setup lang="ts">
import { formatMoney, formatNav, formatPrice, formatQuantity } from '/@/utils/investmentDisplay';
import { onBeforeUnmount, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { getAccountPortfolio } from '/@/api/portfolio/portfolioApi';
import { getAccountSnapshot, getAccountSnapshots } from '/@/api/account/accountApi';
import type { AccountPortfolioDetail } from '/@/types/portfolio';
import type { AccountSnapshotView } from '/@/types/account';
import { valuationPercent } from '/@/utils/portfolioValuation';

/** 只读账户组件不挂载H/P的任何写入、估值或重算控件。 */
const props = defineProps<{ portfolioId: string; accountId: string }>();
const emit = defineEmits<{ (event: 'changed'): void }>();
const router = useRouter();
const detail = ref<AccountPortfolioDetail | null>(null);
const history = ref<AccountSnapshotView[]>([]);
const original = ref<AccountSnapshotView | null>(null);
const positionPage = ref(1);
const historyPage = ref(1);
const historyTotal = ref(0);
const loading = ref(false);
const historyLoading = ref(false);
const originalLoading = ref(false);
const error = ref('');
const historyError = ref('');
const originalError = ref('');
let sourceSerial = 0;
let historySerial = 0;
let originalSerial = 0;

/** 空权重保留未知；仅对明确归一比例进行一次展示转换。 */
function weight(value: string | null) {
  return value === null ? '未知' : `${valuationPercent(value)}%`;
}

/** 持仓分页的迟到响应不能覆盖新账户或新页的资产。 */
async function loadSource() {
  const serial = ++sourceSerial;
  loading.value = true;
  error.value = '';
  try {
    const value = await getAccountPortfolio(props.portfolioId, positionPage.value);
    if (serial === sourceSerial) detail.value = value;
  } catch (failure) {
    if (serial === sourceSerial)
      error.value = failure instanceof Error ? failure.message : 'H资产投影读取失败';
  } finally {
    if (serial === sourceSerial) loading.value = false;
  }
}

/** 原历史独立加载；当前来源失败不能遮蔽已保存快照。 */
async function loadHistory() {
  const serial = ++historySerial;
  historyLoading.value = true;
  historyError.value = '';
  try {
    const page = await getAccountSnapshots(props.accountId, '', historyPage.value);
    if (serial !== historySerial) return;
    history.value = page.records;
    historyTotal.value = page.total;
  } catch (failure) {
    if (serial === historySerial)
      historyError.value = failure instanceof Error ? failure.message : 'H原日终历史读取失败';
  } finally {
    if (serial === historySerial) historyLoading.value = false;
  }
}

/** 按H原ID读取，不取当前行情；选择另一原件时立即清空上一个原件。 */
async function openSnapshot(id: string) {
  const serial = ++originalSerial;
  original.value = null;
  originalLoading.value = true;
  originalError.value = '';
  try {
    const value = await getAccountSnapshot(props.accountId, id);
    if (serial === originalSerial) original.value = value;
  } catch (failure) {
    if (serial === originalSerial)
      originalError.value = failure instanceof Error ? failure.message : 'H原快照读取失败';
  } finally {
    if (serial === originalSerial) originalLoading.value = false;
  }
}

/** 刷新并行原读互不遮蔽，也不触发显式写入。 */
function refresh() {
  void loadSource();
  void loadHistory();
}

/** 显式刷新同时更新统一页头的H资料、状态和原净值摘要。 */
function refreshAll() {
  emit('changed');
  refresh();
}

watch(
  () => [props.portfolioId, props.accountId],
  () => {
    sourceSerial++;
    historySerial++;
    originalSerial++;
    detail.value = null;
    history.value = [];
    historyTotal.value = 0;
    original.value = null;
    originalLoading.value = false;
    originalError.value = '';
    positionPage.value = 1;
    historyPage.value = 1;
    refresh();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  sourceSerial++;
  historySerial++;
  originalSerial++;
});
</script>

<style scoped>
section {
  margin-top: 20px;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
