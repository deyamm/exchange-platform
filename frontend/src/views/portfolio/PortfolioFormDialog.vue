<template>
	<el-dialog
		:model-value="open"
		:title="formData ? '编辑研究组合' : '新建研究组合'"
		width="640px"
		:close-on-click-modal="false"
		:close-on-press-escape="!saving"
		:show-close="!saving"
		@close="close"
	>
		<el-alert
			v-if="error"
			:title="error"
			type="error"
			:closable="false"
			show-icon
		/>
		<el-form
			label-width="100px"
			:disabled="saving"
		>
			<el-form-item
				label="组合编码"
				required
			>
				<el-input
					v-model="form.portfolioCode"
					:disabled="!!formData"
					maxlength="64"
					placeholder="字母或数字开头，可含下划线和短横线"
					data-testid="portfolio-code"
				/>
			</el-form-item>
			<el-form-item
				label="名称"
				required
			>
				<el-input
					v-model="form.portfolioName"
					maxlength="128"
					data-testid="portfolio-name"
				/>
			</el-form-item>
			<el-form-item label="组合分类">
				<el-select
					v-model="form.category"
					data-testid="portfolio-category"
				>
					<el-option
						v-for="item in PORTFOLIO_CATEGORIES"
						:key="item.value"
						:label="item.label"
						:value="item.value"
						:disabled="item.value !== 'RESEARCH'"
					/>
				</el-select>
				<div class="hint">策略模型组合需关联策略；模拟投资组合需专属账户，当前暂未开放。</div>
			</el-form-item>
			<el-form-item label="投资目标">
				<el-input
					v-model="form.investmentObjective"
					type="textarea"
					maxlength="1000"
					:rows="2"
					placeholder="投资期限、偏好等，不构成收益保证"
					data-testid="portfolio-objective"
				/>
			</el-form-item>
			<el-form-item label="比较基准">
				<TargetSearchBox
					:key="selectorKey"
					v-model="benchmark"
					target-type="INDEX"
					placeholder="搜索已发布指数（可不设置）"
				/>
				<el-button
					v-if="benchmark"
					link
					@click="clearBenchmark"
				>
					清除基准
				</el-button>
				<div class="hint">仅用于比较，指数不会成为可交易持仓。</div>
			</el-form-item>
			<el-form-item label="说明">
				<el-input
					v-model="form.description"
					type="textarea"
					maxlength="1000"
					:rows="2"
					data-testid="portfolio-description"
				/>
			</el-form-item>
		</el-form>
		<template #footer>
			<el-button
				:disabled="saving"
				@click="close"
			>
				取消
			</el-button>
			<el-button
				type="primary"
				:loading="saving"
				data-testid="portfolio-save"
				@click="submit"
			>
				保存
			</el-button>
		</template>
	</el-dialog>
</template>

<script setup lang="ts">
import { onBeforeUnmount, reactive, ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import TargetSearchBox from '/@/components/common/TargetSearchBox.vue';
import { createPortfolio, updatePortfolio } from '/@/api/portfolioApi';
import { PORTFOLIO_CATEGORIES, type Portfolio, type PortfolioSaveRequest } from '/@/types/portfolio';
import type { TargetRef } from '/@/types/targetScope';

// 研究组合编辑器：始终维护独立草稿，保存时只提交当前会话的数据。

const props = defineProps<{ open: boolean; formData: Portfolio | null }>();
const emit = defineEmits<{ (event: 'close'): void; (event: 'saved'): void }>();
const form = reactive<PortfolioSaveRequest>({
	portfolioCode: '',
	portfolioName: '',
	category: 'RESEARCH',
	description: '',
	investmentObjective: '',
	benchmarkCode: null,
});
const benchmark = ref<TargetRef | null>(null);
const selectorKey = ref(0);
const saving = ref(false);
const error = ref('');
let generation = 0;

// 打开或切换主档时重建草稿与选择器，不直接改动父级传入的主档。
watch(
	() => [props.open, props.formData] as const,
	() => {
		generation++;
		saving.value = false;
		error.value = '';
		const p = props.formData;
		Object.assign(form, {
			portfolioCode: p?.portfolioCode || '',
			portfolioName: p?.portfolioName || '',
			category: p?.category || 'RESEARCH',
			description: p?.description || '',
			investmentObjective: p?.investmentObjective || '',
			benchmarkCode: p?.benchmark?.targetCode || null,
			revision: p?.revision,
		});
		benchmark.value = p?.benchmark ? { ...p.benchmark } : null;
		selectorKey.value++;
	},
	{ immediate: true }
);

// 卸载使旧保存响应失效，避免影响后续编辑会话。
onBeforeUnmount(() => {
	generation++;
});

/** 清空基准并重建选择器，防止保留上一项显示内容。 */
function clearBenchmark() {
	benchmark.value = null;
	selectorKey.value++;
}

/** 保存进行中不关闭弹窗，避免同一会话重复操作。 */
function close() {
	if (!saving.value) {
		emit('close');
	}
}

/** 校验当前草稿并提交副本；旧会话的保存结果不能改变新会话。 */
async function submit() {
	if (saving.value) {
		return;
	}
	error.value = '';
	if (!/^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$/.test(form.portfolioCode) || !form.portfolioName.trim()) {
		error.value = '请填写合法组合编码及名称';
		return;
	}
	if (form.category !== 'RESEARCH') {
		error.value = '当前仅支持研究组合';
		return;
	}
	// revision 随读取结果提交；清除选择时显式传 null，名称仍由服务端核验。
	const token = generation;
	const id = props.formData?.id;
	const payload = {
		...form,
		portfolioName: form.portfolioName.trim(),
		benchmarkCode: benchmark.value?.targetCode || null,
	};
	saving.value = true;
	try {
		if (id !== undefined) {
			await updatePortfolio(id, payload);
		} else {
			await createPortfolio(payload);
		}
		if (token !== generation) {
			return;
		}
		ElMessage.success('组合已保存');
		emit('saved');
	} catch (failure) {
		if (token === generation) {
			error.value = (failure as { message?: string })?.message || '保存失败，请重试';
		}
	} finally {
		if (token === generation) {
			saving.value = false;
		}
	}
}
</script>

<style scoped>
.hint {
	width: 100%;
	color: var(--el-text-color-secondary);
	font-size: 12px;
	line-height: 1.6;
	margin-top: 6px;
}

.el-alert {
	margin-bottom: 16px;
}
</style>
