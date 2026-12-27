<template>
  <el-card class="configuration-card" v-loading="loading">
    <div class="configuration-heading">
      <h3>发布与配置历史</h3>
      <div>
        <el-button :disabled="busy" @click="load">刷新配置</el-button>
        <el-button
          v-if="editable"
          type="primary"
          :disabled="!state || busy || loading || draftDirty"
          :loading="busy"
          @click="submit"
        >
          {{ state?.fixedAssetType ? '提交完整调仓' : '发布已保存草稿' }}
        </el-button>
      </div>
    </div>
    <el-alert
      type="info"
      :closable="false"
      :title="
        strategy
          ? '配置来自策略原决策与组合采用，生效以服务端确认时间和北京时间09:15为准。'
          : '发布使用已保存草稿。请先保存并核对全部成员；生效以服务端确认时间和北京时间09:15为准。'
      "
    />
    <el-alert v-if="error" type="error" :closable="false" :title="error" class="spacing" />
    <template v-if="state">
      <p>
        首次固定类别：{{ state.fixedAssetType || '尚未发布' }}；估值初始基准：{{
          state.initialNetValue || '暂无'
        }}（不表示已计算净值）
      </p>
      <p v-if="state.archivedAt">
        已归档。估值截止日：{{ state.valuationCutoffDate || '无已生效配置' }}；
        <template v-if="latestSnapshot?.tradeDate === state.valuationCutoffDate">
          截止日原快照净值 {{ latestSnapshot.result.netValue }}。
        </template>
        <template v-else>截止日估值结果尚未生成。</template>
      </p>
      <h4>生效配置</h4>
      <template v-if="state.effective">
        <p>{{ state.effective.effectiveDate }} 生效 · {{ state.effective.id }}</p>
        <el-table :data="state.effective.members" row-key="assetCode">
          <el-table-column prop="assetCode" label="代码" />
          <el-table-column prop="assetName" label="名称" />
          <el-table-column prop="weightPercent" label="配置权重（%）" />
        </el-table>
        <p v-if="state.effective.cashWeightPercent !== null">
          配置现金：{{ state.effective.cashWeightPercent }}%
        </p>
      </template>
      <p v-else>暂无当前生效配置</p>
      <h4>待生效配置</h4>
      <el-table :data="state.pending" empty-text="暂无待生效配置">
        <el-table-column prop="effectiveDate" label="生效交易日" />
        <el-table-column label="成员 / 现金（%）" min-width="260">
          <template #default="{ row }">{{ summary(row) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110">
          <template #default="{ row }"
            ><el-button
              v-if="editable && row.canCancel"
              link
              type="danger"
              :disabled="busy"
              @click="cancel(row)"
              >撤销</el-button
            ></template
          >
        </el-table-column>
      </el-table>
      <h4>原配置历史</h4>
      <el-table :data="state.history" row-key="id" empty-text="暂无配置历史">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="record-detail">
              <p>配置身份：{{ row.id }}；来源版本：{{ row.sourceVersion }}</p>
              <p>
                成员有效日期：[{{ row.validFrom || '未生效' }},
                {{ row.validUntilExclusive || '延续' }})
              </p>
              <p v-if="row.replacedBy">替换为：{{ row.replacedBy }}</p>
              <p v-if="row.endedAt">结束操作时间（北京）：{{ beijing(row.endedAt) }}</p>
              <el-table :data="row.members">
                <el-table-column prop="assetCode" label="代码" />
                <el-table-column prop="assetName" label="提交时名称" />
                <el-table-column prop="weightPercent" label="配置权重（%）" />
              </el-table>
              <p v-if="row.cashWeightPercent !== null">配置现金：{{ row.cashWeightPercent }}%</p>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="提交时间（北京）" min-width="180"
          ><template #default="{ row }">{{ beijing(row.submittedAt) }}</template></el-table-column
        >
        <el-table-column prop="effectiveDate" label="生效交易日" width="130" />
        <el-table-column label="状态"
          ><template #default="{ row }">{{ labels[row.status] }}</template></el-table-column
        >
        <el-table-column label="完整成员 / 现金（%）" min-width="280"
          ><template #default="{ row }">{{ summary(row) }}</template></el-table-column
        >
      </el-table>
      <el-pagination
        class="spacing"
        layout="prev, pager, next, total"
        :current-page="pageNo"
        :page-size="20"
        :total="state.historyTotal"
        @current-change="changePage"
      />
      <p v-if="latestSnapshot">
        当前权重与现金漂移来自 {{ latestSnapshot.tradeDate }} 原快照；权重偏离见草稿成分表。
      </p>
      <p v-else>当前权重、现金漂移及权重偏离尚无成功估值快照。</p>
    </template>
  </el-card>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import {
  cancelPortfolioConfiguration,
  getPortfolioConfigurations,
  submitPortfolioConfiguration,
} from '/@/api/portfolio/portfolioApi';
import type {
  PortfolioConfigurationStateView,
  PortfolioConfigurationView,
  PortfolioSnapshot,
} from '/@/types/portfolio';

/** 操作版本使用本组件所见快照，失败保留草稿，由用户刷新确认冲突。 */
const props = defineProps<{
  strategy?: boolean;
  portfolioId: string;
  masterVersion: number;
  editable: boolean;
  draftDirty?: boolean;
  latestSnapshot?: PortfolioSnapshot | null;
}>();
const emit = defineEmits<{ (event: 'changed'): void }>();
const state = ref<PortfolioConfigurationStateView | null>(null);
const loading = ref(false);
const busy = ref(false);
const error = ref('');
const pageNo = ref(1);
let generation = 0;
const labels: Record<string, string> = {
  PENDING: '待生效',
  EFFECTIVE: '生效中',
  HISTORICAL: '历史生效',
  REPLACED: '已替换',
  CANCELLED: '已撤销',
};
const message = (failure: unknown) =>
  typeof failure === 'object' && failure && 'message' in failure
    ? String(failure.message)
    : '操作失败，请保留草稿并刷新确认状态';
const beijing = (value: string) =>
  new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai',
    dateStyle: 'short',
    timeStyle: 'medium',
    hour12: false,
  }).format(new Date(value));
const summary = (row: PortfolioConfigurationView) =>
  row.members.map((member) => `${member.assetCode} ${member.weightPercent}%`).join('；') +
  (row.cashWeightPercent === null ? '' : `；现金 ${row.cashWeightPercent}%`);

async function load() {
  const current = ++generation;
  loading.value = true;
  error.value = '';
  try {
    const result = await getPortfolioConfigurations(props.portfolioId, pageNo.value);
    if (current === generation) state.value = result;
  } catch (failure) {
    if (current === generation) {
      state.value = null;
      error.value = message(failure);
    }
  } finally {
    if (current === generation) loading.value = false;
  }
}

async function act(configuration?: PortfolioConfigurationView) {
  if (
    !state.value ||
    busy.value ||
    loading.value ||
    !props.editable ||
    (!configuration && props.draftDirty)
  )
    return;
  const id = props.portfolioId;
  const version = state.value.version;
  const current = generation;
  busy.value = true;
  error.value = '';
  try {
    await ElMessageBox.confirm(
      configuration
        ? '撤销此待生效配置？被替换的旧配置不会恢复。'
        : '确认以已保存草稿提交完整配置？同一生效日原待生效项将被替换。',
      '确认配置',
      { type: 'warning', confirmButtonText: '确定', cancelButtonText: '取消' },
    );
    if (
      current !== generation ||
      id !== props.portfolioId ||
      !props.editable ||
      (!configuration && props.draftDirty)
    )
      return;
    const result = configuration
      ? await cancelPortfolioConfiguration(id, configuration.id, version)
      : await submitPortfolioConfiguration(id, version);
    if (current === generation) {
      state.value = result;
      pageNo.value = 1;
      emit('changed');
    }
  } catch (failure) {
    if (current === generation && failure !== 'cancel' && failure !== 'close')
      error.value = message(failure);
  } finally {
    if (current === generation) busy.value = false;
  }
}
const submit = () => act();
const cancel = (configuration: PortfolioConfigurationView) => act(configuration);
function changePage(page: number) {
  pageNo.value = page;
  void load();
}
watch(
  () => props.portfolioId,
  () => {
    state.value = null;
    pageNo.value = 1;
    busy.value = false;
    void load();
  },
  { immediate: true },
);
watch(
  () => props.masterVersion,
  () => {
    if (!busy.value) void load();
  },
);
onBeforeUnmount(() => {
  generation++;
});
</script>

<style scoped>
.configuration-card {
  margin-top: 20px;
}
.configuration-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.spacing {
  margin-top: 14px;
}
.record-detail {
  padding: 12px 24px;
}
</style>
