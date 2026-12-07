<template>
    <div class="condition-groups">
        <header class="groups-toolbar">
            <div>
                <strong>条件组{{ optional ? '（可选）' : '' }}</strong>
                <small>· {{ modelValue.length }} 组 / {{ totalConditions }} 项</small>
            </div>
            <div class="groups-tools">
                <el-select
                    :model-value="groupOperator"
                    style="width:200px"
                    @update:model-value="(value: 'AND' | 'OR') => emit('update:groupOperator', value)"
                >
                    <el-option value="AND" label="组间 AND（全部满足）" />
                    <el-option value="OR" label="组间 OR（至少一组满足）" />
                </el-select>
                <el-button @click="overview = !overview; expandedId = undefined">
                    {{ overview ? '返回编辑' : '全局概览' }}
                </el-button>
            </div>
        </header>
        <div class="groups-body" :class="{ 'overview-mode': overview }">
            <aside v-show="!overview" class="groups-sidebar">
                <div class="group-nav-list">
                    <button
                        v-for="(group, groupIndex) in modelValue"
                        :key="group.id || groupIndex"
                        type="button"
                        class="group-nav"
                        :class="{ active: activeIndex === groupIndex }"
                        :aria-pressed="activeIndex === groupIndex"
                        @click="selectGroup(groupIndex)"
                    >
                        <span>条件组 {{ groupIndex + 1 }}</span>
                        <small>{{ group.conditions.length }} 项</small>
                    </button>
                </div>
                <el-button @click="appendGroup">+ 添加条件组</el-button>
            </aside>
            <div class="groups-content">
                <el-empty v-if="!modelValue.length" :image-size="60" description="尚未添加条件组" />
                <!-- 保留各组编辑器实例；切换组时只改变可见性，维持原有能力加载行为。 -->
                <template v-for="(group, groupIndex) in modelValue" :key="group.id || groupIndex">
                    <div v-if="overview && groupIndex > 0" class="group-connector">
                        {{ groupOperator }}
                    </div>
                    <section v-show="overview || activeIndex === groupIndex" class="group">
                        <header class="group-header">
                            <strong>
                                条件组 {{ groupIndex + 1 }}
                                <small>· {{ group.conditions.length }} 项</small>
                            </strong>
                            <div v-if="!overview">
                                <el-button link type="primary" @click="openSelector(groupIndex)">+ 添加指标</el-button>
                                <el-button link type="danger" @click="removeGroup(groupIndex)">删除组</el-button>
                            </div>
                        </header>
                        <p v-if="!group.conditions.length">请添加指标条件</p>
                        <div v-for="(condition, index) in group.conditions" :key="condition.id" class="condition">
                            <div class="condition-line" :class="{ 'editing-line': !overview && expandedId === index }">
                                <small class="condition-no">{{ index + 1 }}</small>
                                <MetricConditionEditor
                                    :model-value="condition"
                                    :target-type="targetType"
                                    :compact="overview || activeIndex !== groupIndex || expandedId !== index"
                                    @update:model-value="(value) => setCondition(groupIndex, index, value)"
                                />
                                <div v-if="!overview" class="condition-actions">
                                    <el-button link type="primary" @click="toggleCondition(index)">
                                        {{ expandedId === index ? '完成' : '编辑' }}
                                    </el-button>
                                    <el-button link type="danger" @click="removeCondition(groupIndex, index)">
                                        删除
                                    </el-button>
                                </div>
                            </div>
                            <div v-if="index < group.conditions.length - 1" class="condition-connector">
                                <span>
                                </span>
                                <el-select
                                    v-if="!overview"
                                    :model-value="condition.nextOperator || 'AND'"
                                    size="small"
                                    style="width:110px"
                                    @update:model-value="(value: 'AND' | 'OR') => setCondition(groupIndex, index, { ...condition, nextOperator: value })"
                                >
                                    <el-option value="AND" label="并且 AND" />
                                    <el-option value="OR" label="或者 OR" />
                                </el-select>
                                <small v-else>{{ condition.nextOperator || 'AND' }}</small>
                                <span>
                                </span>
                            </div>
                        </div>
                    </section>
                </template>
            </div>
        </div>
        <footer class="groups-footer">组内 AND 优先于 OR；组间使用上方统一关系。</footer>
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
import { computed, ref, watch } from 'vue';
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
// 导航及展开状态仅用于界面展示，不写入条件组业务模型。
const activeIndex = ref(0);
const expandedId = ref<number | undefined>();
const overview = ref(false);
const totalConditions = computed(() => props.modelValue.reduce((n, group) => n + group.conditions.length, 0));

/** 切换当前条件组，并关闭上一组的就地编辑状态。 */
function selectGroup(index: number) {
    activeIndex.value = index;
    expandedId.value = undefined;
}

/** 同一时间仅展开当前组的一项条件，再次点击则收起。 */
function toggleCondition(id: number) {
    expandedId.value = expandedId.value === id ? undefined : id;
}
watch(() => props.modelValue.length, (length) => {
    activeIndex.value = Math.max(0, Math.min(activeIndex.value, length - 1));
});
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
    selectGroup(props.modelValue.length);
    save([...copy(), { id: crypto.randomUUID(), conditions: [] }]);
}
/** 删除组时关闭指标选择，防止选择结果写入其他组。 */
function removeGroup(index: number) {
    selectGroup(index > activeIndex.value ? activeIndex.value : Math.max(0, activeIndex.value - (index < activeIndex.value ? 1 : 0)));
    selectorOpen.value = false;
    const groups = copy();
    groups.splice(index, 1);
    save(groups);
}
/** 删除单一条件，并重新规范最后一项的连接符。 */
function removeCondition(group: number, index: number) {
    expandedId.value = undefined;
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
        selectGroup(0);
        overview.value = false;
    }
);
</script>

<style scoped>
.condition-groups {
    display: flex;
    flex-direction: column;
    height: 100%;
    min-height: 0;
    min-width: 0;
}

.groups-toolbar,.group-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    flex-wrap: wrap;
    padding: 8px 0;
}

.groups-toolbar {
    flex-shrink: 0;
    border-bottom: 1px solid var(--el-border-color-lighter);
}

.groups-tools {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
}

.groups-body {
    flex: 1;
    min-height: 0;
    display: grid;
    grid-template-columns: 180px minmax(0,1fr);
}

.groups-body.overview-mode {
    grid-template-columns: minmax(0,1fr);
}

.groups-sidebar {
    min-height: 0;
    display: flex;
    flex-direction: column;
    gap: 8px;
    padding: 10px 10px 10px 0;
    border-right: 1px solid var(--el-border-color-lighter);
}

.group-nav-list {
    flex: 1;
    min-height: 0;
    overflow: auto;
}

.group-nav {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 8px;
    width: 100%;
    border: 0;
    border-radius: 5px;
    background: transparent;
    color: var(--el-text-color-primary);
    padding: 11px 8px;
    text-align: left;
    cursor: pointer;
}

.group-nav.active {
    background: var(--el-color-primary-light-9);
    color: var(--el-color-primary);
    font-weight: 600;
}

.group-nav:hover {
    background: var(--el-fill-color-light);
}

.groups-content {
    min-height: 0;
    min-width: 0;
    overflow: auto;
    padding: 0 0 8px 12px;
    container-type: inline-size;
}

.group-header {
    position: sticky;
    top: 0;
    background: var(--el-bg-color);
    z-index: 1;
}

.condition-line {
    display: grid;
    grid-template-columns: 24px minmax(0,1fr) auto;
    align-items: center;
    gap: 8px;
    padding: 8px 0;
}

.condition-no {
    align-self: start;
    padding-top: 4px;
}

.condition-actions {
    display: flex;
    flex-wrap: wrap;
    gap: 5px;
}

.condition-actions :deep(.el-button) {
    margin: 0;
}

.editing-line {
    background: var(--el-fill-color-lighter);
    padding: 10px;
    border-radius: 6px;
    align-items: start;
}

.condition-connector {
    display: flex;
    align-items: center;
    gap: 8px;
    margin: 1px 0;
}

.condition-connector span {
    flex: 1;
    height: 1px;
    background: var(--el-border-color-lighter);
}

.group-connector {
    text-align: center;
    padding: 8px;
    background: var(--el-fill-color-lighter);
    color: var(--el-text-color-secondary);
    font-size: 12px;
}

.groups-footer {
    flex-shrink: 0;
    padding-top: 8px;
    border-top: 1px solid var(--el-border-color-lighter);
    font-size: 12px;
    color: var(--el-text-color-secondary);
}

small,p {
    font-size: 12px;
    color: var(--el-text-color-secondary);
}

@container (max-width:500px) {
    .condition-line {
        grid-template-columns: 20px minmax(0,1fr);
    }
    .condition-actions {
        grid-column: 2;
        justify-content: flex-end;
    }
}

@media (max-width:680px) {
    .groups-body {
        grid-template-columns: 115px minmax(0,1fr);
    }
    .group-nav {
        flex-wrap: wrap;
    }
}
</style>