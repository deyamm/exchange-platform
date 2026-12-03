<template>
    <div class="analysis-page layout-pd">
        <div class="page-heading">
            <div>
                <h2>指标排行</h2>
                <p>按多个指标依次排序，缺失值统一排在有值之后。</p>
            </div>
            <AnalysisExecutionControls
                result-type="RANKING"
                :busy="busy"
                :saving="saving"
                :modified="isDraftModified"
                :failure="failure"
                :context="committed"
                :saved-at="savedAt"
                :result-count="result.total"
                @load="loadSnapshot"
            />
        </div>
        <div class="ranking-layout">
            <el-card shadow="never" class="config-card" :inert="snapshotLoading || undefined">
                <template #header>
                    <span>排行配置</span>
                </template>
                <div class="configuration-content">
                    <section class="config-section type-section">
                        <div class="section-title">标的类型</div>
                        <el-radio-group :disabled="snapshotLoading" v-model="targetType" @change="resetPage">
                            <el-radio-button label="STOCK">股票</el-radio-button>
                            <el-radio-button label="INDEX">指数</el-radio-button>
                        </el-radio-group>
                    </section>
                    <section class="config-section scope-time-section">
                        <div class="scope-field">
                            <div class="section-title">标的范围</div>
                            <div class="scope-row" @click="scopeDialogVisible = true">
                                <TargetScopeSummary :scope="scope" :options="scopeOptions" />
                                <el-button link type="primary">修改</el-button>
                            </div>
                        </div>
                        <div class="as-of-time-section">
                            <div class="section-title">截至时间</div>
                            <el-date-picker v-model="endPeriod" type="date" value-format="YYYY-MM-DD" placeholder="可选：固定结束周期" clearable />
                    <AsOfTimePicker ref="timePicker" :disabled="snapshotLoading" v-model="asOfTime" label="" />
                        </div>
                    </section>
                    <section class="config-section topn">
                        <span class="section-title">Top</span>
                        <el-select v-model="topN" size="small">
                            <el-option v-for="n in [10, 20, 50, 100, 200]" :key="n" :label="String(n)" :value="n" />
                        </el-select>
                    </section>
                    <section class="config-section rules-section">
                        <div class="section-title">排行规则</div>
                        <div class="rules-list">
                            <div v-if="!rules.length" class="empty-hint">请添加至少一个数值指标</div>
                            <div
                                v-for="(rule, index) in rules"
                                :key="rule.expression.id"
                                class="rule-row"
                                draggable="true"
                                @dragstart="dragIndex = index"
                                @dragover.prevent
                                @drop="dropRule(index)"
                            >
                                <span class="priority">{{ index + 1 }}</span>
                                <span class="drag">⠿</span>
                                <span class="metric-name">
                                    <span>{{ metricCatalog[rule.expression.metricCode]?.metricName || rule.expression.metricCode }}</span>
                                    <small>{{ rule.expression.metricCode }}</small>
                                    <MetricExpressionEditor v-model="rule.expression" :target-type="targetType" />
                                    <el-button link @click="rules.push({ ...copyAnalysis(rule), expression: { ...copyAnalysis(rule.expression), id: crypto.randomUUID() } })">复制排序键</el-button>
                                </span>
                                <el-select v-model="rule.sortDirection" size="small" class="direction">
                                    <el-option label="从高到低" value="DESC" />
                                    <el-option label="从低到高" value="ASC" />
                                </el-select>
                                <el-button
                                    link
                                    type="danger"
                                    aria-label="删除"
                                    title="删除"
                                    @click="removeRule(rule.expression.id)"
                                >
                                    <svg width="14" height="14" viewBox="0 0 16 16" fill="none" aria-hidden="true">
                                        <path
                                            d="M4 4L12 12M12 4L4 12"
                                            stroke="currentColor"
                                            stroke-width="1.5"
                                            stroke-linecap="round"
                                        />
                                    </svg>
                                </el-button>
                            </div>
                        </div>
                        <el-button class="add-rule" @click="metricDialogVisible = true">+ 添加排行指标</el-button>
                    </section>
        <div class="ranking-filters">
            <el-select v-model="groupOperator" style="width:150px"><el-option value="AND" label="条件组全部满足" /><el-option value="OR" label="条件组任一满足" /></el-select>
            <el-button v-if="rules.length" @click="filterGroups.push({ conditions: [newTemporalCondition(rules[0].expression.metricCode)] })">增加排行前置条件组</el-button>
            <el-select v-model="detailLevel" style="width:180px"><el-option value="SUMMARY" label="结果与摘要证据" /><el-option value="FULL" label="保存完整窗口序列" /></el-select>
            <section v-for="(group, groupIndex) in filterGroups" :key="groupIndex" class="config-section">
                <div v-for="(condition,index) in group.conditions" :key="condition.id">
                    <MetricConditionEditor v-model="group.conditions[index]" :target-type="targetType" />
                    <el-select v-if="index < group.conditions.length - 1" v-model="condition.nextOperator" style="width:120px"><el-option value="AND" label="并且" /><el-option value="OR" label="或者" /></el-select>
                    <el-button link type="danger" @click="removeFilter(groupIndex,index)">删除条件</el-button>
                </div>
                <el-button v-if="rules.length" link @click="appendFilter(groupIndex)">增加条件</el-button>
            </section>
        </div>
                </div>
                <div class="actions">
                    <el-button type="primary" :loading="loading" @click="execute">生成排行</el-button>
                </div>
            </el-card>
            <el-card shadow="never" class="result-card">
                <template #header>
                    <div class="result-header">
                        <span>排行结果 <em v-if="executed">共 {{ result.total }} 个标的</em>
                        </span>
                        <span>
                            <el-button
                                :disabled="!executed || loading || busy || saving"
                                :loading="saving"
                                @click="save"
                            >保存结果</el-button>
                            <el-button
                                type="primary"
                                :disabled="!executed || loading || busy || saving || !selectedCodes.length"
                                @click="goCompare"
                            >进入对比</el-button>
                        </span>
                    </div>
                </template>
                <div class="result-content">
                    <el-alert v-if="!executed" title="设置范围和排行指标后生成结果" type="info" :closable="false" show-icon />
                    <el-table
                        v-else
                        :key="committed?.executionId || snapshotResultId"
                        v-loading="loading"
                        :data="result.rows"
                        row-key="targetCode"
                        border
                        stripe
                        height="100%"
                        @selection-change="selectedCodes = $event.map((row: any) => row.targetCode)"
                    >
                        <el-table-column type="selection" :reserve-selection="true" width="48" />
                        <el-table-column prop="rank" label="排名" width="72" />
                        <el-table-column prop="targetCode" label="代码" min-width="120" />
                        <el-table-column prop="targetName" label="名称" min-width="120" />
                        <el-table-column
                            v-for="rule in resultRules"
                            :key="rule.expression.id"
                            :label="`${expressionText(rule.expression)} ${rule.sortDirection === 'DESC' ? '↓' : '↑'}`"
                            min-width="130"
                        >
                            <template #default="{ row }">{{ display(row.expressionValues[rule.expression.id],
                                row.analysis?.expressionValues?.[rule.expression.id]?.outputUnit || resultCatalog[rule.expression.metricCode]?.unit) }}</template>
                        </el-table-column>
                        <el-table-column label="证据" width="90"><template #default="{ row }"><AnalysisEvidence :analysis="row.analysis" /></template></el-table-column>
                </el-table>
                </div>
                <el-pagination
                    v-if="executed"
                    :current-page="result.pageNo || 1"
                    :page-size="pageSize"
                    :total="result.total"
                    :page-sizes="[20, 50, 100, 200]"
                    :disabled="loading"
                    background
                    layout="total, sizes, prev, pager, next, jumper"
                    class="result-pagination"
                    @current-change="loadResultPage($event)"
                    @size-change="loadResultPage(1, $event)"
                />
            </el-card>
        </div>
        <TargetScopeSelector
            :open="scopeDialogVisible && !snapshotLoading"
            :target-type="targetType"
            :value="scope"
            :board-options="scopeOptions.board"
            :watch-group-options="scopeOptions.watchGroup"
            :index-type-options="scopeOptions.indexType"
            :index-publisher-options="scopeOptions.publisher"
            @confirm="confirmScope"
            @cancel="scopeDialogVisible = false"
        />
        <MetricSelector
            :key="targetType"
            :open="metricDialogVisible && !snapshotLoading"
            :target-type="targetType"
            selection-mode="MULTIPLE"
            :allowed-value-types="['INTEGER', 'DECIMAL', 'NUMBER', 'NUMERIC', 'FLOAT', 'DOUBLE']"
            :selected-metric-codes="rules.map(r => r.expression.metricCode)"
            @confirm="selectMetrics"
            @cancel="metricDialogVisible = false"
        />
    </div>
</template>

<script setup lang="ts">
import MetricExpressionEditor from '/@/components/common/MetricExpressionEditor.vue';
import MetricConditionEditor from '/@/components/common/MetricConditionEditor.vue';
import { rawExpression, newTemporalCondition, expressionText, type TemporalCondition } from '/@/types/metricAnalysis';
import AnalysisEvidence from '/@/components/common/AnalysisEvidence.vue';
import AnalysisExecutionControls from '/@/components/common/AnalysisExecutionControls.vue';
import { analysisKey, copyAnalysis, useAnalysisExecution } from '../../../utils/useAnalysisExecution';
import { computed, onMounted, onDeactivated, onBeforeUnmount, ref } from 'vue';
import { ElMessage } from 'element-plus';
import AsOfTimePicker from '/@/components/common/AsOfTimePicker.vue';
import MetricSelector from '/@/components/common/MetricSelector.vue';
import TargetScopeSelector from '/@/components/common/TargetScopeSelector.vue';
import TargetScopeSummary from '/@/components/common/TargetScopeSummary.vue';
import type { SelectableMetric } from '/@/api/commonSelectorApi';
import { queryScreeningScopeOptions } from '/@/api/screeningApi';
import { queryRanking, queryRankingPage, saveRankingResult, getRankingResult } from '/@/api/rankingApi';
import { emptyTargetScope, type TargetScope, type TargetScopeOptions, type TargetType } from '/@/types/targetScope';
import type { RankingQueryRequest, RankingResult, RankingRule } from '/@/types/ranking';
import { router } from '/@/router/index';

const targetType = ref<TargetType>('STOCK');
let optionsRequest = 0;
const scope = ref<TargetScope>(emptyTargetScope('STOCK'));
const scopeOptions = ref<TargetScopeOptions>({
    board: [],
    watchGroup: [],
    indexType: [],
    publisher: []
});
const asOfTime = ref<string | null>(null);
const endPeriod = ref<string | null>(null);
const rules = ref<RankingRule[]>([]);
const metricCatalog = ref<Record<string, SelectableMetric>>({});
const topN = ref(50);
const result = ref<RankingResult>({
    total: 0,
    rows: []
});
const selectedCodes = ref<string[]>([]);
const loading = ref(false);
const executed = ref(false);
const scopeDialogVisible = ref(false);
const metricDialogVisible = ref(false);
const dragIndex = ref(-1);
const pageSize = ref(20);
const timePicker = ref<InstanceType<typeof AsOfTimePicker>>();
const lifecycle = useAnalysisExecution(() => request());
const { committed, saving, failure, busy, isDraftModified: parametersModified } = lifecycle;
const isDraftModified = computed(() => parametersModified.value || !!committed.value && !!timePicker.value
    && timePicker.value.mode !== (committed.value.request.asOfTime ? 'SPECIFIED' : 'LATEST'));
const savedAt = ref<string>();
const snapshotLoading = ref(false);
const snapshotResultId = ref<string>();
const filterGroups = ref<{ conditions: TemporalCondition[] }[]>([]);
const groupOperator = ref<'AND' | 'OR'>('AND');
const detailLevel = ref<'SUMMARY' | 'FULL'>('SUMMARY');
const resultRules = computed(() => committed.value?.request.rankingRules || []);
const resultCatalog = computed(() => committed.value?.displayMetadata?.metrics || {});

let resultRequestVersion = 0;

onMounted(loadOptions);

async function loadOptions() {

    const type = targetType.value;
    const request = ++optionsRequest;
    const options = await queryScreeningScopeOptions(type);
    if (request === optionsRequest && type === targetType.value) scopeOptions.value = options;
}

async function resetPage() {

    scope.value = emptyTargetScope(targetType.value);
    rules.value = [];
    filterGroups.value = [];
    metricCatalog.value = {};
    metricDialogVisible.value = false;
    scopeDialogVisible.value = false;
    await loadOptions().catch(() => { });
}

function confirmScope(value: TargetScope) {

    scope.value = value;
    scopeDialogVisible.value = false;
}

function selectMetrics(codes: string[], metrics: SelectableMetric[]) {

    metricDialogVisible.value = false;
    const kept = rules.value.filter(rule => codes.includes(rule.expression.metricCode));
    const existing = new Set(kept.map(rule => rule.expression.metricCode));
    rules.value = [...kept, ...codes.filter(code => !existing.has(code)).map(code => ({
        expression: rawExpression(code), sortDirection: 'DESC' as const, priority: kept.length
    }))];
    metrics.forEach((metric) => {

        metricCatalog.value[metric.metricCode] = metric;
    });
}

function removeRule(code: string) {

    rules.value = rules.value.filter(rule => rule.expression.id !== code);
}

function dropRule(index: number) {

    if (dragIndex.value < 0 || dragIndex.value === index) return;
    const [rule] = rules.value.splice(dragIndex.value, 1);
    rules.value.splice(index, 0, rule);
    rules.value.forEach((item, i) => item.priority = i);
    dragIndex.value = -1;
}

function appendFilter(groupIndex: number) {
    const conditions = filterGroups.value[groupIndex].conditions;
    if (conditions.length) conditions[conditions.length - 1].nextOperator = 'AND';
    conditions.push(newTemporalCondition(rules.value[0].expression.metricCode));
}
function removeFilter(groupIndex: number, index: number) {
    const conditions = filterGroups.value[groupIndex].conditions;
    conditions.splice(index,1);
    if (!conditions.length) filterGroups.value.splice(groupIndex,1);
    else conditions[conditions.length - 1].nextOperator = undefined;
}
function request(): RankingQueryRequest {

    return {
        schemaVersion: 2, detailLevel: detailLevel.value, endPeriod: endPeriod.value,
        conditionGroups: filterGroups.value.map(group => ({ conditions: group.conditions.map((c,i) => ({ ...c, nextOperator: i < group.conditions.length - 1 ? c.nextOperator || 'AND' : undefined })) })), groupOperator: groupOperator.value,
        targetType: targetType.value,
        targetScope: scope.value,
        asOfTime: asOfTime.value,
        rankingRules: rules.value.map((rule, priority) => ({
            ...rule,
            priority
        })),
        topN: topN.value
    };
}

async function execute() {

    if (snapshotLoading.value) return;
    if (!rules.value.length) return ElMessage.warning('请至少添加一个排行指标');
    if (timePicker.value && !timePicker.value.validate()) return;
    const candidate = request();
    if (!candidate) return;
    const fixed = copyAnalysis(candidate);
    const frozenCatalog = copyAnalysis(metricCatalog.value);
    const token = lifecycle.begin();
    resultRequestVersion++;
    loading.value = true;
    try {

        const response = await queryRanking(fixed, 1, pageSize.value);
        if (!lifecycle.current(token)) return;
        lifecycle.commit(token, response.execution);
        result.value = copyAnalysis(response);
        executed.value = true;
        snapshotResultId.value = undefined;
        savedAt.value = undefined;
        selectedCodes.value = [];
    } catch (error) {

        lifecycle.finish(token, error);
    } finally {

        if (lifecycle.current(token)) {

            loading.value = false;
            lifecycle.finish(token);
        }
    }
}

async function loadResultPage(pageNo: number, nextPageSize = pageSize.value) {

    const queryId = result.value.queryId;
    if ((!queryId && !snapshotResultId.value) || !executed.value || busy.value || saving.value) return;
    const version = ++resultRequestVersion;
    loading.value = true;
    try {

        const response = queryId ? await queryRankingPage(queryId, pageNo, nextPageSize) : (await getRankingResult(snapshotResultId.value!, pageNo, nextPageSize)).result;
        if (version !== resultRequestVersion || busy.value) return;
        result.value = { ...response, execution: result.value.execution };
        pageSize.value = nextPageSize;
    } catch (error: any) {

        if (version === resultRequestVersion && error?.code === 41001) failure.value = '执行记录不存在，当前保留已加载结果，请重新执行';
    } finally {

        if (version === resultRequestVersion) loading.value = false;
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
    const view = { pageSize: pageSize.value };
    saving.value = true;
    try {

        const snapshot = await saveRankingResult({ queryId, viewState: view });
        if (lifecycle.current(token)) {

            savedAt.value = snapshot.savedAt;
            ElMessage.success(`已保存结果 ${snapshot.resultId}`);
        }
    } finally {

        saving.value = false;
    }
}

async function goCompare() {

    if (!executed.value || !committed.value || busy.value || loading.value || saving.value || !selectedCodes.value.length) return;
    const id = result.value.queryId;
    const token = lifecycle.identity();
    const type = committed.value.request.targetType;
    const codes = [...selectedCodes.value];
    const view = { pageSize: pageSize.value };
    saving.value = true;
    try {

        const snapshot = id ? await saveRankingResult({ queryId: id, viewState: view }) : { resultId: snapshotResultId.value };
        if (!lifecycle.current(token) || !snapshot.resultId) return;
        router.push({
            path: '/appConfig/comparing', query: {
                sourceType: 'RANKING_RESULT', sourceId: snapshot.resultId,
                selectedTargetCodes: codes.join(','), targetType: type
            }
        });
    } finally {

        saving.value = false;
    }
}

function display(value: unknown, unit?: string) {

    if (value === null || value === undefined || value === '') return '--';
    return `${value}${unit || ''}`;
}

function hydrate(params: RankingQueryRequest) {

    targetType.value = params.targetType;
    asOfTime.value = params.asOfTime;
    endPeriod.value = params.endPeriod || null;
    detailLevel.value = params.detailLevel || 'SUMMARY';
    timePicker.value?.restore(params.asOfTime);
    scope.value = copyAnalysis(params.targetScope);
    rules.value = copyAnalysis(params.rankingRules);
    filterGroups.value = copyAnalysis(params.conditionGroups || []); groupOperator.value = params.groupOperator;
    topN.value = params.topN;
    metricCatalog.value = copyAnalysis(committed.value?.displayMetadata.metrics || {});
    if (committed.value?.displayMetadata.scopeOptions) scopeOptions.value = copyAnalysis(committed.value.displayMetadata.scopeOptions);
    metricDialogVisible.value = false;
    scopeDialogVisible.value = false;
    void loadOptions().catch(() => { });
}
async function loadSnapshot(id: string) {

    if (!id || saving.value) return;
    const token = lifecycle.begin();
    resultRequestVersion++;
    metricDialogVisible.value = false;
    snapshotLoading.value = true;
    loading.value = true;
    try {

        let snapshot = await getRankingResult(id);
        if (snapshot.viewState?.pageSize && snapshot.viewState.pageSize !== snapshot.result.pageSize) snapshot = await getRankingResult(id, 1, snapshot.viewState.pageSize);
        if (!lifecycle.current(token)) return;
        if (!snapshot.request || !snapshot.result || !['STOCK', 'INDEX'].includes(snapshot.request.targetType)
            || !Array.isArray(snapshot.request.rankingRules) || !Array.isArray(snapshot.result.rows)) throw new Error('快照内容不完整');
        if (snapshot.execution && analysisKey(snapshot.execution.request) !== analysisKey(snapshot.request)) throw new Error('快照参数不一致');
        const context = snapshot.execution;
        if (!context || context.schemaVersion !== 2) throw new Error('仅支持 V2 执行快照');
        lifecycle.commit(token, { ...context, sourceResultId: id });
        result.value = copyAnalysis(snapshot.result);
        result.value.queryId = undefined;
        snapshotResultId.value = id;
        savedAt.value = snapshot.savedAt;
        executed.value = true;
        pageSize.value = snapshot.viewState?.pageSize || snapshot.result.pageSize || 20;
        selectedCodes.value = [];
        hydrate(copyAnalysis(snapshot.request));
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
onDeactivated(() => {

    lifecycle.cancel();
    resultRequestVersion++;
    snapshotLoading.value = false;
    loading.value = false;
});
onBeforeUnmount(() => {

    lifecycle.cancel();
    resultRequestVersion++;
});
</script>

<style scoped lang="scss">
.analysis-page {
    display: flex;
    flex-direction: column;
    height: 100%;
    min-height: 0;
    min-width: 0;
    box-sizing: border-box;
}

.page-heading {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 16px;
    flex-shrink: 0;
    margin-bottom: 18px;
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

.ranking-layout {
    display: grid;
    grid-template-columns: minmax(320px, 360px) minmax(0, 1fr);
    gap: 20px;
    flex: 1;
    align-items: stretch;
    min-height: 420px;
}

.config-card,
.result-card {
    min-width: 0;
    min-height: 0;
    border: 1px solid var(--el-border-color);
    border-radius: 8px;
    overflow: hidden;
    display: flex;
    flex-direction: column;
}

.config-card :deep(.el-card__header),
.result-card :deep(.el-card__header) {
    flex-shrink: 0;
    padding: 14px 16px;
    border-bottom: 1px solid var(--el-border-color-lighter);
    background: var(--el-fill-color-lighter);
}

.config-card :deep(.el-card__body),
.result-card :deep(.el-card__body) {
    padding: 16px;
    flex: 1;
    min-height: 0;
    min-width: 0;
    display: flex;
    flex-direction: column;
    box-sizing: border-box;
}

.configuration-content {
    flex: 1;
    min-height: 0;
    overflow-y: auto;
    display: flex;
    flex-direction: column;
    gap: 12px;
}

.config-section {
    flex-shrink: 0;
    min-width: 0;
    padding: 12px;
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 6px;
    background: var(--el-bg-color);
}

.section-title {
    margin-bottom: 10px;
    font-weight: 600;
}

.type-section {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    flex-wrap: wrap;
}

.type-section .section-title {
    margin: 0;
    flex-shrink: 0;
}

.scope-time-section {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    align-items: start;
    gap: 10px;
}

.scope-field,
.as-of-time-section {
    min-width: 0;
}

.scope-field .section-title,
.as-of-time-section .section-title {
    margin-bottom: 8px;
}

.scope-time-section .scope-row {
    min-height: var(--el-component-size, 32px);
    gap: 4px;
}

.as-of-time-section :deep(.el-date-editor),
.as-of-time-section :deep(.el-input) {
    width: 100%;
    min-width: 0;
}

.scope-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    cursor: pointer;
    overflow-wrap: anywhere;
}

.scope-row > :first-child {
    min-width: 0;
}

.scope-row > :last-child {
    flex-shrink: 0;
}

.scope-row:hover {
    border-color: var(--el-color-primary-light-5);
    background: var(--el-color-primary-light-9);
}

.topn {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
}

.topn .section-title {
    margin: 0;
}

.topn :deep(.el-select) {
    width: 112px;
}

.rules-list {
    display: flex;
    flex-direction: column;
    gap: 8px;
    max-height: 300px;
    overflow-y: auto;
}

.rule-row {
    flex-shrink: 0;
    display: grid;
    grid-template-columns: 20px 14px minmax(0, 1fr) auto;
    align-items: center;
    gap: 8px 6px;
    padding: 10px;
    border: 1px solid var(--el-border-color);
    border-radius: 6px;
    background: var(--el-fill-color-extra-light);
}

.priority {
    grid-column: 1;
    grid-row: 1;
    color: var(--el-color-primary);
    font-weight: 600;
    text-align: center;
}

.drag {
    grid-column: 2;
    grid-row: 1;
    color: var(--el-text-color-secondary);
    cursor: grab;
}

.metric-name {
    grid-column: 3;
    grid-row: 1;
    display: flex;
    flex-direction: row;
    align-items: baseline;
    gap: 6px;
    min-width: 0;
    overflow-wrap: anywhere;
}

.metric-name small {
    color: var(--el-text-color-secondary);
}

.rule-row > :deep(.el-button) {
    grid-column: 4;
    grid-row: 1;
    margin: 0;
}

.direction {
    grid-column: 3 / 5;
    grid-row: 2;
    width: 100%;
    min-width: 0;
}

.empty-hint {
    color: var(--el-text-color-secondary);
    font-size: 13px;
}

.add-rule {
    width: 100%;
    margin-top: 12px;
}

.actions {
    flex-shrink: 0;
    margin-top: 16px;
    padding-top: 16px;
    border-top: 1px solid var(--el-border-color-lighter);
}

.actions :deep(.el-button) {
    width: 100%;
}

.result-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    flex-wrap: wrap;
}

.result-header > span:last-child {
    display: flex;
    gap: 8px;
    flex-wrap: wrap;
}

.result-header > span:last-child :deep(.el-button + .el-button) {
    margin-left: 0;
}

.result-header em {
    margin-left: 10px;
    color: var(--el-color-primary);
    font-style: normal;
    font-size: 14px;
}

.result-content {
    flex: 1;
    min-height: 0;
    min-width: 0;
    overflow: hidden;
}

.result-pagination {
    flex-shrink: 0;
    margin-top: 16px;
    justify-content: flex-end;
    flex-wrap: wrap;
    gap: 6px;
}

@media (max-width: 1024px) {
    .analysis-page {
        height: auto;
    }

    .ranking-layout {
        grid-template-columns: minmax(0, 1fr);
        flex: none;
        min-height: 0;
    }

    .configuration-content {
        max-height: 65vh;
    }

    .result-content {
        flex: none;
        height: 480px;
    }
}

@media (max-width: 640px) {
    .ranking-layout {
        gap: 14px;
    }

    .config-card :deep(.el-card__body),
    .result-card :deep(.el-card__body) {
        padding: 12px;
    }
}
</style>