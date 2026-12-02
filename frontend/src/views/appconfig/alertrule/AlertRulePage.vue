<template>
    <div class="application-config-page">
        <el-card shadow="never">
            <template #header>
                <div class="card-header">
                    <span>提醒规则</span>
                    <el-button type="primary" @click="openCreate">新建规则</el-button>
                </div>
            </template>
            <el-form :model="queryForm" inline>
                <el-form-item label="关键字">
                    <el-input
                        v-model="queryForm.keyword"
                        clearable
                        placeholder="规则编码/名称"
                        @keyup.enter="handleSearch"
                    />
                </el-form-item>
                <el-form-item label="指标分类">
                    <el-select
                        v-model="queryForm.metricCategory"
                        clearable
                        style="width: 130px"
                        @change="handleSearch"
                    >
                        <el-option
                            v-for="item in METRIC_CATEGORY_OPTIONS"
                            :key="item.value"
                            :label="item.label"
                            :value="item.value"
                        />
                    </el-select>
                </el-form-item>
                <el-form-item label="适用类型">
                    <el-select
                        v-model="queryForm.targetType"
                        clearable
                        style="width: 120px"
                        @change="handleSearch"
                    >
                        <el-option label="股票" value="STOCK" />
                        <el-option label="指数" value="INDEX" />
                    </el-select>
                </el-form-item>
                <el-form-item label="状态">
                    <el-select v-model="queryForm.status" clearable style="width: 120px">
                        <el-option
                            v-for="item in COMMON_STATUS_OPTIONS"
                            :key="item.value"
                            :label="item.label"
                            :value="item.value"
                        />
                    </el-select>
                </el-form-item>
                <el-form-item>
                    <el-button type="primary" @click="handleSearch">查询</el-button>
                    <el-button @click="handleReset">重置</el-button>
                </el-form-item>
            </el-form>
            <el-alert v-if="failed" title="规则加载失败，请重试" type="error" :closable="false">
                <el-button link @click="fetchData">重试</el-button>
            </el-alert>
            <el-table
                v-loading="loading"
                :data="tableData"
                row-key="ruleCode"
                :expand-row-keys="expandedCodes"
                border
                @expand-change="onExpand"
            >
                <el-table-column type="expand">
                    <template #default="{ row }">
                        <AlertRuleTargetList
                            v-if="expandedCodes.includes(row.ruleCode)"
                            :rule-code="row.ruleCode"
                            :refresh-key="revisions[row.ruleCode] || 0"
                            @count="row.targetCount = $event"
                            @changed="bindingsChanged(row.ruleCode)"
                        />
                    </template>
                </el-table-column>
                <el-table-column prop="ruleName" label="规则名称" min-width="150" />
                <el-table-column label="指标" min-width="160">
                    <template #default="{ row }">
                        {{ row.metricName || row.metricCode }}
                        <el-tag v-if="!row.metricAvailable" type="warning" size="small">指标不可用</el-tag>
                    </template>
                </el-table-column>
                <el-table-column label="指标分类" width="110">
                    <template #default="{ row }">
                        {{ METRIC_CATEGORY_TEXT[row.metricCategory as keyof typeof METRIC_CATEGORY_TEXT] || '-' }}
                    </template>
                </el-table-column>
                <el-table-column label="适用类型" width="100">
                    <template #default="{ row }">
                        {{ row.targetType === 'STOCK' ? '股票' : row.targetType === 'INDEX' ? '指数' : row.targetType || '-' }}
                    </template>
                </el-table-column>
                <el-table-column label="条件" min-width="130">
                    <template #default="{ row }">{{ conditionText(row) }}</template>
                </el-table-column>
                <el-table-column prop="targetCount" label="已绑定数量" width="110" />
                <el-table-column label="状态" width="90">
                    <template #default="{ row }">
                        <el-tag :type="COMMON_STATUS_TAG_TYPE[row.status as CommonStatus]">
                            {{ COMMON_STATUS_TEXT[row.status as CommonStatus] || row.status }}
                        </el-tag>
                    </template>
                </el-table-column>
                <el-table-column label="操作" width="260" fixed="right">
                    <template #default="{ row }">
                        <el-button
                            link
                            type="primary"
                            :disabled="row.ruleType !== 'METRIC'"
                            @click="openEdit(row)"
                        >
                            编辑
                        </el-button>
                        <el-button
                            link
                            type="primary"
                            :disabled="row.ruleType !== 'METRIC'"
                            @click="openTargets(row)"
                        >
                            管理标的
                        </el-button>
                        <el-button link @click="toggleStatus(row)">
                            {{ row.status === 'ENABLED' ? '停用' : '启用' }}
                        </el-button>
                        <el-button link type="danger" @click="remove(row)">删除</el-button>
                    </template>
                </el-table-column>
            </el-table>
            <el-pagination
                v-model:current-page="queryForm.pageNo"
                v-model:page-size="queryForm.pageSize"
                :total="total"
                layout="total, sizes, prev, pager, next"
                @current-change="fetchData"
                @size-change="handleSearch"
            />
        </el-card>
        <AlertRuleEditorDialog v-model:open="dialogVisible" :form-data="currentRow" @success="fetchData" />
        <AlertRuleTargetsDialog
            v-model:open="targetsVisible"
            :rule="currentRow"
            @changed="bindingsChanged(currentRow.ruleCode)"
        />
    </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { queryAlertRulePage, getAlertRule, deleteAlertRule, updateAlertRuleStatus } from '/@/api/alertrule/alertRuleApi';
import { createDefaultAlertRule, type AlertRule } from '/@/types/alertrule/entity';
import type { AlertRuleQueryParams } from '/@/types/alertrule/constants';
import type { CommonStatus } from '/@/types/appscene/constants';
import { COMMON_STATUS_OPTIONS, COMMON_STATUS_TEXT, COMMON_STATUS_TAG_TYPE } from '/@/types/appscene/view';
import { METRIC_CATEGORY_OPTIONS, METRIC_CATEGORY_TEXT } from '/@/types/appmetric/constants';
import AlertRuleEditorDialog from '/@/views/appconfig/alertrule/AlertRuleEditorDialog.vue';
import AlertRuleTargetsDialog from '/@/views/appconfig/alertrule/AlertRuleTargetsDialog.vue';
import AlertRuleTargetList from '/@/views/appconfig/alertrule/AlertRuleTargetList.vue';

const initialQuery = (): AlertRuleQueryParams => ({ keyword: '', metricCategory: '', targetType: '', status: '', pageNo: 1, pageSize: 20 });
const queryForm = reactive<AlertRuleQueryParams>(initialQuery());
const loading = ref(false), failed = ref(false), dialogVisible = ref(false), targetsVisible = ref(false);
const tableData = ref<AlertRule[]>([]), total = ref(0), currentRow = ref<AlertRule>(createDefaultAlertRule());
const expandedCodes = ref<string[]>([]), revisions = reactive<Record<string, number>>({});
let requestVersion = 0, editVersion = 0;
onBeforeUnmount(() => { requestVersion++; editVersion++; });

async function fetchData() {
    const version = ++requestVersion;
    loading.value = true;
    failed.value = false;
    try {
        const page = await queryAlertRulePage({ ...queryForm });
        if (version !== requestVersion)
            return;
        total.value = page.total;
        const lastPage = Math.max(1, Math.ceil(page.total / (queryForm.pageSize || 20)));
        if ((queryForm.pageNo || 1) > lastPage) {
            queryForm.pageNo = lastPage;
            await fetchData();
            return;
        }
        tableData.value = page.records || [];
        expandedCodes.value = expandedCodes.value.filter(code => tableData.value.some(row => row.ruleCode === code));
        const active = tableData.value.find(row => row.ruleCode === currentRow.value.ruleCode);
        if (active && targetsVisible.value)
            currentRow.value = { ...active };
    } catch {
        if (version === requestVersion)
            failed.value = true;
    } finally {
        if (version === requestVersion)
            loading.value = false;
    }
}

function handleSearch() { queryForm.pageNo = 1; void fetchData(); }

function handleReset() { Object.assign(queryForm, initialQuery()); void fetchData(); }

function openCreate() { editVersion++; currentRow.value = createDefaultAlertRule(); dialogVisible.value = true; }

async function openEdit(row: AlertRule) {
    const version = ++editVersion;
    try {
        if (row.targetCount)
            await ElMessageBox.confirm(`编辑「${row.ruleName}」会影响全部 ${row.targetCount} 个已绑定标的，是否继续？`, '编辑共享规则', { type: 'warning' });
        const definition = await getAlertRule(row.ruleCode);
        if (version !== editVersion)
            return;
        currentRow.value = definition;
        dialogVisible.value = true;
    } catch { /* 取消或加载失败时保持列表。 */ }
}

function openTargets(row: AlertRule) { editVersion++; currentRow.value = { ...row }; targetsVisible.value = true; }

function onExpand(_row: AlertRule, rows: AlertRule[]) { expandedCodes.value = rows.map(row => row.ruleCode); }

function bindingsChanged(code: string) { revisions[code] = (revisions[code] || 0) + 1; void fetchData(); }

function conditionText(row: AlertRule) {
    const labels: Record<string, string> = { GT: '>', GTE: '≥', LT: '<', LTE: '≤', EQ: '=', NE: '≠' };
    return `${labels[row.operator || ''] || row.operator || '-'} ${row.threshold ?? ''}${row.unit || ''}`;
}

async function remove(row: AlertRule) {
    try {
        await ElMessageBox.confirm(`确认删除「${row.ruleName}」及全部 ${row.targetCount || 0} 个标的关联？历史消息保留。`, '删除共享规则', { type: 'warning' });
        await deleteAlertRule(row.ruleCode);
        ElMessage.success('删除成功');
        await fetchData();
    } catch { /* 取消或失败时保持列表。 */ }
}

async function toggleStatus(row: AlertRule) {
    const status = row.status === 'ENABLED' ? 'DISABLED' : 'ENABLED';
    try {
        await ElMessageBox.confirm(`确认${status === 'DISABLED' ? '停用' : '启用'}「${row.ruleName}」？将影响全部 ${row.targetCount || 0} 个已绑定标的。`, '更改共享规则状态', { type: 'warning' });
        await updateAlertRuleStatus(row.ruleCode, status);
        await fetchData();
    } catch { /* 取消或失败时保持原状态。 */ }
}
onMounted(fetchData);
</script>

<style scoped>
.application-config-page {
    padding: 16px;
    min-height: 100%;
}

.card-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
}

.el-pagination {
    margin-top: 16px;
    justify-content: flex-end;
}
</style>