<template>
    <el-dialog
        :model-value="open"
        title="添加提醒"
        width="860px"
        destroy-on-close
        @close="close"
    >
        <p>{{ targetName || targetCode }} {{ targetCode }} · {{ targetType === 'INDEX' ? '指数' : '股票' }}</p>
        <el-form inline>
            <el-form-item label="指标分类">
                <el-select v-model="category" style="width: 130px">
                    <el-option
                        v-for="(label, value) in METRIC_CATEGORY_TEXT"
                        :key="value"
                        :label="label"
                        :value="value"
                    />
                </el-select>
            </el-form-item>
            <el-form-item label="关键字">
                <el-input v-model="keyword" clearable placeholder="规则名称或编码" />
            </el-form-item>
        </el-form>
        <el-alert v-if="failed" title="规则加载失败，请重试" type="error" :closable="false">
            <el-button link @click="loadRules">重试</el-button>
        </el-alert>
        <el-table v-loading="loading" :data="records" row-key="ruleCode">
            <el-table-column prop="ruleName" label="规则" min-width="150" />
            <el-table-column prop="metricName" label="指标" min-width="120" />
            <el-table-column label="分类" width="90">
                <template #default="{ row }">
                    {{ METRIC_CATEGORY_TEXT[row.metricCategory as keyof typeof METRIC_CATEGORY_TEXT] || row.metricCategory }}
                </template>
            </el-table-column>
            <el-table-column label="条件" min-width="120">
                <template #default="{ row }">{{ conditionText(row) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="110">
                <template #default="{ row }">
                    <el-button
                        link
                        type="primary"
                        :disabled="row.boundToTarget || Boolean(pending[row.ruleCode]) || loading"
                        :loading="Boolean(pending[row.ruleCode])"
                        @click="bind(row)"
                    >
                        {{ row.boundToTarget ? '已添加' : '添加' }}
                    </el-button>
                </template>
            </el-table-column>
            <template #empty>{{ failed ? '加载失败，可点击重试' : '暂无可用规则，请到提醒规则页配置' }}</template>
        </el-table>
        <el-pagination
            v-model:current-page="pageNo"
            :page-size="pageSize"
            :total="total"
            layout="total, prev, pager, next"
        />
        <p class="hint">添加后将在下一次定时评估时生效。</p>
    </el-dialog>
</template>

<script setup lang="ts">
import { onBeforeUnmount, reactive, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { queryAlertRulePage, addAlertRuleTarget } from '/@/api/alertrule/alertRuleApi';
import type { AlertRule } from '/@/types/alertrule/entity';
import type { TargetType } from '/@/types/targetScope';
import { METRIC_CATEGORY_TEXT, type MetricCategoryFilter } from '/@/types/appmetric/constants';

const props = defineProps<{
    open: boolean;
    targetType: TargetType;
    targetCode?: string;
    targetName?: string;
}>();
const emit = defineEmits<{
    (e: 'update:open', open: boolean): void;
}>();
const category = ref<MetricCategoryFilter>('ALL'), keyword = ref(''), pageNo = ref(1), pageSize = 20, total = ref(0);
const records = ref<AlertRule[]>([]), loading = ref(false), failed = ref(false);
const pending = reactive<Record<string, number>>({});
let session = 0, requestVersion = 0, mutationVersion = 0;
watch(() => [props.open, props.targetType, props.targetCode], () => {
    session++;
    requestVersion++;
    category.value = 'ALL';
    keyword.value = '';
    pageNo.value = 1;
    records.value = [];
    total.value = 0;
    Object.keys(pending).forEach(key => delete pending[key]);
}, { immediate: true, flush: 'sync' });
watch([category, keyword], () => { pageNo.value = 1; }, { flush: 'sync' });
watch(() => [props.open, props.targetType, props.targetCode, category.value, keyword.value, pageNo.value], () => {
    if (props.open && props.targetCode)
        void loadRules();
    else {
        requestVersion++;
        loading.value = false;
    }
}, { immediate: true });
onBeforeUnmount(() => { session++; requestVersion++; });

function close() { session++; requestVersion++; emit('update:open', false); }

async function loadRules() {
    const version = ++requestVersion;
    const code = props.targetCode, type = props.targetType;
    if (!props.open || !code)
        return;
    loading.value = true;
    failed.value = false;
    records.value = [];
    try {
        const page = await queryAlertRulePage({ selectable: true, targetType: type, bindingTargetCode: code,
            metricCategory: category.value === 'ALL' ? '' : category.value, keyword: keyword.value.trim(), pageNo: pageNo.value, pageSize });
        if (version !== requestVersion || !props.open)
            return;
        total.value = page.total;
        const lastPage = Math.max(1, Math.ceil(page.total / pageSize));
        if (pageNo.value > lastPage) {
            pageNo.value = lastPage;
            return;
        }
        records.value = page.records || [];
    } catch {
        if (version === requestVersion && props.open)
            failed.value = true;
    } finally {
        if (version === requestVersion)
            loading.value = false;
    }
}

async function bind(rule: AlertRule) {
    if (!props.open || !props.targetCode || rule.boundToTarget || pending[rule.ruleCode] || loading.value)
        return;
    const current = session, operation = ++mutationVersion, code = props.targetCode, type = props.targetType;
    pending[rule.ruleCode] = operation;
    try {
        await addAlertRuleTarget(rule.ruleCode, { targetType: type, targetCode: code });
        if (current !== session || !props.open)
            return;
        ElMessage.success('提醒已添加');
        // 重新读取权威绑定状态，同时使添加前发出的查询失效。
        await loadRules();
    } catch {
        if (current !== session || !props.open)
            return;
        ElMessage.error('添加失败，已刷新可用规则');
        await loadRules();
    } finally {
        if (current === session && pending[rule.ruleCode] === operation)
            delete pending[rule.ruleCode];
    }
}

function conditionText(rule: AlertRule) {
    const labels: Record<string, string> = { GT: '>', GTE: '≥', LT: '<', LTE: '≤', EQ: '=', NE: '≠' };
    return `${labels[rule.operator || ''] || rule.operator || '-'} ${rule.threshold ?? ''}${rule.unit || ''}`;
}
</script>

<style scoped>
.el-pagination {
    margin-top: 16px;
    justify-content: flex-end;
}

.hint {
    color: var(--el-text-color-secondary);
    font-size: 13px;
}
</style>