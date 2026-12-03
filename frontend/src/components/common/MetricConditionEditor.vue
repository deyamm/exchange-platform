<template>
    <div class="temporal-condition">
        <MetricExpressionEditor :model-value="modelValue.left" :target-type="targetType" :metric-locked="lockLeftMetric" @capabilities="v => leftCapabilities = v" @update:model-value="v => update({ left: v })" />
        <div class="comparison">
            <el-select :model-value="modelValue.operator" style="width: 120px" @change="changeOperator"><el-option v-for="(label, op) in operators" :key="op" :value="op" :label="label" /></el-select>
            <template v-if="!nullOperator">
                <el-select :model-value="modelValue.right?.kind || 'CONSTANT'" style="width: 120px" @change="changeKind">
                    <el-option value="CONSTANT" label="固定值" /><el-option v-if="!['IN','NOT_IN'].includes(modelValue.operator)" value="METRIC" label="指标表达式" />
                </el-select>
                <el-input v-if="modelValue.right?.kind === 'CONSTANT'" :model-value="constantText" style="width: 180px" :placeholder="['IN','NOT_IN'].includes(modelValue.operator) ? '逗号分隔多个值' : '十进制数值/文本'" @update:model-value="changeConstant" />
                <MetricExpressionEditor v-else-if="modelValue.right?.kind === 'METRIC'" :model-value="modelValue.right.expression" :target-type="targetType" @update:model-value="v => update({ right: { kind: 'METRIC', expression: v } })" />
            </template>
        </div>
        <div class="comparison">
            <el-checkbox :disabled="!observationUnits.length" :model-value="!!modelValue.observation" @change="toggleObservation">连续观察，全部满足</el-checkbox>
            <template v-if="modelValue.observation">
                <el-input-number :model-value="modelValue.observation.window.length" :min="1" :max="10000" :precision="0" style="width:110px" @update:model-value="v => setObservation({ length: v || 1 })" />
                <el-select :model-value="modelValue.observation.window.unit" style="width:100px" @change="v => setObservation({ unit: v })"><el-option v-for="unit in observationUnits" :key="unit" :value="unit" :label="units[unit]" /></el-select>
                <el-select :model-value="modelValue.observation.window.basis" style="width:135px" @change="v => setObservation({ basis: v })"><el-option v-for="basis in observationBases" :key="basis" :value="basis" :label="basis === 'REPORT_PERIOD' ? '财报周期' : '自然/交易周期'" /></el-select>
            </template>
        </div>
        <small>{{ conditionText(modelValue) }}</small>
        <small v-if="modelValue.left.aggregation.method === 'CGR' || modelValue.left.aggregation.geometricMode === 'GROWTH_FACTOR'">增长率结果按比率比较：20% 输入 0.20</small>
    </div>
</template>
<script setup lang="ts">
import { computed, ref } from 'vue';
import MetricExpressionEditor from './MetricExpressionEditor.vue';
import { conditionText, rawExpression, type TemporalCondition, type MetricWindow, type TemporalCapabilities, allowedBases } from '/@/types/metricAnalysis';
const props = defineProps<{ modelValue: TemporalCondition; targetType?: import('/@/types/targetScope').TargetType; lockLeftMetric?: boolean }>();
const emit = defineEmits<{ (e: 'update:modelValue', value: TemporalCondition): void }>();
const operators = { GT: '大于', GTE: '大于等于', LT: '小于', LTE: '小于等于', EQ: '等于', NE: '不等于', IN: '属于集合', NOT_IN: '不属于集合', IS_NULL: '为空', IS_NOT_NULL: '非空' };
const units = { TRADE_DAY: '交易日', WEEK: '周', MONTH: '月', QUARTER: '季度', HALF_YEAR: '半年', YEAR: '年' };
const leftCapabilities = ref<TemporalCapabilities>({});
const observationUnits = computed(() => (leftCapabilities.value.units || []).filter(unit => allowedBases(unit, leftCapabilities.value.bases || [], true).length));
const observationBases = computed(() => allowedBases(props.modelValue.observation?.window.unit || observationUnits.value[0], leftCapabilities.value.bases || [], true));
const nullOperator = computed(() => ['IS_NULL','IS_NOT_NULL'].includes(props.modelValue.operator));
const constantText = computed(() => props.modelValue.right?.kind === 'CONSTANT' ? Array.isArray(props.modelValue.right.value) ? props.modelValue.right.value.join(',') : String(props.modelValue.right.value ?? '') : '');
function update(patch: Partial<TemporalCondition>) { emit('update:modelValue', { ...props.modelValue, ...patch }); }
function changeOperator(operator: TemporalCondition['operator']) { update({ operator, right: ['IS_NULL','IS_NOT_NULL'].includes(operator) ? undefined : { kind: 'CONSTANT', value: ['IN','NOT_IN'].includes(operator) ? [] : '' } }); }
function changeKind(kind: 'CONSTANT' | 'METRIC') { update({ right: kind === 'METRIC' ? { kind, expression: rawExpression(props.modelValue.left.metricCode) } : { kind, value: '' } }); }
function changeConstant(text: string) { update({ right: { kind: 'CONSTANT', value: ['IN','NOT_IN'].includes(props.modelValue.operator) ? text.split(',').map(v => v.trim()).filter(Boolean) : text } }); }
function toggleObservation(enabled: boolean) {
    const spec = props.modelValue.left.aggregation.window || props.modelValue.left.samplePeriod;
    update({ observation: enabled ? { mode: 'ALL', window: { length: 3, unit: spec?.unit || leftCapabilities.value.defaultUnit || observationUnits.value[0], basis: spec?.basis === 'REPORT_PERIOD' || leftCapabilities.value.defaultBasis === 'REPORT_PERIOD' ? 'REPORT_PERIOD' : 'CALENDAR' } } : undefined });
}
function setObservation(patch: Partial<MetricWindow>) {
    const window = { ...props.modelValue.observation!.window, ...patch };
    const valid = allowedBases(window.unit, leftCapabilities.value.bases || [], true);
    if (!valid.includes(window.basis)) window.basis = valid[0];
    update({ observation: { mode: 'ALL', window } });
}
</script>
<style scoped>.temporal-condition { display:grid; gap:10px; width:100%; } .comparison {display:flex; align-items:center; flex-wrap:wrap; gap:8px;} small {color:var(--el-text-color-secondary);}</style>
