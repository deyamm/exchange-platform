const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { randomUUID } = require('node:crypto');
const { test } = require('node:test');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const vue = require('vue');

const plain = value => JSON.parse(JSON.stringify(value));
function load(file, dependencies = {}, exposed = '', globals = {}) {
    const source = readFileSync(path.join(__dirname, '..', file), 'utf8');
    const script = file.endsWith('.vue') ? parse(source).descriptor.scriptSetup.content : source;
    const output = ts.transpileModule(`${script}\n${exposed}`, {
        compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
    }).outputText;
    const module = { exports: {} };
    vm.runInNewContext(output, {
        ...globals,
        module, exports: module.exports, crypto: { randomUUID },
        require: name => {
            if (name in dependencies) return dependencies[name];
            if (name === 'vue') return { ...vue, onMounted: () => {}, onActivated: () => {}, onDeactivated: () => {}, onBeforeUnmount: () => {} };
            if (name.endsWith('/useAnalysisExecution')) return load('src/utils/useAnalysisExecution.ts');
            if (name === '/@/types/metricAnalysis') return load('src/types/metricAnalysis.ts');
            if (name.endsWith('.vue')) return {};
            throw new Error(`Unexpected dependency: ${name}`);
        },
    }, { filename: file });
    return module.exports;
}
const targetScope = load('src/types/targetScope.ts');
const deferred = () => {
    let resolve, reject;
    const promise = new Promise((yes, no) => { resolve = yes; reject = no; });
    return { promise, resolve, reject };
};
function harness(kind, overrides = {}) {
    const executions = [], pages = [], saves = [], navigation = [];
    let state;
    const response = (pageNo = 1, pageSize = 20) => ({ queryId: 'cached-query', total: 65, pageNo, pageSize,
        execution: {schemaVersion:2, executionId:'cached-query',request:plain(state.draft()), displayMetadata:{metrics:plain(state.metricCatalog.value)},trust:'VERIFIED'},
        rows: [{ targetCode: String(pageNo), targetName: `第${pageNo}页`, expressionValues: { M: '10' } }] });
    const query = overrides.query || (async (...args) => { executions.push(plain(args)); return response(); });
    const page = overrides.page || (async (...args) => { pages.push(args); return response(args[1], args[2]); });
    const save = overrides.save || (async data => { saves.push(plain(data)); return { resultId: 'saved-result' }; });
    const isFiltering = kind === 'filtering';
    const route = vue.reactive({ name: isFiltering ? 'pagesFiltering' : 'appRanking', query: {} });
    const router = { currentRoute: { value: route }, push: value => navigation.push(plain(value)), replace: async value => { route.query = value.query; } };
    const scope = vue.effectScope();
    const s = scope.run(() => load(`src/views/appconfig/${isFiltering ? 'filtering' : 'ranking'}/index.vue`, {
        '/@/router': { router }, '/@/router/index': { router },
        'vue-router': { useRoute: () => route },
        'element-plus': { ElMessage: { warning: () => {}, success: () => {} } },
        '/@/types/targetScope': targetScope,
        '/@/api/screeningApi': { queryScreeningResult: query, queryScreeningResultPage: page, saveScreeningResult: save, queryScreeningScopeOptions: overrides.options || (async () => ({})), getScreeningResultSnapshot: overrides.snapshot },
        '/@/api/rankingApi': { queryRanking: query, queryRankingPage: page, saveRankingResult: save, getRankingResult: overrides.snapshot },
    }, `module.exports = { result, pageSize, loading, loadResultPage, goCompare, asOfTime, targetType, committed, isDraftModified, metricCatalog, loadSnapshot, lifecycle, timePicker, failure, scopeOptions,
        draft: ${isFiltering ? 'toRequest' : 'request'},
        run: ${isFiltering ? 'executeScreening' : 'execute'},
        save: ${isFiltering ? 'saveResultSnapshot' : 'save'},
        executed: ${isFiltering ? 'hasExecuted' : 'executed'},
        selected: ${isFiltering ? 'selectedTargetCodes' : 'selectedCodes'},
        ${isFiltering ? 'conditionGroups, handleSortChange, defaultSort, resultTable, changeTargetType, resultMetricCodes, sortMetricCode, sortDirection, toRequest' : 'rules, topN, resetPage, resultRules'} };`));
    state = s;
    if (isFiltering) s.conditionGroups.value[0].conditions.push({ id: 'c', definition:{id:'c',left:{id:'M',metricCode:'M',aggregation:{method:'NONE'}},operator:'IS_NOT_NULL'}, nextOperator: 'AND' });
    else s.rules.value = [{ expression:{id:'M',metricCode:'M',aggregation:{method:'NONE'}}, sortDirection: 'DESC', priority: 0 }];
    return { s, route, executions, pages, saves, navigation, response, stop: () => scope.stop() };
}

for (const kind of ['filtering', 'ranking']) {
    test(`${kind}: page/size changes read the cached query and snapshots keep the displayed view`, async () => {
        const h = harness(kind);
        try {
            await h.s.run();
            assert.equal(h.executions.length, 1);
            assert.deepEqual(h.executions[0].slice(1), [1, 20]);
            if (kind === 'ranking') assert.equal(h.executions[0][0].topN, 50);
            h.s.selected.value = ['first-page-code'];
            await h.s.loadResultPage(2);
            assert.deepEqual(h.pages, [kind === 'filtering' ? ['cached-query', 2, 20, '', ''] : ['cached-query', 2, 20]]);
            assert.deepEqual(plain(h.s.selected.value), ['first-page-code']);
            assert.equal(h.s.result.value.pageNo, 2);
            await h.s.loadResultPage(1, 50);
            assert.equal(h.s.pageSize.value, 50);
            assert.equal(h.executions.length, 1);
            await h.s.save();
            await h.s.goCompare();
            const savedRequest = { queryId: 'cached-query', viewState: { pageSize: 50, ...(kind === 'filtering' ? { sortMetricCode: '', sortDirection: '' } : {}) } };
            assert.deepEqual(h.saves, [savedRequest, savedRequest]);
            assert.equal(h.navigation[0].query.selectedTargetCodes, 'first-page-code');
            assert.equal(h.navigation[0].query.sourceId, 'saved-result');
            h.s.asOfTime.value = '2026-11-28T15:00:00';
            assert.equal(h.s.executed.value, true);
            assert.equal(h.s.result.value.queryId, 'cached-query');
            assert.deepEqual(plain(h.s.selected.value), ['first-page-code']);
            await h.s.save();
            assert.equal(h.saves.length, 3);
        } finally { h.stop(); }
    });

    test(`${kind}: expired temporary execution preserves loaded results; other errors preserve the displayed page and size`, async () => {
        let error = new Error('network');
        const h = harness(kind, { page: async () => { throw error; } });
        try {
            await h.s.run();
            await h.s.loadResultPage(1, 100);
            assert.equal(h.s.result.value.pageNo, 1);
            assert.equal(h.s.pageSize.value, 20);
            assert.equal(h.s.executed.value, true);
            error = { code: 41001, message: '查询结果已过期或不存在，请重新执行' };
            await h.s.loadResultPage(2);
            assert.equal(h.s.executed.value, true);
            assert.equal(h.s.loading.value, false);
            assert.equal(h.s.result.value.rows.length, 1);
        } finally { h.stop(); }
    });

    test(`${kind}: stale page responses cannot overwrite newer pages; draft edits preserve paging`, async () => {
        const pending = [];
        const h = harness(kind, { page: () => { const item = deferred(); pending.push(item); return item.promise; } });
        try {
            await h.s.run();
            const old = h.s.loadResultPage(2);
            const latest = h.s.loadResultPage(3);
            pending[0].resolve(h.response(2)); await old;
            assert.equal(h.s.result.value.pageNo, 1);
            assert.equal(h.s.loading.value, true);
            pending[1].resolve(h.response(3)); await latest;
            assert.equal(h.s.result.value.pageNo, 3);
            const stale = h.s.loadResultPage(2);
            h.s.asOfTime.value = '2026-11-28T15:00:00';
            pending[2].resolve(h.response(2)); await stale;
            assert.equal(h.s.executed.value, true);
            assert.equal(h.s.result.value.queryId, 'cached-query');
            assert.equal(h.s.result.value.pageNo, 2);
        } finally { h.stop(); }
    });

    test(`${kind}: old executions cannot overwrite a newer execution`, async () => {
        const pending = [];
        const h = harness(kind, { query: () => { const item = deferred(); pending.push(item); return item.promise; } });
        try {
            const old = h.s.run();
            const latest = h.s.run();
            pending[0].resolve({ ...h.response(), queryId: 'old' }); await old;
            assert.equal(h.s.executed.value, false);
            assert.equal(h.s.loading.value, true);
            pending[1].resolve({ ...h.response(), queryId: 'new' }); await latest;
            assert.equal(h.s.result.value.queryId, 'new');
            assert.equal(h.s.loading.value, false);
        } finally { h.stop(); }
    });
}

test('filtering: sorting, paging and clearing sort reuse the same cached query without executing again', async () => {
    const h = harness('filtering');
    try {
        await h.s.run();
        await h.s.loadResultPage(3);
        await h.s.handleSortChange({ prop: 'expressionValues.M', order: 'ascending' });
        assert.equal(h.executions.length, 1);
        assert.deepEqual(h.pages.at(-1), ['cached-query', 1, 20, 'M', 'ASC']);
        assert.equal(h.s.result.value.queryId, 'cached-query');
        assert.deepEqual(plain(h.s.defaultSort.value), { prop: 'expressionValues.M', order: 'ascending' });
        await h.s.loadResultPage(2, 50);
        assert.deepEqual(h.pages.at(-1), ['cached-query', 2, 50, 'M', 'ASC']);
        await h.s.save();
        assert.deepEqual(h.saves.at(-1), { queryId: 'cached-query', viewState: { pageSize: 50, sortMetricCode: 'M', sortDirection: 'ASC' } });
        await h.s.handleSortChange({ prop: 'expressionValues.M', order: 'descending' });
        assert.deepEqual(h.pages.at(-1), ['cached-query', 1, 50, 'M', 'DESC']);
        assert.equal(h.s.defaultSort.value.order, 'descending');
        await h.s.handleSortChange({ prop: 'expressionValues.M', order: null });
        assert.deepEqual(h.pages.at(-1), ['cached-query', 1, 50, '', '']);
        assert.equal(h.s.defaultSort.value.order, null);
        assert.equal(h.executions.length, 1);
    } finally { h.stop(); }
});

test('filtering: failed sorting restores the displayed sort and expired sorting never reruns the query', async () => {
    let error;
    const tableSorts = [];
    const h = harness('filtering', { page: async (...args) => {
        if (error) throw error;
        return h.response(args[1], args[2]);
    } });
    try {
        await h.s.run();
        await h.s.handleSortChange({ prop: 'expressionValues.M', order: 'ascending' });
        h.s.resultTable.value = { sort: (prop, order) => {
            tableSorts.push({ prop, order });
            // Element Plus emits this event when sort() restores the header arrow.
            assert.equal(h.s.handleSortChange({ prop, order }), undefined);
        } };
        error = new Error('network');
        await h.s.handleSortChange({ prop: 'expressionValues.M', order: 'descending' });
        assert.equal(h.s.defaultSort.value.order, 'ascending');
        assert.deepEqual(tableSorts, [{ prop: 'expressionValues.M', order: 'ascending' }]);
        await h.s.save();
        assert.equal(h.saves.at(-1).viewState.sortDirection, 'ASC');
        error = { code: 41001 };
        await h.s.handleSortChange({ prop: 'expressionValues.M', order: 'descending' });
        assert.equal(h.s.executed.value, true);
        assert.equal(h.executions.length, 1);
    } finally { h.stop(); }
});

test('filtering: rapid sort changes ignore stale responses while retaining the same query ID', async () => {
    const pending = [];
    const h = harness('filtering', { page: () => { const item = deferred(); pending.push(item); return item.promise; } });
    try {
        await h.s.run();
        const ascending = h.s.handleSortChange({ prop: 'expressionValues.M', order: 'ascending' });
        const descending = h.s.handleSortChange({ prop: 'expressionValues.M', order: 'descending' });
        pending[1].resolve({ ...h.response(), rows: [{ targetCode: 'descending' }] }); await descending;
        pending[0].resolve({ ...h.response(), rows: [{ targetCode: 'ascending' }] }); await ascending;
        assert.equal(h.s.result.value.rows[0].targetCode, 'descending');
        assert.equal(h.s.defaultSort.value.order, 'descending');
        await h.s.save();
        assert.equal(h.saves.at(-1).viewState.sortDirection, 'DESC');
        assert.equal(h.executions.length, 1);
    } finally { h.stop(); }
});

test('API adapters keep paging parameters outside the execution body and expose cache page endpoints', async () => {
    const calls = [];
    const http = { post: (...args) => calls.push(['POST', ...args]), get: (...args) => calls.push(['GET', ...args]) };
    const filtering = load('src/api/screeningApi.ts', { '/@/utils/http': { default: http } });
    const ranking = load('src/api/rankingApi.ts', { '/@/utils/http': { default: http } });
    filtering.queryScreeningResult({ conditionGroups: [] }, 1, 50);
    filtering.queryScreeningResultPage('query', 2, 50);
    filtering.queryScreeningResultPage('query', 1, 50, 'M', 'DESC');
    filtering.queryScreeningResultPage('query', 1, 50, '', '');
    ranking.queryRanking({ topN: 200 }, 1, 20);
    ranking.queryRankingPage('query', 3, 20);
    assert.deepEqual(plain(calls), [
        ['POST', '/api/v1/analytics/screening/query', { conditionGroups: [] }, { params: { pageNo: 1, pageSize: 50 } }],
        ['GET', '/api/v1/analytics/screening/queries/query/rows', { params: { pageNo: 2, pageSize: 50 } }],
        ['GET', '/api/v1/analytics/screening/queries/query/rows', { params: { pageNo: 1, pageSize: 50, sortMetricCode: 'M', sortDirection: 'DESC' } }],
        ['GET', '/api/v1/analytics/screening/queries/query/rows', { params: { pageNo: 1, pageSize: 50, sortMetricCode: '', sortDirection: '' } }],
        ['POST', '/api/v1/analytics/ranking/query', { topN: 200 }, { params: { pageNo: 1, pageSize: 20 } }],
        ['GET', '/api/v1/analytics/ranking/queries/query/rows', { params: { pageNo: 3, pageSize: 20 } }],
    ]);
});

module.exports = { load, harness, deferred, plain };
