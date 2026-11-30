const { test } = require('node:test');
const assert = require('node:assert/strict');
const vue = require('vue');
const { load, harness, deferred, plain } = require('./analysis-pagination.test.cjs');

for (const kind of ['filtering', 'ranking']) {
    test(`${kind}: click copies request; editing the type during flight keeps the valid response and new draft`, async () => {
        const pending = deferred(); let sent;
        const h = harness(kind, { query: data => { sent = data; return pending.promise; } });
        try {
            const running = h.s.run();
            h.s.targetType.value = 'INDEX';
            await (kind === 'filtering' ? h.s.changeTargetType() : h.s.resetPage());
            assert.equal(sent.targetType, 'STOCK');
            assert.equal(sent.targetScope.targetType, 'STOCK');
            pending.resolve(h.response()); await running;
            assert.equal(h.s.targetType.value, 'INDEX');
            assert.equal(h.s.committed.value.request.targetType, 'STOCK');
            assert.equal(h.s.executed.value, true);
            assert.equal(h.s.isDraftModified.value, true);
            h.s.restoreExecutionParameters();
            assert.equal(h.s.targetType.value, 'STOCK');
            assert.equal(h.s.isDraftModified.value, false);
            assert.equal(h.s.result.value.queryId, 'cached-query');
        } finally { h.stop(); }
    });
    test(`${kind}: failed re-execution preserves result, columns and cross-page selection; can save again`, async () => {
        let fail = false;
        const h = harness(kind, { query: async () => { if (fail) throw new Error('query failed'); return h.response(); } });
        try {
            await h.s.run(); h.s.selected.value = ['1'];
            fail = true; h.s.asOfTime.value = '2026-11-30T10:00:00';
            await h.s.run();
            assert.equal(h.s.executed.value, true);
            assert.deepEqual(plain(h.s.selected.value), ['1']);
            assert.match(h.s.failure.value, /上次成功/);
            await h.s.save(); assert.equal(h.saves.length, 1);
        } finally { h.stop(); }
    });
    test(`${kind}: compare captures selection and committed type before waiting for save`, async () => {
        const pending = deferred(); const h = harness(kind, { save: () => pending.promise });
        try {
            await h.s.run(); h.s.selected.value = ['1'];
            const going = h.s.goCompare();
            h.s.targetType.value = 'INDEX'; h.s.selected.value = ['other'];
            pending.resolve({ resultId: 'snapshot' }); await going;
            assert.equal(h.navigation[0].query.targetType, 'STOCK');
            assert.equal(h.navigation[0].query.selectedTargetCodes, '1');
        } finally { h.stop(); }
    });
    test(`${kind}: compare cannot navigate an old execution after a new valid click`, async () => {
        const pending = deferred(); const h = harness(kind, { save: () => pending.promise });
        try {
            await h.s.run(); h.s.selected.value = ['1'];
            const going = h.s.goCompare(); await h.s.run();
            pending.resolve({ resultId: 'old' }); await going;
            assert.equal(h.navigation.length, 0);
        } finally { h.stop(); }
    });
    test(`${kind}: restore snapshot commits request, original values, view size and metadata without executing`, async () => {
        let snapshot;
        const h = harness(kind, { snapshot: async () => plain(snapshot) });
        try {
            await h.s.run();
            snapshot = { resultId: 'S', schemaVersion: 2, request: plain(h.s.committed.value.request),
                execution: plain(h.s.committed.value), viewState: { pageSize: 50 }, result: { ...h.response(1, 50), rows: [{ targetCode: 'original', metricValues: { M: 123 } }] } };
            snapshot.execution.schemaVersion = 2;
            h.s.asOfTime.value = '2026-11-30T12:00:00';
            await h.s.loadSnapshot('S');
            assert.equal(h.s.result.value.rows[0].metricValues.M, 123);
            assert.equal(h.s.pageSize.value, 50);
            assert.equal(h.s.asOfTime.value, null);
            assert.equal(h.executions.length, 1);
        } finally { h.stop(); }
    });
}

test('filtering: parameter rollback leaves result sort and selection unchanged', async () => {
    const h = harness('filtering');
    try {
        await h.s.run(); await h.s.handleSortChange({ prop: 'metricValues.M', order: 'descending' });
        h.s.selected.value = ['1']; h.s.asOfTime.value = '2026-11-29T12:00:00';
        h.s.restoreExecutionParameters();
        assert.equal(h.s.sortDirection.value, 'DESC'); assert.deepEqual(plain(h.s.selected.value), ['1']);
        assert.equal(h.executions.length, 1);
    } finally { h.stop(); }
});

function comparisonHarness(overrides = {}) {
    const scope = vue.effectScope(); const sends = [], saves = [];
    const s = scope.run(() => load('src/views/appconfig/ranking/compare.vue', {
        'vue-router': { useRoute: () => ({ query: {} }), useRouter: () => ({}) },
        'element-plus': { ElMessage: { warning: () => {}, success: () => {} } },
        '/@/api/commonSelectorApi': { querySelectableMetrics: async () => ({ records: [] }) },
        '/@/api/comparisonApi': {
            queryComparison: overrides.query || (async data => { sends.push(plain(data)); return { queryId: 'Q', targetType: 'STOCK', targets: [{ targetCode: 'A', targetName: 'Alpha' }, { targetCode: 'B', targetName: 'Beta' }], rows: [{ metricCode: 'M', metricName: 'Old', unit: '元', values: { A: 10, B: 20 } }] }; }),
            saveComparisonResult: async data => { saves.push(plain(data)); return { resultId: 'S' }; },
        },
    }, 'module.exports = { execute, save, targets, selectedMetrics, targetType, result, executed, resetTargets, asOfTime, restoreExecutionParameters, committed, isDraftModified };'));
    s.targets.value = [{ targetCode: 'A' }, { targetCode: 'B' }]; s.selectedMetrics.value = [{ metricCode: 'M', metricName: 'Old' }];
    return { s, sends, saves, stop: () => scope.stop() };
}
test('comparison: draft target and metric edits never mutate matrix columns; save submits only queryId', async () => {
    const h = comparisonHarness();
    try {
        await h.s.execute();
        h.s.targets.value.splice(0, 1); h.s.selectedMetrics.value = []; h.s.targetType.value = 'INDEX'; h.s.resetTargets();
        assert.equal(h.s.executed.value, true); assert.equal(h.s.result.value.targets.length, 2);
        await h.s.save(); assert.deepEqual(h.saves, [{ queryId: 'Q', viewState: {} }]);
        h.s.restoreExecutionParameters(); assert.equal(h.s.targets.value.length, 2); assert.equal(h.s.selectedMetrics.value[0].metricCode, 'M');
    } finally { h.stop(); }
});
test('comparison: responses commit by click identity and do not replace draft targets', async () => {
    const pending = []; const h = comparisonHarness({ query: () => { const p = deferred(); pending.push(p); return p.promise; } });
    try {
        const a = h.s.execute(), b = h.s.execute();
        h.s.targets.value = [{ targetCode: 'NEW' }];
        pending[0].resolve({ queryId: 'old', targets: [], rows: [] }); await a; assert.equal(h.s.executed.value, false);
        pending[1].resolve({ queryId: 'new', targets: [{ targetCode: 'A' }], rows: [] }); await b;
        assert.equal(h.s.result.value.queryId, 'new'); assert.equal(h.s.targets.value[0].targetCode, 'NEW');
    } finally { h.stop(); }
});

for (const kind of ['filtering', 'ranking']) {
    test(`${kind}: route snapshots stay on their owning page and do not replace later executions on activation`, async () => {
        let calls = 0, snapshot;
        const h = harness(kind, { snapshot: async () => { calls++; return plain(snapshot); } });
        try {
            await h.s.run();
            snapshot = { schemaVersion: 2, request: plain(h.s.committed.value.request), execution: plain(h.s.committed.value), result: h.response() };
            const owner = h.route.name;
            h.route.name = 'someOtherPage'; h.route.query = { snapshotResultId: 'S' };
            await vue.nextTick(); assert.equal(calls, 0);
            h.route.name = owner; await vue.nextTick(); await new Promise(setImmediate);
            assert.equal(calls, 1);
            await h.s.run();
            h.s.restoreRouteSnapshot(); await vue.nextTick(); assert.equal(calls, 1);
        } finally { h.stop(); }
    });
    test(`${kind}: a newer snapshot invalidates a pending execution and keeps the snapshot loading owner`, async () => {
        const pending = deferred(), snapshotPending = deferred();
        const h = harness(kind, { query: () => pending.promise, snapshot: () => snapshotPending.promise });
        try {
            const running = h.s.run(); const loading = h.s.loadSnapshot('S');
            pending.resolve(h.response()); await running;
            assert.equal(h.s.loading.value, true); assert.equal(h.s.executed.value, false);
            const request = kind === 'filtering' ? h.s.toRequest() : { targetType: 'STOCK', targetScope: { targetType: 'STOCK', scopeType: 'ALL', scopeValues: [] }, asOfTime: null, rankingRules: plain(h.s.rules.value), topN: 50 };
            snapshotPending.resolve({ request, result: h.response() }); await loading;
            assert.equal(h.s.committed.value.sourceResultId, 'S'); assert.equal(h.s.loading.value, false);
        } finally { h.stop(); }
    });
    test(`${kind}: A to B to A scope option replies cannot overwrite newer options`, async () => {
        const pending = [];
        const h = harness(kind, { options: () => { const p = deferred(); pending.push(p); return p.promise; } });
        try {
            const reset = kind === 'filtering' ? h.s.changeTargetType : h.s.resetPage;
            const a = reset(); h.s.targetType.value = 'INDEX'; const b = reset(); h.s.targetType.value = 'STOCK'; const newer = reset();
            pending[2].resolve({ board: [{ code: 'new' }] }); await newer;
            pending[0].resolve({ board: [{ code: 'old' }] }); await a; pending[1].resolve({}); await b;
            assert.equal(h.s.scopeOptions.value.board[0].code, 'new');
        } finally { h.stop(); }
    });
}
test('filtering: restored operands preserve string types and commas until edited', async () => {
    const h = harness('filtering');
    try {
        await h.s.run();
        h.s.committed.value.request.conditionGroups[0].conditions[0] = { metricCode: 'M', operator: 'IN', value: ['001', 'a,b'] };
        h.s.asOfTime.value = '2026-11-29T10:00:00'; h.s.restoreExecutionParameters();
        assert.deepEqual(plain(h.s.toRequest().conditionGroups[0].conditions[0].value), ['001', 'a,b']);
        assert.equal(h.s.isDraftModified.value, false);
        h.s.conditionGroups.value[0].conditions[0].value = '2,3';
        assert.deepEqual(plain(h.s.toRequest().conditionGroups[0].conditions[0].value), [2, 3]);
    } finally { h.stop(); }
});

test('time picker: empty specified time blocks execution, clearing keeps specified mode, restore sets the recorded mode', async () => {
    const props = vue.reactive({ modelValue: null }); const scope = vue.effectScope();
    const s = scope.run(() => load('src/components/common/AsOfTimePicker.vue', {
        'element-plus': { ElMessage: { warning: () => {} } },
    }, 'module.exports = { mode, specifiedTime, emitValue, validate, restore };', {
        defineProps: () => props, withDefaults: value => value,
        defineEmits: () => (_event, value) => { props.modelValue = value; }, defineExpose: () => {},
    }));
    try {
        assert.equal(s.validate(), true);
        s.mode.value = 'SPECIFIED'; await vue.nextTick(); assert.equal(s.validate(), false);
        s.specifiedTime.value = '2026-11-30T10:00:00'; s.emitValue(s.specifiedTime.value); await vue.nextTick(); assert.equal(s.validate(), true);
        s.specifiedTime.value = ''; s.emitValue(null); await vue.nextTick();
        assert.equal(s.mode.value, 'SPECIFIED'); assert.equal(s.validate(), false);
        s.restore(null); await vue.nextTick(); assert.equal(s.mode.value, 'LATEST'); assert.equal(s.validate(), true);
        s.restore('2026-11-29T11:00:00'); await vue.nextTick(); assert.equal(s.mode.value, 'SPECIFIED'); assert.equal(s.specifiedTime.value, '2026-11-29T11:00:00');
    } finally { scope.stop(); }
});
