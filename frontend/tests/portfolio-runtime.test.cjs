/** Production Vue setup with controlled transport completion; real Gateway coverage stays separate. */
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const vm = require('node:vm');
const { test } = require('node:test');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const vue = require('vue');

/** Execute P-05's actual setup with controlled completion of independent reads. */
function structureHarness(getPortfolioStructure) {
  const props = vue.reactive({ portfolioId: 'P1', latestDate: '2026-12-18' });
  const scope = vue.effectScope();
  const exits = [];
  const source = parse(
    readFileSync(`${__dirname}/../src/views/portfolio/PortfolioStructure.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  const script = ts.transpileModule(source + '\nmodule.exports={form,result,loading,error,load};', {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
  }).outputText;
  const module = { exports: {} };
  scope.run(() =>
    vm.runInNewContext(script, {
      module,
      exports: module.exports,
      Intl,
      Date,
      Error,
      defineProps: () => props,
      require(name) {
        if (name.includes('investmentDisplay')) return require('./investment-display-loader.cjs')();
        if (name === 'vue') return { ...vue, onBeforeUnmount: (exit) => exits.push(exit) };
        if (name.includes('portfolioApi')) return { getPortfolioStructure };
        if (name.includes('portfolioValuation')) return { valuationPercent: (value) => value };
        throw Error(name);
      },
    }),
  );
  return {
    ...module.exports,
    props,
    close() {
      exits.forEach((exit) => exit());
      scope.stop();
    },
  };
}

test('P-05 commits query copies, rejects stale dates/identities, and preserves successful context on failure', async () => {
  const pending = [];
  const h = structureHarness((id, request) => {
    const value = deferred();
    pending.push({ id, request, ...value });
    return value.promise;
  });
  try {
    const first = h.load();
    h.form.asOfDate = '2026-12-22';
    const second = h.load();
    assert.equal(pending[0].request.asOfDate, '2026-12-18');
    pending[0].resolve({ asOfDate: '2026-12-18' });
    await first;
    assert.equal(h.result.value, null);
    assert.equal(h.loading.value, true);
    pending[1].resolve({ asOfDate: '2026-12-22' });
    await second;
    assert.equal(h.result.value.asOfDate, '2026-12-22');
    h.form.asOfDate = '2026-12-23';
    assert.equal(h.result.value.asOfDate, '2026-12-22');
    const third = h.load();
    h.props.portfolioId = 'P2';
    await vue.nextTick();
    const fourth = h.load();
    pending[2].resolve({ asOfDate: '2026-12-23', portfolioId: 'P1' });
    await third;
    assert.equal(h.result.value, null);
    assert.equal(h.loading.value, true);
    pending[3].resolve({ asOfDate: '2026-12-23', portfolioId: 'P2' });
    await fourth;
    assert.equal(h.result.value.portfolioId, 'P2');
  } finally {
    h.close();
  }
});

test('P-05 failed requery retains labelled original result and unmount invalidates a late completion', async () => {
  const late = deferred();
  let calls = 0;
  const h = structureHarness(async () => {
    calls++;
    if (calls === 1) return { asOfDate: '2026-12-18' };
    if (calls === 2) throw { code: 50303, message: 'calendar unavailable' };
    return late.promise;
  });
  await h.load();
  h.form.asOfDate = '2026-12-22';
  await h.load();
  assert.equal(h.result.value.asOfDate, '2026-12-18');
  assert.match(h.error.value, /保留上次成功结果/);
  assert.match(h.error.value, /calendar unavailable/);
  const last = h.load();
  h.close();
  late.resolve({ asOfDate: '2026-12-22' });
  await last;
  assert.equal(h.result.value.asOfDate, '2026-12-18');
});

/** Delays an actual operation boundary independently from a later page operation. */
function deferred() {
  let resolve;
  const promise = new Promise((yes) => {
    resolve = yes;
  });
  return { promise, resolve };
}

/** Run the actual component watcher/mutation logic with two changing P identities. */
function harness(triggerRuntime) {
  const props = vue.reactive({ portfolioId: 'P1', archived: false, events: ['DECISION'] });
  const scope = vue.effectScope();
  const exits = [];
  const changes = [];
  const source = parse(
    readFileSync(`${__dirname}/../src/views/portfolio/PortfolioStrategyRuntime.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  const script = ts.transpileModule(
    source + '\nmodule.exports={instance,history,busy,accepted,trigger};',
    {
      compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
    },
  ).outputText;
  const module = { exports: {} };
  scope.run(() =>
    vm.runInNewContext(script, {
      module,
      exports: module.exports,
      console,
      Error,
      defineProps: () => props,
      defineEmits: () => (event) => changes.push(event),
      require(name) {
        if (name.includes('investmentDisplay')) return require('./investment-display-loader.cjs')();
        if (name === 'vue') return { ...vue, onBeforeUnmount: (exit) => exits.push(exit) };
        if (name === 'vue-router') return { useRouter: () => ({ push: async () => {} }) };
        if (name.includes('strategyRuntimeApi'))
          return {
            getPortfolioRuntime: async (id) => ({ id: 'I-' + id, revision: 1, status: 'RUNNING' }),
            getPortfolioAdoptions: async () => ({ records: [], total: 0 }),
          };
        if (name.includes('runtimeApi')) return { triggerRuntime };
        throw Error(name);
      },
    }),
  );
  return {
    ...module.exports,
    props,
    changes,
    close() {
      exits.forEach((exit) => exit());
      scope.stop();
    },
  };
}

test('late event receipt cannot cross P identity or release a newer pending mutation', async () => {
  const first = deferred();
  const second = deferred();
  const calls = [];
  const h = harness((id) => {
    calls.push(id);
    return id === 'I-P1' ? first.promise : second.promise;
  });
  try {
    await new Promise(setImmediate);
    const old = h.trigger('DECISION');
    assert.equal(h.busy.value, true);
    h.props.portfolioId = 'P2';
    await vue.nextTick();
    await new Promise(setImmediate);
    const current = h.trigger('DECISION');
    first.resolve({ id: 'event-P1' });
    await old;
    assert.equal(h.accepted.value, '');
    assert.equal(h.busy.value, true);
    assert.equal(h.instance.value.id, 'I-P2');
    assert.deepEqual(h.changes, []);
    second.resolve({ id: 'event-P2' });
    await current;
    assert.match(h.accepted.value, /事件已受理/);
    assert.equal(h.busy.value, false);
    assert.deepEqual(calls, ['I-P1', 'I-P2']);
    assert.deepEqual(h.changes, ['changed']);
  } finally {
    h.close();
  }
});

/** Exercises the production account projection with independently completed HTTP reads. */
function accountProjectionHarness(overrides = {}) {
  const props = vue.reactive({ portfolioId: 'ACCOUNT:H1', accountId: 'H1' });
  const scope = vue.effectScope();
  const exits = [];
  const changes = [];
  const source = parse(
    readFileSync(`${__dirname}/../src/views/portfolio/AccountPortfolio.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  const script = ts.transpileModule(
    source +
      '\nmodule.exports={detail,history,original,loading,originalLoading,error,loadSource,openSnapshot,refreshAll};',
    {
      compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
    },
  ).outputText;
  const module = { exports: {} };
  scope.run(() =>
    vm.runInNewContext(script, {
      module,
      exports: module.exports,
      console,
      Error,
      defineProps: () => props,
      defineEmits: () => (event) => changes.push(event),
      require(name) {
        if (name.includes('investmentDisplay')) return require('./investment-display-loader.cjs')();
        if (name === 'vue') return { ...vue, onBeforeUnmount: (exit) => exits.push(exit) };
        if (name === 'vue-router')
          return { useRoute: () => ({ query: {} }), useRouter: () => ({ push: async () => {} }) };
        if (name.includes('portfolioApi'))
          return { getAccountPortfolio: async (id) => ({ id }), ...overrides };
        if (name.includes('accountApi'))
          return {
            getAccountSnapshots: async (id) => ({ records: [{ id: 'snapshot-' + id }], total: 1 }),
            getAccountSnapshot: async (id, snapshotId) => ({ id: snapshotId, accountId: id }),
            ...overrides,
          };
        if (name.includes('portfolioValuation')) return { valuationPercent: (value) => value };
        throw Error(name);
      },
    }),
  );
  return {
    ...module.exports,
    props,
    changes,
    close() {
      exits.forEach((exit) => exit());
      scope.stop();
    },
  };
}

test('account projection isolates late current assets across account identities', async () => {
  const old = deferred(),
    current = deferred();
  const h = accountProjectionHarness({
    getAccountPortfolio: (id) => (id === 'ACCOUNT:H1' ? old.promise : current.promise),
  });
  try {
    h.props.portfolioId = 'ACCOUNT:H2';
    h.props.accountId = 'H2';
    await vue.nextTick();
    old.resolve({ id: 'old-H1' });
    await new Promise(setImmediate);
    assert.equal(h.detail.value, null);
    assert.equal(h.loading.value, true);
    current.resolve({ id: 'current-H2' });
    await new Promise(setImmediate);
    assert.equal(h.detail.value.id, 'current-H2');
    assert.equal(h.loading.value, false);
    h.refreshAll();
    await new Promise(setImmediate);
    assert.deepEqual(h.changes, ['changed']);
  } finally {
    h.close();
  }
});

test('H original requests isolate identity and selection while current projection fails', async () => {
  const first = deferred(),
    second = deferred();
  const h = accountProjectionHarness({
    getAccountPortfolio: async () => {
      throw Error('source unavailable');
    },
    getAccountSnapshot: (_account, id) => (id === 'one' ? first.promise : second.promise),
  });
  try {
    await new Promise(setImmediate);
    assert.equal(h.error.value, 'source unavailable');
    assert.equal(h.history.value[0].id, 'snapshot-H1');
    const one = h.openSnapshot('one');
    const two = h.openSnapshot('two');
    first.resolve({ id: 'one' });
    await one;
    assert.equal(h.original.value, null);
    assert.equal(h.originalLoading.value, true);
    second.resolve({ id: 'two' });
    await two;
    assert.equal(h.original.value.id, 'two');
    const pending = h.openSnapshot('one');
    h.props.portfolioId = 'ACCOUNT:H2';
    h.props.accountId = 'H2';
    await vue.nextTick();
    await pending;
    assert.equal(h.original.value, null);
  } finally {
    h.close();
  }
});

/** Run P-06's production setup; transport controls prove stale-response protection. */
function performanceHarness(api) {
  const props = vue.reactive({ portfolioId: 'P1', latestDate: '2026-12-18' });
  const scope = vue.effectScope();
  const exits = [];
  const source = parse(
    readFileSync(`${__dirname}/../src/views/portfolio/PortfolioPerformance.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  const script = ts.transpileModule(
    source + '\nmodule.exports={form,result,reportId,loading,error,load,openReport};',
    {
      compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
    },
  ).outputText;
  const module = { exports: {} };
  scope.run(() =>
    vm.runInNewContext(script, {
      module,
      exports: module.exports,
      Intl,
      Date,
      Error,
      crypto: require('node:crypto'),
      defineProps: () => props,
      require(name) {
        if (name.includes('investmentDisplay')) return require('./investment-display-loader.cjs')();
        if (name === 'vue') return { ...vue, onBeforeUnmount: (exit) => exits.push(exit) };
        if (name.includes('portfolioApi'))
          return {
            getPortfolioPerformanceHistory: async () => ({ records: [], total: 0 }),
            ...api,
          };
        if (name.includes('portfolioValuation')) return { valuationPercent: (value) => value };
        throw Error(name);
      },
    }),
  );
  return {
    ...module.exports,
    props,
    close() {
      exits.forEach((exit) => exit());
      scope.stop();
    },
  };
}

/** Immutable report shape enough for the setup; numerical rendering is tested in Chrome. */
function performanceReport(id, portfolioId = 'P1') {
  return { id, portfolioId, result: { portfolioId, fromDate: id, toDate: id } };
}

test('P-06 freezes submitted conditions and excludes late response after requery/identity switch', async () => {
  const pending = [];
  const h = performanceHarness({
    createPortfolioPerformance(id, request) {
      const value = deferred();
      pending.push({ id, request, ...value });
      return value.promise;
    },
  });
  try {
    const first = h.load();
    h.form.fromDate = '2026-12-17';
    const second = h.load();
    assert.equal(pending[0].request.fromDate, '2026-12-18');
    pending[0].resolve(performanceReport('old'));
    await first;
    assert.equal(h.result.value, null);
    assert.equal(h.loading.value, true);
    pending[1].resolve(performanceReport('new'));
    await second;
    assert.equal(h.reportId.value, 'new');
    const third = h.load();
    h.props.portfolioId = 'P2';
    await vue.nextTick();
    pending[2].resolve(performanceReport('late'));
    await third;
    assert.equal(h.result.value, null);
  } finally {
    h.close();
  }
});

test('P-06 failure preserves original identity; read-original and unmount have independent response protection', async () => {
  let calls = 0;
  const read = deferred();
  const h = performanceHarness({
    async createPortfolioPerformance() {
      if (++calls === 1) return performanceReport('original');
      throw { message: '服务暂不可用' };
    },
    getPortfolioPerformanceReport: () => read.promise,
  });
  await h.load();
  h.form.fromDate = '2000-01-01';
  await h.load();
  assert.equal(h.reportId.value, 'original');
  assert.match(h.error.value, /服务暂不可用.*保留上次成功结果/);
  const late = h.openReport('another');
  h.close();
  read.resolve(performanceReport('another'));
  await late;
  assert.equal(h.reportId.value, 'original');
});

/** H原收益选择/P原件回看使用生产setup，定向控制迟到HTTP完成。 */
function accountAnalysisHarness(overrides = {}) {
  const props = vue.reactive({ portfolioId: 'ACCOUNT:H1', accountId: 'H1' });
  const route = vue.reactive({ query: {} });
  const exits = [],
    replacements = [];
  const scope = vue.effectScope();
  const source = parse(
    readFileSync(`${__dirname}/../src/views/portfolio/AccountAnalysis.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  const script = ts.transpileModule(
    source + '\nmodule.exports={report,returns,history,busy,error,analyze,open};',
    {
      compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
    },
  ).outputText;
  const module = { exports: {} };
  scope.run(() =>
    vm.runInNewContext(script, {
      module,
      exports: module.exports,
      Date,
      Math,
      Error,
      defineProps: () => props,
      defineEmits: () => () => {},
      require(name) {
        if (name.includes('investmentDisplay')) return require('./investment-display-loader.cjs')();
        if (name === 'vue') return { ...vue, onBeforeUnmount: (fn) => exits.push(fn) };
        if (name === 'vue-router')
          return {
            useRoute: () => route,
            useRouter: () => ({
              replace: async (value) => {
                replacements.push(value);
                route.query = value.query;
              },
            }),
          };
        if (name.includes('portfolioValuation')) return { valuationPercent: (v) => v };
        if (name === './accountPortfolioDisplay') {
          const helper = { exports: {} };
          const code = ts.transpileModule(
            readFileSync(`${__dirname}/../src/views/portfolio/accountPortfolioDisplay.ts`, 'utf8'),
            { compilerOptions: { module: ts.ModuleKind.CommonJS } },
          ).outputText;
          vm.runInNewContext(code, { module: helper, exports: helper.exports });
          return helper.exports;
        }
        return {
          getAccountReturns: async () => ({ records: [], total: 0 }),
          pageAccountAnalyses: async () => ({ records: [], total: 0 }),
          ...overrides,
        };
      },
    }),
  );
  return {
    ...module.exports,
    props,
    route,
    replacements,
    close() {
      exits.forEach((fn) => fn());
      scope.stop();
    },
  };
}

test('ACCOUNT late create/read cannot cross identity or unmount; failed create keeps labelled original', async () => {
  const pending = [];
  const h = accountAnalysisHarness({
    createAccountAnalysis: (id, returnId) => {
      const d = deferred();
      pending.push({ id, returnId, ...d });
      return d.promise;
    },
  });
  try {
    const first = h.analyze('R1');
    h.props.portfolioId = 'ACCOUNT:H2';
    h.props.accountId = 'H2';
    await vue.nextTick();
    const second = h.analyze('R2');
    pending[0].resolve({ id: 'OLD', returnId: 'R1' });
    await first;
    assert.equal(h.report.value, null);
    assert.equal(h.busy.value, true);
    pending[1].resolve({ id: 'NEW', returnId: 'R2' });
    await second;
    assert.equal(h.report.value.id, 'NEW');
    const failed = h.analyze('R3');
    pending[2].resolve(Promise.reject(new Error('unavailable')));
    await failed;
    assert.equal(h.report.value.id, 'NEW');
    assert.match(h.error.value, /保留上次成功结果/);
    const late = h.analyze('R4');
    h.close();
    pending[3].resolve({ id: 'UNMOUNTED' });
    await late;
    assert.equal(h.report.value.id, 'NEW');
    assert.equal(h.replacements.length, 1);
  } finally {
    h.close();
  }
});

test('ACCOUNT query original id changes read exact saved report without create', async () => {
  const ids = [];
  const h = accountAnalysisHarness({
    getAccountAnalysis: async (id, reportId) => {
      ids.push(reportId);
      return { id: reportId };
    },
  });
  try {
    h.route.query = { accountAnalysis: 'ORIGINAL' };
    await vue.nextTick();
    await new Promise(setImmediate);
    assert.deepEqual(ids, ['ORIGINAL']);
    assert.equal(h.report.value.id, 'ORIGINAL');
  } finally {
    h.close();
  }
});
