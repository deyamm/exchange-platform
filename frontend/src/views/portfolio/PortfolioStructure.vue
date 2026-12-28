<template>
  <section class="portfolio-structure" data-testid="portfolio-structure" v-loading="loading">
    <h3>独立组合结构分析</h3>
    <el-form inline @submit.prevent="load">
      <el-form-item label="结构基准日">
        <el-date-picker
          v-model="form.asOfDate"
          type="date"
          value-format="YYYY-MM-DD"
          :clearable="false"
        />
      </el-form-item>
      <el-form-item label="收益观察区间">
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
      <el-form-item label="证券权重分母">
        <el-select v-model="form.weightBasis">
          <el-option label="总资产" value="TOTAL" />
          <el-option label="非现金资产" value="SECURITIES" />
        </el-select>
      </el-form-item>
      <el-form-item label="前N大成分"
        ><el-input-number v-model="form.topN" :min="1" :max="500"
      /></el-form-item>
      <el-button type="primary" native-type="submit" data-testid="structure-query"
        >查询结构</el-button
      >
    </el-form>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <p v-if="!result && !loading && !error">请选择日期查询；查询不产生估值或配置。</p>
    <template v-if="result">
      <p data-testid="structure-basis">
        以下为已查询结果：{{ result.asOfDate }} · 独立理论来源；原配置
        {{ result.configurationId }} （{{ result.effectiveDate }}生效）；原快照
        {{ result.snapshotId || '该日无有效原快照' }} / 修订
        {{ result.snapshotRevision ?? '未知' }}。
      </p>
      <p>
        数量分母 {{ result.rules.countDenominator }} 个证券成员（含零权重，不含现金）；证券权重分母
        {{ result.weightBasis === 'TOTAL' ? '总资产' : '非现金资产' }}；配置分母
        {{ result.rules.configuredDenominator }}，当前分母
        {{ result.rules.currentDenominator ?? '不可用' }}。
        偏离为同分母下当前减配置的百分点；不设置投资限制。
      </p>
      <p data-testid="structure-cash">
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
      <h4>结构分布</h4>
      <p>板块允许交叉归属，合计可超过100%；UNKNOWN为历史依据未覆盖，不代表没有归属。</p>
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
      <h4>集中度与权重偏离</h4>
      <p data-testid="structure-top">
        前 {{ result.concentration.topN }} 大成分：{{ percent(result.concentration.topWeight) }}；{{
          result.concentration.reason
        }}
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
        <el-table-column prop="assetName" label="原名称" />
        <el-table-column label="配置权重"
          ><template #default="{ row }">{{
            percent(row.configuredWeight)
          }}</template></el-table-column
        >
        <el-table-column label="当前权重"
          ><template #default="{ row }">{{ percent(row.currentWeight) }}</template></el-table-column
        >
        <el-table-column label="偏离（百分点）"
          ><template #default="{ row }">{{ percent(row.deviation) }}</template></el-table-column
        >
      </el-table>
      <h4>行业集中度</h4>
      <p v-for="bucket in result.concentration.industries" :key="bucket.label">
        {{ bucket.label }}：{{ percent(bucket.currentWeight) }} · {{ bucket.coverage }}
      </p>
      <h4>标的收益相关性</h4>
      <p data-testid="structure-correlation-basis">
        {{ result.fromDate }} 至
        {{ result.toDate }}；P-04权益处理后的正常日收益；至少2个共同有效样本，零方差不可用。
      </p>
      <p v-if="result.correlation.reason">{{ result.correlation.reason }}</p>
      <p>
        日历预期 {{ result.correlation.expectedDates.length }} 日；缺少原快照日期：{{
          result.correlation.missingSnapshotDates.join('、') || '无'
        }}。
      </p>
      <el-table :data="result.correlation.pairs" :row-key="pairKey" border>
        <el-table-column label="标的对"
          ><template #default="{ row }">{{ row.left }} / {{ row.right }}</template></el-table-column
        >
        <el-table-column label="相关系数"
          ><template #default="{ row }">{{
            row.coefficient.value ?? row.coefficient.reason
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
        ><el-collapse-item title="本次引用的原快照" name="originals">
          <pre>{{ JSON.stringify(result.correlation.snapshots, null, 2) }}</pre>
        </el-collapse-item></el-collapse
      >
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

/** 图形允许近似数，表格保留精确文本；每个交叉板块单独画条形。 */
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
  margin-top: 24px;
}
.distribution {
  margin: 16px 0;
}
.board-bars {
  max-width: 600px;
  margin: 12px 0;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
