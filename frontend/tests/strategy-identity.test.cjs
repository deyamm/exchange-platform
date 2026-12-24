/** VM checks of production Vue state transitions; HTTP/SQL/browser integration is covered separately. */
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { test } = require('node:test');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const vue = require('vue');
const plain = (value) => JSON.parse(JSON.stringify(value));
const settle = () => new Promise(setImmediate);
const deferred = () => {
  let resolve, reject;
  const promise = new Promise((yes, no) => {
    resolve = yes;
    reject = no;
  });
  return { promise, resolve, reject };
};

/** Runs the actual setup script with isolated HTTP dependencies and a reactive route. */
function harness(api = {}) {
  const route = vue.reactive({ query: {} });
  const exits = [];
  const source = parse(
    readFileSync(path.join(__dirname, '../src/views/strategy/StrategyPage.vue'), 'utf8'),
  ).descriptor.scriptSetup.content;
  const script = ts.transpileModule(
    source +
      '\nmodule.exports={loadDetail,source,draft,form,save,load,rows,listError,actionError,startNew,setValue,changeMode,reference,validation};',
    { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 } },
  ).outputText;
  const module = { exports: {} };
  const scope = vue.effectScope();
  scope.run(() =>
    vm.runInNewContext(script, {
      module,
      exports: module.exports,
      require(name) {
        if (name === 'vue')
          return {
            ...vue,
            onMounted() {},
            onBeforeUnmount(fn) {
              exits.push(fn);
            },
          };
        if (name === 'vue-router')
          return {
            useRoute: () => route,
            useRouter: () => ({
              replace: async ({ query }) => {
                route.query = query;
                await vue.nextTick();
              },
            }),
          };
        if (name === 'element-plus') return { ElMessageBox: {} };
        if (name.endsWith('.vue')) return {};
        if (name.includes('templateApi'))
          return { queryStrategyTemplates: async () => ({ records: [], total: 0 }) };
        if (name.includes('strategyApi'))
          return { listStrategies: async () => ({ records: [], total: 0 }), ...api };
        throw Error('Unexpected dependency: ' + name);
      },
    }),
  );
  return {
    s: module.exports,
    route,
    close() {
      exits.forEach((exit) => exit());
      scope.stop();
    },
  };
}
function strategy(id) {
  return {
    id,
    code: id,
    name: id,
    description: '',
    styleTags: [],
    methodTags: [],
    references: {},
    status: 'ACTIVE',
    mode: 'COMPLETE',
    revision: 130,
    validation: [],
    draft: {
      mode: 'COMPLETE',
      template: { templateCode: 'template-complete', version: '1.0.0', values: {} },
    },
  };
}

test('late detail response cannot replace a newly selected identity', async () => {
  const a = deferred();
  const b = deferred();
  const h = harness({ getStrategy: (id) => (id === 'a' ? a.promise : b.promise) });
  try {
    h.route.query = { id: 'a' };
    await settle();
    h.route.query = { id: 'b' };
    await settle();
    b.resolve(strategy('b'));
    await settle();
    a.resolve(strategy('a'));
    await settle();
    assert.equal(h.s.source.value.id, 'b');
    assert.equal(h.s.form.code, 'b');
  } finally {
    h.close();
  }
});

test('failed save preserves raw false/zero/empty values and the expected revision', async () => {
  let captured;
  const h = harness({
    getStrategy: async () => strategy('a'),
    updateStrategy: async (id, request) => {
      captured = plain(request);
      throw { message: 'revision conflict' };
    },
  });
  try {
    h.route.query = { id: 'a' };
    await settle();
    h.s.form.name = 'edited';
    for (const [code, value] of Object.entries({ false: false, zero: '0', text: '', list: [] }))
      h.s.setValue('COMPLETE', code, value);
    await h.s.save();
    assert.equal(captured.expectedRevision, 130);
    assert.equal(h.s.form.name, 'edited');
    assert.deepEqual(plain(h.s.draft.value.template.values), {
      false: false,
      zero: '0',
      text: '',
      list: [],
    });
    assert.equal(h.s.actionError.value, 'revision conflict');
    h.s.setValue('COMPLETE', 'false', undefined);
    assert.equal('false' in h.s.draft.value.template.values, false);
  } finally {
    h.close();
  }
});

test('late save success cannot overwrite a new edit identity', async () => {
  const saved = deferred();
  const h = harness({
    getStrategy: async (id) => strategy(id),
    updateStrategy: () => saved.promise,
  });
  try {
    h.route.query = { id: 'a' };
    await settle();
    const saving = h.s.save();
    h.route.query = { id: 'b' };
    await settle();
    saved.resolve({ ...strategy('a'), revision: 131 });
    await saving;
    assert.equal(h.s.source.value.id, 'b');
    assert.equal(h.s.form.code, 'b');
  } finally {
    h.close();
  }
});

test('late catalog result cannot replace a more recent filter query', async () => {
  const a = deferred();
  const b = deferred();
  let calls = 0;
  const h = harness({ listStrategies: () => (++calls === 1 ? a.promise : b.promise) });
  try {
    const first = h.s.load();
    const second = h.s.load();
    b.resolve({ records: [strategy('b')], total: 1 });
    await second;
    a.resolve({ records: [strategy('a')], total: 1 });
    await first;
    assert.equal(h.s.rows.value[0].id, 'b');
  } finally {
    h.close();
  }
});

test('changing mode discards incompatible stage data without fabricating complete stages', () => {
  const h = harness();
  try {
    h.s.changeMode('COMPLETE');
    assert.equal('stages' in h.s.draft.value, false);
    h.s.setValue('COMPLETE', 'target-exposure', '0');
    h.s.changeMode('STAGE');
    assert.equal('template' in h.s.draft.value, false);
    assert.equal(Object.keys(h.s.draft.value.stages).length, 4);
    assert.deepEqual(plain(h.s.draft.value.stages.SELECTION.values), {});
  } finally {
    h.close();
  }
});
