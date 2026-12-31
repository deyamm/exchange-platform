<template>
  <div
    class="parameter"
    :class="{
      'parameter--object': definition.type === 'OBJECT',
      'parameter--list': definition.type === 'LIST',
      'has-error': error,
    }"
    :data-parameter="definition.code"
    :data-path="path"
  >
    <div class="parameter-title">
      <label
        ><sup v-if="definition.required || definition.missingPolicy === 'REJECT'" class="required"
          >*</sup
        >{{ strategyText(definition.name) }}</label
      >
      <el-tooltip
        v-if="definition.description"
        :content="strategyText(definition.description)"
        placement="top"
        :show-after="300"
      >
        <el-icon class="field-info" tabindex="0" :aria-label="strategyText(definition.description)"
          ><InfoFilled
        /></el-icon>
      </el-tooltip>
      <el-button
        v-if="!itemMode && modelValue !== undefined"
        link
        size="small"
        class="reset-value"
        @click="emit('update:modelValue', undefined)"
        >{{ definition.missingPolicy === 'DEFAULT' ? '恢复默认' : '取消设置' }}</el-button
      >
    </div>
    <div v-if="definition.type === 'OBJECT'" class="object-fields">
      <StrategyParameterField
        v-for="field in fields"
        :key="field.code"
        :definition="field"
        :model-value="objectValue[field.code]"
        :path="`${path}.${field.code}`"
        :issues="issues"
        :show-validation="showValidation"
        @update:model-value="(value) => setField(field.code, value)"
      />
    </div>
    <div v-else-if="definition.type === 'LIST'" class="list-editor">
      <div
        v-for="(item, index) in listValue"
        :key="index"
        class="list-item"
        :class="{ 'list-item--object': itemDefinition.type === 'OBJECT' }"
      >
        <span class="item-number">{{ index + 1 }}</span>
        <StrategyParameterField
          :definition="itemDefinition"
          :model-value="item"
          item-mode
          :path="`${path}[${index}]`"
          :issues="issues"
          :show-validation="showValidation"
          @update:model-value="(value) => setItem(index, value)"
        />
        <el-button
          :icon="Delete"
          circle
          plain
          type="danger"
          size="small"
          aria-label="删除条目"
          title="删除条目"
          @click="removeItem(index)"
        />
      </div>
      <div class="list-toolbar">
        <el-button
          :icon="Plus"
          circle
          plain
          type="primary"
          size="small"
          aria-label="添加条目"
          title="添加条目"
          :disabled="listValue.length >= Number(definition.maxLength ?? 1000)"
          @click="addItem"
        />
        <span class="muted">{{
          modelValue === undefined ? defaultHint : `共 ${listValue.length} 项`
        }}</span>
        <el-button
          v-if="modelValue === undefined && defaultList.length"
          link
          size="small"
          @click="emit('update:modelValue', [])"
          >设为空列表</el-button
        >
      </div>
    </div>
    <div v-else class="scalar-controls">
      <el-select
        v-if="definition.type === 'BOOLEAN'"
        :model-value="modelValue"
        :placeholder="placeholder"
        clearable
        :aria-label="strategyText(definition.name)"
        @update:model-value="selectValue"
      >
        <el-option label="是" :value="true" /><el-option label="否" :value="false" />
      </el-select>
      <el-select
        v-else-if="definition.type === 'ENUM'"
        :model-value="modelValue"
        :placeholder="placeholder"
        clearable
        :aria-label="strategyText(definition.name)"
        @update:model-value="selectValue"
      >
        <el-option v-for="option in options" :key="option" :label="option" :value="option" />
      </el-select>
      <el-input-number
        v-else-if="definition.type === 'INTEGER'"
        :model-value="typeof modelValue === 'number' ? modelValue : undefined"
        :placeholder="placeholder"
        :precision="0"
        :min="Number(definition.min ?? -9007199254740991)"
        :max="Number(definition.max ?? 9007199254740991)"
        :aria-label="strategyText(definition.name)"
        @update:model-value="numberValue"
      />
      <template v-else>
        <el-input
          :model-value="modelValue === undefined || modelValue === null ? '' : String(modelValue)"
          :placeholder="placeholder"
          :aria-label="strategyText(definition.name)"
          @update:model-value="emit('update:modelValue', $event)"
        />
        <el-button v-if="metricField" plain @click="metricOpen = true">选择指标</el-button>
        <MetricSelector
          v-if="metricField"
          :open="metricOpen"
          selection-mode="SINGLE"
          :selected-metric-codes="typeof modelValue === 'string' && modelValue ? [modelValue] : []"
          @cancel="metricOpen = false"
          @confirm="selectMetric"
        />
        <TargetSearchBox
          v-if="definition.code === 'target-code'"
          placeholder="搜索股票"
          @select="(target) => emit('update:modelValue', target.targetCode)"
        />
      </template>
    </div>
    <span v-if="definition.type === 'OBJECT' && modelValue === undefined" class="muted">{{
      defaultHint
    }}</span>
    <p v-if="error" class="field-error" role="alert">{{ error }}</p>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { Delete, Plus, InfoFilled } from '@element-plus/icons-vue';
import { strategyText } from '/@/utils/strategyWording';
import { emptyParameter } from '/@/utils/strategyParameters';
import type { ParameterIssue } from '/@/types/strategy';
import MetricSelector from '/@/components/common/MetricSelector.vue';
import TargetSearchBox from '/@/components/common/TargetSearchBox.vue';
import type { StrategyParameterDefinition } from '/@/types/strategyImplementation';

/** Rendering never emits defaults; only explicit edits replace raw values. */
const props = withDefaults(
  defineProps<{
    definition: StrategyParameterDefinition;
    modelValue?: unknown;
    itemMode?: boolean;
    path?: string;
    issues?: ParameterIssue[];
    showValidation?: boolean;
  }>(),
  { path: '', issues: () => [], showValidation: false },
);
const emit = defineEmits<{ (event: 'update:modelValue', value: unknown): void }>();
const metricOpen = ref(false);
const fields = computed(
  () => (props.definition.fields || []) as unknown as StrategyParameterDefinition[],
);
const options = computed(() => (props.definition.options || []) as string[]);
const itemDefinition = computed(
  () => props.definition.items as unknown as StrategyParameterDefinition,
);
const defaultValue = computed(() =>
  props.definition.missingPolicy === 'DEFAULT' ? props.definition.defaultValue : undefined,
);
const objectValue = computed(() => {
  const value = props.modelValue;
  return value && typeof value === 'object' && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : {};
});
const listValue = computed(() => (Array.isArray(props.modelValue) ? props.modelValue : []));
const defaultList = computed(() => (Array.isArray(defaultValue.value) ? defaultValue.value : []));
const metricField = computed(() => ['metric-code', 'basis-metric'].includes(props.definition.code));
const defaultHint = computed(() =>
  props.definition.missingPolicy === 'DEFAULT'
    ? `默认：${JSON.stringify(props.definition.defaultValue)}`
    : '未设置',
);
const placeholder = computed(() =>
  props.definition.missingPolicy === 'DEFAULT'
    ? defaultHint.value
    : props.definition.type === 'DECIMAL'
    ? '例如 0.25'
    : '请输入或选择',
);
const error = computed(() =>
  props.showValidation ? props.issues.find((issue) => issue.path === props.path)?.message : '',
);

function selectValue(value: unknown): void {
  emit('update:modelValue', value === '' || value === null ? undefined : value);
}
function numberValue(value: number | undefined): void {
  emit('update:modelValue', value === null ? undefined : value);
}
/** Editing a default container first copies its full effective content, preserving untouched siblings. */
function setField(code: string, value: unknown): void {
  const defaults = defaultValue.value;
  const base =
    props.modelValue === undefined &&
    defaults &&
    typeof defaults === 'object' &&
    !Array.isArray(defaults)
      ? defaults
      : objectValue.value;
  const next: Record<string, unknown> = { ...base };
  if (value === undefined) delete next[code];
  else next[code] = value;
  emit('update:modelValue', next);
}
function setItem(index: number, value: unknown): void {
  const next = [...listValue.value];
  next[index] = value;
  emit('update:modelValue', next);
}
function removeItem(index: number): void {
  emit(
    'update:modelValue',
    listValue.value.filter((_, item) => item !== index),
  );
}
function addItem(): void {
  const base = props.modelValue === undefined ? defaultList.value : listValue.value;
  emit('update:modelValue', [...base, emptyParameter(itemDefinition.value)]);
}
function selectMetric(codes: string[]): void {
  if (codes.length) emit('update:modelValue', codes[0]);
  metricOpen.value = false;
}
</script>

<style scoped>
.parameter {
  min-width: 0;
  padding: 14px 0;
}
.parameter + .parameter {
  border-top: 1px solid var(--el-border-color-extra-light);
}
.parameter-title {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 24px;
  margin-bottom: 8px;
}
.parameter-title label {
  font-size: 13px;
  font-weight: 500;
  color: var(--el-text-color-primary);
}
.required {
  color: var(--el-color-danger);
  margin-right: 4px;
}
.field-info {
  color: var(--el-text-color-placeholder);
  cursor: help;
}
.reset-value {
  margin-left: auto;
  color: var(--el-text-color-secondary);
}
.scalar-controls {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.scalar-controls > .el-input,
.scalar-controls > .el-select {
  width: min(100%, 340px);
}
.scalar-controls > .el-input-number {
  width: 220px;
  max-width: 100%;
}
.object-fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 220px), 1fr));
  column-gap: 16px;
  border-left: 2px solid var(--el-color-primary-light-7);
  padding-left: 16px;
}
.object-fields > .parameter {
  border-top: 0;
}
.object-fields > .parameter--object,
.object-fields > .parameter--list {
  grid-column: 1 / -1;
}
.list-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  margin-bottom: 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background: var(--el-fill-color-blank);
}
.list-item > .parameter {
  flex: 1;
  padding: 0;
  border: 0;
}
.list-item > .el-button {
  flex-shrink: 0;
  margin-top: 28px;
}
.item-number {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
  padding-top: 32px;
}
.list-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 32px;
}
.muted {
  color: var(--el-text-color-placeholder);
  font-size: 12px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.field-error {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--el-color-danger);
}
.has-error > .scalar-controls :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}
@media (max-width: 600px) {
  .object-fields {
    padding-left: 10px;
  }
  .list-item {
    padding: 8px;
    gap: 6px;
  }
  .item-number {
    display: none;
  }
}
</style>
