<template>
    <div>
        <el-select
            :model-value="modelValue"
            filterable
            remote
            clearable
            :remote-method="search"
            :loading="loading"
            placeholder="搜索同类型标签"
            @update:model-value="(v) => emit('update:modelValue', v || '')"
        >
            <el-option
                v-if="modelValue && !rows.some((t) => t.tagCode === modelValue)"
                :value="modelValue"
                :label="selectedName || modelValue"
            />
            <el-option v-for="tag in rows" :key="tag.tagCode" :value="tag.tagCode" :label="tag.tagName" />
        </el-select>
        <el-button link type="primary" @click="creating = true">新建标签</el-button>
        <el-button v-if="pageNo * 50 < total" link :loading="loading" @click="load(true)">加载更多</el-button>
        <el-button v-if="failed" link @click="load()">加载失败，重试</el-button>
        <TagEditorDialog v-model:open="creating" :target-type="targetType" @success="created" />
    </div>
</template>
<script setup lang="ts">
/** 同类型启用标签远程选择器，支持分页和嵌套新建。 */
import { ref, watch, onBeforeUnmount } from 'vue';
import { queryTags } from '/@/api/tag/tagApi';
import type { TagDefinition } from '/@/types/tag';
import TagEditorDialog from './TagEditorDialog.vue';
const props = defineProps<{ modelValue: string; selectedName?: string; targetType?: 'STOCK' | 'INDEX' }>();
const emit = defineEmits<{ (e: 'update:modelValue', v: string): void }>();
const rows = ref<TagDefinition[]>([]),
    loading = ref(false),
    failed = ref(false),
    creating = ref(false),
    total = ref(0),
    pageNo = ref(1),
    keyword = ref('');
let version = 0;
onBeforeUnmount(() => version++);
watch(
    () => props.targetType,
    () => {
        rows.value = [];
        pageNo.value = 1;
        void load();
    },
    { immediate: true }
);
/** 远程搜索同类型的启用标签，关键词变化时重置分页。 */
function search(v: string) {
    keyword.value = v;
    pageNo.value = 1;
    void load();
}
/** 按需分页加载标签；加载更多保留已选项，并拒绝旧请求回写。 */
async function load(more = false) {
    const request = ++version;
    loading.value = true;
    failed.value = false;
    const page = more ? pageNo.value + 1 : pageNo.value;
    try {
        const result = await queryTags({
            keyword: keyword.value,
            targetType: props.targetType,
            status: 'ENABLED',
            pageNo: page,
            pageSize: 50,
        });
        if (request !== version) return;
        rows.value = more ? [...rows.value, ...result.records] : result.records;
        total.value = result.total;
        pageNo.value = page;
    } catch {
        if (request === version) failed.value = true;
    } finally {
        if (request === version) loading.value = false;
    }
}
/** 接收嵌套新建的标签，启用时选中该标签并刷新候选目录。 */
function created(tag: TagDefinition) {
    if (tag.status === 'ENABLED') emit('update:modelValue', tag.tagCode);
    pageNo.value = 1;
    void load();
}
</script>
