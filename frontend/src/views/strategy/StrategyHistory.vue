<template>
  <el-card shadow="never" class="history">
    <template #header
      ><strong>{{ strategy.code }} · 发布与历史版本</strong></template
    >
    <p>发布当前已保存草稿修订 {{ strategy.revision }}。未保存的编辑内容不进入版本。</p>
    <el-input v-model="newVersion" placeholder="例如 1.0.0" style="width: 180px" />
    <el-button type="primary" :loading="busy" @click="publish">发布固定版本</el-button>
    <el-button :disabled="busy" @click="load">刷新历史</el-button>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-table :data="rows" v-loading="loading" row-key="version">
      <el-table-column prop="version" label="固定版本" />
      <el-table-column prop="draftRevision" label="源草稿修订" />
      <el-table-column prop="createdAt" label="发布时间" min-width="180" />
      <el-table-column label="操作" min-width="350">
        <template #default="{ row }">
          <el-button link :disabled="busy" @click="read(row.version)">查看原版本</el-button>
          <el-button link :disabled="busy" @click="check(row.version)">复查可用性</el-button>
          <el-button link :disabled="busy" @click="restore(row.version)">建立草稿</el-button>
          <el-button link :disabled="busy" @click="copy(row.version)">复制新策略</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      :current-page="page"
      :page-size="20"
      :total="total"
      layout="prev, pager, next, total"
      @current-change="changePage"
    />
    <el-form inline class="comparison" @submit.prevent="compare">
      <el-form-item label="原版本"
        ><el-input v-model="left" placeholder="完整版本号"
      /></el-form-item>
      <el-form-item label="对照版本"
        ><el-input v-model="right" placeholder="完整版本号"
      /></el-form-item>
      <el-button :disabled="busy || !left || !right" @click="compare">比较原始快照</el-button>
    </el-form>
    <el-collapse>
      <el-collapse-item
        v-if="selected"
        :title="`原版本 ${selected.version}（只读）`"
        name="original"
      >
        <pre>{{ JSON.stringify(selected.snapshot, null, 2) }}</pre>
      </el-collapse-item>
      <el-collapse-item v-if="observation" title="本次可用性观测">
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

const props = defineProps<{ strategy: StrategyView; capability?: string }>();
const emit = defineEmits<{ (event: 'restored', value: StrategyView): void }>();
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
  failure instanceof Error ? failure.message : '版本操作失败，请重试';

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
  if (busy.value) return;
  const context = generation;
  const epoch = ++actionGeneration;
  const id = props.strategy.id;
  const current = () => alive && context === generation && epoch === actionGeneration;
  busy.value = true;
  error.value = '';
  try {
    await work(id, current);
  } catch (failure) {
    if (current() && failure !== 'cancel' && failure !== 'close') error.value = message(failure);
  } finally {
    if (current()) busy.value = false;
  }
}
async function publish(): Promise<void> {
  const version = newVersion.value;
  const revision = props.strategy.revision;
  await action(async (id, current) => {
    await ElMessageBox.confirm(
      `发布 ${props.strategy.code}@${version}，固定已保存修订 ${revision}；版本不能覆盖。`,
      '发布确认',
      { confirmButtonText: '确定', cancelButtonText: '取消' },
    );
    if (!current()) return;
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
      `用 ${version} 原填写值替换草稿修订 ${revision}，当前未保存编辑将被替换。`,
      '历史建立草稿',
      { confirmButtonText: '确定', cancelButtonText: '取消' },
    );
    if (!current()) return;
    const result = await restoreStrategyVersion(id, version, revision, props.capability);
    if (current()) emit('restored', result);
  });
}
async function copy(version: string): Promise<void> {
  await action(async (id, current) => {
    const { value: code } = await ElMessageBox.prompt('新策略稳定编码', `复制 ${version}`);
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
.history,
.comparison {
  margin-top: 20px;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
