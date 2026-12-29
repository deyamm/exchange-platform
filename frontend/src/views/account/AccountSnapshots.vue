<template>
  <section class="snapshots" data-testid="account-snapshots">
    <el-divider content-position="left">日终资产快照</el-divider>
    <p>选择已闭市的交易日形成快照。历史版本保留当时的资金、持仓和价格依据。</p>
    <div class="controls">
      <el-input
        v-model="tradeDate"
        data-testid="snapshot-date"
        placeholder="交易日 YYYY-MM-DD"
        :disabled="busy"
        clearable
      />
      <el-button :disabled="busy" @click="search">查询快照</el-button>
      <el-button type="primary" :loading="busy" @click="form">形成日终快照</el-button>
    </div>
    <el-alert v-if="error" type="error" :title="error" :closable="false" />
    <el-table :data="rows" row-key="id" v-loading="loading" @row-click="open">
      <el-table-column prop="tradeDate" label="交易日" width="115" />
      <el-table-column prop="revision" label="修订" width="70" />
      <el-table-column label="状态" min-width="110"
        ><template #default="s">{{ statusLabel(s.row.status) }}</template></el-table-column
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
    <div v-if="detail" data-testid="snapshot-detail">
      <h4>
        {{ detail.tradeDate }} · 原快照修订 {{ detail.revision }} · {{ statusLabel(detail.status) }}
      </h4>
      <el-alert
        v-if="detail.status === 'INVALIDATED'"
        type="warning"
        :closable="false"
        title="此快照待复核，请按交易日顺序显式更正后再使用。"
      />
      <el-descriptions :column="3" border>
        <el-descriptions-item label="现金（元）">{{
          formatMoney(detail.cash)
        }}</el-descriptions-item>
        <el-descriptions-item label="市值（元）">{{
          formatMoney(detail.marketValue)
        }}</el-descriptions-item>
        <el-descriptions-item label="总资产（元）">{{ detail.totalAssets }}</el-descriptions-item>
        <el-descriptions-item label="形成时间">{{ detail.formedAt }}</el-descriptions-item>
        <el-descriptions-item label="修订原因">{{ detail.reason }}</el-descriptions-item>
        <el-descriptions-item label="前版">{{
          detail.previousId || '首次形成'
        }}</el-descriptions-item>
      </el-descriptions>
      <el-table :data="detail.positions" row-key="assetCode" size="small">
        <el-table-column prop="assetCode" label="股票" width="120" />
        <el-table-column prop="quantity" label="原持仓数量" min-width="150"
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
        <summary>查看原输入和价格依据</summary>
        <pre>{{ detail.basisJson }}</pre>
        <pre v-for="position in detail.positions" :key="position.assetCode"
          >{{ position.assetCode }}：{{ position.evidenceJson }}</pre
        >
      </details>
      <div v-if="detail.status !== 'SUPERSEDED'" class="controls">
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
  </section>
</template>

<script setup lang="ts">
import { formatMoney, formatPrice, formatQuantity } from '/@/utils/investmentDisplay';
import { ref, watch } from 'vue';
import {
  getAccountSnapshots,
  getAccountSnapshot,
  formAccountSnapshot,
  correctAccountSnapshot,
} from '/@/api/account/accountApi';
import type { AccountSnapshotView } from '/@/types/account';

const props = defineProps<{ accountId: string }>();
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
    const result = await getAccountSnapshots(props.accountId, tradeDate.value.trim(), pageNo.value);
    if (epoch !== generation || serial !== listSerial) return;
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
    if (epoch === generation && serial === detailSerial) detail.value = result;
  } catch (failure) {
    if (epoch === generation && serial === detailSerial) error.value = message(failure);
  }
}

/** 丢响应或重载后同内容重用身份，成功后才清除。 */
async function mutate(kind: 'form' | 'correct', snapshotId = '') {
  if (busy.value) return;
  const date = tradeDate.value.trim();
  const explanation = reason.value.trim();
  if (kind === 'form' && !/^\d{4}-\d{2}-\d{2}$/.test(date)) {
    error.value = '请填写交易日，格式为 YYYY-MM-DD';
    return;
  }
  if (kind === 'correct' && !explanation) {
    error.value = '请填写更正原因';
    return;
  }
  const accountId = props.accountId;
  const epoch = generation;
  const key =
    'h-snapshot:' +
    JSON.stringify([accountId, kind, kind === 'form' ? date : snapshotId, explanation]);
  busy.value = true;
  error.value = '';
  detailSerial++;
  try {
    const eventId = localStorage.getItem(key) || crypto.randomUUID();
    localStorage.setItem(key, eventId);
    const result =
      kind === 'form'
        ? await formAccountSnapshot(accountId, { eventId, tradeDate: date })
        : await correctAccountSnapshot(accountId, snapshotId, { eventId, reason: explanation });
    localStorage.removeItem(key);
    if (epoch !== generation) return;
    detail.value = result;
    reason.value = '';
    await load();
  } catch (failure) {
    if (epoch === generation) error.value = message(failure);
  } finally {
    if (epoch === generation) busy.value = false;
  }
}

/** 日终形成由服务端复核闭市和账务条件。 */
function form() {
  void mutate('form');
}

/** 绑定当前显示的前版，禁止旧异步响应替换更正目标。 */
function correct() {
  if (detail.value) void mutate('correct', detail.value.id);
}

watch(
  () => props.accountId,
  () => {
    generation++;
    listSerial++;
    detailSerial++;
    rows.value = [];
    detail.value = null;
    reason.value = '';
    error.value = '';
    pageNo.value = 1;
    busy.value = false;
    void load();
  },
  { immediate: true },
);
</script>

<style scoped>
.snapshots {
  margin-top: 24px;
}
.controls {
  display: flex;
  gap: 12px;
  margin: 14px 0;
}
.controls .el-input {
  max-width: 540px;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 300px;
  overflow: auto;
}
</style>
