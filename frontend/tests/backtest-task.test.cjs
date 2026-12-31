/** Production Vue state under late responses and uncertain saves; real service coverage is separate. */
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { randomUUID } = require('node:crypto');
const { test } = require('node:test');
const vm = require('node:vm');
const ts = require('typescript');
const vue = require('vue');
const { parse } = require('@vue/compiler-sfc');
const settle = () => new Promise(setImmediate);
const deferred = () => {
  let resolve;
  let reject;
  const promise = new Promise((yes, no) => {
    resolve = yes;
    reject = no;
  });
  return { promise, resolve, reject };
};
function harness(api = {}) {
  const exits = [];
  const route = vue.reactive({ query: {} });
  const navigations = [];
  const scope = vue.effectScope();
  const source = parse(
    readFileSync(`${__dirname}/../src/views/backtest/BacktestTaskPage.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  const module = { exports: {} };
  const mocks = {
    listBacktestTasks: async () => ({ records: [], total: 0 }),
    listStrategies: async () => ({ records: [], total: 0 }),
    listStrategyVersions: async () => ({ records: [], total: 0 }),
    ...api,
  };
  scope.run(() =>
    vm.runInNewContext(
      ts.transpileModule(
        source +
          '\nmodule.exports={form,create,openCreate,createVisible,savedMessage,pageNo,tasks,closeDetail,loadDetail,check,selectedVersion,detail,currentObservation,error,busy,request,selectVersion,selectStrategy,loadVersions,versions,versionPage,versionsLoading};',
        {
          compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
        },
      ).outputText,
      {
        module,
        exports: module.exports,
        crypto: { randomUUID },
        Error,
        require(name) {
          if (name === './backtestDisplay')
            return require('./investment-display-loader.cjs')('../views/backtest/backtestDisplay');
          if (name.includes('investmentDisplay'))
            return require('./investment-display-loader.cjs')();
          if (name === 'vue')
            return { ...vue, onMounted: () => {}, onBeforeUnmount: (fn) => exits.push(fn) };
          if (name === 'vue-router')
            return {
              useRoute: () => route,
              useRouter: () => ({
                replace: async (value) => {
                  navigations.push(value);
                  route.query = value.query;
                },
              }),
            };
          return mocks;
        },
      },
    ),
  );
  return {
    ...module.exports,
    route,
    navigations,
    close() {
      exits.forEach((fn) => fn());
      scope.stop();
    },
  };
}

test('uncertain save retains exact amount/key, duplicate submit is suppressed, edit creates a new identity', async () => {
  const pending = deferred();
  const sent = [];
  const h = harness({
    createBacktestTask: (request) => {
      sent.push(request);
      return pending.promise;
    },
  });
  h.form.strategyId = 's-one';
  h.form.version = '1.0.0';
  h.form.initialCapital = '9007199254740993.01';
  const before = h.request().requestKey;
  const saving = h.create();
  await h.create();
  assert.equal(sent.length, 1);
  assert.equal(sent[0].initialCapital, '9007199254740993.01');
  pending.reject(Error('transport uncertain'));
  await saving;
  assert.equal(h.request().requestKey, before);
  h.form.initialCapital = '1.01';
  assert.notEqual(h.request().requestKey, before);
  h.close();
});

test('late detail and current observation never cross the selected task identity', async () => {
  const old = deferred();
  const check = deferred();
  const h = harness({
    getBacktestTask: (id) => (id === 'one' ? old.promise : Promise.resolve({ id })),
    checkBacktestTask: () => check.promise,
  });
  const first = h.loadDetail('one');
  await h.loadDetail('two');
  const observation = h.check();
  await h.loadDetail('three');
  old.resolve({ id: 'one' });
  check.resolve({ dependenciesAvailable: true });
  await Promise.all([first, observation]);
  assert.equal(h.detail.value.id, 'three');
  assert.equal(h.currentObservation.value, null);
  h.close();
});

test('late save cannot change a task selected during the write, and unmount discards late detail', async () => {
  const pending = deferred();
  const read = deferred();
  const h = harness({
    createBacktestTask: () => pending.promise,
    getBacktestTask: (id) => (id === 'late' ? read.promise : Promise.resolve({ id })),
  });
  const saving = h.create();
  await h.loadDetail('other');
  pending.resolve({ id: 'saved', plan: {}, observation: {} });
  await saving;
  assert.equal(h.navigations.length, 0);
  const late = h.loadDetail('late');
  h.close();
  read.resolve({ id: 'late' });
  await late;
  assert.equal(h.detail.value, null);
});

test('late fixed-version pages cannot replace another strategy selection', async () => {
  const old = deferred();
  const h = harness({
    listStrategyVersions: (id) =>
      id === 'one' ? old.promise : Promise.resolve({ records: [{ id: 'v-two' }], total: 1 }),
  });
  h.form.strategyId = 'one';
  const first = h.loadVersions(1);
  h.form.strategyId = 'two';
  await h.loadVersions(1);
  old.resolve({ records: [{ id: 'v-one' }], total: 1 });
  await first;
  await settle();
  assert.equal(h.versions.value[0].id, 'v-two');
  h.close();
});

test('paging versions during a selected-version read retains the fixed selection for saving', async () => {
  const pending = deferred();
  const fixed = { id: 'v-one', version: '1.0.0', snapshot: { original: true } };
  const h = harness({
    getStrategyVersion: () => pending.promise,
    listStrategyVersions: async (_id, page) => ({
      records: [page === 1 ? fixed : { id: 'v-two', version: '2.0.0' }],
      total: 40,
    }),
  });
  try {
    h.form.strategyId = 's-one';
    h.form.version = '1.0.0';
    const selecting = h.selectVersion();
    await h.loadVersions(2);
    pending.resolve(fixed);
    await selecting;
    await h.loadVersions(1);
    assert.equal(h.form.version, '1.0.0');
    assert.equal(h.versions.value[0].id, fixed.id);
    assert.deepEqual(h.selectedVersion.value, fixed);
    assert.equal(h.versionsLoading.value, false);
  } finally {
    h.close();
  }
});

test('a late version detail cannot cross a version or strategy change', async () => {
  const lateDetails = [deferred(), deferred()];
  let detailRequest = 0;
  const h = harness({
    getStrategyVersion: (_id, version) =>
      version === '1.0.0'
        ? lateDetails[detailRequest++].promise
        : Promise.resolve({ version, snapshot: {} }),
    listStrategyVersions: async (id) => ({ records: [{ id, version: '2.0.0' }], total: 1 }),
  });
  try {
    h.form.strategyId = 's-one';
    h.form.version = '1.0.0';
    const oldSelection = h.selectVersion();
    h.form.version = '2.0.0';
    await h.selectVersion();
    lateDetails[0].resolve({ version: '1.0.0', snapshot: { old: true } });
    await oldSelection;
    assert.equal(h.selectedVersion.value.version, '2.0.0');

    h.form.version = '1.0.0';
    const oldStrategy = h.selectVersion();
    h.form.strategyId = 's-two';
    await h.selectStrategy();
    lateDetails[1].resolve({ version: '1.0.0', snapshot: { old: true } });
    await oldStrategy;
    assert.equal(h.selectedVersion.value, null);
  } finally {
    h.close();
  }
});

test('an obsolete page cannot finish the current page loading or replace its records', async () => {
  const pages = [deferred(), deferred()];
  const h = harness({ listStrategyVersions: (_id, page) => pages[page - 1].promise });
  try {
    h.form.strategyId = 'one';
    const first = h.loadVersions(1);
    const second = h.loadVersions(2);
    pages[0].resolve({ records: [{ id: 'old' }], total: 40 });
    await first;
    assert.equal(h.versionsLoading.value, true);
    assert.equal(h.versions.value.length, 0);
    pages[1].resolve({ records: [{ id: 'current' }], total: 40 });
    await second;
    assert.equal(h.versionsLoading.value, false);
    assert.equal(h.versionPage.value, 2);
    assert.equal(h.versions.value[0].id, 'current');
  } finally {
    h.close();
  }
});

test('old page failure cannot clear the new strategy loading or surface a stale error', async () => {
  const old = deferred();
  const current = deferred();
  const h = harness({ listStrategyVersions: (id) => (id === 'old' ? old : current).promise });
  try {
    h.form.strategyId = 'old';
    const first = h.loadVersions(2);
    h.form.strategyId = 'new';
    const second = h.selectStrategy();
    old.reject(Error('obsolete page failed'));
    await first;
    assert.equal(h.versionsLoading.value, true);
    assert.equal(h.error.value, '');
    current.resolve({ records: [{ id: 'new' }], total: 1 });
    await second;
    assert.equal(h.versionsLoading.value, false);
    assert.equal(h.versions.value[0].id, 'new');
  } finally {
    h.close();
  }
});

test('unmount rejects both late fixed-version details and version pages', async () => {
  const detail = deferred();
  const page = deferred();
  const h = harness({
    getStrategyVersion: () => detail.promise,
    listStrategyVersions: () => page.promise,
  });
  h.form.strategyId = 'one';
  h.form.version = '1.0.0';
  const selecting = h.selectVersion();
  const paging = h.loadVersions(2);
  h.close();
  detail.resolve({ version: '1.0.0', snapshot: { obsolete: true } });
  page.resolve({ records: [{ id: 'obsolete' }], total: 21 });
  await Promise.all([selecting, paging]);
  assert.equal(h.selectedVersion.value, null);
  assert.equal(h.versions.value.length, 0);
  assert.equal(h.versionPage.value, 1);
  assert.equal(h.error.value, '');
});

test('creating a different task clears the original attempt from the URL', async () => {
  const h = harness({
    createBacktestTask: async () => ({ id: 'new-task' }),
    getBacktestTask: async (id) => ({ id }),
  });
  try {
    h.route.query = { taskId: 'old-task', attemptId: 'old-attempt' };
    await settle();
    await h.create();
    assert.equal(h.route.query.taskId, 'new-task');
    assert.equal(h.route.query.attemptId, undefined);
  } finally {
    h.close();
  }
});

test('save uses one create request, preserves backend errors and draft, then opens the saved task', async () => {
  let calls = 0;
  let previews = 0;
  const h = harness({
    validateBacktestTask: async () => {
      previews++;
    },
    createBacktestTask: async (request) => {
      calls++;
      if (calls === 1) throw { code: 40001, message: '初始资金须大于0' };
      return { id: 'saved', request, status: 'CONFIGURED' };
    },
    getBacktestTask: async (id) => ({ id, status: 'CONFIGURED' }),
    listBacktestTasks: async () => ({ records: [{ id: 'saved', status: 'CONFIGURED' }], total: 1 }),
  });
  try {
    h.openCreate();
    h.form.initialCapital = '0';
    const key = h.request().requestKey;
    await h.create();
    assert.equal(h.createVisible.value, true);
    assert.equal(h.error.value, '初始资金须大于0');
    assert.equal(h.form.initialCapital, '0');
    assert.equal(h.request().requestKey, key);
    assert.equal(h.navigations.length, 0);
    h.form.initialCapital = '1000.00';
    h.pageNo.value = 3;
    await h.create();
    await settle();
    assert.equal(previews, 0);
    assert.equal(calls, 2);
    assert.equal(h.createVisible.value, false);
    assert.equal(h.pageNo.value, 1);
    assert.equal(h.tasks.value[0].id, 'saved');
    assert.equal(h.route.query.taskId, 'saved');
    assert.equal(h.detail.value.id, 'saved');
    await h.closeDetail(false);
    assert.equal(h.route.query.taskId, undefined);
  } finally {
    h.close();
  }
});
