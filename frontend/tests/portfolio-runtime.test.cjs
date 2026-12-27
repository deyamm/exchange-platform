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
