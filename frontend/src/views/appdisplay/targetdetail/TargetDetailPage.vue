<template>
    <div class="target-detail-center-page">
        <div v-loading="detailLoading" class="page-content">
            <template v-if="shell">
                <TargetHeaderCard
                    :target="shell.targetProfile"
                    :quote="shell.quote"
                    :overview="overview?.overview"
                    @refresh="handleSearch"
                    @watch="handleWatch"
                    @create-alert="handleCreateAlert"
                />

                <TargetMetricCards :cards="shell.metricCards || []" />

                <TargetOverviewPanel :overview="overview?.overview || {}" />

                <div class="content-grid">
                    <!-- 多个tab：各 Tab 使用自己的接口按需加载 -->
                    <div class="main-content">
                        <TargetMainTabs
                            :target="shell.targetProfile"
                            :quote="shell.quote"
                            :trade-date="queryForm.tradeDate"
                        />
                    </div>

                    <aside class="side-content">
                        <TargetSidePanel
                            :watch="shell.watch || {}"
                            :alerts="shell.alerts || []"
                            :events="shell.events || []"
                            :related-targets="shell.relatedTargets || []"
                            @create-alert="handleCreateAlert"
                            @select-target="handleSelectTarget"
                        />
                    </aside>
                </div>

                <div class="meta-line">
                    数据来源：{{ shell.meta.dataSource }}
                    <span v-if="shell.meta.dataVersion"> · 版本：{{ shell.meta.dataVersion }}</span>
                    <span> · 生成时间：{{ formatDateTime(shell.meta.generatedAt) }}</span>
                    <span v-if="shell.meta.partialData"> · 部分数据</span>
                </div>
                <RecentAlertMessages target-type="STOCK" :target-code="shell.targetProfile.fullSymbol" />
            </template>

            <el-empty v-else description="请输入标的编码查询详情" :image-size="120" />
        </div>

        <AddTargetFormDialog
            v-model="watchDialogVisible"
            title="添加标的自选"
            :target-code="activeWatchTarget?.fullSymbol || ''"
            :target-name="activeWatchTarget?.name"
            :target-type="activeWatchTarget?.targetType || 'STOCK'"
            @confirm="handleAddWatchConfirm"
        />
        <AlertRuleBindingDialog v-model:open="alertDialogVisible" target-type="STOCK"
            :target-code="shell?.targetProfile.fullSymbol" :target-name="shell?.targetProfile.name" />
    </div>
</template>

<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { useRoute, onBeforeRouteLeave } from 'vue-router'
import { queryTargetDetailShell, queryTargetOverviewDetail } from '/@/api/targetdetail/targetDetailApi'
import type { TargetDetailShell, TargetOverviewDetail, TargetProfile } from '/@/types/targetdetail/targetDetailCenter'
import type { TargetDetailQuery } from '/@/types/targetdetail/constants'
import AddTargetFormDialog from '/@/components/common/AddTargetFormDialog.vue'
import AlertRuleBindingDialog from '/@/views/appconfig/alertrule/AlertRuleBindingDialog.vue'
import RecentAlertMessages from '/@/components/common/RecentAlertMessages.vue'
import { saveOrUpdateWatchTarget } from '/@/api/watchtarget/watchTargetApi'
import type { WatchTargetSaveRequest } from '/@/types/watchtarget/constants'
import TargetHeaderCard from './components/TargetHeaderCard.vue'
import TargetMetricCards from './components/TargetMetricCards.vue'
import TargetOverviewPanel from './components/TargetOverviewPanel.vue'
import TargetMainTabs from './components/TargetMainTabs.vue'
import TargetSidePanel from './components/TargetSidePanel.vue'
import { formatDateTime } from '/@/utils/marketUtils'


const queryForm = reactive<TargetDetailQuery>({
    targetCode: '000001.SZ',
    targetType: 'STOCK',
    tradeDate: '',
    marketCode: 'CN_A',
    includeCharts: true,
    includeFinancial: true,
    includeNews: false,
    includeHistory: false
})

const route = useRoute()

const shell = ref<TargetDetailShell | null>(null)
const overview = ref<TargetOverviewDetail | null>(null)
const detailLoading = ref(false)
const watchDialogVisible = ref(false)
const alertDialogVisible = ref(false)
onBeforeRouteLeave(() => { alertDialogVisible.value = false })
const activeWatchTarget = ref<TargetProfile | null>(null)
function routeTargetCode(): string {
    const routeValue = route.params.targetCode ?? route.query.targetCode ?? route.query.fullSymbol
    const value = Array.isArray(routeValue) ? routeValue[0] : routeValue
    return typeof value === 'string' && value.trim() ? value.trim() : '000001.SZ'
}

watch(
    () => [route.params.targetCode, route.query.targetCode, route.query.fullSymbol],
    () => {
        queryForm.targetCode = routeTargetCode()
        void handleSearch()
    },
    { immediate: true },
)

async function handleSearch(): Promise<void> {
    alertDialogVisible.value = false
    if (!queryForm.targetCode.trim()) {
        ElMessage.warning('请输入标的编码')
        return
    }

    detailLoading.value = true

    try {
        const fullSymbol = queryForm.targetCode.trim()
        const tradeDate = queryForm.tradeDate || undefined

        // 首屏与综合分析拆为两个接口；概览失败时不影响首屏展示。
        const [shellResult, overviewResult] = await Promise.allSettled([
            queryTargetDetailShell({ fullSymbol, tradeDate }),
            queryTargetOverviewDetail({ fullSymbol, tradeDate })
        ])

        if (shellResult.status === 'rejected') {
            throw shellResult.reason
        }

        shell.value = shellResult.value

        if (overviewResult.status === 'fulfilled') {
            overview.value = overviewResult.value
        } else {
            overview.value = null
            console.warn('查询标的综合概览失败', overviewResult.reason)
        }
    } finally {
        detailLoading.value = false
    }
}

function handleSelectTarget(targetCode: string): void {
    queryForm.targetCode = targetCode
    handleSearch()
}

function handleWatch(): void {
    if (!shell.value) return
    activeWatchTarget.value = shell.value.targetProfile
    watchDialogVisible.value = true
}

async function handleAddWatchConfirm(payload: {
    targetCode: string
    targetType: string
    groupCodes: string[]
}): Promise<void> {
    const target = activeWatchTarget.value
    if (!target) return

    const request: WatchTargetSaveRequest = {
        targetCode: payload.targetCode,
        targetName: target.name,
        targetType: payload.targetType,
        marketCode: target.marketCode || '',
        groupCodes: payload.groupCodes,
        sortNo: 1,
        importantFlag: false,
        watchStatus: 'WATCHING',
        watchReason: undefined
    }

    try {
        await saveOrUpdateWatchTarget(request)
        ElMessage.success(
            payload.groupCodes.length > 0
                ? `已添加标的 ${payload.targetCode} 到自选`
                : `已删除标的 ${payload.targetCode} 的自选`
        )
    } catch (error) {
        ElMessage.error('添加自选失败')
    }
}

function handleCreateAlert(): void {
    if (detailLoading.value) return
    alertDialogVisible.value = true
}
</script>

<style scoped>
.target-detail-center-page {
    min-height: calc(100vh - 90px);
    padding: 8px;
    background: #f5f7fa;
    box-sizing: border-box;
}


.page-content {
    display: flex;
    flex-direction: column;
    gap: 14px;
    min-height: 480px;
}

.content-grid {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 320px;
    gap: 14px;
    align-items: flex-start;
}

.main-content {
    min-width: 0;
}

.side-content {
    min-width: 0;
}

.meta-line {
    padding: 0 4px 12px;
    font-size: 12px;
    color: #909399;
}

:deep(.el-card__header) {
    padding: 14px 16px;
}

:deep(.el-card__body) {
    padding: 16px;
}

:deep(.el-table th.el-table__cell) {
    background: #f7f8fa;
    color: #606266;
    font-weight: 600;
}

@media (max-width: 1280px) {
    .content-grid {
        grid-template-columns: 1fr;
    }

    .side-content {
        order: -1;
    }
}

@media (max-width: 768px) {
    .query-actions {
        margin-left: 0;
    }
}
</style>
