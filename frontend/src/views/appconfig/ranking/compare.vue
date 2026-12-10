<template>
    <div class="analysis-page layout-pd">
        <AnalysisWorkspace config-title="对比配置" :disabled="snapshotLoading">
            <!-- 页面标题及执行记录入口 -->
            <template #header>
                <div class="page-heading">
                    <div>
                        <h2>标的对比</h2>
                    </div>
                    <AnalysisExecutionControls
                        result-type="COMPARISON"
                        :busy="busy"
                        :saving="saving"
                        :modified="isDraftModified"
                        :failure="failure"
                        :context="committed"
                        :saved-at="savedAt"
                        :result-count="result.targets.length"
                        @load="loadSnapshot"
                    />
                </div>
            </template>
            <!-- 基础配置：沿用原有标的、范围及时间控件 -->
            <template #basic>
                <section class="config-section type-section">
                    <div class="section-title">标的类型</div>
                    <el-radio-group class="target-type-options" :disabled="snapshotLoading" v-model="targetType" @change="resetTargets">
                        <el-radio-button label="STOCK"><span class="target-type-text">股票</span></el-radio-button>
                        <el-radio-button label="INDEX"><span class="target-type-text">指数</span></el-radio-button>
                    </el-radio-group>
                </section>
                <section class="config-section as-of-time-section">
                    <div class="section-title">数据时间</div>
                    <AsOfTimePicker ref="timePicker" :disabled="snapshotLoading" v-model="asOfTime" label="" />
                </section>
            </template>
            <!-- 业务配置区：仅调整展示结构，不改变配置数据 -->
            <template #configuration>
                <div class="aw-split comparison-config">
                    <aside>
                        <div class="section-title">对比标的（{{ targets.length }}）</div>
                        <div class="target-add-row">
                            <TargetSearchBox
                                ref="targetSearchBox"
                                :key="targetType"
                                :target-type="targetType"
                                v-model="searchTarget"
                            />
                            <el-button type="primary" :disabled="!canAddTarget" @click="addTarget">+ 添加</el-button>
                        </div>
                        <div v-for="target in targets" :key="target.targetCode" class="aw-target-row">
                            <div>
                                {{ target.targetName }}
                                <span class="target-code">{{ target.targetCode }}</span>
                            </div>
                            <el-button link type="danger" @click="removeTarget(target.targetCode)">删除</el-button>
                        </div>
                    </aside>
                    <div class="compare-items">
                        <div class="items-header">
                            <strong>指标项目（{{ comparisonRows.length }}）</strong>
                            <el-button type="primary" link @click="metricDialogVisible = true">+ 添加指标项目</el-button>
                        </div>
                        <div v-if="comparisonRows.length" class="metric-column-head"><div class="metric-head-fields"><span>指标名称</span><span>周期 / 口径</span><span>计算方式</span></div><span>展示周期</span><span>操作</span></div>
                        <div v-for="(row, index) in comparisonRows" :key="row.rowId" class="aw-list-row">
                            <MetricExpressionEditor
                                v-if="row.expression"
                                v-model="row.expression"
                                :target-type="targetType"
                                mode="summary"
                                @capabilities="(value) => (itemCapabilities[row.rowId] = value)"
                            >
                                <template #row-fields>
                            <div v-if="itemCapabilities[row.rowId]?.periods?.length" class="display-periods">
                                <el-input-number
                                    v-model="row.expression.displayLength"
                                    :min="1"
                                    :max="100"
                                    :precision="0"
                                    style="width:94px"
                                />
                                <span>
                                    {{ periodLabels[(row.expression.aggregation.window || row.expression.samplePeriod)?.unit || 'YEAR'] }}
                                </span>
                            </div>
                                <span v-else>—</span>
                                </template>
                                <template #row-actions><el-button link type="danger" @click="removeItem(index)">删除</el-button></template>
                            </MetricExpressionEditor>
                        </div>
                    </div>
                </div>
            </template>
            <!-- 收起配置时显示的摘要 -->
            <template #summary>{{ targets.length }} 个标的 · {{ comparisonRows.length }} 个指标项目</template>
            <!-- 执行操作：沿用原有事件及加载状态 -->
            <template #actions>
                <div class="actions">
                    <el-button type="primary" :loading="loading" @click="execute">生成对比</el-button>
                </div>
            </template>
            <!-- 结果标题及原有保存、联动操作 -->
            <template #result-header>
                <div class="result-header">
                    <span>对比矩阵</span>
                    <el-button :disabled="!executed || busy || saving" :loading="saving" @click="save">保存结果</el-button>
                </div>
            </template>
            <!-- 结果展示：沿用原有数据、格式化及事件绑定 -->
            <template #result>
                <el-empty v-if="!executed" :image-size="76" description="选择至少两个同类型标的和一个指标" />
                <div v-else class="comparison-result" :key="committed?.executionId || snapshotResultId">
                    <el-empty v-if="!groups.length || !result.targets.length" description="暂无对比结果" :image-size="76" />
                    <template v-else>
                        <div class="comparison-scroll" tabindex="0" aria-label="对比结果，可横向滚动">
                            <div
                                class="comparison-matrix"
                                :style="{ '--period-min-total': `${maxPeriods * 220}px` }"
                                role="table"
                                aria-label="指标标的观察期对比"
                            >
                                <div class="comparison-block matrix-heading" role="row">
                                    <div class="fixed-metric matrix-cell" role="columnheader">指标</div>
                                    <div class="fixed-target matrix-cell" role="columnheader">标的</div>
                                    <div class="matrix-cell period-heading" role="columnheader">观察期</div>
                                </div>
                                <div
                                    v-for="group in groups"
                                    :key="group.key"
                                    class="comparison-block"
                                    role="rowgroup"
                                    :style="{ '--period-count': group.rows.length }"
                                >
                                    <div
                                        class="fixed-metric matrix-cell metric-group"
                                        :style="{ gridRow: `1 / span ${result.targets.length + 1}` }"
                                        role="rowheader"
                                    >
                                        <el-tooltip
                                            :content="resultHeaders[group.key].tooltip"
                                            placement="top"
                                            :show-after="300"
                                        >
                                            <div class="analysis-metric-header">
                                                <div class="analysis-metric-title">
                                                    {{ resultHeaders[group.key].title }}
                                                </div>
                                                <small v-if="resultHeaders[group.key].subtitle">{{ resultHeaders[group.key].subtitle }}</small>
                                            </div>
                                        </el-tooltip>
                                    </div>
                                    <div class="fixed-target matrix-cell period-head" style="grid-row: 1" aria-hidden="true"></div>
                                    <div class="period-grid period-head" style="grid-row: 1" role="row">
                                        <div v-for="row in group.rows" :key="row.rowId" class="matrix-cell" role="columnheader">{{ row.periodKey || '最新值' }}</div>
                                    </div>
                                    <template v-for="(target, targetIndex) in result.targets" :key="target.targetCode">
                                        <div
                                            class="fixed-target matrix-cell target-cell"
                                            :class="{ 'matrix-stripe': targetIndex % 2 }"
                                            :style="{ gridRow: targetIndex + 2 }"
                                            role="rowheader"
                                        >
                                            <div>{{ target.targetName || target.targetCode }}</div>
                                            <small>{{ target.targetCode }}</small>
                                        </div>
                                        <div
                                            class="period-grid"
                                            :class="{ 'matrix-stripe': targetIndex % 2 }"
                                            :style="{ gridRow: targetIndex + 2 }"
                                            role="row"
                                        >
                                            <div
                                                v-for="(row, periodIndex) in group.rows"
                                                :key="row.rowId"
                                                class="matrix-cell value-cell"
                                                role="cell"
                                            >
                                                <div>{{ formatMetricValue(row.values?.[target.targetCode], row.unit, row.details?.[target.targetCode]) }}</div>
                                                <small
                                                    v-if="row.dataTimes?.[target.targetCode] || row.details?.[target.targetCode]?.partial || periodIndex > 0"
                                                    class="value-meta"
                                                >
                                                    <span class="value-meta-line">
                                                        <span v-if="row.dataTimes?.[target.targetCode]">
                                                            {{ row.dataTimes?.[target.targetCode] }}
                                                        </span>
                                                        <span
                                                            v-if="periodIndex > 0"
                                                            :class="periodChangeClass(group.rows[periodIndex - 1].values?.[target.targetCode], row.values?.[target.targetCode])"
                                                            title="相对上一观察期的数值变化率"
                                                        >
                                                            {{ formatPeriodChange(group.rows[periodIndex - 1].values?.[target.targetCode], row.values?.[target.targetCode]) }}
                                                        </span>
                                                    </span>
                                                    <span v-if="row.details?.[target.targetCode]?.partial">（本期未完成）</span>
                                                </small>
                                            </div>
                                        </div>
                                    </template>
                                </div>
                            </div>
                        </div>
                        <div class="comparison-evidence-bar">
                            <strong>计算明细</strong>
                            <div v-for="target in result.targets" :key="target.targetCode" class="target-evidence">
                                <span>{{ target.targetName || target.targetCode }}</span>
                                <AnalysisEvidence
                                    :evidence-options="evidenceByTarget[target.targetCode]"
                                    :metrics="resultCatalog"
                                    :metadata="committed?.displayMetadata?.metadata"
                                />
                                <small v-if="!evidenceByTarget[target.targetCode]?.length">暂无明细</small>
                            </div>
                        </div>
                    </template>
                </div>
            </template>
        </AnalysisWorkspace>
        <MetricSelector
            :key="targetType"
            :open="metricDialogVisible && !snapshotLoading"
            :target-type="targetType"
            selection-mode="SINGLE"
            :selected-metric-codes="[]"
            @confirm="selectMetrics"
            @cancel="metricDialogVisible = false"
        />
    </div>
</template>

<script setup lang="ts" name="appComparing">
import AnalysisWorkspace from '/@/components/common/AnalysisWorkspace.vue';
import AnalysisEvidence from '/@/components/common/AnalysisEvidence.vue';
import { formatMetricValue } from '/@/types/metricUnits';
import AnalysisExecutionControls from '/@/components/common/AnalysisExecutionControls.vue';
import { analysisKey, copyAnalysis, useAnalysisExecution } from '../../../utils/useAnalysisExecution';
import { computed, onMounted, onActivated, onDeactivated, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import AsOfTimePicker from '/@/components/common/AsOfTimePicker.vue';
import MetricExpressionEditor from '/@/components/common/MetricExpressionEditor.vue';
import { rawExpression, periodLabels, reportLabels, type MetricExpression, type TemporalCapabilities } from '/@/types/metricAnalysis';
import type { ComparisonRow } from '/@/types/comparison';
import MetricSelector from '/@/components/common/MetricSelector.vue';
import TargetSearchBox from '/@/components/common/TargetSearchBox.vue';
import { querySelectableMetrics, type SelectableMetric } from '/@/api/commonSelectorApi';
import { queryComparison, saveComparisonResult, getComparisonResult } from '/@/api/comparisonApi';
import type { ComparisonQueryRequest, ComparisonResult, ComparisonTarget, ComparisonMetricRow } from '/@/types/comparison';
import type { TargetType } from '/@/types/targetScope';
import type { TargetRef } from '/@/types/targetScope';

const route = useRoute();
const router = useRouter();
const targetType = ref<TargetType>((route.query.targetType as TargetType) || 'STOCK');
const targets = ref<ComparisonTarget[]>([]);
const searchTarget = ref<TargetRef | null>(null);
const targetSearchBox = ref<InstanceType<typeof TargetSearchBox>>();
const asOfTime = ref<string | null>(null);
const metricCatalog = ref<Record<string, SelectableMetric>>({});
let metricOptionsRequest = 0;
const metricDialogVisible = ref(false);
const result = ref<ComparisonResult>({
    targetType: targetType.value,
    targets: [],
    rows: [],
});
const loading = ref(false);
const executed = ref(false);
const timePicker = ref<InstanceType<typeof AsOfTimePicker>>();
const lifecycle = useAnalysisExecution(() => request());
const { committed, saving, failure, busy, isDraftModified: parametersModified } = lifecycle;
const isDraftModified = computed(
    () =>
        parametersModified.value ||
        (!!committed.value && !!timePicker.value && timePicker.value.mode !== (committed.value.request.asOfTime ? 'SPECIFIED' : 'LATEST'))
);
const savedAt = ref<string>();
const snapshotLoading = ref(false);
const snapshotResultId = ref<string>();
let handledRouteSnapshotId: string | undefined;
const resultCatalog = computed(() => committed.value?.displayMetadata?.metrics || {});

onMounted(() => {
    const codes = String(route.query.selectedTargetCodes || '')
        .split(',')
        .filter(Boolean);
    codes.forEach((code) =>
        targets.value.push({
            targetCode: code,
            targetName: code,
        })
    );
    void loadMetrics().catch(() => { });
});

const comparisonRows = ref<ComparisonRow[]>([]);
const itemCapabilities = ref<Record<string, TemporalCapabilities>>({});

/** 加载可选指标元数据，并保留已经记录的指标信息。 */
async function loadMetrics() {
    const type = targetType.value;
    const request = ++metricOptionsRequest;
    const page = await querySelectableMetrics({
        targetType: targetType.value,
        pageNo: 1,
        pageSize: 200,
    });
    if (request === metricOptionsRequest && type === targetType.value)
        metricCatalog.value = { ...Object.fromEntries(page.records.map((metric) => [metric.metricCode, metric])), ...metricCatalog.value };
}

/** 切换标的类型时清空原标的、指标项目及能力缓存。 */
function resetTargets() {
    targets.value = [];
    itemCapabilities.value = {};
    comparisonRows.value = [];
    metricDialogVisible.value = false;
    metricCatalog.value = {};
    resetSearch();
    void loadMetrics().catch(() => { });
}

const canAddTarget = computed(
    () =>
        !!searchTarget.value &&
        !snapshotLoading.value &&
        searchTarget.value.targetType === targetType.value &&
        !targets.value.some((item) => item.targetCode === searchTarget.value?.targetCode)
);

function resetSearch() {
    searchTarget.value = null;
    targetSearchBox.value?.reset();
}

/** 只有点击添加才提交当前选择；仍保留类型和重复校验。 */
function addTarget() {
    const target = searchTarget.value;
    if (!target || snapshotLoading.value) return;
    if (target.targetType !== targetType.value) return ElMessage.warning('只能添加同一标的类型');
    if (targets.value.some(item => item.targetCode === target.targetCode)) return ElMessage.warning('该标的已添加');
    targets.value.push({ targetCode: target.targetCode, targetName: target.targetName });
    resetSearch();
}

/** 按标的编码移除对比对象。 */
function removeTarget(code: string) {
    targets.value = targets.value.filter((target) => target.targetCode !== code);
}

/** 每次选择新增一个独立项目，同一指标可配置不同窗口。 */
function selectMetrics(codes: string[], metrics: SelectableMetric[]) {
    metricDialogVisible.value = false;
    metrics.forEach((metric) => {
        metricCatalog.value[metric.metricCode] = metric;
    });
    if (!codes[0]) return;
    comparisonRows.value.push({ rowId: crypto.randomUUID(), expression: { ...rawExpression(codes[0]), displayLength: 1 } });
}

/** 删除唯一的项目状态及其能力缓存，总入口始终可见。 */
function removeItem(index: number) {
    delete itemCapabilities.value[comparisonRows.value[index].rowId];
    comparisonRows.value.splice(index, 1);
}

/** 复制对比行定义，固定本次执行的表达式及展示长度。 */
function request(): ComparisonQueryRequest {
    return {
        targetType: targetType.value,
        targetCodes: targets.value.map((target) => target.targetCode),
        rows: copyAnalysis(comparisonRows.value),
        schemaVersion: 2,
        asOfTime: asOfTime.value,
    };
}

/** 校验配置并复制请求快照，避免执行期间修改草稿影响本次结果。 */
async function execute() {
    if (snapshotLoading.value) return;
    if (targets.value.length < 2) return ElMessage.warning('请至少选择两个标的');
    if (!comparisonRows.value.length) return ElMessage.warning('请至少选择一个指标');
    if (timePicker.value && !timePicker.value.validate()) return;
    const candidate = request();
    if (!candidate) return;
    const fixed = copyAnalysis(candidate);
    const token = lifecycle.begin();

    loading.value = true;
    try {
        const response = await queryComparison(fixed);
        if (!lifecycle.current(token)) return;
        lifecycle.commit(token, response.execution);
        result.value = copyAnalysis(response);
        executed.value = true;
        snapshotResultId.value = undefined;
        savedAt.value = undefined;
    } catch (error) {
        lifecycle.finish(token, error);
    } finally {
        if (lifecycle.current(token)) {
            loading.value = false;
            lifecycle.finish(token);
        }
    }
}

/** 保存已执行的结果，避免以尚未执行的草稿替换结果。 */
async function save() {
    if (!executed.value || busy.value || loading.value || saving.value) return;
    const queryId = result.value.queryId;
    if (!queryId) {
        if (snapshotResultId.value) ElMessage.success(`已保存快照 ${snapshotResultId.value}`);
        return;
    }
    const token = lifecycle.identity();
    const view = {};
    saving.value = true;
    try {
        const snapshot = await saveComparisonResult({ queryId, viewState: view });
        if (lifecycle.current(token)) {
            savedAt.value = snapshot.savedAt;
            ElMessage.success(`已保存结果 ${snapshot.resultId}`);
        }
    } finally {
        saving.value = false;
    }
}

/** 将已保存请求恢复为页面配置，沿用原有数据复制及控件恢复逻辑。 */
function hydrate(params: ComparisonQueryRequest) {
    targetType.value = params.targetType;
    asOfTime.value = params.asOfTime;
    timePicker.value?.restore(params.asOfTime);
    const names = new Map(result.value.targets.map((item) => [item.targetCode, item.targetName]));
    targets.value = params.targetCodes.map((code) => ({ targetCode: code, targetName: names.get(code) || code }));
    metricCatalog.value = copyAnalysis(committed.value?.displayMetadata.metrics || {});
    comparisonRows.value = copyAnalysis(params.rows);

    resetSearch();
    metricDialogVisible.value = false;
}

/** 加载并校验历史快照，恢复执行上下文、结果及配置；过期响应不提交。 */
async function loadSnapshot(id: string) {
    if (!id || saving.value) return;
    const token = lifecycle.begin();

    metricDialogVisible.value = false;
    snapshotLoading.value = true;
    loading.value = true;
    try {
        let snapshot = await getComparisonResult(id);

        if (!lifecycle.current(token)) return;
        if (
            !snapshot.request ||
            !snapshot.result ||
            !['STOCK', 'INDEX'].includes(snapshot.request.targetType) ||
            !Array.isArray(snapshot.request.rows) ||
            !Array.isArray(snapshot.result.rows)
        )
            throw new Error('快照内容不完整');
        if (snapshot.execution && analysisKey(snapshot.execution.request) !== analysisKey(snapshot.request)) throw new Error('快照参数不一致');
        const context = snapshot.execution;
        if (!context || context.schemaVersion !== 2) throw new Error('仅支持 V2 执行快照');
        lifecycle.commit(token, { ...context, sourceResultId: id });
        result.value = copyAnalysis(snapshot.result);
        result.value.queryId = undefined;
        snapshotResultId.value = id;
        handledRouteSnapshotId = id;
        savedAt.value = snapshot.savedAt;
        executed.value = true;

        hydrate(copyAnalysis(snapshot.request));
        if (router.currentRoute && router.currentRoute.value.query.snapshotResultId !== id) {
            await router.replace({ query: { ...router.currentRoute.value.query, snapshotResultId: id } });
        }
    } catch (error) {
        lifecycle.finish(token, error);
    } finally {
        if (lifecycle.current(token)) {
            snapshotLoading.value = false;
            loading.value = false;
            lifecycle.finish(token);
        }
    }
}

/** 根据路由中的快照 ID 恢复结果，避免重复加载已处理的快照。 */
function restoreRouteSnapshot() {
    if (route.name !== 'appComparing') return;
    const id = router.currentRoute?.value?.query?.snapshotResultId;
    if (typeof id !== 'string' || !id) {
        handledRouteSnapshotId = undefined;
        return;
    }
    if (id !== handledRouteSnapshotId) {
        handledRouteSnapshotId = id;
        loadSnapshot(id);
    }
}
watch(() => [route.name, router.currentRoute?.value?.query?.snapshotResultId], restoreRouteSnapshot);
onMounted(restoreRouteSnapshot);
onActivated(restoreRouteSnapshot);
onDeactivated(() => {
    if (snapshotLoading.value) handledRouteSnapshotId = undefined;
    lifecycle.cancel();
    snapshotLoading.value = false;
    loading.value = false;
});
onBeforeUnmount(() => {
    lifecycle.cancel();
});

/** 根据已执行表达式生成简洁表头，完整口径保留在悬浮提示中。 */
const aggregationLabels = {
    NONE: '原始值',
    AVG: '平均值',
    SUM: '合计',
    MIN: '最小值',
    MAX: '最大值',
    GEO_AVG: '几何均值',
    CGR: '复合增长率',
};
const windowBasisLabels = {
    REPORT_PERIOD: '报告期',
    CALENDAR: '自然周期',
    TRADE_BAR: '有效交易数据',
};

function metricHeader(expression: MetricExpression | undefined, metrics: Record<string, any>, fallback = '') {
    if (!expression) {
        const title = fallback || '未记录指标';
        return { title, subtitle: '', tooltip: title };
    }

    const aggregation = expression.aggregation;
    const period = aggregation.window || expression.samplePeriod;
    const title = metrics[expression.metricCode]?.metricName || fallback || expression.metricCode;
    const financial = expression.financial
        ? `${reportLabels[expression.financial.reportType]} · ${expression.financial.valueMode === 'QUARTER' ? '当季值' : '报告值'}`
        : '';
    const window = aggregation.window
        ? `近${aggregation.window.length}${periodLabels[aggregation.window.unit]}`
        : '';
    const mode = aggregation.geometricMode === 'VALUE' ? '正值' : aggregation.geometricMode === 'GROWTH_FACTOR' ? '增长因子' : '';
    const rate = aggregation.rateBasis === 'ANNUALIZED' ? '年化' : aggregation.rateBasis === 'PER_PERIOD' ? '每期' : '';
    const subtitle = [
        financial,
        window + aggregationLabels[aggregation.method],
        mode,
        rate,
        !aggregation.window && period ? periodLabels[period.unit] : '',
    ]
        .filter(Boolean)
        .join(' · ');
    const basis = period ? windowBasisLabels[period.basis] : '';
    return {
        title,
        subtitle,
        tooltip: `${title}（${expression.metricCode}）｜${[subtitle, basis].filter(Boolean).join('｜')}`,
    };
}

interface ComparisonGroup {
    key: string;
    name: string;
    expression?: MetricExpression;
    rows: ComparisonMetricRow[];
}
/** 根据已执行项目归集各观察期，避免相同指标的不同表达式被合并。 */
const groups = computed(() => {
    const grouped = new Map<string, ComparisonGroup>();
    const projects = committed.value?.request.rows || [];

    for (const project of projects) {
        grouped.set(project.rowId, {
            key: project.rowId,
            name: project.expression.metricCode,
            expression: project.expression,
            rows: [],
        });
    }
    for (const row of result.value.rows) {
        // V2 返回项目 ID 与观察期拼接的行标识，同时兼容原始项目 ID。
        const project = projects.find(
            (item) => row.rowId === item.rowId || row.rowId.startsWith(`${item.rowId}:`)
        );
        const key = project?.rowId || row.rowId;
        if (!grouped.has(key)) {
            grouped.set(key, { key, name: row.metricName, rows: [] });
        }
        grouped.get(key)!.rows.push(row);
    }
    // 各指标项目内部按观察期升序排列，不修改原始结果。
    return [...grouped.values()]
        .filter((group) => group.rows.length)
        .map((group) => ({
            ...group,
            rows: [...group.rows].sort((left, right) => {
                if (!left.periodKey) return right.periodKey ? 1 : 0;
                if (!right.periodKey) return -1;
                return left.periodKey.localeCompare(right.periodKey, undefined, { numeric: true });
            }),
        }));
});
/** 使用原始数值计算相对上一观察期的变化率。 */
function periodChange(previous: unknown, current: unknown): number | null {
    const toNumber = (value: unknown): number | null => {
        if (typeof value !== 'number' && typeof value !== 'string') return null;
        if (typeof value === 'string' && !value.trim()) return null;
        const number = Number(value);
        return Number.isFinite(number) ? number : null;
    };

    const previousValue = toNumber(previous);
    const currentValue = toNumber(current);
    if (previousValue === null || currentValue === null || previousValue === 0) return null;

    const change = ((currentValue - previousValue) / Math.abs(previousValue)) * 100;
    return Number.isFinite(change) ? change : null;
}

/** 保留两位小数，并避免显示负零。 */
function formatPeriodChange(previous: unknown, current: unknown): string {
    const change = periodChange(previous, current);
    if (change === null) return '—';

    const rounded = Number(change.toFixed(2));
    return `${rounded > 0 ? '+' : ''}${rounded.toFixed(2)}%`;
}

function periodChangeClass(previous: unknown, current: unknown): string {
    const change = periodChange(previous, current);
    const rounded = change === null ? 0 : Number(change.toFixed(2));
    return rounded > 0 ? 'period-change-up' : rounded < 0 ? 'period-change-down' : '';
}

const maxPeriods = computed(() => Math.max(1, ...groups.value.map((group) => group.rows.length)));
const resultHeaders = computed(() =>
    Object.fromEntries(
        groups.value.map((group) => [
            group.key,
            metricHeader(group.expression, resultCatalog.value, group.name),
        ])
    )
);

/** 每个标的保留各指标及观察期对应的原始证据。 */
const evidenceByTarget = computed(() =>
    Object.fromEntries(
        result.value.targets.map((target) => [
            target.targetCode,
            groups.value.flatMap((group) => {
                const header = resultHeaders.value[group.key];

                return group.rows.flatMap((row, index) => {
                    const analysis = row.analysis?.[target.targetCode];
                    if (!analysis) {
                        return [];
                    }

                    return [
                        {
                            key: `${group.key}:${index}:${row.rowId}`,
                            label: `${header.title}｜${header.subtitle || '原始值'}｜${row.periodKey || '最新值'}`,
                            analysis,
                        },
                    ];
                });
            }),
        ])
    )
);
</script>

<style scoped>
.items-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 8px;
    margin-bottom: 8px;
}

.compare-items {
    --expression-columns: minmax(120px,1fr) minmax(130px,1fr) minmax(160px,1.4fr);
    --expression-extra: 154px;
    --expression-actions: 100px;
    font-size: inherit;
}

.metric-column-head,
.aw-list-row {
    min-width: 740px;
}

.metric-column-head {
    display: grid;
    grid-template-columns: minmax(0,1fr) var(--expression-extra) var(--expression-actions);
    background: var(--el-fill-color-light);
    padding: 10px 0;
}

.metric-column-head > :last-child {
    text-align: center;
}

.metric-head-fields {
    display: grid;
    grid-template-columns: var(--expression-columns);
    gap: 12px;
}

.aw-list-row {
    display: block;
}

.display-periods {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: inherit;
}

/* 仅扩大对比页面的标的配置区。 */
.comparison-config {
    grid-template-columns: 320px minmax(0, 1fr);
}

.comparison-config > aside {
    border-right: 1px solid var(--el-border-color-lighter);
    padding-right: 12px;
}

.target-code {
    margin-left: 8px;
    color: var(--el-text-color-secondary);
    font-size: 0.93em;
}
/* 搜索框与添加按钮保持同一行。 */
.target-add-row {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: nowrap;
}

.target-add-row > :first-child {
    flex: 1 1 0;
    min-width: 0;
}

.target-add-row > .el-button {
    flex: 0 0 auto;
    margin: 0;
}

.comparison-result {
    min-width: 0;
}

.comparison-scroll {
    overflow-x: auto;
    max-width: 100%;
}

.comparison-matrix {
    --metric-width: 180px;
    --target-width: 150px;
    width: 100%;
    min-width: calc(var(--metric-width) + var(--target-width) + var(--period-min-total));
    border-top: 1px solid var(--el-border-color-lighter);
    border-left: 1px solid var(--el-border-color-lighter);
}

.comparison-block {
    display: grid;
    grid-template-columns: var(--metric-width) var(--target-width) minmax(0, 1fr);
}

.matrix-cell {
    box-sizing: border-box;
    padding: 10px 12px;
    border-right: 1px solid var(--el-border-color-lighter);
    border-bottom: 1px solid var(--el-border-color-lighter);
    min-width: 0;
    min-height: 48px;
    display: flex;
    flex-direction: column;
    justify-content: center;
    overflow-wrap: anywhere;
    background: var(--matrix-bg, var(--el-bg-color));
}

.fixed-metric {
    grid-column: 1;
    position: sticky;
    left: 0;
    z-index: 3;
    text-align: center;
    align-items: center;
}

.fixed-target {
    grid-column: 2;
    position: sticky;
    left: var(--metric-width);
    z-index: 2;
    text-align: left;
    box-shadow: 3px 0 5px -4px var(--el-text-color-secondary);
}

.period-grid {
    grid-column: 3;
    display: grid;
    grid-template-columns: repeat(var(--period-count), minmax(0, 1fr));
    min-width: 0;
}

.period-heading {
    grid-column: 3;
    align-items: center;
    text-align: center;
}

.matrix-heading,
.period-head {
    --matrix-bg: var(--el-fill-color-light);
    font-weight: 600;
}

.matrix-heading {
    color: var(--el-text-color-secondary);
}

.period-head {
    text-align: center;
}

.matrix-stripe {
    --matrix-bg: var(--el-fill-color-lighter);
}

.metric-group {
    --matrix-bg: var(--el-bg-color);
}

.value-cell {
    text-align: center;
    align-items: center;
    font-variant-numeric: tabular-nums;
}

/* 日期及变化率继承结果区 small 的字体和字号。 */
.value-meta-line {
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 8px;
    white-space: nowrap;
}

.period-change-up {
    color: #d94b4b;
}

.period-change-down {
    color: #169b62;
}

@media (max-width: 680px) {
    .comparison-config {
        grid-template-columns: minmax(0, 1fr);
    }
}

.comparison-evidence-bar {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 12px 20px;
    margin-top: 12px;
}

.target-evidence {
    display: inline-flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
}
@media (max-width: 600px) {
    .comparison-matrix {
        --metric-width: 115px;
        --target-width: 105px;
    }
    .matrix-cell {
        padding: 8px 6px;
    }
}

</style>