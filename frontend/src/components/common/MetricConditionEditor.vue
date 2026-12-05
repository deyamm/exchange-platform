<template>
	<div class="temporal-condition">
		<MetricExpressionEditor
			:model-value="modelValue.left"
			:target-type="targetType"
			:metric-locked="lockLeftMetric"
			@capabilities="(v) => (leftCapabilities = v)"
			@update:model-value="(v) => update({ left: v })"
		/>
		<div class="comparison">
			<el-select :model-value="modelValue.operator" style="width: 120px" @change="changeOperator">
				<el-option v-for="(label, op) in availableOperators" :key="op" :value="op" :label="label" />
			</el-select>
			<template v-if="!nullOperator">
				<el-select :model-value="modelValue.right?.kind || 'CONSTANT'" style="width: 120px" @change="changeKind">
					<el-option value="CONSTANT" label="固定值" /><el-option
						v-if="!['IN', 'NOT_IN'].includes(modelValue.operator)"
						value="METRIC"
						label="指标表达式"
					/>
				</el-select>
				<el-input
					v-if="modelValue.right?.kind === 'CONSTANT'"
					:model-value="constantText"
					style="width: 180px"
					:placeholder="['IN', 'NOT_IN'].includes(modelValue.operator) ? '逗号分隔多个值' : '十进制数值/文本'"
					@update:model-value="changeConstant"
				/>
				<MetricExpressionEditor
					v-else-if="modelValue.right?.kind === 'METRIC'"
					:model-value="modelValue.right.expression"
					:target-type="targetType"
					@update:model-value="(v) => update({ right: { kind: 'METRIC', expression: v } })"
				/>
			</template>
		</div>
		<div class="comparison">
			<el-checkbox :disabled="!observationUnits.length" :model-value="!!modelValue.observation" @change="toggleObservation"
				>连续观察，全部满足</el-checkbox
			>
			<template v-if="modelValue.observation">
				<el-input-number
					:model-value="modelValue.observation.window.length"
					:min="1"
					:max="10000"
					:precision="0"
					style="width: 110px"
					@update:model-value="(v) => setObservation({ length: v || 1 })"
				/>
				<el-select :model-value="modelValue.observation.window.unit" style="width: 100px" @change="(v) => setObservation({ unit: v })"
					><el-option v-for="unit in observationUnits" :key="unit" :value="unit" :label="units[unit]"
				/></el-select>
				<el-select :model-value="modelValue.observation.window.basis" style="width: 135px" @change="(v) => setObservation({ basis: v })"
					><el-option v-for="basis in observationBases" :key="basis" :value="basis" :label="basis === 'REPORT_PERIOD' ? '财报周期' : '自然/交易周期'"
				/></el-select>
			</template>
		</div>
		<small>{{ conditionText(modelValue) }}</small>
		<small
			v-if="
				leftCapabilities.semanticType === 'PERCENT' ||
				modelValue.left.aggregation.method === 'CGR' ||
				modelValue.left.aggregation.geometricMode === 'GROWTH_FACTOR'
			"
			>增长率结果按比率比较：20% 输入 0.20</small
		>
	</div>
</template>
<script setup lang="ts">
import { computed, ref } from 'vue';
import MetricExpressionEditor from './MetricExpressionEditor.vue';
import type { TargetType } from '/@/types/targetScope';
import {
	conditionText,
	rawExpression,
	type TemporalCondition,
	type MetricWindow,
	type TemporalCapabilities,
	capabilityBases,
} from '/@/types/metricAnalysis';
const props = defineProps<{
	modelValue: TemporalCondition;
	targetType?: TargetType;
	lockLeftMetric?: boolean;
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
const units = { TRADE_DAY: '交易日', WEEK: '周', MONTH: '月', QUARTER: '季度', HALF_YEAR: '半年', YEAR: '年' };
const leftCapabilities = ref<TemporalCapabilities>({});
// 连续观察不能采用跳过缺失值的有效日线依据，只提供可连续定位的周期。
const observationUnits = computed(() =>
	(leftCapabilities.value.periods || []).filter((period) => period.bases.some((basis) => basis !== 'TRADE_BAR')).map((period) => period.unit)
);
const observationBases = computed(() =>
	capabilityBases(leftCapabilities.value, props.modelValue.observation?.window.unit || observationUnits.value[0], true)
);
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
const nullOperator = computed(() => ['IS_NULL', 'IS_NOT_NULL'].includes(props.modelValue.operator));
const constantText = computed(() =>
	props.modelValue.right?.kind === 'CONSTANT'
		? Array.isArray(props.modelValue.right.value)
			? props.modelValue.right.value.join(',')
			: String(props.modelValue.right.value ?? '')
		: ''
);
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
	update({ right: kind === 'METRIC' ? { kind, expression: rawExpression(props.modelValue.left.metricCode) } : { kind, value: '' } });
}
/** 十进制输入保持文本；集合输入只做拆分与去空，不转换为 JS Number。 */
function changeConstant(text: string) {
	update({
		right: {
			kind: 'CONSTANT',
			value: ['IN', 'NOT_IN'].includes(props.modelValue.operator)
				? text
						.split(',')
						.map((v) => v.trim())
						.filter(Boolean)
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
/** 观察单位变化时同步校正周期依据。 */
function setObservation(patch: Partial<MetricWindow>) {
	const window = { ...props.modelValue.observation!.window, ...patch };
	const valid = capabilityBases(leftCapabilities.value, window.unit, true);
	if (!valid.includes(window.basis)) window.basis = valid[0];
	update({ observation: { mode: 'ALL', window } });
}
</script>
<style scoped>
.temporal-condition {
	display: grid;
	gap: 10px;
	width: 100%;
}
.comparison {
	display: flex;
	align-items: center;
	flex-wrap: wrap;
	gap: 8px;
}
small {
	color: var(--el-text-color-secondary);
}
</style>
