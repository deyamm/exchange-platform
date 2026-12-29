<template>
  <div class="account-page">
    <el-card shadow="never"
      ><template #header
        ><div class="heading">
          <div>
            <h2>模拟账户</h2>
            <p>日常账户、策略管理与资金流水</p>
          </div>
          <el-button type="primary" :disabled="saving" @click="openCreate">新建账户</el-button>
        </div></template
      >
      <el-alert v-if="pageError" type="error" :closable="false" :title="pageError" />
      <el-table v-loading="loading" :data="rows" row-key="id" @row-click="selectAccount"
        ><el-table-column prop="code" label="账户编码" min-width="150" /><el-table-column
          prop="name"
          label="账户名称"
          min-width="180"
        /><el-table-column label="现金 / 可用 / 冻结" min-width="245"
          ><template #default="scope"
            >{{ money(scope.row.cash) }} / {{ money(scope.row.available) }} /
            {{ money(scope.row.frozen) }}</template
          ></el-table-column
        ><el-table-column label="状态" width="100"
          ><template #default="scope">{{
            scope.row.status === 'ENABLED' ? '启用' : '停用'
          }}</template></el-table-column
        ><el-table-column label="操作" width="120"
          ><template #default="scope"
            ><el-button link type="primary" :disabled="saving" @click.stop="toggle(scope.row)">{{
              scope.row.status === 'ENABLED' ? '停用' : '启用'
            }}</el-button></template
          ></el-table-column
        ></el-table
      >
      <div class="pager">
        <el-pagination
          v-model:current-page="pageNo"
          :page-size="20"
          :total="total"
          layout="total, prev, pager, next"
          @current-change="load"
        />
      </div>
    </el-card>
    <el-card v-if="selected" class="detail" shadow="never"
      ><template #header
        ><div class="heading">
          <div>
            <h3>{{ selected.name }}</h3>
            <p>{{ selected.code }} · {{ selected.benchmark?.targetName || '未设置基准' }}</p>
          </div>
          <div class="actions">
            <el-button type="primary" :disabled="saving || selected.status !== 'ENABLED' || selected.managementMode !== 'CUSTOM'" @click="openOrder">模拟委托</el-button>
            <el-button :disabled="saving" @click="cashDialog('DEPOSIT')">入金</el-button
            ><el-button :disabled="saving" @click="cashDialog('WITHDRAW')">出金</el-button
            ><el-button :disabled="saving" @click="openEdit">编辑资料</el-button
            ><el-button :disabled="saving" @click="refreshSelected">刷新</el-button>
          </div>
        </div></template
      >
      <el-descriptions :column="4" border
        ><el-descriptions-item label="账户类型">日常{{ selected.managementMode === 'STRATEGY' ? '策略' : '自定义' }}</el-descriptions-item
        ><el-descriptions-item label="初始资金">{{
          money(selected.initialCash)
        }}</el-descriptions-item
        ><el-descriptions-item label="现金余额">{{ money(selected.cash) }}</el-descriptions-item
        ><el-descriptions-item label="可用资金">{{
          money(selected.available)
        }}</el-descriptions-item
        ><el-descriptions-item label="冻结资金">{{ money(selected.frozen) }}</el-descriptions-item
        ><el-descriptions-item label="资金份额">{{ formatQuantity(selected.shares) }}</el-descriptions-item
        ><el-descriptions-item label="净值段">{{
          selected.segment || '未建立'
        }}</el-descriptions-item
        ><el-descriptions-item label="估值状态">{{
          valuationLabel(selected.valuationKind)
        }}</el-descriptions-item></el-descriptions
      >
      <el-alert v-if="selected.securitiesDiagnostic" class="warning" type="warning" :closable="false"
        :title="`证券同步待重试：${selected.securitiesDiagnostic}`" />
      <el-alert
        v-if="reconciliation && !reconciliation.consistent"
        class="warning"
        type="error"
        :closable="false"
        title="资金流水与余额未能核对，请检查账户事实"
      /><el-table v-loading="ledgerLoading" class="ledger" :data="ledgerRows" row-key="id"
        ><el-table-column prop="businessTime" label="业务时间" min-width="205" /><el-table-column
          label="类型"
          width="130"
          ><template #default="scope">{{
            eventLabel(scope.row.eventType)
          }}</template></el-table-column
        ><el-table-column prop="reason" label="说明" min-width="180" /><el-table-column
          label="现金变动"
          width="150"
          ><template #default="scope">{{ signed(scope.row.cashDelta) }}</template></el-table-column
        ><el-table-column label="变动后余额" width="150"
          ><template #default="scope">{{ money(scope.row.cashAfter) }}</template></el-table-column
        ></el-table
      >
      <div class="pager">
        <el-pagination
          v-model:current-page="ledgerPage"
          :page-size="20"
          :total="ledgerTotal"
          layout="total, prev, pager, next"
          @current-change="refreshSelected"
        />
      </div>
      <el-divider content-position="left">委托与持仓</el-divider>
      <el-table :data="orderRows" row-key="id" size="small">
        <el-table-column prop="effectiveDate" label="生效日" width="110" />
        <el-table-column prop="assetCode" label="股票" width="120" />
        <el-table-column label="方向 / 数量" width="130"><template #default="s">{{ s.row.side === 'BUY' ? '买入' : '卖出' }} {{ formatQuantity(s.row.quantity) }}</template></el-table-column>
        <el-table-column prop="referencePrice" label="参考价" width="110" ><template #default="{ row }">{{ formatPrice(row.referencePrice) }}</template></el-table-column>
        <el-table-column label="状态" width="100"><template #default="s">{{ orderStatus(s.row.status) }}</template></el-table-column>
        <el-table-column prop="diagnostic" label="说明" min-width="160" />
        <el-table-column label="操作" width="90"><template #default="s"><el-button v-if="s.row.status === 'PENDING' && selected.managementMode === 'CUSTOM'" link type="danger" @click="cancelOrder(s.row.eventId)">取消</el-button></template></el-table-column>
      </el-table>
      <div class="pager"><el-pagination v-model:current-page="orderPage" :page-size="20" :total="orderTotal" layout="total, prev, pager, next" @current-change="refreshSelected" /></div>
      <el-table :data="positionRows" row-key="assetCode" size="small" class="ledger">
        <el-table-column prop="assetCode" label="股票" width="120" />
        <el-table-column prop="quantity" label="持仓数量" width="150" ><template #default="{ row }">{{ formatQuantity(row.quantity) }}</template></el-table-column>
        <el-table-column prop="availableQuantity" label="可卖数量" width="150" ><template #default="{ row }">{{ formatQuantity(row.availableQuantity) }}</template></el-table-column>
        <el-table-column prop="averageCost" label="移动成本" width="120" ><template #default="{ row }">{{ formatPrice(row.averageCost) }}</template></el-table-column>
        <el-table-column prop="marketValue" label="市值" width="120" ><template #default="{ row }">{{ formatMoney(row.marketValue) }}</template></el-table-column>
        <el-table-column prop="unrealizedPnl" label="浮动盈亏" width="120" ><template #default="{ row }">{{ formatMoney(row.unrealizedPnl) }}</template></el-table-column>
        <el-table-column prop="valuationDate" label="价格日期" width="120" />
        <el-table-column prop="valuationStatus" label="估值状态" min-width="150" />
      </el-table>
      <div class="pager"><el-pagination v-model:current-page="positionPage" :page-size="20" :total="positionTotal" layout="total, prev, pager, next" @current-change="refreshSelected" /></div>
      <el-table :data="actionRows" row-key="id" size="small" class="ledger">
        <el-table-column prop="exDate" label="权益日" width="120" />
        <el-table-column prop="assetCode" label="股票" width="120" />
        <el-table-column prop="sourceKey" label="来源事件" min-width="250" />
        <el-table-column prop="appliedAt" label="入账时间" min-width="200" />
        <el-table-column label="核算记录" width="110"><template #default="s"><el-popover placement="left" :width="440" trigger="click"><pre class="action-evidence">{{ s.row.resultJson }}</pre><template #reference><el-button link type="primary">查看</el-button></template></el-popover></template></el-table-column>
      </el-table>
      <div class="pager"><el-pagination v-model:current-page="actionPage" :page-size="20" :total="actionTotal" layout="total, prev, pager, next" @current-change="refreshSelected" /></div>
      <AccountStrategyRuntime :account="selected" @changed="refreshSelected" />
      <AccountSnapshots :key="`${selected.id}:${selected.version}`" :account-id="selected.id" />
      <AccountReturns :key="`returns:${selected.id}:${selected.version}`" :account-id="selected.id" />
    </el-card>
    <el-dialog
      v-model="createVisible"
      :title="editing ? '编辑账户资料' : '新建模拟账户'"
      :close-on-click-modal="false"
      :show-close="!saving"
      width="500px"
      destroy-on-close
      ><el-form label-width="92px"
        ><el-form-item label="账户编码"
          ><el-input v-model="createForm.code" :disabled="!!editing" maxlength="64" /></el-form-item
        ><el-form-item label="账户名称"
          ><el-input v-model="createForm.name" maxlength="100" /></el-form-item
        ><el-form-item label="说明"
          ><el-input
            v-model="createForm.description"
            type="textarea"
            maxlength="1000" /></el-form-item
        ><el-form-item label="初始资金"
          ><el-input
            v-model="createForm.initialCash"
            :disabled="!!editing"
            inputmode="decimal"
            placeholder="例如 10000.00" /></el-form-item
        ><el-form-item label="指数基准"
          ><el-input
            v-model="createForm.benchmarkCode"
            placeholder="可选，例如 000300.SH" /></el-form-item></el-form
      ><template #footer
        ><el-button :disabled="saving" @click="createVisible = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="create">{{
          editing ? '保存' : '创建'
        }}</el-button></template
      ></el-dialog
    >
    <el-dialog
      v-model="cashVisible"
      :close-on-click-modal="false"
      :show-close="!saving"
      :title="
        (cashDirection === 'DEPOSIT' ? '虚拟入金 · ' : '虚拟出金 · ') + (cashAccount?.name || '')
      "
      width="460px"
      destroy-on-close
      ><el-form label-width="80px"
        ><el-form-item label="金额"
          ><el-input v-model="cashForm.amount" inputmode="decimal" /></el-form-item
        ><el-form-item label="原因"
          ><el-input v-model="cashForm.reason" maxlength="500" /></el-form-item></el-form
      ><template #footer
        ><el-button :disabled="saving" @click="cashVisible = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="submitCash">提交</el-button></template
      ></el-dialog
    >
    <el-dialog v-model="orderVisible" title="日级模拟委托" width="480px" :close-on-click-modal="false" :show-close="!saving">
      <el-form label-width="90px">
        <el-form-item label="股票代码"><el-input v-model="orderForm.assetCode" :disabled="saving" placeholder="例如 600000.SH" /></el-form-item>
        <el-form-item label="方向"><el-select v-model="orderForm.side" :disabled="saving"><el-option label="买入" value="BUY" /><el-option label="卖出" value="SELL" /></el-select></el-form-item>
        <el-form-item label="数量（股）"><el-input v-model="orderForm.quantity" :disabled="saving" :inputmode="orderForm.side === 'BUY' ? 'numeric' : 'decimal'" /></el-form-item>
      </el-form>
      <el-descriptions v-if="orderPreview" :column="1" border>
        <el-descriptions-item label="股票">{{ orderPreview.assetName }} · {{ orderPreview.assetCode }}</el-descriptions-item>
        <el-descriptions-item label="生效日 / 参考价">{{ orderPreview.effectiveDate }} / {{ formatPrice(orderPreview.referencePrice) }}</el-descriptions-item>
        <el-descriptions-item label="费用 / 需占资金">{{ formatMoney(orderPreview.fee) }} / {{ formatMoney(orderPreview.requiredCash) }}</el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button :disabled="saving" @click="closeOrder">关闭</el-button>
        <el-button :loading="saving" @click="previewOrder">预览</el-button>
        <el-button type="primary" :loading="saving" :disabled="!orderPreview" @click="submitOrder">提交委托</el-button>
      </template>
    </el-dialog>
  </div>
</template>
<script setup lang="ts">
import { formatMoney, formatPrice, formatQuantity } from '/@/utils/investmentDisplay';
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import AccountStrategyRuntime from './AccountStrategyRuntime.vue';
import AccountSnapshots from './AccountSnapshots.vue';
import AccountReturns from './AccountReturns.vue';
import { ElMessage } from 'element-plus';
import {
  createAccount,
  getAccount,
  getAccountLedger,
  postAccountCashFlow,
  queryAccounts,
  reconcileAccount,
  setAccountStatus,
  updateAccount,
  previewAccountOrder, submitAccountOrder, cancelAccountOrder, getAccountOrders, getAccountPositions,
  getAccountCorporateActions,
} from '/@/api/account/accountApi';
import type { AccountLedgerView, AccountReconciliationView, AccountView, AccountOrderPreviewView,
  AccountOrderView, AccountPositionView, AccountCorporateActionView } from '/@/types/account';
const route = useRoute();
let routeSerial = 0;
const rows = ref<AccountView[]>([]);
const selected = ref<AccountView | null>(null);
const ledgerRows = ref<AccountLedgerView[]>([]);
const reconciliation = ref<AccountReconciliationView | null>(null);
const orderRows = ref<AccountOrderView[]>([]);
const positionRows = ref<AccountPositionView[]>([]);
const actionRows = ref<AccountCorporateActionView[]>([]);
const orderVisible = ref(false);
const orderPreview = ref<AccountOrderPreviewView | null>(null);
const orderForm = reactive({ assetCode: '', side: 'BUY' as 'BUY' | 'SELL', quantity: '' });
const orderAccount = ref<AccountView | null>(null);
let orderInputEpoch = 0;
watch(() => [orderForm.assetCode, orderForm.side, orderForm.quantity], () => {
  orderPreview.value = null;
  orderInputEpoch++;
});
const pageNo = ref(1);
const total = ref(0);
const loading = ref(false);
const ledgerLoading = ref(false);
const saving = ref(false);
const pageError = ref('');
const createVisible = ref(false);
const cashVisible = ref(false);
const cashDirection = ref<'DEPOSIT' | 'WITHDRAW'>('DEPOSIT');
const createForm = reactive({
  code: '',
  name: '',
  description: '',
  initialCash: '0.00',
  benchmarkCode: '',
});
const cashForm = reactive({ amount: '', reason: '' });
let selectionEpoch = 0;
let listEpoch = 0;
const orderPage = ref(1);
const orderTotal = ref(0);
const positionPage = ref(1);
const positionTotal = ref(0);
const actionPage = ref(1);
const actionTotal = ref(0);
const editing = ref<AccountView | null>(null);
const cashAccount = ref<AccountView | null>(null);
const ledgerPage = ref(1);
const ledgerTotal = ref(0);
/** 丢弃账户切换前迟到的流水及对账响应。 */
async function refreshSelected() {
  if (!selected.value) return;
  const id = selected.value.id;
  const epoch = ++selectionEpoch;
  ledgerLoading.value = true;
  try {
    const [account, ledger, check, orders, positions, actions] = await Promise.all([
      getAccount(id),
      getAccountLedger(id, ledgerPage.value),
      reconcileAccount(id),
      getAccountOrders(id, orderPage.value),
      getAccountPositions(id, positionPage.value),
      getAccountCorporateActions(id, actionPage.value),
    ]);
    if (epoch !== selectionEpoch || selected.value?.id !== id) return;
    selected.value = account;
    ledgerRows.value = ledger.records;
    ledgerTotal.value = ledger.total;
    reconciliation.value = check;
    orderRows.value = orders.records;
    orderTotal.value = orders.total;
    positionRows.value = positions.records;
    positionTotal.value = positions.total;
    actionRows.value = actions.records;
    actionTotal.value = actions.total;
  } catch (failure) {
    if (epoch === selectionEpoch) ElMessage.error(message(failure));
  } finally {
    if (epoch === selectionEpoch) ledgerLoading.value = false;
  }
}
/** 分页失败可见，保留当前页面以便重试。 */
async function load() {
  const epoch = ++listEpoch;
  loading.value = true;
  pageError.value = '';
  try {
    const result = await queryAccounts(pageNo.value);
    if (epoch !== listEpoch) return;
    rows.value = result.records;
    total.value = result.total;
    if (selected.value) {
      const current = result.records.find((item) => item.id === selected.value?.id);
      if (current) selected.value = current;
    }
  } catch (failure) {
    if (epoch === listEpoch) pageError.value = message(failure);
  } finally {
    if (epoch === listEpoch) loading.value = false;
  }
}
/** 选择账户详情并绑定后续请求身份。 */
async function selectAccount(row: AccountView) {
  routeSerial++;
  orderInputEpoch++;
  orderVisible.value = false;
  orderAccount.value = null;
  orderPreview.value = null;
  selectionEpoch++;
  selected.value = row;
  ledgerPage.value = 1;
  orderPage.value = 1;
  positionPage.value = 1;
  actionPage.value = 1;
  ledgerTotal.value = 0;
  ledgerRows.value = [];
  reconciliation.value = null;
  await refreshSelected();
}
/** 清空表单后展示新建对话框。 */
function openCreate() {
  if (saving.value) return;
  editing.value = null;
  Object.assign(createForm, {
    code: '',
    name: '',
    description: '',
    initialCash: '0.00',
    benchmarkCode: '',
  });
  createVisible.value = true;
}
/** 后端在一笔事务提交账户和初始资金。 */
async function create() {
  if (
    !createForm.code.trim() ||
    !createForm.name.trim() ||
    !/^\d+(?:\.\d{1,2})?$/.test(createForm.initialCash)
  ) {
    ElMessage.warning('请填写账户编码、名称及有效金额');
    return;
  }
  if (saving.value) return;
  saving.value = true;
  const request = {
    code: createForm.code.trim(),
    name: createForm.name.trim(),
    description: createForm.description.trim() || undefined,
    initialCash: canonicalMoney(createForm.initialCash),
    benchmarkCode: createForm.benchmarkCode.trim() || undefined,
  };
  try {
    const account = editing.value
      ? await updateAccount(editing.value.id, {
          version: editing.value.version,
          name: request.name,
          description: request.description,
          benchmarkCode: request.benchmarkCode,
        })
      : await createAccount({ ...request, eventId: pendingEvent('create', request) });
    completeEvent('create', request);
    createVisible.value = false;
    await load();
    await selectAccount(account);
    ElMessage.success(editing.value ? '账户资料已保存' : '账户已创建');
  } catch (failure) {
    ElMessage.error(message(failure));
  } finally {
    saving.value = false;
  }
}
/** 切换状态带账户修订并由服务端校验活动预留。 */
async function toggle(account: AccountView) {
  if (saving.value) return;
  saving.value = true;
  try {
    await setAccountStatus(account.id, account.version, account.status !== 'ENABLED');
    await load();
    if (selected.value?.id === account.id) await refreshSelected();
  } catch (failure) {
    ElMessage.error(message(failure));
  } finally {
    saving.value = false;
  }
}
/** 打开虚拟入金或出金输入。 */
function cashDialog(direction: 'DEPOSIT' | 'WITHDRAW') {
  if (saving.value || !selected.value) return;
  cashAccount.value = selected.value;
  cashDirection.value = direction;
  Object.assign(cashForm, { amount: '', reason: '' });
  cashVisible.value = true;
}
/** 提交一个带新业务事件身份的资金事实并回读数据库原流水。 */
async function submitCash() {
  if (saving.value) return;
  if (
    !cashAccount.value ||
    !/^\d+(?:\.\d{1,2})?$/.test(cashForm.amount) ||
    canonicalMoney(cashForm.amount) === '0.00' ||
    !cashForm.reason.trim()
  ) {
    ElMessage.warning('请输入正金额及资金变动原因');
    return;
  }
  saving.value = true;
  const id = cashAccount.value.id;
  const request = {
    direction: cashDirection.value,
    amount: canonicalMoney(cashForm.amount),
    reason: cashForm.reason.trim(),
  };
  try {
    await postAccountCashFlow(id, {
      ...request,
      eventId: pendingEvent('cash', { id, ...request }),
    });
    completeEvent('cash', { id, ...request });
    cashVisible.value = false;
    await load();
    if (selected.value?.id === id) await refreshSelected();
    ElMessage.success(cashDirection.value === 'DEPOSIT' ? '入金已记账' : '出金已记账');
  } catch (failure) {
    ElMessage.error(message(failure));
  } finally {
    saving.value = false;
  }
}
/** 初始化日级委托输入与预览。 */
function openOrder() {
  if (!selected.value || saving.value) return;
  orderInputEpoch++;
  Object.assign(orderForm, { assetCode: '', side: 'BUY', quantity: '' });
  orderAccount.value = selected.value;
  orderPreview.value = null;
  orderVisible.value = true;
}
/** 同一账户/输入的预览和提交使用相同委托身份。 */
function orderRequest(account: AccountView, previewFingerprint?: string) {
  const payload = { account: account.id, code: orderForm.assetCode.trim().toUpperCase(), side: orderForm.side, quantity: orderForm.quantity.trim() };
  return { eventId: pendingEvent('order', payload), assetCode: payload.code, side: payload.side,
    quantity: payload.quantity, version: account.version, ...(previewFingerprint ? { previewFingerprint } : {}) };
}
async function previewOrder() {
  const account = orderAccount.value;
  const validQuantity = orderForm.side === 'BUY' ? /^[1-9][0-9]{0,11}$/.test(orderForm.quantity)
    : /^(?:0|[1-9][0-9]{0,11})(?:\.[0-9]{1,18})?$/.test(orderForm.quantity)
      && /[1-9]/.test(orderForm.quantity);
  if (!account || !/^[0-9]{6}\.(SH|SZ)$/.test(orderForm.assetCode.trim().toUpperCase()) || !validQuantity) {
    ElMessage.warning('请输入有效股票代码和数量'); return;
  }
  saving.value = true;
  const request = orderRequest(account);
  const epoch = orderInputEpoch;
  try {
    const preview = await previewAccountOrder(account.id, request);
    if (epoch === orderInputEpoch && orderVisible.value && orderAccount.value?.id === account.id) orderPreview.value = preview;
  }
  catch (failure) { ElMessage.error(message(failure)); }
  finally { saving.value = false; }
}
async function submitOrder() {
  const account = orderAccount.value;
  const preview = orderPreview.value;
  if (!account || !preview || saving.value || preview.assetCode !== orderForm.assetCode.trim().toUpperCase()
      || preview.side !== orderForm.side || preview.quantity !== orderForm.quantity.trim()) return;
  saving.value = true;
  const request = orderRequest(account, preview.fingerprint);
  const eventPayload = { account: account.id, code: request.assetCode, side: request.side, quantity: request.quantity };
  try {
    await submitAccountOrder(account.id, request);
    completeEvent('order', eventPayload);
    orderVisible.value = false;
    if (selected.value?.id === account.id) await refreshSelected();
    ElMessage.success('委托已提交');
  } catch (failure) { ElMessage.error(message(failure)); }
  finally { saving.value = false; }
}
async function cancelOrder(event: string) {
  if (!selected.value || saving.value) return;
  const accountId = selected.value.id;
  saving.value = true;
  try { await cancelAccountOrder(accountId, event); if (selected.value?.id === accountId) await refreshSelected(); ElMessage.success('委托已取消'); }
  catch (failure) { ElMessage.error(message(failure)); }
  finally { saving.value = false; }
}
function orderStatus(status: string) {
  return ({ PENDING: '待处理', FILLED: '已成交', REJECTED: '已拒绝', CANCELLED: '已取消' } as Record<string, string>)[status] || status;
}
function valuationLabel(kind: string) {
  return ({ CASH_ONLY: '纯现金估值', SECURITIES: '现金与持仓估值', PENDING_SECURITIES: '估值待确认' } as Record<string, string>)[kind] || '估值不可用';
}
function closeOrder() {
  if (saving.value) return;
  orderInputEpoch++;
  orderVisible.value = false;
}
/** 同义金额文本使用同一未决事件身份，避免模糊响应后改写小数位重复入账。 */
function canonicalMoney(value: string) {
  const [whole, fraction = ''] = value.split('.');
  return `${whole.replace(/^0+(?=\d)/, '')}.${fraction.padEnd(2, '0')}`;
}
/** 按金额展示精度格式化人民币。 */ function money(value: string) {
  return `${formatMoney(value)} 元`;
}
/** 保留服务端现金流水正负号。 */ function signed(value: string) {
  return `${value.startsWith('-') ? '' : '+'}${formatMoney(value)} 元`;
}
/** 为每次新操作产生独立业务身份。 */ function eventId() {
  return `WEB-${Date.now()}-${crypto.randomUUID()}`;
}
/** 将统一错误对象转换为页面提示。 */ function message(failure: unknown) {
  if (typeof failure === 'object' && failure && 'message' in failure)
    return String(failure.message);
  return '操作失败，请刷新后重试';
}
/** 编辑只替换基础资料；编码和初始资金保持创建事实。 */
function openEdit() {
  if (!selected.value || saving.value) return;
  editing.value = selected.value;
  Object.assign(createForm, {
    code: selected.value.code,
    name: selected.value.name,
    description: selected.value.description || '',
    initialCash: selected.value.initialCash,
    benchmarkCode: selected.value.benchmark?.targetCode || '',
  });
  createVisible.value = true;
}
/** 模糊网络结果重试及刷新后保留同内容业务身份，成功才清理。 */
function pendingEvent(kind: string, request: unknown) {
  const key = 'h-pending-' + kind;
  const payload = JSON.stringify(request);
  const pending = readPending(key);
  if (pending[payload]) return pending[payload];
  const id = eventId();
  pending[payload] = id;
  sessionStorage.setItem(key, JSON.stringify(pending));
  return id;
}
/** 成功只移除当前操作身份，保留其他账户或输入的未决资金事件。 */
function completeEvent(kind: string, request: unknown) {
  const key = 'h-pending-' + kind;
  const pending = readPending(key);
  delete pending[JSON.stringify(request)];
  sessionStorage.setItem(key, JSON.stringify(pending));
}
/** 原始未决事件列表只保存本地输入和业务身份，不保存可信余额。 */
function readPending(key: string): Record<string, string> {
  const raw = sessionStorage.getItem(key);
  if (raw) {
    try {
      const parsed: unknown = JSON.parse(raw);
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        return Object.fromEntries(
          Object.entries(parsed).filter((entry) => typeof entry[1] === 'string'),
        );
      }
    } catch {
      // 损坏的本地输入不作为业务事实。
    }
  }
  return {};
}
/** 流水类型用账户业务用语展示。 */
function eventLabel(kind: string) {
  return (
    (
      {
        INITIAL: '初始资金',
        DEPOSIT: '外部入金',
        WITHDRAW: '外部出金',
        RESERVE: '资金冻结',
        RELEASE: '释放冻结',
        SETTLEMENT: '成交扣款',
      } as Record<string, string>
    )[kind] || kind
  );
}
/** 从只读组合按H稳定身份直达；迟到路由响应不能覆盖手动选择或新路由。 */
watch(() => route.query.account, async (id) => {
  const serial = ++routeSerial;
  if (typeof id !== 'string' || !id) return;
  try {
    const account = await getAccount(id);
    if (serial === routeSerial) await selectAccount(account);
  } catch (failure) {
    if (serial === routeSerial) pageError.value = message(failure);
  }
}, { immediate: true });
onBeforeUnmount(() => {
  routeSerial++;
  listEpoch++;
  selectionEpoch++;
  orderInputEpoch++;
});
onMounted(load);
</script>
<style scoped>
.account-page {
  display: grid;
  gap: 18px;
}
.heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
h2,
h3,
p {
  margin: 0;
}
h2,
h3 {
  color: #263445;
}
p {
  margin-top: 6px;
  color: #8492a6;
  font-size: 13px;
}
.actions {
  display: flex;
  gap: 8px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  padding-top: 16px;
}
.detail {
  min-height: 220px;
}
.ledger {
  margin-top: 18px;
}
.warning {
  margin-top: 16px;
}
.action-evidence {
  max-height: 320px;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
