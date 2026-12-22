<template>
  <div class="account-page">
    <el-card shadow="never"
      ><template #header
        ><div class="heading">
          <div>
            <h2>模拟账户</h2>
            <p>日常自定义账户与资金流水</p>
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
            <el-button :disabled="saving" @click="cashDialog('DEPOSIT')">入金</el-button
            ><el-button :disabled="saving" @click="cashDialog('WITHDRAW')">出金</el-button
            ><el-button :disabled="saving" @click="openEdit">编辑资料</el-button
            ><el-button :disabled="saving" @click="refreshSelected">刷新</el-button>
          </div>
        </div></template
      >
      <el-descriptions :column="4" border
        ><el-descriptions-item label="账户类型">日常自定义</el-descriptions-item
        ><el-descriptions-item label="初始资金">{{
          money(selected.initialCash)
        }}</el-descriptions-item
        ><el-descriptions-item label="现金余额">{{ money(selected.cash) }}</el-descriptions-item
        ><el-descriptions-item label="可用资金">{{
          money(selected.available)
        }}</el-descriptions-item
        ><el-descriptions-item label="冻结资金">{{ money(selected.frozen) }}</el-descriptions-item
        ><el-descriptions-item label="资金份额">{{ selected.shares }}</el-descriptions-item
        ><el-descriptions-item label="净值段">{{
          selected.segment || '未建立'
        }}</el-descriptions-item
        ><el-descriptions-item label="估值状态">{{
          selected.valuationKind === 'CASH_ONLY' ? '纯现金估值' : '估值待确认'
        }}</el-descriptions-item></el-descriptions
      >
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
  </div>
</template>
<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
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
} from '/@/api/account/accountApi';
import type { AccountLedgerView, AccountReconciliationView, AccountView } from '/@/types/account';
const rows = ref<AccountView[]>([]);
const selected = ref<AccountView | null>(null);
const ledgerRows = ref<AccountLedgerView[]>([]);
const reconciliation = ref<AccountReconciliationView | null>(null);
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
    const [account, ledger, check] = await Promise.all([
      getAccount(id),
      getAccountLedger(id, ledgerPage.value),
      reconcileAccount(id),
    ]);
    if (epoch !== selectionEpoch || selected.value?.id !== id) return;
    selected.value = account;
    ledgerRows.value = ledger.records;
    ledgerTotal.value = ledger.total;
    reconciliation.value = check;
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
  selectionEpoch++;
  selected.value = row;
  ledgerPage.value = 1;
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
/** 同义金额文本使用同一未决事件身份，避免模糊响应后改写小数位重复入账。 */
function canonicalMoney(value: string) {
  const [whole, fraction = ''] = value.split('.');
  return `${whole.replace(/^0+(?=\d)/, '')}.${fraction.padEnd(2, '0')}`;
}
/** 以原始十进制字符串展示人民币金额。 */ function money(value: string) {
  return `${value} 元`;
}
/** 保留服务端现金流水正负号。 */ function signed(value: string) {
  return `${value.startsWith('-') ? '' : '+'}${value} 元`;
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
</style>
