<template>
  <el-card class="valuations" v-loading="loading">
    <template #header>日级理论净值与原快照</template>
    <div class="actions">
      <el-date-picker
        v-model="throughDate"
        type="date"
        value-format="YYYY-MM-DD"
        placeholder="补算截止日"
      />
      <el-button
        :disabled="loading || running || !throughDate"
        :loading="running"
        @click="calculate()"
        >顺序补算</el-button
      >
      <el-button :disabled="running || loading" @click="load()">刷新原记录</el-button>
    </div>
    <el-alert v-if="error" type="error" :closable="false" :title="error" />
    <el-alert v-if="notice" type="info" :closable="false" :title="notice" />
    <el-alert
      v-if="state?.lastAttempt?.diagnostic"
      type="warning"
      :closable="false"
      :title="`上次估值未完成：${state.lastAttempt.diagnostic}`"
    />
    <template v-if="state?.latest">
      <p>
        最近成功：{{ state.latest.tradeDate }} · 理论净值 {{ state.latest.result.netValue }} ·
        当日收益 {{ percent(state.latest.result.dailyReturn) }}%
      </p>
      <p>
        等权参考净值 {{ state.latest.result.equalNetValue }} ·
        {{
          state.latest.result.equalObservation
            ? `等权当日收益 ${percent(state.latest.result.equalReturn!)}%`
            : '当日无非现金成员，收益不适用'
        }}
      </p>
      <p>
        当前现金 {{ percent(state.latest.result.cashWeight) }}% · 数据日期
        {{ state.latest.tradeDate }}
      </p>
    </template>
    <el-empty
      v-else-if="!loading && !error"
      description="尚无成功估值；发布初始1.0不属于日终结果"
    />
    <el-table :data="state?.history.records || []" row-key="id">
      <el-table-column prop="tradeDate" label="交易日" width="125" />
      <el-table-column prop="revision" label="修订" width="65" />
      <el-table-column label="状态" width="100"
        ><template #default="{ row }">{{
          row.valid ? '有效原记录' : '已失效保留'
        }}</template></el-table-column
      >
      <el-table-column label="净值" min-width="190"
        ><template #default="{ row }">{{ row.result.netValue }}</template></el-table-column
      >
      <el-table-column label="操作" width="170">
        <template #default="{ row }">
          <el-button link @click="selected = row">原依据</el-button>
          <el-button v-if="row.valid" link :disabled="running" @click="revise(row)"
            >显式修订</el-button
          >
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      v-if="state"
      :current-page="pageNo"
      :page-size="20"
      :total="state.history.total"
      layout="prev, pager, next, total"
      @current-change="changePage"
    />
    <el-dialog
      :model-value="!!selected"
      title="原快照与成分依据"
      width="90%"
      @close="selected = null"
    >
      <template v-if="selected">
        <p>
          {{ selected.tradeDate }} · 配置 {{ selected.configurationId }} · 原快照
          {{ selected.id }} · 前序 {{ selected.previousSnapshotId || '初始基准' }}
        </p>
        <p v-if="!selected.valid">
          已被 {{ selected.invalidatedBy }} 修订或影响，保留原记录供追溯。
        </p>
        <el-table :data="selected.result.members" row-key="assetCode">
          <el-table-column prop="assetCode" label="标的" min-width="120" />
          <el-table-column label="配置权重%"
            ><template #default="{ row }">{{
              percent(row.configuredWeight)
            }}</template></el-table-column
          >
          <el-table-column label="当前权重%"
            ><template #default="{ row }">{{
              percent(row.currentWeight)
            }}</template></el-table-column
          >
          <el-table-column label="偏离(百分点)"
            ><template #default="{ row }">{{
              percent(row.currentWeight, row.configuredWeight)
            }}</template></el-table-column
          >
          <el-table-column prop="referencePrice" label="期初参考价" min-width="190" />
          <el-table-column prop="close" label="收盘" min-width="190" />
          <el-table-column prop="endValue" label="理论价值" min-width="190" />
        </el-table>
        <p>
          现金：{{ percent(selected.result.cashWeight) }}% · 现金理论价值
          {{ selected.result.cashValue }}
        </p>
        <details>
          <summary>行情与权益原依据</summary>
          <pre>{{ JSON.stringify(selected.result.evidence, null, 2) }}</pre>
        </details>
      </template>
    </el-dialog>
  </el-card>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import {
  calculatePortfolioValuations,
  getPortfolioValuations,
} from '/@/api/portfolio/portfolioApi';
import type { PortfolioSnapshot, PortfolioValuationState } from '/@/types/portfolio';
import { valuationPercent as percent } from '/@/utils/portfolioValuation';

/** G4原结果交互；有效链与原历史分列，失败保留并明确标记上次结果。 */
const props = defineProps<{ portfolioId: string }>();
const emit = defineEmits<{
  (event: 'latest', value: PortfolioSnapshot | null): void;
  (event: 'changed'): void;
}>();
const state = ref<PortfolioValuationState | null>(null);
const selected = ref<PortfolioSnapshot | null>(null);
const loading = ref(false);
const running = ref(false);
const error = ref('');
const notice = ref('');
const throughDate = ref('');
const pageNo = ref(1);
let generation = 0;
let requestSerial = 0;

/** HTTP业务拒绝为ApiResponse对象，保留服务端诊断及原成功结果。 */
function message(failure: unknown, fallback: string) {
  if (failure && typeof failure === 'object' && 'message' in failure) {
    const detail = (failure as { message?: unknown }).message;
    if (typeof detail === 'string' && detail.trim()) return detail;
  }
  return fallback;
}

/** 同目标分页也隔离迟到请求，加载失败不将旧结果标为最新成功查询。 */
async function load() {
  const current = ++requestSerial;
  const target = generation;
  loading.value = true;
  error.value = '';
  try {
    const result = await getPortfolioValuations(props.portfolioId, pageNo.value);
    if (current !== requestSerial || target !== generation) return;
    state.value = result;
    emit('latest', result.latest);
  } catch (failure) {
    if (current === requestSerial && target === generation) {
      error.value = message(failure, '原快照读取失败，仍显示上次结果');
    }
  } finally {
    if (current === requestSerial && target === generation) loading.value = false;
  }
}

/** 单次完整请求后刷新有效链，超时/失败不自动重试副作用。 */
async function calculate(revision?: PortfolioSnapshot, reason?: string) {
  if (running.value) return;
  const target = generation;
  running.value = true;
  error.value = '';
  notice.value = '';
  try {
    const result = await calculatePortfolioValuations(props.portfolioId, {
      throughDate: revision?.tradeDate || throughDate.value,
      ...(revision ? { revisesSnapshotId: revision.id, reason } : {}),
    });
    if (target !== generation) return;
    notice.value =
      result.diagnostic ||
      `本次完成${result.calculatedDays}个交易日，最近成功${result.latestDate || '暂无'}`;
    pageNo.value = 1;
    await load();
    if (target === generation) emit('changed');
  } catch (failure) {
    if (target === generation)
      error.value = message(failure, '估值失败，请检查依赖后重试');
  } finally {
    if (target === generation) running.value = false;
  }
}

/** 修订必须明确原记录及原因，提示后继需重新补算。 */
async function revise(snapshot: PortfolioSnapshot) {
  const target = generation;
  try {
    const answer = await ElMessageBox.prompt(
      `修订${snapshot.tradeDate}将保留原依据，并使该日及后续快照失效；后续须重新顺序补算。`,
      '显式修订',
      {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        inputPlaceholder: '修订原因',
        inputValidator: (value) =>
          (!!value?.trim() && value.length <= 500) || '请填写不超过500字符的原因',
      },
    );
    if (target === generation) await calculate(snapshot, answer.value.trim());
  } catch (failure) {
    // 关闭确认框无计算副作用；接口失败由calculate展示。
  }
}

/** 翻页只读原记录。 */
function changePage(page: number) {
  pageNo.value = page;
  void load();
}

watch(
  () => props.portfolioId,
  () => {
    generation++;
    requestSerial++;
    state.value = null;
    selected.value = null;
    running.value = false;
    notice.value = '';
    pageNo.value = 1;
    emit('latest', null);
    void load();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  generation++;
  requestSerial++;
});
</script>

<style scoped>
.valuations {
  margin-top: 20px;
}
.actions {
  display: flex;
  gap: 12px;
  margin-bottom: 12px;
}
pre {
  max-height: 360px;
  overflow: auto;
}
</style>
