<template>
  <div class="summary-page" data-testid="account-summary">
    <el-card shadow="never">
      <h2>日常账户资产汇总</h2>
      <p>按选定日期的H原日终快照汇总DAILY账户。历史账务水位单独标注；缺失或失效日终不填零。</p>
      <el-form inline>
        <el-form-item label="原日终日期"
          ><el-date-picker v-model="tradeDate" type="date" value-format="YYYY-MM-DD"
        /></el-form-item>
        <el-form-item label="账户"
          ><el-select
            v-model="accountIds"
            multiple
            filterable
            collapse-tags
            collapse-tags-tooltip
            placeholder="选择日常账户"
          >
            <el-option
              v-for="row in accounts"
              :key="row.id"
              :label="`${row.name} · ${row.code}`"
              :value="row.id"
            /> </el-select
        ></el-form-item>
        <el-button
          :disabled="accounts.length >= accountTotal || accountLoading"
          @click="loadAccounts"
          >加载更多账户</el-button
        >
        <el-button
          type="primary"
          :loading="loading"
          :disabled="accountIds.length === 0"
          @click="load"
          >汇总</el-button
        >
      </el-form>
      <el-alert v-if="error" type="error" :closable="false" :title="error" />
      <template v-if="result">
        <el-alert
          :type="result.complete ? 'success' : 'warning'"
          :closable="false"
          :title="
            result.complete
              ? `${result.tradeDate} · 完整汇总`
              : `${result.tradeDate} · 汇总不完整；总额不可用`
          "
        />
        <el-descriptions :column="3" border>
          <el-descriptions-item label="币种">{{ result.currency }}</el-descriptions-item>
          <el-descriptions-item label="资产总额">{{
            formatMoney(result.totalAssets)
          }}</el-descriptions-item>
          <el-descriptions-item label="现金 / 证券"
            >{{ formatMoney(result.cash) }} /
            {{ formatMoney(result.securitiesValue) }}</el-descriptions-item
          >
        </el-descriptions>
        <h3>账户原事实</h3>
        <el-table :data="result.accounts" row-key="accountId">
          <el-table-column prop="accountName" label="账户" />
          <el-table-column prop="accountCode" label="编码" />
          <el-table-column prop="status" label="状态" />
          <el-table-column prop="currency" label="原币种" />
          <el-table-column prop="valuationDate" label="原估值日" />
          <el-table-column prop="revision" label="日终修订" />
          <el-table-column prop="totalAssets" label="原总资产"
            ><template #default="{ row }">{{
              formatMoney(row.totalAssets)
            }}</template></el-table-column
          >
          <el-table-column label="账户占比"
            ><template #default="s">{{ percent(s.row.weight) }}</template></el-table-column
          >
          <el-table-column prop="accountVersion" label="原账务修订" />
          <el-table-column prop="currentVersion" label="当前修订" />
          <el-table-column prop="diagnostic" label="诊断" />
        </el-table>
        <h3>账户原收益比较</h3>
        <p>起点、净值段、基准按H原收益各自展示；不同起点的比率不求平均。</p>
        <el-table :data="result.accounts" row-key="accountId">
          <el-table-column prop="accountName" label="账户" />
          <el-table-column prop="returnStartDate" label="收益起点" />
          <el-table-column prop="returnEndDate" label="收益终点" />
          <el-table-column prop="netValue" label="H原净值"
            ><template #default="{ row }">{{ formatNav(row.netValue) }}</template></el-table-column
          >
          <el-table-column label="原区间收益"
            ><template #default="s">{{ percent(s.row.intervalReturn) }}</template></el-table-column
          >
          <el-table-column prop="returnDiagnostic" label="口径提示" />
        </el-table>
        <el-alert
          v-for="item in result.diagnostics"
          :key="item"
          type="warning"
          :closable="false"
          :title="item"
        />
        <h3>证券分布</h3>
        <el-table :data="result.positions" row-key="assetCode">
          <el-table-column prop="assetCode" label="标的" />
          <el-table-column prop="assetName" label="名称" />
          <el-table-column prop="accountCount" label="账户数" />
          <el-table-column prop="marketValue" label="原市值"
            ><template #default="{ row }">{{
              formatMoney(row.marketValue)
            }}</template></el-table-column
          >
        </el-table>
      </template>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { formatMoney, formatNav } from '/@/utils/investmentDisplay';
import { onMounted, onBeforeUnmount, ref } from 'vue';
import { queryAccounts } from '/@/api/account/accountApi';
import { summarizeDailyAccounts } from '/@/api/portfolio/portfolioApi';
import type { AccountView } from '/@/types/account';
import { valuationPercent } from '/@/utils/portfolioValuation';

const tradeDate = ref('');
const accounts = ref<AccountView[]>([]);
const accountIds = ref<string[]>([]);
const result = ref<Awaited<ReturnType<typeof summarizeDailyAccounts>> | null>(null);
const loading = ref(false);
const error = ref('');
let serial = 0;
let accountSerial = 0;
const accountPage = ref(0),
  accountTotal = ref(0),
  accountLoading = ref(false);
const percent = (value: string | null) =>
  value == null ? '不可用' : `${valuationPercent(value)}%`;

/** 有界加载选择列表，保留跨页选择，不以首20条冒充全部账户。 */
async function loadAccounts() {
  const current = ++accountSerial;
  accountLoading.value = true;
  try {
    const page = await queryAccounts(accountPage.value + 1);
    if (current !== accountSerial) return;
    const byId = new Map([...accounts.value, ...page.records].map((row) => [row.id, row]));
    accounts.value = [...byId.values()];
    accountTotal.value = page.total;
    accountPage.value++;
  } catch (failure) {
    if (current === accountSerial)
      error.value = failure instanceof Error ? failure.message : '日常账户读取失败';
  } finally {
    if (current === accountSerial) accountLoading.value = false;
  }
}

async function load() {
  const current = ++serial;
  loading.value = true;
  error.value = '';
  try {
    const value = await summarizeDailyAccounts([...new Set(accountIds.value)], tradeDate.value);
    if (current === serial) result.value = value;
  } catch (failure) {
    if (current === serial)
      error.value = failure instanceof Error ? failure.message : '多账户原日终汇总失败';
  } finally {
    if (current === serial) loading.value = false;
  }
}

onMounted(async () => {
  tradeDate.value = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date());
  await loadAccounts();
});
onBeforeUnmount(() => {
  serial++;
  accountSerial++;
});
</script>

<style scoped>
.summary-page {
  padding: 12px;
}
h3 {
  margin-top: 24px;
}
</style>
