<template>
	<div class="analysis-page layout-pd">
		<div class="page-heading">
			<div>
				<h2>标的对比</h2>
				<p>多个同类型标的的多指标客观横向比较。</p>
			</div>
			<AnalysisExecutionControls
				result-type="COMPARISON"
				:busy="busy"
				:saving="saving"
				:modified="isDraftModified"
				:failure="failure"
				:context="committed"
				:saved-at="savedAt"
				:result-count="result.targets.length"
				@load="loadSnapshot"
			/>
		</div>
		<div class="comparison-layout">
			<el-card shadow="never" class="config-card" :inert="snapshotLoading || undefined">
				<template #header>
					<span>对比配置</span>
				</template>
				<section class="config-section type-section">
					<div class="section-title">标的类型</div>
					<el-radio-group :disabled="snapshotLoading" v-model="targetType" @change="resetTargets">
						<el-radio-button label="STOCK">股票</el-radio-button>
						<el-radio-button label="INDEX">指数</el-radio-button>
					</el-radio-group>
				</section>
				<section class="config-section">
					<div class="section-title">对比标的</div>
					<div class="search-row">
						<TargetSearchBox :key="targetType" :target-type="targetType" v-model="searchTarget" @select="addTarget" />
						<el-tag v-for="target in targets" :key="target.targetCode" closable @close="removeTarget(target.targetCode)"
							>{{ target.targetCode }} {{ target.targetName }}</el-tag
						>
					</div>
				</section>
				<section class="config-section as-of-time-section">
					<div class="section-title">数据时间</div>
					<AsOfTimePicker ref="timePicker" :disabled="snapshotLoading" v-model="asOfTime" label="" />
				</section>
				<section class="config-section">
					<div class="section-title">指标项目</div>
					<div v-for="(row, index) in comparisonRows" :key="row.rowId" class="config-section">
						<MetricExpressionEditor
							v-if="row.expression"
							v-model="row.expression"
							:target-type="targetType"
							@capabilities="(value) => (itemCapabilities[row.rowId] = value)"
						/>
						<div v-if="itemCapabilities[row.rowId]?.periods?.length" class="display-periods">
							<span>展示最近</span><el-input-number v-model="row.expression.displayLength" :min="1" :max="100" :precision="0" style="width: 110px" />
							<span>{{ periodLabels[(row.expression.aggregation.window || row.expression.samplePeriod)?.unit || 'YEAR'] }}</span>
						</div>
						<el-button link type="danger" @click="removeItem(index)">删除项目</el-button>
					</div>
					<el-button type="primary" link @click="metricDialogVisible = true">添加指标项目</el-button>
				</section>
				<div class="actions">
					<el-button type="primary" :loading="loading" @click="execute">生成对比</el-button>
				</div>
			</el-card>
			<el-card shadow="never" class="result-card">
				<template #header>
					<div class="result-header">
						<span>对比矩阵</span>
						<el-button :disabled="!executed || busy || saving" :loading="saving" @click="save">保存结果</el-button>
					</div>
				</template>
				<el-alert v-if="!executed" title="选择至少两个同类型标的和一个指标" type="info" :closable="false" show-icon />
				<el-table v-else :data="result.rows" class="result-table" border stripe>
					<el-table-column prop="metricName" label="指标" min-width="160">
						<template #default="{ row }"
							>{{ row.metricName }} <small>{{ row.metricCode }}</small>
						</template>
					</el-table-column>
					<el-table-column prop="periodKey" label="观察期" min-width="120" />
					<el-table-column
						v-for="target in result.targets"
						:key="target.targetCode"
						:label="`${target.targetName || target.targetCode}（${target.targetCode}）`"
						min-width="140"
					>
						<template #default="{ row }"
							>{{ display(row.values[target.targetCode], row.unit, row.details?.[target.targetCode]) }}
							<small class="data-time"
								>{{ row.dataTimes?.[target.targetCode] }}{{ row.details?.[target.targetCode]?.partial ? '（本期未完成）' : '' }}</small
							>
							<AnalysisEvidence :analysis="row.analysis?.[target.targetCode]" :metrics="resultCatalog" />
						</template>
					</el-table-column>
				</el-table>
			</el-card>
		</div>
		<MetricSelector
			:key="targetType"
			:open="metricDialogVisible && !snapshotLoading"
			:target-type="targetType"
			selection-mode="SINGLE"
			:selected-metric-codes="[]"
			@confirm="selectMetrics"
			@cancel="metricDialogVisible = false"
		/>
	</div>
</template>

<script setup lang="ts" name="appComparing">
import AnalysisEvidence from '/@/components/common/AnalysisEvidence.vue';
import AnalysisExecutionControls from '/@/components/common/AnalysisExecutionControls.vue';
import { analysisKey, copyAnalysis, useAnalysisExecution } from '../../../utils/useAnalysisExecution';
import { computed, onMounted, onActivated, onDeactivated, onBeforeUnmount, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import AsOfTimePicker from '/@/components/common/AsOfTimePicker.vue';
import MetricExpressionEditor from '/@/components/common/MetricExpressionEditor.vue';
import { rawExpression, periodLabels, type TemporalCapabilities } from '/@/types/metricAnalysis';
import { formatMetricValue } from '/@/types/metricUnits';
import type { ComparisonRow } from '/@/types/comparison';
import MetricSelector from '/@/components/common/MetricSelector.vue';
import TargetSearchBox from '/@/components/common/TargetSearchBox.vue';
import { querySelectableMetrics, type SelectableMetric } from '/@/api/commonSelectorApi';
import { queryComparison, saveComparisonResult, getComparisonResult } from '/@/api/comparisonApi';
import type { ComparisonQueryRequest, ComparisonResult, ComparisonTarget } from '/@/types/comparison';
import type { TargetType } from '/@/types/targetScope';
import type { TargetRef } from '/@/types/targetScope';

const route = useRoute();
const router = useRouter();
const targetType = ref<TargetType>((route.query.targetType as TargetType) || 'STOCK');
const targets = ref<ComparisonTarget[]>([]);
const searchTarget = ref<TargetRef | null>(null);
const asOfTime = ref<string | null>(null);
const metricCatalog = ref<Record<string, SelectableMetric>>({});
let metricOptionsRequest = 0;
const metricDialogVisible = ref(false);
const result = ref<ComparisonResult>({
	targetType: targetType.value,
	targets: [],
	rows: [],
});
const loading = ref(false);
const executed = ref(false);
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
let handledRouteSnapshotId: string | undefined;
const resultCatalog = computed(() => committed.value?.displayMetadata?.metrics || {});

onMounted(() => {
	const codes = String(route.query.selectedTargetCodes || '')
		.split(',')
		.filter(Boolean);
	codes.forEach((code) =>
		targets.value.push({
			targetCode: code,
			targetName: code,
		})
	);
	void loadMetrics().catch(() => {});
});

const comparisonRows = ref<ComparisonRow[]>([]);
const itemCapabilities = ref<Record<string, TemporalCapabilities>>({});

async function loadMetrics() {
	const type = targetType.value;
	const request = ++metricOptionsRequest;
	const page = await querySelectableMetrics({
		targetType: targetType.value,
		pageNo: 1,
		pageSize: 200,
	});
	if (request === metricOptionsRequest && type === targetType.value)
		metricCatalog.value = { ...Object.fromEntries(page.records.map((metric) => [metric.metricCode, metric])), ...metricCatalog.value };
}

function resetTargets() {
	targets.value = [];
	itemCapabilities.value = {};
	comparisonRows.value = [];
	metricDialogVisible.value = false;
	metricCatalog.value = {};
	searchTarget.value = null;
	void loadMetrics().catch(() => {});
}

function addTarget(target: TargetRef) {
	if (target.targetType !== targetType.value) return ElMessage.warning('只能添加同一标的类型');
	if (!targets.value.some((item) => item.targetCode === target.targetCode))
		targets.value.push({
			targetCode: target.targetCode,
			targetName: target.targetName,
		});
	searchTarget.value = null;
}

function removeTarget(code: string) {
	targets.value = targets.value.filter((target) => target.targetCode !== code);
}

/** 每次选择新增一个独立项目，同一指标可配置不同窗口。 */
function selectMetrics(codes: string[], metrics: SelectableMetric[]) {
	metricDialogVisible.value = false;
	metrics.forEach((metric) => {
		metricCatalog.value[metric.metricCode] = metric;
	});
	if (!codes[0]) return;
	comparisonRows.value.push({ rowId: crypto.randomUUID(), expression: { ...rawExpression(codes[0]), displayLength: 1 } });
}

/** 删除唯一的项目状态及其能力缓存，总入口始终可见。 */
function removeItem(index: number) {
	delete itemCapabilities.value[comparisonRows.value[index].rowId];
	comparisonRows.value.splice(index, 1);
}

/** 复制对比行定义，固定本次执行的表达式及展示长度。 */
function request(): ComparisonQueryRequest {
	return {
		targetType: targetType.value,
		targetCodes: targets.value.map((target) => target.targetCode),
		rows: copyAnalysis(comparisonRows.value),
		schemaVersion: 2,
		asOfTime: asOfTime.value,
	};
}

async function execute() {
	if (snapshotLoading.value) return;
	if (targets.value.length < 2) return ElMessage.warning('请至少选择两个标的');
	if (!comparisonRows.value.length) return ElMessage.warning('请至少选择一个指标');
	if (timePicker.value && !timePicker.value.validate()) return;
	const candidate = request();
	if (!candidate) return;
	const fixed = copyAnalysis(candidate);
	const token = lifecycle.begin();

	loading.value = true;
	try {
		const response = await queryComparison(fixed);
		if (!lifecycle.current(token)) return;
		lifecycle.commit(token, response.execution);
		result.value = copyAnalysis(response);
		executed.value = true;
		snapshotResultId.value = undefined;
		savedAt.value = undefined;
	} catch (error) {
		lifecycle.finish(token, error);
	} finally {
		if (lifecycle.current(token)) {
			loading.value = false;
			lifecycle.finish(token);
		}
	}
}

async function save() {
	if (!executed.value || busy.value || loading.value || saving.value) return;
	const queryId = result.value.queryId;
	if (!queryId) {
		if (snapshotResultId.value) ElMessage.success(`已保存快照 ${snapshotResultId.value}`);
		return;
	}
	const token = lifecycle.identity();
	const view = {};
	saving.value = true;
	try {
		const snapshot = await saveComparisonResult({ queryId, viewState: view });
		if (lifecycle.current(token)) {
			savedAt.value = snapshot.savedAt;
			ElMessage.success(`已保存结果 ${snapshot.resultId}`);
		}
	} finally {
		saving.value = false;
	}
}

/** 格式化本次执行的单位，避免使用后来修改的指标配置。 */
function display(value: unknown, unit?: string, detail?: Record<string, any>) {
	return formatMetricValue(value, unit, detail);
}

function hydrate(params: ComparisonQueryRequest) {
	targetType.value = params.targetType;
	asOfTime.value = params.asOfTime;
	timePicker.value?.restore(params.asOfTime);
	const names = new Map(result.value.targets.map((item) => [item.targetCode, item.targetName]));
	targets.value = params.targetCodes.map((code) => ({ targetCode: code, targetName: names.get(code) || code }));
	metricCatalog.value = copyAnalysis(committed.value?.displayMetadata.metrics || {});
	comparisonRows.value = copyAnalysis(params.rows);

	searchTarget.value = null;
	metricDialogVisible.value = false;
}
async function loadSnapshot(id: string) {
	if (!id || saving.value) return;
	const token = lifecycle.begin();

	metricDialogVisible.value = false;
	snapshotLoading.value = true;
	loading.value = true;
	try {
		let snapshot = await getComparisonResult(id);

		if (!lifecycle.current(token)) return;
		if (
			!snapshot.request ||
			!snapshot.result ||
			!['STOCK', 'INDEX'].includes(snapshot.request.targetType) ||
			!Array.isArray(snapshot.request.rows) ||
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
		handledRouteSnapshotId = id;
		savedAt.value = snapshot.savedAt;
		executed.value = true;

		hydrate(copyAnalysis(snapshot.request));
		if (router.currentRoute && router.currentRoute.value.query.snapshotResultId !== id) {
			await router.replace({ query: { ...router.currentRoute.value.query, snapshotResultId: id } });
		}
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
function restoreRouteSnapshot() {
	if (route.name !== 'appComparing') return;
	const id = router.currentRoute?.value?.query?.snapshotResultId;
	if (typeof id !== 'string' || !id) {
		handledRouteSnapshotId = undefined;
		return;
	}
	if (id !== handledRouteSnapshotId) {
		handledRouteSnapshotId = id;
		loadSnapshot(id);
	}
}
watch(() => [route.name, router.currentRoute?.value?.query?.snapshotResultId], restoreRouteSnapshot);
onMounted(restoreRouteSnapshot);
onActivated(restoreRouteSnapshot);
onDeactivated(() => {
	if (snapshotLoading.value) handledRouteSnapshotId = undefined;
	lifecycle.cancel();
	snapshotLoading.value = false;
	loading.value = false;
});
onBeforeUnmount(() => {
	lifecycle.cancel();
});
</script>

<style scoped lang="scss">
.display-periods {
	display: flex;
	align-items: center;
	gap: 8px;
	margin-top: 10px;
}
.data-time {
	display: block;
	color: var(--el-text-color-secondary);
}
.analysis-page {
	min-width: 0;
}

.page-heading,
.result-header,
.type-section {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 12px;
}

.page-heading {
	margin-bottom: 18px;
	gap: 16px;
}

.page-heading > div:first-child {
	min-width: 0;
}

.page-heading h2 {
	margin: 0 0 6px;
	font-size: 20px;
}

.page-heading p {
	margin: 0;
	color: var(--el-text-color-secondary);
	font-size: 13px;
}

.comparison-layout {
	display: grid;
	grid-template-columns: minmax(320px, 360px) minmax(0, 1fr);
	gap: 20px;
	align-items: start;
}

.config-card,
.result-card {
	min-width: 0;
	border: 1px solid var(--el-border-color);
	border-radius: 8px;
	overflow: hidden;
}

.config-card :deep(.el-card__header),
.result-card :deep(.el-card__header) {
	padding: 14px 16px;
	border-bottom: 1px solid var(--el-border-color-lighter);
	background: var(--el-fill-color-lighter);
}

.config-card :deep(.el-card__body),
.result-card :deep(.el-card__body) {
	padding: 16px;
}

.config-section {
	min-width: 0;
	margin-bottom: 12px;
	padding: 14px;
	border: 1px solid var(--el-border-color-lighter);
	border-radius: 6px;
	background: var(--el-bg-color);
}

.config-section:last-of-type {
	margin-bottom: 0;
}

.section-title {
	margin-bottom: 10px;
	font-weight: 600;
}

.type-section {
	flex-wrap: wrap;
}

.type-section .section-title {
	margin: 0;
	flex-shrink: 0;
}

.search-row {
	display: flex;
	align-items: center;
	flex-wrap: wrap;
	gap: 8px;
	min-width: 0;
}

.search-row > :first-child {
	flex: 0 0 100%;
	width: 100%;
	min-width: 0;
}

.search-row :deep(.stock-search-box),
.as-of-time-section :deep(.el-date-editor),
.as-of-time-section :deep(.el-input) {
	width: 100%;
	min-width: 0;
}

.search-row :deep(.el-tag) {
	max-width: 100%;
	height: auto;
	min-height: 24px;
	white-space: normal;
}

.search-row :deep(.el-tag__content) {
	min-width: 0;
	overflow-wrap: anywhere;
}

.actions {
	margin-top: 16px;
	padding-top: 16px;
	border-top: 1px solid var(--el-border-color-lighter);
	text-align: right;
}

.actions :deep(.el-button) {
	width: 100%;
}

.result-header {
	flex-wrap: wrap;
}

.result-table {
	width: 100%;
}

small {
	color: var(--el-text-color-secondary);
}

@media (max-width: 1024px) {
	.comparison-layout {
		grid-template-columns: minmax(0, 1fr);
	}
}

@media (max-width: 640px) {
	.comparison-layout {
		gap: 14px;
	}

	.config-card :deep(.el-card__body),
	.result-card :deep(.el-card__body),
	.config-section {
		padding: 12px;
	}
}
</style>
