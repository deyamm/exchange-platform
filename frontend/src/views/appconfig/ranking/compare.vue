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
                <div class="aw-split">
                    <aside>
                        <div class="section-title">对比标的（{{ targets.length }}）</div>
                        <TargetSearchBox
                            :key="targetType"
                            :target-type="targetType"
                            v-model="searchTarget"
                            @select="addTarget"
                        />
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
                <el-table v-else :data="result.rows" class="result-table" stripe>
                    <el-table-column prop="metricName" label="指标" min-width="160" fixed="left">
                        <template #default="{ row }">
                            {{ row.metricName }}
                            <small>{{ row.metricCode }}</small>
                        </template>
                    </el-table-column>
                    <el-table-column prop="periodKey" label="观察期" min-width="120" fixed="left" />
                    <el-table-column
                        v-for="target in result.targets"
                        :key="target.targetCode"
                        :label="`${target.targetName || target.targetCode}（${target.targetCode}）`"
                        min-width="140"
                        align="right"
                    >
                        <template #default="{ row }">
                            {{ display(row.values[target.targetCode], row.unit, row.details?.[target.targetCode]) }}
                            <small class="data-time">
                                {{ row.dataTimes?.[target.targetCode] }}{{ row.details?.[target.targetCode]?.partial ? '（本期未完成）' : '' }}
                            </small>
                            <AnalysisEvidence :analysis="row.analysis?.[target.targetCode]" :metrics="resultCatalog" :metadata="committed?.displayMetadata?.metadata" />
                        </template>
                    </el-table-column>
                </el-table>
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
import AnalysisExecutionControls from '/@/components/common/AnalysisExecutionControls.vue';
import { analysisKey, copyAnalysis, useAnalysisExecution } from '../../../utils/useAnalysisExecution';
import { computed, onMounted, onActivated, onDeactivated, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import AsOfTimePicker from '/@/components/common/AsOfTimePicker.vue';
import MetricExpressionEditor from '/@/components/common/MetricExpressionEditor.vue';
import { rawExpression, periodLabels, type TemporalCapabilities } from '/@/types/metricAnalysis';
import { formatMetricValue } from '/@/types/metricUnits';
import type { ComparisonRow } from '/@/types/comparison';
import MetricSelector from '/@/components/common/MetricSelector.vue';
import TargetSearchBox from '/@/components/common/TargetSearchBox.vue';
import { querySelectableMetrics, type SelectableMetric } from '/@/api/commonSelectorApi';
import { queryComparison, saveComparisonResult, getComparisonResult } from '/@/api/comparisonApi';
import type { ComparisonQueryRequest, ComparisonResult, ComparisonTarget } from '/@/types/comparison';
import type { TargetType } from '/@/types/targetScope';
import type { TargetRef } from '/@/types/targetScope';

const route = useRoute();
const router = useRouter();
const targetType = ref<TargetType>((route.query.targetType as TargetType) || 'STOCK');
const targets = ref<ComparisonTarget[]>([]);
const searchTarget = ref<TargetRef | null>(null);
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
    searchTarget.value = null;
    void loadMetrics().catch(() => { });
}

/** 仅添加同类型且尚未存在的标的，并清理搜索选择。 */
function addTarget(target: TargetRef) {
    if (target.targetType !== targetType.value) return ElMessage.warning('只能添加同一标的类型');
    if (!targets.value.some((item) => item.targetCode === target.targetCode))
        targets.value.push({
            targetCode: target.targetCode,
            targetName: target.targetName,
        });
    searchTarget.value = null;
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

/** 格式化本次执行的单位，避免使用后来修改的指标配置。 */
function display(value: unknown, unit?: string, detail?: Record<string, any>) {
    return formatMetricValue(value, unit, detail);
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

    searchTarget.value = null;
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

.aw-split > aside {
    border-right: 1px solid var(--el-border-color-lighter);
    padding-right: 12px;
}

.target-code {
    margin-left: 8px;
    color: var(--el-text-color-secondary);
    font-size: 0.93em;
}
</style>