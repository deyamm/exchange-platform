<template>
    <div class="screening-page layout-pd">
        <div class="page-heading">
            <div>
                <h2>条件筛选</h2>
                <p>按截至时间取得每个指标的最新有效值，再由服务端统一执行条件表达式。</p>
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
        <div class="screening-layout">
            <el-card class="configuration-card" shadow="never" :inert="snapshotLoading || undefined">
                <template #header>
                    <span>筛选配置</span>
                </template>
                <section class="configuration-section target-type-section">
                    <div class="section-title">标的类型</div>
                    <el-radio-group :disabled="snapshotLoading" v-model="targetType" @change="changeTargetType">
                        <el-radio-button label="STOCK">股票</el-radio-button>
                        <el-radio-button label="INDEX">指数</el-radio-button>
                    </el-radio-group>
                </section>
                <section class="configuration-section scope-time-section">
                    <div class="scope-field">
                        <div class="section-title">标的范围</div>
                        <div class="scope-section" @click="scopeDialogVisible = true">
                            <TargetScopeSummary :scope="scope" :options="scopeOptions" />
                            <el-button link type="primary">修改范围</el-button>
                        </div>
                    </div>
                    <div class="as-of-time-section">
                        <div class="section-title">截至时间</div>
                        <AsOfTimePicker ref="timePicker" :disabled="snapshotLoading" v-model="asOfTime" label="" />
                    </div>
                </section>
                <section class="configuration-section">
                    <div class="conditions-heading">
                        <div class="section-title">筛选条件</div>
                        <p class="section-hint">组内 AND 优先于 OR</p>
                        <el-select
                            v-model="groupOperator"
                            class="group-logic-select"
                            size="small"
                            aria-label="条件组之间的关系"
                        >
                            <el-option label="组间 AND" value="AND" />
                            <el-option label="组间 OR" value="OR" />
                        </el-select>
                    </div>
                    <div v-for="(group, groupIndex) in conditionGroups" :key="group.id" class="condition-group">
                        <div class="group-toolbar">
                            <span>条件组 {{ groupIndex + 1 }}</span>
                            <div class="group-actions">
                                <el-button size="small" @click="openMetricSelector(group.id)">添加指标</el-button>
                                <el-button
                                    v-if="conditionGroups.length > 1"
                                    link
                                    type="danger"
                                    aria-label="删除组"
                                    title="删除组"
                                    @click="removeGroup(groupIndex)"
                                >
                                    <svg
                                        width="16"
                                        height="16"
                                        viewBox="0 0 24 24"
                                        fill="none"
                                        stroke="currentColor"
                                        stroke-width="1.8"
                                        stroke-linecap="round"
                                        stroke-linejoin="round"
                                        aria-hidden="true"
                                    >
                                        <path d="M3 6h18M9 6V4h6v2M5 6l1 14h12l1-14M10 10v6M14 10v6" />
                                    </svg>
                                </el-button>
                            </div>
                        </div>
                        <div v-if="!group.conditions.length" class="empty-group">请添加指标条件</div>
                        <div
                            v-for="(condition, conditionIndex) in group.conditions"
                            :key="condition.id"
                            class="condition-row"
                        >
                            <div class="condition-heading">
                                <div class="metric-name">
                                    <span>{{ metricInfo(condition.metricCode)?.metricName || condition.metricCode }}</span>
                                    <small>{{ condition.metricCode }}</small>
                                </div>
                            </div>
                            <div class="condition-inputs">
                                <el-select
                                    v-model="condition.operator"
                                    class="operator-select"
                                    @change="resetConditionValue(condition)"
                                >
                                    <el-option
                                        v-for="operator in operatorOptions"
                                        :key="operator.value"
                                        :label="operator.label"
                                        :value="operator.value"
                                    />
                                </el-select>
                                <el-input
                                    v-model="condition.value"
                                    class="value-input"
                                    :disabled="isNullOperator(condition.operator)"
                                    :placeholder="isNullOperator(condition.operator) ? '无需填写' : valuePlaceholder(condition.operator)"
                                >
                                    <template v-if="metricInfo(condition.metricCode)?.unit" #suffix>
                                        {{ metricInfo(condition.metricCode)?.unit }}
                                    </template>
                                </el-input>
                                <el-button
                                    link
                                    type="danger"
                                    class="remove-condition-button"
                                    aria-label="删除指标"
                                    title="删除指标"
                                    @click="removeCondition(groupIndex, conditionIndex)"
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
                            <div v-if="conditionIndex < group.conditions.length - 1" class="condition-logic">
                                <el-select
                                    v-model="condition.nextOperator"
                                    class="logic-select"
                                    size="small"
                                    aria-label="与下一个指标条件的关系"
                                >
                                    <el-option label="AND" value="AND" />
                                    <el-option label="OR" value="OR" />
                                </el-select>
                            </div>
                        </div>
                    </div>
                    <div class="condition-actions">
                        <el-button @click="addGroup">添加条件组</el-button>
                    </div>
                </section>
                <div class="configuration-footer">
                    <el-button type="primary" :loading="loading" @click="executeScreening">执行筛选</el-button>
                </div>
            </el-card>
            <el-card class="result-card" shadow="never">
                <template #header>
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
                            >保存结果</el-button>
                            <el-button
                                type="primary"
                                :disabled="!hasExecuted || loading || busy || saving || !selectedTargetCodes.length"
                                @click="goCompare"
                            >进入对比</el-button>
                        </span>
                    </div>
                </template>
                <el-alert v-if="!hasExecuted" title="设置范围与条件后执行筛选" type="info" :closable="false" show-icon />
                <el-table
                    v-else
                    :key="committed?.executionId || snapshotResultId"
                    ref="resultTable"
                    v-loading="loading"
                    :data="result.rows"
                    :default-sort="defaultSort"
                    row-key="targetCode"
                    border
                    stripe
                    class="result-table"
                    @sort-change="handleSortChange"
                    @selection-change="selectedTargetCodes = $event.map((row: any) => row.targetCode)"
                >
                    <el-table-column type="selection" :reserve-selection="true" width="48" />
                    <el-table-column prop="targetCode" label="代码" min-width="120" />
                    <el-table-column prop="targetName" label="名称" min-width="130" />
                    <el-table-column
                        v-for="metricCode in resultMetricCodes"
                        :key="metricCode"
                        :prop="`metricValues.${metricCode}`"
                        :label="metricColumnLabel(metricCode)"
                        min-width="130"
                        :sortable="result.queryId ? 'custom' : false"
                    >
                        <template #default="{ row }">
                            {{ displayMetricValue(row.metricValues[metricCode], resultCatalog[metricCode]?.unit) }}
                        </template>
                    </el-table-column>
                </el-table>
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
            @confirm="addMetrics"
            @cancel="metricDialogVisible = false"
        />
    </div>
</template>

<script setup lang="ts" name="pagesFiltering">
import AnalysisExecutionControls from '/@/components/common/AnalysisExecutionControls.vue';
import { analysisKey, copyAnalysis, useAnalysisExecution } from '../../../utils/useAnalysisExecution';
import { computed, onMounted, onDeactivated, onBeforeUnmount, ref } from 'vue';
import { router } from '/@/router';
import { ElMessage } from 'element-plus';
import type { TableInstance } from 'element-plus';
import AsOfTimePicker from '/@/components/common/AsOfTimePicker.vue';
import MetricSelector from '/@/components/common/MetricSelector.vue';
import TargetScopeSelector from '/@/components/common/TargetScopeSelector.vue';
import TargetScopeSummary from '/@/components/common/TargetScopeSummary.vue';
import type { SelectableMetric } from '/@/api/commonSelectorApi';
import {
    queryScreeningResult,
    queryScreeningResultPage,
    queryScreeningScopeOptions,
    saveScreeningResult, getScreeningResultSnapshot
} from '/@/api/screeningApi';
import {
    emptyTargetScope,
    type TargetScope,
    type TargetScopeOptions,
    type TargetType
} from '/@/types/targetScope';
import type {
    EditableCondition,
    EditableGroup,
    LogicOperator,
    MetricConditionGroup,
    MetricConditionOperator,
    ScreeningQueryRequest,
    ScreeningResult,
    SortDirection
} from '/@/types/screening';

const targetType = ref<TargetType>('STOCK');
let scopeOptionsRequest = 0;
const scope = ref<TargetScope>(emptyTargetScope(targetType.value));
const scopeOptions = ref<TargetScopeOptions>({
    board: [],
    watchGroup: [],
    indexType: [],
    publisher: []
});
const asOfTime = ref<string | null>(null);
const conditionGroups = ref<EditableGroup[]>([newGroup()]);
const groupOperator = ref<LogicOperator>('AND');
const metricCatalog = ref<Record<string, SelectableMetric>>({});
const result = ref<ScreeningResult>({ total: 0, rows: [] });
const resultTable = ref<TableInstance>();
const hasExecuted = ref(false);
const loading = ref(false);
const scopeDialogVisible = ref(false);
const metricDialogVisible = ref(false);
const metricDialogGroupId = ref<string>();
const sortMetricCode = ref<string>();
const sortDirection = ref<SortDirection>();
const defaultSort = computed(() => ({
    prop: sortMetricCode.value ? `metricValues.${sortMetricCode.value}` : undefined,
    order: sortDirection.value === 'ASC' ? 'ascending' : sortDirection.value === 'DESC' ? 'descending' : null
}));
const selectedTargetCodes = ref<string[]>([]);
const pageSize = ref(20);
const timePicker = ref<InstanceType<typeof AsOfTimePicker>>();
const lifecycle = useAnalysisExecution(() => toRequest(true));
const { committed, saving, failure, busy, isDraftModified: parametersModified } = lifecycle;
const isDraftModified = computed(() => parametersModified.value || !!committed.value && !!timePicker.value
    && timePicker.value.mode !== (committed.value.request.asOfTime ? 'SPECIFIED' : 'LATEST'));
const savedAt = ref<string>();
const snapshotLoading = ref(false);
const snapshotResultId = ref<string>();
const resultCatalog = computed(() => committed.value?.displayMetadata?.metrics || {});

let resultRequestVersion = 0;
let appliedSortMetricCode: string | undefined;
let appliedSortDirection: SortDirection | undefined;

const operatorOptions: Array<{ label: string; value: MetricConditionOperator }> = [
    { label: '= 等于', value: 'EQ' },
    { label: '≠ 不等于', value: 'NE' },
    { label: '> 大于', value: 'GT' },
    { label: '≥ 大于等于', value: 'GTE' },
    { label: '< 小于', value: 'LT' },
    { label: '≤ 小于等于', value: 'LTE' },
    { label: '属于', value: 'IN' },
    { label: '不属于', value: 'NOT_IN' },
    { label: '为空', value: 'IS_NULL' },
    { label: '不为空', value: 'IS_NOT_NULL' },
];

const resultMetricCodes = computed(() => [...new Set(committed.value?.request.conditionGroups.flatMap(group => group.conditions.map(item => item.metricCode)) || [])]);
const usedMetricCodes = computed(() => [
    ...new Set(
        conditionGroups.value.flatMap((group) =>
            group.conditions.map((condition) => condition.metricCode)
        )
    )
]);

onMounted(loadScopeOptions);

function newGroup(): EditableGroup {

    return { id: crypto.randomUUID(), conditions: [] };
}

async function loadScopeOptions() {

    const type = targetType.value;
    const request = ++scopeOptionsRequest;
    const options = await queryScreeningScopeOptions(type);
    if (request === scopeOptionsRequest && type === targetType.value) scopeOptions.value = options;
}

async function changeTargetType() {

    // Type changes reset only the next request draft.
    scope.value = emptyTargetScope(targetType.value);
    scopeOptions.value = {
        board: [],
        watchGroup: [],
        indexType: [],
        publisher: []
    };
    conditionGroups.value = [newGroup()];
    metricDialogVisible.value = false;
    metricDialogGroupId.value = undefined;
    metricCatalog.value = {};
    await loadScopeOptions().catch(() => { });
}

function confirmScope(nextScope: TargetScope) {

    scope.value = nextScope;
    scopeDialogVisible.value = false;
}

function addGroup() {

    conditionGroups.value.push(newGroup());
}

function removeGroup(index: number) {

    if (conditionGroups.value[index].id === metricDialogGroupId.value) {

        metricDialogVisible.value = false;
        metricDialogGroupId.value = undefined;
    }
    conditionGroups.value.splice(index, 1);
}

function removeCondition(groupIndex: number, conditionIndex: number) {

    conditionGroups.value[groupIndex].conditions.splice(conditionIndex, 1);
}

function openMetricSelector(groupId: string) {

    metricDialogGroupId.value = groupId;
    metricDialogVisible.value = true;
}

function addMetrics(selectedCodes: string[], selectedMetrics: SelectableMetric[]) {

    metricDialogVisible.value = false;
    const targetGroup = conditionGroups.value.find((group) => group.id === metricDialogGroupId.value);
    metricDialogGroupId.value = undefined;
    if (!targetGroup || !selectedCodes.length) return;

    // 确认值仅代表本次添加；元数据由选择器跨页缓存，不再重查第一页。
    const selected = new Map(selectedMetrics.map((metric) => [metric.metricCode, metric]));
    if (selectedCodes.some((code) => !selected.has(code))) {

        ElMessage.warning('所选指标信息不完整，请重新选择');
        return;
    }
    selectedCodes.forEach((code) => {

        metricCatalog.value[code] = selected.get(code)!;
        targetGroup.conditions.push({
            id: crypto.randomUUID(),
            metricCode: code,
            operator: 'LT',
            value: '',
            nextOperator: 'AND'
        });
    });

}

function metricInfo(metricCode: string) {

    return metricCatalog.value[metricCode];
}

function metricColumnLabel(metricCode: string) {

    const metric = resultCatalog.value[metricCode];
    const sortLabel =
        sortMetricCode.value === metricCode && sortDirection.value
            ? ` (${sortDirection.value})`
            : '';

    return `${metric?.metricName || `${metricCode}（未记录）`}${metric?.unit ? ` (${metric.unit})` : ''}${sortLabel}`;
}

function isNullOperator(operator: MetricConditionOperator) {

    return operator === 'IS_NULL' || operator === 'IS_NOT_NULL';
}

function valuePlaceholder(operator: MetricConditionOperator) {

    return operator === 'IN' || operator === 'NOT_IN'
        ? '多个值用逗号分隔'
        : '输入比较值';
}

function resetConditionValue(condition: EditableCondition) {

    condition.value = '';
}

function toComparableValue(value: string): string | number {

    const trimmed = value.trim();
    return trimmed !== '' && Number.isFinite(Number(trimmed))
        ? Number(trimmed)
        : trimmed;
}

function toRequest(quiet = false): ScreeningQueryRequest | undefined {

    if (!conditionGroups.value.length || !conditionGroups.value.every((group) => group.conditions.length)) {

        if (!quiet) ElMessage.warning('每个条件组至少需要一个指标条件');
        return undefined;
    }

    try {

        const groups: MetricConditionGroup[] = conditionGroups.value.map((group) => ({
            conditions: group.conditions.map((condition, index) => {

                let value: unknown;

                if (condition.restoredOperand && condition.value === condition.restoredOperand.text
                    && condition.operator === condition.restoredOperand.operator && !isNullOperator(condition.operator)) {

                    value = copyAnalysis(condition.restoredOperand.value);
                } else if (
                    condition.operator === 'IN' ||
                    condition.operator === 'NOT_IN'
                ) {

                    value = condition.value
                        .split(',')
                        .map((item) => item.trim())
                        .filter(Boolean)
                        .map(toComparableValue);

                    if (!(value as unknown[]).length)
                        throw new Error(`${condition.operator} 至少需要一个比较值`);
                } else if (!isNullOperator(condition.operator)) {

                    if (!condition.value.trim())
                        throw new Error('请填写比较值');

                    value = toComparableValue(condition.value);
                }

                return {
                    metricCode: condition.metricCode,
                    operator: condition.operator,
                    ...(index < group.conditions.length - 1 ? { nextOperator: condition.nextOperator } : {}),
                    ...(value !== undefined ? { value } : {})
                };
            })
        }));

        return {
            targetType: targetType.value,
            targetScope: scope.value,
            asOfTime: asOfTime.value,
            conditionGroups: groups,
            groupOperator: groupOperator.value,

        };
    } catch (error) {

        if (!quiet) ElMessage.warning(error instanceof Error ? error.message : '筛选条件不完整');
        return undefined;
    }
}

async function executeScreening() {

    if (snapshotLoading.value) return;

    if (timePicker.value && !timePicker.value.validate()) return;
    const candidate = toRequest();
    if (!candidate) return;
    const fixed = copyAnalysis(candidate);
    const frozenCatalog = copyAnalysis(metricCatalog.value);
    const token = lifecycle.begin();
    resultRequestVersion++;
    loading.value = true;
    try {

        const response = await queryScreeningResult(fixed, 1, pageSize.value);
        if (!lifecycle.current(token)) return;
        lifecycle.commit(token, response.execution || {
            schemaVersion: 1, executionId: response.queryId, request: fixed,
            displayMetadata: { metrics: frozenCatalog }, trust: 'LEGACY_UNVERIFIED'
        });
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

async function loadResultPage(pageNo: number, nextPageSize = pageSize.value) {

    const queryId = result.value.queryId;
    if ((!queryId && !snapshotResultId.value) || !hasExecuted.value || busy.value || saving.value) return;
    const requestedMetricCode = sortMetricCode.value;
    const requestedDirection = sortDirection.value;
    const version = ++resultRequestVersion;
    loading.value = true;
    try {

        const response = queryId ? await queryScreeningResultPage(queryId, pageNo, nextPageSize,
            requestedMetricCode || '', requestedDirection || '') : (await getScreeningResultSnapshot(snapshotResultId.value!, pageNo, nextPageSize)).result;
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

                resultTable.value?.sort(`metricValues.${appliedSortMetricCode}`,
                    appliedSortDirection === 'ASC' ? 'ascending' : 'descending');
            } else {

                resultTable.value?.clearSort();
            }
        }
    } finally {

        if (version === resultRequestVersion) loading.value = false;
    }
}

function handleSortChange({
    prop,
    order
}: {
    prop?: string;
    order?: 'ascending' | 'descending' | null
}) {

    const metricCode = prop?.startsWith('metricValues.')
        ? prop.slice('metricValues.'.length)
        : undefined;

    if (!metricCode || busy.value || saving.value || !result.value.queryId) return;

    const nextMetricCode = order ? metricCode : undefined;
    const nextDirection =
        order === 'ascending'
            ? 'ASC'
            : order === 'descending'
                ? 'DESC'
                : undefined;
    // 初始表头和失败恢复也会触发 sort-change；相同状态无需再次请求。
    if (nextMetricCode === sortMetricCode.value && nextDirection === sortDirection.value) return;
    sortMetricCode.value = nextMetricCode;
    sortDirection.value = nextDirection;

    // 在同一 queryId 的完整缓存上排序，回到第一页，不重新取数或筛选。
    return loadResultPage(1);
}

function displayMetricValue(value: unknown, unit?: string) {

    if (value === null || value === undefined || value === '') return '-';
    return `${value}${unit ? ` ${unit}` : ''}`;
}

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
        sortDirection: appliedSortDirection as SortDirection || '' 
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

async function goCompare() {

    if (!hasExecuted.value || !committed.value || busy.value || loading.value || saving.value || !selectedTargetCodes.value.length) return;
    const id = result.value.queryId;
    const token = lifecycle.identity();
    const type = committed.value.request.targetType;
    const codes = [...selectedTargetCodes.value];
    const view = { 
        pageSize: pageSize.value, 
        sortMetricCode: appliedSortMetricCode || '', 
        sortDirection: appliedSortDirection as SortDirection || '' };
    saving.value = true;
    try {

        const snapshot = id ? await saveScreeningResult({ queryId: id, viewState: view }) : { resultId: snapshotResultId.value };
        if (!lifecycle.current(token) || !snapshot.resultId) return;
        router.push({
            path: '/appConfig/comparing', query: {
                sourceType: 'FILTER_RESULT', sourceId: snapshot.resultId,
                selectedTargetCodes: codes.join(','), targetType: type
            }
        });
    } finally {

        saving.value = false;
    }
}

function hydrate(params: ScreeningQueryRequest) {

    targetType.value = params.targetType;
    asOfTime.value = params.asOfTime;
    timePicker.value?.restore(params.asOfTime);
    scope.value = copyAnalysis(params.targetScope);
    groupOperator.value = params.groupOperator;
    conditionGroups.value = params.conditionGroups.map(group => ({
        id: crypto.randomUUID(), conditions: group.conditions.map(item => ({
            ...copyAnalysis(item), id: crypto.randomUUID(), nextOperator: item.nextOperator || 'AND',
            value: Array.isArray(item.value) ? item.value.join(',') : item.value == null ? '' : String(item.value),
            ...(item.value !== undefined ? { restoredOperand: { text: Array.isArray(item.value) ? item.value.join(',') : String(item.value ?? ''), operator: item.operator, value: copyAnalysis(item.value) } } : {})
        }))
    }));
    metricCatalog.value = copyAnalysis(committed.value?.displayMetadata.metrics || {});
    if (committed.value?.displayMetadata.scopeOptions) scopeOptions.value = copyAnalysis(committed.value.displayMetadata.scopeOptions);
    metricDialogVisible.value = false;
    metricDialogGroupId.value = undefined;
    scopeDialogVisible.value = false;
    void loadScopeOptions().catch(() => { });
}
async function loadSnapshot(id: string) {

    if (!id || saving.value) return;
    const token = lifecycle.begin();
    resultRequestVersion++;
    metricDialogVisible.value = false;
    snapshotLoading.value = true;
    loading.value = true;
    try {

        let snapshot = await getScreeningResultSnapshot(id);
        if (snapshot.viewState?.pageSize && snapshot.viewState.pageSize !== snapshot.result.pageSize) snapshot = await getScreeningResultSnapshot(id, 1, snapshot.viewState.pageSize);
        if (!lifecycle.current(token)) return;
        if (!snapshot.request || !snapshot.result || !['STOCK', 'INDEX'].includes(snapshot.request.targetType)
            || !Array.isArray(snapshot.request.conditionGroups) || !Array.isArray(snapshot.result.rows)) throw new Error('快照内容不完整');
        if (snapshot.execution && analysisKey(snapshot.execution.request) !== analysisKey(snapshot.request)) throw new Error('快照参数不一致');
        const context = snapshot.execution || {
            schemaVersion: 1, request: snapshot.request,
            executedAt: snapshot.executedAt, displayMetadata: { metrics: {} }, trust: 'LEGACY_UNVERIFIED'
        };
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
.result-pagination {
    margin-top: 16px;
    justify-content: flex-end;
}

.screening-page {
    min-width: 0;
}

.page-heading,
.result-header,
.conditions-heading,
.group-toolbar,
.group-actions,
.condition-actions {
    display: flex;
    align-items: center;
}

.page-heading {
    justify-content: space-between;
    gap: 16px;
    margin-bottom: 18px;
}

.page-heading > div:first-child {
    min-width: 0;
}

.page-heading h2 {
    margin: 0 0 6px;
    font-size: 20px;
}

.page-heading p,
.section-hint,
.result-note {
    margin: 0;
    color: var(--el-text-color-secondary);
    font-size: 13px;
}

/* 页面主体：左侧筛选配置保持紧凑，右侧结果区域占据主要空间 */
.screening-layout {
    display: grid;
    grid-template-columns: minmax(320px, 360px) minmax(0, 1fr);
    gap: 20px;
    align-items: start;
}

.configuration-card,
.result-card {
    min-width: 0;
    border: 1px solid var(--el-border-color);
    border-radius: 8px;
    overflow: hidden;
}

.configuration-card :deep(.el-card__header),
.result-card :deep(.el-card__header) {
    padding: 14px 16px;
    border-bottom: 1px solid var(--el-border-color-lighter);
    background: var(--el-fill-color-lighter);
}

.configuration-card :deep(.el-card__body),
.result-card :deep(.el-card__body) {
    padding: 16px;
}

/* 左侧各配置区域独立成块，增强组件之间的边界和留白 */
.configuration-section {
    margin-bottom: 12px;
    padding: 14px;
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 6px;
    background: var(--el-bg-color);
}

.configuration-section:last-of-type {
    margin-bottom: 0;
}

.target-type-section {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
    flex-wrap: wrap;
}

.target-type-section .section-title {
    margin: 0;
    flex-shrink: 0;
}

.scope-time-section {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    align-items: start;
    gap: 10px;
}

.scope-field {
    min-width: 0;
}

.scope-time-section .scope-section {
    min-width: 0;
    min-height: var(--el-component-size, 32px);
    flex-wrap: nowrap;
    gap: 4px;
}

.scope-time-section .scope-section :deep(.el-button) {
    flex-shrink: 0;
}

.scope-time-section .scope-section > :first-child {
    min-width: 0;
    overflow-wrap: anywhere;
}

.as-of-time-section {
    min-width: 0;
}

.scope-field .section-title,
.as-of-time-section .section-title {
    margin-bottom: 8px;
}

.as-of-time-section :deep(.el-date-editor),
.as-of-time-section :deep(.el-input) {
    width: 100%;
    min-width: 0;
}

.scope-section {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 12px;
    cursor: pointer;
    transition: border-color 0.2s ease, background-color 0.2s ease;
}

.scope-section:hover {
    border-color: var(--el-color-primary-light-5);
    background: var(--el-color-primary-light-9);
}

.section-title {
    margin-bottom: 12px;
    font-weight: 600;
}

.conditions-heading,
.group-toolbar,
.result-header {
    justify-content: space-between;
}

.conditions-heading {
    gap: 6px;
}

.conditions-heading .section-hint {
    flex: 1;
    min-width: 0;
    font-size: 12px;
}

.group-logic-select {
    width: 88px;
    flex-shrink: 0;
}

.conditions-heading .section-title {
    margin: 0;
}

.condition-group {
    margin-top: 12px;
    padding: 12px;
    border: 1px solid var(--el-border-color);
    border-radius: 6px;
    background: var(--el-fill-color-extra-light);
}

.group-toolbar {
    margin-bottom: 10px;
    font-size: 13px;
    font-weight: 600;
}

.group-actions {
    gap: 6px;
}

.logic-select {
    width: 72px;
    flex-shrink: 0;
}

.condition-row {
    padding: 10px 0;
    border-top: 1px dashed var(--el-border-color-lighter);
}

.condition-row:first-of-type {
    border-top: 0;
}

.condition-heading,
.condition-inputs {
    display: flex;
    align-items: center;
    gap: 6px;
}

.condition-heading {
    justify-content: space-between;
    margin-bottom: 8px;
}

.metric-name {
    display: flex;
    flex: 1;
    flex-direction: row;
    align-items: baseline;
    gap: 6px;
    min-width: 0;
    overflow-wrap: anywhere;
}

.metric-name small {
    color: var(--el-text-color-secondary);
}

.condition-logic {
    display: flex;
    justify-content: flex-end;
    margin-top: 6px;
}

.remove-condition-button {
    flex-shrink: 0;
    margin-left: 0;
    padding: 4px;
}

.operator-select {
    width: 96px;
    flex-shrink: 0;
}

.value-input {
    flex: 1;
    min-width: 0;
}

.empty-group {
    padding: 6px 0;
    color: var(--el-text-color-secondary);
    font-size: 13px;
}

.condition-actions {
    justify-content: flex-end;
    gap: 8px;
    margin-top: 14px;
    flex-wrap: wrap;
}

.configuration-footer {
    margin-top: 16px;
    padding-top: 16px;
    border-top: 1px solid var(--el-border-color-lighter);
    text-align: right;
}

.result-header {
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

.result-table {
    width: 100%;
    margin-top: 14px;
}

.result-note {
    margin-top: 10px;
}

@media (max-width: 1024px) {
    .screening-layout {
        grid-template-columns: 1fr;
    }
}

@media (max-width: 640px) {
    .page-heading {
        gap: 12px;
    }

    .screening-layout {
        grid-template-columns: minmax(0, 1fr);
        gap: 14px;
    }

    .configuration-card :deep(.el-card__body),
    .result-card :deep(.el-card__body) {
        padding: 12px;
    }

    .configuration-section {
        padding: 12px;
    }
}
</style>