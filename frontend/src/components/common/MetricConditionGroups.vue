<template>
	<div class="condition-groups">
		<div class="toolbar">
			<span>条件组{{ optional ? '（可选）' : '' }}</span>
			<el-select :model-value="groupOperator" style="width: 200px" @update:model-value="(value: 'AND' | 'OR') => emit('update:groupOperator', value)">
				<el-option value="AND" label="组间 AND（全部满足）" /><el-option value="OR" label="组间 OR（至少一组满足）" />
			</el-select>
		</div>
		<p>组内“And”优先于“Or”。</p>
		<section v-for="(group, groupIndex) in modelValue" :key="group.id || groupIndex" class="group">
			<div class="toolbar">
				<strong>条件组 {{ groupIndex + 1 }}</strong
				><el-button link @click="openSelector(groupIndex)">添加指标</el-button
				><el-button link type="danger" @click="removeGroup(groupIndex)">删除组</el-button>
			</div>
			<p v-if="!group.conditions.length">请添加指标条件</p>
			<div v-for="(condition, index) in group.conditions" :key="condition.id" class="condition">
				<MetricConditionEditor
					:model-value="condition"
					:target-type="targetType"
					@update:model-value="(value) => setCondition(groupIndex, index, value)"
				/>
				<el-button link type="danger" @click="removeCondition(groupIndex, index)">删除条件</el-button>
				<el-select
					v-if="index < group.conditions.length - 1"
					:model-value="condition.nextOperator || 'AND'"
					style="width: 120px"
					@update:model-value="(value: 'AND' | 'OR') => setCondition(groupIndex, index, { ...condition, nextOperator: value })"
				>
					<el-option value="AND" label="并且 AND" /><el-option value="OR" label="或者 OR" />
				</el-select>
			</div>
		</section>
		<el-button @click="appendGroup">添加条件组</el-button>
		<MetricSelector
			:key="targetType"
			:open="selectorOpen"
			:target-type="targetType"
			selection-mode="MULTIPLE"
			:selected-metric-codes="[]"
			@confirm="addMetrics"
			@cancel="selectorOpen = false"
		/>
	</div>
</template>
<script setup lang="ts">
import { ref, watch } from 'vue';
import MetricConditionEditor from './MetricConditionEditor.vue';
import MetricSelector from './MetricSelector.vue';
import { newTemporalCondition, type TemporalCondition } from '/@/types/metricAnalysis';
import type { TargetType } from '/@/types/targetScope';
interface Group {
	id?: string;
	conditions: TemporalCondition[];
}
const props = defineProps<{ modelValue: Group[]; groupOperator: 'AND' | 'OR'; targetType: TargetType; optional?: boolean }>();
const emit = defineEmits<{
	(e: 'update:modelValue', value: Group[]): void;
	(e: 'update:groupOperator', value: 'AND' | 'OR'): void;
	(e: 'metrics', value: any[]): void;
}>();
const selectorOpen = ref(false);
const selectedGroup = ref<Group>();
let selectedIndex = -1;
/** 复制条件容器，编辑时不直接修改父组件的数组。 */
function copy() {
	return props.modelValue.map((g) => ({ ...g, conditions: g.conditions.map((c) => ({ ...c })) }));
}
/** 末项不带连接符，组内条件仍保持用户原有顺序。 */
function save(groups: Group[]) {
	groups.forEach((g) =>
		g.conditions.forEach((c, i) => {
			c.nextOperator = i < g.conditions.length - 1 ? c.nextOperator || 'AND' : undefined;
		})
	);
	emit('update:modelValue', groups);
}
/** 新增独立条件组，排行可不建立条件组。 */
function appendGroup() {
	save([...copy(), { id: crypto.randomUUID(), conditions: [] }]);
}
/** 删除组时关闭指标选择，防止选择结果写入其他组。 */
function removeGroup(index: number) {
	selectorOpen.value = false;
	const groups = copy();
	groups.splice(index, 1);
	save(groups);
}
/** 删除单一条件，并重新规范最后一项的连接符。 */
function removeCondition(group: number, index: number) {
	const groups = copy();
	groups[group].conditions.splice(index, 1);
	save(groups);
}
/** 用完整条件替换对应位置，保留两侧表达式的身份。 */
function setCondition(group: number, index: number, condition: TemporalCondition) {
	const groups = copy();
	groups[group].conditions[index] = condition;
	save(groups);
}
/** 记录当前添加目标，允许同一指标建立多个独立条件。 */
function openSelector(index: number) {
	selectedIndex = index;
	selectedGroup.value = props.modelValue[index];
	selectorOpen.value = true;
}
/** 确认后只向当前有效目标组添加，空选不影响原条件。 */
function addMetrics(codes: string[], metrics: any[]) {
	if (
		!selectorOpen.value ||
		selectedIndex < 0 ||
		!props.modelValue[selectedIndex] ||
		(selectedGroup.value?.id && props.modelValue[selectedIndex].id !== selectedGroup.value.id)
	)
		return;
	const groups = copy();
	groups[selectedIndex].conditions.push(...codes.map(newTemporalCondition));
	save(groups);
	emit('metrics', metrics);
	selectorOpen.value = false;
}
watch(
	() => props.targetType,
	() => {
		selectorOpen.value = false;
		selectedIndex = -1;
	}
);
</script>
<style scoped>
.toolbar {
	display: flex;
	gap: 8px;
	align-items: center;
	flex-wrap: wrap;
}
.group {
	padding: 12px;
	border: 1px solid var(--el-border-color);
	margin: 12px 0;
	border-radius: 6px;
}
.condition {
	padding: 10px 0;
	border-top: 1px solid var(--el-border-color-lighter);
}
p {
	color: var(--el-text-color-secondary);
	font-size: 12px;
}
</style>
