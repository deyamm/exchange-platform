<template>
    <el-dialog
        :model-value="open"
        :title="value?.tagCode ? '编辑标签' : '新建标签'"
        width="560px"
        destroy-on-close
        @close="close"
    >
        <el-form label-width="90px" @submit.prevent>
            <el-form-item label="名称" required><el-input v-model="form.tagName" maxlength="128" /></el-form-item>
            <el-form-item label="适用类型">
                <el-select v-model="form.targetType" :disabled="!!value?.tagCode">
                    <el-option label="股票" value="STOCK" />
                    <el-option label="指数" value="INDEX" />
                </el-select>
            </el-form-item>
            <el-form-item label="分类"><el-input v-model="form.category" maxlength="64" /></el-form-item>
            <el-form-item label="颜色">
                <el-color-picker
                    v-model="form.color"
                    :predefine="['#409EFF', '#67C23A', '#E6A23C', '#F56C6C', '#909399']"
                />
            </el-form-item>
            <el-form-item label="公共说明">
                <el-input v-model="form.description" type="textarea" maxlength="1000" show-word-limit />
            </el-form-item>
            <el-form-item label="状态">
                <el-switch v-model="form.status" active-value="ENABLED" inactive-value="DISABLED" active-text="启用" />
            </el-form-item>
        </el-form>
        <template #footer>
            <el-button @click="close">取消</el-button>
            <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
        </template>
    </el-dialog>
</template>
<script setup lang="ts">
/** 标签公共定义编辑器，具体标的描述和依据由手工来源弹窗维护。 */
import { reactive, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { saveTag } from '/@/api/tag/tagApi';
import type { TagDefinition } from '/@/types/tag';
const props = defineProps<{ open: boolean; value?: TagDefinition; targetType?: 'STOCK' | 'INDEX' }>();
const emit = defineEmits<{ (e: 'update:open', v: boolean): void; (e: 'success', v: TagDefinition): void }>();
/** 构造本次编辑的独立默认值，继承入口传入的适用类型。 */
const defaults = (): TagDefinition => ({
    tagCode: '',
    tagName: '',
    targetType: props.targetType || 'STOCK',
    category: '',
    color: '#409EFF',
    description: '',
    status: 'ENABLED',
});
const form = reactive(defaults()),
    saving = ref(false);
let session = 0;
watch(
    () => [props.open, props.value] as const,
    () => {
        session++;
        saving.value = false;
        if (props.open) Object.assign(form, defaults(), props.value || {});
    },
    { immediate: true, flush: 'sync' }
);
/** 使当前会话失效，避免迟到的保存响应影响下次打开的弹窗。 */
function close() {
    session++;
    emit('update:open', false);
}
/** 校验名称与颜色后保存公共定义，使用会话序号隔离异步响应。 */
async function submit() {
    if (saving.value || !props.open) return;
    if (!form.tagName.trim() || !/^#[0-9a-f]{6}$/i.test(form.color || '')) {
        ElMessage.warning('请填写名称并选择颜色');
        return;
    }
    const current = session;
    saving.value = true;
    try {
        const saved = await saveTag({
            ...form,
            tagName: form.tagName.trim(),
            tagCode: form.tagCode || `TAG_${crypto.randomUUID()}`,
        });
        if (current !== session || !props.open) return;
        emit('success', saved);
        close();
    } catch {
        /* HTTP层展示错误，保留表单 */
    } finally {
        if (current === session) saving.value = false;
    }
}
</script>
