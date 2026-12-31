<template>
  <div class="strategy-draft-editor">
    <el-alert
      v-if="catalogError && !modal"
      :title="catalogError"
      type="warning"
      :closable="false"
      show-icon
    >
      <el-button @click="loadTemplates">重新加载模板</el-button>
    </el-alert>
    <el-alert v-if="detailError" :title="detailError" type="error" :closable="false" show-icon>
      <el-button @click="loadDetail">重新加载</el-button>
    </el-alert>
    <StrategyDraftDialog
      v-if="!detailError"
      :modal="modal"
      :source="source"
      :form="form"
      :draft="draft"
      v-model:style-text="styleText"
      v-model:method-text="methodText"
      v-model:capability="capability"
      :slots="slots"
      :stage-names="stageNames"
      :supported-events="supportedEvents"
      :ref-key="refKey"
      :reference="reference"
      :selected-template="selectedTemplate"
      :choices="choices"
      :template-key="key"
      :validation="validation"
      :action-error="actionError"
      :catalog-error="catalogError"
      :saving="saving"
      :detail-loading="detailLoading"
      @update:form="Object.assign(form, $event)"
      @change-mode="changeMode"
      @choose-template="chooseTemplate"
      @set-value="setValue"
      @set-event="setEvent"
      @set-event-interval="setEventInterval"
      @reload-templates="loadTemplates"
      @save="save"
      @cancel="emit('cancel')"
    />
    <StrategyHistory
      v-if="source && !detailLoading && !modal"
      :key="source.id"
      :strategy="source"
      :capability="capability"
      @restored="loadDetail"
    />
  </div>
</template>

<script setup lang="ts">
import { strategyText } from './strategyWording';
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { createStrategy, getStrategy, updateStrategy } from '/@/api/strategy/strategyApi';
import { queryStrategyTemplates } from '/@/api/strategy/templateApi';
import StrategyDraftDialog from './StrategyDraftDialog.vue';
import StrategyHistory from './StrategyHistory.vue';
import type { StrategyDraft, StrategyDraftReference, StrategyView } from '/@/types/strategy';
import type { StrategyTemplateView } from '/@/types/strategyTemplate';

/** Editor lifetime owns raw draft values and credentials; the page owns navigation. */
const props = withDefaults(
  defineProps<{ strategyId?: string; modal?: boolean; initialCapability?: string }>(),
  {
    strategyId: '',
    modal: false,
    initialCapability: '',
  },
);
const emit = defineEmits<{
  (event: 'saved', value: StrategyView): void;
  (event: 'cancel'): void;
}>();
const capability = ref(props.initialCapability);
const stageKeys = ['SELECTION', 'TIMING', 'POSITION', 'EXIT_RISK'];
const stageNames: Record<string, string> = {
  SELECTION: '标的选择',
  TIMING: '择时',
  POSITION: '仓位管理',
  EXIT_RISK: '退出风控',
  COMPLETE: '完整模板',
};
const templates = ref<StrategyTemplateView[]>([]);
const saving = ref(false);
const detailLoading = ref(false);
const source = ref<StrategyView | null>(null);
const draft = ref<StrategyDraft>(emptyDraft('STAGE'));
const catalogError = ref('');
const detailError = ref('');
const actionError = ref('');
const validation = ref<string[]>([]);
const styleText = ref('');
const methodText = ref('');
const form = reactive({ code: '', name: '', description: '' });
const slots = computed(() => (draft.value.mode === 'STAGE' ? stageKeys : ['COMPLETE']));
const supportedEvents = computed(() =>
  [
    ...new Set(
      slots.value.flatMap(
        (slot) => (selectedTemplate(slot)?.capabilities.events as string[]) || [],
      ),
    ),
  ].sort(),
);
let alive = true;
let detailEpoch = 0;
let catalogEpoch = 0;

/** Fixed versions and user values are independent; new identities start without implicit defaults. */
function emptyReference(): StrategyDraftReference {
  return { templateCode: '', version: '', values: {} };
}
function emptyDraft(mode: 'STAGE' | 'COMPLETE'): StrategyDraft {
  return mode === 'STAGE'
    ? {
        mode,
        stages: Object.fromEntries(stageKeys.map((stage) => [stage, emptyReference()])),
        events: {},
      }
    : { mode, template: emptyReference(), events: {} };
}
function key(item: { templateCode: string; version: string }): string {
  return `${item.templateCode}@${item.version}`;
}
function reference(slot: string): StrategyDraftReference {
  return draft.value.mode === 'STAGE' ? draft.value.stages[slot] : draft.value.template;
}
function refKey(slot: string): string {
  const item = reference(slot);
  return item.templateCode ? key(item) : '';
}
function selectedTemplate(slot: string): StrategyTemplateView | undefined {
  const selected = templates.value.find((item) => key(item) === refKey(slot));
  return (
    selected ||
    Object.values(source.value?.references || {}).find((item) => key(item) === refKey(slot))
  );
}
function choices(slot: string): StrategyTemplateView[] {
  const available = templates.value.filter((item) =>
    slot === 'COMPLETE' ? item.kind === 'COMPLETE' : item.stage === slot,
  );
  const original = selectedTemplate(slot);
  return original && !available.some((item) => key(item) === key(original))
    ? [original, ...available]
    : available;
}
function chooseTemplate(slot: string, identity: string): void {
  if (refKey(slot) === identity) return;
  const template = templates.value.find((item) => key(item) === identity);
  if (!template || template.availability !== 'REFERENCEABLE') return;
  const next = { templateCode: template.templateCode, version: template.version, values: {} };
  if (draft.value.mode === 'STAGE') draft.value.stages[slot] = next;
  else draft.value.template = next;
  pruneEvents();
}
function setValue(slot: string, code: string, value: unknown): void {
  const values = reference(slot).values;
  if (value === undefined) delete values[code];
  else values[code] = value;
}
function setEvent(event: string, filled: boolean): void {
  if (!draft.value.events) draft.value.events = {};
  if (filled) draft.value.events[event] = { unit: 'TRADING_DAY', interval: 1 };
  else delete draft.value.events[event];
}
function setEventInterval(event: string, interval: number | undefined): void {
  // Element Plus may emit undefined when its input is cleared, just as the original v-model did.
  if (draft.value.events?.[event]) {
    const entry = draft.value.events[event];
    Object.assign(entry, { interval });
  }
}
function pruneEvents(): void {
  for (const event of Object.keys(draft.value.events || {}))
    if (!supportedEvents.value.includes(event)) delete draft.value.events![event];
}
function changeMode(value: 'STAGE' | 'COMPLETE'): void {
  if (draft.value.mode !== value) {
    draft.value = emptyDraft(value);
    validation.value = [];
  }
}
function message(failure: unknown): string {
  return strategyText(
    typeof failure === 'object' && failure !== null && 'message' in failure
      ? String(failure.message)
      : String(failure),
  );
}
/** All registered fixed versions are retrieved in bounded pages; failed catalog loading leaves existing draft intact. */
async function loadTemplates(): Promise<void> {
  const epoch = ++catalogEpoch;
  catalogError.value = '';
  try {
    const result: StrategyTemplateView[] = [];
    for (let page = 1; ; page++) {
      const batch = await queryStrategyTemplates({ pageNo: page, pageSize: 100 });
      result.push(...batch.records);
      if (result.length >= batch.total || !batch.records.length) break;
    }
    if (alive && epoch === catalogEpoch) templates.value = result;
  } catch (failure) {
    if (alive && epoch === catalogEpoch)
      catalogError.value = `模板目录加载失败：${message(failure)}`;
  }
}
function resetEditor(): void {
  source.value = null;
  form.code = '';
  form.name = '';
  form.description = '';
  styleText.value = '';
  methodText.value = '';
  draft.value = emptyDraft('STAGE');
  validation.value = [];
  actionError.value = '';
  detailError.value = '';
}
/** Detail identity is anchored in the URL so a full reload reads the same raw draft. */
async function loadDetail(): Promise<void> {
  const epoch = ++detailEpoch;
  resetEditor();
  saving.value = false;
  const id = props.strategyId;
  if (!id) {
    detailLoading.value = false;
    return;
  }
  detailLoading.value = true;
  try {
    const result = await getStrategy(id);
    if (!alive || epoch !== detailEpoch) return;
    source.value = result;
    Object.assign(form, { code: result.code, name: result.name, description: result.description });
    styleText.value = result.styleTags.join(',');
    methodText.value = result.methodTags.join(',');
    draft.value = JSON.parse(JSON.stringify(result.draft));
    validation.value = result.validation;
  } catch (failure) {
    if (alive && epoch === detailEpoch) detailError.value = message(failure);
  } finally {
    if (alive && epoch === detailEpoch) detailLoading.value = false;
  }
}
function tags(text: string): string[] {
  return text
    .split(/[,，]/)
    .map((tag) => tag.trim())
    .filter(Boolean);
}
/** Mutations capture both epoch and identity; late responses never replace a newer edit session. */
async function save(): Promise<void> {
  if (saving.value) return;
  const epoch = detailEpoch;
  const id = source.value?.id;
  const payload = {
    ...form,
    styleTags: tags(styleText.value),
    methodTags: tags(methodText.value),
    draft: JSON.parse(JSON.stringify(draft.value)),
    expectedRevision: source.value?.revision,
  };
  saving.value = true;
  actionError.value = '';
  try {
    const result = id
      ? await updateStrategy(id, payload, capability.value)
      : await createStrategy(payload, capability.value);
    if (!alive || epoch !== detailEpoch) return;
    source.value = result;
    validation.value = result.validation;
    emit('saved', result);
  } catch (failure) {
    if (alive && epoch === detailEpoch) actionError.value = message(failure);
  } finally {
    if (alive && epoch === detailEpoch) saving.value = false;
  }
}
watch(() => props.strategyId, loadDetail, { immediate: true });
onMounted(() => {
  void loadTemplates();
});
onBeforeUnmount(() => {
  alive = false;
  ++detailEpoch;
  ++catalogEpoch;
});
</script>

<style scoped>
.strategy-draft-editor {
  display: grid;
  gap: 20px;
  min-width: 0;
}
</style>
