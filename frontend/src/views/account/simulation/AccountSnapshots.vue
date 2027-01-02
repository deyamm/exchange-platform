<template>
  <section class="snapshots" data-testid="account-snapshots">
    <div class="snapshot-heading">
      <div>
        <h3>日终资产快照</h3>
        <p>日终自动更新</p>
      </div>
      <el-tag type="info">按交易日与修订查询</el-tag>
    </div>

    <div class="controls">
      <label class="date-field"
        >交易日<el-input
          v-model="tradeDate"
          data-testid="snapshot-date"
          placeholder="交易日 YYYY-MM-DD"
          :disabled="busy"
          clearable
      /></label>
      <el-button :disabled="busy" @click="search">查询快照</el-button>
    </div>
    <el-alert
      v-if="dailyStatus?.diagnostic"
      type="warning"
      :closable="false"
      :title="dailyStatus.diagnostic"
    >
      <template #default
        ><el-button link :loading="busy" @click="retryDaily">重试日终</el-button></template
      >
    </el-alert>
    <el-alert v-if="error" type="error" :title="error" :closable="false" />
    <p class="query-caption">当前查询：{{ queriedDate || '全部交易日' }}</p>
    <el-table
      :data="rows"
      empty-text="当前查询无日终快照"
      row-key="id"
      v-loading="loading"
      @row-click="open"
    >
      <el-table-column prop="tradeDate" label="交易日" width="115" />
      <el-table-column prop="revision" label="修订" width="70" />
      <el-table-column label="状态" min-width="110"
        ><template #default="s"
          ><el-tag
            :type="
              s.row.status === 'VALID'
                ? 'success'
                : s.row.status === 'INVALIDATED'
                ? 'warning'
                : 'info'
            "
            size="small"
            >{{ statusLabel(s.row.status) }}</el-tag
          ></template
        ></el-table-column
      >
      <el-table-column prop="cash" label="现金（元）" min-width="120"
        ><template #default="{ row }">{{ formatMoney(row.cash) }}</template></el-table-column
      >
      <el-table-column prop="marketValue" label="证券市值（元）" min-width="130"
        ><template #default="{ row }">{{ formatMoney(row.marketValue) }}</template></el-table-column
      >
      <el-table-column prop="totalAssets" label="总资产（元）" min-width="130"
        ><template #default="{ row }">{{ formatMoney(row.totalAssets) }}</template></el-table-column
      >
      <el-table-column prop="formedAt" label="形成时间" min-width="210" />
      <el-table-column label="操作" width="90"
        ><template #default="s"
          ><el-button link type="primary" :disabled="busy" @click.stop="open(s.row)"
            >查看快照</el-button
          ></template
        ></el-table-column
      >
    </el-table>
    <el-pagination
      v-model:current-page="pageNo"
      :page-size="20"
      :total="total"
      layout="total, prev, pager, next"
      @current-change="load"
    />
    <el-drawer
      v-model="detailVisible"
      title="日终快照详情"
      size="min(1180px, 96vw)"
      :close-on-click-modal="!busy"
      :show-close="!busy"
      :close-on-press-escape="!busy"
    >
      <div v-if="detail" data-testid="snapshot-detail" class="snapshot-detail">
        <el-alert v-if="error" :title="error" type="error" :closable="false" />
        <h4>
          {{ detail.tradeDate }} · 修订号 {{ detail.revision }} ·
          {{ statusLabel(detail.status) }}
        </h4>
        <el-alert
          v-if="detail.status === 'INVALIDATED'"
          type="warning"
          :closable="false"
          title="正在按交易日恢复快照"
        />
        <div class="snapshot-amounts">
          <article>
            <span>总资产（元）</span><strong>{{ formatMoney(detail.totalAssets) }}</strong>
          </article>
          <article>
            <span>现金（元）</span><strong>{{ formatMoney(detail.cash) }}</strong>
          </article>
          <article>
            <span>证券市值（元）</span><strong>{{ formatMoney(detail.marketValue) }}</strong>
          </article>
        </div>
        <el-descriptions :column="2" border>
          <el-descriptions-item label="交易日">{{ detail.tradeDate }}</el-descriptions-item
          ><el-descriptions-item label="修订版本">{{ detail.revision }}</el-descriptions-item>
          <el-descriptions-item label="形成时间">{{ detail.formedAt }}</el-descriptions-item>
          <el-descriptions-item label="修订原因">{{ detail.reason }}</el-descriptions-item>
          <el-descriptions-item label="前版">{{
            detail.previousId || '首次形成'
          }}</el-descriptions-item>
        </el-descriptions>
        <h4>当时持仓与估值</h4>
        <el-table :data="detail.positions" max-height="440" row-key="assetCode" size="small">
          <el-table-column prop="assetCode" label="股票" width="120" />
          <el-table-column prop="quantity" label="持仓数量" min-width="150"
            ><template #default="{ row }">{{
              formatQuantity(row.quantity)
            }}</template></el-table-column
          >
          <el-table-column prop="price" label="估值价格" min-width="130"
            ><template #default="{ row }">{{ formatPrice(row.price) }}</template></el-table-column
          >
          <el-table-column prop="marketValue" label="市值（元）" min-width="120"
            ><template #default="{ row }">{{
              formatMoney(row.marketValue)
            }}</template></el-table-column
          >
          <el-table-column prop="sourceDate" label="实际价格日期" width="130" />
          <el-table-column label="估值说明" min-width="160"
            ><template #default="s">{{
              s.row.valuationStatus === 'VALUED' ? '当日收盘价' : '停牌，使用调整后的有效旧价'
            }}</template></el-table-column
          >
        </el-table>
        <details>
          <summary>查看输入与价格依据</summary>
          <pre>{{ detail.basisJson }}</pre>
          <pre v-for="position in detail.positions" :key="position.assetCode"
            >{{ position.assetCode }}：{{ position.evidenceJson }}</pre
          >
        </details>
        <div v-if="detail.status !== 'SUPERSEDED'" class="correction-panel">
          <h4>更正 {{ detail.tradeDate }} · 修订 {{ detail.revision }}</h4>
          <p>旧版保留，后续日期需复核，受影响收益需显式重算。</p>
          <div class="controls">
            <el-input
              v-model="reason"
              data-testid="snapshot-reason"
              placeholder="填写更正原因，旧版将保留，后续日期需复核"
              maxlength="500"
              :disabled="busy"
            />
            <el-button type="warning" :loading="busy" @click="correct">显式更正</el-button>
          </div>
        </div>
      </div>
    </el-drawer>
  </section>
</template>

<script setup lang="ts">
import { formatMoney, formatPrice, formatQuantity } from '/@/utils/investmentDisplay';
import { onBeforeUnmount, ref, watch } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
  getAccountSnapshots,
  getAccountDailyValuation,
  retryAccountDailyValuation,
  getAccountSnapshot,
  correctAccountSnapshot,
} from '/@/api/account/accountApi';
import type { AccountSnapshotView, AccountDailyValuationView } from '/@/types/account';

const props = defineProps<{ accountId: string; refreshToken?: number }>();
const emit = defineEmits<{ (e: 'changed'): void }>();
const dailyStatus = ref<AccountDailyValuationView | null>(null);
const detailVisible = ref(false);
const queriedDate = ref('');
const tradeDate = ref('');
const reason = ref('');
const rows = ref<AccountSnapshotView[]>([]);
const detail = ref<AccountSnapshotView | null>(null);
const pageNo = ref(1);
const total = ref(0);
const busy = ref(false);
const loading = ref(false);
const error = ref('');
let generation = 0;
let listSerial = 0;
let detailSerial = 0;

/** 异常恢复成功后刷新记录，不要求用户指定补算区间。 */
async function retryDaily() {
  if (busy.value) return;
  const epoch = generation;
  busy.value = true;
  try {
    await retryAccountDailyValuation(props.accountId);
    if (epoch !== generation) return;
    await load();
    emit('changed');
  } catch (failure) {
    if (epoch === generation) error.value = message(failure);
  } finally {
    if (epoch === generation) busy.value = false;
  }
}

/** 不以HTTP失败抹掉已保存的原版本。 */
function message(failure: unknown): string {
  return failure instanceof Error ? failure.message : '快照操作失败，请重试';
}

/** 用户只看到业务有效性；旧金额始终保留。 */
function statusLabel(status: AccountSnapshotView['status']) {
  return { VALID: '有效', SUPERSEDED: '已有后续修订', INVALIDATED: '待复核' }[status];
}

/** 迟到的查询不能覆盖新的账户或筛选结果。 */
async function load() {
  const serial = ++listSerial;
  const epoch = generation;
  loading.value = true;
  try {
    const [result, status] = await Promise.all([
      getAccountSnapshots(props.accountId, queriedDate.value, pageNo.value),
      getAccountDailyValuation(props.accountId),
    ]);
    if (epoch !== generation || serial !== listSerial) return;
    dailyStatus.value = status;
    rows.value = result.records;
    total.value = result.total;
  } catch (failure) {
    if (epoch === generation && serial === listSerial) error.value = message(failure);
  } finally {
    if (epoch === generation && serial === listSerial) loading.value = false;
  }
}

/** 新筛选清除旧详情，避免更正错版。 */
function search() {
  detailSerial++;
  detail.value = null;
  detailVisible.value = false;
  queriedDate.value = tradeDate.value.trim();
  pageNo.value = 1;
  error.value = '';
  void load();
}

/** 点击某一原版只读取持久化明细。 */
async function open(row: AccountSnapshotView) {
  if (busy.value) return;
  const serial = ++detailSerial;
  const epoch = generation;
  detail.value = null;
  reason.value = '';
  error.value = '';
  try {
    const result = await getAccountSnapshot(props.accountId, row.id);
    if (epoch === generation && serial === detailSerial) {
      detail.value = result;
      detailVisible.value = true;
    }
  } catch (failure) {
    if (epoch === generation && serial === detailSerial) error.value = message(failure);
  }
}

/** 丢响应或重载后同内容重用身份，成功后才清除。 */
async function mutate(snapshotId: string) {
  if (busy.value) return;
  const explanation = reason.value.trim();
  if (!explanation) {
    error.value = '请填写更正原因';
    return;
  }
  const accountId = props.accountId;
  const epoch = generation;
  const key = 'h-snapshot:' + JSON.stringify([accountId, snapshotId, explanation]);
  busy.value = true;
  error.value = '';
  detailSerial++;
  try {
    const eventId = localStorage.getItem(key) || crypto.randomUUID();
    localStorage.setItem(key, eventId);
    const result = await correctAccountSnapshot(accountId, snapshotId, {
      eventId,
      reason: explanation,
    });
    localStorage.removeItem(key);
    if (epoch !== generation) return;
    detail.value = result;
    detailVisible.value = true;
    reason.value = '';
    await load();
    if (epoch === generation) {
      ElMessage.success('已保存更正');
      emit('changed');
    }
  } catch (failure) {
    if (epoch === generation) error.value = message(failure);
  } finally {
    if (epoch === generation) busy.value = false;
  }
}

/** 绑定当前显示的前版，禁止旧异步响应替换更正目标。 */
async function correct() {
  const current = detail.value;
  if (!current || busy.value) return;
  if (!reason.value.trim()) {
    error.value = '请填写更正原因';
    return;
  }
  const epoch = generation;
  try {
    await ElMessageBox.confirm(
      `确认更正 ${current.tradeDate} 的修订 ${current.revision}？旧版将保留，后续日终及收益可能需要复核。`,
      '确认快照更正',
      { type: 'warning', confirmButtonText: '确认更正', cancelButtonText: '取消' },
    );
    if (epoch === generation && detail.value?.id === current.id) await mutate(current.id);
  } catch {
    /* 取消确认不形成业务事实。 */
  }
}

/** 刷新原版状态，保留日期输入、查询条件、分页和更正原因。 */
async function reload() {
  error.value = '';
  const id = detail.value?.id;
  const epoch = generation;
  const serial = ++detailSerial;
  await Promise.all([
    load(),
    (async () => {
      if (!id) return;
      try {
        const value = await getAccountSnapshot(props.accountId, id);
        if (epoch === generation && serial === detailSerial) detail.value = value;
      } catch (failure) {
        if (epoch === generation && serial === detailSerial) error.value = message(failure);
      }
    })(),
  ]);
}

watch(
  () => props.accountId,
  () => {
    generation++;
    listSerial++;
    detailSerial++;
    tradeDate.value = '';
    queriedDate.value = '';
    detailVisible.value = false;
    rows.value = [];
    dailyStatus.value = null;
    detail.value = null;
    reason.value = '';
    error.value = '';
    pageNo.value = 1;
    busy.value = false;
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
onBeforeUnmount(() => {
  generation++;
  listSerial++;
  detailSerial++;
});
</script>

<style scoped>
.snapshots {
  display: grid;
  gap: 18px;
  min-width: 0;
}
.snapshot-heading {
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
  font-size: 16px;
}
p,
.query-caption {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.8;
  margin-top: 6px;
}
.controls {
  display: flex;
  align-items: flex-end;
  gap: 12px;
  flex-wrap: wrap;
  padding: 16px;
  background: var(--el-fill-color-light);
  border-radius: 10px;
}
.controls .el-button {
  margin-left: 0;
}
.date-field {
  display: grid;
  gap: 8px;
  font-size: 12px;
}
.date-field .el-input {
  width: 240px;
}
.correction-panel .el-input {
  flex: 1;
  min-width: 220px;
}
.snapshot-detail {
  display: grid;
  gap: 22px;
}
.snapshot-detail > h4 {
  font-size: 18px;
}
.snapshot-amounts {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}
.snapshot-amounts article {
  background: var(--el-fill-color-light);
  padding: 18px;
  border-radius: 10px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.snapshot-amounts span {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.snapshot-amounts strong {
  font-size: 24px;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
.correction-panel {
  border: 1px solid var(--el-color-warning-light-5);
  background: var(--el-color-warning-light-9);
  padding: 18px;
  border-radius: 10px;
}
.correction-panel .controls {
  margin-top: 14px;
  padding: 0;
  background: none;
}
summary {
  cursor: pointer;
  color: var(--el-color-primary);
  font-size: 13px;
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
@media (max-width: 650px) {
  .snapshot-amounts {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
