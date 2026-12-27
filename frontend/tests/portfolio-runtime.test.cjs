/** Production Vue setup with controlled transport completion; real Gateway coverage stays separate. */
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const vm = require('node:vm');
const { test } = require('node:test');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const vue = require('vue');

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
        if (name === 'vue') return { ...vue, onBeforeUnmount: (exit) => exits.push(exit) };
        if (name === 'vue-router') return { useRouter: () => ({ push: async () => {} }) };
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
