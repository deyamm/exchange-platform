const { test } = require('node:test');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const vue = require('vue');
const { randomUUID } = require('node:crypto');
function load(file, props = {}, exposed = '', events = [], capabilities = {}) {
	const content = readFileSync(path.join(__dirname, '..', file), 'utf8');
	const source = file.endsWith('.vue') ? parse(content).descriptor.scriptSetup.content : content;
	const code = ts.transpileModule(source + '\n' + exposed, {
		compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
	}).outputText;
	const module = { exports: {} };
	vm.runInNewContext(code, {
		module,
		exports: module.exports,
		crypto: { randomUUID },
		defineProps: () => props,
		defineEmits:
			() =>
			(...args) =>
				events.push(args),
		require: (name) => {
			if (name === 'vue') return vue;
			if (name === '/@/types/metricUnits') return load('src/types/metricUnits.ts');
			if (name === '/@/types/metricAnalysis') return load('src/types/metricAnalysis.ts');
			if (name === '/@/api/metricValueApi') return { getMetricTemporalCapabilities: async () => capabilities };
			if (name.endsWith('.vue')) return {};
			throw Error('Unexpected import ' + name);
		},
	});
	return module.exports;
}
const plain = (x) => JSON.parse(JSON.stringify(x));
test('analysis details read shared metadata, value references, inline observations and legacy snapshots', () => {
	const props = { metadata: {
			expressions: { e: { metricCode: 'M', outputUnit: 'CNY', displayUnit: '万元', displayScale: '10000' } },
			metrics: { M: { metricName: '收盘价', outputUnit: 'CNY', displayUnit: '万元', displayScale: '10000' } },
			series: { s: { metricCode: 'M', samplePeriod: { unit: 'DAY', basis: 'CALENDAR' } } },
			conditions: { c: { leftExpressionId: 'e', rightConstant: { value: '50000', status: 'VALID' } } },
		}, analysis: {
		expressionValues: { e: { value: null, status: 'MISSING', validCount: 0 } },
		conditionResults: { c: { truth: 'UNKNOWN', lastPointIndex: 1, failurePointIndex: 1 } },
		observationPoints: { c: [
			{ leftValue: { value: '0', status: 'VALID' }, truth: 'TRUE' },
			{ leftValueRef: 'e', truth: 'UNKNOWN' },
		] },
		inputSeries: { s: { points: [{ value: '0', status: 'VALID' }] } },
	} };
	const detail = load('src/components/common/AnalysisEvidence.vue', props,
		'module.exports={expressions,conditions,inputSeries,formatInput,metricName};');
	assert.equal(detail.expressions.value[0].displayUnit, '万元');
	assert.equal(detail.expressions.value[0].value, null);
	assert.equal(detail.conditions.value[0].points[0].leftValue.value, '0');
	assert.equal(detail.conditions.value[0].points[1].leftValue.value, null);
	assert.equal(detail.conditions.value[0].points[1].rightValue.value, '50000');
	assert.equal(detail.inputSeries.value[0].metricCode, 'M');
	assert.equal(detail.formatInput('10000', 'M'), '1 万元');
	assert.equal(detail.metricName('M'), '收盘价');
	const legacy = load('src/components/common/AnalysisEvidence.vue', { analysis: {
		expressionValues: { e: { value: false, metricCode: 'M', outputUnit: 'BOOLEAN' } },
		conditionResults: { c: { truth: 'TRUE' } },
		observationPoints: { c: [{ leftValue: { value: false }, rightValue: { value: false }, truth: 'TRUE' }] },
	} }, 'module.exports={expressions,conditions};');
	assert.equal(legacy.expressions.value[0].value, false);
	assert.equal(legacy.conditions.value[0].points[0].rightValue.value, false);
});
test('shared expressions preserve decimal strings, all units, CGR/GEO parameters and independent clone IDs', () => {
	const types = load('src/types/metricAnalysis.ts');
	const c = types.newTemporalCondition('CLOSE');
	c.right = { kind: 'METRIC', expression: types.rawExpression('CLOSE') };
	c.right.expression.aggregation = { method: 'AVG', window: { length: 60, unit: 'TRADE_DAY', basis: 'TRADE_BAR' } };
	c.observation = { mode: 'ALL', window: { length: 30, unit: 'TRADE_DAY', basis: 'CALENDAR' } };
	const clone = types.cloneCondition(c);
	assert.notEqual(clone.id, c.id);
	assert.notEqual(clone.left.id, c.left.id);
	assert.notEqual(clone.right.expression.id, c.right.expression.id);
	assert.deepEqual(plain(clone.observation), plain(c.observation));
	assert.equal(types.outputUnit({ ...c.left, aggregation: { method: 'CGR', rateBasis: 'ANNUALIZED' } }, '元'), 'RATIO');
	assert.deepEqual(plain(types.capabilityBases({ periods: [{ unit: 'HALF_YEAR', bases: ['REPORT_PERIOD', 'CALENDAR'] }] }, 'HALF_YEAR')), [
		'REPORT_PERIOD',
		'CALENDAR',
	]);
});
test('shared editor emits finite CGR, GEO and NONE sampling definitions without stale options', async () => {
	const events = [],
		props = vue.reactive({ modelValue: { id: 'e', metricCode: 'CLOSE', aggregation: { method: 'NONE' } } });
	const caps = {
		dataType: 'NUMBER',
		methods: ['NONE', 'AVG', 'CGR', 'GEO_AVG'],
		geometricModes: ['VALUE'],
		periods: [
			{ unit: 'TRADE_DAY', bases: ['CALENDAR', 'TRADE_BAR'] },
			{ unit: 'HALF_YEAR', bases: ['CALENDAR'] },
		],
	};
	const scope = vue.effectScope();
	const editor = scope.run(() =>
		load('src/components/common/MetricExpressionEditor.vue', props, 'module.exports={changeMethod,patchAggregation,changePeriod};', events, caps)
	);
	try {
		await new Promise(setImmediate);
		editor.changeMethod('CGR');
		let e = plain(events.at(-1)[1]);
		assert.equal(e.aggregation.rateBasis, 'PER_PERIOD');
		assert.ok(e.aggregation.window);
		props.modelValue = e;
		editor.patchAggregation({ rateBasis: 'ANNUALIZED' });
		assert.equal(events.at(-1)[1].aggregation.rateBasis, 'ANNUALIZED');
		editor.changeMethod('GEO_AVG');
		assert.equal(events.at(-1)[1].aggregation.geometricMode, 'VALUE');
		editor.changeMethod('NONE');
		assert.deepEqual(plain(events.at(-1)[1].aggregation), { method: 'NONE' });
		props.modelValue = plain(events.at(-1)[1]);
		editor.changePeriod('HALF_YEAR');
		assert.deepEqual(plain(events.at(-1)[1].samplePeriod), { unit: 'HALF_YEAR', basis: 'CALENDAR' });
	} finally {
		scope.stop();
	}
});
test('condition editor keeps precise constants and derives observation period from the expression', () => {
	const events = [],
		props = vue.reactive({
			modelValue: {
				id: 'c',
				left: { id: 'e', metricCode: 'ROE', aggregation: { method: 'AVG', window: { length: 3, unit: 'YEAR', basis: 'REPORT_PERIOD' } } },
				operator: 'GT',
				right: { kind: 'CONSTANT', value: '' },
			},
		});
	const editor = load(
		'src/components/common/MetricConditionEditor.vue',
		props,
		'module.exports={changeConstant,toggleObservation,changeOperator};',
		events
	);
	editor.changeConstant('0.123456789012345678');
	assert.equal(events.at(-1)[1].right.value, '0.123456789012345678');
	editor.toggleObservation(true);
	assert.deepEqual(plain(events.at(-1)[1].observation.window), { length: 3, unit: 'YEAR', basis: 'REPORT_PERIOD' });
	editor.changeOperator('IS_NULL');
	assert.equal(events.at(-1)[1].right, undefined);
});

test('all financial semantics offer quarter values and keep annual report sampling for aggregation', async () => {
	for (const semanticType of ['NUMBER', 'PERCENT', 'PRICE', 'AMOUNT', 'QUANTITY']) {
		const props = vue.reactive({ modelValue: { id: 'f', metricCode: 'FIN', aggregation: { method: 'NONE' } } });
		const events = [],
			scope = vue.effectScope();
		const caps = {
			financial: true,
			dataType: 'NUMBER',
			semanticType,
			reportTypes: ['Q1', 'H1', 'Q3', 'ANNUAL'],
			methods: ['NONE', 'AVG', 'SUM'],
			periods: [{ unit: 'YEAR', bases: ['REPORT_PERIOD'] }],
		};
		const editor = scope.run(() =>
			load('src/components/common/MetricExpressionEditor.vue', props, 'module.exports={changeReport,changeValueMode,changeMethod};', events, caps)
		);
		try {
			await new Promise(setImmediate);
			props.modelValue = plain(events.at(-1)[1]);
			assert.deepEqual(plain(props.modelValue.financial), { reportType: 'ANNUAL', valueMode: 'REPORTED' });
			editor.changeReport('H1');
			props.modelValue = plain(events.at(-1)[1]);
			editor.changeValueMode('QUARTER');
			props.modelValue = plain(events.at(-1)[1]);
			editor.changeMethod('AVG');
			const result = plain(events.at(-1)[1]);
			assert.deepEqual(result.financial, { reportType: 'H1', valueMode: 'QUARTER' });
			assert.deepEqual(result.aggregation.window, { unit: 'YEAR', basis: 'REPORT_PERIOD', length: 3 });
			assert.equal(result.samplePeriod, undefined);
		} finally {
			scope.stop();
		}
	}
});

test('financial right operand inherits report selection without silently replacing an unsupported report', async () => {
	const props = vue.reactive({ reportTypeLocked: 'Q1', modelValue: { id: 'r', metricCode: 'ANNUAL_ONLY', aggregation: { method: 'NONE' } } });
	const events = [],
		scope = vue.effectScope();
	scope.run(() =>
		load('src/components/common/MetricExpressionEditor.vue', props, '', events, {
			financial: true,
			dataType: 'NUMBER',
			reportTypes: ['ANNUAL'],
			methods: ['NONE'],
			periods: [{ unit: 'YEAR', bases: ['REPORT_PERIOD'] }],
		})
	);
	try {
		await new Promise(setImmediate);
		assert.equal(events.at(-1)[1].financial.reportType, 'Q1');
	} finally {
		scope.stop();
	}
});

test('fixed scales preserve large amounts and percent constants without binary rounding', () => {
	const units = load('src/types/metricUnits.ts');
	assert.equal(units.shiftDecimal('123456789012345678.123456', 6), '123456789012345678123456');
	assert.equal(
		units.formatMetricValue('123456789012345678123456', 'CNY', { displayScale: '1000000', displayUnit: '百万元' }),
		'123456789012345678.123456 百万元'
	);
	assert.equal(units.formatMetricValue('0.2', 'RATIO'), '20 %');
	const events = [],
		props = vue.reactive({
			modelValue: {
				id: 'c',
				left: { id: 'e', metricCode: 'P', aggregation: { method: 'NONE' } },
				operator: 'GT',
				right: { kind: 'CONSTANT', value: '0.2' },
			},
		});
	const editor = load(
		'src/components/common/MetricConditionEditor.vue',
		props,
		'module.exports={leftCapabilities,changeConstant,constantText,changeLeft};',
		events
	);
	editor.leftCapabilities.value = { dataType: 'NUMBER', semanticType: 'PERCENT', displayUnit: '%', displayScale: '0.01' };
	assert.equal(editor.constantText.value, '20');
	editor.changeConstant('12.3456789012345678');
	assert.equal(events.at(-1)[1].right.value, '0.123456789012345678');
	props.modelValue.operator = 'IS_NULL';
	props.modelValue.right = undefined;
	editor.changeLeft({ ...props.modelValue.left, metricCode: 'OTHER' });
	assert.equal(events.at(-1)[1].right, undefined);
});
