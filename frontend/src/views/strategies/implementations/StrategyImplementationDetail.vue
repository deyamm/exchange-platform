<template>
  <div v-loading="detailLoading" class="implementation-detail detail">
    <el-card v-if="detailError" shadow="never">
      <el-result icon="error" title="详情加载失败" :sub-title="detailError">
        <template #extra
          ><el-button type="primary" @click="loadDetail">重新加载</el-button></template
        >
      </el-result>
    </el-card>
    <el-card v-else-if="!detail" shadow="never">
      <el-empty :description="detailLoading ? '正在加载版本详情…' : '未找到实现版本'" />
    </el-card>
    <template v-else>
      <el-card shadow="never" class="overview-card">
        <div class="overview-heading">
          <div>
            <div class="eyebrow">版本概览</div>
            <h2>{{ detail.name }}</h2>
            <div class="identity">{{ identityKey(detail) }}</div>
          </div>
          <div class="status-tags">
            <el-tag
              :type="detail.artifactStatus === 'PRESENT' ? 'success' : 'warning'"
              size="large"
              >{{ statusLabel(detail.artifactStatus) }}</el-tag
            >
            <el-tag type="info" effect="plain" size="large">{{
              sources[detail.source] || detail.source
            }}</el-tag>
            <el-tag effect="plain" size="large">{{ kindLabel(detail) }}</el-tag>
          </div>
        </div>
        <el-descriptions :column="1" border class="summary">
          <el-descriptions-item label="实现标识">{{ identityKey(detail) }}</el-descriptions-item>
          <el-descriptions-item label="登记时间"
            >{{ detail.createdAt }}（上海时间）</el-descriptions-item
          >
          <el-descriptions-item label="运行条件">{{
            detail.artifactStatus === 'CLEANED'
              ? '代码已清理，不可执行'
              : '以已发布版本和运行准入检查为准'
          }}</el-descriptions-item>
          <el-descriptions-item label="适用环境">{{
            detail.declaration.environments.map(declarationLabel).join(' / ') || '未声明'
          }}</el-descriptions-item>
          <el-descriptions-item label="响应事件">{{
            detail.declaration.events.map(declarationLabel).join(' / ') || '未声明'
          }}</el-descriptions-item>
          <el-descriptions-item label="资产类型">{{
            detail.declaration.assetTypes.map(declarationLabel).join(' / ') || '未声明'
          }}</el-descriptions-item>
        </el-descriptions>
        <el-collapse class="technical-details">
          <el-collapse-item title="文件校验与接口约定" name="technical">
            <el-descriptions :column="1" border>
              <el-descriptions-item label="文件摘要（SHA-256）"
                ><code>{{ detail.digest }}</code></el-descriptions-item
              >
              <el-descriptions-item label="协议版本">{{
                detail.declaration.protocolVersion
              }}</el-descriptions-item>
              <el-descriptions-item label="输入格式">{{
                detail.declaration.inputContract
              }}</el-descriptions-item>
              <el-descriptions-item label="输出格式">{{
                detail.declaration.outputContract
              }}</el-descriptions-item>
            </el-descriptions>
          </el-collapse-item>
        </el-collapse>
      </el-card>

      <el-card shadow="never">
        <template #header>
          <div class="section-heading">
            <h3>参数定义</h3>
            <span class="hint">共 {{ detail.declaration.parameters.length }} 项 · 只读</span>
          </div>
        </template>
        <el-table
          :data="detail.declaration.parameters"
          row-key="code"
          stripe
          empty-text="此版本无需配置参数"
        >
          <el-table-column label="参数名称" min-width="160">
            <template #default="{ row }">{{ strategyText(row.name) }}</template>
          </el-table-column>
          <el-table-column prop="code" label="编码" min-width="170" show-overflow-tooltip />
          <el-table-column label="类型" width="100"
            ><template #default="{ row }">{{
              declarationLabel(row.type)
            }}</template></el-table-column
          >
          <el-table-column label="必填" width="80"
            ><template #default="{ row }">{{
              row.required ? '是' : '否'
            }}</template></el-table-column
          >
          <el-table-column label="未填处理" min-width="130"
            ><template #default="{ row }">{{
              declarationLabel(row.missingPolicy)
            }}</template></el-table-column
          >
          <el-table-column label="默认值" min-width="160"
            ><template #default="{ row }">{{
              Object.prototype.hasOwnProperty.call(row, 'defaultValue')
                ? JSON.stringify(row.defaultValue)
                : '未声明'
            }}</template></el-table-column
          >
        </el-table>
        <el-collapse class="technical-details">
          <el-collapse-item title="完整声明与参数约束" name="definition">
            <pre>{{ JSON.stringify(detail.declaration, null, 2) }}</pre>
          </el-collapse-item>
        </el-collapse>
      </el-card>

      <el-card shadow="never" class="checks-card">
        <template #header>
          <div class="section-heading">
            <h3>检查记录</h3>
            <el-button
              type="primary"
              :loading="saving"
              :disabled="detailLoading || detail.artifactStatus === 'CLEANED'"
              @click="recheck"
              >重新检查</el-button
            >
          </div>
        </template>
        <p class="hint section-note">
          检查文件、声明及运行依赖；检查通过不代表已满足正式运行条件。
        </p>
        <el-alert
          v-if="actionError"
          :title="actionError"
          type="error"
          :closable="false"
          show-icon
        />
        <div class="check-grid">
          <section class="check-summary">
            <h4>登记时检查</h4>
            <div class="check-row">
              <span>声明检查</span
              ><strong>{{ statusLabel(detail.registrationCheck.declarationStatus) }}</strong>
            </div>
            <div class="check-row">
              <span>文件检查</span
              ><strong>{{ statusLabel(detail.registrationCheck.artifactStatus) }}</strong>
            </div>
            <div class="check-row">
              <span>运行依赖</span
              ><strong>{{ statusLabel(detail.registrationCheck.dependencyStatus) }}</strong>
            </div>
            <p class="hint">{{ detail.registrationCheck.checkedAt }}（上海时间）</p>
          </section>
          <section class="check-summary">
            <h4>最近检查</h4>
            <div class="check-row">
              <span>声明检查</span
              ><strong>{{ statusLabel(detail.latestCheck?.declarationStatus) }}</strong>
            </div>
            <div class="check-row">
              <span>文件检查</span
              ><strong>{{ statusLabel(detail.latestCheck?.artifactStatus) }}</strong>
            </div>
            <div class="check-row">
              <span>运行依赖</span
              ><strong>{{ statusLabel(detail.latestCheck?.dependencyStatus) }}</strong>
            </div>
            <p class="hint">
              {{
                detail.latestCheck
                  ? `${detail.latestCheck.checkedAt}（上海时间）`
                  : '尚未进行重新检查'
              }}
            </p>
          </section>
        </div>
        <el-collapse class="technical-details">
          <el-collapse-item title="登记时检查问题" name="registration-diagnostics">
            <el-table
              :data="detail.registrationCheck.diagnostics"
              empty-text="登记时未记录检查问题"
            >
              <el-table-column prop="code" label="问题编码" min-width="180" />
              <el-table-column prop="path" label="位置" min-width="150" />
              <el-table-column prop="message" label="原因" min-width="240" />
            </el-table>
          </el-collapse-item>
        </el-collapse>
        <el-table
          :data="detail.latestCheck?.diagnostics || []"
          :empty-text="detail.latestCheck ? '最近检查未记录问题' : '尚无最近检查记录'"
        >
          <el-table-column prop="code" label="问题编码" min-width="180" />
          <el-table-column prop="path" label="位置" min-width="150" />
          <el-table-column prop="message" label="原因" min-width="240" />
        </el-table>
      </el-card>

      <el-card shadow="never" class="files-card">
        <template #header><h3>文件操作</h3></template>
        <el-form label-position="top" class="capability-form" @submit.prevent>
          <el-form-item label="操作密钥"
            ><el-input
              v-model="capability"
              type="password"
              show-password
              autocomplete="off"
              placeholder="用于自定义检查、文件读取及清理，仅在当前页面保留"
          /></el-form-item>
        </el-form>
        <div class="file-actions">
          <el-button
            :loading="contentLoading"
            :disabled="detail.artifactStatus === 'CLEANED'"
            @click="readContent(false)"
            >查看源文件</el-button
          >
          <el-button
            :disabled="contentLoading || detail.artifactStatus === 'CLEANED'"
            @click="readContent(true)"
            >下载源文件</el-button
          >
        </div>
        <el-alert
          v-if="contentError"
          :title="contentError"
          type="error"
          :closable="false"
          show-icon
        />
        <pre v-if="originalContent" class="source-content">{{ originalContent }}</pre>
        <el-collapse class="cleanup-section">
          <el-collapse-item title="代码文件清理" name="cleanup">
            <StrategyArtifactCleanup
              :identity="detail"
              :capability="capability"
              :detail-epoch="detailEpoch"
              @cleaned="cleaned"
            />
          </el-collapse-item>
        </el-collapse>
      </el-card>
    </template>
  </div>
</template>

<script setup lang="ts">
import { strategyText } from '/@/utils/strategyWording';
import { onBeforeUnmount, ref, watch } from 'vue';
import {
  checkStrategyImplementation,
  getStrategyContent,
  getStrategyImplementation,
} from '/@/api/strategy/implementationApi';
import type { StrategyImplementationView } from '/@/types/strategyImplementation';
import StrategyArtifactCleanup from './StrategyArtifactCleanup.vue';
import {
  declarationLabel,
  failureMessage,
  identityKey,
  implementationSources as sources,
  kindLabel,
  statusLabel,
} from '/@/utils/strategyCatalog';

/** 独立版本详情组件：页面只需提供编码和版本，不依赖列表数据。 */
const props = defineProps<{ implementationCode: string; version: string }>();
const detail = ref<StrategyImplementationView | null>(null);
const detailLoading = ref(false);
const detailError = ref('');
const actionError = ref('');
const saving = ref(false);
const capability = ref('');
const originalContent = ref('');
const contentError = ref('');
const contentLoading = ref(false);
const detailEpoch = ref(0);
let active = true;
let contentEpoch = 0;
let checkEpoch = 0;

/** 切换或刷新标识时立即清空旧内容，迟到请求不能跨版本提交。 */
async function loadDetail(): Promise<void> {
  const epoch = ++detailEpoch.value;
  contentEpoch++;
  checkEpoch++;
  detail.value = null;
  originalContent.value = '';
  contentError.value = '';
  contentLoading.value = false;
  detailError.value = '';
  actionError.value = '';
  saving.value = false;
  detailLoading.value = false;
  if (!props.implementationCode || !props.version) {
    detailError.value = '缺少实现编码或版本，请从版本列表重新进入';
    return;
  }
  detailLoading.value = true;
  try {
    const result = await getStrategyImplementation({
      implementationCode: props.implementationCode,
      version: props.version,
    });
    if (active && epoch === detailEpoch.value) detail.value = result;
  } catch (failure) {
    if (active && epoch === detailEpoch.value) detailError.value = failureMessage(failure);
  } finally {
    if (active && epoch === detailEpoch.value) detailLoading.value = false;
  }
}

/** 重新检查只更新当前版本；登记时的记录由后端保留。 */
async function recheck(): Promise<void> {
  if (!detail.value || saving.value || detail.value.artifactStatus === 'CLEANED') return;
  const epoch = detailEpoch.value;
  const token = ++checkEpoch;
  const original = detail.value;
  saving.value = true;
  actionError.value = '';
  try {
    const result = await checkStrategyImplementation(original, capability.value);
    if (active && epoch === detailEpoch.value && token === checkEpoch) {
      detail.value = result;
      if (result.artifactStatus !== 'PRESENT') {
        contentEpoch++;
        originalContent.value = '';
        contentLoading.value = false;
      }
    }
  } catch (failure) {
    if (active && epoch === detailEpoch.value && token === checkEpoch)
      actionError.value = failureMessage(failure);
  } finally {
    if (active && epoch === detailEpoch.value && token === checkEpoch) saving.value = false;
  }
}

/** 清理提交或响应不明时都丢弃缓存原文，再查询原版本事实。 */
async function cleaned(epoch: number, uncertain = false): Promise<void> {
  if (!active || epoch !== detailEpoch.value) return;
  await loadDetail();
  if (active && epoch + 1 === detailEpoch.value && uncertain) {
    actionError.value = '清理结果未确认，请核对刷新后的文件状态';
  }
}

/** 原文件始终按完整标识读取；下载前再次核对请求是否有效。 */
async function readContent(download: boolean): Promise<void> {
  if (!detail.value || contentLoading.value || detail.value.artifactStatus === 'CLEANED') return;
  const original = detail.value;
  const epoch = detailEpoch.value;
  const token = ++contentEpoch;
  contentLoading.value = true;
  contentError.value = '';
  try {
    const blob = await getStrategyContent(original, capability.value);
    const text = download ? '' : await blob.text();
    if (!active || epoch !== detailEpoch.value || token !== contentEpoch) return;
    if (download) {
      const url = URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.download = `${identityKey(original)}.${original.source === 'BUILTIN' ? 'json' : 'py'}`;
      link.click();
      URL.revokeObjectURL(url);
    } else {
      originalContent.value = text;
    }
  } catch (failure) {
    if (active && epoch === detailEpoch.value && token === contentEpoch)
      contentError.value = failureMessage(failure);
  } finally {
    if (active && epoch === detailEpoch.value && token === contentEpoch)
      contentLoading.value = false;
  }
}

watch(
  () => [props.implementationCode, props.version],
  () => {
    capability.value = '';
    void loadDetail();
  },
  { immediate: true },
);
watch(
  capability,
  () => {
    contentEpoch++;
    checkEpoch++;
    originalContent.value = '';
    contentError.value = '';
    contentLoading.value = false;
    saving.value = false;
    actionError.value = '';
  },
  { flush: 'sync' },
);
onBeforeUnmount(() => {
  active = false;
  capability.value = '';
  originalContent.value = '';
  detailEpoch.value++;
  contentEpoch++;
  checkEpoch++;
});
</script>

<style scoped>
.implementation-detail {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-height: 260px;
}
.el-card {
  flex-shrink: 0;
  border-radius: 12px;
}
.overview-heading,
.section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
.overview-heading {
  align-items: flex-start;
  padding-bottom: 24px;
  flex-wrap: wrap;
}
.eyebrow {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  margin-bottom: 10px;
}
h2 {
  font-size: 23px;
  margin: 0 0 10px;
  overflow-wrap: anywhere;
}
h3 {
  font-size: 17px;
  margin: 0;
}
h4 {
  font-size: 15px;
  margin: 0 0 18px;
}
.identity,
code {
  font-family: var(--el-font-family);
  overflow-wrap: anywhere;
}
.identity {
  color: var(--el-text-color-secondary);
}
.status-tags {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.summary :deep(.el-descriptions__label) {
  width: 130px;
}
.summary :deep(.el-descriptions__content) {
  overflow-wrap: anywhere;
}
.technical-details {
  margin-top: 20px;
}
.hint {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  line-height: 1.6;
}
.section-note {
  margin: 0 0 18px;
}
.check-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 18px;
  margin: 18px 0;
}
.check-summary {
  padding: 20px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
  background: var(--el-fill-color-extra-light);
}
.check-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 12px;
  font-size: 14px;
}
.check-row span {
  color: var(--el-text-color-regular);
}
.check-row strong {
  text-align: right;
}
.capability-form {
  max-width: 640px;
}
.file-actions {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
}
.file-actions .el-button {
  margin-left: 0;
}
pre {
  margin: 12px 0;
  padding: 18px;
  max-height: 480px;
  overflow: auto;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  background: var(--el-fill-color-light);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  line-height: 1.6;
}
.cleanup-section {
  margin-top: 24px;
}
.cleanup-section :deep(.el-collapse-item__header) {
  color: var(--el-color-danger);
  font-weight: 600;
}
.el-alert {
  margin: 16px 0;
}
@media (max-width: 680px) {
  .check-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .section-heading {
    align-items: flex-start;
    flex-wrap: wrap;
  }
  .summary :deep(.el-descriptions__label) {
    width: 100px;
  }
}
</style>
