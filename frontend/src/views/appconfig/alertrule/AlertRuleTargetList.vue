<template>
    <section v-loading="loading" class="target-list">
        <el-alert v-if="failed" title="标的加载失败" type="error" :closable="false">
            <el-button link @click="loadTargets">重试</el-button>
        </el-alert>
        <template v-else>
            <div class="target-tags">
                <el-tag
                    v-for="target in targets"
                    :key="target.id"
                    :closable="!deleting"
                    @close="removeTarget(target)"
                >
                    {{ target.targetName || target.targetCode }} {{ target.targetCode }}
                </el-tag>
                <span v-if="!loading && targets.length === 0">尚未绑定标的</span>
            </div>
            <el-pagination
                v-if="total > pageSize"
                v-model:current-page="pageNo"
                :page-size="pageSize"
                :total="total"
                layout="total, prev, pager, next"
                @current-change="loadTargets"
            />
        </template>
    </section>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { queryAlertRuleTargets, removeAlertRuleTarget } from '/@/api/alertrule/alertRuleApi';
import type { AlertRuleTarget } from '/@/types/alertrule/entity';

const props = withDefaults(defineProps<{
    ruleCode: string;
    refreshKey?: number;
}>(), { refreshKey: 0 });
const emit = defineEmits<{
    (e: 'changed'): void;
    (e: 'count', count: number): void;
}>();
const targets = ref<AlertRuleTarget[]>([]);
const pageNo = ref(1), total = ref(0), pageSize = 20;
const loading = ref(false), failed = ref(false), deleting = ref(false);
let session = 0, requestVersion = 0;
watch(() => props.ruleCode, () => {
    session++;
    requestVersion++;
    deleting.value = false;
    targets.value = [];
    pageNo.value = 1;
    void loadTargets();
}, { immediate: true, flush: 'sync' });
watch(() => props.refreshKey, () => { void loadTargets(); });
onBeforeUnmount(() => { session++; requestVersion++; });

async function loadTargets() {
    const version = ++requestVersion, code = props.ruleCode;
    if (!code)
        return;
    loading.value = true;
    failed.value = false;
    try {
        const page = await queryAlertRuleTargets(code, pageNo.value, pageSize);
        if (version !== requestVersion || code !== props.ruleCode)
            return;
        total.value = page.total;
        const lastPage = Math.max(1, Math.ceil(page.total / pageSize));
        if (pageNo.value > lastPage) {
            pageNo.value = lastPage;
            await loadTargets();
            return;
        }
        targets.value = page.records || [];
        emit('count', page.total);
    } catch {
        if (version === requestVersion)
            failed.value = true;
    } finally {
        if (version === requestVersion)
            loading.value = false;
    }
}

async function removeTarget(target: AlertRuleTarget) {
    if (deleting.value)
        return;
    const current = session, code = props.ruleCode;
    deleting.value = true;
    try {
        await removeAlertRuleTarget(code, target.targetType, target.targetCode);
        if (current !== session || code !== props.ruleCode)
            return;
        // 只有服务端确认后才移除标签；失败时保留原项。
        targets.value = targets.value.filter(item => item.id !== target.id);
        ElMessage.success('已解除关联');
        emit('changed');
        await loadTargets();
    } catch {
        if (current === session)
            ElMessage.error('解除关联失败，请重试');
    } finally {
        if (current === session)
            deleting.value = false;
    }
}
</script>

<style scoped>
.target-list {
    padding: 16px;
    min-height: 50px;
}

.target-tags {
    display: flex;
    gap: 10px;
    flex-wrap: wrap;
    margin-bottom: 12px;
}
</style>