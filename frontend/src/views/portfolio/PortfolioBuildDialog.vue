<template>
	<el-dialog :model-value="open" title="手工构建理论目标" width="1050px" @close="emit('close')">
		<div v-loading="loading">
			<el-alert v-if="error" :title="error" type="error" :closable="false" data-testid="build-error" />
			<template v-if="allocation">
				<p>资产配置修订 {{ allocation.revision }}；允许范围 {{ members.length }} 只。预览会重新核验完整范围和实际行业；显式确认后才生成理论目标。</p>
				<el-form inline :disabled="busy || !!receipt">
					<el-form-item label="权重方式">
						<el-select v-model="mode" data-testid="build-mode" style="width: 150px">
							<el-option label="等权" value="EQUAL" />
							<el-option label="固定绝对" value="ABSOLUTE" />
							<el-option label="固定相对" value="RELATIVE" />
						</el-select>
					</el-form-item>
					<el-form-item label="股票总仓位（0～1）">
						<el-input v-model="exposure" data-testid="build-exposure" style="width: 150px" />
					</el-form-item>
				</el-form>
				<p v-if="mode === 'ABSOLUTE'">每只股票填写占总资产的绝对比例，服务端不会归一化。</p>
				<p v-else-if="mode === 'RELATIVE'">填写非负相对份额，按股票总仓位分配。</p>
				<label>筛选候选股票 <el-input v-model="keyword" placeholder="代码或名称" style="width: 230px" /></label>
				<p>已选 {{ selectedCodes.length }} 只；选择列表保留完整范围，筛选不会取消已选股票。</p>
				<div class="member-list">
					<div v-for="member in filteredMembers" :key="member.targetCode" class="member">
						<el-checkbox
							v-model="selectedCodes"
							:value="member.targetCode"
							:label="member.targetCode"
							:disabled="busy || !!receipt"
							:data-testid="`build-select-${member.targetCode}`"
						>
							{{ member.targetCode }} {{ member.targetName }}
						</el-checkbox>
						<el-input
							v-if="mode !== 'EQUAL' && selectedCodes.includes(member.targetCode)"
							v-model="bases[member.targetCode]"
							:disabled="busy || !!receipt"
							:data-testid="`build-basis-${member.targetCode}`"
							placeholder="非负十进制依据"
							style="width: 170px"
						/>
					</div>
				</div>
				<el-button type="primary" :disabled="busy || !!receipt" :loading="previewing" data-testid="build-preview" @click="preview"
					>生成预览</el-button
				>
			</template>
			<div v-if="result" data-testid="build-result">
				<p>预览 {{ result.previewId }}；{{ result.calculation.result.status }}；有效至 {{ result.expiresAt }}（Asia/Shanghai）</p>
				<p v-if="stale">输入已修改，请重新预览。</p>
				<p>主档修订 {{ result.masterRevision }} / 资产配置修订 {{ result.allocationRevision }} / 原目标世代 {{ result.baseTargetGeneration }}</p>
				<p>
					股票比例 {{ result.calculation.result.stockWeight ?? result.calculation.result.exactStockWeight ?? '不可计算' }}；现金比例
					{{ result.calculation.result.cashWeight ?? result.calculation.result.exactCashWeight ?? '不可计算' }}
				</p>
				<el-table :data="result.calculation.result.targets" max-height="250" border>
					<el-table-column prop="code" label="股票" />
					<el-table-column prop="weight" label="总资产比例" min-width="190" />
					<el-table-column label="精确比例"
						><template #default="{ row }">{{ row.exactNumerator }}/{{ row.exactDenominator }}</template></el-table-column
					>
					<el-table-column label="实际SW1行业"
						><template #default="{ row }">{{ row.industry?.code ?? '缺失' }}</template></el-table-column
					>
				</el-table>
				<p>
					范围观察 {{ result.resolvedScope.resolvedAt }}；行业观察 {{ result.calculation.industryEvidence.resolvedAt }}；算法
					{{ result.calculation.result.algorithmVersion }}
				</p>
				<el-table :data="result.calculation.industryEvidence.members" max-height="160" border>
					<el-table-column prop="code" label="股票" /><el-table-column prop="status" label="实际行业读取状态" />
				</el-table>
				<el-table :data="result.calculation.result.checks" max-height="260" border data-testid="build-checks">
					<el-table-column prop="rule" label="检查" /><el-table-column prop="subject" label="对象" />
					<el-table-column label="结果" width="75"
						><template #default="{ row }">{{ row.passed ? '通过' : '失败' }}</template></el-table-column
					>
					<el-table-column prop="actual" label="实际" /><el-table-column prop="expected" label="要求" />
				</el-table>
				<el-button type="success" :disabled="!canConfirm" :loading="confirming" data-testid="build-confirm" @click="confirm"
					>确认生成目标版本</el-button
				>
			</div>
			<el-alert
				v-if="receipt"
				type="success"
				:closable="false"
				data-testid="build-receipt"
				:title="`已确认目标 ${receipt.targetId}；资产配置版本 ${receipt.assetConfigVersion}；构建配置版本 ${receipt.buildConfigVersion}；目标世代 ${receipt.generation}`"
			/>
		</div>
		<template #footer><el-button @click="emit('close')">关闭</el-button></template>
	</el-dialog>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { getAssetAllocation } from '/@/api/assetAllocationApi';
import { confirmPortfolioBuild, previewPortfolioBuild } from '/@/api/portfolioBuildApi';
import type { AssetAllocation } from '/@/types/assetAllocation';
import type { PortfolioBuildRequest, PortfolioBuildPreview, PortfolioBuildConfirmation } from '/@/types/portfolioBuild';

const props = defineProps<{ open: boolean; portfolioId: number | null }>();
const emit = defineEmits<{ (event: 'close'): void; (event: 'confirmed'): void }>();
const allocation = ref<AssetAllocation | null>(null);
const mode = ref<PortfolioBuildRequest['mode']>('EQUAL');
const exposure = ref('');
const selectedCodes = ref<string[]>([]);
const bases = ref<Record<string, string>>({});
const keyword = ref('');
const result = ref<PortfolioBuildPreview | null>(null);
const receipt = ref<PortfolioBuildConfirmation | null>(null);
const loading = ref(false);
const previewing = ref(false);
const confirming = ref(false);
const error = ref('');
const stale = ref(false);
const now = ref(Date.now());
let serial = 0;
let draftRevision = 0;
const timer = setInterval(() => (now.value = Date.now()), 1000);
const members = computed(() => allocation.value?.resolvedScope.members ?? []);
const filteredMembers = computed(() => members.value.filter((member) => `${member.targetCode} ${member.targetName}`.includes(keyword.value.trim())));
const busy = computed(() => loading.value || previewing.value || confirming.value);
const canConfirm = computed(
	() =>
		!!result.value &&
		!busy.value &&
		!stale.value &&
		!receipt.value &&
		result.value.calculation.result.status === 'SUCCESS' &&
		Date.parse(`${result.value.expiresAt}+08:00`) > now.value
);

/** 草稿变化立即撤销当前确认资格；数值不在浏览器转换为浮点数。 */
watch(
	[mode, exposure, selectedCodes, bases],
	() => {
		draftRevision++;
		stale.value = true;
	},
	{ deep: true, flush: 'sync' }
);

/** 切换组合或关闭会话时使旧读取、计算和确认响应失效。 */
watch(
	() => [props.open, props.portfolioId] as const,
	async ([open, id]) => {
		const token = ++serial;
		allocation.value = null;
		result.value = null;
		receipt.value = null;
		error.value = '';
		selectedCodes.value = [];
		bases.value = {};
		keyword.value = '';
		mode.value = 'EQUAL';
		previewing.value = confirming.value = loading.value = false;
		if (!open || id === null) return;
		loading.value = true;
		try {
			const value = await getAssetAllocation(id);
			if (token !== serial) return;
			allocation.value = value;
			exposure.value = value ? String(value.configuration.stock.target) : '';
			if (!value) error.value = '请先保存资产配置，再手工构建。';
		} catch (failure) {
			if (token === serial) error.value = (failure as Error).message || '资产配置加载失败';
		} finally {
			if (token === serial) loading.value = false;
		}
	},
	{ immediate: true }
);

/** 提交选择，展示同次完整结果；预览失败或草稿变化都不能复用旧确认资格。 */
async function preview() {
	if (busy.value || !allocation.value || props.portfolioId === null) return;
	const token = ++serial;
	const requestedDraft = draftRevision;
	previewing.value = true;
	stale.value = true;
	error.value = '';
	try {
		const value = await previewPortfolioBuild(props.portfolioId, {
			allocationRevision: allocation.value.revision,
			mode: mode.value,
			exposure: exposure.value,
			selected: selectedCodes.value.map((code) => ({
				targetType: 'STOCK',
				code,
				...(mode.value === 'EQUAL' ? {} : { basis: bases.value[code] ?? '' }),
			})),
		});
		if (token !== serial) return;
		result.value = value;
		stale.value = requestedDraft !== draftRevision;
	} catch (failure) {
		if (token === serial) error.value = (failure as Error).message || '预览失败，请重新预览';
	} finally {
		if (token === serial) previewing.value = false;
	}
}

/** 只发送预览ID；确认失败使该预览失去页面确认资格。 */
async function confirm() {
	if (!canConfirm.value || props.portfolioId === null || !result.value) return;
	const token = ++serial;
	confirming.value = true;
	error.value = '';
	try {
		const value = await confirmPortfolioBuild(props.portfolioId, result.value.previewId);
		if (token !== serial) return;
		receipt.value = value;
		emit('confirmed');
	} catch (failure) {
		if (token === serial) {
			error.value = (failure as Error).message || '确认失败，请重新预览';
			stale.value = true;
		}
	} finally {
		if (token === serial) confirming.value = false;
	}
}

onBeforeUnmount(() => {
	serial++;
	clearInterval(timer);
});
</script>

<style scoped>
.member-list {
	max-height: 240px;
	overflow: auto;
	margin: 12px 0;
	border: 1px solid #ddd;
	padding: 8px;
}
.member {
	display: flex;
	align-items: center;
	gap: 16px;
}
.member .el-checkbox {
	min-width: 300px;
}
</style>
