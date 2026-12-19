<template>
	<div class="portfolio-page">
		<el-card shadow="never">
			<template #header>
				<div class="toolbar">
					<h3>组合主档管理</h3>
					<el-button
						type="primary"
						data-testid="portfolio-create"
						@click="openCreate"
					>
						新建研究组合
					</el-button>
				</div>
			</template>
			<el-alert
				title="研究组合可独立维护，无需策略或账户；可维护范围与约束，手工预览并显式确认理论目标。"
				type="info"
				:closable="false"
				show-icon
			/>
			<el-form
				inline
				class="query-form"
				@submit.prevent="search"
			>
				<el-form-item label="编码或名称">
					<el-input
						v-model="query.keyword"
						clearable
						@keyup.enter="search"
					/>
				</el-form-item>
				<el-form-item label="分类">
					<el-select
						v-model="query.category"
						clearable
						placeholder="全部"
						style="width: 170px"
					>
						<el-option
							v-for="item in PORTFOLIO_CATEGORIES"
							:key="item.value"
							:label="item.label"
							:value="item.value"
						/>
					</el-select>
				</el-form-item>
				<el-form-item label="状态">
					<el-select
						v-model="query.status"
						clearable
						placeholder="全部"
						style="width: 100px"
					>
						<el-option
							label="启用"
							value="ENABLED"
						/>
						<el-option
							label="停用"
							value="DISABLED"
						/>
					</el-select>
				</el-form-item>
				<el-form-item>
					<el-button
						type="primary"
						@click="search"
					>
						查询
					</el-button>
					<el-button @click="reset">重置</el-button>
				</el-form-item>
			</el-form>
			<el-alert
				v-if="error"
				:title="error"
				type="error"
				:closable="false"
				show-icon
			/>
			<el-table
				v-loading="loading"
				:data="rows"
				row-key="id"
				border
				empty-text="暂无研究组合"
				data-testid="portfolio-table"
			>
				<el-table-column
					prop="portfolioCode"
					label="编码"
					min-width="130"
				/>
				<el-table-column
					prop="portfolioName"
					label="名称"
					min-width="150"
				/>
				<el-table-column
					label="分类"
					width="120"
				>
					<template #default="{ row }">{{ portfolioCategoryLabel(row.category) }}</template>
				</el-table-column>
				<el-table-column
					prop="investmentObjective"
					label="投资目标"
					min-width="170"
					show-overflow-tooltip
				/>
				<el-table-column
					label="比较基准"
					min-width="160"
				>
					<template #default="{ row }">
						{{ row.benchmark ? `${row.benchmark.targetName} (${row.benchmark.targetCode})` : '未设置' }}
					</template>
				</el-table-column>
				<el-table-column
					label="状态"
					width="80"
				>
					<template #default="{ row }">
						<el-tag :type="row.status === 'ENABLED' ? 'success' : 'info'">
							{{ row.status === 'ENABLED' ? '启用' : '停用' }}
						</el-tag>
					</template>
				</el-table-column>
				<el-table-column
					label="配置版本"
					width="110"
				>
					<template #default="{ row }">{{ row.currentConfigVersion ?? '尚未生成' }}</template>
				</el-table-column>
				<el-table-column
					label="操作"
					width="370"
					fixed="right"
				>
					<template #default="{ row }">
						<el-button
							link
							type="primary"
							data-testid="portfolio-build"
							:disabled="row.status !== 'ENABLED'"
							@click="buildId = row.id; buildOpen = true"
						>手工构建</el-button>
						<el-button
							link
							type="primary"
							data-testid="portfolio-allocation"
							@click="openAllocation(row.id)"
							>资产配置</el-button
						>
						<el-button
							link
							type="primary"
							@click="showDetail(row.id)"
						>
							详情
						</el-button>
						<el-button
							link
							type="primary"
							@click="openEdit(row.id)"
						>
							编辑
						</el-button>
						<el-button
							link
							:type="row.status === 'ENABLED' ? 'warning' : 'success'"
							:disabled="busyIds.has(row.id)"
							@click="toggle(row)"
						>
							{{ row.status === 'ENABLED' ? '停用' : '启用' }}
						</el-button>
					</template>
				</el-table-column>
			</el-table>
			<el-pagination
				v-model:current-page="query.pageNo"
				v-model:page-size="query.pageSize"
				:total="total"
				:page-sizes="[10, 20, 50, 100]"
				layout="total, sizes, prev, pager, next"
				@current-change="fetchData"
				@size-change="search"
			/>
		</el-card>
		<PortfolioBuildDialog
			:open="buildOpen"
			:portfolio-id="buildId"
			@close="buildOpen = false"
			@confirmed="fetchData"
		/>
		<AssetAllocationDialog
			:open="allocationOpen"
			:portfolio-id="allocationId"
			@close="allocationOpen = false"
		/>
		<PortfolioFormDialog
			:open="editorOpen"
			:form-data="editing"
			@close="closeEditor"
			@saved="saved"
		/>
		<el-dialog
			:model-value="detailOpen"
			title="组合详情"
			width="620px"
			@close="closeDetail"
		>
			<div v-loading="detailLoading">
				<el-alert
					v-if="detailError"
					:title="detailError"
					type="error"
					:closable="false"
				/>
				<el-descriptions
					v-if="detail"
					:column="1"
					border
				>
					<el-descriptions-item label="编码">{{ detail.portfolioCode }}</el-descriptions-item>
					<el-descriptions-item label="名称">{{ detail.portfolioName }}</el-descriptions-item>
					<el-descriptions-item label="分类">{{ portfolioCategoryLabel(detail.category) }}</el-descriptions-item>
					<el-descriptions-item label="状态">{{ detail.status === 'ENABLED' ? '启用' : '停用' }}</el-descriptions-item>
					<el-descriptions-item label="投资目标">{{ detail.investmentObjective || '未填写' }}</el-descriptions-item>
					<el-descriptions-item label="说明">{{ detail.description || '未填写' }}</el-descriptions-item>
					<el-descriptions-item label="比较基准">
						{{ detail.benchmark ? `${detail.benchmark.targetName} (${detail.benchmark.targetCode})` : '未设置' }}
					</el-descriptions-item>
					<el-descriptions-item label="关联策略 / 账户">未关联策略 / 未关联模拟账户</el-descriptions-item>
					<el-descriptions-item label="当前配置版本">
						{{ detail.currentConfigVersion ?? '尚未生成' }}
					</el-descriptions-item>
					<el-descriptions-item label="能力说明">{{ detail.capabilityDescription }}</el-descriptions-item>
					<el-descriptions-item label="创建 / 更新时间"> {{ detail.createdAt }} / {{ detail.updatedAt }} </el-descriptions-item>
				</el-descriptions>
			</div>
		</el-dialog>
	</div>
</template>

<script setup lang="ts" name="portfolioMaster">
import { onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { getPortfolio, queryPortfolios, setPortfolioStatus } from '/@/api/portfolioApi';
import { PORTFOLIO_CATEGORIES, portfolioCategoryLabel, type Portfolio, type PortfolioQuery } from '/@/types/portfolio';
import PortfolioFormDialog from './PortfolioFormDialog.vue';
import AssetAllocationDialog from './AssetAllocationDialog.vue';
import PortfolioBuildDialog from './PortfolioBuildDialog.vue';

// 组合主档页面：查询、编辑和详情分别维护请求世代，避免迟到响应覆盖新上下文。

const allocationOpen = ref(false);
const buildOpen = ref(false);
const buildId = ref<number | null>(null);
const allocationId = ref<number | null>(null);
const query = reactive<PortfolioQuery>({ keyword: '', category: '', status: '', pageNo: 1, pageSize: 20 });
const rows = ref<Portfolio[]>([]);
const total = ref(0);
const loading = ref(false);
const error = ref('');
const editorOpen = ref(false);
const editing = ref<Portfolio | null>(null);
const detailOpen = ref(false);
const detail = ref<Portfolio | null>(null);
const detailLoading = ref(false);
const detailError = ref('');
const busyIds = reactive(new Set<number>());
let listSerial = 0;
let editorSerial = 0;
let detailSerial = 0;
let disposed = false;

/** 仅接收最新一轮列表请求，同时保护新请求的 loading 状态。 */
async function fetchData() {
	const token = ++listSerial;
	loading.value = true;
	error.value = '';
	try {
		const page = await queryPortfolios({ ...query });
		if (token !== listSerial) {
			return;
		}
		rows.value = page.records;
		total.value = page.total;
	} catch (failure) {
		if (token === listSerial) {
			rows.value = [];
			total.value = 0;
			error.value = message(failure, '加载失败，请重试');
		}
	} finally {
		if (token === listSerial) {
			loading.value = false;
		}
	}
}

/** 以稳定组合身份打开独立资产配置编辑会话。 */
function openAllocation(id: number) {
	allocationId.value = id;
	allocationOpen.value = true;
}

/** 从业务错误中读取提示，网络等未知失败使用当前操作的默认文案。 */
function message(failure: unknown, fallback: string) {
	return (failure as { message?: string })?.message || fallback;
}

/** 筛选变化后从第一页重新查询。 */
function search() {
	query.pageNo = 1;
	void fetchData();
}

/** 恢复默认筛选和分页，再加载列表。 */
function reset() {
	Object.assign(query, { keyword: '', category: '', status: '', pageNo: 1, pageSize: 20 });
	void fetchData();
}

/** 新建草稿前使未完成的编辑读取失效。 */
function openCreate() {
	editorSerial++;
	editing.value = null;
	editorOpen.value = true;
}

/** 关闭编辑会话，防止旧详情响应重新打开弹窗。 */
function closeEditor() {
	editorSerial++;
	editorOpen.value = false;
}

/** 保存成功后关闭当前编辑器并刷新列表。 */
function saved() {
	closeEditor();
	void fetchData();
}

/** 读取最新主档及 revision，只打开仍属于当前请求的编辑会话。 */
async function openEdit(id: number) {
	const token = ++editorSerial;
	try {
		const value = await getPortfolio(id);
		if (token === editorSerial) {
			editing.value = value;
			editorOpen.value = true;
		}
	} catch (failure) {
		if (token === editorSerial) {
			ElMessage.error(message(failure, '加载详情失败'));
		}
	}
}

/** 关闭详情并使尚未返回的详情请求失效。 */
function closeDetail() {
	detailSerial++;
	detailOpen.value = false;
}

/** 展示本地主档快照，旧请求不得覆盖后来打开的详情。 */
async function showDetail(id: number) {
	const token = ++detailSerial;
	detail.value = null;
	detailError.value = '';
	detailOpen.value = true;
	detailLoading.value = true;
	try {
		const value = await getPortfolio(id);
		if (token === detailSerial) {
			detail.value = value;
		}
	} catch (failure) {
		if (token === detailSerial) {
			detailError.value = message(failure, '加载详情失败');
		}
	} finally {
		if (token === detailSerial) {
			detailLoading.value = false;
		}
	}
}

/** 经用户确认后携带原 revision 启停；由服务端结果决定成功状态。 */
async function toggle(row: Portfolio) {
	if (busyIds.has(row.id)) {
		return;
	}
	busyIds.add(row.id);
	try {
		await ElMessageBox.confirm(`${row.status === 'ENABLED' ? '停用' : '启用'}组合“${row.portfolioName}”？停用会保留已有记录。`, '确认状态变更', {
			type: 'warning',
		});
		if (disposed) {
			return;
		}
		await setPortfolioStatus(row.id, row.status === 'ENABLED' ? 'DISABLED' : 'ENABLED', row.revision);
		if (!disposed) {
			ElMessage.success('状态已更新');
			await fetchData();
		}
	} catch (failure) {
		if (!disposed && failure !== 'cancel' && failure !== 'close') {
			ElMessage.error(message(failure, '状态修改失败，请刷新后重试'));
		}
	} finally {
		busyIds.delete(row.id);
	}
}

onMounted(fetchData);
// 离开页面后不再接收各类旧请求，也不继续执行待确认的状态变更。
onBeforeUnmount(() => {
	disposed = true;
	listSerial++;
	editorSerial++;
	detailSerial++;
});
</script>

<style scoped>
.portfolio-page {
	padding: 16px;
}

.toolbar {
	display: flex;
	align-items: center;
	justify-content: space-between;
}

.query-form {
	margin-top: 18px;
}

.el-pagination {
	margin-top: 18px;
	justify-content: flex-end;
}
</style>
