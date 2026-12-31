<template>
  <div v-loading="loading" class="template-detail detail">
    <el-card v-if="detailError" shadow="never">
      <el-result icon="error" title="详情加载失败" :sub-title="detailError">
        <template #extra>
          <el-button type="primary" @click="loadDetail">重新加载</el-button>
        </template>
      </el-result>
    </el-card>
    <el-card v-else-if="!detail" shadow="never">
      <el-empty :description="loading ? '正在加载模板详情…' : '未找到模板版本'" />
    </el-card>
    <template v-else>
      <el-card shadow="never" class="overview-card">
        <div class="overview-heading">
          <div>
            <div class="eyebrow">版本概览</div>
            <h2>{{ detail.name }}</h2>
            <div class="identity">{{ templateIdentity(detail) }}</div>
          </div>
          <div class="status-tags">
            <el-tag
              :type="detail.availability === 'REFERENCEABLE' ? 'success' : 'warning'"
              size="large"
            >
              {{ detail.availability === 'REFERENCEABLE' ? '可引用' : '不可用' }}
            </el-tag>
            <el-tag type="info" effect="plain">{{
              sources[detail.source] || detail.source
            }}</el-tag>
            <el-tag effect="plain">{{ templateKind(detail) }}</el-tag>
            <el-tag v-if="detail.stage" effect="plain">{{
              stages[detail.stage] || detail.stage
            }}</el-tag>
          </div>
        </div>
        <p class="description">{{ detail.description || '暂无说明' }}</p>
        <el-descriptions :column="1" border>
          <el-descriptions-item label="关联实现">
            <router-link
              :to="{
                path: '/strategy-implementations/detail',
                query: { code: detail.implementationCode, version: detail.implementationVersion },
              }"
            >
              {{ detail.implementationCode }}@{{ detail.implementationVersion }}
            </router-link>
          </el-descriptions-item>
          <el-descriptions-item label="登记时间">{{
            detail.createdAt || '未记录'
          }}</el-descriptions-item>
        </el-descriptions>
        <el-collapse class="technical-details">
          <el-collapse-item title="文件摘要（SHA-256）" name="digest">
            <code>{{ detail.implementationDigest }}</code>
          </el-collapse-item>
        </el-collapse>
      </el-card>

      <el-card shadow="never" class="capabilities-card">
        <template #header><h3>适用范围</h3></template>
        <el-descriptions :column="1" border>
          <el-descriptions-item label="运行环境">{{
            capabilityText('environments')
          }}</el-descriptions-item>
          <el-descriptions-item label="触发事件">{{
            capabilityText('events')
          }}</el-descriptions-item>
          <el-descriptions-item label="资产类型">{{
            capabilityText('assetTypes')
          }}</el-descriptions-item>
        </el-descriptions>
        <el-collapse class="technical-details">
          <el-collapse-item title="完整声明与依赖" name="capabilities">
            <pre>{{ JSON.stringify(detail.capabilities, null, 2) }}</pre>
          </el-collapse-item>
        </el-collapse>
      </el-card>

      <el-card shadow="never" class="parameters-card">
        <template #header>
          <div class="section-heading">
            <h3>
              参数定义 <span class="count">{{ detail.parameters.length }} 项</span>
            </h3>
            <el-tag type="info" effect="plain">只读</el-tag>
          </div>
        </template>
        <el-table :data="detail.parameters" row-key="code" empty-text="此模板无需配置参数">
          <el-table-column label="参数" min-width="200">
            <template #default="{ row }">
              <div class="parameter-name">{{ strategyText(row.name) }}</div>
              <div class="secondary-text">{{ row.code }}</div>
            </template>
          </el-table-column>
          <el-table-column label="类型" min-width="90">
            <template #default="{ row }">{{ declarationLabel(row.type) }}</template>
          </el-table-column>
          <el-table-column label="必填" width="75">
            <template #default="{ row }">{{ row.required ? '是' : '否' }}</template>
          </el-table-column>
          <el-table-column label="未填写时" min-width="125">
            <template #default="{ row }">{{ declarationLabel(row.missingPolicy) }}</template>
          </el-table-column>
          <el-table-column label="默认值" min-width="160">
            <template #default="{ row }"
              ><code>{{ defaultValue(row) }}</code></template
            >
          </el-table-column>
          <el-table-column label="说明" min-width="250">
            <template #default="{ row }">{{ strategyText(row.description) }}</template>
          </el-table-column>
        </el-table>
        <el-collapse class="technical-details">
          <el-collapse-item title="完整参数规则" name="parameters">
            <pre>{{ JSON.stringify(detail.parameters, null, 2) }}</pre>
          </el-collapse-item>
        </el-collapse>
      </el-card>

      <el-card shadow="never" class="check-card">
        <template #header><h3>版本检查</h3></template>
        <el-alert
          :title="detail.diagnostic"
          :type="detail.availability === 'REFERENCEABLE' ? 'success' : 'warning'"
          :closable="false"
          show-icon
        />
        <p class="secondary-text check-description">检查关联实现及其声明是否与此模板一致。</p>
        <el-form label-position="top" class="capability-form" @submit.prevent="recheck">
          <el-form-item label="操作密钥">
            <el-input
              v-model="capability"
              type="password"
              autocomplete="off"
              placeholder="执行检查时填写"
            />
          </el-form-item>
          <el-button type="primary" :loading="checking" :disabled="loading" native-type="submit"
            >重新检查</el-button
          >
        </el-form>
        <el-alert
          v-if="actionError"
          :title="actionError"
          type="error"
          :closable="false"
          show-icon
        />
      </el-card>
    </template>
  </div>
</template>

<script setup lang="ts">
import { strategyText } from './strategyWording';
import { onBeforeUnmount, ref, watch } from 'vue';
import { checkStrategyTemplate, getStrategyTemplate } from '/@/api/strategy/templateApi';
import type { StrategyTemplateView } from '/@/types/strategyTemplate';
import type { StrategyParameterDefinition } from '/@/types/strategyImplementation';
import {
  declarationLabel,
  failureMessage,
  implementationSources as sources,
  implementationStages as stages,
} from './implementationPresentation';
import { templateIdentity, templateKind } from './templatePresentation';

/** 可独立使用的只读模板详情，加载与检查均隔离版本切换后的迟到响应。 */
const props = defineProps<{ templateCode: string; version: string }>();
const detail = ref<StrategyTemplateView | null>(null);
const loading = ref(false);
const checking = ref(false);
const capability = ref('');
const detailError = ref('');
const actionError = ref('');
let active = true;
let epoch = 0;

/** 已知枚举显示中文；未知或未来声明仍保留原值。 */
function capabilityText(key: string): string {
  const value = detail.value?.capabilities[key];
  if (!Array.isArray(value) || value.length === 0) return '未声明';
  return value
    .map((item) => (typeof item === 'string' ? declarationLabel(item) : JSON.stringify(item)))
    .join(' / ');
}

/** 以字段是否存在判断默认值，保留 false、0、空串及 null。 */
function defaultValue(parameter: StrategyParameterDefinition): string {
  return Object.prototype.hasOwnProperty.call(parameter, 'defaultValue')
    ? JSON.stringify(parameter.defaultValue) ?? '未声明'
    : '未声明';
}

/** 切换或重试先清空旧版本和密钥；缺少定位信息时不发请求。 */
async function loadDetail(): Promise<void> {
  const current = ++epoch;
  detail.value = null;
  detailError.value = '';
  actionError.value = '';
  capability.value = '';
  checking.value = false;
  loading.value = false;
  if (!props.templateCode || !props.version) {
    detailError.value = '缺少模板编码或版本';
    return;
  }
  loading.value = true;
  try {
    const result = await getStrategyTemplate({
      templateCode: props.templateCode,
      version: props.version,
    });
    if (active && current === epoch) detail.value = result;
  } catch (failure) {
    if (active && current === epoch) detailError.value = failureMessage(failure);
  } finally {
    if (active && current === epoch) loading.value = false;
  }
}

/** 检查只更新当前版本的可用状态，失败时保留原定义供重试。 */
async function recheck(): Promise<void> {
  if (!detail.value || checking.value || loading.value) return;
  const current = epoch;
  const original = detail.value;
  checking.value = true;
  actionError.value = '';
  try {
    const result = await checkStrategyTemplate(original, capability.value);
    if (active && current === epoch) detail.value = result;
  } catch (failure) {
    if (active && current === epoch) actionError.value = failureMessage(failure);
  } finally {
    if (active && current === epoch) checking.value = false;
  }
}

watch(() => [props.templateCode, props.version], loadDetail, { immediate: true });
onBeforeUnmount(() => {
  active = false;
  epoch++;
  capability.value = '';
});
</script>

<style scoped>
.template-detail {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-width: 0;
}
.template-detail > .el-card {
  flex-shrink: 0;
  border-radius: 10px;
}
.overview-card {
  border-top: 3px solid var(--el-color-primary);
}
.overview-heading,
.section-heading,
.status-tags {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.eyebrow,
.secondary-text,
.count {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  line-height: 1.6;
}
h2 {
  margin: 8px 0;
  font-size: 23px;
  color: var(--el-text-color-primary);
}
h3 {
  margin: 0;
  font-size: 16px;
}
.count {
  margin-left: 8px;
  font-weight: normal;
}
.identity {
  font-family: monospace;
  color: var(--el-text-color-secondary);
}
.description {
  margin: 20px 0;
  color: var(--el-text-color-regular);
  line-height: 1.7;
}
.parameter-name {
  font-weight: 500;
}
.technical-details {
  margin-top: 16px;
  border-bottom: 0;
}
.capability-form {
  display: flex;
  align-items: flex-end;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}
.capability-form .el-form-item {
  flex: 0 1 340px;
  min-width: 0;
  margin-bottom: 0;
}
.check-description {
  margin: 12px 0 16px;
}
pre {
  margin: 0;
  padding: 16px;
  border-radius: 6px;
  background: var(--el-fill-color-light);
  white-space: pre-wrap;
}
pre,
code,
.identity,
.description,
.secondary-text,
.template-detail :deep(.el-descriptions__body) {
  overflow-wrap: anywhere;
}
.template-detail :deep(.el-descriptions__table) {
  table-layout: fixed;
}
.template-detail :deep(.el-descriptions__label) {
  width: 110px;
}
a {
  color: var(--el-color-primary);
}
@media (max-width: 600px) {
  .overview-heading {
    align-items: flex-start;
  }
  .template-detail :deep(.el-card__body),
  .template-detail :deep(.el-card__header) {
    padding: 16px;
  }
  .capability-form .el-form-item {
    flex-basis: 100%;
  }
}
</style>
