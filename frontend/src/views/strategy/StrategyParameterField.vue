<template>
  <div class="parameter" :data-parameter="definition.code">
    <div class="parameter-title">
      <strong>{{ strategyText(definition.name) }}</strong
      ><code>{{ definition.code }}</code>
      <span>{{ declarationLabel(definition.type) }}{{ definition.required ? ' · 必填' : '' }}</span>
      <el-checkbox v-if="!itemMode" :model-value="modelValue !== undefined" @change="toggle"
        >填写</el-checkbox
      >
    </div>
    <p class="hint">
      {{ strategyText(definition.description) }}
      <span v-if="modelValue === undefined">未填写；{{ missingLabel }}</span>
    </p>
    <template v-if="modelValue !== undefined">
      <template v-if="definition.type === 'OBJECT'">
        <StrategyParameterField
          v-for="field in fields"
          :key="field.code"
          :definition="field"
          :model-value="objectValue[field.code]"
          @update:model-value="(value) => setField(field.code, value)"
        />
      </template>
      <template v-else-if="definition.type === 'LIST'">
        <div v-for="(item, index) in listValue" :key="index" class="list-item">
          <StrategyParameterField
            :definition="itemDefinition"
            :model-value="item"
            item-mode
            @update:model-value="(value) => setItem(index, value)"
          />
          <el-button size="small" type="danger" @click="removeItem(index)">删除条目</el-button>
        </div>
        <span v-if="!listValue.length">已填写空列表</span>
        <el-button
          size="small"
          :disabled="listValue.length >= Number(definition.maxLength ?? 1000)"
          @click="addItem"
          >添加条目</el-button
        >
      </template>
      <el-switch
        v-else-if="definition.type === 'BOOLEAN'"
        :model-value="modelValue === true"
        active-text="是"
        inactive-text="否"
        @update:model-value="emit('update:modelValue', $event)"
      />
      <el-select
        v-else-if="definition.type === 'ENUM'"
        :model-value="modelValue"
        @update:model-value="emit('update:modelValue', $event)"
      >
        <el-option v-for="option in options" :key="option" :label="option" :value="option" />
      </el-select>
      <el-input-number
        v-else-if="definition.type === 'INTEGER'"
        :model-value="Number(modelValue)"
        :precision="0"
        :min="Number(definition.min ?? -9007199254740991)"
        :max="Number(definition.max ?? 9007199254740991)"
        @update:model-value="emit('update:modelValue', $event)"
      />
      <template v-else>
        <el-input
          :model-value="String(modelValue)"
          :placeholder="definition.type === 'DECIMAL' ? '例如 0.25' : '输入文本；允许空值时可留空'"
          @update:model-value="emit('update:modelValue', $event)"
        />
        <template v-if="metricField"
          ><el-button size="small" @click="metricOpen = true">选择指标</el-button>
          <MetricSelector
            :open="metricOpen"
            selection-mode="SINGLE"
            :selected-metric-codes="
              typeof modelValue === 'string' && modelValue ? [modelValue] : []
            "
            @cancel="metricOpen = false"
            @confirm="selectMetric"
          />
        </template>
        <TargetSearchBox
          v-if="definition.code === 'target-code'"
          placeholder="或搜索已发布股票"
          @select="(target) => emit('update:modelValue', target.targetCode)"
        />
      </template>
    </template>
  </div>
</template>

<script setup lang="ts">
import { strategyText } from './strategyWording';
import { declarationLabel } from './implementationPresentation';
import { computed, ref } from 'vue';
import MetricSelector from '/@/components/common/MetricSelector.vue';
import TargetSearchBox from '/@/components/common/TargetSearchBox.vue';
import type { StrategyParameterDefinition } from '/@/types/strategyImplementation';

const props = defineProps<{
  definition: StrategyParameterDefinition;
  modelValue?: unknown;
  itemMode?: boolean;
}>();
const emit = defineEmits<{ (event: 'update:modelValue', value: unknown): void }>();
const metricOpen = ref(false);
const fields = computed(
  () => (props.definition.fields || []) as unknown as StrategyParameterDefinition[],
);
const options = computed(() => (props.definition.options || []) as string[]);
const itemDefinition = computed(
  () => props.definition.items as unknown as StrategyParameterDefinition,
);
const objectValue = computed(() =>
  props.modelValue && typeof props.modelValue === 'object' && !Array.isArray(props.modelValue)
    ? (props.modelValue as Record<string, unknown>)
    : {},
);
const listValue = computed(() => (Array.isArray(props.modelValue) ? props.modelValue : []));
const metricField = computed(() => ['metric-code', 'basis-metric'].includes(props.definition.code));
const missingLabel = computed(() =>
  props.definition.missingPolicy === 'DEFAULT'
    ? `默认值 ${JSON.stringify(props.definition.defaultValue)}（不写入草稿）`
    : props.definition.missingPolicy === 'OMIT'
    ? '不设置此项'
    : '保存时提示缺失',
);

/** Empty inputs are explicit values. The checkbox alone controls absence. */
function initial(definition: StrategyParameterDefinition): unknown {
  if (definition.type === 'OBJECT') return {};
  if (definition.type === 'LIST') return [];
  if (definition.type === 'BOOLEAN') return false;
  if (definition.type === 'INTEGER') return Number(definition.min ?? 0);
  if (definition.type === 'DECIMAL') return String(definition.min ?? '0');
  if (definition.type === 'ENUM') return ((definition.options as string[]) || [])[0] || '';
  return '';
}
function toggle(filled: boolean): void {
  emit('update:modelValue', filled ? initial(props.definition) : undefined);
}
function setField(code: string, value: unknown): void {
  const next = { ...objectValue.value };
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
  emit('update:modelValue', [...listValue.value, initial(itemDefinition.value)]);
}
function selectMetric(codes: string[]): void {
  if (codes.length) emit('update:modelValue', codes[0]);
  metricOpen.value = false;
}
</script>

<style scoped>
.parameter {
  border-left: 2px solid var(--el-border-color);
  padding: 10px 12px;
  margin: 8px 0;
  width: 100%;
}
.parameter-title {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
}
.hint {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  margin: 6px 0;
}
.list-item {
  margin: 10px 0;
  padding: 0 10px 10px;
  border: 1px solid var(--el-border-color);
}
.el-input {
  max-width: 540px;
}
.el-button {
  margin: 6px;
}
code {
  font-size: 12px;
}
</style>
