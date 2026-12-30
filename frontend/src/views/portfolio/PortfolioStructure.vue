<template>
  <section class="portfolio-structure" data-testid="portfolio-structure" v-loading="loading">
    <h3>组合结构分析</h3>
    <div class="query-panel">
      <el-form inline label-position="top" size="default" @submit.prevent="load">
        <el-form-item label="结构日期" class="query-field query-field--date">
          <el-date-picker
            v-model="form.asOfDate"
            type="date"
            value-format="YYYY-MM-DD"
            :clearable="false"
          />
        </el-form-item>
        <el-form-item label="收益观察区间" class="query-field query-field--date-range">
          <el-date-picker
            v-model="form.fromDate"
            type="date"
            value-format="YYYY-MM-DD"
            :clearable="false"
          />
          至
          <el-date-picker
            v-model="form.toDate"
            type="date"
            value-format="YYYY-MM-DD"
            :clearable="false"
          />
        </el-form-item>
        <el-form-item label="证券权重分母" class="query-field query-field--select">
          <el-select v-model="form.weightBasis">
            <el-option label="总资产" value="TOTAL" />
            <el-option label="非现金资产" value="SECURITIES" />
          </el-select>
        </el-form-item>
        <el-form-item label="前N大成分" class="query-field query-field--number">
          <el-input-number v-model="form.topN" :min="1" :max="500" />
        </el-form-item>
        <el-form-item class="query-field query-field--actions">
          <el-button type="primary" native-type="submit" data-testid="structure-query">
            查询结构
          </el-button>
        </el-form-item>
      </el-form>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <p v-if="!result && !loading && !error">请选择日期查询；查询不产生估值或配置。</p>
    <template v-if="result">
      <div class="analysis-panel">
      <p data-testid="structure-basis" class="result-heading">
        以下为已查询结果：{{ result.asOfDate }} · 组合估值；配置 {{ result.configurationId }} （{{
          result.effectiveDate
        }}生效）；估值记录 {{ result.snapshotId || '该日无有效估值记录' }} / 修订
        {{ result.snapshotRevision ?? '未知' }}。
      </p>
      <details class="basis">
        <summary>权重口径与数据依据</summary>
        <p>
          数量包含零权重成员，不含现金；证券权重按{{
            result.weightBasis === 'TOTAL' ? '总资产' : '非现金资产'
          }}计算。权重偏离为当前权重减配置权重，单位为百分点。
        </p>
        <p>
          配置分母 {{ result.rules.configuredDenominator }}；当前分母
          {{ result.rules.currentDenominator ?? '不可用' }}。
        </p>
      </details>
      <p data-testid="structure-cash" class="info-strip">
        现金单列（始终以总资产为分母）：配置 {{ valuationPercent(result.cash.configuredWeight) }}%，
        当前 {{ percent(result.cash.currentWeight) }}。
      </p>
      <el-alert
        v-for="diagnostic in result.diagnostics"
        :key="diagnostic"
        :title="diagnostic"
        type="info"
        :closable="false"
      />
      </div>
      <div class="analysis-panel">
      <h4>结构分布</h4>
      <p>板块允许交叉归属，合计可超过100%；UNKNOWN为历史依据未覆盖，不代表没有归属。</p>
      <div class="distribution-grid">
        <div v-for="dimension in dimensions" :key="dimension.key" class="distribution">
          <h4>{{ dimension.label }}</h4>
          <el-table :data="result.distributions[dimension.key]" row-key="label" border>
            <el-table-column prop="label" label="分类" />
            <el-table-column label="数量 / 占比"
              ><template #default="{ row }"
                >{{ row.count }} / {{ percent(row.countRatio) }}</template
              ></el-table-column
            >
            <el-table-column label="配置权重"
              ><template #default="{ row }">{{
                percent(row.configuredWeight)
              }}</template></el-table-column
            >
            <el-table-column label="当前权重"
              ><template #default="{ row }">{{
                percent(row.currentWeight)
              }}</template></el-table-column
            >
          </el-table>
          <div v-if="dimension.key === 'board'" class="board-bars">
            <div v-for="bucket in result.distributions.board" :key="bucket.label">
              <span>{{ bucket.label }} · {{ percent(bucket.currentWeight) }}</span>
              <el-progress
                v-if="bucket.currentWeight.value !== null"
                :percentage="barPercent(bucket.currentWeight.value)"
                :show-text="false"
              />
            </div>
          </div>
        </div>
      </div>
      </div>
      <div class="analysis-panel">
      <el-tabs>
        <el-tab-pane label="集中度与权重偏离">
          <p data-testid="structure-top" class="info-strip">
            前 {{ result.concentration.topN }} 大成分：{{
              percent(result.concentration.topWeight)
            }}；{{ result.concentration.reason }}
          </p>
          <el-table
            :data="
              result.concentration.rankedMembers.length
                ? result.concentration.rankedMembers
                : result.members
            "
            row-key="assetCode"
            border
          >
            <el-table-column prop="assetCode" label="标的编码" />
            <el-table-column prop="assetName" label="提交时名称" />
            <el-table-column label="配置权重"
              ><template #default="{ row }">{{
                percent(row.configuredWeight)
              }}</template></el-table-column
            >
            <el-table-column label="当前权重"
              ><template #default="{ row }">{{
                percent(row.currentWeight)
              }}</template></el-table-column
            >
            <el-table-column label="偏离（百分点）"
              ><template #default="{ row }">{{
                row.deviation.value === null
                  ? row.deviation.reason
                  : valuationPercent(row.deviation.value)
              }}</template></el-table-column
            >
          </el-table> </el-tab-pane
        ><el-tab-pane label="行业集中度">
          <p v-for="bucket in result.concentration.industries" :key="bucket.label">
            {{ bucket.label }}：{{ percent(bucket.currentWeight) }} · {{ bucket.coverage }}
          </p> </el-tab-pane
        ><el-tab-pane label="标的收益相关性">
          <p data-testid="structure-correlation-basis" class="info-strip">
            {{ result.fromDate }} 至
            {{ result.toDate }}；按权益处理后的成分日收益；至少2个共同有效样本，零方差不可用。
          </p>
          <p v-if="result.correlation.reason">{{ result.correlation.reason }}</p>
          <p>
            日历预期 {{ result.correlation.expectedDates.length }} 日；缺少估值记录日期：{{
              result.correlation.missingSnapshotDates.join('、') || '无'
            }}。
          </p>
          <el-table :data="result.correlation.pairs" :row-key="pairKey" border>
            <el-table-column label="标的对"
              ><template #default="{ row }"
                >{{ row.left }} / {{ row.right }}</template
              ></el-table-column
            >
            <el-table-column label="相关系数"
              ><template #default="{ row }">{{
                row.coefficient.value === null
                  ? row.coefficient.reason
                  : formatDecimal(row.coefficient.value)
              }}</template></el-table-column
            >
            <el-table-column prop="sampleCount" label="共同样本数" />
            <el-table-column label="共同有效日期"
              ><template #default="{ row }">{{
                row.commonDates.join('、') || '无'
              }}</template></el-table-column
            >
            <el-table-column label="排除日期 / 覆盖"
              ><template #default="{ row }"
                >{{ row.excludedDates.join('、') || '无' }} / {{ row.coverage }}</template
              ></el-table-column
            >
          </el-table>
          <el-collapse
            ><el-collapse-item title="本次引用的估值记录" name="originals">
              <pre>{{ JSON.stringify(result.correlation.snapshots, null, 2) }}</pre>
            </el-collapse-item></el-collapse
          >
        </el-tab-pane></el-tabs
      >
      </div>
    </template>
  </section>
</template>

<script setup lang="ts">
import { onBeforeUnmount, reactive, ref, watch } from 'vue';
import { getPortfolioStructure } from '/@/api/portfolio/portfolioApi';
import type {
  PortfolioStructureRequest,
  PortfolioStructureResult,
  StructureMetric,
} from '/@/types/portfolio/structure';
import { formatDecimal } from '/@/utils/investmentDisplay';
import { valuationPercent } from '/@/utils/portfolioValuation';

const props = defineProps<{ portfolioId: string; latestDate?: string | null }>();
const today = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai' }).format(new Date());
const form = reactive<PortfolioStructureRequest>({
  asOfDate: props.latestDate || today,
  fromDate: props.latestDate || today,
  toDate: props.latestDate || today,
  weightBasis: 'TOTAL',
  topN: 5,
});
const result = ref<PortfolioStructureResult | null>(null);
const loading = ref(false);
const error = ref('');
let generation = 0;
const dimensions = [
  { key: 'assetType', label: '资产类别' },
  { key: 'market', label: '市场（交易所）' },
  { key: 'industry', label: '行业' },
  { key: 'board', label: '板块（可交叉）' },
] as const;

/** 精确比例只作展示转换，未知原因随指标原样显示。 */
function percent(metric: StructureMetric): string {
  return metric.value === null ? `不可用：${metric.reason}` : `${valuationPercent(metric.value)}%`;
}

/** 图形允许近似数，表格按统一精度展示且不回写原值；每个交叉板块单独画条形。 */
function barPercent(value: string): number {
  return Math.max(0, Math.min(100, Number(value) * 100));
}

/** 同一左标的可关联多个右标的，行身份必须包含完整标的对。 */
function pairKey(row: PortfolioStructureResult['correlation']['pairs'][number]): string {
  return `${row.left}/${row.right}`;
}

/** 既有HTTP拦截器也会拒绝ApiResponse对象，保留服务端具体业务诊断。 */
function failureMessage(failure: unknown): string {
  if (failure && typeof failure === 'object' && 'message' in failure) {
    const detail = failure.message;
    if (typeof detail === 'string' && detail.trim()) return detail;
  }
  return '结构分析查询失败';
}

/** 只提交本次条件副本，编辑/迟到/失败不能把旧结果变成新条件的结果。 */
async function load() {
  const token = ++generation;
  const id = props.portfolioId;
  const request = { ...form };
  loading.value = true;
  error.value = '';
  try {
    const value = await getPortfolioStructure(id, request);
    if (token !== generation || id !== props.portfolioId) return;
    result.value = value;
  } catch (failure) {
    if (token !== generation || id !== props.portfolioId) return;
    error.value = `${failureMessage(failure)}${
      result.value ? '；保留上次成功结果，其日期和口径见下方。' : ''
    }`;
  } finally {
    if (token === generation) loading.value = false;
  }
}

watch(
  () => props.portfolioId,
  () => {
    generation++;
    result.value = null;
    error.value = '';
    loading.value = false;
  },
);
onBeforeUnmount(() => {
  generation++;
});
</script>

<style scoped>
.portfolio-structure {
  --panel-border: var(--el-border-color-light);
  --panel-bg: var(--el-bg-color);
  --soft-bg: var(--el-fill-color-light);
  --muted: var(--el-text-color-secondary);
  margin-top: 24px;
  min-width: 0;
  color: var(--el-text-color-primary);
  line-height: 1.65;
  font-size: 14px;
}

h3 {
  margin: 0 0 18px;
  font-size: 22px;
  font-weight: 650;
  letter-spacing: 0.02em;
  line-height: 1.4;
}

h4 {
  margin: 0 0 16px;
  font-size: 16px;
  font-weight: 650;
  line-height: 1.5;
}

p {
  margin: 10px 0;
  overflow-wrap: anywhere;
}

.query-panel,
.analysis-panel {
  box-sizing: border-box;
  min-width: 0;
  padding: 22px 24px;
  border: 1px solid var(--panel-border);
  border-radius: 12px;
  background: var(--panel-bg);
  margin-bottom: 18px;
}

.query-panel {
  --query-label-height: 22px;
  --query-label-gap: 7px;
  --query-control-height: 32px;
}

.query-panel :deep(.el-form) {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 16px 20px;
}

.query-panel :deep(.el-form-item.query-field) {
  display: flex;
  flex: 0 0 auto;
  flex-direction: column;
  align-items: flex-start;
  min-width: 0;
  max-width: 100%;
  margin: 0;
}

.query-panel :deep(.el-form-item__label) {
  box-sizing: border-box;
  height: auto;
  min-height: var(--query-label-height);
  line-height: var(--query-label-height);
  margin: 0 0 var(--query-label-gap);
  padding: 0;
  font-weight: 550;
}

.query-panel :deep(.el-form-item__content) {
  display: flex;
  flex: none;
  align-items: center;
  flex-wrap: wrap;
  width: 100%;
  min-width: 0;
  max-width: 100%;
  min-height: var(--query-control-height);
  line-height: var(--query-control-height);
  gap: 8px;
  margin-left: 0;
}

.query-panel :deep(.query-field--date-range) {
  width: 336px;
}

.query-panel :deep(.el-date-editor) {
  flex: 0 0 auto;
  width: 148px;
  max-width: 100%;
}

.query-panel :deep(.query-field--date) {
  width: 148px;
}

.query-panel :deep(.query-field--select),
.query-panel :deep(.query-field--number) {
  width: 160px;
}

.query-panel :deep(.query-field--select .el-select),
.query-panel :deep(.query-field--number .el-input-number) {
  width: 100%;
  max-width: 100%;
}

/* 无标签的操作项预留与其他表单项相同的标签区域。 */
.query-panel :deep(.el-form-item.query-field--actions) {
  box-sizing: border-box;
  padding-top: calc(var(--query-label-height) + var(--query-label-gap));
}

.query-panel :deep(.query-field--actions .el-button) {
  flex: 0 0 auto;
  margin: 0;
  padding-inline: 22px;
}

.result-heading,
.info-strip {
  padding: 14px 16px;
  border-radius: 8px;
  background: var(--soft-bg);
  border-left: 3px solid var(--el-color-primary);
  font-weight: 500;
  margin: 0 0 16px;
}

.hint,
.note {
  color: var(--muted);
  font-size: 13px;
}

.hint {
  margin: 14px 0 0;
}

.basis {
  margin: 0 0 16px;
}

:deep(.el-alert) {
  margin: 10px 0 14px;
  border-radius: 8px;
}

:deep(.el-table) {
  width: 100%;
  margin: 12px 0 16px;
  border-radius: 8px;
  --el-table-header-bg-color: var(--soft-bg);
}

:deep(.el-table th.el-table__cell) {
  font-weight: 600;
  color: var(--el-text-color-regular);
}

:deep(.el-table .el-table__cell) {
  padding: 10px 0;
}

:deep(.el-table .cell) {
  overflow-wrap: anywhere;
  line-height: 1.6;
}

:deep(.el-pagination) {
  justify-content: flex-end;
  flex-wrap: wrap;
  margin: 14px 0;
}

:deep(.el-collapse) {
  border-radius: 8px;
  overflow: hidden;
}

:deep(.el-collapse-item__header) {
  padding: 0 12px;
  font-weight: 550;
  background: var(--soft-bg);
}

:deep(.el-collapse-item__content) {
  padding: 12px;
}

details {
  padding: 12px 16px;
  background: var(--soft-bg);
  border-radius: 8px;
}

summary {
  cursor: pointer;
  font-weight: 550;
}

pre {
  margin: 12px 0 0;
  padding: 14px;
  background: var(--el-fill-color);
  border-radius: 8px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 420px;
  overflow: auto;
  font-size: 12px;
}

@media (max-width: 640px) {
  .query-panel,
  .analysis-panel {
    padding: 16px 12px;
  }

  h3 {
    font-size: 19px;
  }

  .query-panel :deep(.el-form) {
    gap: 12px;
  }

  .query-panel :deep(.el-form-item.query-field) {
    width: 100%;
  }

  .query-panel :deep(.el-form-item.query-field--actions) {
    padding-top: 0;
  }

  .query-panel :deep(.el-date-editor) {
    width: 132px;
  }

  :deep(.el-pagination) {
    justify-content: flex-start;
  }
}

.distribution-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  margin-top: 18px;
}

.distribution {
  min-width: 0;
  padding: 16px;
  border: 1px solid var(--panel-border);
  border-radius: 10px;
}

.distribution h4 {
  font-size: 15px;
  margin-bottom: 10px;
}

.board-bars {
  display: grid;
  gap: 12px;
  margin-top: 14px;
}

.board-bars span {
  display: block;
  margin-bottom: 5px;
  font-size: 13px;
  color: var(--muted);
}

:deep(.el-tabs__item) {
  font-weight: 550;
}

:deep(.el-tabs__content) {
  min-width: 0;
}

@media (max-width: 1000px) {
  .distribution-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 640px) {
  .distribution {
    padding: 10px;
  }
}
</style>