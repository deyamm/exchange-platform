<template>
	<div class="expression-editor">
		<el-button link type="primary" :disabled="metricLocked" @click="selectorOpen = true">{{ modelValue.metricCode || '选择指标' }}</el-button>
		<el-select :model-value="modelValue.aggregation.method" style="width: 155px" @change="changeMethod">
			<el-option v-for="m in methods" :key="m" :value="m" :label="labels[m]" />
		</el-select>
		<template v-if="modelValue.aggregation.method !== 'NONE'">
			<el-input-number
				:model-value="modelValue.aggregation.window?.length"
				:min="1"
				:max="10000"
				:precision="0"
				style="width: 110px"
				@update:model-value="(v) => setWindow({ length: v || 1 })"
			/>
			<el-select :model-value="modelValue.aggregation.window?.unit" style="width: 100px" @change="(v) => setWindow({ unit: v })">
				<el-option v-for="u in units" :key="u" :value="u" :label="unitLabels[u]" />
			</el-select>
			<el-select :model-value="modelValue.aggregation.window?.basis" style="width: 135px" @change="(v) => setWindow({ basis: v })">
				<el-option v-for="b in windowBases" :key="b" :value="b" :label="basisLabels[b]" />
			</el-select>
		</template>
		<template v-else>
			<el-select :model-value="modelValue.samplePeriod?.unit || ''" style="width: 135px" @change="changeSample">
				<el-option value="" label="最新原值" />
				<el-option v-for="u in units" :key="u" :value="u" :label="`${unitLabels[u]}原值`" />
			</el-select>
			<el-select
				v-if="modelValue.samplePeriod"
				:model-value="modelValue.samplePeriod.basis"
				style="width: 135px"
				@change="v => emit('update:modelValue', { ...modelValue, samplePeriod: { ...modelValue.samplePeriod!, basis: v } })"
			>
				<el-option v-for="b in sampleBases" :key="b" :value="b" :label="basisLabels[b]" />
			</el-select>
		</template>
		<el-select
			v-if="modelValue.aggregation.method === 'GEO_AVG'"
			:model-value="modelValue.aggregation.geometricMode"
			style="width: 150px"
			@change="(v) => setAggregation({ geometricMode: v })"
		>
			<el-option value="VALUE" label="正值几何均值" /><el-option v-if="capabilities.growthChain" value="GROWTH_FACTOR" label="增长因子均值" />
		</el-select>
		<el-select
			v-if="modelValue.aggregation.method === 'CGR'"
			:model-value="modelValue.aggregation.rateBasis"
			style="width: 100px"
			@change="(v) => setAggregation({ rateBasis: v })"
		>
			<el-option value="PER_PERIOD" label="每期" /><el-option value="ANNUALIZED" label="年化" />
		</el-select>
		<el-button v-if="methods.includes('AVG') && units.includes('TRADE_DAY') && bases.includes('TRADE_BAR')" link @click="ma60">MA60</el-button>
		<small v-if="modelValue.aggregation.method === 'CGR'">跨 N 期需 N+1 个点，首尾必须为正</small>
		<small v-if="capabilities.valueBasis">{{
			({ CUMULATIVE_FLOW: '累计值（已报告）', STOCK: '期末值', RATIO: '比率', AS_REPORTED: '已报告值' } as Record<string, string>)[
				capabilities.valueBasis
			] || capabilities.valueBasis
		}}</small>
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
import {
	rawExpression,
	type MetricExpression,
	type MetricAggregation,
	type MetricWindow,
	type WindowUnit,
	type TemporalCapabilities,
	allowedBases,
} from '/@/types/metricAnalysis';
const props = defineProps<{ modelValue: MetricExpression; targetType?: import('/@/types/targetScope').TargetType; metricLocked?: boolean }>();
const emit = defineEmits<{ (e: 'update:modelValue', value: MetricExpression): void; (e: 'capabilities', value: TemporalCapabilities): void }>();
const selectorOpen = ref(false);
const capabilities = ref<TemporalCapabilities>({});
// 请求序号防止快速切换指标时，较早返回的能力覆盖当前指标选项。
let requestId = 0;
watch(
	() => props.modelValue.metricCode,
	async (code) => {
		const id = ++requestId;
		capabilities.value = {};
		if (code) {
			try {
				const response = await getMetricTemporalCapabilities(code);
				if (id === requestId) {
					capabilities.value = response || {};
					emit('capabilities', capabilities.value);
				}
			} catch {
				/* HTTP layer reports errors. */
			}
		}
	},
	{ immediate: true }
);
const methods = computed(() => [
	...new Set<MetricAggregation['method']>([
		'NONE',
		...(capabilities.value.methods || []).filter((m) => m !== 'CGR' || !['RATIO', 'GROWTH_RATE'].includes(capabilities.value.valueKind || '')),
	]),
]);
const units = computed(() => capabilities.value.units || []);
const bases = computed(() => capabilities.value.bases || []);
const windowBases = computed(() => allowedBases(props.modelValue.aggregation.window?.unit || units.value[0], bases.value));
const sampleBases = computed(() => allowedBases(props.modelValue.samplePeriod?.unit || units.value[0], bases.value, true));
const labels = {
	NONE: '不聚合',
	AVG: '平均 AVG',
	SUM: '求和 SUM',
	MIN: '最小 MIN',
	MAX: '最大 MAX',
	GEO_AVG: '几何均值 GEO_AVG',
	CGR: '复合增长 CGR',
};
const unitLabels = { TRADE_DAY: '交易日', WEEK: '周', MONTH: '月', QUARTER: '季度', HALF_YEAR: '半年', YEAR: '年' };
const basisLabels = { CALENDAR: '自然/交易周期', REPORT_PERIOD: '财报周期', TRADE_BAR: '有效日线' };
/** 合并当前聚合参数，并通过 v-model 向父组件提交。 */
function setAggregation(patch: Partial<MetricAggregation>) {
	emit('update:modelValue', { ...props.modelValue, aggregation: { ...props.modelValue.aggregation, ...patch } });
}
/** 切换方法时重建适用参数，清除上一个方法专属的采样或增长配置。 */
function changeMethod(method: MetricAggregation['method']) {
	const aggregation: MetricAggregation = { method };
	if (method !== 'NONE')
		aggregation.window = props.modelValue.aggregation.window || {
			length: 3,
			unit: units.value[0] || 'YEAR',
			basis: allowedBases(units.value[0] || 'YEAR', bases.value)[0] || 'REPORT_PERIOD',
		};
	if (method === 'CGR') aggregation.rateBasis = 'PER_PERIOD';
	if (method === 'GEO_AVG') aggregation.geometricMode = 'VALUE';
	emit('update:modelValue', { id: props.modelValue.id, metricCode: props.modelValue.metricCode, aggregation });
}
/** 变更周期单位后同步收窄周期依据，避免保留无效的单位/依据组合。 */
function setWindow(patch: Partial<MetricWindow>) {
	const window = { ...props.modelValue.aggregation.window!, ...patch };
	const valid = allowedBases(window.unit, bases.value);
	if (!valid.includes(window.basis)) window.basis = valid[0];
	setAggregation({ window });
}
/** MA60 使用最近 60 根有效日线，与连续 60 个交易日观察的语义不同。 */
function ma60() {
	emit('update:modelValue', {
		id: props.modelValue.id,
		metricCode: props.modelValue.metricCode,
		aggregation: { method: 'AVG', window: { length: 60, unit: 'TRADE_DAY', basis: 'TRADE_BAR' } },
	});
}
/** 原值可按周期采样；清空周期后恢复最新可见原值。 */
function changeSample(unit: WindowUnit | '') {
	const { samplePeriod, ...rest } = props.modelValue;
	emit(
		'update:modelValue',
		unit ? { ...rest, samplePeriod: { unit, basis: allowedBases(unit, bases.value, true)[0] as 'REPORT_PERIOD' | 'CALENDAR' } } : rest
	);
}
/** 更换指标时清空旧聚合定义，保留当前界面表达式实例 ID。 */
function selectMetric(codes: string[]) {
	if (codes[0]) emit('update:modelValue', { ...rawExpression(codes[0]), id: props.modelValue.id });
	selectorOpen.value = false;
}
</script>
<style scoped>
.expression-editor {
	display: flex;
	flex-wrap: wrap;
	align-items: center;
	gap: 8px;
}
small {
	color: var(--el-text-color-secondary);
}
</style>
