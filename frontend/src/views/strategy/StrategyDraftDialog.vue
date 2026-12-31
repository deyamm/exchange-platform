<template>
  <component
    :is="modal ? ElDialog : ElCard"
    v-bind="containerProps"
    class="draft-shell"
    :class="{ 'strategy-create-dialog': modal }"
  >
    <template #header="header">
      <div class="draft-heading">
        <div>
          <span class="eyebrow">{{ modal ? '创建策略' : '策略工作区' }}</span>
          <h2 :id="modal ? header?.titleId : undefined" class="draft-title">{{ title }}</h2>
          <p class="draft-name">{{ source ? source.name : '先建立草稿，再完善投资逻辑。' }}</p>
          <div v-if="source" class="identity-badges">
            <el-tag :type="source.status === 'ACTIVE' ? 'success' : 'info'" size="small">{{
              source.status === 'ACTIVE' ? '启用' : '停用'
            }}</el-tag>
            <span>{{ draft.mode === 'STAGE' ? '四阶段组合' : '完整模板' }}</span>
            <span v-if="dirty" class="unsaved">有未保存修改</span>
          </div>
        </div>
        <div v-if="source" class="heading-actions">
          <el-button :disabled="saving || detailLoading" @click="emit('open-history', 'history')"
            >历史版本</el-button
          >
          <el-button
            type="primary"
            plain
            :disabled="saving || detailLoading"
            @click="emit('open-history', 'publish')"
            >发布版本</el-button
          >
        </div>
      </div>
    </template>
    <el-form
      ref="formRef"
      :model="identityModel"
      :rules="rules"
      class="draft-form"
      :class="{ 'draft-form--modal': modal }"
      label-position="top"
      :disabled="saving || detailLoading"
      v-loading="detailLoading"
      @submit.prevent
    >
      <div class="draft-content">
        <el-alert
          v-if="catalogError && !modal"
          :title="catalogError"
          type="warning"
          :closable="false"
          ><el-button link @click="emit('reload-templates')">重新加载模板</el-button></el-alert
        >
        <section class="draft-section identity-section">
          <div v-if="!modal" class="section-heading">
            <span class="section-number">01</span>
            <div>
              <h3>基本信息</h3>
              <p>描述策略的目标与投资特征</p>
            </div>
          </div>
          <div class="identity-grid">
            <el-form-item label="策略编码" prop="code">
              <el-input
                :model-value="form.code"
                maxlength="64"
                :disabled="!!source"
                placeholder="小写字母开头，允许小写字母、数字、连字符，最多64位"
                @update:model-value="emit('update:form', { code: $event })"
              />
            </el-form-item>
            <el-form-item label="名称" prop="name"
              ><el-input
                :model-value="form.name"
                maxlength="100"
                placeholder="为策略起一个易辨识的名称"
                @update:model-value="emit('update:form', { name: $event })"
            /></el-form-item>
            <el-form-item label="说明" class="full-width"
              ><el-input
                :model-value="form.description"
                type="textarea"
                :rows="modal ? 2 : 2"
                maxlength="1000"
                placeholder="策略目标、适用场景或投资思路"
                @update:model-value="emit('update:form', { description: $event })"
            /></el-form-item>
            <el-form-item label="投资风格" prop="styleText"
              ><el-input
                :model-value="styleText"
                placeholder="如：价值、稳健；逗号分隔"
                @update:model-value="emit('update:styleText', $event)"
            /></el-form-item>
            <el-form-item label="投资方法" prop="methodText"
              ><el-input
                :model-value="methodText"
                placeholder="如：趋势、因子；逗号分隔"
                @update:model-value="emit('update:methodText', $event)"
            /></el-form-item>
          </div>
          <el-form-item v-if="modal" label="构建模式" required class="mode-field">
            <el-radio-group
              :model-value="draft.mode"
              class="mode-options"
              @update:model-value="onModeChange"
            >
              <el-radio label="STAGE" border
                ><span class="mode-label">四阶段组合</span
                ><span class="mode-description">分别配置选股、择时、仓位与风控</span></el-radio
              >
              <el-radio label="COMPLETE" border
                ><span class="mode-label">完整模板</span
                ><span class="mode-description">以一个完整模板承载投资逻辑</span></el-radio
              >
            </el-radio-group>
          </el-form-item>
          <p v-if="modal" class="creation-note">保存后为停用草稿；构建模式创建后固定。</p>
        </section>
        <div v-if="!modal" class="configuration-workspace">
          <section class="draft-section configuration-section">
            <div class="section-heading">
              <span class="section-number">02</span>
              <div>
                <h3>投资逻辑</h3>
                <p>
                  {{
                    draft.mode === 'STAGE'
                      ? '按阶段配置，形成完整的决策过程'
                      : '选择固定模板版本并填写参数'
                  }}
                </p>
              </div>
            </div>
            <el-tabs v-model="activeSlot" class="stage-tabs">
              <el-tab-pane v-for="slot in slots" :key="slot" :name="slot">
                <template #label
                  ><span class="stage-label"
                    >{{ stageNames[slot]
                    }}<i v-if="slotGaps(slot)" class="gap-count">{{ slotGaps(slot) }}</i></span
                  ></template
                >
                <section class="template-slot" :data-stage="slot">
                  <el-form-item label="模板及版本" required class="template-picker">
                    <el-select
                      :model-value="refKey(slot)"
                      filterable
                      placeholder="选择固定模板及版本"
                      @update:model-value="(value: string) => emit('choose-template', slot, value)"
                    >
                      <el-option
                        v-for="item in choices(slot)"
                        :key="templateKey(item)"
                        :label="`${item.name} @ ${item.version}${
                          item.availability === 'UNAVAILABLE' ? '（不可用）' : ''
                        }`"
                        :value="templateKey(item)"
                        :disabled="item.availability !== 'REFERENCEABLE'"
                      />
                    </el-select>
                  </el-form-item>
                  <template v-if="selectedTemplate(slot)">
                    <el-alert
                      v-if="selectedTemplate(slot)?.availability !== 'REFERENCEABLE'"
                      :title="selectedTemplate(slot)?.diagnostic || '引用不可用；原草稿可读'"
                      type="warning"
                      :closable="false"
                    />
                    <div class="parameters-panel">
                      <StrategyParameterField
                        v-for="definition in selectedTemplate(slot)?.parameters"
                        :key="`${refKey(slot)}:${definition.code}`"
                        :definition="definition"
                        :model-value="reference(slot)?.values[definition.code]"
                        :path="`${slot}.${definition.code}`"
                        :issues="issues"
                        :show-validation="showValidation"
                        @update:model-value="
                          (value) => emit('set-value', slot, definition.code, value)
                        "
                      />
                    </div>
                    <el-collapse class="template-evidence"
                      ><el-collapse-item title="模板定义与固定引用"
                        ><div class="fixed-reference">
                          {{ refKey(slot) }} · {{ selectedTemplate(slot)?.implementationCode }}@{{
                            selectedTemplate(slot)?.implementationVersion
                          }}
                        </div>
                        <pre>{{ JSON.stringify(selectedTemplate(slot), null, 2) }}</pre>
                      </el-collapse-item></el-collapse
                    >
                  </template>
                  <el-empty v-else :image-size="64" description="选择模板后，在此配置本阶段参数" />
                </section>
              </el-tab-pane>
            </el-tabs>
          </section>
          <aside class="configuration-aside">
            <section class="draft-section cadence-section">
              <div class="section-heading">
                <span class="section-number">03</span>
                <div>
                  <h3>决策周期</h3>
                  <p>按交易日设置触发间隔</p>
                </div>
              </div>
              <p v-if="!supportedEvents.length" class="muted">选择模板后显示支持的周期。</p>
              <el-form-item
                v-for="event in supportedEvents"
                :key="event"
                :label="event === 'DECISION' ? '常规决策周期' : '退出风控周期'"
                required
                :data-event="event"
              >
                <div class="event-controls">
                  <el-input-number
                    :model-value="draft.events?.[event]?.interval"
                    :min="1"
                    :max="1000"
                    :precision="0"
                    placeholder="未设置"
                    @update:model-value="(value) => emit('set-event-interval', event, value)"
                  /><span>交易日</span>
                </div>
                <span v-if="showValidation && !draft.events?.[event]" class="field-error"
                  >请补齐周期，补齐前无法发布</span
                >
              </el-form-item>
            </section>
            <section class="draft-section credential-panel">
              <h3>自定义模板授权</h3>
              <p class="muted">使用上传或开发端模板时填写</p>
              <el-input
                :model-value="capability"
                type="password"
                autocomplete="off"
                placeholder="操作密钥，仅本页临时使用"
                @update:model-value="emit('update:capability', $event)"
              />
            </section>
          </aside>
        </div>
        <div v-if="validation.length || actionError" class="feedback">
          <el-alert
            v-if="validation.length && !modal"
            :title="`还有 ${validation.length} 项待补齐，草稿可保存，补齐后再发布`"
            type="warning"
            :closable="false"
          />
          <el-alert v-if="actionError" :title="actionError" type="error" :closable="false" />
        </div>
      </div>
      <div class="draft-actions">
        <span v-if="!modal" class="save-status">{{
          dirty ? '修改尚未保存' : '当前草稿已保存'
        }}</span>
        <el-button @click="emit('cancel')">{{ modal ? '取消' : '返回列表' }}</el-button>
        <el-button v-if="source" :loading="saving" @click="emit('toggle-active')">{{
          source.status === 'ACTIVE' ? '停用策略' : '启用策略'
        }}</el-button>
        <el-button type="primary" :loading="saving" :disabled="detailLoading" @click="submit"
          >保存草稿</el-button
        >
      </div>
    </el-form>
  </component>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { ElCard, ElDialog } from 'element-plus';
import type { FormInstance, FormRules } from 'element-plus';
import StrategyParameterField from './StrategyParameterField.vue';
import type { ParameterIssue } from './strategyParameters';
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
  reference: (slot: string) => StrategyDraftReference | null;
  selectedTemplate: (slot: string) => StrategyTemplateView | undefined;
  choices: (slot: string) => StrategyTemplateView[];
  templateKey: (item: { templateCode: string; version: string }) => string;
  validation: string[];
  issues: ParameterIssue[];
  showValidation: boolean;
  dirty: boolean;
  actionError: string;
  catalogError: string;
  saving: boolean;
  detailLoading: boolean;
}>();
const emit = defineEmits<{
  (event: 'update:form', value: Partial<DraftForm>): void;
  (event: 'update:styleText' | 'update:methodText' | 'update:capability', value: string): void;
  (event: 'change-mode', value: 'STAGE' | 'COMPLETE'): void;
  (event: 'choose-template', slot: string, value: string): void;
  (event: 'set-value', slot: string, code: string, value: unknown): void;
  (event: 'set-event-interval', name: string, value: number | undefined): void;
  (event: 'open-history', mode: 'publish' | 'history'): void;
  (event: 'reload-templates' | 'save' | 'cancel' | 'toggle-active'): void;
}>();
const formRef = ref<FormInstance>();
const activeSlot = ref(props.slots[0]);
const identityModel = computed(() => ({
  ...props.form,
  styleText: props.styleText,
  methodText: props.methodText,
}));
const tagRule = {
  validator: (_rule: unknown, value: string, callback: (error?: Error) => void) => {
    const tags = value
      .split(/[,，]/)
      .map((tag) => tag.trim())
      .filter(Boolean);
    callback(
      tags.length > 20 || new Set(tags).size !== tags.length || tags.some((tag) => tag.length > 40)
        ? new Error('最多20个标签，每项不超过40字且不能重复')
        : undefined,
    );
  },
  trigger: 'blur',
};
const rules: FormRules = {
  code: [
    { required: true, message: '请填写策略编码', trigger: 'blur' },
    {
      pattern: /^[a-z][a-z0-9-]{0,63}$/,
      message: '小写字母开头，仅允许小写字母、数字和连字符，最多64位',
      trigger: 'blur',
    },
  ],
  name: [{ required: true, whitespace: true, message: '请填写策略名称', trigger: 'blur' }],
  styleText: [tagRule],
  methodText: [tagRule],
};
const title = computed(() =>
  props.source ? `${props.source.code} · 草稿修订号 ${props.source.revision}` : '新建策略草稿',
);
const containerProps = computed(() =>
  props.modal
    ? {
        modelValue: true,
        title: title.value,
        width: 'min(660px, calc(100vw - 32px))',
        top: '6vh',
        appendToBody: true,
        closeOnClickModal: false,
        closeOnPressEscape: !props.saving,
        showClose: !props.saving,
        beforeClose: requestClose,
      }
    : { shadow: 'never' as const },
);
function requestClose(done: () => void): void {
  if (!props.saving) {
    done();
    emit('cancel');
  }
}
function onModeChange(value: string | number | boolean | undefined): void {
  if (value === 'STAGE' || value === 'COMPLETE') emit('change-mode', value);
}
function slotGaps(slot: string): number {
  if (!props.reference(slot)) return 1;
  return new Set(
    props.issues.filter((issue) => issue.path.startsWith(`${slot}.`)).map((issue) => issue.path),
  ).size;
}
async function submit(): Promise<void> {
  if (await formRef.value?.validate().catch(() => false)) emit('save');
}
watch(
  () => props.slots.join(','),
  () => {
    activeSlot.value = props.slots[0];
  },
);
watch(
  () => props.issues,
  () => {
    if (!props.showValidation) return;
    const first = props.issues.find((issue) => !issue.missing);
    if (first) activeSlot.value = first.path.split('.')[0];
  },
);
</script>

<style scoped>
/* Teleported dialog roots do not inherit this component's scope attribute. */
:global(.strategy-create-dialog.el-dialog) {
  max-height: 88vh;
  max-height: 88dvh;
  display: flex;
  flex-direction: column;
  border-radius: 14px;
  overflow: hidden;
  margin-bottom: 0;
}
:global(.strategy-create-dialog .el-dialog__body) {
  overflow-y: auto;
  min-height: 0;
  padding-top: 8px;
}
:global(.strategy-create-dialog .el-dialog__header) {
  flex-shrink: 0;
}

.draft-shell {
  border-radius: 14px;
  border: 1px solid var(--el-border-color-lighter);
}
.draft-shell :deep(.el-card__header) {
  padding: 24px 28px;
  background: linear-gradient(
    115deg,
    var(--el-color-primary-light-9),
    var(--el-fill-color-blank) 70%
  );
}
.draft-shell :deep(.el-card__body) {
  padding: 0;
}
.draft-heading {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 20px;
}
.eyebrow {
  color: var(--el-color-primary);
  font-size: 12px;
  letter-spacing: 2px;
}
.draft-title {
  margin: 8px 0 0;
  font-size: 20px;
  color: var(--el-text-color-primary);
  overflow-wrap: anywhere;
}
.draft-name {
  margin: 6px 0 10px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.identity-badges,
.heading-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.identity-badges {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.unsaved {
  color: var(--el-color-warning-dark-2);
}
.draft-content {
  display: grid;
  gap: 22px;
  padding: 24px 28px;
}
.draft-section {
  min-width: 0;
}
.section-heading {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 20px;
}
.section-number {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  flex-shrink: 0;
  border-radius: 10px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 12px;
  font-weight: 600;
}
h3 {
  margin: 0;
  font-size: 15px;
  color: var(--el-text-color-primary);
}
.section-heading p {
  margin: 5px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.identity-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 24px;
}
.full-width {
  grid-column: 1 / -1;
}
.configuration-workspace {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 260px;
  gap: 24px;
  align-items: start;
  border-top: 1px solid var(--el-border-color-lighter);
  padding-top: 24px;
}
.configuration-aside {
  display: grid;
  gap: 18px;
}
.configuration-aside .draft-section {
  padding: 18px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  background: var(--el-fill-color-light);
}
.configuration-aside .section-heading {
  align-items: flex-start;
  gap: 8px;
}
.template-picker :deep(.el-select) {
  width: 100%;
  max-width: 560px;
}
.parameters-panel {
  padding: 0 4px;
}
.stage-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.gap-count {
  font-style: normal;
  font-size: 11px;
  background: var(--el-color-warning-light-9);
  color: var(--el-color-warning-dark-2);
  border-radius: 10px;
  padding: 0 6px;
  line-height: 18px;
}
.template-evidence {
  margin-top: 18px;
}
.template-evidence :deep(.el-collapse-item__header) {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.fixed-reference,
pre {
  overflow-wrap: anywhere;
  white-space: pre-wrap;
  font-size: 12px;
}
.event-controls {
  display: flex;
  align-items: center;
  gap: 8px;
}
.event-controls :deep(.el-input-number) {
  width: 150px;
  max-width: 100%;
}
.event-controls span {
  white-space: nowrap;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.muted,
.creation-note {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
}
.field-error {
  color: var(--el-color-danger);
  font-size: 12px;
}
.feedback {
  display: grid;
  gap: 10px;
}
.draft-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 10px;
  padding: 18px 28px;
  background: var(--el-fill-color-light);
  border-top: 1px solid var(--el-border-color-lighter);
  border-radius: 0 0 14px 14px;
}
.draft-actions :deep(.el-button + .el-button),
.heading-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}
.save-status {
  margin-right: auto;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.mode-options {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  width: 100%;
  gap: 12px;
}
.mode-options :deep(.el-radio) {
  height: auto;
  min-height: 76px;
  padding: 14px 12px;
  margin: 0;
  border-radius: 10px;
}
.mode-options :deep(.el-radio.is-checked) {
  background: var(--el-color-primary-light-9);
}
.mode-options :deep(.el-radio__label) {
  white-space: normal;
}
.mode-label,
.mode-description {
  display: block;
}
.mode-label {
  font-size: 14px;
  font-weight: 600;
}
.mode-description {
  margin-top: 6px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.5;
}
.draft-shell :deep(.el-dialog__body) {
  overflow-y: auto;
  min-height: 0;
}
.draft-form--modal .draft-content {
  padding: 8px 0 12px;
  gap: 0;
}
.draft-form--modal .draft-actions {
  padding: 16px 0 0;
  background: transparent;
}
.creation-note {
  margin: 0;
}
@media (max-width: 1100px) {
  .configuration-workspace {
    grid-template-columns: minmax(0, 1fr);
  }
  .configuration-aside {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 650px) {
  .draft-heading {
    align-items: flex-start;
    flex-direction: column;
  }
  .draft-content {
    padding: 18px 16px;
  }
  .draft-shell :deep(.el-card__header) {
    padding: 20px 16px;
  }
  .identity-grid,
  .configuration-aside,
  .mode-options {
    grid-template-columns: minmax(0, 1fr);
  }
  .draft-actions {
    padding: 14px 16px;
  }
  .save-status {
    flex-basis: 100%;
  }
}
</style>
