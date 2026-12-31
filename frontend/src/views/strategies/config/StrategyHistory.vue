<template>
  <el-card shadow="never" class="history" :class="{ 'publish-only': mode === 'publish' }">
    <div
      v-if="dirty || (strategy.status !== 'ACTIVE' && mode === 'publish')"
      class="history-notices"
    >
      <el-alert
        v-if="dirty"
        title="有未保存修改，发布仅使用已保存的草稿。请先保存再发布。"
        type="warning"
        :closable="false"
        show-icon
      />
      <el-alert
        v-if="strategy.status !== 'ACTIVE' && mode === 'publish'"
        title="策略当前停用，请先在草稿页启用策略再发布。"
        type="info"
        :closable="false"
        show-icon
      />
    </div>

    <section v-if="mode === 'publish'" class="publish-panel">
      <div class="publish-description">
        <p>发布已保存的草稿修订号 {{ strategy.revision }}，不包含尚未保存的编辑。</p>
        <p>版本发布后不可覆盖。</p>
      </div>
      <div class="publish-actions">
        <label for="strategy-publish-version">发布版本号</label>
        <el-input
          id="strategy-publish-version"
          aria-label="发布版本号"
          v-model="newVersion"
          placeholder="例如 1.0.0"
          class="publish-input"
          :disabled="busy"
          @keyup.enter="publish"
        />
        <el-button
          type="primary"
          :loading="busy"
          :disabled="dirty || editorBusy || strategy.status !== 'ACTIVE'"
          @click="publish"
        >
          发布版本
        </el-button>
      </div>
    </section>

    <el-alert
      v-if="error"
      :title="error"
      type="error"
      :closable="false"
      show-icon
      class="history-error"
    />

    <template v-if="mode === 'history'">
      <section class="history-section">
        <div class="history-heading">
          <div class="heading-main">
            <h3>已发布版本</h3>
            <span class="history-count">共 {{ total }} 个版本</span>
          </div>
          <el-button :disabled="busy" @click="load">刷新历史</el-button>
        </div>

        <div class="history-table">
          <el-table
            :data="rows"
            v-loading="loading"
            row-key="version"
            empty-text="暂无已发布版本"
            style="width: 100%"
          >
            <el-table-column prop="version" label="版本号" min-width="96" />
            <el-table-column prop="draftRevision" label="草稿修订号" min-width="108" />
            <el-table-column prop="createdAt" label="发布时间" min-width="168" />
            <el-table-column label="操作" min-width="204">
              <template #default="{ row }">
                <div class="row-actions">
                  <el-button link type="primary" :disabled="busy" @click="read(row.version)">
                    查看版本
                  </el-button>
                  <el-button link type="primary" :disabled="busy" @click="check(row.version)">
                    复查可用性
                  </el-button>
                  <el-button link type="primary" :disabled="busy" @click="restore(row.version)">
                    恢复为草稿
                  </el-button>
                  <el-button link type="primary" :disabled="busy" @click="copy(row.version)">
                    复制新策略
                  </el-button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </div>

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
      </section>

      <section class="comparison-panel">
        <h3>版本比较</h3>
        <el-form class="comparison" label-position="top" @submit.prevent="compare">
          <el-form-item label="版本一">
            <el-input v-model="left" placeholder="完整版本号" />
          </el-form-item>
          <el-form-item label="版本二">
            <el-input v-model="right" placeholder="完整版本号" />
          </el-form-item>
          <div class="comparison-actions">
            <el-button :disabled="busy || !left || !right" @click="compare"> 比较版本 </el-button>
          </div>
        </el-form>
      </section>

      <section v-if="selected || observation || comparison" class="results-panel">
        <h3>版本详情与结果</h3>
        <el-collapse class="results-collapse">
          <el-collapse-item
            v-if="selected"
            :title="`发布版本 ${selected.version}（只读）`"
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
      </section>
    </template>
  </el-card>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { strategyText } from '/@/utils/strategyWording';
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
  (event: 'published'): void;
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
    if (props.mode !== 'publish') void load();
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
    if (
      !current() ||
      props.dirty ||
      props.editorBusy ||
      props.strategy.status !== 'ACTIVE' ||
      props.strategy.revision !== revision
    )
      return;
    const result = await publishStrategy(id, version, revision, props.capability);
    if (current()) {
      selected.value = result;
      observation.value = undefined;
      emit('published');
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
/* 由父级 Drawer 负责外边距及纵向滚动，本组件不重复设置高度或外层 padding。 */
.history {
  --history-section-gap: 24px;
  --history-content-gap: 16px;
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
  border: 0;
  border-radius: 0;
  background: transparent;
  container-type: inline-size;
}

.history :deep(.el-card__body) {
  display: flex;
  flex-direction: column;
  gap: var(--history-section-gap);
  min-width: 0;
  padding: 0;
}

.history h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.5;
  color: var(--el-text-color-primary);
}

/* 提示集中排列，不再用单条 alert 的 margin 叠加区块间距。 */
.history-notices {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.history-notices :deep(.el-alert),
.history-error {
  align-items: flex-start;
  padding: 10px 12px;
  box-sizing: border-box;
}

.history-notices :deep(.el-alert__title),
.history-error :deep(.el-alert__title) {
  line-height: 1.6;
  overflow-wrap: anywhere;
}

/* 发布区：描述和输入行在空间不足时自然换行。 */
.publish-panel {
  display: flex;
  flex-direction: column;
  gap: 20px;
  min-width: 0;
}

.publish-description {
  min-width: 0;
  padding: 12px 16px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
}

.publish-description p {
  margin: 0;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  line-height: 1.7;
  overflow-wrap: anywhere;
}

.publish-actions {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: 8px 12px;
  min-width: 0;
}

.publish-actions label {
  grid-column: 1 / -1;
  font-size: 14px;
  color: var(--el-text-color-regular);
}

.publish-input {
  width: 100%;
  min-width: 0;
}

.publish-actions :deep(.el-button) {
  flex-shrink: 0;
  margin: 0;
}

/* 历史表：保持表头、表格、分页三个层级间距一致。 */
.history-section {
  display: flex;
  flex-direction: column;
  gap: var(--history-content-gap);
  min-width: 0;
}

.history-heading,
.heading-main {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 12px;
  min-width: 0;
}

.history-heading {
  justify-content: space-between;
}

.history-count {
  font-size: 13px;
  font-weight: 400;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}

.history-table {
  min-width: 0;
  max-width: 100%;
  overflow: hidden;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.history-table :deep(.el-table__header th.el-table__cell) {
  background: var(--el-fill-color-light);
  color: var(--el-text-color-regular);
  font-weight: 600;
  padding: 10px 0;
}

.history-table :deep(.el-table__body td.el-table__cell) {
  padding: 10px 0;
}

/* 由 el-table 自身处理横向滚动，操作按钮按实际列宽换行。 */
.row-actions {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(76px, 1fr));
  align-items: center;
  justify-items: start;
  gap: 6px 10px;
}

.row-actions :deep(.el-button) {
  margin: 0;
  padding: 2px 0;
  height: auto;
  min-height: 24px;
  white-space: nowrap;
}

.history-pagination {
  display: flex;
  justify-content: flex-end;
  min-width: 0;
  overflow-x: auto;
}

.history-pagination :deep(.el-pagination) {
  flex: 0 0 auto;
}

/* 比较区：标签上置，两个输入框同宽，按钮与输入框底部对齐。 */
.comparison-panel,
.results-panel {
  display: flex;
  flex-direction: column;
  gap: var(--history-content-gap);
  min-width: 0;
  padding-top: 24px;
  border-top: 1px solid var(--el-border-color-lighter);
}

.comparison {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) auto;
  align-items: flex-end;
  flex-wrap: wrap;
  gap: 12px;
}

.comparison :deep(.el-form-item) {
  flex: 1 1 150px;
  min-width: 0;
  max-width: 100%;
  margin: 0;
}

.comparison :deep(.el-form-item__label) {
  margin-bottom: 6px;
  line-height: 1.5;
}

.comparison :deep(.el-form-item__content) {
  min-width: 0;
}

.comparison-actions {
  display: flex;
  flex: 0 0 auto;
  align-items: center;
}

/* 结果区仅在存在结果时展示；长 JSON 不拉宽或过度撑高 Drawer。 */
.results-collapse {
  min-width: 0;
  overflow: hidden;
  padding: 0 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}

.results-collapse :deep(.el-collapse-item__header) {
  line-height: 1.5;
  font-weight: 500;
}

.results-collapse :deep(.el-collapse-item:last-child .el-collapse-item__header),
.results-collapse :deep(.el-collapse-item:last-child .el-collapse-item__wrap) {
  border-bottom: 0;
}

.results-collapse :deep(.el-collapse-item__content) {
  padding-bottom: 12px;
}

.results-collapse pre {
  max-height: 360px;
  margin: 0;
  padding: 12px;
  overflow: auto;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-regular);
  font-size: 12px;
  line-height: 1.65;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

/* Drawer 宽度可能与视口不同，因此按组件自身可用宽度调整。 */
@container (max-width: 540px) {
  .comparison {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .comparison-actions {
    grid-column: 1 / -1;
    justify-content: flex-end;
  }

  .history-pagination {
    justify-content: flex-start;
  }

  .comparison-panel,
  .results-panel {
    padding-top: 16px;
  }
}

@container (max-width: 340px) {
  .comparison {
    grid-template-columns: minmax(0, 1fr);
  }

  .comparison-actions :deep(.el-button) {
    width: 100%;
  }
}
</style>
