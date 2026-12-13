<template>
    <div class="screening-page layout-pd">
        <AnalysisWorkspace config-title="筛选配置" :disabled="snapshotLoading">
            <!-- 页面标题及执行记录入口 -->
            <template #header>
                <div class="page-heading">
                    <div>
                        <h2>条件筛选</h2>
                    </div>
                    <AnalysisExecutionControls
                        result-type="FILTERING"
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
            </template>
            <!-- 基础配置：沿用原有标的、范围及时间控件 -->
            <template #basic>
                <section class="configuration-section target-type-section">
                    <div class="section-title">标的类型</div>
                    <el-radio-group class="target-type-options" :disabled="snapshotLoading" v-model="targetType" @change="changeTargetType">
                        <el-radio-button label="STOCK"><span class="target-type-text">股票</span></el-radio-button>
                        <el-radio-button label="INDEX"><span class="target-type-text">指数</span></el-radio-button>
                    </el-radio-group>
                </section>
                <section class="configuration-section scope-time-section">
                    <div class="scope-field">
                        <div class="section-title">标的范围</div>
                        <div class="scope-section" @click="scopeDialogVisible = true">
                            <TargetScopeSummary :scope="scope" :options="scopeOptions" />
                            <el-button link type="primary">修改</el-button>
                        </div>
                    </div>
                    <div class="as-of-time-section">
                        <div class="section-title">数据时间</div>
                        <AsOfTimePicker ref="timePicker" :disabled="snapshotLoading" v-model="asOfTime" label="" />
                    </div>
                </section>
            </template>
            <!-- 业务配置区：仅调整展示结构，不改变配置数据 -->
            <template #configuration>
                <MetricConditionGroups
                    v-model="conditionGroups"
                    v-model:group-operator="groupOperator"
                    :target-type="targetType"
                    @metrics="rememberMetrics"
                />
            </template>
            <!-- 收起配置时显示的摘要 -->
            <template #summary>
                {{ conditionGroups.length }} 个条件组 · {{ conditionGroups.reduce((n, g) => n + g.conditions.length, 0) }} 项条件 · 组间 {{ groupOperator }}
            </template>
            <!-- 执行操作：沿用原有事件及加载状态 -->
            <template #actions>
                <div class="configuration-footer">
                    <el-button type="primary" :loading="loading" @click="executeScreening">执行筛选</el-button>
                </div>
            </template>
            <!-- 结果标题及原有保存、联动操作 -->
            <template #result-header>
                <div class="result-header">
                    <span>
                        筛选结果
                        <em v-if="hasExecuted">命中 {{ result.total }} 个标的</em>
                    </span>
                    <span>
                        <el-button
                            :disabled="!hasExecuted || loading || busy || saving"
                            :loading="saving"
                            @click="saveResultSnapshot"
                        >
                            保存结果
                        </el-button>
                        <el-button
                            type="primary"
                            :disabled="!hasExecuted || loading || busy || saving || !selectedTargetCodes.length"
                            @click="goCompare"
                        >
                            进入对比
                        </el-button>
                    </span>
                </div>
            </template>
            <!-- 结果展示：沿用原有数据、格式化及事件绑定 -->
            <template #result>
                <el-empty v-if="!hasExecuted" :image-size="76" description="设置范围与条件后执行筛选" />
                <el-table
                    v-else
                    :key="committed?.executionId || snapshotResultId"
                    ref="resultTable"
                    v-loading="loading"
                    :data="result.rows"
                    :default-sort="defaultSort"
                    row-key="targetCode"
                    stripe
                    class="result-table"
                    @sort-change="handleSortChange"
                    @selection-change="selectedTargetCodes = $event.map((row: any) => row.targetCode)"
                >
                    <el-table-column
                        type="selection"
                        :reserve-selection="true"
                        width="48"
                        fixed="left"
                        align="center"
                        header-align="center"
                    />
                    <el-table-column label="标的" width="140" fixed="left" align="left" header-align="left">
                        <template #default="{ row }">
                            {{ row.targetName }}
                            <small>{{ row.targetCode }}</small>
                        </template>
                    </el-table-column>
                    <el-table-column
                        v-for="metricCode in resultMetricCodes"
                        :key="metricCode"
                        :prop="`expressionValues.${metricCode}`"
                        min-width="160"
                        align="center"
                        header-align="center"
                        :sortable="result.queryId ? 'custom' : false"
                    >
                        <template #header>
                            <el-tooltip :content="resultHeaders[metricCode].tooltip" placement="top" :show-after="300">
                                <div class="analysis-metric-header">
                                    <div class="analysis-metric-title">
                                        {{ resultHeaders[metricCode].title }}
                                    <span v-if="sortMetricCode === metricCode && sortDirection" class="analysis-sort-arrow">
                                        {{ sortDirection === 'DESC' ? '↓' : '↑' }}
                                    </span>
                                    </div>
                                    <small v-if="resultHeaders[metricCode].subtitle">{{ resultHeaders[metricCode].subtitle }}</small>
                                </div>
                            </el-tooltip>
                        </template>
                        <template #default="{ row }">
                            {{
                                displayMetricValue(
                                    row.expressionValues[metricCode],
                                    committed?.displayMetadata?.metadata?.expressions?.[metricCode]?.outputUnit || row.analysis?.expressionValues?.[metricCode]?.outputUnit,
                                    committed?.displayMetadata?.metadata?.expressions?.[metricCode] || row.analysis?.expressionValues?.[metricCode]
                                )
                            }}
                            <small class="data-time">
                                {{ row.analysis?.expressionValues?.[metricCode]?.actualDataTime || row.analysis?.expressionValues?.[metricCode]?.periodKey
                                }}{{ row.analysis?.expressionValues?.[metricCode]?.partial ? '（本期未完成）' : '' }}
                            </small>
                        </template>
                    </el-table-column>
                    <el-table-column label="证据" width="148" align="center" header-align="center">
                        <template #default="{ row }">
                            <AnalysisEvidence
                                :analysis="row.analysis"
                                :metrics="resultCatalog"
                                :metadata="committed?.displayMetadata?.metadata"
                            />
                        </template>
                    </el-table-column>
                </el-table>
            </template>
            <!-- 分页：继续使用原有结果查询逻辑 -->
            <template #result-footer>
                <el-pagination
                    v-if="hasExecuted"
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
            </template>
        </AnalysisWorkspace>
        <TargetScopeSelector
            :open="scopeDialogVisible && !snapshotLoading"
            :target-type="targetType"
            :value="scope"
            :board-options="scopeOptions.board"
            :index-options="scopeOptions.index"
            :watch-group-options="scopeOptions.watchGroup"
            :index-type-options="scopeOptions.indexType"
            :index-publisher-options="scopeOptions.publisher"
            @confirm="confirmScope"
            @cancel="scopeDialogVisible = false"
        />
    </div>
</template>

<script setup lang="ts" name="pagesFiltering">
import AnalysisWorkspace from '/@/components/common/AnalysisWorkspace.vue';
import AnalysisEvidence from '/@/components/common/AnalysisEvidence.vue';
import AnalysisExecutionControls from '/@/components/common/AnalysisExecutionControls.vue';
import { analysisKey, copyAnalysis, useAnalysisExecution } from '../../../utils/useAnalysisExecution';
import { computed, onMounted, onDeactivated, onBeforeUnmount, ref } from 'vue';
import { router } from '/@/router';
import { ElMessage } from 'element-plus';
import type { TableInstance } from 'element-plus';
import MetricConditionGroups from '/@/components/common/MetricConditionGroups.vue';
import { periodLabels, reportLabels, type MetricExpression } from '/@/types/metricAnalysis';
import { formatMetricValue } from '/@/types/metricUnits';
import AsOfTimePicker from '/@/components/common/AsOfTimePicker.vue';
import TargetScopeSelector from '/@/components/common/TargetScopeSelector.vue';
import TargetScopeSummary from '/@/components/common/TargetScopeSummary.vue';
import type { SelectableMetric } from '/@/api/commonSelectorApi';
import {
    queryScreeningResult,
    queryScreeningResultPage,
    queryScreeningScopeOptions,
    saveScreeningResult,
    getScreeningResultSnapshot,
} from '/@/api/screeningApi';
import { emptyTargetScope, type TargetScope, type TargetScopeOptions, type TargetType } from '/@/types/targetScope';
import type { LogicOperator, MetricConditionGroup, ScreeningQueryRequest, ScreeningResult, SortDirection } from '/@/types/screening';

const targetType = ref<TargetType>('STOCK');
let scopeOptionsRequest = 0;
const scope = ref<TargetScope>(emptyTargetScope(targetType.value));
const scopeOptions = ref<TargetScopeOptions>({
    board: [],
    index: [],
    watchGroup: [],
    indexType: [],
    publisher: [],
});
const asOfTime = ref<string | null>(null);
const conditionGroups = ref<{ 
    id?: string; 
    conditions: import('/@/types/metricAnalysis').TemporalCondition[] 
}[]>([{ 
        id: crypto.randomUUID(), 
        conditions: [] 
    },
]);
const groupOperator = ref<LogicOperator>('AND');

/** 按指标编码维护元数据索引，供结果标签及证据展示使用。 */
function rememberMetrics(metrics: SelectableMetric[]) {
    metrics.forEach((metric) => {
        metricCatalog.value[metric.metricCode] = metric;
    });
}

const metricCatalog = ref<Record<string, SelectableMetric>>({});
const result = ref<ScreeningResult>({ total: 0, rows: [] });
const resultTable = ref<TableInstance>();
const hasExecuted = ref(false);
const loading = ref(false);
const scopeDialogVisible = ref(false);
const sortMetricCode = ref<string>();
const sortDirection = ref<SortDirection>();
const defaultSort = computed(() => ({
    prop: sortMetricCode.value ? `expressionValues.${sortMetricCode.value}` : undefined,
    order: sortDirection.value === 'ASC' ? 'ascending' : sortDirection.value === 'DESC' ? 'descending' : null,
}));
const selectedTargetCodes = ref<string[]>([]);
const pageSize = ref(20);
const timePicker = ref<InstanceType<typeof AsOfTimePicker>>();
const lifecycle = useAnalysisExecution(() => toRequest(true));
const { committed, saving, failure, busy, isDraftModified: parametersModified } = lifecycle;
const isDraftModified = computed(
    () =>
        parametersModified.value ||
        (!!committed.value && !!timePicker.value && timePicker.value.mode !== (committed.value.request.asOfTime ? 'SPECIFIED' : 'LATEST'))
);
const savedAt = ref<string>();
const snapshotLoading = ref(false);
const snapshotResultId = ref<string>();
const resultCatalog = computed(() => committed.value?.displayMetadata?.metrics || {});

let resultRequestVersion = 0;
let appliedSortMetricCode: string | undefined;
let appliedSortDirection: SortDirection | undefined;

// 结果列按表达式实例 ID 去重，保留左右两侧及同指标不同窗口的独立结果。
const resultMetricCodes = computed(() => [
    ...new Set(
        committed.value?.request.conditionGroups.flatMap((group) =>
            group.conditions.flatMap((item) => [item.left.id, ...(item.right?.kind === 'METRIC' ? [item.right.expression.id] : [])])
        ) || []
    ),
]);
onMounted(loadScopeOptions);

/** 加载当前标的类型的范围选项；通过请求序号避免旧响应覆盖新选择。 */
async function loadScopeOptions() {
    const type = targetType.value;
    const request = ++scopeOptionsRequest;
    const options = await queryScreeningScopeOptions(type);
    if (request === scopeOptionsRequest && type === targetType.value) scopeOptions.value = options;
}

/** 切换标的类型时重置与类型相关的配置，再加载对应范围选项。 */
async function changeTargetType() {
    // Type changes reset only the next request draft.
    scope.value = emptyTargetScope(targetType.value);
    scopeOptions.value = {
        board: [],
        index: [],
        watchGroup: [],
        indexType: [],
        publisher: [],
    };
    conditionGroups.value = [{ id: crypto.randomUUID(), conditions: [] }];
    metricCatalog.value = {};
    await loadScopeOptions().catch(() => { });
}

/** 接收范围选择器确认结果，并关闭选择器。 */
function confirmScope(nextScope: TargetScope) {
    scope.value = nextScope;
    scopeDialogVisible.value = false;
}

/** 根据本次执行的指标元数据生成结果列标题。 */
function resultExpression(id: string) {
    return committed.value?.request.conditionGroups
        .flatMap((g) => g.conditions.flatMap((c) => [c.left, ...(c.right?.kind === 'METRIC' ? [c.right.expression] : [])]))
        .find((e) => e.id === id);
}

/** 固定 V2 条件结构，并规范末项连接符及本次执行的窗口/证据选项。 */
function toRequest(quiet = false): ScreeningQueryRequest | undefined {
    if (!conditionGroups.value.length || !conditionGroups.value.every((group) => group.conditions.length)) {
        if (!quiet) ElMessage.warning('每个条件组至少需要一个指标条件');
        return undefined;
    }

    try {
        const groups: MetricConditionGroup[] = conditionGroups.value.map((group) => ({
            conditions: group.conditions.map((condition, index) => ({
                ...condition,
                nextOperator: index < group.conditions.length - 1 ? condition.nextOperator || 'AND' : undefined,
            })),
        }));

        return {
            schemaVersion: 2,
            targetType: targetType.value,
            targetScope: scope.value,
            asOfTime: asOfTime.value,
            conditionGroups: groups,
            groupOperator: groupOperator.value,
        };
    } catch (error) {
        if (!quiet) 
            ElMessage.warning(error instanceof Error ? error.message : '筛选条件不完整');
        return undefined;
    }
}

/** 校验配置并固定本次执行参数；仅接收当前执行标识对应的响应。 */
async function executeScreening() {
    if (snapshotLoading.value) return;

    if (timePicker.value && !timePicker.value.validate()) 
        return;
    const candidate = toRequest();
    if (!candidate) return;
    const fixed = copyAnalysis(candidate);
    const token = lifecycle.begin();
    resultRequestVersion++;
    loading.value = true;
    try {
        const response = await queryScreeningResult(fixed, 1, pageSize.value);
        if (!lifecycle.current(token)) return;
        lifecycle.commit(token, response.execution);
        result.value = copyAnalysis(response);
        hasExecuted.value = true;
        snapshotResultId.value = undefined;
        savedAt.value = undefined;
        selectedTargetCodes.value = [];
        appliedSortMetricCode = fixed.sortMetricCode;
        appliedSortDirection = fixed.sortDirection;
        sortMetricCode.value = fixed.sortMetricCode;
        sortDirection.value = fixed.sortDirection;
    } catch (error) {
        lifecycle.finish(token, error);
    } finally {
        if (lifecycle.current(token)) {
            loading.value = false;
            lifecycle.finish(token);
        }
    }
}

/** 使用当前执行记录或历史快照分页，不重新执行分析；忽略过期响应。 */
async function loadResultPage(pageNo: number, nextPageSize = pageSize.value) {
    const queryId = result.value.queryId;
    if ((!queryId && !snapshotResultId.value) || !hasExecuted.value || busy.value || saving.value) return;
    const requestedMetricCode = sortMetricCode.value;
    const requestedDirection = sortDirection.value;
    const version = ++resultRequestVersion;
    loading.value = true;
    try {
        const response = queryId
            ? await queryScreeningResultPage(queryId, pageNo, nextPageSize, requestedMetricCode || '', requestedDirection || '')
            : (await getScreeningResultSnapshot(snapshotResultId.value!, pageNo, nextPageSize)).result;
        if (version !== resultRequestVersion || busy.value) return;
        result.value = { ...response, execution: result.value.execution };
        appliedSortMetricCode = requestedMetricCode;
        appliedSortDirection = requestedDirection;
        pageSize.value = nextPageSize;
    } catch (error: any) {
        if (version === resultRequestVersion) {
            sortMetricCode.value = appliedSortMetricCode;
            sortDirection.value = appliedSortDirection;
            if (error?.code === 41001) {
                failure.value = '执行记录已过期或不存在，当前保留已加载结果，请重新执行';
            } else if (appliedSortMetricCode && appliedSortDirection) {
                resultTable.value?.sort(`expressionValues.${appliedSortMetricCode}`, appliedSortDirection === 'ASC' ? 'ascending' : 'descending');
            } else {
                resultTable.value?.clearSort();
            }
        }
    } finally {
        if (version === resultRequestVersion) loading.value = false;
    }
}

/** 同步表头排序状态，并通过原有分页请求更新结果。 */
function handleSortChange({ prop, order }: { prop?: string; order?: 'ascending' | 'descending' | null }) {
    const metricCode = prop?.startsWith('expressionValues.') ? prop.slice('expressionValues.'.length) : undefined;

    if (!metricCode || busy.value || saving.value || !result.value.queryId) return;

    const nextMetricCode = order ? metricCode : undefined;
    const nextDirection = order === 'ascending' ? 'ASC' : order === 'descending' ? 'DESC' : undefined;
    // 初始表头和失败恢复也会触发 sort-change；相同状态无需再次请求。
    if (nextMetricCode === sortMetricCode.value && nextDirection === sortDirection.value) return;
    sortMetricCode.value = nextMetricCode;
    sortDirection.value = nextDirection;

    // 在同一 queryId 的完整缓存上排序，回到第一页，不重新取数或筛选。
    return loadResultPage(1);
}

function displayMetricValue(value: unknown, unit?: string, detail?: any) {
    return formatMetricValue(value, unit, detail);
}

/** 保存当前执行记录及视图状态；已有快照时沿用原有处理方式。 */
async function saveResultSnapshot() {
    if (!hasExecuted.value || busy.value || loading.value || saving.value) return;
    const queryId = result.value.queryId;
    if (!queryId) {
        if (snapshotResultId.value) ElMessage.success(`已保存快照 ${snapshotResultId.value}`);
        return;
    }
    const token = lifecycle.identity();
    const view = {
        pageSize: pageSize.value,
        sortMetricCode: appliedSortMetricCode || '',
        sortDirection: (appliedSortDirection as SortDirection) || '',
    };
    saving.value = true;
    try {
        const snapshot = await saveScreeningResult({ queryId, viewState: view });
        if (lifecycle.current(token)) {
            savedAt.value = snapshot.savedAt;
            ElMessage.success(`已保存结果 ${snapshot.resultId}`);
        }
    } finally {
        saving.value = false;
    }
}

/** 保存或复用结果快照，将选中标的及来源信息传递给对比页。 */
async function goCompare() {
    if (!hasExecuted.value || !committed.value || busy.value || loading.value || saving.value || !selectedTargetCodes.value.length) return;
    const id = result.value.queryId;
    const token = lifecycle.identity();
    const type = committed.value.request.targetType;
    const codes = [...selectedTargetCodes.value];
    const view = {
        pageSize: pageSize.value,
        sortMetricCode: appliedSortMetricCode || '',
        sortDirection: (appliedSortDirection as SortDirection) || '',
    };
    saving.value = true;
    try {
        const snapshot = id ? await saveScreeningResult({ queryId: id, viewState: view }) : { resultId: snapshotResultId.value };
        if (!lifecycle.current(token) || !snapshot.resultId) return;
        router.push({
            path: '/appConfig/comparing',
            query: {
                sourceType: 'FILTER_RESULT',
                sourceId: snapshot.resultId,
                selectedTargetCodes: codes.join(','),
                targetType: type,
            },
        });
    } finally {
        saving.value = false;
    }
}

/** 将已保存请求恢复为页面配置，沿用原有数据复制及控件恢复逻辑。 */
function hydrate(params: ScreeningQueryRequest) {
    targetType.value = params.targetType;
    asOfTime.value = params.asOfTime;
    timePicker.value?.restore(params.asOfTime);
    scope.value = copyAnalysis(params.targetScope);
    groupOperator.value = params.groupOperator;
    conditionGroups.value = params.conditionGroups.map((group) => ({ id: crypto.randomUUID(), conditions: copyAnalysis(group.conditions) }));
    metricCatalog.value = copyAnalysis(committed.value?.displayMetadata.metrics || {});
    if (committed.value?.displayMetadata.scopeOptions) scopeOptions.value = copyAnalysis(committed.value.displayMetadata.scopeOptions);
    scopeDialogVisible.value = false;
    void loadScopeOptions().catch(() => { });
}

/** 加载并校验历史快照，恢复执行上下文、结果及配置；过期响应不提交。 */
async function loadSnapshot(id: string) {
    if (!id || saving.value) return;
    const token = lifecycle.begin();
    resultRequestVersion++;
    snapshotLoading.value = true;
    loading.value = true;
    try {
        let snapshot = await getScreeningResultSnapshot(id);
        if (snapshot.viewState?.pageSize && snapshot.viewState.pageSize !== snapshot.result.pageSize)
            snapshot = await getScreeningResultSnapshot(id, 1, snapshot.viewState.pageSize);
        if (!lifecycle.current(token)) return;
        if (
            !snapshot.request ||
            !snapshot.result ||
            !['STOCK', 'INDEX'].includes(snapshot.request.targetType) ||
            !Array.isArray(snapshot.request.conditionGroups) ||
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
        savedAt.value = snapshot.savedAt;
        hasExecuted.value = true;
        pageSize.value = snapshot.viewState?.pageSize || snapshot.result.pageSize || 20;
        sortMetricCode.value = snapshot.viewState ? snapshot.viewState.sortMetricCode || undefined : snapshot.request.sortMetricCode || undefined;
        sortDirection.value = snapshot.viewState ? snapshot.viewState.sortDirection || undefined : snapshot.request.sortDirection || undefined;
        appliedSortMetricCode = sortMetricCode.value;
        appliedSortDirection = sortDirection.value;
        selectedTargetCodes.value = [];
        hydrate(copyAnalysis(snapshot.request));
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

/** 仅在已执行结果变化时重新构建表头。 */
const resultHeaders = computed(() =>
    Object.fromEntries(
        resultMetricCodes.value.map((id) => [
            id,
            metricHeader(resultExpression(id), resultCatalog.value),
        ])
    )
);
</script>

<style scoped>
.scope-section {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    cursor: pointer;
    min-width: 0;
}

.scope-section > :first-child {
    min-width: 0;
    overflow-wrap: anywhere;
}

.configuration-footer {
    display: flex;
    justify-content: flex-end;
}
</style>
