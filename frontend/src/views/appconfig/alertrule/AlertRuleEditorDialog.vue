<template>
    <el-dialog
        :model-value="open"
        :title="formData?.ruleCode ? '编辑提醒规则' : '新建提醒规则'"
        width="620px"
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
            <el-form-item label="触发条件" prop="threshold">
                <div class="condition-row">
                    <el-select v-model="form.operator" style="width: 120px">
                        <el-option
                            v-for="item in OPERATORS"
                            :key="item.value"
                            :label="item.label"
                            :value="item.value"
                        />
                    </el-select>
                    <el-input-number v-model="form.threshold" :controls="false" />
                    <span>{{ selectedMetric?.unit || '' }}</span>
                </div>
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
const OPERATORS = [{ label: '大于', value: 'GT' }, { label: '大于等于', value: 'GTE' }, { label: '小于', value: 'LT' }, { label: '小于等于', value: 'LTE' }, { label: '等于', value: 'EQ' }, { label: '不等于', value: 'NE' }];
const form = reactive<AlertRule>(createDefaultAlertRule());
const selectedMetric = ref<SelectableMetric | null>(null);
const formRef = ref<FormInstance>();
const saving = ref(false);
const metricDialogVisible = ref(false);
let session = 0;
const categoryText = computed(() => METRIC_CATEGORY_TEXT[selectedMetric.value?.metricCategory as keyof typeof METRIC_CATEGORY_TEXT] || '-');
const typeText = computed(() => selectedMetric.value?.targetType === 'STOCK' ? '股票' : selectedMetric.value?.targetType === 'INDEX' ? '指数' : '-');
const rules: FormRules = {
    ruleName: [{ required: true, message: '请输入规则名称', trigger: 'blur' }],
    metricCode: [{ required: true, message: '请选择指标', trigger: 'change' }],
    threshold: [{ required: true, message: '请输入阈值', trigger: 'change' }],
};
watch(() => [props.open, props.formData?.ruleCode] as const, () => {
    session++;
    saving.value = false;
    metricDialogVisible.value = false;
    if (!props.open)
        return;
    Object.assign(form, createDefaultAlertRule(), props.formData || {});
    const condition = (form.condition || {}) as {
        operator?: AlertRule['operator'];
        threshold?: number;
    };
    form.operator = props.formData?.operator || condition.operator || 'GTE';
    form.threshold = props.formData?.threshold ?? condition.threshold;
    // 元数据直接来自单条规则响应，不依赖指标目录前 200 条。
    selectedMetric.value = form.metricCode ? { metricCode: form.metricCode, metricName: form.metricName || form.metricCode,
        metricCategory: form.metricCategory || '', targetType: form.targetType || undefined, unit: form.unit } : null;
}, { immediate: true, flush: 'sync' });

function selectMetric(codes: string[], metrics: SelectableMetric[]) {
    if (!props.open)
        return;
    const metric = metrics.find(item => item.metricCode === codes[0]) || (selectedMetric.value?.metricCode === codes[0] ? selectedMetric.value : null);
    if (!metric || !['STOCK', 'INDEX'].includes(metric.targetType || '')) {
        ElMessage.warning('请选择股票或指数数值指标');
        return;
    }
    selectedMetric.value = metric;
    form.metricCode = metric.metricCode;
    metricDialogVisible.value = false;
}

function clearMetric() { selectedMetric.value = null; form.metricCode = ''; }

function close() { session++; metricDialogVisible.value = false; emit('update:open', false); }

async function submit() {
    if (!props.open || saving.value)
        return;
    const current = session;
    try {
        await formRef.value?.validate();
    } catch {
        return;
    }
    if (current !== session || !props.open)
        return;
    if (!form.ruleName.trim() || !form.metricCode || !form.operator || form.threshold === undefined || !Number.isFinite(form.threshold))
        return;
    saving.value = true;
    try {
        await saveOrUpdateAlertRule({ ruleCode: form.ruleCode || `METRIC_${crypto.randomUUID()}`, ruleName: form.ruleName.trim(), ruleType: 'METRIC',
            metricCode: form.metricCode, operator: form.operator, threshold: form.threshold, status: form.status, description: form.description });
        if (current !== session || !props.open)
            return;
        ElMessage.success('规则已保存');
        emit('success');
        close();
    } catch { /* HTTP 层显示业务错误，保留表单供重试。 */ }
    finally {
        if (current === session)
            saving.value = false;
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