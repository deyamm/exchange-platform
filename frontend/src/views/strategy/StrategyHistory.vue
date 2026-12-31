<template>
  <el-card shadow="never" class="history">
    <el-alert
      v-if="dirty"
      title="有未保存修改，发布仅使用已保存的草稿。请先保存再发布。"
      type="warning"
      :closable="false"
      class="drawer-notice"
    />
    <el-alert
      v-if="strategy.status !== 'ACTIVE' && mode === 'publish'"
      title="策略当前停用，请先在草稿页启用策略再发布。"
      type="info"
      :closable="false"
      class="drawer-notice"
    />
    <section v-if="mode === 'publish'" class="publish-panel">
      <div>
        <h3>发布草稿</h3>
        <p>发布已保存的草稿修订号 {{ strategy.revision }}，不包含尚未保存的编辑。</p>
      </div>
      <div class="publish-actions">
        <el-input
          aria-label="发布版本号"
          v-model="newVersion"
          placeholder="例如 1.0.0"
          style="width: 180px"
        />
        <el-button
          type="primary"
          :loading="busy"
          :disabled="dirty || editorBusy || strategy.status !== 'ACTIVE'"
          @click="publish"
          >发布版本</el-button
        >
      </div>
    </section>
    <div class="history-heading">
      <h3>
        已发布版本 <span>共 {{ total }} 个版本</span>
      </h3>
      <el-button :disabled="busy" @click="load">刷新历史</el-button>
    </div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-table :data="rows" v-loading="loading" row-key="version" empty-text="暂无已发布版本">
      <el-table-column prop="version" label="版本号" min-width="120" />
      <el-table-column prop="draftRevision" label="草稿修订号" min-width="120" />
      <el-table-column prop="createdAt" label="发布时间" min-width="180" />
      <el-table-column label="操作" min-width="350">
        <template #default="{ row }">
          <el-button link :disabled="busy" @click="read(row.version)">查看版本</el-button>
          <el-button link :disabled="busy" @click="check(row.version)">复查可用性</el-button>
          <el-button link :disabled="busy" @click="restore(row.version)">恢复为草稿</el-button>
          <el-button link :disabled="busy" @click="copy(row.version)">复制新策略</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="history-pagination">
      <el-pagination
        :current-page="page"
        :page-size="20"
        :total="total"
        layout="prev, pager, next"
        :pager-count="5"
        @current-change="changePage"
      />
    </div>
    <el-form inline class="comparison" @submit.prevent="compare">
      <el-form-item label="版本一"
        ><el-input v-model="left" placeholder="完整版本号"
      /></el-form-item>
      <el-form-item label="版本二"
        ><el-input v-model="right" placeholder="完整版本号"
      /></el-form-item>
      <el-button :disabled="busy || !left || !right" @click="compare">比较版本</el-button>
    </el-form>
    <el-collapse>
      <el-collapse-item
        v-if="selected"
        :title="`原版本 ${selected.version}（只读）`"
        name="original"
      >
        <pre>{{ JSON.stringify(selected.snapshot, null, 2) }}</pre>
      </el-collapse-item>
      <el-collapse-item v-if="observation" title="本次检查结果">
        <pre>{{ JSON.stringify(observation, null, 2) }}</pre>
      </el-collapse-item>
      <el-collapse-item v-if="comparison" title="版本差异">
        <pre>{{ JSON.stringify(comparison, null, 2) }}</pre>
      </el-collapse-item>
    </el-collapse>
  </el-card>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { strategyText } from './strategyWording';
import { ElMessageBox } from 'element-plus';
import type { StrategyView } from '/@/types/strategy';
import {
  publishStrategy,
  listStrategyVersions,
  getStrategyVersion,
  checkStrategyVersion,
  compareStrategyVersions,
  restoreStrategyVersion,
  copyStrategyVersion,
} from '/@/api/strategy/versionApi';
import type { StrategyVersionView } from '/@/api/strategy/versionApi';

const props = withDefaults(
  defineProps<{
    strategy: StrategyView;
    capability?: string;
    mode?: 'publish' | 'history';
    dirty?: boolean;
    editorBusy?: boolean;
  }>(),
  { mode: 'history', dirty: false, editorBusy: false },
);
const emit = defineEmits<{
  (event: 'restored', value: StrategyView): void;
  (event: 'busy', value: boolean): void;
}>();
const rows = ref<StrategyVersionView[]>([]);
const selected = ref<StrategyVersionView>();
const observation = ref<Record<string, unknown>>();
const comparison = ref<unknown[]>();
const page = ref(1);
const total = ref(0);
const newVersion = ref('');
const left = ref('');
const right = ref('');
const error = ref('');
const busy = ref(false);
const loading = ref(false);
let alive = true;
let generation = 0;
let listGeneration = 0;
let actionGeneration = 0;
const message = (failure: unknown) =>
  failure instanceof Error ? strategyText(failure.message) : '版本操作失败，请重试';

/** An identity change invalidates every pending action and original selection. */
watch(
  () => props.strategy.id,
  () => {
    ++generation;
    ++actionGeneration;
    busy.value = false;
    rows.value = [];
    selected.value = undefined;
    comparison.value = undefined;
    observation.value = undefined;
    newVersion.value = '';
    left.value = '';
    right.value = '';
    page.value = 1;
    void load();
  },
  { immediate: true },
);

/** Pagination results cannot overwrite a newer page or identity. */
async function load(): Promise<void> {
  const epoch = ++listGeneration;
  const context = generation;
  const id = props.strategy.id;
  loading.value = true;
  error.value = '';
  try {
    const result = await listStrategyVersions(id, page.value);
    if (alive && context === generation && epoch === listGeneration) {
      rows.value = result.records;
      total.value = result.total;
    }
  } catch (failure) {
    if (alive && context === generation && epoch === listGeneration) error.value = message(failure);
  } finally {
    if (alive && context === generation && epoch === listGeneration) loading.value = false;
  }
}
function changePage(value: number): void {
  page.value = value;
  void load();
}

/** Every action captures its identity before dialogs/network waits; failures preserve the previous result. */
async function action(work: (id: string, current: () => boolean) => Promise<void>): Promise<void> {
  if (busy.value || props.editorBusy) return;
  const context = generation;
  const epoch = ++actionGeneration;
  const id = props.strategy.id;
  const current = () => alive && context === generation && epoch === actionGeneration;
  busy.value = true;
  emit('busy', true);
  error.value = '';
  try {
    await work(id, current);
  } catch (failure) {
    if (current() && failure !== 'cancel' && failure !== 'close') error.value = message(failure);
  } finally {
    if (current()) {
      busy.value = false;
      emit('busy', false);
    }
  }
}
async function publish(): Promise<void> {
  if (props.dirty || props.editorBusy || props.strategy.status !== 'ACTIVE') return;
  if (!/^[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}$/.test(newVersion.value)) {
    error.value = '请填写固定版本号，例如 1.0.0';
    return;
  }
  const version = newVersion.value;
  const revision = props.strategy.revision;
  await action(async (id, current) => {
    await ElMessageBox.confirm(
      `发布 ${props.strategy.code}@${version}，固定已保存修订 ${revision}；版本不能覆盖。`,
      '发布确认',
      { confirmButtonText: '确定', cancelButtonText: '取消' },
    );
    if (!current() || props.dirty || props.editorBusy || props.strategy.revision !== revision)
      return;
    const result = await publishStrategy(id, version, revision, props.capability);
    if (current()) {
      selected.value = result;
      observation.value = undefined;
      await load();
    }
  });
}
async function read(version: string): Promise<void> {
  await action(async (id, current) => {
    const result = await getStrategyVersion(id, version);
    if (current()) {
      selected.value = result;
      observation.value = undefined;
    }
  });
}
async function check(version: string): Promise<void> {
  await action(async (id, current) => {
    const result = await checkStrategyVersion(id, version, props.capability);
    if (current()) observation.value = { version, ...result };
  });
}
async function compare(): Promise<void> {
  const a = left.value;
  const b = right.value;
  await action(async (id, current) => {
    const result = await compareStrategyVersions(id, a, b);
    if (current()) comparison.value = result;
  });
}
async function restore(version: string): Promise<void> {
  const revision = props.strategy.revision;
  await action(async (id, current) => {
    await ElMessageBox.confirm(
      `用 ${version} 的构建模式和原填写值替换草稿修订号 ${revision}，当前未保存编辑将被替换。`,
      '从历史版本恢复',
      { confirmButtonText: '确定', cancelButtonText: '取消' },
    );
    if (!current() || props.editorBusy || props.strategy.revision !== revision) return;
    const result = await restoreStrategyVersion(id, version, revision, props.capability);
    if (current()) emit('restored', result);
  });
}
async function copy(version: string): Promise<void> {
  await action(async (id, current) => {
    const { value: code } = await ElMessageBox.prompt('新策略编码', `复制 ${version}`);
    if (!current()) return;
    const { value: name } = await ElMessageBox.prompt('新策略名称', '复制新策略');
    if (!current()) return;
    await copyStrategyVersion(id, version, code, name, props.capability);
  });
}
onBeforeUnmount(() => {
  alive = false;
  ++generation;
});
</script>

<style scoped>
.drawer-notice {
  margin-bottom: 16px;
}
.history {
  border: 0;
}
.history :deep(.el-card__body) {
  padding: 0;
}
.history {
  border-radius: 10px;
  min-width: 0;
}
h2 {
  margin: 0;
  font-size: 17px;
}
h3 {
  margin: 0;
  font-size: 15px;
}
.publish-panel {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 18px;
  border-radius: 8px;
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-8);
}
.publish-panel p {
  margin: 8px 0 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}
.publish-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}
.history-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin: 22px 0 12px;
}
.history-heading span {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-left: 10px;
  font-weight: 400;
}
.history-pagination {
  display: flex;
  justify-content: flex-end;
  overflow-x: auto;
  padding-top: 16px;
}
.comparison {
  display: flex;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 24px;
  padding-top: 20px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.comparison :deep(.el-form-item) {
  margin: 0;
  max-width: 100%;
}
.comparison :deep(.el-form-item__content) {
  min-width: 0;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  line-height: 1.7;
  background: var(--el-fill-color-light);
  border-radius: 6px;
  padding: 14px;
}
@media (max-width: 600px) {
  .history-pagination {
    justify-content: flex-start;
  }
  .publish-panel {
    padding: 12px;
  }
}
</style>
