/** Actual Vue setup race/failure/control behavior; these do not replace the real SQL/Gateway/Chrome test. */
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const vm = require('node:vm');
const { test } = require('node:test');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const vue = require('vue');
const settle = () => new Promise(setImmediate);
/** Independently resolvable network response. */
function deferred() {
  let resolve, reject;
  const promise = new Promise((yes, no) => {
    resolve = yes;
    reject = no;
  });
  return { promise, resolve, reject };
}
/** Executes production setup with only transport/router/dialog boundaries substituted. */
function harness(api = {}, confirm = async () => {}) {
  const route = vue.reactive({ query: {}, fullPath: '/' });
  const scope = vue.effectScope();
  const exits = [];
  const source = parse(
    readFileSync(`${__dirname}/../src/views/strategy/StrategyRuntimePage.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  const script = ts.transpileModule(
    source +
      '\nmodule.exports={rows,selected,feedback,loading,detailLoading,feedbackLoading,working,listError,detailError,feedbackError,loadList,loadDetail,loadFeedback,open,control,filters,weights,configuration,environmentResults,environmentOriginal,projection,resultsLoading,originalLoading,projectionLoading,environmentError,resultsError,projectionError,loadResults,loadEnvironmentOriginal,loadProjection,intervalAnalyses,analysesPage,analysesLoading,analysesError,analysesScope,analysisDates,loadAnalyses,searchAnalyses,analysisPage};',
    {
      compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
    },
  ).outputText;
  const module = { exports: {} };
  scope.run(() =>
    vm.runInNewContext(script, {
      module,
      exports: module.exports,
      Error,
      console,
      require(name) {
        if (name.includes('investmentDisplay')) return require('./investment-display-loader.cjs')();
        if (name === 'vue') return { ...vue, onBeforeUnmount: (exit) => exits.push(exit) };
        if (name === 'vue-router')
          return {
            useRoute: () => route,
            useRouter: () => ({
              push: async ({ query }) => {
                route.fullPath = '?' + JSON.stringify(query);
                route.query = query;
                await vue.nextTick();
              },
            }),
          };
        if (name === 'element-plus') return { ElMessageBox: { confirm } };
        if (name.includes('runtimeApi'))
          return {
            listRuntime: async () => ({ records: [], total: 0 }),
            getRuntimeOverview: async () => ({}),
            getRuntimeFeedback: async () => ({ status: 'NOT_CONNECTED', records: [] }),
            getRuntimeResults: async () => ({ records: [], total: 0 }),
            getRuntimeAnalyses: async () => ({ records: [], total: 0 }),
            ...api,
          };
        throw Error(name);
      },
    }),
  );
  return {
    ...module.exports,
    route,
    close() {
      exits.forEach((exit) => exit());
      scope.stop();
    },
  };
}
/** Typed original shape with Decimal text that cannot safely be represented as Number. */
function original(id, decisionId = id) {
  return {
    record: { id, decisionId },
    instance: { id: 'instance-' + id, revision: 3, status: 'RUNNING' },
    productControlsSupported: true,
    result: {
      configuration: {
        weights: { '000001.SZ': '0.123456789123456789', '000002.SZ': '0' },
        exposure: '0.123456789123456789',
        cashWeight: '0.876543210876543211',
        allCash: false,
      },
    },
  };
}

test('late detail and feedback cannot cross original identity or finish a newer load', async () => {
  const first = deferred(),
    second = deferred(),
    feedback = deferred();
  const h = harness({
    getRuntime: (_kind, id) => (id === 'one' ? first.promise : second.promise),
    getRuntimeFeedback: (id) =>
      id === 'one'
        ? feedback.promise
        : Promise.resolve({ status: 'AWAITING_FEEDBACK', records: [] }),
  });
  await settle();
  const a = h.loadDetail('decisions', 'one');
  first.resolve(original('one'));
  await a;
  assert.equal(h.feedbackLoading.value, true);
  const b = h.loadDetail('decisions', 'two');
  feedback.resolve({ status: 'AVAILABLE', records: [{ feedbackId: 'foreign-one' }] });
  await settle();
  assert.equal(h.detailLoading.value, true);
  assert.equal(h.feedback.value, undefined);
  second.resolve(original('two'));
  await b;
  await settle();
  assert.equal(h.selected.value.record.id, 'two');
  assert.equal(h.feedback.value.status, 'AWAITING_FEEDBACK');
  assert.equal(h.weights.value[0].weight, '0.123456789123456789');
  assert.equal(h.weights.value[1].weight, '0');
  h.close();
});

test('failed read and feedback are explicit while successful originals remain readable', async () => {
  let failed = false;
  const h = harness({
    getRuntime: async () => {
      if (failed) throw Error('offline');
      return original('one');
    },
    getRuntimeFeedback: async () => {
      throw Error('owner unavailable');
    },
  });
  await settle();
  await h.loadDetail('decisions', 'one');
  await settle();
  assert.equal(h.selected.value.record.id, 'one');
  assert.match(h.feedbackError.value, /暂不可用/);
  failed = true;
  await h.loadDetail('decisions', 'one');
  assert.equal(h.selected.value.record.id, 'one');
  assert.match(h.detailError.value, /保留上次原记录/);
  await h.loadDetail('runs', 'other');
  assert.equal(h.selected.value, undefined);
  h.close();
});

test('late list response and failure cannot replace a newer submitted page', async () => {
  const pending = deferred();
  let call = 0;
  const h = harness({
    listRuntime: async () => {
      call++;
      if (call === 1) return pending.promise;
      if (call === 3) throw Error('query unavailable');
      return { records: [{ id: 'new-page' }], total: 1 };
    },
  });
  await settle();
  await h.loadList();
  pending.resolve({ records: [{ id: 'old-page' }], total: 1 });
  await settle();
  assert.equal(h.rows.value[0].id, 'new-page');
  await h.loadList();
  assert.equal(h.rows.value[0].id, 'new-page');
  assert.match(h.listError.value, /保留上次成功列表/);
  h.close();
});

test('navigation invalidates a stale control confirmation and unmount invalidates pending original reads', async () => {
  const confirmation = deferred(),
    late = deferred();
  let controls = 0;
  const h = harness(
    {
      getRuntime: async (_kind, id) => (id === 'one' ? original('one') : late.promise),
      controlRuntime: async () => {
        controls++;
      },
    },
    () => confirmation.promise,
  );
  await settle();
  await h.loadDetail('instances', 'one');
  const control = h.control('status');
  h.route.query = { kind: 'instances', id: 'two' };
  await settle();
  confirmation.resolve();
  await control;
  assert.equal(controls, 0);
  assert.equal(h.working.value, false);
  h.close();
  late.resolve(original('two'));
  await settle();
  assert.equal(h.selected.value, undefined);
});

// Three environment reads own separate tokens; neither a late original nor failed projection may hide S evidence.
test('environment originals and saved projections reject late cross-attempt responses and isolate errors', async () => {
  const lateOriginal = deferred(),
    lateProjection = deferred(),
    lateResults = deferred();
  const h = harness({
    getRuntime: async (_kind, id) => original(id),
    getRuntimeOriginal: async (id) =>
      id === 'one' ? lateOriginal.promise : { referenceId: 'two-result', data: { zero: '0' } },
    getRuntimeProjection: async (id) =>
      id === 'one'
        ? lateProjection.promise
        : { data: { asOf: '2026-12-24' }, comparison: { status: 'UNKNOWN' } },
    getRuntimeResults: async (id) =>
      id === 'one'
        ? lateResults.promise
        : { records: [{ kind: 'PERFORMANCE', id: 'two-return' }], total: 1 },
  });
  await settle();
  await h.loadDetail('decisions', 'one');
  const a = h.loadEnvironmentOriginal('one', { kind: 'RESULT', id: 'one-result' });
  const b = h.loadProjection('one');
  await h.loadDetail('decisions', 'two');
  const c = h.loadEnvironmentOriginal('two', { kind: 'RESULT', id: 'two-result' });
  await c;
  lateOriginal.resolve({ referenceId: 'one-result' });
  lateProjection.resolve({ data: { asOf: 'foreign-date' } });
  lateResults.resolve({ records: [{ id: 'foreign-return' }], total: 1 });
  await Promise.all([a, b]);
  await settle();
  assert.equal(h.environmentOriginal.value.referenceId, 'two-result');
  assert.equal(h.environmentOriginal.value.data.zero, '0');
  assert.equal(h.projection.value, undefined);
  assert.equal(h.environmentResults.value[0].id, 'two-return');
  h.close();
});
test('failed environment result discovery and original reads keep the selected S evidence visible', async () => {
  const h = harness({
    getRuntime: async () => original('one'),
    getRuntimeResults: async () => {
      throw Error('B source unavailable');
    },
    getRuntimeOriginal: async () => {
      throw Error('original not owned');
    },
    getRuntimeProjection: async () => {
      throw Error('valuation unavailable');
    },
  });
  await settle();
  await h.loadDetail('decisions', 'one');
  await settle();
  await h.loadEnvironmentOriginal('one', { kind: 'PERFORMANCE', id: 'missing' });
  await h.loadProjection('one');
  assert.equal(h.selected.value.record.id, 'one');
  assert.match(h.resultsError.value, /失败/);
  assert.match(h.environmentError.value, /失败/);
  assert.match(h.projectionError.value, /失败/);
  assert.equal(h.environmentOriginal.value, undefined);
  assert.equal(h.projection.value, undefined);
  h.close();
});

/** Saved interval queries use committed dates, keep failures visible and reject stale cross-attempt responses. */
test('interval analysis page keeps exact submitted dates, identity and failure scope', async () => {
  const old = deferred();
  let failed = false;
  const calls = [];
  const h = harness({
    getRuntime: async (_kind, id) => original(id),
    getRuntimeAnalyses: async (id, params) => {
      calls.push({ id, ...params });
      if (id === 'old') return old.promise;
      if (failed) throw Error('analysis offline');
      return {
        total: 1,
        records: [
          {
            kind: 'ACCOUNT_ANALYSIS',
            id: 'saved-' + id,
            fromDate: params.fromDate,
            toDate: params.toDate,
          },
        ],
      };
    },
  });
  await settle();
  const slow = h.loadAnalyses('old');
  await h.open('decisions', 'new');
  await settle();
  old.resolve({ total: 1, records: [{ id: 'wrong-attempt' }] });
  await slow;
  assert.equal(h.intervalAnalyses.value[0].id, 'saved-new');
  h.analysisDates.fromDate = '2026-12-23';
  h.analysisDates.toDate = '2026-12-24';
  await h.searchAnalyses();
  await settle();
  assert.equal(calls.at(-1).fromDate, '2026-12-23');
  assert.equal(calls.at(-1).toDate, '2026-12-24');
  h.analysisDates.fromDate = 'unsaved';
  await h.analysisPage(2);
  await settle();
  assert.equal(calls.at(-1).pageNo, 2);
  assert.equal(calls.at(-1).fromDate, '2026-12-23');
  failed = true;
  await h.analysisPage(3);
  await settle();
  assert.equal(h.intervalAnalyses.value[0].id, 'saved-new');
  assert.match(h.analysesError.value, /保留所示范围/);
  assert.match(h.analysesScope.value, /2026-12-23/);
  assert.match(h.analysesScope.value, /第 2 页/);
  assert.equal(h.analysisDates.fromDate, 'unsaved');
  const late = deferred();
  const unmounted = harness({ getRuntimeAnalyses: () => late.promise });
  const request = unmounted.loadAnalyses('gone');
  unmounted.close();
  late.resolve({ total: 1, records: [{ id: 'gone' }] });
  await request;
  assert.deepEqual([...unmounted.intervalAnalyses.value], []);
  h.close();
});
