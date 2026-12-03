<template>
    <el-dialog
        :model-value="open"
        :title="formData?.ruleCode ? '编辑提醒规则' : '新建提醒规则'"
        width="1000px"
        destroy-on-close
        @close="close"
    >
        <el-alert
            v-if="formData?.targetCount"
            :title="`本次修改会影响全部 ${formData.targetCount} 个已绑定标的`"
            type="warning"
            :closable="false"
        />
        <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
            <el-form-item label="规则名称" prop="ruleName">
                <el-input v-model="form.ruleName" maxlength="128" />
            </el-form-item>
            <el-form-item label="指标" prop="metricCode">
                <el-tag v-if="selectedMetric" closable @close="clearMetric">{{ selectedMetric.metricName }}</el-tag>
                <span v-else>请选择一个数值指标</span>
                <el-button link type="primary" @click="metricDialogVisible = true">选择指标</el-button>
            </el-form-item>
            <el-form-item label="指标分类">{{ categoryText }}（继承指标）</el-form-item>
            <el-form-item label="适用标的类型">{{ typeText }}（继承指标）</el-form-item>
            <el-form-item label="触发条件">
                <MetricConditionEditor v-model="definition" :target-type="conditionTargetType" lock-left-metric />
            </el-form-item>
            <el-form-item label="执行结果">
                <el-checkbox v-model="notificationEnabled">发送提醒</el-checkbox>
                <el-checkbox v-model="maintainTag">维护标签</el-checkbox>
            </el-form-item>
            <el-form-item v-if="maintainTag" label="输出标签" required>
                <TagPicker
                    v-model="tagCode"
                    :selected-name="form.outputTags?.[0]?.tagName"
                    :target-type="conditionTargetType"
                />
                <small>修改输出会影响全部已绑定标的；旧标签自动来源将撤销，新标签重新计算。</small>
            </el-form-item>
            <el-form-item label="状态">
                <el-radio-group v-model="form.status">
                    <el-radio label="ENABLED">启用</el-radio>
                    <el-radio label="DISABLED">停用</el-radio>
                </el-radio-group>
            </el-form-item>
            <el-form-item label="说明">
                <el-input v-model="form.description" type="textarea" maxlength="500" />
            </el-form-item>
        </el-form>
        <MetricSelector
            :open="metricDialogVisible"
            selection-mode="SINGLE"
            :allowed-value-types="NUMERIC_TYPES"
            :selected-metric-codes="form.metricCode ? [form.metricCode] : []"
            @confirm="selectMetric"
            @cancel="metricDialogVisible = false"
        />
        <template #footer>
            <el-button @click="close">取消</el-button>
            <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
        </template>
    </el-dialog>
</template>

<script setup lang="ts">
/** 共享指标规则编辑器，以同一条件定义配置提醒和标签两种输出。 */
import TagPicker from '/@/views/appconfig/tag/TagPicker.vue';
import MetricConditionEditor from '/@/components/common/MetricConditionEditor.vue';
import { newTemporalCondition, type TemporalCondition } from '/@/types/metricAnalysis';
import { computed, reactive, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import type { FormInstance, FormRules } from 'element-plus';
import MetricSelector from '/@/components/common/MetricSelector.vue';
import type { SelectableMetric } from '/@/api/commonSelectorApi';
import { saveOrUpdateAlertRule } from '/@/api/alertrule/alertRuleApi';
import { createDefaultAlertRule, type AlertRule } from '/@/types/alertrule/entity';
import { METRIC_CATEGORY_TEXT } from '/@/types/appmetric/constants';

const props = defineProps<{
    open: boolean;
    formData?: AlertRule;
}>();
const emit = defineEmits<{
    (e: 'update:open', open: boolean): void;
    (e: 'success'): void;
}>();
const NUMERIC_TYPES = ['INTEGER', 'DECIMAL', 'NUMBER', 'NUMERIC', 'FLOAT', 'DOUBLE'];
const form = reactive<AlertRule>(createDefaultAlertRule());
const definition = ref<TemporalCondition>(newTemporalCondition(''));
const selectedMetric = ref<SelectableMetric | null>(null);
const formRef = ref<FormInstance>();
const saving = ref(false);
const notificationEnabled = ref(true),
    maintainTag = ref(false),
    tagCode = ref('');
const metricDialogVisible = ref(false);
let session = 0;
const categoryText = computed(
    () => METRIC_CATEGORY_TEXT[selectedMetric.value?.metricCategory as keyof typeof METRIC_CATEGORY_TEXT] || '-'
);
const conditionTargetType = computed(() =>
    selectedMetric.value?.targetType === 'INDEX'
        ? 'INDEX'
        : selectedMetric.value?.targetType === 'STOCK'
        ? 'STOCK'
        : undefined
);
const typeText = computed(() =>
    selectedMetric.value?.targetType === 'STOCK' ? '股票' : selectedMetric.value?.targetType === 'INDEX' ? '指数' : '-'
);
const rules: FormRules = {
    ruleName: [{ required: true, message: '请输入规则名称', trigger: 'blur' }],
    metricCode: [{ required: true, message: '请选择指标', trigger: 'change' }],
};
watch(
    () => [props.open, props.formData?.ruleCode] as const,
    () => {
        session++;
        saving.value = false;
        metricDialogVisible.value = false;
        if (!props.open) return;
        Object.assign(form, createDefaultAlertRule(), props.formData || {});
        notificationEnabled.value = form.notificationEnabled !== false;
        tagCode.value = form.outputTags?.[0]?.tagCode || '';
        maintainTag.value = !!tagCode.value;
        definition.value =
            form.condition && (form.condition as TemporalCondition).left
                ? JSON.parse(JSON.stringify(form.condition))
                : newTemporalCondition(form.metricCode || '');
        // 元数据直接来自单条规则响应，不依赖指标目录前 200 条。
        selectedMetric.value = form.metricCode
            ? {
                    metricCode: form.metricCode,
                    metricName: form.metricName || form.metricCode,
                    metricCategory: form.metricCategory || '',
                    targetType: form.targetType || undefined,
                    unit: form.unit,
                }
            : null;
    },
    { immediate: true, flush: 'sync' }
);

/** 切换指标时重置条件；跨标的类型清空标签，同类型保留入口预选标签。 */
function selectMetric(codes: string[], metrics: SelectableMetric[]) {
    if (!props.open) return;
    const metric =
        metrics.find((item) => item.metricCode === codes[0]) ||
        (selectedMetric.value?.metricCode === codes[0] ? selectedMetric.value : null);
    if (!metric || !['STOCK', 'INDEX'].includes(metric.targetType || '')) {
        ElMessage.warning('请选择股票或指数数值指标');
        return;
    }
    if ((selectedMetric.value?.targetType || form.targetType) !== metric.targetType) {
        tagCode.value = '';
    }
    selectedMetric.value = metric;
    form.targetType = metric.targetType;
    form.metricCode = metric.metricCode;
    definition.value = newTemporalCondition(metric.metricCode);
    metricDialogVisible.value = false;
}

/** 清除主指标及条件左侧定义，等待用户重新选择。 */
function clearMetric() {
    selectedMetric.value = null;
    form.metricCode = '';
    definition.value = newTemporalCondition('');
}

/** 使本次编辑会话失效，防止迟到的保存请求影响下一次编辑。 */
function close() {
    session++;
    metricDialogVisible.value = false;
    emit('update:open', false);
}

/** 保存完整 V2 条件；会话序号防止旧弹窗请求更新重新打开的编辑状态。 */
async function submit() {
    if (!props.open || saving.value) return;
    const current = session;
    try {
        await formRef.value?.validate();
    } catch {
        return;
    }
    if (current !== session || !props.open) return;
    if (!form.ruleName.trim() || !definition.value.left.metricCode) return;
    if (!notificationEnabled.value && !maintainTag.value) {
        ElMessage.warning('至少开启提醒或标签输出');
        return;
    }
    if (maintainTag.value && !tagCode.value) {
        ElMessage.warning('请选择输出标签');
        return;
    }
    saving.value = true;
    try {
        await saveOrUpdateAlertRule({
            ruleCode: form.ruleCode || `METRIC_${crypto.randomUUID()}`,
            ruleName: form.ruleName.trim(),
            ruleType: 'METRIC',
            metricCode: definition.value.left.metricCode,
            condition: definition.value,
            status: form.status,
            description: form.description,
            notificationEnabled: notificationEnabled.value,
            tagCodes: maintainTag.value ? [tagCode.value] : [],
            ...(form.configVersion !== undefined ? { expectedConfigVersion: form.configVersion } : {}),
        });
        if (current !== session || !props.open) return;
        ElMessage.success('规则已保存');
        emit('success');
        close();
    } catch {
        /* HTTP 层显示业务错误，保留表单供重试。 */
    } finally {
        if (current === session) saving.value = false;
    }
}
</script>

<style scoped>
.condition-row {
    display: flex;
    align-items: center;
    gap: 8px;
}

.el-alert {
    margin-bottom: 16px;
}
</style>
