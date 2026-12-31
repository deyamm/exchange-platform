/** Production B-06 request generations; doubles control response order only. */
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
const summary = (id) => ({
  taskId: 'task',
  attemptId: id,
  analysisId: 'a-' + id,
  status: 'SUCCEEDED',
});
const original = (id) => ({
  ...summary(id),
  annotation: { revision: 0, labels: [] },
  analysis: { id: 'a-' + id },
  automaticLabels: [],
});
function harness(api = {}, query = { taskId: 'task', attemptId: 'one' }) {
  const exits = [];
  const scope = vue.effectScope();
  const route = vue.reactive({ query });
  const router = {
    async replace(value) {
      route.query = { ...value.query };
      await vue.nextTick();
    },
  };
  const module = { exports: {} };
  const mocks = {
    getBacktestResult: async (task, id) => original(id),
    listBacktestResults: async () => ({ records: [], total: 0 }),
    listBacktestEvents: async () => ({ records: [], total: 0 }),
    saveBacktestResultLabels: async (task, attempt, body) => ({
      revision: body.revision + 1,
      labels: body.labels,
    }),
    compareBacktestResults: async (identities) => ({
      columns: identities.map((identity) => ({ identity, metrics: {} })),
    }),
    ...api,
  };
  const source = parse(
    readFileSync(`${__dirname}/../src/views/backtest/BacktestResultPage.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  scope.run(() =>
    vm.runInNewContext(
      ts.transpileModule(
        source +
          '\nmodule.exports={draft,committed,rows,page,total,detail,labelDraft,labelMessage,selected,comparison,loading,writing,comparing,events,eventsLoading,error,filter,loadList,loadDetail,saveLabels,loadEvents,pick,remove,compare};',
        { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 } },
      ).outputText,
      {
        module,
        exports: module.exports,
        Error,
        require(name) {
          if (name === './backtestDisplay')
            return require('./investment-display-loader.cjs')('../views/backtest/backtestDisplay');
          if (name.includes('investmentDisplay'))
            return require('./investment-display-loader.cjs')();
          if (name === 'vue') return { ...vue, onBeforeUnmount: (fn) => exits.push(fn) };
          if (name === 'vue-router') return { useRoute: () => route, useRouter: () => router };
          return mocks;
        },
      },
    ),
  );
  return {
    ...module.exports,
    route,
    close() {
      exits.forEach((fn) => fn());
      scope.stop();
    },
  };
}
test('committed list context survives draft edits; stale page success/failure cannot commit or end loading', async () => {
  const pending = [];
  const h = harness({
    listBacktestResults: (request) => {
      const d = deferred();
      pending.push({ ...d, request });
      return d.promise;
    },
  });
  try {
    h.draft.label = '研究';
    h.filter();
    h.draft.label = '未提交';
    pending[1].resolve({ records: [summary('new')], total: 21 });
    await settle();
    assert.equal(h.committed.value.label, '研究');
    assert.equal(h.rows.value[0].attemptId, 'new');
    const latest = h.loadList(2);
    pending[0].reject(new Error('old failure'));
    await settle();
    assert.equal(h.loading.value, true);
    assert.equal(h.error.value, '');
    pending[2].resolve({ records: [summary('page2')], total: 21 });
    await latest;
    assert.equal(h.page.value, 2);
    assert.equal(h.rows.value[0].attemptId, 'page2');
  } finally {
    h.close();
  }
});
test('late detail, events and tag writes cannot overwrite another original', async () => {
  const oldDetail = deferred(),
    oldEvents = deferred(),
    oldWrite = deferred();
  const h = harness({
    getBacktestResult: async (task, id) => (id === 'old' ? oldDetail.promise : original(id)),
    listBacktestEvents: async (task, id) =>
      id === 'one' ? oldEvents.promise : { records: [{ id }], total: 1 },
    saveBacktestResultLabels: () => oldWrite.promise,
  });
  try {
    await settle();
    h.labelDraft.value = 'one';
    const write = h.saveLabels();
    const pending = h.loadDetail('task', 'old');
    await h.loadDetail('task', 'new');
    oldDetail.resolve(original('old'));
    oldEvents.reject(new Error('late events'));
    oldWrite.resolve({ revision: 1, labels: ['old'] });
    await Promise.all([pending, write]);
    await settle();
    assert.equal(h.detail.value.attemptId, 'new');
    assert.equal(h.labelDraft.value, '');
    assert.equal(h.events.value[0].id, 'new');
    assert.equal(h.error.value, '');
    assert.equal(h.writing.value, false);
  } finally {
    h.close();
  }
});
test('label request copies the draft and conflict preserves edits', async () => {
  const pending = deferred();
  let sent;
  const h = harness({
    saveBacktestResultLabels: (task, attempt, request) => {
      sent = request;
      return pending.promise;
    },
  });
  try {
    await settle();
    h.labelDraft.value = '精确\n标签';
    const writing = h.saveLabels();
    assert.equal(sent.labels.join('|'), '精确|标签');
    assert.equal(sent.revision, 0);
    pending.reject(new Error('标签已变化'));
    await writing;
    assert.equal(h.labelDraft.value, '精确\n标签');
    assert.equal(h.labelMessage.value, '标签已变化');
  } finally {
    h.close();
  }
});
test('comparison selection is independent of filters, stale matrix success cannot commit after selection changes', async () => {
  const pending = deferred();
  let sent;
  const h = harness({
    compareBacktestResults: (identities) => {
      sent = identities;
      return pending.promise;
    },
  });
  try {
    await settle();
    h.pick(summary('one'));
    await settle();
    h.pick(summary('two'));
    await settle();
    const request = h.compare();
    h.remove('two');
    await settle();
    assert.equal(sent.length, 2);
    pending.resolve({ columns: [{ identity: summary('old') }] });
    await request;
    assert.equal(h.selected.value.length, 1);
    assert.equal(h.comparison.value, undefined);
    assert.equal(h.comparing.value, false);
    h.draft.label = 'new';
    h.filter();
    await settle();
    assert.equal(h.selected.value[0].attemptId, 'one');
  } finally {
    h.close();
  }
});
test('URL reload pins original identities; unmount rejects late comparison and detail errors', async () => {
  const late = deferred();
  const identities = [summary('one'), summary('two')].map(({ taskId, attemptId, analysisId }) => ({
    taskId,
    attemptId,
    analysisId,
  }));
  const h = harness(
    { compareBacktestResults: () => late.promise },
    { results: JSON.stringify(identities) },
  );
  await settle();
  assert.equal(h.selected.value.length, 2);
  h.close();
  late.reject(new Error('after unload'));
  await settle();
  assert.equal(h.error.value, '');
});

test('comparison URL changes preserve the active original, label draft and independent list state', async () => {
  let reads = 0;
  const h = harness({
    getBacktestResult: async (_task, id) => {
      reads++;
      return original(id);
    },
  });
  try {
    await settle();
    h.labelDraft.value = '未保存草稿';
    h.draft.label = '未提交筛选';
    h.page.value = 3;
    await h.pick(summary('two'));
    await settle();
    assert.equal(reads, 1);
    assert.equal(h.labelDraft.value, '未保存草稿');
    assert.equal(h.draft.label, '未提交筛选');
    assert.equal(h.page.value, 3);
  } finally {
    h.close();
  }
});

// Exercise the real shared parent: query reuse is opt-in and explicit tag refresh still works.
{
  const fs = require('node:fs');
  const root = require('node:path').resolve(__dirname, '..');
  const compiler = require('@vue/compiler-sfc');
  async function renderShell(reuseOnQuery) {
    const handlers = {};
    const route = vue.reactive({
      path: '/backtest-results',
      fullPath: '/backtest-results',
      meta: { reuseOnQuery },
      name: 'backtestResults',
    });
    const source = fs.readFileSync(root + '/src/layout/routerView/parent.vue', 'utf8');
    const script = compiler.compileScript(compiler.parse(source).descriptor, {
      id: 'probe',
      inlineTemplate: true,
    });
    const out = {};
    const stubs = {
      vue: {
        ...vue,
        Transition: { setup: (_, s) => () => s.slots.default() },
        vShow: {},
        defineAsyncComponent: () => ({ render: () => null }),
      },
      'vue-router': { useRoute: () => route, useRouter: () => ({ getRoutes: () => [] }) },
      pinia: { storeToRefs: (x) => x },
      '/@/stores/keepAliveNames': {
        useKeepALiveNames: () => ({ keepAliveNames: vue.ref([]), cachedViews: vue.ref([]) }),
      },
      '/@/stores/themeConfig': { useThemeConfig: () => ({ themeConfig: vue.ref({}) }) },
      '/@/utils/storage': { Session: { get: () => null } },
      '/@/utils/mitt': {
        default: {
          on(name, fn) {
            handlers[name] = fn;
          },
          off() {},
        },
      },
    };
    new Function(
      'require',
      'exports',
      ts.transpileModule(script.content, {
        compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
      }).outputText,
    )((name) => stubs[name], out);
    let mounts = 0,
      unmounts = 0,
      state;
    const Page = {
      setup() {
        mounts++;
        state = vue.reactive({ filter: '', page: 1, labelDraft: '' });
        vue.onBeforeUnmount(() => unmounts++);
        return () => vue.h('p', state.filter);
      },
    };
    const renderer = vue.createRenderer({
      createElement: (type) => ({ type, children: [] }),
      createText: (text) => ({ text }),
      createComment: (text) => ({ text }),
      insert(x, p) {
        x.parent = p;
        p.children.push(x);
      },
      remove(x) {
        if (x.parent) x.parent.children = x.parent.children.filter((y) => y !== x);
      },
      setElementText(x, text) {
        x.text = text;
      },
      setText(x, text) {
        x.text = text;
      },
      parentNode: (x) => x.parent,
      nextSibling: () => null,
      patchProp() {},
    });
    const app = renderer.createApp(out.default);
    app.config.warnHandler = () => {};
    app.component('router-view', { setup: (_, s) => () => s.slots.default({ Component: Page }) });
    app.mount({ children: [] });
    await vue.nextTick();
    Object.assign(state, { filter: '用户筛选', page: 3, labelDraft: '未保存标签' });
    route.fullPath = '/backtest-results?results=one';
    await vue.nextTick();
    await vue.nextTick();
    const afterQuery = { mounts, unmounts, ...state };
    assert.equal(mounts, reuseOnQuery ? 1 : 2);
    assert.equal(state.page, reuseOnQuery ? 3 : 1);
    assert.equal(state.labelDraft, reuseOnQuery ? '未保存标签' : '');
    if (reuseOnQuery) {
      handlers.onTagsViewRefreshRouterView(route.fullPath);
      await vue.nextTick();
      await vue.nextTick();
      Object.assign(state, { filter: '刷新后筛选', page: 4, labelDraft: '刷新后草稿' });
      const before = mounts;
      route.fullPath = '/backtest-results?results=two';
      await vue.nextTick();
      await vue.nextTick();
      assert.equal(mounts, before);
      assert.equal(state.page, 4);
      assert.equal(state.labelDraft, '刷新后草稿');
      app.unmount();
      return;
    }
    route.path = '/other';
    route.fullPath = '/other?results=one';
    await vue.nextTick();
    await vue.nextTick();
    assert.equal(mounts, reuseOnQuery ? 2 : 3);

    app.unmount();
  }

  test('real layout parent preserves opted-in query state after tag refresh and retains ordinary remounts', async () => {
    await renderShell(true);
    await renderShell(false);
  });
}
