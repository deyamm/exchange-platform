<template>
    <div class="analysis-page layout-pd">
        <div class="page-heading">
            <div>
                <h2>标的对比</h2>
                <p>多个同类型标的的多指标客观横向比较。</p>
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
        <div class="comparison-layout">
            <el-card shadow="never" class="config-card" :inert="snapshotLoading || undefined">
                <template #header>
                    <span>对比配置</span>
                </template>
                <section class="config-section type-section">
                    <div class="section-title">标的类型</div>
                    <el-radio-group :disabled="snapshotLoading" v-model="targetType" @change="resetTargets">
                        <el-radio-button label="STOCK">股票</el-radio-button>
                        <el-radio-button label="INDEX">指数</el-radio-button>
                    </el-radio-group>
                </section>
                <section class="config-section">
                    <div class="section-title">对比标的</div>
                    <div class="search-row">
                        <TargetSearchBox
                            :key="targetType"
                            :target-type="targetType"
                            v-model="searchTarget"
                            @select="addTarget"
                        />
                        <el-tag
                            v-for="target in targets"
                            :key="target.targetCode"
                            closable
                            @close="removeTarget(target.targetCode)"
                        >{{ target.targetCode }} {{ target.targetName }}</el-tag>
                    </div>
                </section>
                <section class="config-section as-of-time-section">
                    <div class="section-title">截至时间</div>
                    <el-date-picker v-model="endPeriod" type="date" value-format="YYYY-MM-DD" placeholder="可选：固定结束周期" clearable />
                    <AsOfTimePicker ref="timePicker" :disabled="snapshotLoading" v-model="asOfTime" label="" />
                </section>
                <section class="config-section">
                    <div class="section-title">对比指标</div>
                    <div class="metric-tags">
                        <el-tag
                            v-for="metric in selectedMetrics"
                            :key="metric.metricCode"
                            closable
                            @close="removeMetric(metric.metricCode)"
                        >{{ metric.metricName }}</el-tag>
                        <el-button link type="primary" @click="metricDialogVisible = true">修改指标</el-button>
                    </div>
                </section>
        <div v-for="(row,index) in comparisonRows" :key="row.rowId" style="margin:12px 0">
            <MetricExpressionEditor v-if="row.rowType === 'VALUE' && row.expression" v-model="row.expression" :target-type="targetType" />
            <MetricConditionEditor v-else-if="row.condition" v-model="row.condition" :target-type="targetType" />
            <el-button link @click="comparisonRows.push({ rowId: crypto.randomUUID(), rowType: 'VALUE', expression: rawExpression(row.expression?.metricCode || row.condition!.left.metricCode) })">增加数值行</el-button>
            <el-button link @click="comparisonRows.push({ rowId: crypto.randomUUID(), rowType: 'CONDITION', condition: newTemporalCondition(row.expression?.metricCode || row.condition!.left.metricCode) })">增加判断行</el-button>
            <el-button link type="danger" @click="comparisonRows.splice(index,1)">删除行</el-button>
        </div>
        <el-select v-model="detailLevel" style="width:180px"><el-option value="SUMMARY" label="结果与摘要证据" /><el-option value="FULL" label="保存完整窗口序列" /></el-select>
                <div class="actions">
                    <el-button type="primary" :loading="loading" @click="execute">生成对比</el-button>
                </div>
            </el-card>
            <el-card shadow="never" class="result-card">
                <template #header>
                    <div class="result-header">
                        <span>对比矩阵</span>
                        <el-button :disabled="!executed || busy || saving" :loading="saving" @click="save">保存结果</el-button>
                    </div>
                </template>
                <el-alert v-if="!executed" title="选择至少两个同类型标的和一个指标" type="info" :closable="false" show-icon />
                <el-table v-else :data="result.rows" class="result-table" border stripe>
                    <el-table-column prop="metricName" label="指标" min-width="160">
                        <template #default="{ row }">{{ row.metricName }} <small>{{ row.metricCode }}</small>
                        </template>
                    </el-table-column>
                    <el-table-column
                        v-for="target in result.targets"
                        :key="target.targetCode"
                        :label="target.targetName || target.targetCode"
                        min-width="140"
                    >
                        <template #default="{ row }">{{ row.rowType === 'CONDITION' ? ({ TRUE: '满足', FALSE: '不满足', UNKNOWN: '数据不足或不可计算' }[row.values[target.targetCode]]) : display(row.values[target.targetCode], row.unit) }} <AnalysisEvidence :analysis="row.analysis?.[target.targetCode]" /></template>
                    </el-table-column>
                </el-table>
            </el-card>
        </div>
        <MetricSelector
            :key="targetType"
            :open="metricDialogVisible && !snapshotLoading"
            :target-type="targetType"
            selection-mode="MULTIPLE"
            :selected-metric-codes="selectedMetrics.map(metric => metric.metricCode)"
            @confirm="selectMetrics"
            @cancel="metricDialogVisible = false"
        />
    </div>
</template>

<script setup lang="ts" name="appComparing">
import AnalysisEvidence from '/@/components/common/AnalysisEvidence.vue';
import AnalysisExecutionControls from '/@/components/common/AnalysisExecutionControls.vue';
import { analysisKey, copyAnalysis, useAnalysisExecution } from '../../../utils/useAnalysisExecution';
import { computed, onMounted, onActivated, onDeactivated, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import AsOfTimePicker from '/@/components/common/AsOfTimePicker.vue';
import MetricExpressionEditor from '/@/components/common/MetricExpressionEditor.vue';
import MetricConditionEditor from '/@/components/common/MetricConditionEditor.vue';
import { rawExpression, newTemporalCondition } from '/@/types/metricAnalysis';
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
const endPeriod = ref<string | null>(null);
const selectedMetrics = ref<SelectableMetric[]>([]);
const metricCatalog = ref<Record<string, SelectableMetric>>({});
let metricOptionsRequest = 0;
const metricDialogVisible = ref(false);
const result = ref<ComparisonResult>({
    targetType: targetType.value,
    targets: [],
    rows: []
});
const loading = ref(false);
const executed = ref(false);
const timePicker = ref<InstanceType<typeof AsOfTimePicker>>();
const lifecycle = useAnalysisExecution(() => request());
const { committed, saving, failure, busy, isDraftModified: parametersModified } = lifecycle;
const isDraftModified = computed(() => parametersModified.value || !!committed.value && !!timePicker.value
    && timePicker.value.mode !== (committed.value.request.asOfTime ? 'SPECIFIED' : 'LATEST'));
const savedAt = ref<string>();
const snapshotLoading = ref(false);
const snapshotResultId = ref<string>();
let handledRouteSnapshotId: string | undefined;
const resultCatalog = computed(() => committed.value?.displayMetadata?.metrics || {});

onMounted(() => {

    const codes = String(route.query.selectedTargetCodes || '').split(',').filter(Boolean);
    codes.forEach(code => targets.value.push({
        targetCode: code,
        targetName: code
    }));
    void loadMetrics().catch(() => { });
});

const comparisonRows = ref<ComparisonRow[]>([]);
const detailLevel = ref<'SUMMARY' | 'FULL'>('SUMMARY');
const metricCodes = computed(() => selectedMetrics.value.map(metric => metric.metricCode));

async function loadMetrics() {

    const type = targetType.value;
    const request = ++metricOptionsRequest;
    const page = await querySelectableMetrics({
        targetType: targetType.value,
        pageNo: 1,
        pageSize: 200
    });
    if (request === metricOptionsRequest && type === targetType.value) metricCatalog.value = { ...Object.fromEntries(page.records.map(metric => [metric.metricCode, metric])), ...metricCatalog.value };
}

function resetTargets() {

    targets.value = [];
    selectedMetrics.value = [];
    comparisonRows.value = [];
    metricDialogVisible.value = false;
    metricCatalog.value = {};
    searchTarget.value = null;
    void loadMetrics().catch(() => { });
}

function addTarget(target: TargetRef) {

    if (target.targetType !== targetType.value) return ElMessage.warning('只能添加同一标的类型');
    if (!targets.value.some(item => item.targetCode === target.targetCode)) targets.value.push({
        targetCode: target.targetCode,
        targetName: target.targetName
    });
    searchTarget.value = null;
}

function removeTarget(code: string) {

    targets.value = targets.value.filter(target => target.targetCode !== code);
}

function selectMetrics(codes: string[], metrics: SelectableMetric[]) {

    metricDialogVisible.value = false;
    metrics.forEach((metric) => {

        metricCatalog.value[metric.metricCode] = metric;
    });
    const kept = comparisonRows.value.filter(row => codes.includes(row.expression?.metricCode || row.condition?.left.metricCode || ''));
    const existing = new Set(kept.map(row => row.expression?.metricCode || row.condition?.left.metricCode));
    comparisonRows.value = [...kept, ...codes.filter(code => !existing.has(code)).map(code => ({ rowId: crypto.randomUUID(), rowType: 'VALUE' as const, expression: rawExpression(code) }))];
    selectedMetrics.value = codes.map(code => metricCatalog.value[code] || ({ metricCode: code, metricName: code + '（不可用）', metricCategory: '' }));
}

function removeMetric(code: string) {

    selectedMetrics.value = selectedMetrics.value.filter(metric => metric.metricCode !== code);
    comparisonRows.value = comparisonRows.value.filter(row => (row.expression?.metricCode || row.condition?.left.metricCode) !== code);
}

function request(): ComparisonQueryRequest {

    return {
        targetType: targetType.value,
        targetCodes: targets.value.map(target => target.targetCode),
        rows: copyAnalysis(comparisonRows.value), schemaVersion: 2, detailLevel: detailLevel.value, endPeriod: endPeriod.value,
        asOfTime: asOfTime.value
    };
}

async function execute() {

    if (snapshotLoading.value) return;
    if (targets.value.length < 2) return ElMessage.warning('请至少选择两个标的');
    if (!comparisonRows.value.length) return ElMessage.warning('请至少选择一个指标');
    if (timePicker.value && !timePicker.value.validate()) return;
    const candidate = request();
    if (!candidate) return;
    const fixed = copyAnalysis(candidate);
    const frozenCatalog = copyAnalysis(metricCatalog.value);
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

function display(value: unknown, unit?: string) {

    if (value === null || value === undefined || value === '') return '--';
    return `${value}${unit || ''}`;
}

function hydrate(params: ComparisonQueryRequest) {

    targetType.value = params.targetType;
    asOfTime.value = params.asOfTime;
    endPeriod.value = params.endPeriod || null;
    detailLevel.value = params.detailLevel || 'SUMMARY';
    timePicker.value?.restore(params.asOfTime);
    const names = new Map(result.value.targets.map(item => [item.targetCode, item.targetName]));
    targets.value = params.targetCodes.map(code => ({ targetCode: code, targetName: names.get(code) || code }));
    metricCatalog.value = copyAnalysis(committed.value?.displayMetadata.metrics || {});
    comparisonRows.value = copyAnalysis(params.rows); detailLevel.value = params.detailLevel;
    selectedMetrics.value = [...new Set(params.rows.map(row => row.expression?.metricCode || row.condition!.left.metricCode))].map(code => metricCatalog.value[code] || ({ metricCode: code, metricName: code + '（未记录/不可用）', metricCategory: '' }));
    searchTarget.value = null;
    metricDialogVisible.value = false;
}
async function loadSnapshot(id: string) {

    if (!id || saving.value) return;
    const token = lifecycle.begin();

    metricDialogVisible.value = false;
    snapshotLoading.value = true;
    loading.value = true;
    try {

        let snapshot = await getComparisonResult(id);

        if (!lifecycle.current(token)) return;
        if (!snapshot.request || !snapshot.result || !['STOCK', 'INDEX'].includes(snapshot.request.targetType)
            || !Array.isArray(snapshot.request.rows) || !Array.isArray(snapshot.result.rows)) throw new Error('快照内容不完整');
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
    }
    finally {

        if (lifecycle.current(token)) {

            snapshotLoading.value = false;
            loading.value = false;
            lifecycle.finish(token);
        }
    }
}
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

<style scoped lang="scss">
.analysis-page {
    min-width: 0;
}

.page-heading,
.result-header,
.type-section {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
}

.page-heading {
    margin-bottom: 18px;
    gap: 16px;
}

.page-heading > div:first-child {
    min-width: 0;
}

.page-heading h2 {
    margin: 0 0 6px;
    font-size: 20px;
}

.page-heading p {
    margin: 0;
    color: var(--el-text-color-secondary);
    font-size: 13px;
}

.comparison-layout {
    display: grid;
    grid-template-columns: minmax(320px, 360px) minmax(0, 1fr);
    gap: 20px;
    align-items: start;
}

.config-card,
.result-card {
    min-width: 0;
    border: 1px solid var(--el-border-color);
    border-radius: 8px;
    overflow: hidden;
}

.config-card :deep(.el-card__header),
.result-card :deep(.el-card__header) {
    padding: 14px 16px;
    border-bottom: 1px solid var(--el-border-color-lighter);
    background: var(--el-fill-color-lighter);
}

.config-card :deep(.el-card__body),
.result-card :deep(.el-card__body) {
    padding: 16px;
}

.config-section {
    min-width: 0;
    margin-bottom: 12px;
    padding: 14px;
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 6px;
    background: var(--el-bg-color);
}

.config-section:last-of-type {
    margin-bottom: 0;
}

.section-title {
    margin-bottom: 10px;
    font-weight: 600;
}

.type-section {
    flex-wrap: wrap;
}

.type-section .section-title {
    margin: 0;
    flex-shrink: 0;
}

.search-row,
.metric-tags {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
    min-width: 0;
}

.search-row > :first-child {
    flex: 0 0 100%;
    width: 100%;
    min-width: 0;
}

.search-row :deep(.stock-search-box),
.as-of-time-section :deep(.el-date-editor),
.as-of-time-section :deep(.el-input) {
    width: 100%;
    min-width: 0;
}

.search-row :deep(.el-tag),
.metric-tags :deep(.el-tag) {
    max-width: 100%;
    height: auto;
    min-height: 24px;
    white-space: normal;
}

.search-row :deep(.el-tag__content),
.metric-tags :deep(.el-tag__content) {
    min-width: 0;
    overflow-wrap: anywhere;
}

.actions {
    margin-top: 16px;
    padding-top: 16px;
    border-top: 1px solid var(--el-border-color-lighter);
    text-align: right;
}

.actions :deep(.el-button) {
    width: 100%;
}

.result-header {
    flex-wrap: wrap;
}

.result-table {
    width: 100%;
}

small {
    color: var(--el-text-color-secondary);
}

@media (max-width: 1024px) {
    .comparison-layout {
        grid-template-columns: minmax(0, 1fr);
    }
}

@media (max-width: 640px) {
    .comparison-layout {
        gap: 14px;
    }

    .config-card :deep(.el-card__body),
    .result-card :deep(.el-card__body),
    .config-section {
        padding: 12px;
    }
}
</style>