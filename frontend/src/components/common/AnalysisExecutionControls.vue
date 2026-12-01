<template>
    <div class="execution-entry">
        <el-button @click="open = true">
            执行记录<span v-if="modified" class="modified-dot" aria-label="设置已修改" />
        </el-button>
        <el-drawer
            class="analysis-execution-drawer"
            v-model="open"
            title="执行信息与历史记录"
            direction="rtl"
            size="min(560px, 100vw)"
            append-to-body
        >
            <section class="execution-section" aria-label="当前执行信息">
                <h3>当前执行</h3>
                <el-alert v-if="failure" :title="failure" type="warning" :closable="false" />
                <el-alert v-else-if="busy" title="正在加载本次结果，当前保留上次成功结果" type="info" :closable="false" />
                <el-alert v-else-if="modified" title="设置已修改，尚未执行" type="warning" :closable="false" />
                <template v-if="context">
                    <el-descriptions :column="1" border class="execution-details">
                        <el-descriptions-item label="执行时间">{{ context.executedAt || '未记录' }}</el-descriptions-item>
                        <el-descriptions-item label="截至时间">{{ context.request.asOfTime || '最新' }}</el-descriptions-item>
                        <el-descriptions-item label="标的类型">{{ context.request.targetType === 'INDEX' ? '指数' : '股票' }}</el-descriptions-item>
                        <el-descriptions-item label="范围">{{ scopeText(context.request, context.displayMetadata) }}</el-descriptions-item>
                        <el-descriptions-item label="条件 / 指标">
                            <div class="condition-text">
                                {{ conditionText(context.request, context.displayMetadata) }}
                            </div>
                        </el-descriptions-item>
                        <el-descriptions-item label="结果概述">{{ resultText(resultCount, context.resolvedScope?.count) }}</el-descriptions-item>
                        <el-descriptions-item label="保存时间">{{ savedAt || '尚未保存' }}</el-descriptions-item>
                    </el-descriptions>
                    <el-alert
                        v-if="context.trust === 'LEGACY_UNVERIFIED'"
                        title="历史记录：执行时间、完整范围和指标元数据可能未记录"
                        type="info"
                        :closable="false"
                    />
                </template>
                <el-empty v-else description="尚未执行" :image-size="60" />
            </section>
            <el-divider />
            <section class="execution-section" aria-label="最近执行记录">
                <div class="history-heading">
                    <h3>最近保存的执行记录</h3>
                    <el-button link :loading="historyLoading" @click="refreshHistory">刷新</el-button>
                </div>
                <p class="history-hint">展示最近 10 条已保存记录，加载时同时恢复参数和结果。</p>
                <el-alert v-if="historyError" :title="historyError" type="warning" :closable="false" />
                <div v-loading="historyLoading">
                    <el-collapse v-if="records.length" accordion>
                        <el-collapse-item v-for="record in records" :key="record.resultId" :name="record.resultId">
                            <template #title>
                                <div class="record-title">
                                    <span>{{ record.executedAt || '执行时间未记录' }}</span>
                                    <small>{{ resultText(record.resultCount, record.scopeCount) }}</small>
                                </div>
                            </template>
                            <el-descriptions :column="1" border>
                                <el-descriptions-item label="保存时间">{{ record.savedAt || '未记录' }}</el-descriptions-item>
                                <el-descriptions-item label="截至时间">{{ record.request?.asOfTime || '最新' }}</el-descriptions-item>
                                <el-descriptions-item label="范围">{{ scopeText(record.request, record.displayMetadata) }}</el-descriptions-item>
                                <el-descriptions-item label="条件 / 指标">
                                    <div class="condition-text">
                                        {{ conditionText(record.request, record.displayMetadata) }}
                                    </div>
                                </el-descriptions-item>
                                <el-descriptions-item label="结果概述">{{ resultText(record.resultCount, record.scopeCount) }}</el-descriptions-item>
                            </el-descriptions>
                            <el-button
                                class="load-record"
                                type="primary"
                                :disabled="busy || saving"
                                @click="$emit('load', record.resultId)"
                            >加载此记录</el-button>
                        </el-collapse-item>
                    </el-collapse>
                    <el-empty v-else-if="!historyLoading && !historyError" description="暂无已保存的执行记录" :image-size="60" />
                </div>
            </section>
        </el-drawer>
    </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue';
import { getRecentAnalysisResults } from '/@/api/analysisHistoryApi';
import type { AnalysisExecutionContext, AnalysisHistoryRecord, AnalysisResultType } from '/@/types/analysisExecution';
const props = defineProps<{

    resultType: AnalysisResultType;
    busy: boolean;
    saving: boolean;
    modified: boolean;
    failure: string;
    context?: AnalysisExecutionContext;
    savedAt?: string;
    resultCount: number
}>();
defineEmits<{ (e: 'load', id: string): void }>();
const open = ref(false);
const records = ref<AnalysisHistoryRecord[]>([]);
const historyLoading = ref(false);
const historyError = ref('');
let historySequence = 0;
async function refreshHistory() {

    const token = ++historySequence;
    historyLoading.value = true;
    historyError.value = '';
    try {

        const response = await getRecentAnalysisResults(props.resultType);
        if (token === historySequence) records.value = response.slice(0, 10);
    } catch {

        if (token === historySequence) historyError.value = '执行记录加载失败，请刷新重试';
    } finally {

        if (token === historySequence) historyLoading.value = false;
    }
}
watch(open, value => {

    if (value) void refreshHistory();
});
watch(() => props.savedAt, () => {

    if (open.value) void refreshHistory();
});
const typeName = (request: any) => request?.targetType === 'INDEX' ? '指数' : '股票';
function scopeText(request: any, metadata?: AnalysisExecutionContext['displayMetadata']) {

    if (!request) return '未记录';
    if (request.targetCodes) return `${typeName(request)}：${request.targetCodes.join('、')}`;
    const scope = request.targetScope;
    if (!scope || scope.scopeType === 'ALL') return `全部${typeName(request)}`;
    const names = Object.values(metadata?.scopeOptions || {}).flat().filter((item: any) => scope.scopeValues?.includes(item.code)).map((item: any) => item.name);
    const label = metadata?.scopeName || ({ BOARD: '板块', WATCH_GROUP: '关注分组', INDEX_TYPE: '指数类型', INDEX_PUBLISHER: '发布方', PUBLISHER: '发布方' } as Record<string, string>)[scope.scopeType] || scope.scopeType;
    return `${typeName(request)} · ${label}：${names.length ? names.join('、') : (scope.scopeValues || []).join('、')}`;
}
function conditionText(request: any, metadata?: AnalysisExecutionContext['displayMetadata']) {

    if (!request) return '未记录';
    const name = (code: string) => metadata?.metrics?.[code]?.metricName || code;
    const operators: Record<string, string> = { EQ: '=', NE: '≠', GT: '>', GE: '≥', GTE: '≥', LT: '<', LE: '≤', LTE: '≤', IN: '属于', NOT_IN: '不属于', IS_NULL: '为空', IS_NOT_NULL: '不为空' };
    if (request.conditionGroups) return request.conditionGroups.map((group: any) => '(' + group.conditions.map((item: any, index: number) => {

        const value = item.value === undefined || item.value === null ? '' : Array.isArray(item.value) ? JSON.stringify(item.value) : String(item.value);
        return `${name(item.metricCode)} ${operators[item.operator] || item.operator} ${value}${index < group.conditions.length - 1 ? ` ${item.nextOperator || 'AND'} ` : ''}`;
    }).join('') + ')').join(` ${request.groupOperator || 'AND'} `);
    if (request.rankingRules) return request.rankingRules.map((item: any, index: number) => `${index + 1}. ${name(item.metricCode)} ${item.sortDirection === 'ASC' ? '从低到高' : '从高到低'}`).join('\n') + `\nTop ${request.topN || 50}`;
    return (request.metricCodes || []).map(name).join('、');
}
function resultText(count?: number, scopeCount?: number) {

    const summary = props.resultType === 'COMPARISON' ? `对比 ${count ?? 0} 个标的` : props.resultType === 'FILTERING' ? `命中 ${count ?? 0} 个标的` : `排行 ${count ?? 0} 个标的`;
    return summary + (scopeCount === undefined || scopeCount === null ? '' : ` / 执行范围 ${scopeCount} 个`);
}
</script>
<style scoped>
.execution-entry {
    display: flex;
    align-items: center;
    justify-content: flex-end;
    flex-shrink: 0;
}

.execution-entry > .el-button {
    padding-inline: 16px;
}

.modified-dot {
    width: 7px;
    height: 7px;
    margin-left: 6px;
    flex-shrink: 0;
    border-radius: 50%;
    background: var(--el-color-warning);
}

/* Drawer is appended to body; anchor global selectors to its own class. */
:global(.analysis-execution-drawer .el-drawer__header) {
    margin-bottom: 0;
    padding: 20px 24px 16px;
    border-bottom: 1px solid var(--el-border-color-lighter);
}

:global(.analysis-execution-drawer .el-drawer__body) {
    padding: 20px 24px 24px;
}

.execution-section {
    min-width: 0;
    padding: 16px;
    border: 1px solid var(--el-border-color-lighter);
    border-radius: 8px;
    background: var(--el-bg-color);
}

.execution-section > .el-alert + .el-alert,
.execution-details + .el-alert {
    margin-top: 12px;
}

h3 {
    margin: 0 0 12px;
    font-size: 16px;
    font-weight: 600;
}

.execution-details {
    margin-top: 12px;
}

.history-heading {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 12px;
}

.history-heading h3 {
    margin: 0;
}

.history-hint,
.record-title small {
    color: var(--el-text-color-secondary);
    font-size: 13px;
}

.history-hint {
    margin: 8px 0 16px;
    line-height: 1.6;
}

.history-hint + .el-alert {
    margin-bottom: 12px;
}

.record-title {
    display: flex;
    flex-direction: column;
    line-height: 1.6;
    padding: 10px 0;
    min-width: 0;
}

.condition-text {
    white-space: pre-wrap;
    overflow-wrap: anywhere;
}

.load-record {
    margin-top: 12px;
}

:deep(.el-descriptions__content) {
    overflow-wrap: anywhere;
}

:deep(.el-collapse-item__header) {
    height: auto;
    min-height: 54px;
}

:deep(.el-collapse-item__content) {
    padding-bottom: 16px;
}

@media (max-width: 640px) {
    :global(.analysis-execution-drawer .el-drawer__header),
    :global(.analysis-execution-drawer .el-drawer__body) {
        padding: 16px;
    }

    .execution-section {
        padding: 12px;
    }
}
</style>