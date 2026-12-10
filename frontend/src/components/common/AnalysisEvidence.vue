<template>
	<el-button v-if="analysis || evidenceOptions?.length" link type="primary" @click="open = true">查看计算明细</el-button>
	<el-dialog v-model="open" title="本次计算明细" width="85%" append-to-body>
		<div v-if="evidenceOptions?.length" class="comparison-evidence-picker">
			<span>指标及观察期</span>
			<el-select v-model="selectedEvidence" style="width: min(520px, 100%)">
				<el-option v-for="item in evidenceOptions" :key="item.key" :label="item.label" :value="item.key" />
			</el-select>
		</div>
		<p v-if="conditions.length">判断结果：{{ truth(analysis?.groupTruth) }}</p>
		<p>以下数据来自本次执行，展开明细不会重新取数。</p>
		<el-table :data="expressions" border>
			<el-table-column label="指标" min-width="160"
				><template #default="{ row }">{{ metricName(row.metricCode) }}</template></el-table-column
			>
			<el-table-column label="结果" min-width="140"
				><template #default="{ row }">{{ formatMetricValue(row.value, row.outputUnit, row) }}</template></el-table-column
			>
			<el-table-column label="状态" min-width="160"
				><template #default="{ row }">{{ statusText(row.status) }}{{ row.partial ? '（本期尚未完成）' : '' }}</template></el-table-column
			>
			<el-table-column prop="actualDataTime" label="实际数据日期" min-width="120" />
			<el-table-column prop="windowStart" label="计算起始期" min-width="120" />
			<el-table-column prop="windowEnd" label="计算结束期" min-width="120" />
			<el-table-column label="有值／需要"
				><template #default="{ row }">{{ row.validCount }}／{{ row.expectedCount }}</template></el-table-column
			>
		</el-table>
		<div v-for="series in inputSeries" :key="series.id">
			<h4>{{ metricName(series.metricCode) }} · 参与计算的数据</h4>
			<el-table :data="series.points" max-height="320" border>
				<el-table-column prop="periodKey" label="观察期" min-width="120" />
				<el-table-column label="输入值" min-width="140"
					><template #default="{ row }">{{ formatInput(row.value, series.metricCode) }}</template></el-table-column
				>
				<el-table-column label="原始报告与当季计算" min-width="250"
					><template #default="{ row }">{{ reportCalculation(row, series.metricCode) }}</template></el-table-column
				>
				<el-table-column prop="sourcePeriodKey" label="实际数据日期" min-width="120" />
				<el-table-column label="状态"
					><template #default="{ row }">{{ statusText(row.status) }}</template></el-table-column
				>
			</el-table>
		</div>
		<div v-for="condition in conditions" :key="condition.id">
			<h4>
				条件 {{ condition.position }}：{{ truth(condition.truth) }}（{{ condition.matchedCount }} 期满足，共需 {{ condition.expectedCount }} 期）
			</h4>
			<el-table :data="condition.points" max-height="320" border>
				<el-table-column prop="periodKey" label="观察期" />
				<el-table-column label="左侧结果"
					><template #default="{ row }">{{
						formatMetricValue(row.leftValue.value, row.leftValue.outputUnit, row.leftValue)
					}}</template></el-table-column
				>
				<el-table-column label="比较值"
					><template #default="{ row }">{{
						formatMetricValue(row.rightValue.value, row.leftValue.outputUnit, row.rightValue.metricCode ? row.rightValue : row.leftValue)
					}}</template></el-table-column
				>
				<el-table-column label="判断"
					><template #default="{ row }">{{ truth(row.truth) }}</template></el-table-column
				>
			</el-table>
		</div>
		<el-collapse>
			<el-collapse-item title="技术信息（排查问题时使用）" name="technical">
				<p>计算版本：{{ analysis?.calculationVersion || analysis?.evidence?.calculationVersion }}</p>
				<p>数据时点：{{ analysis?.effectiveAsOfTime }}</p>
				<p>输入标识：{{ analysis?.inputFingerprint }}</p>
			</el-collapse-item>
		</el-collapse>
	</el-dialog>
</template>
<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { formatMetricValue } from '/@/types/metricUnits';

const props = defineProps<{
	analysis?: Record<string, any>;
	metrics?: Record<string, any>;
	metadata?: Record<string, any>;
	evidenceOptions?: { key: string; label: string; analysis: Record<string, any> }[];
}>();

const selectedEvidence = ref('');
watch(
	() => props.evidenceOptions,
	(options) => {
		if (!options?.some((item) => item.key === selectedEvidence.value)) {
			selectedEvidence.value = options?.[0]?.key || '';
		}
	},
	{ immediate: true }
);

const analysis = computed(
	() => props.evidenceOptions?.find((item) => item.key === selectedEvidence.value)?.analysis || props.analysis
);
const open = ref(false);
// 只展开同次执行保存的数据，不通过指标接口补查最新值。
const expressions = computed(() =>
	Object.entries(analysis.value?.expressionValues || {}).map(([id, value]) => ({ id, ...props.metadata?.expressions?.[id], ...(value as Record<string, any>) }))
);
interface ConditionResult {
	id: string;
	position: number;
	truth?: string;
	matchedCount?: number;
	expectedCount?: number;
	points: Record<string, any>[];
}

const conditions = computed<ConditionResult[]>(() =>
	Object.entries(analysis.value?.conditionResults || {}).map(([id, value], index) => {
		const definition = props.metadata?.conditions?.[id] || {};
		const points = (analysis.value?.observationPoints?.[id] || []).map((point: Record<string, any>) => ({
			...point,
			leftValue: {
				...props.metadata?.expressions?.[definition.leftExpressionId],
				...(point.leftValueRef ? analysis.value?.expressionValues?.[point.leftValueRef] : point.leftValue),
			},
			rightValue: {
				...props.metadata?.expressions?.[definition.rightExpressionId],
				...(point.rightValueRef ? analysis.value?.expressionValues?.[point.rightValueRef] : point.rightValue || definition.rightConstant),
			},
		}));
		const condition = value as Record<string, any>;

		return {
			id,
			position: index + 1,
			...condition,
			truth: condition.truth,
			matchedCount: condition.matchedCount,
			expectedCount: condition.expectedCount,
			points,
		};
	})
);
const inputSeries = computed(() =>
	Object.entries(analysis.value?.inputSeries || {}).map(([id, value]) => {
		const series = { ...props.metadata?.series?.[id], ...(value as Record<string, any>) };
		return {
			id,
			...series,
			metricCode: series.metricCode as string,
			points: series.points as Record<string, any>[],
		};
	})
);

/** 指标名称随执行结果冻结，避免修改配置后把旧结果误标为新名称。 */
function metricName(code: string): string {
	return (
		props.metrics?.[code]?.metricName ||
		props.metadata?.metrics?.[code]?.metricName ||
		analysis.value?.evidence?.dependencies?.find((item: any) => item.metricCode === code)?.capabilities?.metricName ||
		code
	);
}

/** 输入数据使用来源单位，复合增长等输出单位不影响原始输入的显示。 */
function formatInput(value: unknown, code: string): string {
	const dependency = analysis.value?.evidence?.dependencies?.find((item: any) => item.metricCode === code);
	const capabilities = props.metadata?.metrics?.[code] || dependency?.capabilities || {};
	return formatMetricValue(value, capabilities.outputUnit, capabilities);
}

/** 当季差分明确列出同年两个报告，不把缺失依赖当作零。 */
function reportCalculation(point: Record<string, any>, code: string): string {
	const inputs = point.reportInputs || [];
	if (!inputs.length) return '—';
	const labels = inputs.map((input: Record<string, any>) => `${input.periodKey}：${formatInput(input.value, code)}`);
	return labels.join(point.valueMode === 'QUARTER' ? ' − ' : '；');
}

function truth(value?: string): string {
	return { TRUE: '满足', FALSE: '不满足', UNKNOWN: '数据不足或无法计算' }[value || ''] || '—';
}

function statusText(value?: string): string {
	return (
		{
			VALID: '有效',
			MISSING: '所需数据缺失',
			INVALID_NUMERIC_VALUE: '输入不是有效数值',
			INVALID_GROWTH_DOMAIN: '增长计算要求首尾值为正',
			INVALID_GEOMETRIC_DOMAIN: '不符合几何均值的计算条件',
			INSUFFICIENT_ANNUALIZATION: '缺少年化所需的交易日历',
		}[value || ''] ||
		value ||
		'—'
	);
}
</script>
<style scoped>
.comparison-evidence-picker {
	display: flex;
	align-items: center;
	flex-wrap: wrap;
	gap: 10px;
	margin-bottom: 12px;
}
</style>