<template>
	<el-dialog
		:model-value="open"
		title="候选范围与资产约束"
		width="1000px"
		destroy-on-close
		@close="close"
	>
		<el-alert
			title="候选范围用于限制投资选择；保存配置不会生成目标持仓或发生交易。"
			type="info"
			:closable="false"
		/>
		<el-alert
			v-if="error"
			:title="error"
			type="error"
			:closable="false"
			data-testid="allocation-error"
		/>
		<el-button
			:disabled="busy"
			@click="load"
			>重新加载已保存配置</el-button
		>
		<el-form
			v-loading="loading"
			:disabled="busy || loading || loadFailed"
			label-width="140px"
			class="allocation-form"
		>
			<el-form-item label="允许资产类别">
				<el-checkbox-group v-model="draft.assetTypes">
					<el-checkbox label="STOCK">股票</el-checkbox>
					<el-checkbox label="CASH">现金</el-checkbox>
				</el-checkbox-group>
			</el-form-item>
			<h4>候选来源（多来源取并集）</h4>
			<el-button
				data-testid="allocation-add-scope"
				@click="scopeOpen = true"
				>添加市场 / 指数 / 行业 / 关注范围</el-button
			>
			<el-form-item label="交易所范围">
				<el-select
					v-model="exchanges"
					multiple
					placeholder="选择交易所"
				>
					<el-option
						v-for="item in markets"
						:key="item[0]"
						:label="item[1]"
						:value="item[0]"
					/>
				</el-select>
				<el-button @click="addMarket">添加</el-button>
			</el-form-item>
			<el-form-item label="手工候选">
				<TargetSearchBox
					target-type="STOCK"
					@select="addManual"
				/>
			</el-form-item>
			<el-table
				:data="draft.scope.sources"
				border
				empty-text="尚无候选来源"
				data-testid="allocation-sources"
			>
				<el-table-column
					label="来源"
					width="140"
					><template #default="{ row }">{{ sourceLabel(row) }}</template></el-table-column
				>
				<el-table-column label="范围身份"
					><template #default="{ row }">{{ row.values.join('、') || '全部已发布股票' }}</template></el-table-column
				>
				<el-table-column
					label="操作"
					width="90"
					><template #default="{ $index }"
						><el-button
							link
							type="danger"
							@click="draft.scope.sources.splice($index, 1)"
							>移除</el-button
						></template
					></el-table-column
				>
			</el-table>
			<el-form-item label="指定排除股票">
				<TargetSearchBox
					target-type="STOCK"
					@select="addExcluded"
				/>
			</el-form-item>
			<el-tag
				v-for="code in draft.scope.excludedCodes"
				:key="code"
				closable
				@close="removeExcluded(code)"
				>{{ code }}</el-tag
			>
			<h4>资产比例（占总资产，0～1；0.8 表示 80%）</h4>
			<el-form-item
				v-for="asset in assets"
				:key="asset.key"
				:label="asset.label"
			>
				<div class="band-fields">
					<el-input
						v-for="field in bandFields"
						:key="field.key"
						v-model="draft[asset.key][field.key]"
						:placeholder="field.label"
						:data-testid="`allocation-${asset.key}-${field.key}`"
						><template #prepend>{{ field.label }}</template></el-input
					>
				</div>
			</el-form-item>
			<el-form-item
				v-for="field in limitFields"
				:key="field.key"
				:label="field.label"
			>
				<el-input
					v-model="draft[field.key]"
					:data-testid="`allocation-${field.key}`"
					:placeholder="field.count ? '非负整数' : '0～1 比例'"
				/>
			</el-form-item>
		</el-form>
		<el-alert
			v-if="result"
			:title="resultTitle"
			type="success"
			:closable="false"
			data-testid="allocation-result"
		/>
		<template v-if="result">
			<p>范围读取时间：{{ result.resolvedScope.resolvedAt }}；保存时间：{{ result.updatedAt || '本次仅校验，未保存' }}。成员为该次读取结果。</p>
			<p>允许候选 {{ result.resolvedScope.members.length }} 只；指定排除 {{ result.resolvedScope.excludedMembers.length }} 只。</p>
			<el-input
				v-model="memberKeyword"
				clearable
				placeholder="在本次完整结果中搜索股票编码或名称"
			/>
			<el-table
				:data="visibleMembers"
				border
				max-height="300"
				data-testid="allocation-members"
			>
				<el-table-column
					prop="targetCode"
					label="完整股票编码"
				/>
				<el-table-column
					prop="targetName"
					label="名称"
				/>
				<el-table-column label="来源"
					><template #default="{ row }">{{
						row.sourceIndexes
							.map(
								(i: number) => `${sourceLabel(result!.resolvedScope.sources[i])}: ${result!.resolvedScope.sources[i].values.join('、') || '全市场'}`
							)
							.join('；')
					}}</template></el-table-column
				>
			</el-table>
			<el-pagination
				v-model:current-page="memberPage"
				:page-size="50"
				:total="filteredMembers.length"
				layout="total, prev, pager, next"
			/>
			<p v-if="result.resolvedScope.excludedMembers.length">
				已排除：{{ result.resolvedScope.excludedMembers.map((item) => `${item.targetName} (${item.targetCode})`).join('、') }}
			</p>
			<p>静态校验只验证配置及明显冲突；最终标的、行业归属及权重仍须在组合构建时校验。</p>
		</template>
		<TargetScopeSelector
			:open="scopeOpen"
			target-type="STOCK"
			:board-options="options.board"
			:index-options="options.index"
			:watch-group-options="options.watchGroup"
			@cancel="scopeOpen = false"
			@confirm="addScope"
		/>
		<template #footer>
			<el-button @click="close">关闭</el-button>
			<el-button
				:disabled="loading || loadFailed"
				:loading="busy"
				data-testid="allocation-validate"
				@click="submit(false)"
				>解析并校验</el-button
			>
			<el-button
				type="primary"
				:disabled="loading || loadFailed"
				:loading="busy"
				data-testid="allocation-save"
				@click="submit(true)"
				>保存当前配置</el-button
			>
		</template>
	</el-dialog>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import TargetSearchBox from '/@/components/common/TargetSearchBox.vue';
import TargetScopeSelector from '/@/components/common/TargetScopeSelector.vue';
import { getAssetAllocation, getAllocationScopeOptions, saveAssetAllocation, validateAssetAllocation } from '/@/api/assetAllocationApi';
import {
	emptyAssetAllocation,
	type AssetAllocation,
	type AssetAllocationRequest,
	type AllocationScopeOptions,
	type AllocationSource,
} from '/@/types/assetAllocation';
import type { TargetRef, TargetScope } from '/@/types/targetScope';

// 当前编辑草稿和最后成功读取证据隔离；关闭、切换组合和卸载均使旧请求失效。
const props = defineProps<{ open: boolean; portfolioId: number | null }>();
const emit = defineEmits<{ (e: 'close'): void }>();
const draft = reactive<AssetAllocationRequest>(emptyAssetAllocation());
const loading = ref(false);
const busy = ref(false);
const loadFailed = ref(false);
const error = ref('');
const result = ref<AssetAllocation | null>(null);
const resultDraft = ref('');
const options = reactive<AllocationScopeOptions>({ board: [], index: [], watchGroup: [], indexType: [], publisher: [] });
const scopeOpen = ref(false);
const exchanges = ref<string[]>([]);
const memberPage = ref(1);
const memberKeyword = ref('');
const assets = [
	{ key: 'stock', label: '股票比例' },
	{ key: 'cash', label: '现金比例' },
] as const;
const bandFields = [
	{ key: 'target', label: '目标' },
	{ key: 'min', label: '下限' },
	{ key: 'max', label: '上限' },
] as const;
const limitFields = [
	{ key: 'maxSingleWeight', label: '单股票权重上限', count: false },
	{ key: 'maxIndustryWeight', label: '单行业权重上限', count: false },
	{ key: 'minHoldings', label: '最少持仓股票数', count: true },
	{ key: 'maxHoldings', label: '最多持仓股票数', count: true },
	{ key: 'minCashWeight', label: '最低现金比例', count: false },
] as const;
const markets = [
	['SSE', '上交所'],
	['SZSE', '深交所'],
	['BSE', '北交所'],
	['OTHER', '其他'],
] as const;
let serial = 0;
const filteredMembers = computed(() =>
	(result.value?.resolvedScope.members || []).filter((item) => `${item.targetCode} ${item.targetName}`.includes(memberKeyword.value.trim()))
);
const visibleMembers = computed(() => filteredMembers.value.slice((memberPage.value - 1) * 50, memberPage.value * 50));
const resultTitle = computed(() =>
	resultDraft.value === JSON.stringify(draft)
		? result.value?.updatedAt
			? '当前配置已保存；以下为保存时成员证据'
			: '本次解析及静态校验通过，尚未保存'
		: '草稿已修改；以下保留上次成功结果，请重新校验或保存'
);

/** 来源展示保持稳定编码，行业维度不混为普通指数。 */
function sourceLabel(source: AllocationSource) {
	return { ALL: '全市场', MARKET: '交易所', MANUAL: '手工股票', INDEX: '指数成分', BOARD: '申万一级行业', WATCH_GROUP: '关注分组' }[source.kind];
}
/** 仅增加逻辑来源，不让前端解析结果变成可信成员。 */
function addScope(scope: TargetScope) {
	if (!['ALL', 'INDEX', 'BOARD', 'WATCH_GROUP'].includes(scope.scopeType)) {
		return;
	}
	draft.scope.sources.push({
		kind: scope.scopeType as AllocationSource['kind'],
		values: [...scope.scopeValues],
		...(scope.scopeType === 'BOARD' ? { publisherCode: scope.industryPublisherCode, level: scope.industryLevel } : {}),
	});
	scopeOpen.value = false;
}
/** 添加已选交易所，不从股票后缀推断。 */
function addMarket() {
	if (exchanges.value.length) {
		draft.scope.sources.push({ kind: 'MARKET', values: [...exchanges.value] });
		exchanges.value = [];
	}
}
/** 手工候选由既有发布股票选择器提供身份。 */
function addManual(target: TargetRef) {
	draft.scope.sources.push({ kind: 'MANUAL', values: [target.targetCode] });
}
/** 显式排除亦保留完整股票身份。 */
function addExcluded(target: TargetRef) {
	if (!draft.scope.excludedCodes.includes(target.targetCode)) {
		draft.scope.excludedCodes.push(target.targetCode);
	}
}
/** 只修改草稿排除列表，不修改已显示范围证据。 */
function removeExcluded(code: string) {
	draft.scope.excludedCodes = draft.scope.excludedCodes.filter((item) => item !== code);
}
/** 读取及刷新丢弃旧请求，加载失败时禁止以未知revision覆盖旧配置。 */
async function load() {
	const token = ++serial;
	if (!props.open || props.portfolioId === null) {
		return;
	}
	loading.value = true;
	busy.value = false;
	loadFailed.value = false;
	error.value = '';
	result.value = null;
	scopeOpen.value = false;
	Object.assign(draft, emptyAssetAllocation());
	try {
		const [savedResult, choicesResult] = await Promise.allSettled([getAssetAllocation(props.portfolioId), getAllocationScopeOptions()]);
		if (token !== serial) {
			return;
		}
		if (savedResult.status === 'rejected') {
			throw savedResult.reason;
		}
		// 可选项不可用时仍允许回看原证据和维护全现金配置，不能误报已保存配置读取失败。
		Object.assign(options, { board: [], index: [], watchGroup: [], indexType: [], publisher: [] });
		if (choicesResult.status === 'fulfilled') {
			Object.assign(options, choicesResult.value);
		} else {
			error.value = '范围可选项读取失败；已保存证据仍可查看，添加指数、行业或关注来源前请重新加载';
		}
		const saved = savedResult.value;
		memberPage.value = 1;
		memberKeyword.value = '';
		if (saved) {
			Object.assign(draft, JSON.parse(JSON.stringify(saved.configuration)), { revision: saved.revision });
			result.value = saved;
			resultDraft.value = JSON.stringify(draft);
		}
	} catch (failure) {
		if (token === serial) {
			loadFailed.value = true;
			error.value = (failure as Error).message || '配置读取失败，请重试';
		}
	} finally {
		if (token === serial) {
			loading.value = false;
		}
	}
}
/** 提交复制的草稿，成功后使用服务端revision；失败保留旧证据和当前草稿。 */
async function submit(save: boolean) {
	if (busy.value || loading.value || loadFailed.value || props.portfolioId === null) {
		return;
	}
	const token = ++serial;
	const snapshot: AssetAllocationRequest = JSON.parse(JSON.stringify(draft));
	busy.value = true;
	error.value = '';
	try {
		const value = await (save ? saveAssetAllocation : validateAssetAllocation)(props.portfolioId, snapshot);
		if (token !== serial) {
			return;
		}
		result.value = value;
		if (save) {
			draft.revision = value.revision;
		}
		resultDraft.value = JSON.stringify({ ...snapshot, revision: draft.revision });
		memberPage.value = 1;
	} catch (failure) {
		if (token === serial) {
			error.value = (failure as Error).message || '解析或保存失败';
		}
	} finally {
		if (token === serial) {
			busy.value = false;
		}
	}
}
/** 关闭后不接收旧读取或保存响应。 */
function close() {
	serial++;
	scopeOpen.value = false;
	emit('close');
}
watch(() => [props.open, props.portfolioId], load, { immediate: true });
watch(memberKeyword, () => {
	memberPage.value = 1;
});
onBeforeUnmount(() => {
	serial++;
});
</script>

<style scoped>
.allocation-form {
	margin-top: 16px;
}
.band-fields {
	display: flex;
	gap: 8px;
	width: 100%;
}
.el-table,
.el-alert,
.el-tag {
	margin-bottom: 12px;
}
</style>
