<template>
    <el-dialog
        :model-value="open"
        :title="`${tag?.tagName || ''} · 标的与来源`"
        width="1050px"
        destroy-on-close
        @close="close"
    >
        <el-select
            v-model="state"
            @change="
                pageNo = 1;
                load();
            "
        >
            <el-option label="有效" value="ACTIVE" />
            <el-option label="待确认" value="PENDING" />
            <el-option label="失效" value="INACTIVE" />
            <el-option label="全部" value="" />
        </el-select>
        <el-button :loading="loading" @click="load">刷新</el-button>
        <el-alert v-if="failed" type="error" title="加载失败，请重试" :closable="false" />
        <el-table :data="rows" v-loading="loading" border>
            <el-table-column prop="targetCode" label="标的代码" />
            <el-table-column prop="targetName" label="名称" />
            <el-table-column label="状态">
                <template #default="{ row }">{{ TAG_STATE_TEXT[row.state] }}</template>
            </el-table-column>
            <el-table-column prop="activeSourceCount" label="有效来源" />
            <el-table-column prop="pendingSourceCount" label="待确认来源" />
            <el-table-column label="操作">
                <template #default="{ row }"><el-button link @click="showSources(row)">查看来源</el-button></template>
            </el-table-column>
        </el-table>
        <el-pagination
            v-model:current-page="pageNo"
            :page-size="20"
            :total="total"
            layout="total, prev, pager, next"
            @current-change="load"
        />
        <el-dialog
            v-model="sourceOpen"
            :title="`${target?.targetName || target?.targetCode} · 标签来源`"
            width="1000px"
            append-to-body
            @close="sourceVersion++"
        >
            <el-button :loading="sourceLoading" @click="loadSources">刷新来源</el-button>
            <el-alert v-if="sourceFailed" type="error" title="来源加载失败，请重试" :closable="false" />
            <el-table :data="sources" v-loading="sourceLoading" border>
                <el-table-column label="来源">
                    <template #default="{ row }">
                        {{ row.sourceType === 'RULE' ? row.ruleName || row.ruleCode : '手工' }}
                    </template>
                </el-table-column>
                <el-table-column label="状态">
                    <template #default="{ row }">
                        {{ TAG_STATE_TEXT[row.state] }}
                        <small v-if="row.state === 'PENDING'">
                            上次确定结论：{{ truthText(row.lastKnownTruth) }} {{ row.lastKnownAt }}
                        </small>
                    </template>
                </el-table-column>
                <el-table-column prop="featureDescription" label="特征描述" />
                <el-table-column prop="judgementBasis" label="判断依据" />
                <el-table-column label="人员/时间">
                    <template #default="{ row }">
                        创建：{{ row.createdBy || '系统' }}
                        <small>最近操作：{{ row.updatedBy || row.createdBy || '系统' }}</small>
                        <small>{{ row.evaluatedAt || row.updatedAt }}</small>
                        <small v-if="row.reviewAt">复核：{{ row.reviewAt }}</small>
                    </template>
                </el-table-column>
                <el-table-column label="窗口/版本">
                    <template #default="{ row }">
                        {{ row.windowStart }} ～ {{ row.windowEnd }}
                        <small v-if="row.configVersion">版本 {{ row.configVersion }}</small>
                    </template>
                </el-table-column>
                <el-table-column label="操作" width="200">
                    <template #default="{ row }">
                        <template v-if="row.sourceType === 'MANUAL'">
                            <el-button link :disabled="tag?.status !== 'ENABLED'" @click="edit(row)">
                                修改/重新打标
                            </el-button>
                            <el-button link type="danger" :disabled="pending" @click="remove(row)">
                                移除手工来源
                            </el-button>
                        </template>
                        <template v-else>
                            <el-button link :disabled="!row.id" @click="evidence(row)">查看依据</el-button>
                            <el-button link :disabled="!row.ruleCode" @click="emit('manage-rule', row.ruleCode)">
                                管理规则
                            </el-button>
                        </template>
                    </template>
                </el-table-column>
            </el-table>
            <el-pagination
                v-model:current-page="sourcePage"
                :page-size="20"
                :total="sourceTotal"
                layout="total, prev, pager, next"
                @current-change="loadSources"
            />
        </el-dialog>
        <el-dialog v-model="evidenceOpen" title="保存的标签依据" append-to-body width="750px">
            <div v-for="key in ['latestAttempt', 'lastDeterminate']" :key="key">
                <template v-if="proof[key]">
                    <h4>
                        {{ key === 'latestAttempt' ? '最近尝试' : '最近确定结论' }} · 规则版本
                        {{ proof[key].configVersion }}
                    </h4>
                    <p>{{ conditionText(proof[key].condition) }} · {{ proof[key].evaluatedAt }}</p>
                    <AnalysisEvidence :analysis="proof[key].analysis" :metadata="proof[key].analysis?.metadata" />
                </template>
            </div>
        </el-dialog>
        <ManualTagDialog v-model:open="manualOpen" :tag="tag" :target="target" :source="editing" @success="changed" />
    </el-dialog>
</template>
<script setup lang="ts">
/** 分层展示标签汇总、单项来源与保存证据，各层异步请求独立隔离。 */
import { ref, watch, onBeforeUnmount } from 'vue';
import { ElMessageBox } from 'element-plus';
import { queryTagTargets, queryTagSources, getTagEvidence, removeManualTag } from '/@/api/tag/tagApi';
import { TAG_STATE_TEXT, type TagDefinition, type TaggedTarget, type TagSource } from '/@/types/tag';
import { conditionText } from '/@/types/metricAnalysis';
import AnalysisEvidence from '/@/components/common/AnalysisEvidence.vue';
import ManualTagDialog from './ManualTagDialog.vue';
const props = defineProps<{ open: boolean; tag?: TagDefinition }>();
const emit = defineEmits<{
    (e: 'update:open', v: boolean): void;
    (e: 'changed'): void;
    (e: 'manage-rule', code: string): void;
}>();
const state = ref<'ACTIVE' | 'PENDING' | 'INACTIVE' | ''>('ACTIVE'),
    rows = ref<TaggedTarget[]>([]),
    pageNo = ref(1),
    total = ref(0),
    loading = ref(false),
    failed = ref(false);
const sourceOpen = ref(false),
    sourceLoading = ref(false),
    sourceFailed = ref(false),
    sources = ref<TagSource[]>([]),
    sourcePage = ref(1),
    sourceTotal = ref(0),
    target = ref<TaggedTarget>();
const manualOpen = ref(false),
    editing = ref<TagSource>(),
    evidenceOpen = ref(false),
    proof = ref<Record<string, any>>({}),
    pending = ref(false);
// 标的、来源和证据分别持有请求序号，切换上下文时同时作废。
let version = 0,
    sourceVersion = 0,
    evidenceVersion = 0;
watch(
    () => [props.open, props.tag?.tagCode] as const,
    () => {
        version++;
        sourceVersion++;
        evidenceVersion++;
        sourceOpen.value = false;
        manualOpen.value = false;
        evidenceOpen.value = false;
        rows.value = [];
        if (props.open) {
            pageNo.value = 1;
            state.value = 'ACTIVE';
            void load();
        }
    },
    { immediate: true, flush: 'sync' }
);
onBeforeUnmount(() => {
    version++;
    sourceVersion++;
    evidenceVersion++;
});
/** 关闭全部子弹窗并作废标的、来源和证据请求，防止数据跨会话显示。 */
function close() {
    version++;
    sourceVersion++;
    evidenceVersion++;
    sourceOpen.value = false;
    manualOpen.value = false;
    evidenceOpen.value = false;
    emit('update:open', false);
}
/** 分页读取汇总后的标的状态，末页因删除变空时自动回退到有效页。 */
async function load() {
    if (!props.open || !props.tag) return;
    const current = ++version;
    loading.value = true;
    failed.value = false;
    try {
        const result = await queryTagTargets(props.tag.tagCode, {
            state: state.value,
            pageNo: pageNo.value,
            pageSize: 20,
        });
        if (current !== version) return;
        rows.value = result.records;
        total.value = result.total;
        if (pageNo.value > 1 && !result.records.length && result.total < (pageNo.value - 1) * 20 + 1) {
            pageNo.value = Math.max(1, Math.ceil(result.total / 20));
            void load();
        }
    } catch {
        if (current === version) failed.value = true;
    } finally {
        if (current === version) loading.value = false;
    }
}
/** 切换完整标的上下文，重置来源分页并使旧证据请求失效。 */
function showSources(row: TaggedTarget) {
    sourceVersion++;
    evidenceVersion++;
    target.value = row;
    sources.value = [];
    sourcePage.value = 1;
    sourceOpen.value = true;
    void loadSources();
}
/** 按需分页展开来源，查询序号独立于外层标的列表。 */
async function loadSources() {
    if (!props.open || !sourceOpen.value || !props.tag || !target.value) return;
    const current = ++sourceVersion;
    sourceLoading.value = true;
    sourceFailed.value = false;
    try {
        const result = await queryTagSources(props.tag.tagCode, target.value, sourcePage.value);
        if (current !== sourceVersion) return;
        sources.value = result.records;
        sourceTotal.value = result.total;
    } catch {
        if (current === sourceVersion) sourceFailed.value = true;
    } finally {
        if (current === sourceVersion) sourceLoading.value = false;
    }
}
/** 复用手工打标弹窗修改当前标的的手工来源。 */
function edit(source: TagSource) {
    editing.value = source;
    manualOpen.value = true;
}
/** 仅撤销手工来源；确认期间若用户切换标的，则不继续提交。 */
async function remove(source: TagSource) {
    if (!props.tag || !target.value || pending.value || source.sourceType !== 'MANUAL') return;
    const code = props.tag.tagCode,
        ref = target.value,
        current = sourceVersion;
    try {
        await ElMessageBox.confirm('只移除手工来源，自动规则贡献仍会保留。', '移除手工来源');
        if (current !== sourceVersion) return;
        pending.value = true;
        await removeManualTag(code, ref);
        if (current === sourceVersion) changed();
    } catch {
        /* 保留原行 */
    } finally {
        pending.value = false;
    }
}
/** 读取已保存的依据快照；只允许当前来源会话打开结果，不重新计算历史证据。 */
async function evidence(source: TagSource) {
    if (!props.tag || !source.id) return;
    const current = ++evidenceVersion;
    try {
        const result = await getTagEvidence(props.tag.tagCode, source.id);
        if (current !== evidenceVersion || !props.open || !sourceOpen.value) return;
        proof.value = result;
        evidenceOpen.value = true;
    } catch {
        /* HTTP层提示 */
    }
}
/** 来源写入成功后同步刷新汇总和明细，并通知标签管理页更新统计。 */
function changed() {
    void load();
    void loadSources();
    emit('changed');
}
const truthText = (v?: string) => ({ TRUE: '满足', FALSE: '不满足' }[v || ''] || '尚无');
</script>
<style scoped>
small {
    display: block;
    color: var(--el-text-color-secondary);
}
</style>
