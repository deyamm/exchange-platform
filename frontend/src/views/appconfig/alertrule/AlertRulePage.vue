<template>
    <div class="application-config-page">
        <el-tabs v-model="tab">
            <el-tab-pane label="提醒规则" name="rules" />
            <el-tab-pane label="标签管理" name="tags" />
        </el-tabs>
        <TagManagement v-if="tab === 'tags'" :key="tagRevision" @manage-rule="manageRule" @create-rule="createForTag" />
        <el-card v-show="tab === 'rules'" shadow="never">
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
                    <el-select v-model="queryForm.metricCategory" clearable style="width: 130px" @change="handleSearch">
                        <el-option
                            v-for="item in METRIC_CATEGORY_OPTIONS"
                            :key="item.value"
                            :label="item.label"
                            :value="item.value"
                        />
                    </el-select>
                </el-form-item>
                <el-form-item label="适用类型">
                    <el-select v-model="queryForm.targetType" clearable style="width: 120px" @change="handleSearch">
                        <el-option label="股票" value="STOCK" />
                        <el-option label="指数" value="INDEX" />
                    </el-select>
                </el-form-item>
                <el-form-item label="输出方式">
                    <el-select v-model="queryForm.outputMode" clearable style="width: 130px">
                        <el-option label="提醒" value="NOTICE" />
                        <el-option label="标签" value="TAG" />
                        <el-option label="提醒与标签" value="BOTH" />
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
                        {{
                            row.targetType === 'STOCK'
                                ? '股票'
                                : row.targetType === 'INDEX'
                                ? '指数'
                                : row.targetType || '-'
                        }}
                    </template>
                </el-table-column>
                <el-table-column label="条件" min-width="130">
                    <template #default="{ row }">{{ conditionText(row) }}</template>
                </el-table-column>
                <el-table-column label="输出" min-width="160">
                    <template #default="{ row }">
                        <el-tag v-if="row.notificationEnabled !== false" size="small">提醒</el-tag>
                        <el-button v-for="tag in row.outputTags" :key="tag.tagCode" link @click="showTag(tag.tagCode)">
                            {{ tag.tagName }}{{ tag.status === 'DISABLED' ? '（已停用）' : '' }}
                        </el-button>
                    </template>
                </el-table-column>
                <el-table-column prop="activeTagTargetCount" label="标签命中" width="100" />
                <el-table-column prop="pendingTagTargetCount" label="待确认" width="90" />
                <el-table-column prop="targetCount" label="已绑定数量" width="110" />
                <el-table-column label="状态" width="90">
                    <template #default="{ row }">
                        <el-tag :type="COMMON_STATUS_TAG_TYPE[row.status as CommonStatus]">
                            {{ COMMON_STATUS_TEXT[row.status as CommonStatus] || row.status }}
                        </el-tag>
                    </template>
                </el-table-column>
                <el-table-column label="操作" width="340" fixed="right">
                    <template #default="{ row }">
                        <el-button link type="primary" :disabled="row.ruleType !== 'METRIC'" @click="openEdit(row)">
                            编辑
                        </el-button>
                        <el-button link type="primary" :disabled="row.ruleType !== 'METRIC'" @click="openTargets(row)">
                            管理标的
                        </el-button>
                        <el-button
                            v-if="row.outputTags?.length"
                            link
                            :disabled="refreshing === row.ruleCode"
                            @click="refreshTags(row)"
                        >
                            刷新标签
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
        <AlertRuleEditorDialog v-model:open="dialogVisible" :form-data="currentRow" @success="ruleSaved" />
        <AlertRuleTargetsDialog
            v-model:open="targetsVisible"
            :rule="currentRow"
            @changed="bindingsChanged(currentRow.ruleCode)"
        />
        <TagTargetsDialog v-model:open="tagTargetsOpen" :tag="selectedTag" @manage-rule="manageRule" />
    </div>
</template>

<script setup lang="ts">
/** 在原有规则入口增加标签管理页签，规则编辑和候选绑定仍复用既有组件。 */
import TagManagement from '/@/views/appconfig/tag/TagManagement.vue';
import TagTargetsDialog from '/@/views/appconfig/tag/TagTargetsDialog.vue';
import { getTag } from '/@/api/tag/tagApi';
import type { TagDefinition } from '/@/types/tag';
import { conditionText as temporalConditionText, type TemporalCondition } from '/@/types/metricAnalysis';
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import {
    queryAlertRulePage,
    getAlertRule,
    deleteAlertRule,
    updateAlertRuleStatus,
    refreshRuleTags,
} from '/@/api/alertrule/alertRuleApi';
import { createDefaultAlertRule, type AlertRule } from '/@/types/alertrule/entity';
import type { AlertRuleQueryParams } from '/@/types/alertrule/constants';
import type { CommonStatus } from '/@/types/appscene/constants';
import { COMMON_STATUS_OPTIONS, COMMON_STATUS_TEXT, COMMON_STATUS_TAG_TYPE } from '/@/types/appscene/view';
import { METRIC_CATEGORY_OPTIONS, METRIC_CATEGORY_TEXT } from '/@/types/appmetric/constants';
import AlertRuleEditorDialog from '/@/views/appconfig/alertrule/AlertRuleEditorDialog.vue';
import AlertRuleTargetsDialog from '/@/views/appconfig/alertrule/AlertRuleTargetsDialog.vue';
import AlertRuleTargetList from '/@/views/appconfig/alertrule/AlertRuleTargetList.vue';

const initialQuery = (): AlertRuleQueryParams => ({
    outputMode: '',
    keyword: '',
    metricCategory: '',
    targetType: '',
    status: '',
    pageNo: 1,
    pageSize: 20,
});
const tab = ref('rules'),
    tagRevision = ref(0),
    tagTargetsOpen = ref(false),
    selectedTag = ref<TagDefinition>(),
    refreshing = ref('');
const queryForm = reactive<AlertRuleQueryParams>(initialQuery());
const loading = ref(false),
    failed = ref(false),
    dialogVisible = ref(false),
    targetsVisible = ref(false);
const tableData = ref<AlertRule[]>([]),
    total = ref(0),
    currentRow = ref<AlertRule>(createDefaultAlertRule());
const expandedCodes = ref<string[]>([]),
    revisions = reactive<Record<string, number>>({});
let requestVersion = 0,
    editVersion = 0;
onBeforeUnmount(() => {
    requestVersion++;
    editVersion++;
});

/** 加载规则分页并同步当前展开、绑定管理上下文，拒绝过期查询响应。 */
async function fetchData() {
    const version = ++requestVersion;
    loading.value = true;
    failed.value = false;
    try {
        const page = await queryAlertRulePage({ ...queryForm });
        if (version !== requestVersion) return;
        total.value = page.total;
        const lastPage = Math.max(1, Math.ceil(page.total / (queryForm.pageSize || 20)));
        if ((queryForm.pageNo || 1) > lastPage) {
            queryForm.pageNo = lastPage;
            await fetchData();
            return;
        }
        tableData.value = page.records || [];
        expandedCodes.value = expandedCodes.value.filter((code) =>
            tableData.value.some((row) => row.ruleCode === code)
        );
        const active = tableData.value.find((row) => row.ruleCode === currentRow.value.ruleCode);
        if (active && targetsVisible.value) currentRow.value = { ...active };
    } catch {
        if (version === requestVersion) failed.value = true;
    } finally {
        if (version === requestVersion) loading.value = false;
    }
}

/** 规则输出变化后刷新列表，并重建标签管理视图以更新关联统计。 */
function ruleSaved() {
    tagRevision.value++;
    void fetchData();
}
/** 从标签来源或关联列表进入原有规则编辑入口。 */
async function manageRule(code: string) {
    tab.value = 'rules';
    tagTargetsOpen.value = false;
    await openEdit({ ruleCode: code } as AlertRule);
}
/** 从指定标签新建仅维护标签的规则，预填标签及适用标的类型。 */
function createForTag(tag: TagDefinition) {
    openCreate();
    currentRow.value = {
        ...currentRow.value,
        notificationEnabled: false,
        outputTags: [{ tagCode: tag.tagCode, tagName: tag.tagName }],
        targetType: tag.targetType,
    };
}
/** 按需读取标签定义后打开标的来源；沿用编辑请求序号避免迟到覆盖。 */
async function showTag(code: string) {
    const version = ++editVersion;
    try {
        const tag = await getTag(code);
        if (version !== editVersion) return;
        selectedTag.value = tag;
        tagTargetsOpen.value = true;
    } catch {}
}
/** 只请求异步重算并刷新待处理统计，实际计算仍由现有调度执行。 */
async function refreshTags(row: AlertRule) {
    if (refreshing.value) return;
    refreshing.value = row.ruleCode;
    try {
        await refreshRuleTags(row.ruleCode);
        ElMessage.success('已请求刷新，将由定时计算更新；可稍后查询');
        await fetchData();
    } catch {
    } finally {
        refreshing.value = '';
    }
}
function handleSearch() {
    queryForm.pageNo = 1;
    void fetchData();
}

function handleReset() {
    Object.assign(queryForm, initialQuery());
    void fetchData();
}

/** 每次新建使用完整默认值，清除上次编辑的输出标签与配置版本。 */
function openCreate() {
    editVersion++;
    currentRow.value = createDefaultAlertRule();
    dialogVisible.value = true;
}

/** 取得单条规则完整条件与版本，保留共享规则影响提示。 */
async function openEdit(row: AlertRule) {
    const version = ++editVersion;
    try {
        if (row.targetCount)
            await ElMessageBox.confirm(
                `编辑「${row.ruleName}」会影响全部 ${row.targetCount} 个已绑定标的，是否继续？`,
                '编辑共享规则',
                {
                    type: 'warning',
                }
            );
        const definition = await getAlertRule(row.ruleCode);
        if (version !== editVersion) return;
        currentRow.value = definition;
        dialogVisible.value = true;
    } catch {
        /* 取消或加载失败时保持列表。 */
    }
}

function openTargets(row: AlertRule) {
    editVersion++;
    currentRow.value = { ...row };
    targetsVisible.value = true;
}

function onExpand(_row: AlertRule, rows: AlertRule[]) {
    expandedCodes.value = rows.map((row) => row.ruleCode);
}

function bindingsChanged(code: string) {
    revisions[code] = (revisions[code] || 0) + 1;
    void fetchData();
}

/** 与分析页面共用条件说明，保留聚合窗口及连续观察定义。 */
function conditionText(row: AlertRule) {
    return temporalConditionText(row.condition as TemporalCondition);
}

async function remove(row: AlertRule) {
    try {
        await ElMessageBox.confirm(
            `确认删除「${row.ruleName}」及全部 ${row.targetCount || 0} 个标的关联？历史消息保留。`,
            '删除共享规则',
            {
                type: 'warning',
            }
        );
        await deleteAlertRule(row.ruleCode);
        ElMessage.success('删除成功');
        await fetchData();
    } catch {
        /* 取消或失败时保持列表。 */
    }
}

async function toggleStatus(row: AlertRule) {
    const status = row.status === 'ENABLED' ? 'DISABLED' : 'ENABLED';
    try {
        await ElMessageBox.confirm(
            `确认${status === 'DISABLED' ? '停用' : '启用'}「${row.ruleName}」？将影响全部 ${
                row.targetCount || 0
            } 个已绑定标的。`,
            '更改共享规则状态',
            { type: 'warning' }
        );
        await updateAlertRuleStatus(row.ruleCode, status);
        await fetchData();
    } catch {
        /* 取消或失败时保持原状态。 */
    }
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
