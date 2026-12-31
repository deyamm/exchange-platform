/** Production execution-panel state; API doubles isolate response ordering, not business execution. */
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { randomUUID } = require('node:crypto');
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
const row = (id, status = 'FAILED') => ({ id, status, attemptNo: 1, diagnostic: {} });
const page = (records = [], total = records.length) => ({ records, total });
function harness(api = {}, initial = {}) {
  const exits = [];
  const scope = vue.effectScope();
  const props = vue.reactive({ taskId: 'task-one', ...initial });
  const emitted = [];
  const module = { exports: {} };
  const mocks = {
    listBacktestAttempts: async () => page(),
    listBacktestEvents: async () => page(),
    getBacktestAttempt: async (_task, id) => row(id),
    ...api,
  };
  const source = parse(
    readFileSync(`${__dirname}/../src/views/backtest/BacktestExecutionPanel.vue`, 'utf8'),
  ).descriptor.scriptSetup.content;
  scope.run(() =>
    vm.runInNewContext(
      ts.transpileModule(
        source +
          '\nmodule.exports={start,cancel,refresh,select,loadEvents,attempts,latest,selected,events,canStart,loading,writing,error,attemptPage,eventPage,eventTotal};',
        {
          compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
        },
      ).outputText,
      {
        module,
        exports: module.exports,
        Error,
        crypto: { randomUUID },
        defineProps: () => props,
        defineEmits: () => (event, id) => emitted.push({ event, id }),
        require(name) {
          if (name === './backtestDisplay')
            return require('./investment-display-loader.cjs')('../views/backtest/backtestDisplay');
          if (name === 'vue-router') return { useRouter: () => ({ push() {} }) };
          return name === 'vue' ? { ...vue, onBeforeUnmount: (fn) => exits.push(fn) } : mocks;
        },
      },
    ),
  );
  return {
    ...module.exports,
    props,
    emitted,
    close() {
      exits.forEach((fn) => fn());
      scope.stop();
    },
  };
}

test('failed initial progress read prevents a speculative start; explicit refresh recovers', async () => {
  let fail = true,
    writes = 0;
  const h = harness({
    listBacktestAttempts: async () => {
      if (fail) throw Error('offline');
      return page();
    },
    startBacktestAttempt: async () => {
      writes++;
      return row('new', 'QUEUED');
    },
  });
  try {
    await settle();
    assert.equal(h.canStart.value, false);
    await h.start();
    assert.equal(writes, 0);
    fail = false;
    await h.refresh();
    assert.equal(h.canStart.value, true);
    assert.equal(h.error.value, '');
  } finally {
    h.close();
  }
});

test('uncertain start keeps its idempotency key and explicit predecessor; concurrent click is ignored', async () => {
  const pending = deferred(),
    sent = [];
  let current = row('old');
  const h = harness({
    listBacktestAttempts: async () => page([current]),
    getBacktestAttempt: async () => current,
    startBacktestAttempt: (_task, request) => {
      sent.push(request);
      return sent.length === 1
        ? pending.promise
        : Promise.resolve((current = row('new', 'QUEUED')));
    },
  });
  try {
    await settle();
    const first = h.start();
    await h.start();
    assert.equal(sent.length, 1);
    pending.reject(Error('transport uncertain'));
    await first;
    await h.start();
    assert.deepEqual(sent[0], sent[1]);
    assert.equal(sent[1].previousAttemptId, 'old');
    assert.equal(h.selected.value.id, 'new');
    assert.equal(h.canStart.value, false);
  } finally {
    h.close();
  }
});

test('late list and failure from an old task cannot replace current task or error', async () => {
  const old = deferred();
  const h = harness({
    listBacktestAttempts: (task) =>
      task === 'task-one' ? old.promise : Promise.resolve(page([row('new', 'RUNNING')])),
  });
  try {
    h.props.taskId = 'task-two';
    await settle();
    old.reject(Error('old unavailable'));
    await settle();
    assert.equal(h.latest.value.id, 'new');
    assert.equal(h.selected.value.id, 'new');
    assert.equal(h.error.value, '');
    assert.equal(h.loading.value, false);
  } finally {
    h.close();
  }
});

test('selected attempt and receipt page reject late responses and clear old page counts', async () => {
  const old = deferred();
  const h = harness({
    listBacktestEvents: (_task, id) =>
      id === 'old' ? old.promise : Promise.resolve(page([{ id: 'new-event' }], 2)),
  });
  try {
    await settle();
    const pending = h.select(row('old'));
    await h.select(row('new'));
    old.resolve(page([{ id: 'old-event' }], 500));
    await pending;
    assert.equal(h.selected.value.id, 'new');
    assert.equal(h.events.value[0].id, 'new-event');
    assert.equal(h.eventTotal.value, 2);
  } finally {
    h.close();
  }
});

test('late cancellation retains a newly selected original attempt', async () => {
  const pending = deferred();
  const h = harness({ cancelBacktestAttempt: () => pending.promise });
  try {
    await settle();
    await h.select(row('running', 'RUNNING'));
    const cancelling = h.cancel();
    await h.select(row('other'));
    pending.resolve(row('running', 'CANCEL_REQUESTED'));
    await cancelling;
    assert.equal(h.selected.value.id, 'other');
    assert.equal(h.writing.value, false);
  } finally {
    h.close();
  }
});

test('later attempt pages still fetch latest status and unmount discards late receipts', async () => {
  let current = row('last');
  const pending = deferred();
  const h = harness({
    listBacktestAttempts: async (_task, number) => page([number === 1 ? current : row('past')], 21),
    listBacktestEvents: async () => page(),
  });
  await settle();
  current = row('last', 'RUNNING');
  h.attemptPage.value = 2;
  await h.refresh();
  assert.equal(h.attempts.value[0].id, 'past');
  assert.equal(h.latest.value.status, 'RUNNING');
  assert.equal(h.canStart.value, false);
  h.close();
  const second = harness({ listBacktestEvents: () => pending.promise });
  await settle();
  const selecting = second.select(row('late'));
  second.close();
  pending.resolve(page([{ id: 'obsolete' }]));
  await selecting;
  assert.equal(second.events.value.length, 0);
});

test('direct original identity resolves outside the latest page and selection emits a reloadable identity', async () => {
  const reads = [];
  const h = harness(
    {
      listBacktestAttempts: async () => page([row('latest')], 41),
      getBacktestAttempt: async (task, id) => {
        reads.push([task, id]);
        return row(id);
      },
    },
    { attemptId: 'old-outside-page' },
  );
  try {
    await settle();
    assert.equal(h.latest.value.id, 'latest');
    assert.equal(h.selected.value.id, 'old-outside-page');
    assert.deepEqual(reads[0], ['task-one', 'old-outside-page']);
    h.attemptPage.value = 2;
    await h.refresh();
    assert.equal(h.selected.value.id, 'old-outside-page');
    await h.select(row('another'));
    assert.deepEqual(h.emitted.at(-1), { event: 'select-attempt', id: 'another' });
  } finally {
    h.close();
  }
});

test('URL attempt changes fence late original success and missing identities never fall back to latest', async () => {
  const old = deferred();
  const h = harness(
    {
      listBacktestAttempts: async () => page([row('latest')]),
      getBacktestAttempt: async (_task, id) => {
        if (id === 'old') return old.promise;
        if (id === 'foreign') throw Error('original not found');
        return row(id);
      },
    },
    { attemptId: 'old' },
  );
  try {
    await settle();
    h.props.attemptId = 'new';
    await settle();
    old.resolve(row('old'));
    await settle();
    assert.equal(h.selected.value.id, 'new');
    h.props.attemptId = 'foreign';
    await settle();
    assert.equal(h.selected.value, null);
    assert.match(h.error.value, /not found/);
    assert.equal(h.events.value.length, 0);
  } finally {
    h.close();
  }
});

test('removing URL original fences its late success and selects the current latest', async () => {
  const old = deferred();
  const h = harness(
    {
      listBacktestAttempts: async () => page([row('latest')]),
      getBacktestAttempt: async (_task, id) => (id === 'old' ? old.promise : row(id)),
    },
    { attemptId: 'old' },
  );
  try {
    await settle();
    h.props.attemptId = '';
    await settle();
    old.resolve(row('old'));
    await settle();
    assert.equal(h.selected.value.id, 'latest');
    assert.ok(h.emitted.every((item) => item.id !== 'old'));
  } finally {
    h.close();
  }
});
