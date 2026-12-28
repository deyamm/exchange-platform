/** Production daily H Vue setup with delayed transport; Gateway evidence is separate. */
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const vm = require('node:vm');
const { test } = require('node:test');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const vue = require('vue');

function deferred() {
  let resolve;
  const promise = new Promise((yes) => {
    resolve = yes;
  });
  return { promise, resolve };
}
const flush = () => new Promise(setImmediate);

function harness(overrides = {}, router = { push: async () => {} }) {
  const props = vue.reactive({ account: { id: 'H1', version: 1, managementMode: 'STRATEGY' } });
  const scope = vue.effectScope();
  const exits = [];
  const changes = [];
  const source = parse(
    readFileSync(`${__dirname}/../src/views/account/AccountStrategyRuntime.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  const script = ts.transpileModule(
    source +
      '\nmodule.exports={binding,history,busy,accepted,detail,selectedExecution,trigger,readExecution,execute,openOriginals};',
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
      defineProps: () => props,
      defineEmits: () => (event) => changes.push(event),
      require(name) {
        if (name === 'vue') return { ...vue, onBeforeUnmount: (exit) => exits.push(exit) };
        if (name === 'vue-router') return { useRouter: () => router };
        if (name.includes('strategyRuntimeApi'))
          return {
            getDailyBinding: async (id) => ({
              id: 'B-' + id,
              instance: { id: 'I-' + id, revision: 1, status: 'RUNNING' },
            }),
            getDailyHistory: async () => ({ records: [], bindings: [], total: 0 }),
            ...overrides,
          };
        if (name.includes('runtimeApi')) return overrides;
        if (name.endsWith('.vue')) return {};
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

test('old H mutation receipt cannot cross accounts or release a newer write', async () => {
  const first = deferred(),
    second = deferred();
  const h = harness({ triggerRuntime: (id) => (id === 'I-H1' ? first.promise : second.promise) });
  try {
    await flush();
    const old = h.trigger('DECISION');
    h.props.account = { id: 'H2', version: 2 };
    await vue.nextTick();
    await flush();
    const current = h.trigger('DECISION');
    first.resolve({ id: 'old' });
    await old;
    assert.equal(h.busy.value, true);
    assert.equal(h.accepted.value, '');
    assert.equal(h.binding.value.id, 'B-H2');
    assert.deepEqual(h.changes, []);
    second.resolve({ id: 'current' });
    await current;
    assert.equal(h.busy.value, false);
    assert.match(h.accepted.value, /事件已受理/);
    assert.deepEqual(h.changes, ['changed']);
  } finally {
    h.close();
  }
});

test('H original runtime link resolves a production route and retains the instance identity', async () => {
  const { createRouter, createMemoryHistory } = require('vue-router');
  const routeModule = ts.transpileModule(
    readFileSync(`${__dirname}/../src/router/route.ts`, 'utf8'),
    { compilerOptions: { module: ts.ModuleKind.CommonJS } },
  ).outputText;
  const routes = { exports: {} };
  vm.runInNewContext(routeModule, { module: routes, exports: routes.exports });
  const router = createRouter({ history: createMemoryHistory(), routes: routes.exports.dynamicRoutes });
  let target;
  const h = harness({}, { push: (location) => { target = router.resolve(location); } });
  try {
    await flush();
    h.binding.value = { instanceId: 'I-H1' };
    h.openOriginals();
    assert.ok(target.matched.length > 0);
    assert.equal(target.name, 'strategyRuntime');
    assert.equal(target.query.instanceId, 'I-H1');
  } finally {
    h.close();
  }
});

test('late original plan cannot replace a newer detail or a different account', async () => {
  const first = deferred(),
    second = deferred();
  const h = harness({
    getDailyExecution: (_id, execution) => (execution === 'E1' ? first.promise : second.promise),
  });
  try {
    await flush();
    const old = h.readExecution({ id: 'E1' });
    const latest = h.readExecution({ id: 'E2' });
    second.resolve({ id: 'E2', executionStatus: 'COMPLETED' });
    await latest;
    first.resolve({ id: 'E1', executionStatus: 'READY' });
    await old;
    assert.equal(h.selectedExecution.value.id, 'E2');
    const delayed = deferred();
    const other = harness({ getDailyExecution: () => delayed.promise });
    try {
      await flush();
      const request = other.readExecution({ id: 'E1' });
      other.props.account = { id: 'H2', version: 1 };
      await vue.nextTick();
      await flush();
      delayed.resolve({ id: 'E1', executionStatus: 'READY' });
      await request;
      assert.equal(other.selectedExecution.value, null);
      assert.equal(other.binding.value.id, 'B-H2');
    } finally {
      other.close();
    }
  } finally {
    h.close();
  }
});
