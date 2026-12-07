const { test } = require('node:test');
const assert = require('node:assert/strict');
const vue = require('vue');
const { load, harness, deferred, plain } = require('./analysis-pagination.test.cjs');

for (const kind of ['filtering', 'ranking']) {
	test(`${kind}: click copies request; editing the type during flight keeps the valid response and new draft`, async () => {
		const pending = deferred();
		let sent;
		const h = harness(kind, {
			query: (data) => {
				sent = plain(data);
				return pending.promise;
			},
		});
		try {
			const running = h.s.run();
			h.s.targetType.value = 'INDEX';
			await (kind === 'filtering' ? h.s.changeTargetType() : h.s.resetPage());
			assert.equal(sent.targetType, 'STOCK');
			assert.equal(sent.targetScope.targetType, 'STOCK');
			pending.resolve({ ...h.response(), execution: { schemaVersion: 2, displayMetadata: {}, request: sent } });
			await running;
			assert.equal(h.s.targetType.value, 'INDEX');
			assert.equal(h.s.committed.value.request.targetType, 'STOCK');
			assert.equal(h.s.executed.value, true);
			assert.equal(h.s.isDraftModified.value, true);
			assert.equal(h.s.result.value.queryId, 'cached-query');
		} finally {
			h.stop();
		}
	});
	test(`${kind}: failed re-execution preserves result, columns and cross-page selection; can save again`, async () => {
		let fail = false;
		const h = harness(kind, {
			query: async () => {
				if (fail) throw new Error('query failed');
				return h.response();
			},
		});
		try {
			await h.s.run();
			h.s.selected.value = ['1'];
			fail = true;
			h.s.asOfTime.value = '2026-11-30T10:00:00';
			await h.s.run();
			assert.equal(h.s.executed.value, true);
			assert.deepEqual(plain(h.s.selected.value), ['1']);
			assert.match(h.s.failure.value, /上次成功/);
			await h.s.save();
			assert.equal(h.saves.length, 1);
		} finally {
			h.stop();
		}
	});
	test(`${kind}: compare captures selection and committed type before waiting for save`, async () => {
		const pending = deferred();
		const h = harness(kind, { save: () => pending.promise });
		try {
			await h.s.run();
			h.s.selected.value = ['1'];
			const going = h.s.goCompare();
			h.s.targetType.value = 'INDEX';
			h.s.selected.value = ['other'];
			pending.resolve({ resultId: 'snapshot' });
			await going;
			assert.equal(h.navigation[0].query.targetType, 'STOCK');
			assert.equal(h.navigation[0].query.selectedTargetCodes, '1');
		} finally {
			h.stop();
		}
	});
	test(`${kind}: compare cannot navigate an old execution after a new valid click`, async () => {
		const pending = deferred();
		const h = harness(kind, { save: () => pending.promise });
		try {
			await h.s.run();
			h.s.selected.value = ['1'];
			const going = h.s.goCompare();
			await h.s.run();
			pending.resolve({ resultId: 'old' });
			await going;
			assert.equal(h.navigation.length, 0);
		} finally {
			h.stop();
		}
	});
	test(`${kind}: restore snapshot commits request, original values, view size and metadata without executing`, async () => {
		let snapshot;
		const h = harness(kind, { snapshot: async () => plain(snapshot) });
		try {
			await h.s.run();
			snapshot = {
				resultId: 'S',
				schemaVersion: 2,
				request: plain(h.s.committed.value.request),
				execution: plain(h.s.committed.value),
				viewState: { pageSize: 50 },
				result: { ...h.response(1, 50), rows: [{ targetCode: 'original', metricValues: { M: 123 } }] },
			};
			snapshot.execution.schemaVersion = 2;
			h.s.asOfTime.value = '2026-11-30T12:00:00';
			await h.s.loadSnapshot('S');
			assert.equal(h.s.result.value.rows[0].metricValues.M, 123);
			assert.equal(h.s.pageSize.value, 50);
			assert.equal(h.s.asOfTime.value, null);
			assert.equal(h.executions.length, 1);
		} finally {
			h.stop();
		}
	});
}

function comparisonHarness(overrides = {}) {
	const scope = vue.effectScope();
	const sends = [],
		saves = [];
	const route = vue.reactive({ name: 'appComparing', query: {} });
	const router = {
		currentRoute: { value: route },
		replace: async (value) => {
			route.query = value.query;
		},
	};
	const s = scope.run(() =>
		load(
			'src/views/appconfig/ranking/compare.vue',
			{
				'vue-router': { useRoute: () => route, useRouter: () => router },
				'element-plus': { ElMessage: { warning: () => {}, success: () => {} } },
				'/@/api/commonSelectorApi': { querySelectableMetrics: async () => ({ records: [] }) },
				'/@/api/comparisonApi': {
					queryComparison:
						overrides.query ||
						(async (data) => {
							sends.push(plain(data));
							return {
								queryId: 'Q',
								execution: { schemaVersion: 2, request: plain(data), displayMetadata: {} },
								targetType: 'STOCK',
								targets: [
									{ targetCode: 'A', targetName: 'Alpha' },
									{ targetCode: 'B', targetName: 'Beta' },
								],
								rows: [{ metricCode: 'M', metricName: 'Old', unit: '元', values: { A: 10, B: 20 } }],
							};
						}),
					saveComparisonResult: async (data) => {
						saves.push(plain(data));
						return { resultId: 'S' };
					},
					getComparisonResult: overrides.snapshot,
				},
			},
			'module.exports = { execute, save, targets, comparisonRows, targetType, result, executed, resetTargets, asOfTime, loadSnapshot, restoreRouteSnapshot, committed, isDraftModified };'
		)
	);
	s.targets.value = [{ targetCode: 'A' }, { targetCode: 'B' }];
	s.comparisonRows.value = [{ rowId: 'p', expression: { id: 'M', metricCode: 'M', aggregation: { method: 'NONE' } } }];
	return { s, sends, saves, route, stop: () => scope.stop() };
}
test('comparison: draft target and metric edits never mutate matrix columns; save submits only queryId', async () => {
	const h = comparisonHarness();
	try {
		await h.s.execute();
		h.s.targets.value.splice(0, 1);
		h.s.comparisonRows.value = [];
		h.s.targetType.value = 'INDEX';
		h.s.resetTargets();
		assert.equal(h.s.executed.value, true);
		assert.equal(h.s.result.value.targets.length, 2);
		await h.s.save();
		assert.deepEqual(h.saves, [{ queryId: 'Q', viewState: {} }]);
		assert.equal(h.s.committed.value.request.targetCodes.length, 2);
		assert.equal(h.s.committed.value.request.rows[0].expression.metricCode, 'M');
	} finally {
		h.stop();
	}
});
test('comparison: responses commit by click identity and do not replace draft targets', async () => {
	const pending = [];
	const h = comparisonHarness({
		query: () => {
			const p = deferred();
			pending.push(p);
			return p.promise;
		},
	});
	try {
		const a = h.s.execute(),
			b = h.s.execute();
		h.s.targets.value = [{ targetCode: 'NEW' }];
		pending[0].resolve({ queryId: 'old', targets: [], rows: [] });
		await a;
		assert.equal(h.s.executed.value, false);
		pending[1].resolve({
			queryId: 'new',
			execution: { schemaVersion: 2, request: {}, displayMetadata: {} },
			targets: [{ targetCode: 'A' }],
			rows: [],
		});
		await b;
		assert.equal(h.s.result.value.queryId, 'new');
		assert.equal(h.s.targets.value[0].targetCode, 'NEW');
	} finally {
		h.stop();
	}
});

for (const kind of ['filtering', 'ranking']) {
	test(`${kind}: selecting history restores in place and URL changes never auto-load`, async () => {
		let calls = 0,
			snapshot;
		const h = harness(kind, {
			snapshot: async () => {
				calls++;
				return plain(snapshot);
			},
		});
		try {
			await h.s.run();
			snapshot = { schemaVersion: 3, request: plain(h.s.committed.value.request), execution: plain(h.s.committed.value), result: h.response() };
			h.route.query = { snapshotResultId: 'unrelated', keep: 'value' };
			await vue.nextTick();
			await new Promise(setImmediate);
			assert.equal(calls, 0);
			await h.s.loadSnapshot('S');
			assert.equal(calls, 1);
			assert.deepEqual(plain(h.route.query), { snapshotResultId: 'unrelated', keep: 'value' });
			assert.equal(h.navigation.length, 0);
			assert.equal(h.s.result.value.queryId, undefined);
			assert.equal(h.executions.length, 1);
		} finally {
			h.stop();
		}
	});
	test(`${kind}: a newer snapshot invalidates a pending execution and keeps the snapshot loading owner`, async () => {
		const pending = deferred(),
			snapshotPending = deferred();
		const h = harness(kind, { query: () => pending.promise, snapshot: () => snapshotPending.promise });
		try {
			const running = h.s.run();
			const loading = h.s.loadSnapshot('S');
			pending.resolve(h.response());
			await running;
			assert.equal(h.s.loading.value, true);
			assert.equal(h.s.executed.value, false);
			const request =
				kind === 'filtering'
					? h.s.toRequest()
					: {
							targetType: 'STOCK',
							targetScope: { targetType: 'STOCK', scopeType: 'ALL', scopeValues: [] },
							asOfTime: null,
							rankingRules: plain(h.s.rules.value),
							topN: 50,
					  };
			snapshotPending.resolve({ request, execution: { schemaVersion: 2, request, displayMetadata: {} }, result: h.response() });
			await loading;
			assert.equal(h.s.committed.value.sourceResultId, 'S');
			assert.equal(h.s.loading.value, false);
		} finally {
			h.stop();
		}
	});
	test(`${kind}: A to B to A scope option replies cannot overwrite newer options`, async () => {
		const pending = [];
		const h = harness(kind, {
			options: () => {
				const p = deferred();
				pending.push(p);
				return p.promise;
			},
		});
		try {
			const reset = kind === 'filtering' ? h.s.changeTargetType : h.s.resetPage;
			const a = reset();
			h.s.targetType.value = 'INDEX';
			const b = reset();
			h.s.targetType.value = 'STOCK';
			const newer = reset();
			pending[2].resolve({ board: [{ code: 'new' }] });
			await newer;
			pending[0].resolve({ board: [{ code: 'old' }] });
			await a;
			pending[1].resolve({});
			await b;
			assert.equal(h.s.scopeOptions.value.board[0].code, 'new');
		} finally {
			h.stop();
		}
	});
}
test('filtering: restored operands preserve string types and commas until edited', async () => {
	let snapshot;
	const h = harness('filtering', { snapshot: async () => plain(snapshot) });
	try {
		await h.s.run();
		h.s.committed.value.request.conditionGroups[0].conditions[0] = {
			id: 'c',
			left: { id: 'M', metricCode: 'M', aggregation: { method: 'NONE' } },
			operator: 'IN',
			right: { kind: 'CONSTANT', value: ['001', 'a,b'] },
		};
		snapshot = { request: plain(h.s.committed.value.request), execution: plain(h.s.committed.value), result: h.response() };
		await h.s.loadSnapshot('S');
		assert.deepEqual(plain(h.s.toRequest().conditionGroups[0].conditions[0].right.value), ['001', 'a,b']);
		assert.equal(h.s.isDraftModified.value, false);
		h.s.conditionGroups.value[0].conditions[0].right.value = '2,3';
		assert.equal(h.s.toRequest().conditionGroups[0].conditions[0].right.value, '2,3');
	} finally {
		h.stop();
	}
});

test('time picker: empty specified time blocks execution, clearing keeps specified mode, restore sets the recorded mode', async () => {
	const props = vue.reactive({ modelValue: null });
	const scope = vue.effectScope();
	const s = scope.run(() =>
		load(
			'src/components/common/AsOfTimePicker.vue',
			{
				'element-plus': { ElMessage: { warning: () => {} } },
			},
			'module.exports = { mode, specifiedTime, emitValue, validate, restore };',
			{
				defineProps: () => props,
				withDefaults: (value) => value,
				defineEmits: () => (_event, value) => {
					props.modelValue = value;
				},
				defineExpose: () => {},
			}
		)
	);
	try {
		assert.equal(s.validate(), true);
		s.mode.value = 'SPECIFIED';
		await vue.nextTick();
		assert.equal(s.validate(), false);
		s.specifiedTime.value = '2026-11-30T10:00:00';
		s.emitValue(s.specifiedTime.value);
		await vue.nextTick();
		assert.equal(s.validate(), true);
		s.specifiedTime.value = '';
		s.emitValue(null);
		await vue.nextTick();
		assert.equal(s.mode.value, 'SPECIFIED');
		assert.equal(s.validate(), false);
		s.restore(null);
		await vue.nextTick();
		assert.equal(s.mode.value, 'LATEST');
		assert.equal(s.validate(), true);
		s.restore('2026-11-29T11:00:00');
		await vue.nextTick();
		assert.equal(s.mode.value, 'SPECIFIED');
		assert.equal(s.specifiedTime.value, '2026-11-29T11:00:00');
	} finally {
		scope.stop();
	}
});

function drawerHarness(fetch, propsOverride = {}) {
	const props = vue.reactive({ resultType: 'FILTERING', busy: false, saving: false, modified: false, failure: '', resultCount: 3, ...propsOverride });
	const scope = vue.effectScope();
	const s = scope.run(() =>
		load(
			'src/components/common/AnalysisExecutionControls.vue',
			{
				'/@/api/analysisHistoryApi': { getRecentAnalysisResults: fetch },
			},
			'module.exports = { open, records, historyLoading, historyError, refreshHistory, scopeText, conditionText, resultText };',
			{
				defineProps: () => props,
				defineEmits: () => () => {},
			}
		)
	);
	return { s, props, stop: () => scope.stop() };
}
test('drawer: opening fetches this page kind, save refreshes history, failures can retry and only ten records appear', async () => {
	let fail = false;
	const kinds = [];
	const h = drawerHarness(async (kind) => {
		kinds.push(kind);
		if (fail) throw Error('offline');
		return Array.from({ length: 12 }, (_, i) => ({ resultId: String(i) }));
	});
	try {
		assert.equal(kinds.length, 0);
		h.s.open.value = true;
		await vue.nextTick();
		await new Promise(setImmediate);
		assert.deepEqual(kinds, ['FILTERING']);
		assert.equal(h.s.records.value.length, 10);
		h.props.savedAt = '2026-12-01T10:00:00';
		await vue.nextTick();
		await new Promise(setImmediate);
		assert.equal(kinds.length, 2);
		fail = true;
		await h.s.refreshHistory();
		assert.match(h.s.historyError.value, /加载失败/);
		fail = false;
		await h.s.refreshHistory();
		assert.equal(h.s.historyError.value, '');
	} finally {
		h.stop();
	}
});
test('drawer: stale history cannot replace a later refresh', async () => {
	const pending = [];
	const h = drawerHarness(() => {
		const p = deferred();
		pending.push(p);
		return p.promise;
	});
	try {
		const a = h.s.refreshHistory(),
			b = h.s.refreshHistory();
		pending[1].resolve([{ resultId: 'new' }]);
		await b;
		pending[0].resolve([{ resultId: 'old' }]);
		await a;
		assert.equal(h.s.records.value[0].resultId, 'new');
		assert.equal(h.s.historyLoading.value, false);
	} finally {
		h.stop();
	}
});
test('drawer: summaries show original scope names, condition operators, ordered ranking rules and results', () => {
	const h = drawerHarness(async () => []);
	try {
		const metadata = { scopeName: '板块', scopeOptions: { board: [{ code: 'B', name: '历史板块' }] }, metrics: { M: { metricName: '市值' } } };
		assert.match(h.s.scopeText({ targetType: 'STOCK', targetScope: { scopeType: 'BOARD', scopeValues: ['B'] } }, metadata), /历史板块/);
		assert.match(
			h.s.conditionText(
				{
					conditionGroups: [
						{
							conditions: [
								{
									id: 'c',
									left: { id: 'M', metricCode: 'M', aggregation: { method: 'NONE' } },
									operator: 'IN',
									right: { kind: 'CONSTANT', value: ['001', 'a,b'] },
								},
							],
						},
					],
					groupOperator: 'AND',
				},
				metadata
			),
			/市值.*属于.*001.*a,b/
		);
		assert.match(
			h.s.conditionText(
				{ rankingRules: [{ expression: { id: 'M', metricCode: 'M', aggregation: { method: 'NONE' } }, sortDirection: 'ASC' }], topN: 20 },
				metadata
			),
			/1\. 市值.*从低到高\nTop 20/
		);
		assert.match(h.s.resultText(3, 100), /命中 3 个标的 \/ 执行范围 100 个/);
	} finally {
		h.stop();
	}
});
test('history API requests the matching analysis kind', () => {
	const calls = [];
	const api = load('src/api/analysisHistoryApi.ts', { '/@/utils/http': { default: { get: (...args) => calls.push(plain(args)) } } });
	api.getRecentAnalysisResults('COMPARISON');
	assert.deepEqual(calls, [['/api/v1/analytics/analysis/results', { params: { resultType: 'COMPARISON' } }]]);
});

test('comparison: loading history restores matrix and parameters, retaining URL snapshot recovery', async () => {
	let snapshot,
		calls = 0;
	const h = comparisonHarness({
		snapshot: async () => {
			calls++;
			return plain(snapshot);
		},
	});
	try {
		await h.s.execute();
		snapshot = {
			schemaVersion: 3,
			request: plain(h.s.committed.value.request),
			execution: plain(h.s.committed.value),
			result: plain(h.s.result.value),
			savedAt: '2026-12-01T10:00:00',
		};
		h.s.targetType.value = 'INDEX';
		h.s.resetTargets();
		await h.s.loadSnapshot('saved');
		await vue.nextTick();
		assert.equal(h.s.targetType.value, 'STOCK');
		assert.equal(h.s.targets.value.length, 2);
		assert.equal(h.s.comparisonRows.value[0].expression.metricCode, 'M');
		assert.equal(h.s.result.value.targets[0].targetCode, 'A');
		assert.equal(h.s.result.value.queryId, undefined);
		assert.equal(h.route.query.snapshotResultId, 'saved');
		assert.equal(h.sends.length, 1);
		assert.equal(calls, 1);
		h.route.query = { snapshotResultId: 'another' };
		await vue.nextTick();
		await new Promise(setImmediate);
		assert.equal(calls, 2);
		assert.equal(h.sends.length, 1);
	} finally {
		h.stop();
	}
});
