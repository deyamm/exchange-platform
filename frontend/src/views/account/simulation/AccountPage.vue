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
      <el-table v-loading="loading" :data="rows" row-key="id"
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
        ><el-table-column label="操作" width="160" fixed="right"
          ><template #default="scope"
            ><el-button link type="primary" @click="openDetail(scope.row)">详情</el-button>
            <el-button link type="primary" :disabled="saving" @click.stop="toggle(scope.row)">{{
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
    <el-dialog
      v-model="createVisible"
      title="新建模拟账户"
      :close-on-click-modal="false"
      :show-close="!saving"
      width="500px"
      destroy-on-close
      ><el-form label-width="92px"
        ><el-form-item label="账户编码"
          ><el-input v-model="createForm.code" maxlength="64" /></el-form-item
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
            inputmode="decimal"
            placeholder="例如 10000.00" /></el-form-item
        ><el-form-item label="指数基准"
          ><el-input
            v-model="createForm.benchmarkCode"
            placeholder="可选，例如 000300.SH" /></el-form-item></el-form
      ><template #footer
        ><el-button :disabled="saving" @click="createVisible = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="create">创建</el-button></template
      ></el-dialog
    >
  </div>
</template>
<script setup lang="ts">
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { formatMoney } from '/@/utils/investmentDisplay';
import { createAccount, queryAccounts, setAccountStatus } from '/@/api/account/accountApi';
import type { AccountView } from '/@/types/account';

const route = useRoute();
const router = useRouter();
const rows = ref<AccountView[]>([]);
const pageNo = ref(1);
const total = ref(0);
const loading = ref(false);
const saving = ref(false);
const pageError = ref('');
const createVisible = ref(false);
const createForm = reactive({ code: '', name: '', description: '', initialCash: '0.00', benchmarkCode: '' });
let listEpoch = 0;

/** 与组合列表一致，按稳定账户身份进入独立详情页。 */
function openDetail(row: AccountView) {
  void router.push(`/account/simulation/${encodeURIComponent(row.id)}`);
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
  } catch (failure) {
    if (epoch === listEpoch) pageError.value = message(failure);
  } finally {
    if (epoch === listEpoch) loading.value = false;
  }
}
/** 清空表单后展示新建对话框。 */
function openCreate() {
  if (saving.value) return;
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
    const account = await createAccount({ ...request, eventId: pendingEvent('create', request) });
    completeEvent('create', request);
    createVisible.value = false;
    await load();
    openDetail(account);
    ElMessage.success('账户已创建');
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
/** 按金额展示精度格式化人民币。 */ function money(value: string) {
  return `${formatMoney(value)} 元`;
}
/** 为每次新操作产生独立业务身份。 */ function eventId() {
  return `WEB-${Date.now()}-${crypto.randomUUID()}`;
}
/** 将统一错误对象转换为页面提示。 */ function message(failure: unknown) {
  if (typeof failure === 'object' && failure && 'message' in failure)
    return String(failure.message);
  return '操作失败，请刷新后重试';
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
/** 保留只读组合等现有入口的账户身份链接。 */
watch(() => route.query.account, (id) => {
  if (typeof id === 'string' && id) void router.replace(`/account/simulation/${encodeURIComponent(id)}`);
}, { immediate: true });
onBeforeUnmount(() => { listEpoch++; });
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
.pager {
  display: flex;
  justify-content: flex-end;
  padding-top: 16px;
}
</style>
