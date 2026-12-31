<template>
  <component :is="modal ? ElDialog : ElCard" v-bind="containerProps" class="draft-shell">
    <template #header="header">
      <div class="draft-heading">
        <div>
          <h2 :id="modal ? header?.titleId : undefined" class="draft-title">{{ title }}</h2>
          <p v-if="source" class="draft-name">{{ source.name }}</p>
        </div>
        <el-tag v-if="source" :type="source.status === 'ACTIVE' ? 'success' : 'info'">{{
          source.status === 'ACTIVE' ? '启用' : '停用'
        }}</el-tag>
      </div>
    </template>

    <el-form
      class="draft-form"
      :class="{ 'draft-form--modal': modal }"
      label-position="top"
      :disabled="saving || detailLoading"
      v-loading="detailLoading"
      @submit.prevent
    >
      <div class="draft-content">
        <div class="credential-panel">
          <el-form-item label="操作密钥">
            <el-input
              :model-value="capability"
              type="password"
              autocomplete="off"
              placeholder="使用自定义模板时填写；仅在本页临时使用"
              @update:model-value="emit('update:capability', $event)"
            />
          </el-form-item>
        </div>
        <el-alert
          v-if="modal && catalogError"
          :title="catalogError"
          type="warning"
          :closable="false"
          class="section-alert"
        >
          <el-button @click="emit('reload-templates')">重新加载模板</el-button>
        </el-alert>

        <section class="draft-section">
          <h3><span class="section-number">01</span>基本信息</h3>
          <div class="identity-grid">
            <el-form-item label="策略编码">
              <el-input
                :model-value="form.code"
                maxlength="64"
                :disabled="!!source"
                @update:model-value="emit('update:form', { code: $event })"
              />
            </el-form-item>
            <el-form-item label="名称">
              <el-input
                :model-value="form.name"
                maxlength="100"
                @update:model-value="emit('update:form', { name: $event })"
              />
            </el-form-item>
            <el-form-item label="说明" class="full-width">
              <el-input
                :model-value="form.description"
                type="textarea"
                :rows="3"
                maxlength="1000"
                @update:model-value="emit('update:form', { description: $event })"
              />
            </el-form-item>
            <el-form-item label="投资风格标签">
              <el-input
                :model-value="styleText"
                placeholder="逗号分隔；只用于描述和筛选"
                @update:model-value="emit('update:styleText', $event)"
              />
            </el-form-item>
            <el-form-item label="投资方法标签">
              <el-input
                :model-value="methodText"
                placeholder="逗号分隔；只用于描述和筛选"
                @update:model-value="emit('update:methodText', $event)"
              />
            </el-form-item>
          </div>
        </section>

        <section class="draft-section configuration-section">
          <h3><span class="section-number">02</span>策略配置</h3>
          <el-form-item label="配置方式">
            <el-radio-group :model-value="draft.mode" @update:model-value="onModeChange">
              <el-radio label="STAGE">四阶段组合</el-radio>
              <el-radio label="COMPLETE">完整模板</el-radio>
            </el-radio-group>
          </el-form-item>
          <div class="template-grid">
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
                  placeholder="选择模板及版本"
                  @update:model-value="(value: string) => emit('choose-template', slot, value)"
                >
                  <el-option
                    v-for="item in choices(slot)"
                    :key="templateKey(item)"
                    :label="`${item.name} @ ${item.version}${
                      item.availability === 'UNAVAILABLE' ? '（不可用，仅供查看）' : ''
                    }`"
                    :value="templateKey(item)"
                    :disabled="item.availability !== 'REFERENCEABLE'"
                  />
                </el-select>
              </el-form-item>
              <template v-if="selectedTemplate(slot)">
                <p class="fixed-reference">
                  模板版本 {{ refKey(slot) }} · 关联实现
                  {{ selectedTemplate(slot)?.implementationCode }}@{{
                    selectedTemplate(slot)?.implementationVersion
                  }}<br />文件摘要 {{ selectedTemplate(slot)?.implementationDigest }}
                </p>
                <el-alert
                  v-if="selectedTemplate(slot)?.availability !== 'REFERENCEABLE'"
                  :title="selectedTemplate(slot)?.diagnostic || '引用不可用；原草稿可读'"
                  type="warning"
                  :closable="false"
                  class="section-alert"
                />
                <StrategyParameterField
                  v-for="definition in selectedTemplate(slot)?.parameters"
                  :key="`${refKey(slot)}:${definition.code}`"
                  :definition="definition"
                  :model-value="reference(slot).values[definition.code]"
                  @update:model-value="(value) => emit('set-value', slot, definition.code, value)"
                />
                <el-collapse>
                  <el-collapse-item title="查看模板定义">
                    <pre>{{ JSON.stringify(selectedTemplate(slot), null, 2) }}</pre>
                  </el-collapse-item>
                </el-collapse>
              </template>
            </section>
          </div>
        </section>

        <section class="draft-section">
          <h3><span class="section-number">03</span>决策周期</h3>
          <p class="section-description">
            设置每隔多少个交易日触发决策；运行对象和执行安排在运行管理中设置。
          </p>
          <el-form-item
            v-for="event in supportedEvents"
            :key="event"
            :label="event === 'DECISION' ? '常规决策周期' : '退出风控周期'"
            :data-event="event"
          >
            <div class="event-controls">
              <el-checkbox
                :model-value="!!draft.events?.[event]"
                @change="(filled: boolean) => emit('set-event', event, Boolean(filled))"
                >填写</el-checkbox
              >
              <template v-if="draft.events?.[event]">
                <el-input-number
                  :model-value="draft.events[event].interval"
                  :min="1"
                  :max="1000"
                  :precision="0"
                  @update:model-value="(value: number) => emit('set-event-interval', event, value)"
                />
                <span>交易日</span>
              </template>
              <span v-else class="muted">未填写，保存时提示</span>
            </div>
          </el-form-item>
        </section>
        <div v-if="validation.length || actionError" class="feedback">
          <el-alert
            v-if="validation.length"
            :title="`待补齐：${validation.join('、')}`"
            type="warning"
            :closable="false"
          />
          <el-alert v-if="actionError" :title="actionError" type="error" :closable="false" />
        </div>
      </div>

      <div class="draft-actions">
        <el-button :disabled="saving || detailLoading" @click="emit('cancel')">{{
          modal ? '取消' : '返回列表'
        }}</el-button>
        <el-button type="primary" :loading="saving" :disabled="detailLoading" @click="emit('save')"
          >保存草稿</el-button
        >
      </div>
    </el-form>
  </component>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { ElCard, ElDialog } from 'element-plus';
import StrategyParameterField from './StrategyParameterField.vue';
import type { StrategyDraft, StrategyDraftReference, StrategyView } from '/@/types/strategy';
import type { StrategyTemplateView } from '/@/types/strategyTemplate';

type DraftForm = { code: string; name: string; description: string };

const props = defineProps<{
  modal: boolean;
  source: StrategyView | null;
  form: DraftForm;
  draft: StrategyDraft;
  styleText: string;
  methodText: string;
  capability: string;
  slots: string[];
  stageNames: Record<string, string>;
  supportedEvents: string[];
  refKey: (slot: string) => string;
  reference: (slot: string) => StrategyDraftReference;
  selectedTemplate: (slot: string) => StrategyTemplateView | undefined;
  choices: (slot: string) => StrategyTemplateView[];
  templateKey: (item: { templateCode: string; version: string }) => string;
  validation: string[];
  actionError: string;
  catalogError: string;
  saving: boolean;
  detailLoading: boolean;
}>();

const emit = defineEmits<{
  (event: 'update:form', value: Partial<DraftForm>): void;
  (event: 'update:styleText', value: string): void;
  (event: 'update:methodText', value: string): void;
  (event: 'update:capability', value: string): void;
  (event: 'change-mode', value: 'STAGE' | 'COMPLETE'): void;
  (event: 'choose-template', slot: string, value: string): void;
  (event: 'set-value', slot: string, code: string, value: unknown): void;
  (event: 'set-event', name: string, filled: boolean): void;
  (event: 'set-event-interval', name: string, value: number | undefined): void;
  (event: 'reload-templates'): void;
  (event: 'save'): void;
  (event: 'cancel'): void;
}>();

const title = computed(() =>
  props.source ? `${props.source.code} · 草稿修订号 ${props.source.revision}` : '新建策略草稿',
);

// Creation uses a dialog; existing drafts use the same form on their own page.
const containerProps = computed(() =>
  props.modal
    ? {
        modelValue: true,
        title: title.value,
        width: 'min(880px, calc(100vw - 32px))',
        top: '5vh',
        appendToBody: true,
        closeOnClickModal: false,
        closeOnPressEscape: !props.saving && !props.detailLoading,
        showClose: !props.saving && !props.detailLoading,
        beforeClose: requestClose,
      }
    : { shadow: 'never' as const },
);

function requestClose(done: () => void): void {
  if (props.saving || props.detailLoading) return;
  done();
  emit('cancel');
}

function onModeChange(value: string | number | boolean | undefined): void {
  if (value === 'STAGE' || value === 'COMPLETE') emit('change-mode', value);
}
</script>

<style scoped>
.draft-shell {
  border-radius: 10px;
}
.draft-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
}
.draft-name {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  overflow-wrap: anywhere;
}
.draft-title {
  font-size: 17px;
  line-height: 1.5;
  font-weight: 600;
  color: var(--el-text-color-primary);
  margin: 0;
  overflow-wrap: anywhere;
}
.draft-content {
  min-width: 0;
}
.draft-form--modal .draft-content {
  max-height: 65vh;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding-right: 10px;
  scrollbar-gutter: stable;
}
.credential-panel {
  padding: 12px 16px;
  margin-bottom: 18px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}
.credential-panel :deep(.el-form-item) {
  margin-bottom: 0;
}
.draft-section + .draft-section {
  border-top: 1px solid var(--el-border-color-lighter);
  margin-top: 20px;
  padding-top: 20px;
}
.draft-section h3 {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  margin: 0 0 16px;
}
.section-number {
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  border-radius: 6px;
  padding: 4px 7px;
  font-size: 12px;
}
.template-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 420px), 1fr));
  gap: 16px;
  align-items: start;
}
.identity-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px 20px;
}
.identity-grid :deep(.el-form-item) {
  margin-bottom: 0;
  min-width: 0;
}
.full-width {
  grid-column: 1 / -1;
}
.template-slot {
  border: 1px solid var(--el-border-color-lighter);
  background: var(--el-fill-color-blank);
  padding: 16px;
  border-radius: 8px;
  min-width: 0;
}
.template-slot :deep(.el-select) {
  width: 100%;
}
.template-slot > :deep(.el-form-item:last-child) {
  margin-bottom: 0;
}
.fixed-reference {
  font-size: 12px;
  line-height: 1.75;
  color: var(--el-text-color-secondary);
  overflow-wrap: anywhere;
  margin: 0 0 16px;
  padding: 10px 12px;
  border-radius: 6px;
  background: var(--el-fill-color-light);
}
.section-alert {
  margin-bottom: 16px;
}
.section-description {
  color: var(--el-text-color-secondary);
  line-height: 1.65;
  margin: 0 0 16px;
  font-size: 13px;
}
.event-controls {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  column-gap: 12px;
  row-gap: 6px;
}
.event-controls :deep(.el-checkbox) {
  margin-right: 0;
}
.muted {
  color: var(--el-text-color-secondary);
}
pre {
  line-height: 1.65;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.feedback {
  display: grid;
  gap: 10px;
}
.draft-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
  position: sticky;
  bottom: -20px;
  z-index: 2;
  background: var(--el-bg-color);
  padding-bottom: 16px;
  margin-top: 18px;
  border-top: 1px solid var(--el-border-color-lighter);
  padding-top: 16px;
}
.draft-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
@media (max-width: 600px) {
  .section-number {
    color: var(--el-color-primary);
    background: var(--el-color-primary-light-9);
    border-radius: 6px;
    padding: 4px 7px;
    font-size: 12px;
  }
  .template-grid {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 420px), 1fr));
    gap: 16px;
    align-items: start;
  }
  .identity-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .draft-form--modal .draft-content {
    max-height: 60vh;
    padding-right: 4px;
  }
  .template-slot {
    padding: 12px;
  }
}
</style>
