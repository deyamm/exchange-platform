<template>
  <el-card class="draft-editor" v-loading="loading" shadow="never">
    <template #header>
      <div class="header">
        <div>
          <strong>草稿成分与权重</strong>
          <p>{{ editable ? '编辑内容仅在保存后写入草稿。' : '此组合的草稿配置只读。' }}</p>
        </div>
        <div v-if="editable" class="actions">
          <el-button :disabled="!ready || members.length === 0 || saving" @click="equalWeight"
            >等权分配</el-button
          >
          <el-button
            type="primary"
            :disabled="!ready || saving || !dirty"
            :loading="saving"
            @click="save"
            >保存草稿</el-button
          >
          <el-button type="success" :disabled="!canSubmit" :loading="saving" @click="submit">
            {{ configurationState?.fixedAssetType ? '提交完整调仓' : '发布已保存草稿' }}
          </el-button>
        </div>
      </div>
    </template>
    <el-alert v-if="error" type="error" :closable="false" :title="error" />
    <el-button v-if="!ready && !loading" @click="load">重新加载</el-button>
    <template v-if="ready">
      <div v-if="editable" class="target-search">
        <el-select
          v-model="assetType"
          aria-label="标的类别"
          :disabled="lockedType !== null || saving"
        >
          <el-option label="股票" value="STOCK" />
          <el-option label="指数" value="INDEX" />
        </el-select>
        <TargetSearchBox
          v-if="!saving"
          :key="searchKey"
          :target-type="lockedType || assetType"
          placeholder="搜索已发布股票或指数，点击逐项添加"
          @select="add"
        />
      </div>
      <p v-if="configurationState?.pending.length" class="pending-notice">
        存在未生效配置，请待其生效或撤销后再提交。
      </p>
      <el-button v-if="editable" link :disabled="saving" @click="loadConfigurations()"
        >刷新提交状态</el-button
      >
      <el-table :data="members" :row-key="memberKey" height="380" empty-text="暂无草稿成员">
        <el-table-column label="代码" min-width="145">
          <template #default="{ row }">
            <el-button link type="primary" @click="navigate(row)">{{ row.assetCode }}</el-button>
          </template>
        </el-table-column>
        <el-table-column prop="assetName" label="名称" min-width="130" />
        <el-table-column label="草稿配置权重（%）" width="205">
          <template #default="{ row }">
            <el-input
              v-if="editable"
              v-model="row.weightPercent"
              class="weight-input"
              :disabled="saving"
              inputmode="decimal"
              aria-label="配置权重百分比"
            />
            <span v-else>{{ formatPercent(row.weightPercent) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="当前权重 / 生效配置偏离" min-width="210">
          <template #default="{ row }">{{ currentWeight(row.assetCode) }}</template>
        </el-table-column>
        <el-table-column v-if="editable" label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              :icon="ArrowUp"
              aria-label="上移"
              :disabled="row.orderIndex === 0 || saving"
              @click="move(row, -1)"
            />
            <el-button
              link
              :icon="ArrowDown"
              aria-label="下移"
              :disabled="row.orderIndex === members.length - 1 || saving"
              @click="move(row, 1)"
            />
            <el-button link type="danger" :disabled="saving" @click="remove(row)">移除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="totals">
        <span
          >草稿标的合计：{{
            totals.total === '输入无效' ? totals.total : formatPercent(totals.total)
          }}%</span
        >
        <span v-if="assetClass === 'STOCK'"
          >未分配现金：{{
            totals.cash === '输入无效' ? totals.cash : formatPercent(totals.cash)
          }}%</span
        >
        <span v-else-if="assetClass === 'INDEX'">指数组合不含现金；提交前须满100%</span>
        <span v-else>无成员，计算属性未知</span>
        <span v-if="dirty">有未保存编辑</span>
      </div>
      <el-alert
        class="facts"
        type="info"
        :closable="false"
        title="先保存草稿，再发布或提交调仓。生效配置与历史记录请查看“配置历史”。"
      />
    </template>
  </el-card>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { ArrowUp, ArrowDown } from '@element-plus/icons-vue';
import { draftContentKey } from '/@/utils/portfolioDraft';
import { formatPercent } from '/@/utils/investmentDisplay';
import TargetSearchBox from '/@/components/common/TargetSearchBox.vue';
import { useTargetNavigation } from '/@/utils/useTargetNavigation';
import {
  equalWeightPortfolioDraft,
  getPortfolioDraft,
  savePortfolioDraft,
  getPortfolioConfigurations,
  submitPortfolioConfiguration,
} from '/@/api/portfolio/portfolioApi';
import type {
  PortfolioDraftMember,
  PortfolioDraftView,
  PortfolioMemberAssetType,
  PortfolioConfigurationStateView,
} from '/@/types/portfolio';
import type { TargetRef } from '/@/types/targetScope';
import type { PortfolioSnapshot } from '/@/types/portfolio';
import { valuationPercent } from '/@/utils/portfolioValuation';

/** P-02局部编辑副本；请求按目标代次隔离，失败保留原输入。 */
const props = defineProps<{
  portfolioId: string;
  initialAssetTypes: PortfolioMemberAssetType[];
  editable: boolean;
  masterVersion?: number;
  latestSnapshot?: PortfolioSnapshot | null;
  active?: boolean;
}>();
const emit = defineEmits<{
  (event: 'saved'): void;
  (event: 'dirty-change', value: boolean): void;
}>();

/** 按最近成功原快照配置比较，不用可变草稿作为偏离基准。 */
function currentWeight(code: string): string {
  const snapshot = props.latestSnapshot;
  if (!snapshot) return '尚未生成';
  const member = snapshot.result.members.find((row) => row.assetCode === code);
  return member
    ? `${valuationPercent(member.currentWeight)}% / ${valuationPercent(
        member.currentWeight,
        member.configuredWeight,
      )}百分点（${snapshot.tradeDate}）`
    : `不在${snapshot.tradeDate}快照成员中`;
}
const { navigateToTarget } = useTargetNavigation();
const loading = ref(false);
const ready = ref(false);
const saving = ref(false);
const error = ref('');
const version = ref(0);
const assetType = ref<PortfolioMemberAssetType>('STOCK');
const searchKey = ref(0);
const members = ref<PortfolioDraftMember[]>([]);
const committed = ref('[]');
const configurationState = ref<PortfolioConfigurationStateView | null>(null);
let generation = 0;
let configurationSerial = 0;
const lockedType = computed(
  () => props.initialAssetTypes[0] || members.value[0]?.assetType || null,
);
const assetClass = computed(() => lockedType.value);
const dirty = computed(() => draftContentKey(members.value) !== committed.value);
const canSubmit = computed(
  () =>
    ready.value &&
    props.editable &&
    !saving.value &&
    !dirty.value &&
    configurationState.value !== null &&
    configurationState.value.pending.length === 0,
);

const totals = computed(() => {
  // 用整数刻度精确显示合计；原输入字符串始终独立，不将展示值写回权重。
  const scale = 1000000000000n;
  let total = 0n;
  for (const member of members.value) {
    if (!/^\d+(\.\d{0,12})?$/.test(member.weightPercent))
      return { total: '输入无效', cash: '输入无效' };
    const [whole, fraction = ''] = member.weightPercent.split('.');
    total += BigInt(whole) * scale + BigInt(fraction.padEnd(12, '0'));
  }
  const format = (value: bigint) => {
    const sign = value < 0n ? '-' : '';
    const absolute = value < 0n ? -value : value;
    return `${sign}${absolute / scale}.${String(absolute % scale).padStart(12, '0')}`;
  };
  return { total: format(total), cash: format(100n * scale - total) };
});

/** 只接受当前目标的响应，失败时禁用写入并允许重新加载。 */
async function load() {
  const current = ++generation;
  configurationSerial++;
  configurationState.value = null;
  loading.value = true;
  ready.value = false;
  saving.value = false;
  error.value = '';
  members.value = [];
  searchKey.value++;
  try {
    const result = await getPortfolioDraft(props.portfolioId);
    if (current !== generation) return;
    apply(result);
    ready.value = true;
    await loadConfigurations(current);
  } catch (failure) {
    if (current === generation) error.value = message(failure, '草稿加载失败');
  } finally {
    if (current === generation) loading.value = false;
  }
}

/** 服务端成功事实复制到本地，不与原对象共享可变数组。 */
function apply(draft: PortfolioDraftView) {
  version.value = draft.version;
  members.value = draft.members.map((member) => ({ ...member }));
  committed.value = draftContentKey(members.value);
}

function memberKey(member: PortfolioDraftMember) {
  return `${member.assetType}:${member.assetCode}`;
}

/** 公共搜索器保留完整身份，P服务保存时仍复核类别、存续及重复项。 */
function add(target: TargetRef) {
  if (saving.value || !ready.value) return;
  if (target.targetType !== 'STOCK' && target.targetType !== 'INDEX') return;
  if (lockedType.value && target.targetType !== lockedType.value) {
    error.value = '成员类别与组合不一致';
    return;
  }
  if (
    members.value.some(
      (member) => member.assetType === target.targetType && member.assetCode === target.targetCode,
    )
  ) {
    error.value = '该标的已在草稿中';
    return;
  }
  members.value.push({
    assetType: target.targetType,
    assetCode: target.targetCode,
    assetName: target.targetName,
    weightPercent: '0',
    orderIndex: members.value.length,
  });
  searchKey.value++;
}

/** 成员始终按完整集合操作，删除后重排连续顺序。 */
function remove(member: PortfolioDraftMember) {
  members.value.splice(members.value.indexOf(member), 1);
  reorder();
}

function move(member: PortfolioDraftMember, direction: -1 | 1) {
  const index = members.value.indexOf(member);
  const next = index + direction;
  if (next < 0 || next >= members.value.length) return;
  members.value.splice(index, 1);
  members.value.splice(next, 0, member);
  reorder();
}

function reorder() {
  members.value.forEach((member, index) => {
    member.orderIndex = index;
  });
}

/** 直接复用已有标的导航，完整后缀不丢失。 */
function navigate(member: PortfolioDraftMember) {
  void navigateToTarget({
    targetType: member.assetType,
    targetCode: member.assetCode,
    targetName: member.assetName,
  });
}

function message(failure: unknown, fallback: string) {
  if (failure instanceof Error) return failure.message;
  if (failure && typeof failure === 'object' && 'message' in failure) {
    const detail = (failure as { message?: unknown }).message;
    if (typeof detail === 'string' && detail.trim()) return detail;
  }
  return fallback;
}

/** 保存是唯一成员写入动作；失败保留当前副本。 */
async function save() {
  if (saving.value || !ready.value || !dirty.value || !props.editable) return;
  const current = generation;
  const id = props.portfolioId;
  const copy = members.value.map((member) => ({ ...member }));
  saving.value = true;
  error.value = '';
  try {
    const result = await savePortfolioDraft(id, version.value, copy);
    if (current !== generation) return;
    apply(result);
    emit('saved');
    ElMessage.success('草稿配置已保存');
  } catch (failure) {
    if (current === generation) error.value = message(failure, '草稿保存失败');
  } finally {
    if (current === generation) saving.value = false;
  }
}

/** 等权只修改当前副本，末项尾差由服务端Decimal规则确定。 */
async function equalWeight() {
  if (saving.value || members.value.length === 0) return;
  const current = generation;
  saving.value = true;
  error.value = '';
  try {
    const weights = await equalWeightPortfolioDraft(
      props.portfolioId,
      version.value,
      members.value.length,
    );
    if (current !== generation) return;
    members.value.forEach((member, index) => {
      member.weightPercent = weights[index];
    });
  } catch (failure) {
    if (current === generation) error.value = message(failure, '等权分配失败');
  } finally {
    if (current === generation) saving.value = false;
  }
}

/** 配置状态只控制提交可用性，最终规则仍由后端在事务内重新检查。 */
async function loadConfigurations(current = generation) {
  const serial = ++configurationSerial;
  configurationState.value = null;
  try {
    const state = await getPortfolioConfigurations(props.portfolioId);
    if (current === generation && serial === configurationSerial) configurationState.value = state;
  } catch (failure) {
    if (current === generation && serial === configurationSerial)
      error.value = message(failure, '配置状态读取失败，暂不能提交');
  }
}

/** 仅发布已保存副本；后端在实际冻结前执行完整校验，不自动重放失败写入。 */
async function submit() {
  if (!canSubmit.value) return;
  const current = generation;
  const id = props.portfolioId;
  const expectedVersion = version.value;
  saving.value = true;
  error.value = '';
  try {
    await ElMessageBox.confirm(
      '确认以已保存草稿提交完整配置？配置按交易日北京时间09:15生效。',
      '确认配置',
      {
        type: 'warning',
        confirmButtonText: '确定',
        cancelButtonText: '取消',
      },
    );
    if (current !== generation || id !== props.portfolioId || !props.editable || dirty.value)
      return;
    const state = await submitPortfolioConfiguration(id, expectedVersion);
    if (current !== generation) return;
    configurationSerial++;
    configurationState.value = state;
    version.value = state.version;
    emit('saved');
    ElMessage.success('配置已提交，等待生效');
  } catch (failure) {
    if (current === generation && failure !== 'cancel' && failure !== 'close') {
      error.value = message(failure, '配置提交失败');
    }
  } finally {
    if (current === generation) saving.value = false;
  }
}

watch(dirty, (value) => emit('dirty-change', value), { immediate: true });
watch(
  () => props.active,
  (active) => {
    if (active && !saving.value) {
      if (dirty.value) void loadConfigurations();
      else void load();
    }
  },
);
watch(
  () => props.masterVersion,
  (value) => {
    if (value && value > version.value && !saving.value) {
      if (!dirty.value) void load();
      else void loadConfigurations();
    }
  },
);
watch(
  () => props.portfolioId,
  () => {
    void load();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  generation++;
});
</script>

<style scoped>
.draft-editor {
  margin-top: 18px;
}
.header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}
.header p {
  margin: 6px 0 0;
  color: var(--el-text-color-secondary);
}
.actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}
.target-search {
  display: flex;
  gap: 12px;
  margin: 12px 0;
}
.target-search .stock-search-box {
  max-width: 520px;
}

.totals {
  display: flex;
  justify-content: flex-end;
  gap: 24px;
  margin-top: 14px;
}
.facts {
  margin-top: 14px;
}
</style>
