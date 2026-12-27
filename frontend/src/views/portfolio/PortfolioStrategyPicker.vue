<template>
  <section class="strategy-picker">
    <el-form-item label="策略身份">
      <el-select v-model="strategyId" placeholder="选择已发布策略" @change="selectStrategy">
        <el-option
          v-for="item in strategies"
          :key="item.id"
          :label="`${item.code} · ${item.name}`"
          :value="item.id"
        />
      </el-select>
      <el-button :disabled="strategyPage === 1 || loading" @click="loadStrategies(strategyPage - 1)"
        >上一页策略</el-button
      >
      <el-button
        :disabled="strategyPage * 20 >= strategyTotal || loading"
        @click="loadStrategies(strategyPage + 1)"
        >下一页策略</el-button
      >
    </el-form-item>
    <el-form-item label="固定版本">
      <el-select
        v-model="version"
        :disabled="loading || !strategyId"
        placeholder="选择固定发布版本"
        @change="selectVersion"
      >
        <el-option
          v-for="item in versions"
          :key="item.id"
          :label="item.version"
          :value="item.version"
        />
      </el-select>
      <el-button :disabled="versionPage === 1 || loading" @click="loadVersions(versionPage - 1)"
        >上一页版本</el-button
      >
      <el-button
        :disabled="versionPage * 20 >= versionTotal || loading"
        @click="loadVersions(versionPage + 1)"
        >下一页版本</el-button
      >
    </el-form-item>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <template v-if="selected">
      <p>继承类别：{{ selected.snapshot.assetTypes }}；构建模式：{{ selectedMode }}</p>
      <el-collapse>
        <el-collapse-item title="固定策略原配置（只读）" name="fixed">
          <pre>{{ JSON.stringify(selected.snapshot, null, 2) }}</pre>
        </el-collapse-item>
      </el-collapse>
    </template>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';
import { listStrategies } from '/@/api/strategy/strategyApi';
import { getStrategyVersion, listStrategyVersions } from '/@/api/strategy/versionApi';
import type { StrategyVersionView } from '/@/api/strategy/versionApi';
import type { StrategyView } from '/@/types/strategy';

/** P only chooses an original S version; no parameters or execution state are editable here. */
const emit = defineEmits<{ (event: 'selected', value: StrategyVersionView | null): void }>();
const strategies = ref<StrategyView[]>([]);
const versions = ref<StrategyVersionView[]>([]);
const selected = ref<StrategyVersionView | null>(null);
const strategyId = ref('');
const version = ref('');
const strategyPage = ref(1);
const strategyTotal = ref(0);
const versionPage = ref(1);
const versionTotal = ref(0);
const loading = ref(false);
const error = ref('');
const selectedMode = computed(() => {
  const raw = selected.value?.snapshot.raw;
  return raw && typeof raw === 'object' && 'mode' in raw ? raw.mode : '未知';
});
let epoch = 0;
let catalogEpoch = 0;

/** Catalog and selection have separate generations so pagination cannot commit stale details. */
async function loadStrategies(page: number) {
  const token = ++catalogEpoch;
  try {
    const result = await listStrategies({ pageNo: page, pageSize: 20 });
    if (token !== catalogEpoch) return;
    strategies.value = result.records;
    strategyPage.value = page;
    strategyTotal.value = result.total;
  } catch (failure) {
    if (token === catalogEpoch)
      error.value = failure instanceof Error ? failure.message : '策略列表加载失败';
  }
}

/** A new strategy invalidates both the version list and its original-detail request. */
async function selectStrategy() {
  version.value = '';
  selected.value = null;
  versions.value = [];
  emit('selected', null);
  await loadVersions(1);
}

/** Every published page stays reachable; listing does not choose a version implicitly. */
async function loadVersions(page: number) {
  const token = ++epoch;
  const id = strategyId.value;
  loading.value = true;
  error.value = '';
  try {
    const result = await listStrategyVersions(id, page);
    if (token !== epoch) return;
    versions.value = result.records;
    versionTotal.value = result.total;
    versionPage.value = page;
  } catch (failure) {
    if (token === epoch)
      error.value = failure instanceof Error ? failure.message : '版本列表加载失败';
  } finally {
    if (token === epoch) loading.value = false;
  }
}

/** Late details cannot reinstate an older selection or enable a save after selection failure. */
async function selectVersion() {
  const token = ++epoch;
  selected.value = null;
  emit('selected', null);
  loading.value = true;
  error.value = '';
  try {
    const result = await getStrategyVersion(strategyId.value, version.value);
    if (token !== epoch) return;
    selected.value = result;
    emit('selected', result);
  } catch (failure) {
    if (token === epoch)
      error.value = failure instanceof Error ? failure.message : '原版本加载失败';
  } finally {
    if (token === epoch) loading.value = false;
  }
}

onMounted(() => void loadStrategies(1));
onBeforeUnmount(() => {
  epoch++;
  catalogEpoch++;
});
</script>

<style scoped>
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
