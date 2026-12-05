const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const vue = require('vue');

/** 加载真实表单脚本，用受控 API 桩验证编辑状态和提交结构。 */
function load(file, exposed, mocks = {}, props = {}) {
	const source = readFileSync(path.join(__dirname, '..', file), 'utf8');
	const script = file.endsWith('.vue') ? parse(source).descriptor.scriptSetup.content : source;
	const code = ts.transpileModule(script + '\n' + exposed, {
		compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
	}).outputText;
	const module = { exports: {} };
	vm.runInNewContext(code, {
		module,
		exports: module.exports,
		console,
		defineProps: () => props,
		withDefaults: (value) => value,
		defineEmits: () => () => {},
		require(name) {
			if (name === 'vue') return { ...vue, onMounted: () => {} };
			if (name === 'vue-router') return { useRoute: () => ({ params: { datasetCode: 'D' } }) };
			if (name === 'element-plus') return { ElMessage: { success() {}, error() {}, warning() {} }, ElMessageBox: {} };
			if (mocks[name]) return mocks[name];
			if (name.startsWith('/@/')) return load('src/' + name.slice(3) + '.ts', '', mocks);
			throw new Error('Unexpected import: ' + name);
		},
	});
	return module.exports;
}
const plain = (value) => JSON.parse(JSON.stringify(value));

test('dataset category controls financial fields and submits existing structured metadata items', async () => {
	const saved = [];
	const detail = {
		dataset: { datasetName: '财务来源' },
		metadata: [],
		structure: [
			{ fieldCode: 'report', fieldType: 'DATE' },
			{ fieldCode: 'ann', fieldType: 'DATETIME' },
			{ fieldCode: 'revision', fieldType: 'INTEGER' },
			{ fieldCode: 'amount', fieldType: 'DECIMAL' },
		],
	};
	const page = load(
		'src/views/collectionMonitor/dataset/DatasetDetailPage.vue',
		'module.exports={detail,openEdit,editValues,editJsonValues,editableSections,metadataFields,save};',
		{
			'/@/api/monitor/queryApi': { getDatasetDetail: async () => detail, updateDatasetMetadata: async (code, body) => saved.push({ code, body }) },
		}
	);
	page.detail.value = detail;
	page.openEdit();
	assert.equal(page.editValues.dataset_category, 'GENERAL');
	assert.equal(
		page.editableSections.value.flatMap((section) => section.items).some((item) => item.financialOnly),
		false
	);
	page.editValues.dataset_category = 'FINANCIAL';
	await vue.nextTick();
	assert.equal(page.editJsonValues.data_granularity.unit, 'QUARTER');
	assert.equal(page.editableSections.value.flatMap((section) => section.items).filter((item) => item.financialOnly).length, 2);
	assert.deepEqual(plain(page.metadataFields({ component: 'time-field' }).map((field) => field.fieldCode)), ['report', 'ann']);
	assert.deepEqual(plain(page.metadataFields({ component: 'revision-field' }).map((field) => field.fieldCode)), ['report', 'ann', 'revision']);
	page.editValues.data_time_field = 'report';
	page.editValues.financial_available_time_field = 'ann';
	page.editValues.financial_revision_field = 'revision';
	await page.save();
	const items = saved[0].body.items;
	assert.equal(items.find((item) => item.metadataKey === 'financial_available_time_field').metadataValue, 'ann');
	assert.deepEqual(JSON.parse(items.find((item) => item.metadataKey === 'data_granularity').metadataValue), { unit: 'QUARTER', interval: 1 });
	assert.equal(
		items.some((item) => item.metadataKey === 'calendar_code'),
		false
	);
	page.editValues.dataset_category = 'GENERAL';
	await vue.nextTick();
	assert.equal(page.editValues.financial_available_time_field, '');
	assert.equal(page.editValues.financial_revision_field, '');
});

test('metric form derives field type and limits editable semantics to coarse numeric types', async () => {
	const dialog = load(
		'src/views/appconfig/appmetric/AppMetricFormDialog.vue',
		'module.exports={form,fieldOptions,numericField,semanticOptions};',
		{
			'/@/api/appmetric/appMetricApi': {},
			'/@/types/appmetric/constants': { METRIC_CATEGORY_OPTIONS: [] },
			'/@/types/appmetric/entity': { createDefaultAppMetric: () => ({ fieldCode: '', semanticType: '' }) },
			'/@/types/asset': { ASSET_TYPE_OPTIONS: [] },
		},
		{ modelValue: false }
	);
	dialog.fieldOptions.value = [
		{ fieldCode: 'number', fieldType: 'DECIMAL(18,4)' },
		{ fieldCode: 'text', fieldType: 'STRING' },
	];
	dialog.form.fieldCode = 'number';
	await vue.nextTick();
	assert.equal(dialog.numericField.value, true);
	assert.equal(dialog.form.semanticType, 'NUMBER');
	assert.deepEqual(plain(dialog.semanticOptions.map((item) => item.value)), ['NUMBER', 'PERCENT', 'PRICE', 'AMOUNT', 'QUANTITY']);
	dialog.form.semanticType = 'PERCENT';
	dialog.form.fieldCode = 'text';
	await vue.nextTick();
	assert.equal(dialog.numericField.value, false);
	assert.equal(dialog.form.semanticType, '');
});
