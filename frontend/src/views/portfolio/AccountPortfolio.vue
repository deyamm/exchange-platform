<template>
  <section class="account-portfolio" data-testid="account-portfolio">
    <div class="section-toolbar">
      <h3>账户资产</h3>
      <div class="toolbar-actions">
        <el-button :loading="loading || historyLoading" @click="refreshAll">刷新记录</el-button>
        <el-button
          type="primary"
          plain
          @click="router.push({ path: '/account', query: { account: accountId } })"
        >
          查看账户
        </el-button>
      </div>
    </div>
    <el-alert
      v-if="error"
      type="error"
      :title="accountMessage(error)"
      :closable="false"
      show-icon
    />
    <div v-loading="loading" class="asset-summary">
      <template v-if="detail">
        <div class="metric-grid">
          <div class="metric-card featured">
            <span>总资产（元）</span>
            <strong>{{ formatMoney(detail.currentTotalAssets) }}</strong>
            <small>估值日期 {{ detail.valuationDate || '暂无' }}</small>
          </div>
          <div class="metric-card">
            <span>现金余额（元）</span>
            <strong>{{ formatMoney(detail.source.account.cash) }}</strong>
            <small>冻结 {{ formatMoney(detail.source.account.frozen) }} 元</small>
          </div>
          <div class="metric-card">
            <span>账户净值</span>
            <strong>{{ formatNav(detail.source.netValue) }}</strong>
            <small>{{ detail.source.latestSnapshot?.tradeDate || '暂无净值记录' }}</small>
          </div>
          <div class="metric-card">
            <span>现金占比</span>
            <strong>{{ weight(detail.currentCashWeight) }}</strong>
            <small>账户份额 {{ formatQuantity(detail.source.account.shares) }}</small>
          </div>
        </div>
        <p v-if="detail.currentTotalAssets === null" class="status-note">
          {{ accountMessage(detail.diagnostic) }}
        </p>
        <p v-if="detail.source.valuationUnavailableReason" class="status-note">
          {{ accountMessage(detail.source.valuationUnavailableReason) }}
        </p>
        <details class="basis-details account-details">
          <summary>账户资料</summary>
          <el-descriptions :column="2" border>
            <el-descriptions-item label="账户编号">{{ accountId }}</el-descriptions-item>
            <el-descriptions-item label="账务时间">{{
              detail.source.account.businessTime
            }}</el-descriptions-item>
            <el-descriptions-item label="账务版本">{{
              detail.source.account.version
            }}</el-descriptions-item>
            <el-descriptions-item label="管理方式">{{
              detail.source.account.managementMode === 'STRATEGY' ? '策略管理' : '手动管理'
            }}</el-descriptions-item>
            <el-descriptions-item label="策略编号">{{
              detail.source.strategyId || '未关联'
            }}</el-descriptions-item>
            <el-descriptions-item label="策略版本">{{
              detail.source.strategyVersion || '未关联'
            }}</el-descriptions-item>
            <el-descriptions-item
              v-if="detail.source.strategyVersionId"
              label="版本编号"
              :span="2"
              >{{ detail.source.strategyVersionId }}</el-descriptions-item
            >
          </el-descriptions>
        </details>
      </template>
      <el-empty v-else-if="!loading && !error" description="暂无账户资产" />
    </div>
    <el-tabs v-model="activeTab" class="account-tabs">
      <el-tab-pane label="股票持仓" name="positions">
        <div class="section-toolbar compact">
          <h3>
            股票持仓 <span v-if="detail" class="count">{{ detail.positions.total }}</span>
          </h3>
          <span v-if="detail" class="subtle"
            >账务时间 {{ detail.source.account.businessTime }}</span
          >
        </div>
        <el-table
          :data="detail?.positions.records || []"
          row-key="assetCode"
          v-loading="loading"
          empty-text="暂无股票持仓"
          stripe
        >
          <el-table-column label="股票" min-width="160" fixed>
            <template #default="{ row }">
              <div class="security-cell">
                <strong>{{ row.assetName || row.assetCode }}</strong>
                <small>{{ row.assetCode }}</small>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="持仓数量" min-width="110" align="right">
            <template #default="{ row }">{{ formatQuantity(row.quantity) }}</template>
          </el-table-column>
          <el-table-column label="冻结数量" min-width="110" align="right">
            <template #default="{ row }">{{ formatQuantity(row.frozenQuantity) }}</template>
          </el-table-column>
          <el-table-column label="平均成本（元）" min-width="140" align="right">
            <template #default="{ row }">{{ formatPrice(row.averageCost) }}</template>
          </el-table-column>
          <el-table-column label="持仓成本（元）" min-width="140" align="right">
            <template #default="{ row }">{{ formatMoney(row.remainingCost) }}</template>
          </el-table-column>
          <el-table-column label="市值（元）" min-width="140" align="right">
            <template #default="{ row }">{{ formatMoney(row.marketValue) }}</template>
          </el-table-column>
          <el-table-column label="持仓占比" min-width="110" align="right">
            <template #default="{ row }">{{ weight(row.weight) }}</template>
          </el-table-column>
        </el-table>
        <el-pagination
          v-if="detail"
          v-model:current-page="positionPage"
          :page-size="20"
          :total="detail.positions.total"
          layout="total, prev, pager, next"
          @current-change="loadSource"
        />
      </el-tab-pane>
      <el-tab-pane label="日终历史" name="snapshots">
        <el-alert
          v-if="historyError"
          type="error"
          :title="accountMessage(historyError)"
          :closable="false"
          show-icon
        />
        <el-table
          :data="history"
          row-key="id"
          v-loading="historyLoading"
          empty-text="暂无日终记录"
          stripe
        >
          <el-table-column prop="tradeDate" label="交易日" min-width="130" />
          <el-table-column prop="revision" label="修订号" width="90" />
          <el-table-column label="状态" min-width="120">
            <template #default="{ row }">
              <el-tag :type="row.status === 'VALID' ? 'success' : 'warning'" effect="light">{{
                accountStatusText(row.status)
              }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="总资产（元）" min-width="160" align="right">
            <template #default="{ row }">{{ formatMoney(row.totalAssets) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="120" align="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openSnapshot(row.id)">查看详情</el-button>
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
      </el-tab-pane>
      <AccountAnalysis
        :portfolio-id="portfolioId"
        :account-id="accountId"
        @select-tab="activeTab = $event"
      />
    </el-tabs>
    <el-drawer v-model="snapshotOpen" title="日终记录详情" size="min(1000px, 95vw)">
      <div v-loading="originalLoading" class="account-portfolio-snapshot">
        <el-alert
          v-if="originalError"
          type="error"
          :title="accountMessage(originalError)"
          :closable="false"
          show-icon
        />
        <div v-if="original" data-testid="account-portfolio-original">
          <div class="section-toolbar">
            <h3>{{ original.tradeDate }}</h3>
            <el-tag :type="original.status === 'VALID' ? 'success' : 'warning'"
              >{{ accountStatusText(original.status) }} · 修订 {{ original.revision }}</el-tag
            >
          </div>
          <el-descriptions :column="2" border>
            <el-descriptions-item label="现金（元）">{{
              formatMoney(original.cash)
            }}</el-descriptions-item>
            <el-descriptions-item label="市值（元）">{{
              formatMoney(original.marketValue)
            }}</el-descriptions-item>
            <el-descriptions-item label="总资产（元）">{{
              formatMoney(original.totalAssets)
            }}</el-descriptions-item>
            <el-descriptions-item label="保存时间">{{ original.formedAt }}</el-descriptions-item>
          </el-descriptions>
          <h4>日终持仓</h4>
          <el-table
            :data="original.positions"
            row-key="assetCode"
            empty-text="当日无股票持仓"
            stripe
          >
            <el-table-column label="股票" min-width="160">
              <template #default="{ row }">
                <div class="security-cell">
                  <strong>{{ row.assetName || row.assetCode }}</strong>
                  <small>{{ row.assetCode }}</small>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="持仓数量" min-width="110" align="right">
              <template #default="{ row }">{{ formatQuantity(row.quantity) }}</template>
            </el-table-column>
            <el-table-column label="估值价格（元）" min-width="140" align="right">
              <template #default="{ row }">{{ formatPrice(row.price) }}</template>
            </el-table-column>
            <el-table-column prop="sourceDate" label="价格日期" min-width="130" />
            <el-table-column label="市值（元）" min-width="140" align="right">
              <template #default="{ row }">{{ formatMoney(row.marketValue) }}</template>
            </el-table-column>
          </el-table>
          <details class="basis-details">
            <summary>计算依据</summary>
            <p>记录编号：{{ original.id }} · 账务版本：{{ original.accountVersion }}</p>
            <pre>{{ original.basisJson }}</pre>
          </details>
        </div>
      </div>
    </el-drawer>
  </section>
</template>

<script setup lang="ts">
import { formatMoney, formatNav, formatPrice, formatQuantity } from '/@/utils/investmentDisplay';
import { onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import AccountAnalysis from './AccountAnalysis.vue';
import { accountMessage, accountStatusText } from '/@/utils/accountPortfolioDisplay';
import { getAccountPortfolio } from '/@/api/portfolio/portfolioApi';
import { getAccountSnapshot, getAccountSnapshots } from '/@/api/account/accountApi';
import type { AccountPortfolioDetail } from '/@/types/portfolio';
import type { AccountSnapshotView } from '/@/types/account';
import { valuationPercent } from '/@/utils/portfolioValuation';

/** 账户组合汇总资产与历史，分析页签共享同一份已保存结果。 */
const props = defineProps<{ portfolioId: string; accountId: string }>();
const emit = defineEmits<{ (event: 'changed'): void }>();
const router = useRouter();
const route = useRoute();
const activeTab = ref('positions');
const snapshotOpen = ref(false);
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
      error.value = failure instanceof Error ? failure.message : '账户资产读取失败';
  } finally {
    if (serial === sourceSerial) loading.value = false;
  }
}

/** 日终历史独立加载；当前来源失败不能遮蔽已保存快照。 */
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
      historyError.value = failure instanceof Error ? failure.message : '日终历史读取失败';
  } finally {
    if (serial === historySerial) historyLoading.value = false;
  }
}

/** 按日终记录编号读取；切换记录时清空上一次详情。 */
async function openSnapshot(id: string) {
  snapshotOpen.value = true;
  const serial = ++originalSerial;
  original.value = null;
  originalLoading.value = true;
  originalError.value = '';
  try {
    const value = await getAccountSnapshot(props.accountId, id);
    if (serial === originalSerial) original.value = value;
  } catch (failure) {
    if (serial === originalSerial)
      originalError.value = failure instanceof Error ? failure.message : '日终记录读取失败';
  } finally {
    if (serial === originalSerial) originalLoading.value = false;
  }
}

/** 资产与历史分别刷新，不触发业务写入。 */
function refresh() {
  void loadSource();
  void loadHistory();
}

/** 刷新时同步更新页头的账户资料、状态和净值摘要。 */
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
    activeTab.value = typeof route.query.accountAnalysis === 'string' ? 'performance' : 'positions';
    snapshotOpen.value = false;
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

<style src="/@/theme/accountPortfolio.css"></style>
