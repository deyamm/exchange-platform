<template>
    <el-dialog
        :model-value="open"
        title="管理规则标的"
        width="700px"
        destroy-on-close
        @close="close"
    >
        <p>{{ rule?.ruleName }} · {{ rule?.targetType === 'INDEX' ? '指数' : '股票' }}</p>
        <div class="add-target">
            <TargetSearchBox
                v-if="open && supported"
                :key="searchKey"
                v-model="selectedTarget"
                :target-type="rule?.targetType || 'STOCK'"
            />
            <el-button type="primary" :disabled="!canAdd" :loading="adding" @click="addTarget">添加标的</el-button>
        </div>
        <el-alert
            v-if="!supported || !rule?.metricAvailable || rule.status !== 'ENABLED'"
            title="请先启用规则并选择有效的股票或指数指标"
            type="warning"
            :closable="false"
        />
        <AlertRuleTargetList
            v-if="open && rule"
            :key="rule.ruleCode"
            :rule-code="rule.ruleCode"
            :refresh-key="revision"
            @changed="emit('changed')"
        />
    </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import TargetSearchBox from '/@/components/common/TargetSearchBox.vue';
import AlertRuleTargetList from './AlertRuleTargetList.vue';
import { addAlertRuleTarget } from '/@/api/alertrule/alertRuleApi';
import type { AlertRule } from '/@/types/alertrule/entity';
import type { TargetRef } from '/@/types/targetScope';

const props = defineProps<{
    open: boolean;
    rule?: AlertRule;
}>();
const emit = defineEmits<{
    (e: 'update:open', open: boolean): void;
    (e: 'changed'): void;
}>();
const selectedTarget = ref<TargetRef | null>(null);
const adding = ref(false), revision = ref(0), searchKey = ref(0);
let session = 0;
const supported = computed(() => ['STOCK', 'INDEX'].includes(props.rule?.targetType || ''));
const canAdd = computed(() => props.open && supported.value && props.rule?.metricAvailable && props.rule.status === 'ENABLED'
    && selectedTarget.value?.targetType === props.rule.targetType && Boolean(selectedTarget.value?.targetCode) && !adding.value);
watch(() => [props.open, props.rule?.ruleCode, props.rule?.targetType], () => {
    session++;
    selectedTarget.value = null;
    adding.value = false;
    revision.value = 0;
    searchKey.value++;
}, { immediate: true, flush: 'sync' });

function close() { session++; selectedTarget.value = null; emit('update:open', false); }

async function addTarget() {
    if (!canAdd.value || !selectedTarget.value || !props.rule)
        return;
    const current = session, code = props.rule.ruleCode, target = { ...selectedTarget.value };
    adding.value = true;
    try {
        await addAlertRuleTarget(code, target);
        if (current !== session || !props.open)
            return;
        selectedTarget.value = null;
        searchKey.value++;
        revision.value++;
        ElMessage.success('标的已添加');
        emit('changed');
    } catch {
        if (current === session)
            ElMessage.error('添加失败，请刷新规则后重试');
    } finally {
        if (current === session)
            adding.value = false;
    }
}
</script>

<style scoped>
.add-target {
    display: flex;
    align-items: center;
    gap: 12px;
    margin: 16px 0;
}

.add-target > :first-child {
    flex: 1;
}
</style>