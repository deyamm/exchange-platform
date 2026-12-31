/** Production history component state isolation; real publication is covered by Java/Chrome. */
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { test } = require('node:test');
const vm = require('node:vm');
const ts = require('typescript');
const vue = require('vue');
const { parse } = require('@vue/compiler-sfc');
const settle = () => new Promise(setImmediate);
const deferred = () => {
  let resolve;
  const promise = new Promise((yes) => {
    resolve = yes;
  });
  return { promise, resolve };
};
function harness(api = {}, dialogs = {}) {
  const props = vue.reactive({
    strategy: { id: 'one', code: 'one', revision: 0, status: 'ACTIVE' },
  });
  const scope = vue.effectScope();
  const exits = [];
  const events = [];
  const source = parse(
    readFileSync(`${__dirname}/../src/views/strategies/config/StrategyHistory.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  const script = ts.transpileModule(
    source +
      '\nmodule.exports={read,load,rows,selected,error,publish,restore,newVersion,comparison,compare,left,right};',
    {
      compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
    },
  ).outputText;
  const module = { exports: {} };
  scope.run(() =>
    vm.runInNewContext(script, {
      module,
      Error,
      exports: module.exports,
      defineProps: () => props,
      withDefaults: (value) => value,
      defineEmits:
        () =>
        (...args) =>
          events.push(args),
      require(name) {
        if (name === '/@/utils/strategyWording') {
          const compiled = ts.transpileModule(
            readFileSync(`${__dirname}/../src/utils/strategyWording.ts`, 'utf8'),
            { compilerOptions: { module: ts.ModuleKind.CommonJS } },
          ).outputText;
          const module = { exports: {} };
          vm.runInNewContext(compiled, { module, exports: module.exports });
          return module.exports;
        }
        if (name === 'vue') return { ...vue, onBeforeUnmount: (fn) => exits.push(fn) };
        if (name === 'element-plus')
          return { ElMessageBox: { confirm: async () => {}, ...dialogs } };
        if (name.includes('versionApi'))
          return { listStrategyVersions: async () => ({ records: [], total: 0 }), ...api };
        throw Error(name);
      },
    }),
  );
  return {
    ...module.exports,
    props,
    events,
    close() {
      exits.forEach((fn) => fn());
      scope.stop();
    },
  };
}

test('late history and original responses cannot cross identity or overwrite a newer page', async () => {
  const old = deferred();
  const detail = deferred();
  let calls = 0;
  const h = harness({
    listStrategyVersions: () =>
      ++calls === 1 ? old.promise : Promise.resolve({ records: [{ version: '2.0.0' }], total: 1 }),
    getStrategyVersion: () => detail.promise,
  });
  const pending = h.read('1.0.0');
  h.props.strategy = { id: 'two', code: 'two', revision: 1 };
  await vue.nextTick();
  await settle();
  old.resolve({ records: [{ version: 'old' }], total: 1 });
  detail.resolve({ version: '1.0.0', strategyId: 'one' });
  await pending;
  await settle();
  assert.equal(h.rows.value[0].version, '2.0.0');
  assert.equal(h.selected.value, undefined);
  h.close();
});

test('failed reads preserve the last original and a stale confirmation cannot restore another identity', async () => {
  const dialog = deferred();
  let readCalls = 0;
  let restores = 0;
  const h = harness(
    {
      getStrategyVersion: async () => {
        if (++readCalls > 1) throw Error('offline');
        return { version: '1.0.0' };
      },
      restoreStrategyVersion: async () => {
        restores++;
        return {};
      },
    },
    { confirm: () => dialog.promise },
  );
  await h.read('1.0.0');
  await h.read('2.0.0');
  assert.equal(h.selected.value.version, '1.0.0');
  assert.equal(h.error.value, 'offline');
  const pending = h.restore('1.0.0');
  h.props.strategy = { id: 'two', code: 'two', revision: 7 };
  await vue.nextTick();
  dialog.resolve();
  await pending;
  assert.equal(restores, 0);
  assert.equal(h.events.filter(([name]) => name === 'restored').length, 0);
  h.close();
});

test('publication cannot submit unsaved content or a revision changed during confirmation', async () => {
  let published = 0;
  const confirmation = deferred();
  const h = harness(
    {
      publishStrategy: async () => {
        published++;
        return {};
      },
    },
    { confirm: () => confirmation.promise },
  );
  h.newVersion.value = '1.0.0';
  h.props.dirty = true;
  await h.publish();
  assert.equal(published, 0);
  h.props.dirty = false;
  const pending = h.publish();
  h.props.strategy.revision++;
  confirmation.resolve();
  await pending;
  assert.equal(published, 0);
  h.close();
});
