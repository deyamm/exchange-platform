<template>
    <el-dialog
        :model-value="open"
        :title="`手工打标 · ${tag?.tagName || ''}`"
        width="680px"
        destroy-on-close
        @close="close"
    >
        <el-form label-width="100px">
            <el-form-item label="标的" required>
                <TargetSearchBox v-if="tag" :key="session" :target-type="tag.targetType" @select="select" />
                <el-space wrap>
                    <el-tag
                        v-for="target in selected"
                        :key="target.targetCode"
                        closable
                        @close="selected = selected.filter((t) => t.targetCode !== target.targetCode)"
                    >
                        {{ target.targetName }} {{ target.targetCode }}
                    </el-tag>
                </el-space>
                <small>最多200个标的；重复打标更新现有手工来源。</small>
            </el-form-item>
            <el-form-item label="特征描述">
                <el-input v-model="description" type="textarea" maxlength="2000" show-word-limit />
            </el-form-item>
            <el-form-item label="判断依据">
                <el-input v-model="basis" type="textarea" maxlength="10000" show-word-limit />
            </el-form-item>
            <el-form-item label="复核日期">
                <el-date-picker v-model="reviewAt" value-format="YYYY-MM-DDTHH:mm:ss" clearable />
                <small>到期仅供复核，不会自动撤销。</small>
            </el-form-item>
        </el-form>
        <template #footer>
            <el-button @click="close">取消</el-button>
            <el-button type="primary" :loading="saving" :disabled="!selected.length" @click="submit">
                保存手工标签
            </el-button>
        </template>
    </el-dialog>
</template>
<script setup lang="ts">
/** 共享手工来源编辑器，支持批量选择标的与维护特征、依据及复核日期。 */
import { ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import TargetSearchBox from '/@/components/common/TargetSearchBox.vue';
import { saveManualTags } from '/@/api/tag/tagApi';
import type { TagDefinition, TagSource } from '/@/types/tag';
import type { TargetRef } from '/@/types/targetScope';
const props = defineProps<{ open: boolean; tag?: TagDefinition; target?: TargetRef; source?: TagSource }>();
const emit = defineEmits<{ (e: 'update:open', v: boolean): void; (e: 'success'): void }>();
const selected = ref<TargetRef[]>([]),
    description = ref(''),
    basis = ref(''),
    reviewAt = ref<string | null>(null),
    saving = ref(false),
    session = ref(0);
// 每次打开重新初始化来源表单，保存回调只允许更新当前会话。
watch(
    () => [props.open, props.tag?.tagCode] as const,
    () => {
        session.value++;
        saving.value = false;
        if (props.open) {
            selected.value = props.target ? [props.target] : [];
            description.value = props.source?.featureDescription || '';
            basis.value = props.source?.judgementBasis || '';
            reviewAt.value = props.source?.reviewAt || null;
        }
    },
    { immediate: true, flush: 'sync' }
);
/** 关闭时递增会话序号，阻止旧保存请求关闭重新打开的弹窗。 */
function close() {
    session.value++;
    emit('update:open', false);
}
/** 对候选标的去重并限制最多 200 项，服务端仍会统一校验已发布身份。 */
function select(target: TargetRef) {
    if (selected.value.some((t) => t.targetCode === target.targetCode)) return;
    if (selected.value.length >= 200) {
        ElMessage.warning('最多选择200个标的');
        return;
    }
    selected.value.push(target);
}
/** 批量保存具体标的的特征描述、依据和复核日期，与标签公共说明分开维护。 */
async function submit() {
    if (!props.open || !props.tag || saving.value || !selected.value.length) return;
    const current = session.value;
    saving.value = true;
    try {
        await saveManualTags(props.tag.tagCode, {
            targets: selected.value.map(({ targetType, targetCode }) => ({ targetType, targetCode })),
            featureDescription: description.value,
            judgementBasis: basis.value,
            reviewAt: reviewAt.value,
        });
        if (current !== session.value || !props.open) return;
        ElMessage.success('手工标签已保存');
        emit('success');
        close();
    } catch {
        /* 保留输入供重试 */
    } finally {
        if (current === session.value) saving.value = false;
    }
}
</script>
