<template>
    <div class="temporal-condition" :class="{ compact }">
        <div class="operand left-operand">
            <div v-if="!compact" class="operand-label">左侧指标表达式</div>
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
        <div class="comparison-op">
            <template v-if="compact">
                <strong>{{ operators[modelValue.operator] }}</strong>
            </template>
            <template v-else>
                <div class="operand-label">比较关系</div>
                <el-select :model-value="modelValue.operator" @change="changeOperator">
                    <el-option v-for="(label, op) in availableOperators" :key="op" :value="op" :label="label" />
                </el-select>
            </template>
        </div>
        <!-- 右侧根据原数据结构展示固定值、集合或独立指标表达式。 -->
        <div v-if="!nullOperator" class="operand right-operand">
            <div v-if="!compact" class="operand-label">右侧操作数</div>
            <el-select v-show="!compact" :model-value="modelValue.right?.kind || 'CONSTANT'" @change="changeKind">
                <el-option value="CONSTANT" label="固定值" />
                <el-option v-if="!['IN', 'NOT_IN'].includes(modelValue.operator)" value="METRIC" label="指标表达式" />
            </el-select>
            <template v-if="modelValue.right?.kind === 'CONSTANT'">
                <div v-if="compact" class="constant-summary">
                    <strong>{{ constantText || '未填写' }}</strong>
                    {{ constantUnit }}
                    <small>固定值</small>
                </div>
                <el-input
                    v-else
                    :model-value="constantText"
                    :placeholder="['IN', 'NOT_IN'].includes(modelValue.operator) ? '逗号分隔多个值' : '十进制数值/文本'"
                    @update:model-value="changeConstant"
                >
                    <template v-if="constantUnit" #append>{{ constantUnit }}</template>
                </el-input>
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
        <div v-else class="operand right-operand">
            <small>无需右侧操作数</small>
        </div>
        <div class="observation">
            <template v-if="compact">
                <small v-if="modelValue.observation">
                    连续{{ modelValue.observation.window.length }}{{ units[modelValue.observation.window.unit] }}满足
                </small>
                <small v-else>单期</small>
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
    grid-template-columns: minmax(0,1fr) 130px minmax(0,1fr);
    gap: 12px;
    align-items: start;
    min-width: 0;
    width: 100%;
}

.operand {
    min-width: 0;
    padding: 10px;
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 6px;
}

.operand-label {
    font-size: 12px;
    font-weight: 600;
    margin-bottom: 8px;
    color: var(--el-text-color-secondary);
}

.right-operand > .el-select {
    margin-bottom: 8px;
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
    gap: 8px;
    padding-top: 6px;
}

.compact {
    grid-template-columns: minmax(0,1fr) 66px minmax(0,1fr) 100px;
    align-items: center;
    gap: 10px;
}

.compact .operand {
    border: none;
    padding: 0;
}

.compact .comparison-op {
    text-align: center;
    font-size: 12px;
}

.compact .observation {
    grid-column: auto;
    padding: 0;
}

small {
    color: var(--el-text-color-secondary);
    font-size: 12px;
}

.constant-summary {
    overflow-wrap: anywhere;
    font-size: 13px;
}

.constant-summary small {
    display: block;
}

@container (max-width:650px) {
    .temporal-condition {
        grid-template-columns: minmax(0,1fr);
    }
    .compact {
        grid-template-columns: minmax(0,1fr) 64px minmax(0,1fr);
    }
    .compact .observation {
        grid-column: 1/-1;
    }
}
</style>