<template>
  <div class="strategies layout-padding">
    <el-form-item label="本次受限操作授权密钥"
      ><el-input
        v-model="capability"
        type="password"
        autocomplete="off"
        placeholder="引用自定义模板时需要；仅保存在本页内存"
    /></el-form-item>
    <el-card shadow="never">
      <template #header><strong>策略身份与草稿</strong></template>
      <el-form inline @submit.prevent="search">
        <el-form-item label="关键词"
          ><el-input v-model="filters.keyword" maxlength="100"
        /></el-form-item>
        <el-form-item label="状态"
          ><el-select v-model="filters.status" clearable
            ><el-option label="启用" value="ACTIVE" /><el-option
              label="停用"
              value="INACTIVE" /></el-select
        ></el-form-item>
        <el-form-item label="模式"
          ><el-select v-model="filters.mode" clearable
            ><el-option label="阶段组合" value="STAGE" /><el-option
              label="完整模板"
              value="COMPLETE" /></el-select
        ></el-form-item>
        <el-form-item label="风格标签"
          ><el-input v-model="filters.styleTag" maxlength="40"
        /></el-form-item>
        <el-form-item label="方法标签"
          ><el-input v-model="filters.methodTag" maxlength="40"
        /></el-form-item>
        <el-form-item label="模板编码"
          ><el-input v-model="filters.templateCode" maxlength="64"
        /></el-form-item>
        <el-button :loading="loading" @click="search">查询</el-button
        ><el-button type="primary" :disabled="saving" @click="startNew">新建策略</el-button>
      </el-form>
      <el-alert v-if="listError" :title="listError" type="error" :closable="false" />
      <el-table :data="rows" row-key="id" v-loading="loading">
        <el-table-column prop="code" label="稳定编码" min-width="150" /><el-table-column
          prop="name"
          label="名称"
          min-width="160"
        />
        <el-table-column label="模式" width="120"
          ><template #default="{ row }">{{
            row.mode === 'STAGE' ? '四阶段组合' : '完整型'
          }}</template></el-table-column
        >
        <el-table-column label="状态" width="100"
          ><template #default="{ row }">{{
            row.status === 'ACTIVE' ? '启用' : '停用'
          }}</template></el-table-column
        >
        <el-table-column prop="revision" label="草稿修订" width="100" />
        <el-table-column label="操作" width="240"
          ><template #default="{ row }">
            <el-button link type="primary" :disabled="saving" @click="open(row.id)"
              >编辑草稿</el-button
            >
            <el-button link :disabled="saving" @click="copy(row)">复制</el-button>
            <el-button link :disabled="saving" @click="toggle(row)">{{
              row.status === 'ACTIVE' ? '停用' : '启用'
            }}</el-button>
          </template></el-table-column
        >
      </el-table>
      <el-pagination
        :current-page="pageNo"
        :page-size="20"
        :total="total"
        layout="prev, pager, next, total"
        @current-change="changePage"
      />
    </el-card>
    <el-alert v-if="catalogError" :title="catalogError" type="warning" :closable="false"
      ><el-button @click="loadTemplates">重新加载模板</el-button></el-alert
    >
    <el-alert v-if="detailError" :title="detailError" type="error" :closable="false" />
    <el-card v-if="editing" shadow="never" class="editor" v-loading="detailLoading">
      <template #header
        ><strong>{{
          source ? `${source.code} · 草稿修订 ${source.revision}` : '新建策略草稿'
        }}</strong></template
      >
      <el-form label-width="120px" :disabled="saving || detailLoading">
        <el-form-item label="策略编码"
          ><el-input v-model="form.code" maxlength="64" :disabled="!!source"
        /></el-form-item>
        <el-form-item label="名称"><el-input v-model="form.name" maxlength="100" /></el-form-item>
        <el-form-item label="说明"
          ><el-input v-model="form.description" type="textarea" maxlength="1000"
        /></el-form-item>
        <el-form-item label="投资风格标签"
          ><el-input v-model="styleText" placeholder="逗号分隔；只用于描述和筛选"
        /></el-form-item>
        <el-form-item label="投资方法标签"
          ><el-input v-model="methodText" placeholder="逗号分隔；只用于描述和筛选"
        /></el-form-item>
        <el-form-item label="配置模式"
          ><el-radio-group :model-value="draft.mode" @update:model-value="changeMode"
            ><el-radio label="STAGE">四阶段组合</el-radio
            ><el-radio label="COMPLETE">完整模板</el-radio></el-radio-group
          ></el-form-item
        >
        <section
          v-for="slot in slots"
          :key="`${draft.mode}:${slot}`"
          class="template-slot"
          :data-stage="slot"
        >
          <el-form-item :label="stageNames[slot]">
            <el-select
              :model-value="refKey(slot)"
              filterable
              placeholder="选择已登记明确版本"
              @update:model-value="(value) => chooseTemplate(slot, value)"
            >
              <el-option
                v-for="item in choices(slot)"
                :key="key(item)"
                :label="`${item.name} @ ${item.version}${
                  item.availability === 'UNAVAILABLE' ? '（不可用，原读）' : ''
                }`"
                :value="key(item)"
                :disabled="item.availability !== 'REFERENCEABLE'"
              />
            </el-select>
          </el-form-item>
          <template v-if="selectedTemplate(slot)">
            <p class="fixed-reference">
              固定模板 {{ refKey(slot) }} · 实现 {{ selectedTemplate(slot)?.implementationCode }}@{{
                selectedTemplate(slot)?.implementationVersion
              }}<br />摘要 {{ selectedTemplate(slot)?.implementationDigest }}
            </p>
            <el-alert
              v-if="selectedTemplate(slot)?.availability !== 'REFERENCEABLE'"
              :title="selectedTemplate(slot)?.diagnostic || '引用不可用；原草稿可读'"
              type="warning"
              :closable="false"
            />
            <StrategyParameterField
              v-for="definition in selectedTemplate(slot)?.parameters"
              :key="`${refKey(slot)}:${definition.code}`"
              :definition="definition"
              :model-value="reference(slot).values[definition.code]"
              @update:model-value="(value) => setValue(slot, definition.code, value)"
            />
            <el-collapse
              ><el-collapse-item title="查看完整只读定义及能力">
                <pre>{{ JSON.stringify(selectedTemplate(slot), null, 2) }}</pre>
              </el-collapse-item></el-collapse
            >
          </template>
        </section>
        <el-divider>事件周期</el-divider>
        <p>按交易日间隔配置逻辑周期，运行对象和执行安排在后续运行管理中配置。</p>
        <el-form-item
          v-for="event in supportedEvents"
          :key="event"
          :label="event === 'DECISION' ? '普通决策周期' : '退出风控周期'"
          :data-event="event"
        >
          <el-checkbox
            :model-value="!!draft.events?.[event]"
            @change="(filled) => setEvent(event, Boolean(filled))"
            >填写</el-checkbox
          >
          <el-input-number
            v-if="draft.events?.[event]"
            v-model="draft.events[event].interval"
            :min="1"
            :max="1000"
            :precision="0"
          /><span v-if="draft.events?.[event]">交易日</span>
          <span v-else class="muted">未填写，保存时提示</span>
        </el-form-item>
        <el-alert
          v-if="validation.length"
          :title="`待补齐：${validation.join('、')}`"
          type="warning"
          :closable="false"
        />
        <el-alert v-if="actionError" :title="actionError" type="error" :closable="false" />
        <el-form-item
          ><el-button type="primary" :loading="saving" @click="save">保存草稿</el-button
          ><el-button @click="cancel">关闭编辑</el-button></el-form-item
        >
      </el-form>
    </el-card>
    <StrategyHistory
      v-if="source && editing && !detailLoading"
      :key="source.id"
      :strategy="source"
      :capability="capability"
      @restored="loadDetail"
    />
    <el-alert v-if="!editing && actionError" :title="actionError" type="error" :closable="false" />
  </div>
</template>

<script setup lang="ts" name="strategies">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessageBox } from 'element-plus';
import {
  createStrategy,
  copyStrategy,
  getStrategy,
  listStrategies,
  setStrategyActive,
  updateStrategy,
} from '/@/api/strategy/strategyApi';
import { queryStrategyTemplates } from '/@/api/strategy/templateApi';
import StrategyParameterField from './StrategyParameterField.vue';
import StrategyHistory from './StrategyHistory.vue';
import type { StrategyDraft, StrategyDraftReference, StrategyView } from '/@/types/strategy';
import type { StrategyTemplateView } from '/@/types/strategyTemplate';

const capability = ref('');
const route = useRoute();
const router = useRouter();
const stageKeys = ['SELECTION', 'TIMING', 'POSITION', 'EXIT_RISK'];
const stageNames: Record<string, string> = {
  SELECTION: '标的选择',
  TIMING: '择时',
  POSITION: '仓位管理',
  EXIT_RISK: '退出风控',
  COMPLETE: '完整模板',
};
const rows = ref<StrategyView[]>([]);
const templates = ref<StrategyTemplateView[]>([]);
const loading = ref(false);
const saving = ref(false);
const editing = ref(false);
const detailLoading = ref(false);
const source = ref<StrategyView | null>(null);
const draft = ref<StrategyDraft>(emptyDraft('STAGE'));
const listError = ref('');
const catalogError = ref('');
const detailError = ref('');
const actionError = ref('');
const validation = ref<string[]>([]);
const pageNo = ref(1);
const total = ref(0);
const filters = reactive({
  keyword: '',
  status: '',
  mode: '',
  styleTag: '',
  methodTag: '',
  templateCode: '',
});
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
let listEpoch = 0;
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
  return typeof failure === 'object' && failure !== null && 'message' in failure
    ? String(failure.message)
    : String(failure);
}
/** List responses cannot overwrite a newer filter request. */
async function load(): Promise<void> {
  const epoch = ++listEpoch;
  loading.value = true;
  listError.value = '';
  try {
    const result = await listStrategies({
      ...Object.fromEntries(Object.entries(filters).filter(([, value]) => value)),
      pageNo: pageNo.value,
      pageSize: 20,
    });
    if (alive && epoch === listEpoch) {
      rows.value = result.records;
      total.value = result.total;
    }
  } catch (failure) {
    if (alive && epoch === listEpoch) listError.value = message(failure);
  } finally {
    if (alive && epoch === listEpoch) loading.value = false;
  }
}
function search(): void {
  pageNo.value = 1;
  void load();
}
function changePage(page: number): void {
  pageNo.value = page;
  void load();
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
async function startNew(): Promise<void> {
  ++detailEpoch;
  resetEditor();
  editing.value = true;
  const { id, ...query } = route.query;
  await router.replace({ query });
}
async function open(id: string): Promise<void> {
  await router.replace({ query: { ...route.query, id } });
}
/** Detail identity is anchored in the URL so a full reload reads the same raw draft. */
async function loadDetail(): Promise<void> {
  const epoch = ++detailEpoch;
  resetEditor();
  const id = typeof route.query.id === 'string' ? route.query.id : '';
  if (!id) {
    detailLoading.value = false;
    return;
  }
  editing.value = true;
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
async function cancel(): Promise<void> {
  ++detailEpoch;
  editing.value = false;
  const { id, ...query } = route.query;
  await router.replace({ query });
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
    if (!id) await open(result.id);
    await load();
  } catch (failure) {
    if (alive && epoch === detailEpoch) actionError.value = message(failure);
  } finally {
    if (alive) saving.value = false;
  }
}
async function copy(item: StrategyView): Promise<void> {
  const epoch = detailEpoch;
  let submitted = false;
  try {
    const { value } = await ElMessageBox.prompt('为副本填写新策略编码', '复制当前草稿', {
      inputPattern: /^[a-z][a-z0-9-]{0,63}$/,
      inputErrorMessage: '小写字母开头，最多64个字母、数字或连字符',
    });
    if (saving.value || !alive || epoch !== detailEpoch) return;
    saving.value = true;
    submitted = true;
    actionError.value = '';
    const result = await copyStrategy(
      item.id,
      {
        code: value,
        name: `${item.name.slice(0, 96)} 副本`,
      },
      capability.value,
    );
    if (alive && epoch === detailEpoch) {
      await open(result.id);
      await load();
    }
  } catch (failure) {
    if (alive && epoch === detailEpoch && failure !== 'cancel' && failure !== 'close')
      actionError.value = message(failure);
  } finally {
    if (alive && submitted) saving.value = false;
  }
}
async function toggle(item: StrategyView): Promise<void> {
  if (saving.value) return;
  saving.value = true;
  const epoch = detailEpoch;
  actionError.value = '';
  try {
    const result = await setStrategyActive(item.id, item.status !== 'ACTIVE');
    if (alive && epoch === detailEpoch && source.value?.id === item.id)
      source.value = { ...source.value, status: result.status };
    if (alive) await load();
  } catch (failure) {
    if (alive && epoch === detailEpoch) actionError.value = message(failure);
  } finally {
    if (alive) saving.value = false;
  }
}
watch(() => route.query.id, loadDetail, { immediate: true });
onMounted(() => {
  void load();
  void loadTemplates();
});
onBeforeUnmount(() => {
  alive = false;
  ++detailEpoch;
  ++listEpoch;
  ++catalogEpoch;
});
</script>

<style scoped>
.editor {
  margin-top: 20px;
}
.template-slot {
  margin: 16px 0;
  border-top: 1px solid var(--el-border-color);
  padding: 16px;
}
.fixed-reference {
  overflow-wrap: anywhere;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.muted {
  color: var(--el-text-color-secondary);
  margin-left: 12px;
}
.el-pagination {
  margin-top: 16px;
}
</style>
