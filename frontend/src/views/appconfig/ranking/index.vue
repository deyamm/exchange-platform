<template>
    <div class="analysis-page layout-pd">
        <AnalysisWorkspace config-title="排行配置" :disabled="snapshotLoading">
            <!-- 页面标题及执行记录入口 -->
            <template #header>
                <div class="page-heading">
                    <div>
                        <h2>指标排行</h2>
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
            </template>
            <!-- 基础配置：沿用原有标的、范围及时间控件 -->
            <template #basic>
                <section class="config-section type-section">
                    <div class="section-title">标的类型</div>
                    <el-radio-group class="target-type-options" :disabled="snapshotLoading" v-model="targetType" @change="resetPage">
                        <el-radio-button label="STOCK"><span class="target-type-text">股票</span></el-radio-button>
                        <el-radio-button label="INDEX"><span class="target-type-text">指数</span></el-radio-button>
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
                        <div class="section-title">数据时间</div>
                        <AsOfTimePicker ref="timePicker" :disabled="snapshotLoading" v-model="asOfTime" label="" />
                    </div>
                </section>
                <section class="config-section topn">
                    <span class="section-title">Top</span>
                    <el-select v-model="topN" size="small">
                        <el-option v-for="n in [10, 20, 50, 100, 200]" :key="n" :label="String(n)" :value="n" />
                    </el-select>
                </section>
            </template>
            <!-- 业务配置区：仅调整展示结构，不改变配置数据 -->
            <template #configuration>
                <el-tabs v-model="configTab" class="ranking-tabs">
                    <el-tab-pane :label="`排行规则 (${rules.length})`" name="rules">
                        <section class="config-section rules-section">
                            <div class="rules-list">
                                <div v-if="rules.length" class="rule-row column-head"><span>优先级</span><div class="metric-column-head"><div class="metric-head-fields"><span>指标名称</span><span>周期 / 口径</span><span>计算方式</span></div><span>排序方向</span><span>操作</span></div></div>
                                <div v-if="!rules.length" class="empty-hint">请添加至少一个数值指标</div>
                                <div
                                    v-for="(rule, index) in rules"
                                    :key="rule.expression.id"
                                    class="rule-row aw-list-row"
                                    draggable="true"
                                    @dragstart="dragIndex = index"
                                    @dragover.prevent
                                    @drop="dropRule(index)"
                                >
                                    <span class="priority"><span class="drag">⠿</span> {{ index + 1 }}</span>
                                    <div class="metric-name">
                                        <MetricExpressionEditor
                                            mode="summary"
                                            v-model="rule.expression"
                                            :target-type="targetType"
                                        >
                                            <template #row-fields>
                                    <el-select v-model="rule.sortDirection" size="small" class="direction">
                                        <el-option label="从高到低" value="DESC" />
                                        <el-option label="从低到高" value="ASC" />
                                    </el-select>
                                            </template>
                                            <template #row-actions>
                                                <el-button link type="danger" @click="removeRule(rule.expression.id)">删除</el-button>
                                            </template>
                                        </MetricExpressionEditor>
                                    </div>
                                </div>
                            </div>
                            <el-button class="add-rule" @click="metricDialogVisible = true">+ 添加排行指标</el-button>
                        </section>
                    </el-tab-pane>
                    <el-tab-pane
                        :label="`筛选条件 (${filterGroups.reduce((n,g) => n+g.conditions.length,0)})`"
                        name="filters"
                    >
                        <MetricConditionGroups
                            v-model="filterGroups"
                            v-model:group-operator="groupOperator"
                            :target-type="targetType"
                            optional
                            single-group
                            @metrics="rememberMetrics"
                        />
                    </el-tab-pane>
                </el-tabs>
            </template>
            <!-- 收起配置时显示的摘要 -->
            <template #summary>{{ rules.length }} 个排序键 · {{ filterGroups.reduce((n, g) => n + g.conditions.length, 0) }} 项筛选条件 · Top {{ topN }}</template>
            <!-- 执行操作：沿用原有事件及加载状态 -->
            <template #actions>
                <div class="actions">
                    <el-button type="primary" :loading="loading" @click="execute">生成排行</el-button>
                </div>
            </template>
            <!-- 结果标题及原有保存、联动操作 -->
            <template #result-header>
                <div class="result-header">
                    <span>
                        排行结果
                        <em v-if="executed">共 {{ result.total }} 个标的</em>
                    </span>
                    <span>
                        <el-button :disabled="!executed || loading || busy || saving" :loading="saving" @click="save">
                            保存结果
                        </el-button>
                        <el-button
                            type="primary"
                            :disabled="!executed || loading || busy || saving || !selectedCodes.length"
                            @click="goCompare"
                        >
                            进入对比
                        </el-button>
                    </span>
                </div>
            </template>
            <!-- 结果展示：沿用原有数据、格式化及事件绑定 -->
            <template #result>
                <div class="result-content">
                    <el-empty v-if="!executed" :image-size="76" description="设置范围和排行指标后生成结果" />
                    <el-table
                        v-else
                        :key="committed?.executionId || snapshotResultId"
                        v-loading="loading"
                        :data="result.rows"
                        row-key="targetCode"
                        stripe
                        class="result-table"
                        @selection-change="selectedCodes = $event.map((row: any) => row.targetCode)"
                    >
                        <el-table-column
                            type="selection"
                            :reserve-selection="true"
                            width="48"
                            fixed="left"
                            align="center"
                            header-align="center"
                        />
                        <el-table-column
                            prop="rank"
                            label="排名"
                            width="72"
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
                            v-for="(rule, ruleIndex) in resultRules"
                            :key="rule.expression.id"
                            min-width="160"
                            align="center"
                            header-align="center"
                        >
                            <template #header>
                                <el-tooltip
                                    :content="resultHeaders[rule.expression.id].tooltip"
                                    placement="top"
                                    :show-after="300"
                                >
                                    <div class="analysis-metric-header">
                                        <div class="analysis-metric-title">
                                            {{ resultHeaders[rule.expression.id].title }}
                                            <span class="analysis-sort-arrow">{{ rule.sortDirection === 'DESC' ? '↓' : '↑' }}</span>
                                        </div>
                                        <small v-if="resultHeaders[rule.expression.id].subtitle">{{ resultHeaders[rule.expression.id].subtitle }}</small>
                                        <small v-if="resultRules.length > 1">第{{ ruleIndex + 1 }}排序</small>
                                    </div>
                                </el-tooltip>
                            </template>
                            <template #default="{ row }">
                                {{
                                    display(
                                        row.expressionValues[rule.expression.id],
                                        committed?.displayMetadata?.metadata?.expressions?.[rule.expression.id]?.outputUnit || row.analysis?.expressionValues?.[rule.expression.id]?.outputUnit,
                                        committed?.displayMetadata?.metadata?.expressions?.[rule.expression.id] || row.analysis?.expressionValues?.[rule.expression.id]
                                    )
                                }}
                                <small class="data-time">
                                    {{
                                    row.analysis?.expressionValues?.[rule.expression.id]?.actualDataTime ||
                                    row.analysis?.expressionValues?.[rule.expression.id]?.periodKey
                                    }}{{ row.analysis?.expressionValues?.[rule.expression.id]?.partial ? '（本期未完成）' : '' }}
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
                </div>
            </template>
            <!-- 分页：继续使用原有结果查询逻辑 -->
            <template #result-footer>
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
        <MetricSelector
            :key="targetType"
            :open="metricDialogVisible && !snapshotLoading"
            :target-type="targetType"
            selection-mode="MULTIPLE"
            :allowed-value-types="['INTEGER', 'DECIMAL', 'NUMBER', 'NUMERIC', 'FLOAT', 'DOUBLE']"
            :selected-metric-codes="rules.map((r) => r.expression.metricCode)"
            @confirm="selectMetrics"
            @cancel="metricDialogVisible = false"
        />
    </div>
</template>

<script setup lang="ts">
import MetricExpressionEditor from '/@/components/common/MetricExpressionEditor.vue';
import MetricConditionGroups from '/@/components/common/MetricConditionGroups.vue';
import { formatMetricValue } from '/@/types/metricUnits';
import { rawExpression, periodLabels, reportLabels, type MetricExpression, type TemporalCondition } from '/@/types/metricAnalysis';
import AnalysisWorkspace from '/@/components/common/AnalysisWorkspace.vue';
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
    index: [],
    watchGroup: [],
    indexType: [],
    publisher: [],
});
const asOfTime = ref<string | null>(null);
const rules = ref<RankingRule[]>([]);
const metricCatalog = ref<Record<string, SelectableMetric>>({});
const topN = ref(50);
const result = ref<RankingResult>({
    total: 0,
    rows: [],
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
const isDraftModified = computed(
    () =>
        parametersModified.value ||
        (!!committed.value && !!timePicker.value && timePicker.value.mode !== (committed.value.request.asOfTime ? 'SPECIFIED' : 'LATEST'))
);
const savedAt = ref<string>();
const snapshotLoading = ref(false);
const snapshotResultId = ref<string>();
const filterGroups = ref<{ conditions: TemporalCondition[] }[]>([]);
const groupOperator = ref<'AND' | 'OR'>('AND');
const resultRules = computed(() => committed.value?.request.rankingRules || []);
const resultCatalog = computed(() => committed.value?.displayMetadata?.metrics || {});

let resultRequestVersion = 0;

onMounted(loadOptions);

/** 加载范围选项，仅接受当前标的类型对应的最新请求结果。 */
async function loadOptions() {
    const type = targetType.value;
    const request = ++optionsRequest;
    const options = await queryScreeningScopeOptions(type);
    if (request === optionsRequest && type === targetType.value) scopeOptions.value = options;
}

/** 清理原标的类型关联的配置和选择状态，重新获取范围选项。 */
async function resetPage() {
    scope.value = emptyTargetScope(targetType.value);
    rules.value = [];
    filterGroups.value = [];
    metricCatalog.value = {};
    metricDialogVisible.value = false;
    scopeDialogVisible.value = false;
    await loadOptions().catch(() => { });
}

/** 接收范围选择器确认结果，并关闭选择器。 */
function confirmScope(value: TargetScope) {
    scope.value = value;
    scopeDialogVisible.value = false;
}

/** 保留已选指标的多个排序表达式，只为新指标补充默认原值键。 */
function selectMetrics(codes: string[], metrics: SelectableMetric[]) {
    metricDialogVisible.value = false;
    const kept = rules.value.filter((rule) => codes.includes(rule.expression.metricCode));
    const existing = new Set(kept.map((rule) => rule.expression.metricCode));
    rules.value = [
        ...kept,
        ...codes
            .filter((code) => !existing.has(code))
            .map((code) => ({
                expression: rawExpression(code),
                sortDirection: 'DESC' as const,
                priority: kept.length,
            })),
    ];
    metrics.forEach((metric) => {
        metricCatalog.value[metric.metricCode] = metric;
    });
}

/** 按指标编码维护元数据索引，供结果标签及证据展示使用。 */
function rememberMetrics(metrics: SelectableMetric[]) {
    metrics.forEach((metric) => {
        metricCatalog.value[metric.metricCode] = metric;
    });
}

/** 按表达式 ID 删除排序键，不按指标编码删除。 */
function removeRule(code: string) {
    rules.value = rules.value.filter((rule) => rule.expression.id !== code);
}

/** 移动排序键并重新计算优先级；列表顺序决定多键排序顺序。 */
function dropRule(index: number) {
    if (dragIndex.value < 0 || dragIndex.value === index) return;
    const [rule] = rules.value.splice(dragIndex.value, 1);
    rules.value.splice(index, 0, rule);
    rules.value.forEach((item, i) => (item.priority = i));
    dragIndex.value = -1;
}

/** 固定 V2 定义并规范组内连接符，列表顺序即多键排序优先级。 */
function request(): RankingQueryRequest {
    return {
        schemaVersion: 2,
        conditionGroups: filterGroups.value.map((group) => ({
            conditions: group.conditions.map((c, i) => ({ ...c, nextOperator: i < group.conditions.length - 1 ? c.nextOperator || 'AND' : undefined })),
        })),
        groupOperator: groupOperator.value,
        targetType: targetType.value,
        targetScope: scope.value,
        asOfTime: asOfTime.value,
        rankingRules: rules.value.map((rule, priority) => ({
            ...rule,
            priority,
        })),
        topN: topN.value,
    };
}

/** 校验配置并复制请求快照，避免执行期间修改草稿影响本次结果。 */
async function execute() {
    if (snapshotLoading.value) return;
    if (!rules.value.length) return ElMessage.warning('请至少添加一个排行指标');
    if (timePicker.value && !timePicker.value.validate()) return;
    const candidate = request();
    if (!candidate) return;
    const fixed = copyAnalysis(candidate);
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

/** 使用当前执行记录或历史快照分页，不重新执行分析；忽略过期响应。 */
async function loadResultPage(pageNo: number, nextPageSize = pageSize.value) {
    const queryId = result.value.queryId;
    if ((!queryId && !snapshotResultId.value) || !executed.value || busy.value || saving.value) return;
    const version = ++resultRequestVersion;
    loading.value = true;
    try {
        const response = queryId
            ? await queryRankingPage(queryId, pageNo, nextPageSize)
            : (await getRankingResult(snapshotResultId.value!, pageNo, nextPageSize)).result;
        if (version !== resultRequestVersion || busy.value) return;
        result.value = { ...response, execution: result.value.execution };
        pageSize.value = nextPageSize;
    } catch (error: any) {
        if (version === resultRequestVersion && error?.code === 41001) failure.value = '执行记录不存在，当前保留已加载结果，请重新执行';
    } finally {
        if (version === resultRequestVersion) loading.value = false;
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

/** 保存或复用结果快照，将选中标的及来源信息传递给对比页。 */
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
            path: '/appConfig/comparing',
            query: {
                sourceType: 'RANKING_RESULT',
                sourceId: snapshot.resultId,
                selectedTargetCodes: codes.join(','),
                targetType: type,
            },
        });
    } finally {
        saving.value = false;
    }
}

function display(value: unknown, unit?: string, detail?: any) {
    return formatMetricValue(value, unit, detail);
}

/** 将已保存请求恢复为页面配置，沿用原有数据复制及控件恢复逻辑。 */
function hydrate(params: RankingQueryRequest) {
    targetType.value = params.targetType;
    asOfTime.value = params.asOfTime;
    timePicker.value?.restore(params.asOfTime);
    scope.value = copyAnalysis(params.targetScope);
    rules.value = copyAnalysis(params.rankingRules);
    filterGroups.value = copyAnalysis(params.conditionGroups || []);
    groupOperator.value = params.groupOperator;
    topN.value = params.topN;
    metricCatalog.value = copyAnalysis(committed.value?.displayMetadata.metrics || {});
    if (committed.value?.displayMetadata.scopeOptions) scopeOptions.value = copyAnalysis(committed.value.displayMetadata.scopeOptions);
    metricDialogVisible.value = false;
    scopeDialogVisible.value = false;
    void loadOptions().catch(() => { });
}

/** 加载并校验历史快照，恢复执行上下文、结果及配置；过期响应不提交。 */
async function loadSnapshot(id: string) {
    if (!id || saving.value) return;
    const token = lifecycle.begin();
    resultRequestVersion++;
    metricDialogVisible.value = false;
    snapshotLoading.value = true;
    loading.value = true;
    try {
        let snapshot = await getRankingResult(id);
        if (snapshot.viewState?.pageSize && snapshot.viewState.pageSize !== snapshot.result.pageSize)
            snapshot = await getRankingResult(id, 1, snapshot.viewState.pageSize);
        if (!lifecycle.current(token)) return;
        if (
            !snapshot.request ||
            !snapshot.result ||
            !['STOCK', 'INDEX'].includes(snapshot.request.targetType) ||
            !Array.isArray(snapshot.request.rankingRules) ||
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
        executed.value = true;
        pageSize.value = snapshot.viewState?.pageSize || snapshot.result.pageSize || 20;
        selectedCodes.value = [];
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
const configTab = ref('rules');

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

/** 根据已执行排行规则构建表头，草稿修改不影响已展示结果。 */
const resultHeaders = computed(() =>
    Object.fromEntries(
        resultRules.value.map((rule) => [
            rule.expression.id,
            metricHeader(rule.expression, resultCatalog.value),
        ])
    )
);
</script>

<style scoped>
.ranking-tabs {
    display: flex;
    flex-direction: column;
    height: 100%;
    min-height: 0;
}

.ranking-tabs :deep(.el-tabs__header) {
    flex-shrink: 0;
    margin-bottom: 8px;
}

.ranking-tabs :deep(.el-tabs__content) {
    flex: 1;
    min-height: 0;
}

.ranking-tabs :deep(.el-tab-pane) {
    height: 100%;
    min-height: 0;
    overflow: auto;
}

.rule-row {
    display: grid;
    align-items: center;
}

.metric-name {
    min-width: 0;
}

.priority,
.drag,
.empty-hint {
    color: var(--el-text-color-secondary);
}

.drag {
    cursor: grab;
}

.add-rule {
    margin-top: 10px;
}

.scope-row {
    display: flex;
    align-items: center;
    gap: 8px;
    cursor: pointer;
}

@media (max-width:650px) {
    .rule-row {
        grid-template-columns: 20px 16px minmax(0,1fr);
    }

    .direction {
        grid-column: 3;
    }
}

.rules-list {
    --expression-columns: minmax(130px,1fr) minmax(145px,1fr) minmax(170px,1.4fr);
    --expression-extra: 144px;
    --expression-actions: 100px;
    font-size: inherit;
}

.rule-row {
    grid-template-columns: 72px minmax(0,1fr);
    gap: 12px;
    min-width: 730px;
}

.metric-column-head {
    display: grid;
    grid-template-columns: minmax(0,1fr) var(--expression-extra) var(--expression-actions);
}

.metric-column-head > :last-child {
    text-align: center;
}

.metric-head-fields {
    display: grid;
    grid-template-columns: var(--expression-columns);
    gap: 12px;
}

.column-head {
    background: var(--el-fill-color-light);
    padding: 10px 0;
}

.direction {
    width: 126px;
}
    
.topn :deep(.el-select) {
    width: 90px;
}

.scope-row {
    justify-content: flex-start;
}
</style>
