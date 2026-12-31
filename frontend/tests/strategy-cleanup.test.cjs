/** Production cleanup confirmation state: stale dialogs/responses cannot act on another original identity. */
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { test } = require('node:test');
const vm = require('node:vm');
const ts = require('typescript');
const vue = require('vue');
const { parse } = require('@vue/compiler-sfc');
const settle = () => new Promise(setImmediate);
function deferred() {
  let resolve;
  const promise = new Promise((yes) => { resolve = yes; });
  return { promise, resolve };
}
const original = (code = 'one') => ({ id: 'preview-1', code, version: '1.0.0', digest: 'abc', confirmedAt: null, impact: { canClean: true, blockers: [] } });
function harness(api = {}, dialog = async () => {}) {
  const props = vue.reactive({ identity: { implementationCode: 'one', version: '1.0.0' }, capability: 'cap', detailEpoch: 0 });
  const scope = vue.effectScope();
  const exits = [];
  const events = [];
  const source = parse(readFileSync(`${__dirname}/../src/views/strategies/implementations/StrategyArtifactCleanup.vue`, 'utf8')).descriptor.scriptSetup.content;
  const script = ts.transpileModule(source + '\nmodule.exports={preview,confirm,impact,error,busy};', { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 } }).outputText;
  const module = { exports: {} };
  scope.run(() => vm.runInNewContext(script, {
    module, exports: module.exports, Error,
    defineProps: () => props,
    defineEmits: () => (...args) => events.push(args),
    require(name) {
      if (name === 'vue') return { ...vue, onBeforeUnmount: (fn) => exits.push(fn) };
      if (name === 'element-plus') return { ElMessageBox: { confirm: dialog } };
      if (name.includes('implementationApi')) return { previewStrategyCleanup: async () => original(), confirmStrategyCleanup: async () => ({ ...original(), confirmedAt: 'time' }), ...api };
      throw Error(name);
    },
  }));
  return { ...module.exports, props, events, close() { exits.forEach((fn) => fn()); scope.stop(); } };
}

test('cleanup requires the server preview and explicit dialog, submits a copied original identity once', async () => {
  const dialog = deferred();
  const calls = [];
  const h = harness({ confirmStrategyCleanup: async (...args) => { calls.push(args); return { ...original(), confirmedAt: 'time' }; } }, () => dialog.promise);
  await h.confirm();
  assert.equal(calls.length, 0);
  await h.preview();
  const pending = h.confirm();
  await h.confirm();
  assert.equal(calls.length, 0);
  dialog.resolve();
  await pending;
  assert.equal(calls.length, 1);
  assert.equal(calls[0][0].implementationCode, 'one');
  assert.equal(calls[0][1], 'preview-1');
  assert.deepEqual(h.events, [['cleaned', 0]]);
  await h.confirm();
  assert.equal(calls.length, 1);
  h.close();
});

test('identity change while confirmation dialog is open prevents any destructive request', async () => {
  const dialog = deferred();
  let calls = 0;
  const h = harness({ confirmStrategyCleanup: async () => { calls++; } }, () => dialog.promise);
  await h.preview();
  const pending = h.confirm();
  h.props.identity.implementationCode = 'two';
  await settle();
  dialog.resolve();
  await pending;
  assert.equal(calls, 0);
  assert.equal(h.impact.value, null);
  h.close();
});

test('late previews, confirmations and revoked capability cannot update another detail', async () => {
  const preview = deferred();
  const h = harness({ previewStrategyCleanup: () => preview.promise });
  const pending = h.preview();
  h.props.detailEpoch++;
  await settle();
  preview.resolve(original());
  await pending;
  assert.equal(h.impact.value, null);
  h.close();

  const response = deferred();
  const k = harness({ confirmStrategyCleanup: () => response.promise });
  await k.preview();
  const confirming = k.confirm();
  await settle();
  k.props.capability = '';
  await settle();
  response.resolve({ ...original(), confirmedAt: 'time' });
  await confirming;
  assert.deepEqual(k.events, [['cleaned', 0]]);
  assert.equal(k.impact.value, null);
  k.close();
});

test('blocked previews and cancelled dialogs never send confirmations; unmount ignores pending results', async () => {
  let calls = 0;
  const h = harness({ previewStrategyCleanup: async () => ({ ...original(), impact: { canClean: false } }), confirmStrategyCleanup: async () => calls++ });
  await h.preview();
  await h.confirm();
  assert.equal(calls, 0);
  h.close();
  const k = harness({ confirmStrategyCleanup: async () => calls++ }, async () => { throw 'cancel'; });
  await k.preview();
  await k.confirm();
  assert.equal(calls, 0);
  assert.equal(k.error.value, '');
  k.close();
  const response = deferred();
  const u = harness({ previewStrategyCleanup: () => response.promise });
  const pending = u.preview();
  u.close();
  response.resolve(original());
  await pending;
  assert.equal(u.impact.value, null);
});

// Confirmation can commit even when its transport result is lost.
test('submitted confirmation refreshes the original parent after an unknown transport outcome', async () => {
  const h = harness({ confirmStrategyCleanup: async () => { throw new Error('response lost'); } });
  await h.preview();
  await h.confirm();
  assert.deepEqual(h.events, [['cleaned', 0, true]]);
  assert.equal(h.error.value, 'response lost');
  h.close();
});
