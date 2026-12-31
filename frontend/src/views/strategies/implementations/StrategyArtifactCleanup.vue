<template>
  <div class="cleanup">
    <h3>代码文件清理</h3>
    <el-alert
      title="清理会永久移除共享此摘要的源代码。记录标识、定义、依赖和历史结果保留；源文件将不可下载或执行。"
      type="warning"
      :closable="false"
    />
    <el-button :loading="busy" :disabled="!capability || identity.artifactStatus === 'CLEANED'" @click="preview">查看清理影响</el-button>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <template v-if="impact">
      <p>实现版本：{{ impact.code }}@{{ impact.version }}；共享制品摘要：{{ impact.digest }}</p>
      <el-table :data="impact.impact.implementations" empty-text="无实现引用">
        <el-table-column prop="code" label="共享源文件的实现" />
        <el-table-column prop="version" label="版本" />
        <el-table-column prop="source" label="来源" />
      </el-table>
      <el-descriptions :column="3" border>
        <el-descriptions-item label="固定组合引用">{{ impact.impact.portfolios?.length ?? 0 }}</el-descriptions-item>
        <el-descriptions-item label="待执行回测任务引用">{{ impact.impact.backtestTasks?.length ?? 0 }}</el-descriptions-item>
        <el-descriptions-item label="固定模板">{{ impact.impact.templates.length }}</el-descriptions-item>
        <el-descriptions-item label="直接及传递策略版本">{{ impact.impact.versions.length }}</el-descriptions-item>
        <el-descriptions-item label="草稿">{{ impact.impact.drafts.length }}</el-descriptions-item>
        <el-descriptions-item label="运行实例">{{ impact.impact.instances.length }}</el-descriptions-item>
        <el-descriptions-item label="历史账户绑定">{{ impact.impact.bindings.length }}</el-descriptions-item>
        <el-descriptions-item label="排队事件 / 运行租约">{{ impact.impact.events.length }} / {{ impact.impact.leases.length }}</el-descriptions-item>
        <el-descriptions-item label="待执行方案 / 执行占用">{{ impact.impact.pendingAdoptions.length }} / {{ impact.impact.operations.length }}</el-descriptions-item>
      </el-descriptions>
      <el-table :data="impact.impact.versions" empty-text="无策略版本引用">
        <el-table-column prop="code" label="受影响策略（含综合父策略）" />
        <el-table-column prop="version" label="发布版本" />
        <el-table-column prop="status" label="状态" />
      </el-table>
      <el-alert v-for="reason in impact.impact.blockers" :key="reason" :title="blockerLabel(reason)" type="error" :closable="false" />
      <el-button type="danger" :disabled="busy || !impact.impact.canClean || !!impact.confirmedAt" @click="confirm">确认清理源代码</el-button>
      <p v-if="impact.confirmedAt">已清理；历史定义及结果仍按记录标识保留。</p>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { ElMessageBox } from 'element-plus';
import { previewStrategyCleanup, confirmStrategyCleanup } from '/@/api/strategy/implementationApi';
import type { StrategyImplementationView, StrategyCleanupPreview } from '/@/types/strategyImplementation';

const props = defineProps<{ identity: StrategyImplementationView; capability: string; detailEpoch: number }>();
const emit = defineEmits<{ (event: 'cleaned', epoch: number, uncertain?: boolean): void }>();
const impact = ref<StrategyCleanupPreview | null>(null);
const error = ref('');
const busy = ref(false);
let generation = 0;
let active = true;
const message = (failure: unknown): string => failure instanceof Error ? failure.message : '清理操作失败';

/** Identity, capability and parent refresh all invalidate an outstanding confirmation. */
watch(() => [props.identity.implementationCode, props.identity.version, props.detailEpoch, props.capability], () => {
  generation++;
  impact.value = null;
  error.value = '';
  busy.value = false;
});

async function preview(): Promise<void> {
  if (busy.value || !props.capability) return;
  const token = ++generation;
  const identity = { ...props.identity };
  busy.value = true;
  impact.value = null;
  error.value = '';
  try {
    const result = await previewStrategyCleanup(identity, props.capability);
    if (active && token === generation) impact.value = result;
  } catch (failure) {
    if (active && token === generation) error.value = message(failure);
  } finally {
    if (active && token === generation) busy.value = false;
  }
}

/** The identity is copied before the dialog and checked again after it resolves. */
async function confirm(): Promise<void> {
  const original = impact.value;
  if (busy.value || !original?.impact.canClean || original.confirmedAt) return;
  const token = generation;
  const epoch = props.detailEpoch;
  const identity = { implementationCode: original.code, version: original.version };
  const capability = props.capability;
  let submitted = false;
  busy.value = true;
  error.value = '';
  try {
    await ElMessageBox.confirm(`永久清理 ${original.code}@${original.version} 及共享摘要的源代码；无法恢复或下载。历史定义和结果保留。`, '确认清理影响', { type: 'warning', confirmButtonText: '永久清理', cancelButtonText: '保留代码' });
    if (!active || token !== generation) return;
    submitted = true;
    const result = await confirmStrategyCleanup(identity, original.id, capability);
    // Committed facts outlive capability/preview changes. The parent checks the original epoch.
    if (active) emit('cleaned', epoch);
    if (active && token === generation) impact.value = result;
  } catch (failure) {
    // A lost response may follow a commit; refresh original metadata and discard cached source.
    if (active && submitted) emit('cleaned', epoch, true);
    if (active && token === generation && failure !== 'cancel' && failure !== 'close') error.value = message(failure);
  } finally {
    if (active && token === generation) busy.value = false;
  }
}

function blockerLabel(reason: string): string {
  const [kind, id] = reason.split(':');
  const labels: Record<string, string> = {
    ARTIFACT_MISSING_OR_CORRUPT: '源代码缺失或内容不符，无法安全清理',
    BUILTIN_DEPLOYMENT_COPY_PRESENT: '内置代码仍有部署副本，禁止清理',
    ACTIVE_STRATEGY: '仍有启用策略直接或传递引用',
    RECOVERABLE_PORTFOLIO: '仍有可恢复的未归档策略组合',
    RECOVERABLE_INSTANCE: '仍有可恢复运行实例',
    ACTIVE_H_BINDING: '仍有有效历史账户绑定',
    EVENTS: '仍有排队或运行事件',
    LEASES: '仍有运行租约',
    PENDINGADOPTIONS: '仍有待执行调仓方案',
    OPERATIONS: '仍有执行占用或尚未确认退出的远程操作',
    BACKTESTTASKS: '仍有待执行或可重试的固定回测任务引用',
  };
  return `${labels[kind] || reason}${id ? `（${id}）` : ''}`;
}

onBeforeUnmount(() => { active = false; generation++; });
</script>

<style scoped>
.cleanup { margin-top: 20px; overflow-wrap: anywhere; }
.el-alert, .el-button, .el-table, .el-descriptions { margin-top: 12px; }
</style>
