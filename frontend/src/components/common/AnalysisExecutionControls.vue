<template>
    <div class="execution-controls">
        <div class="execution-actions">
            <el-button :disabled="!canRestore || busy" @click="$emit('restore')">恢复本次执行参数</el-button>
            <el-input v-model="snapshotId" placeholder="输入快照 ID" aria-label="快照 ID" :disabled="busy" clearable />
            <el-button :disabled="busy || !snapshotId.trim()" @click="$emit('load', snapshotId.trim())">加载快照</el-button>
        </div>
        <el-alert v-if="failure" :title="failure" type="warning" :closable="false" />
        <el-alert v-else-if="busy" title="正在加载本次结果，当前保留上次成功结果" type="info" :closable="false" />
        <el-alert v-else-if="modified" title="设置已修改，尚未执行" type="warning" :closable="false" />
        <p v-if="context" class="execution-summary">
            本次结果参数：{{ context.request.targetType === 'INDEX' ? '指数' : '股票' }} ·
            {{ context.request.asOfTime || '最新' }}
            <template v-if="context.displayMetadata.scopeName"> · {{ context.displayMetadata.scopeName }}</template>
            <template v-if="scopeNames.length">（{{ scopeNames.join('、') }}）</template>
            <template v-if="context.request.topN"> · Top {{ context.request.topN }}</template>
            <template v-if="context.resolvedScope?.count !== undefined"> · 执行范围 {{ context.resolvedScope.count }} 个标的</template>
            <template v-if="context.executedAt"> · 执行于 {{ context.executedAt }}</template>
            <template v-if="savedAt"> · 保存于 {{ savedAt }}</template>
            <template v-if="context.trust === 'LEGACY_UNVERIFIED'"> · 历史记录：执行时间、完整范围和指标元数据可能未记录</template>
        </p>
    </div>
</template>
<script setup lang="ts">
import { computed, ref } from 'vue';
import type { AnalysisExecutionContext } from '/@/types/analysisExecution';
const props = defineProps<{ canRestore: boolean; busy: boolean; modified: boolean; failure: string; context?: AnalysisExecutionContext; savedAt?: string }>();
defineEmits<{ (e: 'restore'): void; (e: 'load', id: string): void }>();
const snapshotId = ref('');
const scopeNames = computed(() => Object.values(props.context?.displayMetadata.scopeOptions || {}).flat().map((item: any) => item.name));
</script>
<style scoped>
.execution-controls { margin-bottom: 12px; }
.execution-actions { display: flex; gap: 8px; flex-wrap: wrap; margin-bottom: 8px; }
.execution-actions .el-input { width: 260px; }
.execution-summary { color: var(--el-text-color-secondary); font-size: 13px; overflow-wrap: anywhere; }
</style>
