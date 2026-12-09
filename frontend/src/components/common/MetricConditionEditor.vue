<template>
    <div class="temporal-condition" :class="{ compact, 'no-left': !modelValue.left.metricCode }">
        <div class="operand left-operand">
            <div v-if="!compact && modelValue.left.metricCode" class="operand-label">左侧表达式</div>
            <MetricExpressionEditor
                :model-value="modelValue.left"
                :target-type="targetType"
                :metric-locked="lockLeftMetric"
                :mode="compact ? 'summary' : 'inline'"
                :readonly="compact"
                @capabilities="(v) => (leftCapabilities = v)"
                @update:model-value="changeLeft"
            />
        </div>
        <div v-if="modelValue.left.metricCode" class="comparison-op">
            <template v-if="compact">
                <strong>{{ operators[modelValue.operator] }}</strong>
            </template>
            <template v-else>
                <div class="operand-label">关系</div>
                <el-select :model-value="modelValue.operator" @change="changeOperator">
                    <el-option v-for="(label, op) in availableOperators" :key="op" :value="op" :label="label" />
                </el-select>
            </template>
        </div>
        <!-- 右侧根据原数据结构展示固定值、集合或独立指标表达式。 -->
        <div v-if="modelValue.left.metricCode && !nullOperator" class="operand right-operand">
            <div v-if="!compact" class="operand-label right-operand-heading">
                <span>右侧操作数</span>
                <div class="operand-kind">
                    <label>操作数类型</label>
                    <el-select :model-value="modelValue.right?.kind || 'CONSTANT'" @change="changeKind">
                        <el-option value="CONSTANT" label="固定值" />
                        <el-option v-if="!['IN', 'NOT_IN'].includes(modelValue.operator)" value="METRIC" label="指标表达式" />
                    </el-select>
                </div>
            </div>
            <template v-if="modelValue.right?.kind === 'CONSTANT'">
                <div v-if="compact" class="constant-summary">
                    <span>{{ hasConstantValue ? constantText + (constantUnit || '') : '未填写' }}</span><span>—</span><span>—</span>
                </div>
                <div v-else class="constant-field">
                <label v-if="['IN', 'NOT_IN'].includes(modelValue.operator)" class="condition-field-label">集合内容</label>
                <el-input
                    :model-value="constantText"
                    :aria-label="['IN', 'NOT_IN'].includes(modelValue.operator) ? '集合内容' : '比较值'"
                    :placeholder="['IN', 'NOT_IN'].includes(modelValue.operator) ? '逗号分隔多个值' : '十进制数值/文本'"
                    @update:model-value="changeConstant"
                >
                    <template v-if="constantUnit" #append>{{ constantUnit }}</template>
                </el-input>
                </div>
            </template>
            <MetricExpressionEditor
                v-if="modelValue.right?.kind === 'METRIC'"
                :model-value="modelValue.right.expression"
                :report-type-locked="modelValue.left.financial?.reportType"
                :target-type="targetType"
                :mode="compact ? 'summary' : 'inline'"
                :readonly="compact"
                @update:model-value="(v) => update({ right: { kind: 'METRIC', expression: v } })"
            />
        </div>
        <div v-else-if="modelValue.left.metricCode" class="operand right-operand">
            <div v-if="compact" class="constant-summary"><span>—</span><span>—</span><span>—</span></div>
            <div v-else class="operand-label">右侧操作数</div>
        </div>
        <div v-if="modelValue.left.metricCode" class="observation">
            <template v-if="compact">
                <span v-if="modelValue.observation">
                    连续{{ modelValue.observation.window.length }}{{ units[modelValue.observation.window.unit] }}满足
                </span>
                <span v-else>单期</span>
            </template>
            <template v-else>
                <el-checkbox
                    :disabled="!observationUnits.length"
                    :model-value="!!modelValue.observation"
                    @change="toggleObservation"
                >
                    时间跨度
                </el-checkbox>
                <template v-if="modelValue.observation">
                    <span>最近</span>
                    <el-input-number
                        :model-value="modelValue.observation.window.length"
                        :min="1"
                        :max="10000"
                        :precision="0"
                        style="width:110px"
                        @update:model-value="(v: number | null) => setObservation({ length: v || 1 })"
                    />
                    <span>{{ units[modelValue.observation.window.unit] }}，每期都要满足</span>
                </template>
            </template>
        </div>
    </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { shiftDecimal, scaleExponent } from '/@/types/metricUnits';
import MetricExpressionEditor from './MetricExpressionEditor.vue';
import type { TargetType } from '/@/types/targetScope';
import { rawExpression, type TemporalCondition, type MetricWindow, type TemporalCapabilities } from '/@/types/metricAnalysis';
const props = defineProps<{
    modelValue: TemporalCondition;
    targetType?: TargetType;
    lockLeftMetric?: boolean;
    compact?: boolean;
}>();
const emit = defineEmits<{ (e: 'update:modelValue', value: TemporalCondition): void }>();
const operators = {
    GT: '大于',
    GTE: '大于等于',
    LT: '小于',
    LTE: '小于等于',
    EQ: '等于',
    NE: '不等于',
    IN: '属于集合',
    NOT_IN: '不属于集合',
    IS_NULL: '为空',
    IS_NOT_NULL: '非空',
};
const units = { DAY: '日', TRADE_DAY: '交易日', WEEK: '周', MONTH: '月', QUARTER: '季度', HALF_YEAR: '半年', YEAR: '年' };
const leftCapabilities = ref<TemporalCapabilities>({});
// 连续观察不能采用跳过缺失值的有效日线依据，只提供可连续定位的周期。
const observationUnits = computed(() => (leftCapabilities.value.periods || []).map((period) => period.unit));
watch(leftCapabilities, (caps) => {
    if (caps.dataType && !caps.periods?.length && props.modelValue.observation) update({ observation: undefined });
});
const availableOperators = computed(() =>
    Object.fromEntries(
        Object.entries(operators).filter(
            ([operator]) =>
                !leftCapabilities.value.dataType ||
                leftCapabilities.value.dataType === 'NUMBER' ||
                ['EQ', 'NE', 'IN', 'NOT_IN', 'IS_NULL', 'IS_NOT_NULL'].includes(operator)
        )
    )
);
// 空值操作符不需要右侧操作数；其余类型由原有操作符规则决定。
const nullOperator = computed(() => ['IS_NULL', 'IS_NOT_NULL'].includes(props.modelValue.operator));
const constantUnit = computed(() => (modelOutputRatio() ? '%' : leftCapabilities.value.displayUnit || leftCapabilities.value.outputUnit || ''));

/** 判断计算结果是否按比率展示，供常量单位及精度转换使用。 */
function modelOutputRatio() {
    return props.modelValue.left.aggregation.method === 'CGR' || props.modelValue.left.aggregation.geometricMode === 'GROWTH_FACTOR';
}
// 常量输入与显示采用十进制文本转换，避免浮点运算引入精度损失。
const constantExponent = computed(() =>
    modelOutputRatio() || leftCapabilities.value.semanticType === 'PERCENT' ? -2 : scaleExponent(leftCapabilities.value.displayScale || '1')
);

/** 按左侧指标能力和展示倍率将常量转换为可阅读文本。 */
function displayConstant(value: unknown) {
    return leftCapabilities.value.dataType === 'NUMBER' ? shiftDecimal(value, -constantExponent.value) : String(value ?? '');
}
const hasConstantValue = computed(() => {
    const right = props.modelValue.right;
    if (right?.kind !== 'CONSTANT') return false;
    const value = right.value;
    return Array.isArray(value) ? value.length > 0 : value != null && String(value).trim() !== '';
});
const constantText = computed(() =>
    props.modelValue.right?.kind === 'CONSTANT'
        ? Array.isArray(props.modelValue.right.value)
            ? props.modelValue.right.value.map(displayConstant).join(',')
            : displayConstant(props.modelValue.right.value)
        : ''
);
/** 左侧单位或周期改变后同步右侧报告及观察窗口，并清除不再适用的常量。 */
function changeLeft(left: TemporalCondition['left']) {
    const previous = props.modelValue.left;
    const changedMetric =
        left.metricCode !== previous.metricCode ||
        (left.aggregation.method === 'CGR') !== (previous.aggregation.method === 'CGR') ||
        (left.aggregation.geometricMode === 'GROWTH_FACTOR') !== (previous.aggregation.geometricMode === 'GROWTH_FACTOR');
    let right = nullOperator.value ? undefined : changedMetric ? { kind: 'CONSTANT' as const, value: '' } : props.modelValue.right;
    if (right?.kind === 'METRIC' && left.financial)
        right = {
            ...right,
            expression: {
                ...right.expression,
                financial: { reportType: left.financial.reportType, valueMode: right.expression.financial?.valueMode || 'REPORTED' },
            },
        };
    const spec = left.aggregation.window || left.samplePeriod;
    const observation =
        props.modelValue.observation && spec
            ? {
                mode: 'ALL' as const,
                window: {
                    length: props.modelValue.observation.window.length,
                    unit: spec.unit,
                    basis: spec.basis === 'TRADE_BAR' ? ('CALENDAR' as const) : spec.basis,
                },
            }
            : undefined;
    update({ left, right, observation });
}

/** 条件始终作为一个完整对象回传，避免父页面维护额外的编辑状态。 */
function update(patch: Partial<TemporalCondition>) {
    emit('update:modelValue', { ...props.modelValue, ...patch });
}
/** 操作符决定右侧结构：空值判断无右值，集合判断使用数组。 */
function changeOperator(operator: TemporalCondition['operator']) {
    update({
        operator,
        right: ['IS_NULL', 'IS_NOT_NULL'].includes(operator) ? undefined : { kind: 'CONSTANT', value: ['IN', 'NOT_IN'].includes(operator) ? [] : '' },
    });
}
/** 切换右操作数类型时重建结构，避免常量与指标表达式参数混用。 */
function changeKind(kind: 'CONSTANT' | 'METRIC') {
    update({
        right:
            kind === 'METRIC'
                ? {
                    kind,
                    expression: {
                        ...rawExpression(props.modelValue.left.metricCode),
                        samplePeriod: props.modelValue.left.samplePeriod,
                        financial: props.modelValue.left.financial,
                    },
                }
                : { kind, value: '' },
    });
}
/** 十进制输入保持文本；集合输入只做拆分与去空，不转换为 JS Number。 */
function changeConstant(text: string) {
    update({
        right: {
            kind: 'CONSTANT',
            value: ['IN', 'NOT_IN'].includes(props.modelValue.operator)
                ? text
                    .split(',')
                    .map((v) => (leftCapabilities.value.dataType === 'NUMBER' ? shiftDecimal(v.trim(), constantExponent.value) : v.trim()))
                    .filter(Boolean)
                : leftCapabilities.value.dataType === 'NUMBER'
                    ? shiftDecimal(text, constantExponent.value)
                    : text,
        },
    });
}
/** 优先沿用左侧采样频率，创建要求每期均满足的 ALL 观察窗口。 */
function toggleObservation(enabled: boolean) {
    const spec = props.modelValue.left.aggregation.window || props.modelValue.left.samplePeriod;
    update({
        observation: enabled
            ? {
                mode: 'ALL',
                window: {
                    length: 3,
                    unit: spec?.unit || leftCapabilities.value.defaultPeriod?.unit || observationUnits.value[0],
                    basis: spec?.basis === 'REPORT_PERIOD' || leftCapabilities.value.defaultPeriod?.basis === 'REPORT_PERIOD' ? 'REPORT_PERIOD' : 'CALENDAR',
                },
            }
            : undefined,
    });
}
/** 时间跨度只允许修改长度，单位始终继承左侧表达式。 */
function setObservation(patch: Partial<MetricWindow>) {
    const window = { ...props.modelValue.observation!.window, ...patch };
    update({ observation: { mode: 'ALL', window } });
}
</script>

<style scoped>
.temporal-condition {
    display: grid;
    grid-template-columns: minmax(0,1fr) var(--condition-relation-width, 136px) minmax(0,1fr);
    gap: 16px;
    align-items: start;
    min-width: 0;
    width: 100%;
    font: inherit;
}

.operand,
.comparison-op {
    min-width: 0;
}

.operand-label {
    font-size: 1.067em;
    font-weight: 600;
    line-height: 24px;
    margin-bottom: 12px;
    border-bottom: 1px solid var(--el-border-color);
}

.condition-field-label {
    display: block;
    margin-bottom: 6px;
    color: var(--el-text-color-regular);
    font: inherit;
}

.right-operand > .el-select {
    margin-bottom: 12px;
    width: 100%;
}

.comparison-op .el-select {
    width: 100%;
}

.observation {
    grid-column: 1/-1;
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 10px;
    padding-top: 12px;
    border-top: 1px solid var(--el-border-color-lighter);
}

.temporal-condition:not(.compact) .operand,
.temporal-condition:not(.compact) .comparison-op {
    align-self: stretch;
}

.temporal-condition:not(.compact) .left-operand {
    border-right: 1px solid var(--el-border-color-lighter);
    padding-right: 16px;
}

.temporal-condition:not(.compact) .right-operand {
    border-left: 1px solid var(--el-border-color-lighter);
    padding-left: 16px;
}

.temporal-condition:not(.compact) :deep(.expression-form) {
    grid-template-columns: repeat(2,minmax(0,1fr));
}

.compact {
    grid-template-columns: var(--condition-columns, minmax(0,1fr) 76px minmax(0,1fr) 112px);
    align-items: center;
    gap: var(--condition-gap,12px);
}

.compact .comparison-op,
.compact .observation {
    text-align: center;
    justify-content: center;
}

.compact .observation {
    grid-column: auto;
    padding: 0;
    border: 0;
}

.constant-summary {
    display: grid;
    grid-template-columns: var(--expression-columns);
    gap: 12px;
    align-items: center;
    overflow-wrap: anywhere;
}

.constant-summary span:nth-child(n/**/+2) {
    color: var(--el-text-color-placeholder);
}

.no-left {
    grid-template-columns: minmax(0,1fr);
}

.no-left .left-operand {
    border: 0 !important;
    padding: 0 !important;
}

/* Both modes use the exact same four tracks as the group header. */

.temporal-condition:not(.no-left) {
    grid-template-columns: var(--condition-columns,minmax(0,1fr) 112px minmax(0,1fr) 128px);
    gap: var(--condition-gap,12px);
}

.temporal-condition:not(.compact) .left-operand,
.temporal-condition:not(.compact) .right-operand {
    padding: 0;
    border: 0;
}

.operand-label {
    display: flex;
    align-items: center;
    min-height: 34px;
    box-sizing: content-box;
    padding: 0 0 8px;
    margin: 0 0 10px;
    white-space: nowrap;
}

.comparison-op .operand-label {
    justify-content: center;
}

.right-operand-heading {
    justify-content: space-between;
    gap: 8px;
}

.operand-kind {
    display: flex;
    align-items: center;
    gap: 8px;
    min-width: 0;
    font-size: 1em;
    font-weight: 400;
}

.operand-kind label {
    font-size: 15px;
    white-space: nowrap;
}

.operand-kind .el-select {
    width: 132px;
    flex: none;
}

.temporal-condition:not(.compact) .observation {
    grid-column: 4;
    padding: 53px 0 0;
    border: 0;
    justify-content: center;
    align-content: start;
    text-align: center;
    gap: 6px;
    min-width: 0;
}

.temporal-condition:not(.compact) .observation :deep(.el-checkbox) {
    margin-right: 0;
}

.temporal-condition:not(.compact) .observation :deep(.el-input-number) {
    max-width: 100%;
}

.constant-field {
    width: 100%;
    max-width: 240px;
}

.constant-field :deep(.el-input) {
    width: 100%;
}
</style>