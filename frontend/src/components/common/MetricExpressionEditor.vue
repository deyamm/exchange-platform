<template>
    <div class="expression-editor" :class="{ 'is-summary': mode === 'summary', 'is-readonly': readonly }">
        <div v-if="mode === 'summary'" class="expression-summary" :class="{ 'has-row-fields': !!$slots['row-fields'] }">
            <div class="expression-summary-main" v-if="modelValue.metricCode">
                <strong>{{ capabilities.metricName || metricName || modelValue.metricCode || '未选择指标' }}</strong>
                <span>{{ modelValue.financial ? `${reportLabels[modelValue.financial.reportType]} / ${modelValue.financial.valueMode === 'QUARTER' ? '当季值' : '报告值'}` : period ? (period.unit === 'TRADE_DAY' ? '日线' : String(period.unit) === 'WEEK' ? '周线' : String(period.unit) === 'MONTH' ? '月线' : periodLabels[period.unit]) : '—' }}</span>
                <span>
                    {{ labels[modelValue.aggregation.method] }}
                    <template v-if="modelValue.aggregation.window"> · {{ modelValue.aggregation.window.length }}期</template>
                    <template v-if="modelValue.aggregation.geometricMode"> · {{ modelValue.aggregation.geometricMode === 'GROWTH_FACTOR' ? '增长因子' : '正值' }}</template>
                    <template v-if="modelValue.aggregation.rateBasis"> · {{ modelValue.aggregation.rateBasis === 'ANNUALIZED' ? '年化' : '每期' }}</template>
                </span>
                <span v-if="loading" class="expression-status">加载中…</span>
                <span v-if="failed" class="expression-status expression-error">
                    指标设置加载失败 <el-button link @click="loadCapabilities(modelValue.metricCode)">重试</el-button>
                </span>
                <span v-if="reportTypeLocked && capabilities.financial && !capabilities.reportTypes?.includes(reportTypeLocked as FinancialSelection['reportType'])" class="expression-status expression-error">
                    该指标不提供左侧所选报告，请更换指标
                </span>
            </div>
            <div v-else class="expression-summary-main"></div>
            <template v-if="modelValue.metricCode"><slot name="row-fields" /></template>
            <div v-else-if="$slots['row-fields']"></div>
            <div v-if="!readonly" class="expression-actions">
                <el-button link type="primary" :aria-expanded="expanded" @click="expanded = !expanded">{{ expanded ? '完成' : '编辑' }}</el-button>
                <slot name="row-actions" />
            </div>
        </div>
        <!-- 摘要模式隐藏完整表单，但不改变表达式初始化和能力请求时机。 -->
        <div v-show="mode !== 'summary' || (expanded && !readonly)" class="expression-form">
            <div v-if="modelValue.metricCode || !metricLocked" class="metric-identity">
                <strong v-if="modelValue.metricCode">{{ capabilities.metricName || metricName || modelValue.metricCode }}</strong>
                <el-button v-if="!metricLocked" plain type="primary" @click="selectorOpen = true">
                    {{ modelValue.metricCode ? '更换指标' : '选择指标' }}
                </el-button>
            </div>
            <span v-if="loading">加载指标设置…</span>
            <span v-else-if="failed">
                指标设置加载失败
                <el-button link @click="loadCapabilities(modelValue.metricCode)">重试</el-button>
            </span>
            <template v-else-if="modelValue.metricCode && capabilities.dataType">
                <template v-if="capabilities.financial">
                    <div class="expression-field"><label>报告类型</label><el-select
                        :disabled="!!reportTypeLocked"
                        :model-value="modelValue.financial?.reportType"
                        @change="changeReport"
                    >
                        <el-option
                            v-for="report in capabilities.reportTypes"
                            :key="report"
                            :value="report"
                            :label="reportLabels[report]"
                        />
                    </el-select></div>
                    <span
                        v-if="reportTypeLocked && !capabilities.reportTypes?.includes(reportTypeLocked as FinancialSelection['reportType'])" class="expression-status expression-error form-status"
                    >
                        该指标不提供左侧所选报告，请更换指标
                    </span>
                    <div class="expression-field"><label title="同类报告逐年计算。当季值：一季报直接取值，其余报告减同年上一报告；业务适用性由操作人员判断。">取值口径</label><el-select
                        :model-value="modelValue.financial?.valueMode || 'REPORTED'"
                        @change="changeValueMode"
                    >
                        <el-option value="REPORTED" label="报告值" />
                        <el-option value="QUARTER" label="当季值" />
                    </el-select></div>
                </template>
                <div v-if="!capabilities.financial && units.length" class="expression-field"><label>采样周期</label><el-select
                    :model-value="period?.unit"
                    @change="changePeriod"
                >
                    <el-option v-for="unit in units" :key="unit" :value="unit" :label="periodLabels[unit]" />
                </el-select></div>
                <div class="expression-field"><label>计算方式</label><el-select :model-value="modelValue.aggregation.method" @change="changeMethod">
                    <el-option v-for="method in methods" :key="method" :value="method" :label="labels[method]" />
                </el-select></div>
                <template v-if="modelValue.aggregation.method !== 'NONE'">
                    <div class="expression-field"><label>计算长度（{{ capabilities.financial ? '年' : period ? periodLabels[period.unit] : '期' }}）</label><el-input-number
                        :model-value="modelValue.aggregation.window?.length"
                        :min="1"
                        :max="10000"
                        :precision="0"
                        @update:model-value="(v: number | null) => setLength(v || 1)"
                    /></div>
                </template>
                
                <div v-if="modelValue.aggregation.method === 'GEO_AVG'" class="expression-field"><label>几何均值模式</label><el-select
                    :model-value="modelValue.aggregation.geometricMode"
                    @change="(v: 'VALUE' | 'GROWTH_FACTOR') => patchAggregation({ geometricMode: v })"
                >
                    <el-option value="VALUE" label="正值几何均值" />
                    <el-option
                        v-if="capabilities.geometricModes?.includes('GROWTH_FACTOR')"
                        value="GROWTH_FACTOR"
                        label="增长因子均值"
                    />
                </el-select></div>
                <div v-if="modelValue.aggregation.method === 'CGR' && !capabilities.financial" class="expression-field"><label>增长率口径</label><el-select
                    :model-value="modelValue.aggregation.rateBasis"
                    @change="(v: 'PER_PERIOD' | 'ANNUALIZED') => patchAggregation({ rateBasis: v })"
                >
                    <el-option value="PER_PERIOD" label="每期" />
                    <el-option value="ANNUALIZED" label="年化" />
                </el-select></div>
            </template>
        </div>
        <MetricSelector
            :open="selectorOpen"
            selection-mode="SINGLE"
            :selected-metric-codes="modelValue.metricCode ? [modelValue.metricCode] : []"
            :target-type="targetType"
            @cancel="selectorOpen = false"
            @confirm="selectMetric"
        />
    </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import MetricSelector from './MetricSelector.vue';
import { getMetricTemporalCapabilities } from '/@/api/metricValueApi';
import type { TargetType } from '/@/types/targetScope';
import {
    rawExpression,
    reportLabels,
    periodLabels,
    capabilityBases,
    type MetricExpression,
    type MetricAggregation,
    type TemporalCapabilities,
    type WindowUnit,
    type FinancialSelection,
} from '/@/types/metricAnalysis';
const props = defineProps<{ modelValue: MetricExpression; targetType?: TargetType; metricLocked?: boolean; reportTypeLocked?: string; mode?: "inline" | "summary"; readonly?: boolean }>();
const emit = defineEmits<{ (e: 'update:modelValue', value: MetricExpression): void; (e: 'capabilities', value: TemporalCapabilities): void }>();
const selectorOpen = ref(false);
// 摘要与完整表单共用同一表达式及能力状态，不创建新的业务对象。
const expanded = ref(false);
const capabilities = ref<TemporalCapabilities>({});
const metricName = ref('');
const loading = ref(false);
const failed = ref(false);
let requestId = 0;
const labels = { NONE: '原始值', AVG: '平均值', SUM: '合计', MIN: '最小值', MAX: '最大值', GEO_AVG: '几何均值', CGR: '复合增长率' };
const methods = computed(() => (capabilities.value.methods || ['NONE']).filter((m) => m === 'NONE' || units.value.length));
const units = computed(() => (capabilities.value.periods || []).map((p) => p.unit));
const period = computed(() => props.modelValue.aggregation.window || props.modelValue.samplePeriod);
/** 通过事件更新父组件的唯一表达式状态。 */
function send(value: MetricExpression) {
    emit('update:modelValue', value);
}
/** 规范化唯一表达式：财务按年取同类报告，行情按有效日线或周期计算。 */
function normalize(value: MetricExpression): MetricExpression {
    const caps = capabilities.value;
    const next = JSON.parse(JSON.stringify(value)) as MetricExpression;
    if (!caps.dataType) return next;
    if (caps.financial) {
        const reports = caps.reportTypes || [];
        const selected = (props.reportTypeLocked as FinancialSelection['reportType'] | undefined) || next.financial?.reportType;
        next.financial = {
            reportType: props.reportTypeLocked
                ? selected!
                : selected && reports.includes(selected)
                    ? selected
                    : reports.includes('ANNUAL')
                        ? 'ANNUAL'
                        : reports[0],
            valueMode: next.financial?.valueMode || 'REPORTED',
        };
    } else delete next.financial;
    if (!(caps.methods || []).includes(next.aggregation.method)) next.aggregation = { method: 'NONE' };
    const unit = caps.financial
        ? 'YEAR'
        : units.value.includes((next.aggregation.window || next.samplePeriod)?.unit as WindowUnit)
            ? (next.aggregation.window || next.samplePeriod)!.unit
            : units.value[0];
    if (unit) {
        const bases = capabilityBases(caps, unit);
        const spec = {
            unit,
            basis: caps.financial
                ? ('REPORT_PERIOD' as const)
                : unit === 'TRADE_DAY' && next.aggregation.method !== 'NONE'
                    ? ('TRADE_BAR' as const)
                    : bases[0],
        };
        if (next.aggregation.method === 'NONE') {
            next.samplePeriod = { unit: spec.unit, basis: spec.basis === 'TRADE_BAR' ? 'CALENDAR' : spec.basis };
        } else {
            next.aggregation.window = { ...spec, length: next.aggregation.window?.length || 3 };
            delete next.samplePeriod;
        }
        if (caps.financial && next.aggregation.method === 'CGR') next.aggregation.rateBasis = 'ANNUALIZED';
    } else {
        next.aggregation = { method: 'NONE' };
        delete next.samplePeriod;
        delete next.displayLength;
    }
    return next;
}
/** 异步加载指标能力，丢弃更早请求的响应，避免快速切换指标时串用配置。 */
async function loadCapabilities(code: string) {
    const token = ++requestId;
    capabilities.value = {};
    emit('capabilities', {});
    loading.value = !!code;
    failed.value = false;
    if (!code) return;
    try {
        const response = await getMetricTemporalCapabilities(code);
        if (token !== requestId) return;
        capabilities.value = response || {};
        emit('capabilities', capabilities.value);
        const next = normalize(props.modelValue);
        if (JSON.stringify(next) !== JSON.stringify(props.modelValue)) send(next);
    } catch {
        if (token === requestId) failed.value = true;
    } finally {
        if (token === requestId) loading.value = false;
    }
}
watch(
    () => props.modelValue.metricCode,
    (code) => {
        metricName.value = '';
        void loadCapabilities(code);
    },
    { immediate: true }
);
watch(
    () => props.reportTypeLocked,
    () => {
        if (capabilities.value.financial) send(normalize(props.modelValue));
    }
);
/** 改变取样报告位置，年度步长保持不变。 */
function changeReport(reportType: FinancialSelection['reportType']) {
    send({ ...props.modelValue, financial: { reportType, valueMode: props.modelValue.financial?.valueMode || 'REPORTED' } });
}
/** 所有财务指标均提供当季差分，业务意义由操作人员判断。 */
function changeValueMode(valueMode: FinancialSelection['valueMode']) {
    send({ ...props.modelValue, financial: { reportType: props.modelValue.financial!.reportType, valueMode } });
}
/** 切换计算方式时只保留当前算法需要的参数。 */
function changeMethod(method: MetricAggregation['method']) {
    const aggregation: MetricAggregation = { method };
    if (method !== 'NONE')
        aggregation.window = { ...(period.value || capabilities.value.defaultPeriod!), length: props.modelValue.aggregation.window?.length || 3 };
    if (method === 'CGR') aggregation.rateBasis = capabilities.value.financial ? 'ANNUALIZED' : 'PER_PERIOD';
    if (method === 'GEO_AVG') aggregation.geometricMode = 'VALUE';
    send(normalize({ ...props.modelValue, aggregation }));
}
/** 周期变化同时更新取值依据，界面不再单独编辑自然或交易依据。 */
function changePeriod(unit: WindowUnit) {
    const basis = unit === 'TRADE_DAY' && props.modelValue.aggregation.method !== 'NONE' ? 'TRADE_BAR' : capabilityBases(capabilities.value, unit)[0];
    const next = { ...props.modelValue };
    if (next.aggregation.method === 'NONE') next.samplePeriod = { unit, basis: basis === 'TRADE_BAR' ? 'CALENDAR' : basis };
    else next.aggregation = { ...next.aggregation, window: { length: next.aggregation.window?.length || 3, unit, basis } };
    send(normalize(next));
}
/** 更新当前计算参数，不修改指标项目身份。 */
function patchAggregation(patch: Partial<MetricAggregation>) {
    send({ ...props.modelValue, aggregation: { ...props.modelValue.aggregation, ...patch } });
}
/** 计算长度与对比展示长度、条件时间跨度互相独立。 */
function setLength(length: number) {
    patchAggregation({ window: { ...props.modelValue.aggregation.window!, length } });
}
/** 替换指标时重建表达式，保留项目身份并删除旧算法参数。 */
function selectMetric(codes: string[], metrics: any[] = []) {
    if (codes[0]) {
        send({ ...rawExpression(codes[0]), id: props.modelValue.id });
        metricName.value = metrics[0]?.metricName || '';
    }
    selectorOpen.value = false;
}
</script>

<style scoped>
.expression-editor {
    min-width: 0;
    font: inherit;
}

.expression-summary {
    display: grid;
    grid-template-columns: minmax(0,1fr) var(--expression-extra, 0px) var(--expression-actions, 64px);
    align-items: center;
    gap: 0;
}

.expression-summary-main {
    display: grid;
    grid-template-columns: var(--expression-columns, minmax(120px,1fr) minmax(120px,1fr) minmax(150px,1.3fr));
    align-items: center;
    gap: 12px;
    min-width: 0;
}

.expression-summary-main > * {
    overflow-wrap: anywhere;
    line-height: 1.5;
}

.expression-summary:not(.has-row-fields) {
    grid-template-columns: minmax(0,1fr) 64px;
}

.is-readonly .expression-summary:not(.has-row-fields) {
    grid-template-columns: minmax(0,1fr);
}

.expression-summary strong {
    font-weight: 500;
}

.expression-status {
    grid-column: 1/-1;
    color: var(--el-text-color-secondary);
}

.expression-error {
    color: var(--el-color-danger);
}

.expression-actions {
    display: flex;
    gap: 8px;
}

.expression-actions :deep(.el-button) {
    margin: 0;
    font: inherit;
}

.expression-form {
    flex-wrap: wrap;
}

.expression-form > .el-button:first-child,
.expression-form > span:first-child {
    flex-basis: 100%;
    justify-content: flex-start;
    text-align: left;
}

.expression-field {
    display: flex;
    flex-direction: column;
    gap: 6px;
    flex: 1 1 140px;
}

.form-status {
    flex-basis: 100%;
}

.expression-field label {
    font: inherit;
}

.is-summary .expression-form {
    margin-top: 8px;
    padding: 12px;
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 6px;
    background: var(--el-fill-color-lighter);
}

.expression-editor {
    font-family: inherit;
    font-size: inherit;
}

.expression-summary-main > * {
    font-size: inherit;
}

.expression-form {
    display: grid;
    grid-template-columns: repeat(auto-fill,minmax(146px,1fr));
    gap: 14px 16px;
    align-items: start;
    padding: 0;
}

.expression-form > .metric-identity,
.expression-form > .form-status,
.expression-form > span {
    grid-column: 1/-1;
}

.metric-identity {
    display: flex;
    align-items: center;
    gap: 12px;
    min-height: 32px;
}

.metric-identity strong {
    font-size: 1.067em;
    font-weight: 600;
    overflow-wrap: anywhere;
}

.expression-field {
    max-width: none;
    min-width: 0;
}

.expression-field label {
    font-size: inherit;
    color: var(--el-text-color-regular);
    line-height: 22px;
}

.expression-field :deep(.el-select),
.expression-field :deep(.el-input-number) {
    width: 100%;
}

.expression-actions {
    justify-content: center;
}

/* Keep metric identity and its action separate, with a stable form grid. */

.metric-identity {
    justify-content: space-between;
    flex-wrap: nowrap;
}

.metric-identity strong {
    min-width: 0;
}

.metric-identity :deep(.el-button) {
    flex-shrink: 0;
}

.expression-status {
    font-size: 0.93em;
}
</style>