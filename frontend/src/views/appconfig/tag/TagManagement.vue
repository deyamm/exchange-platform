<template>
    <el-card shadow="never">
        <template #header>
            <div class="header">
                <span>标签管理</span>
                <el-button type="primary" @click="edit()">新建标签</el-button>
            </div>
        </template>
        <el-form inline @submit.prevent>
            <el-form-item label="关键字">
                <el-input v-model="query.keyword" clearable @keyup.enter="search" />
            </el-form-item>
            <el-form-item label="适用类型">
                <el-select v-model="query.targetType" clearable>
                    <el-option label="股票" value="STOCK" />
                    <el-option label="指数" value="INDEX" />
                </el-select>
            </el-form-item>
            <el-form-item label="分类"><el-input v-model="query.category" clearable /></el-form-item>
            <el-form-item label="状态">
                <el-select v-model="query.status" clearable>
                    <el-option label="启用" value="ENABLED" />
                    <el-option label="停用" value="DISABLED" />
                </el-select>
            </el-form-item>
            <el-form-item label="来源">
                <el-select v-model="query.sourceType" clearable>
                    <el-option label="手工" value="MANUAL" />
                    <el-option label="规则" value="RULE" />
                    <el-option label="两者" value="BOTH" />
                </el-select>
            </el-form-item>
            <el-button type="primary" @click="search">查询</el-button>
            <el-button @click="reset">重置</el-button>
        </el-form>
        <el-alert v-if="failed" title="标签加载失败，请重试" type="error" :closable="false">
            <el-button link @click="load">重试</el-button>
        </el-alert>
        <el-table :data="rows" v-loading="loading" row-key="tagCode" border>
            <el-table-column label="标签" min-width="130">
                <template #default="{ row }">
                    <el-tag :color="row.color" class="name">{{ row.tagName }}</el-tag>
                </template>
            </el-table-column>
            <el-table-column prop="category" label="分类" />
            <el-table-column label="类型">
                <template #default="{ row }">{{ row.targetType === 'STOCK' ? '股票' : '指数' }}</template>
            </el-table-column>
            <el-table-column prop="description" label="公共说明" min-width="170" show-overflow-tooltip />
            <el-table-column prop="ruleCount" label="关联规则" />
            <el-table-column prop="activeTargetCount" label="有效标的" />
            <el-table-column prop="pendingTargetCount" label="待确认标的" />
            <el-table-column label="状态">
                <template #default="{ row }">{{ row.status === 'ENABLED' ? '启用' : '停用' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="380">
                <template #default="{ row }">
                    <el-button link @click="edit(row)">编辑</el-button>
                    <el-button link :disabled="row.status !== 'ENABLED'" @click="select(row, 'manual')">
                        手工打标
                    </el-button>
                    <el-button link @click="select(row, 'targets')">查看标的</el-button>
                    <el-button link @click="select(row, 'rules')">关联规则</el-button>
                    <el-button link :disabled="pending" @click="toggle(row)">
                        {{ row.status === 'ENABLED' ? '停用' : '启用' }}
                    </el-button>
                    <el-button link type="danger" :disabled="pending" @click="remove(row)">删除</el-button>
                </template>
            </el-table-column>
        </el-table>
        <el-pagination
            v-model:current-page="query.pageNo"
            v-model:page-size="query.pageSize"
            :total="total"
            layout="total, sizes, prev, pager, next"
            @current-change="load"
            @size-change="search"
        />
        <TagEditorDialog v-model:open="editorOpen" :value="editing" @success="load" />
        <ManualTagDialog v-model:open="manualOpen" :tag="current" @success="load" />
        <TagTargetsDialog v-model:open="targetsOpen" :tag="current" @changed="load" @manage-rule="manage" />
        <TagRuleDialog
            v-model:open="rulesOpen"
            :tag="current"
            @changed="load"
            @manage-rule="manage"
            @create-rule="createRule"
        />
    </el-card>
</template>
<script setup lang="ts">
/** 共享标签管理入口，复用独立弹窗维护公共定义、手工来源和指标规则关联。 */
import { reactive, ref, onMounted, onBeforeUnmount } from 'vue';
import { ElMessageBox } from 'element-plus';
import { queryTags, setTagStatus, deleteTag } from '/@/api/tag/tagApi';
import type { TagDefinition, TagQuery } from '/@/types/tag';
import TagEditorDialog from './TagEditorDialog.vue';
import ManualTagDialog from './ManualTagDialog.vue';
import TagTargetsDialog from './TagTargetsDialog.vue';
import TagRuleDialog from './TagRuleDialog.vue';
const emit = defineEmits<{ (e: 'manage-rule', code: string): void; (e: 'create-rule', tag: TagDefinition): void }>();
const defaults = (): TagQuery => ({
    keyword: '',
    targetType: '',
    category: '',
    status: '',
    sourceType: '',
    pageNo: 1,
    pageSize: 20,
});
const query = reactive(defaults()),
    rows = ref<TagDefinition[]>([]),
    total = ref(0),
    loading = ref(false),
    failed = ref(false),
    pending = ref(false);
const current = ref<TagDefinition>(),
    editing = ref<TagDefinition>(),
    editorOpen = ref(false),
    manualOpen = ref(false),
    targetsOpen = ref(false),
    rulesOpen = ref(false);
let version = 0,
    alive = true;
onMounted(load);
onBeforeUnmount(() => {
    version++;
    alive = false;
});
/** 按当前条件加载标签页；请求序号阻止旧查询覆盖新筛选或已卸载页面。 */
async function load() {
    const request = ++version;
    loading.value = true;
    failed.value = false;
    try {
        const result = await queryTags({ ...query });
        if (request !== version) return;
        rows.value = result.records;
        total.value = result.total;
        if (query.pageNo! > 1 && !rows.value.length && result.total < (query.pageNo! - 1) * query.pageSize! + 1) {
            query.pageNo = Math.max(1, Math.ceil(result.total / query.pageSize!));
            void load();
        }
    } catch {
        if (request === version) failed.value = true;
    } finally {
        if (request === version) loading.value = false;
    }
}
/** 筛选条件变化后从第一页重新查询。 */
function search() {
    query.pageNo = 1;
    void load();
}
/** 恢复默认筛选并重新加载。 */
function reset() {
    Object.assign(query, defaults());
    void load();
}
/** 复制标签定义后编辑，避免取消弹窗时修改列表中的原对象。 */
function edit(tag?: TagDefinition) {
    editing.value = tag ? { ...tag } : undefined;
    editorOpen.value = true;
}
/** 共享标签上下文，打开手工打标、标的来源或规则关联弹窗。 */
function select(tag: TagDefinition, mode: string) {
    current.value = { ...tag };
    manualOpen.value = mode === 'manual';
    targetsOpen.value = mode === 'targets';
    rulesOpen.value = mode === 'rules';
}
/** 关闭来源弹窗并跳转到现有共享规则编辑入口。 */
function manage(code: string) {
    targetsOpen.value = false;
    rulesOpen.value = false;
    emit('manage-rule', code);
}
/** 从标签入口新建指标规则，并向上层传递预选输出标签。 */
function createRule() {
    if (current.value) {
        rulesOpen.value = false;
        emit('create-rule', current.value);
    }
}
/** 确认启停后保存；停用保留来源，重新启用要求自动来源重算。 */
async function toggle(tag: TagDefinition) {
    if (pending.value) return;
    pending.value = true;
    try {
        await ElMessageBox.confirm(
            tag.status === 'ENABLED'
                ? '停用后标签不再贡献当前结果，来源保留。'
                : '启用后手工来源恢复，自动来源重新计算。',
            '更改标签状态'
        );
        if (!alive) return;
        await setTagStatus(tag.tagCode, tag.status === 'ENABLED' ? 'DISABLED' : 'ENABLED');
        if (alive) void load();
    } catch {
        /* 保留原状态 */
    } finally {
        pending.value = false;
    }
}
/** 只允许删除未使用标签，已使用标签由后端拒绝删除并保留依据。 */
async function remove(tag: TagDefinition) {
    if (pending.value) return;
    pending.value = true;
    try {
        await ElMessageBox.confirm('只可删除从未使用的标签，已使用标签请停用。', '删除标签');
        if (!alive) return;
        await deleteTag(tag.tagCode);
        if (alive) void load();
    } catch {
        /* 保留原行 */
    } finally {
        pending.value = false;
    }
}
</script>
<style scoped>
.header {
    display: flex;
    justify-content: space-between;
    align-items: center;
}
.name {
    color: white;
}
.el-select {
    width: 120px;
}
</style>
