/** Production component lifecycle; doubles only control response ordering. */
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { test } = require('node:test');
const vm = require('node:vm');
const ts = require('typescript');
const vue = require('vue');
const { parse } = require('@vue/compiler-sfc');
const settle = () => new Promise(setImmediate);
function deferred() {
  let resolve, reject;
  const promise = new Promise((yes, no) => {
    resolve = yes;
    reject = no;
  });
  return { promise, resolve, reject };
}
const result = (id) => ({
  id,
  status: 'SUCCEEDED',
  result: { points: [], metrics: {}, benchmark: { status: 'NOT_CONFIGURED' } },
});
const page = (id) => ({ records: [{ id }], total: 1 });
function harness(api = {}) {
  const exits = [];
  const scope = vue.effectScope();
  const props = vue.reactive({ taskId: 'task', attemptId: 'old' });
  const module = { exports: {} };
  const mocks = {
    getBacktestAnalysis: async () => ({ status: 'NOT_FORMED' }),
    listBacktestAnalysisFacts: async () => page('row'),
    ...api,
  };
  const source = parse(
    readFileSync(`${__dirname}/../src/views/backtest/BacktestAnalysisPanel.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  scope.run(() =>
    vm.runInNewContext(
      ts.transpileModule(
        source +
          '\nmodule.exports={analysis,rows,total,page,draft,committed,loading,writing,error,factsLoading,factsError,reload,form,filter,loadFacts};',
        { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 } },
      ).outputText,
      {
        module,
        exports: module.exports,
        Error,
        defineProps: () => props,
        window: { addEventListener() {}, removeEventListener() {} },
        require(name) {
          if (name === './backtestDisplay')
            return require('./investment-display-loader.cjs')('../views/backtest/backtestDisplay');
          if (name.includes('investmentDisplay'))
            return require('./investment-display-loader.cjs')();
          return name === 'vue'
            ? { ...vue, onBeforeUnmount: (fn) => exits.push(fn) }
            : name === 'echarts'
            ? {}
            : mocks;
        },
      },
    ),
  );
  return {
    ...module.exports,
    props,
    close() {
      exits.forEach((fn) => fn());
      scope.stop();
    },
  };
}

test('opening only reads; explicit formation saves exact decimal strings', async () => {
  let forms = 0;
  const original = result('A');
  original.result.metrics = {
    intervalReturn: { status: 'AVAILABLE', value: '0.123456789012345678', reason: null },
  };
  const h = harness({
    formBacktestAnalysis: async () => {
      forms++;
      return original;
    },
  });
  try {
    await settle();
    assert.equal(forms, 0);
    await h.form();
    assert.equal(h.analysis.value.result.metrics.intervalReturn.value, '0.123456789012345678');
    assert.equal(forms, 1);
  } finally {
    h.close();
  }
});

test('attempt change fences late success, error and write finalization', async () => {
  const old = deferred();
  const h = harness({
    formBacktestAnalysis: () => old.promise,
    getBacktestAnalysis: async (_task, attempt) =>
      attempt === 'new' ? result('B') : { status: 'NOT_FORMED' },
  });
  try {
    await settle();
    const write = h.form();
    h.props.attemptId = 'new';
    await settle();
    assert.equal(h.analysis.value.id, 'B');
    old.reject(Error('old failed'));
    await write;
    assert.equal(h.analysis.value.id, 'B');
    assert.equal(h.error.value, '');
    assert.equal(h.writing.value, false);
  } finally {
    h.close();
  }
});

test('late task read cannot overwrite current original or reset its loading', async () => {
  const old = deferred();
  const h = harness({
    getBacktestAnalysis: (task) => (task === 'task' ? old.promise : Promise.resolve(result('new'))),
  });
  try {
    h.props.taskId = 'new-task';
    await settle();
    old.resolve(result('old'));
    await settle();
    assert.equal(h.analysis.value.id, 'new');
    assert.equal(h.loading.value, false);
  } finally {
    h.close();
  }
});

test('committed filters, page changes and stale failures stay with their own request', async () => {
  const one = deferred();
  let calls = 0;
  const sent = [];
  const h = harness({
    getBacktestAnalysis: async () => result('A'),
    listBacktestAnalysisFacts: (_t, _a, _id, filter) => {
      sent.push({ ...filter });
      return ++calls === 2 ? one.promise : Promise.resolve(page(`row-${calls}`));
    },
  });
  try {
    await settle();
    h.draft.kind = 'positions';
    h.draft.assetCode = '000001.SZ';
    h.filter();
    await settle();
    h.draft.assetCode = '000002.SZ';
    assert.equal(h.committed.value.assetCode, '000001.SZ');
    h.page.value = 2;
    await h.loadFacts();
    one.reject(Error('old page failure'));
    await settle();
    assert.equal(h.rows.value[0].id, 'row-3');
    assert.equal(h.factsError.value, '');
    assert.equal(sent[2].assetCode, '000001.SZ');
    assert.equal(sent[2].pageNo, 2);
  } finally {
    h.close();
  }
});

test('unmount fences pending analysis and fact responses', async () => {
  const old = deferred();
  const h = harness({ getBacktestAnalysis: () => old.promise });
  h.close();
  old.resolve(result('late'));
  await settle();
  assert.equal(h.analysis.value, null);
});
