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
function harness(api = {}, list = false) {
  const route = vue.reactive({ query: {} });
  const exits = [];
  const source = parse(
    readFileSync(
      path.join(
        __dirname,
        `../src/views/strategies/config/${list ? 'StrategyPage' : 'StrategyDraftEditor'}.vue`,
      ),
      'utf8',
    ),
  ).descriptor.scriptSetup.content;
  const script = ts.transpileModule(
    source +
      (list
        ? '\nmodule.exports={load,rows,listError,open};'
        : '\nmodule.exports={loadDetail,source,draft,form,save,actionError,setValue,changeMode,reference,validation};'),
    { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 } },
  ).outputText;
  const module = { exports: {} };
  const scope = vue.effectScope();
  scope.run(() =>
    vm.runInNewContext(script, {
      module,
      exports: module.exports,
      defineProps: () => ({
        get strategyId() {
          return route.query.id || '';
        },
        modal: false,
        initialCapability: '',
      }),
      withDefaults: (props) => props,
      defineEmits: () => () => {},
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
        if (name === '/@/utils/strategyParameters') return { parameterIssues: () => [] };
        if (name === '/@/utils/strategyWording') {
          const compiled = ts.transpileModule(
            readFileSync(path.join(__dirname, '../src/utils/strategyWording.ts'), 'utf8'),
            { compilerOptions: { module: ts.ModuleKind.CommonJS } },
          ).outputText;
          const module = { exports: {} };
          vm.runInNewContext(compiled, { module, exports: module.exports });
          return module.exports;
        }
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
  const h = harness({ listStrategies: () => (++calls === 1 ? a.promise : b.promise) }, true);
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
    assert.equal(h.s.draft.value.stages.SELECTION, null);
  } finally {
    h.close();
  }
});

test('persisted construction mode stays fixed while pending templates remain selectable', async () => {
  const h = harness({ getStrategy: async () => strategy('a') });
  try {
    h.route.query = { id: 'a' };
    await settle();
    const before = plain(h.s.draft.value);
    h.s.changeMode('STAGE');
    assert.deepEqual(plain(h.s.draft.value), before);
  } finally {
    h.close();
  }
});

// Admission shares fixed-identity navigation; retain its late-response regression here.
{
  /** Production SFC state regression; real HTTP/SQL/browser coverage is separate. */
  const assert = require('node:assert/strict');
  const { readFileSync } = require('node:fs');
  const path = require('node:path');
  const vm = require('node:vm');
  const { createRequire } = require('node:module');
  const { test } = require('node:test');
  const root = path.resolve(__dirname, '../..');
  const frontendRequire = createRequire(path.join(root, 'frontend/package.json'));
  const ts = frontendRequire('typescript');
  const vue = frontendRequire('vue');
  const { parse } = frontendRequire('@vue/compiler-sfc');
  const deferred = () => {
    let resolve;
    const promise = new Promise((yes) => {
      resolve = yes;
    });
    return { promise, resolve };
  };
  const settle = () => new Promise(setImmediate);

  /** Parent and child share their real detail generation contract, with HTTP held pending. */
  function admissionHarness({ delayedFile = false } = {}) {
    const route = vue.reactive({ query: { code: 'initial', version: '1.0.0' } });
    const scope = vue.effectScope();
    const parentExits = [];
    const childExits = [];
    const sent = [];
    const events = [];
    const callbacks = [];
    const remote = deferred();
    const fileRead = deferred();
    let lists = 0;
    function load(file, exports, exits, api, globals = {}) {
      const source = parse(readFileSync(path.join(root, file), 'utf8')).descriptor.scriptSetup
        .content;
      const script = ts.transpileModule(source + '\nmodule.exports={' + exports + '};', {
        compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
      }).outputText;
      const module = { exports: {} };
      scope.run(() =>
        vm.runInNewContext(script, {
          module,
          exports: module.exports,
          Error,
          Uint8Array,
          crypto: require('node:crypto').webcrypto,
          btoa: (value) => Buffer.from(value, 'binary').toString('base64'),
          ...globals,
          require(name) {
            if (name === 'vue')
              return { ...vue, onMounted() {}, onBeforeUnmount: (fn) => exits.push(fn) };
            if (name === 'vue-router')
              return {
                useRoute: () => route,
                useRouter: () => {
                  const navigate = async ({ path, query }) => {
                    route.path = path;
                    if (JSON.stringify(route.query) !== JSON.stringify(query)) route.query = query;
                    await vue.nextTick();
                  };
                  return { replace: navigate, push: navigate };
                },
              };
            if (name.endsWith('.vue')) return {};
            if (name === '/@/utils/strategyCatalog') {
              const source = readFileSync(
                path.join(root, 'frontend/src/utils/strategyCatalog.ts'),
                'utf8',
              );
              const script = ts.transpileModule(source, {
                compilerOptions: { module: ts.ModuleKind.CommonJS },
              }).outputText;
              const presentation = { exports: {} };
              vm.runInNewContext(script, { module: presentation, exports: presentation.exports });
              return presentation.exports;
            }
            if (name.includes('implementationApi')) return api;
            throw Error('Unexpected import ' + name);
          },
        }),
      );
      return module.exports;
    }
    const parent = load(
      'frontend/src/views/strategies/implementations/StrategyImplementationPage.vue',
      'admitted,openDetail,detailEpoch,saving',
      parentExits,
      {
        getStrategyImplementation: async (identity) => identity,
        queryStrategyImplementations: async () => {
          lists++;
          return { records: [], total: 0 };
        },
      },
    );
    const props = {
      capability: 'key-at-submit',
      get detailEpoch() {
        return parent.detailEpoch.value;
      },
    };
    const child = load(
      'frontend/src/views/strategies/implementations/StrategySourceAdmission.vue',
      'choose,submit,form,error,saving',
      childExits,
      {
        admitStrategySource: (...args) => {
          sent.push(args);
          return remote.promise;
        },
      },
      {
        defineProps: () => props,
        defineEmits: () => (name, item, epoch) => {
          events.push([name, item, epoch]);
          callbacks.push(parent.admitted(item, epoch));
        },
      },
    );
    child.form.implementationCode = 'identity-at-submit';
    child.choose({
      target: {
        files: [
          {
            name: 'source.py',
            size: 3,
            arrayBuffer: () =>
              delayedFile
                ? fileRead.promise
                : Promise.resolve(Uint8Array.of(0xef, 0xbb, 0xbf).buffer),
          },
        ],
      },
    });
    return {
      parent,
      child,
      props,
      route,
      sent,
      events,
      remote,
      fileRead,
      get lists() {
        return lists;
      },
      async waitForRequest() {
        for (let i = 0; i < 100 && !sent.length; i++) await settle();
        assert.equal(sent.length, 1, 'production submit reached admission API');
      },
      async complete() {
        remote.resolve({ implementation: { implementationCode: 'uploaded', version: '1.0.0' } });
        await settle();
        await Promise.all(callbacks);
      },
      unmountChild() {
        childExits.splice(0).forEach((exit) => exit());
      },
      unmountParent() {
        parentExits.splice(0).forEach((exit) => exit());
      },
      close() {
        childExits.splice(0).forEach((exit) => exit());
        parentExits.splice(0).forEach((exit) => exit());
        scope.stop();
      },
    };
  }

  test('same-generation admission navigates to its fixed identity and refreshes the list', async () => {
    const h = admissionHarness();
    try {
      const submitted = h.child.submit();
      await h.waitForRequest();
      await h.complete();
      await submitted;
      assert.equal(h.route.query.code, 'uploaded');
      assert.equal(h.lists, 1);
      assert.equal(h.child.saving.value, false);
    } finally {
      h.close();
    }
  });

  test('late admission preserves a newly selected identity and only refreshes the list', async () => {
    const h = admissionHarness();
    try {
      const submitted = h.child.submit();
      await h.waitForRequest();
      assert.equal(
        h.parent.saving.value,
        false,
        'navigation remains available while the child submits',
      );
      await h.parent.openDetail({ implementationCode: 'new-selection', version: '2.0.0' });
      await h.complete();
      await submitted;
      assert.equal(h.route.query.code, 'new-selection');
      assert.equal(h.route.query.version, '2.0.0');
      assert.equal(h.lists, 1);
    } finally {
      h.close();
    }
  });

  test('unmounted child ignores an admission response already in flight', async () => {
    const h = admissionHarness();
    try {
      const submitted = h.child.submit();
      await h.waitForRequest();
      h.unmountChild();
      await h.complete();
      await submitted;
      assert.equal(h.events.length, 0);
      assert.equal(h.route.query.code, 'initial');
      assert.equal(h.lists, 0);
    } finally {
      h.close();
    }
  });

  test('unmounted parent ignores a late admission callback even if the child remains alive', async () => {
    const h = admissionHarness();
    try {
      const submitted = h.child.submit();
      await h.waitForRequest();
      h.unmountParent();
      await h.complete();
      await submitted;
      assert.equal(h.events.length, 1);
      assert.equal(h.route.query.code, 'initial');
      assert.equal(h.lists, 0);
    } finally {
      h.close();
    }
  });

  test('file-read delay preserves submitted identity, capability, original bytes and generation', async () => {
    const h = admissionHarness({ delayedFile: true });
    try {
      const epoch = h.parent.detailEpoch.value;
      const submitted = h.child.submit();
      h.child.form.implementationCode = 'later-edit';
      h.props.capability = 'later-key';
      await h.parent.openDetail({ implementationCode: 'new-selection', version: '2.0.0' });
      h.fileRead.resolve(Uint8Array.of(0xef, 0xbb, 0xbf).buffer);
      await h.waitForRequest();
      assert.equal(h.sent[0][1].implementationCode, 'identity-at-submit');
      assert.equal(h.sent[0][1].sourceBase64, '77u/');
      assert.equal(h.sent[0][2], 'key-at-submit');
      await h.complete();
      await submitted;
      assert.equal(h.events[0][2], epoch);
      assert.equal(h.route.query.code, 'new-selection');
    } finally {
      h.close();
    }
  });

  test('unmount during file reading prevents a later admission request', async () => {
    const h = admissionHarness({ delayedFile: true });
    try {
      const submitted = h.child.submit();
      h.unmountChild();
      h.fileRead.resolve(Uint8Array.of(0xef, 0xbb, 0xbf).buffer);
      await submitted;
      assert.equal(h.sent.length, 0);
      assert.equal(h.events.length, 0);
    } finally {
      h.close();
    }
  });
}

// Recursive parameter editing shares the strategy draft contract.
{
  /** Production declaration validation and recursive editor transitions; no HTTP or SQL is mocked as integration. */
  const assert = require('node:assert/strict');
  const fs = require('node:fs');
  const vm = require('node:vm');
  const ts = require('typescript');
  const vue = require('vue');
  const { parse } = require('@vue/compiler-sfc');
  const { test } = require('node:test');
  const path = require('node:path');
  const base = path.join(__dirname, '../src/views/strategies/config');
  function compile(source, requireModule, globals = {}) {
    const module = { exports: {} };
    vm.runInNewContext(
      ts.transpileModule(source, {
        compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
      }).outputText,
      { module, exports: module.exports, require: requireModule, ...globals },
    );
    return module.exports;
  }
  const helpers = compile(fs.readFileSync(path.join(__dirname, '../src/utils/strategyParameters.ts'), 'utf8'), () => {
    throw Error('unexpected dependency');
  });
  const definition = (type, rest = {}) => ({
    code: 'value',
    name: 'Value',
    type,
    required: false,
    missingPolicy: 'OMIT',
    ...rest,
  });
  const plain = (value) => JSON.parse(JSON.stringify(value));
  function editor(definition, modelValue) {
    const props = vue.reactive({
      definition,
      modelValue,
      issues: [],
      path: 'test',
      showValidation: true,
    });
    const emitted = [];
    const script = parse(fs.readFileSync(path.join(base, 'StrategyParameterField.vue'), 'utf8'))
      .descriptor.scriptSetup.content;
    const state = compile(
      script +
        '\nmodule.exports={setField,setItem,addItem,removeItem,selectValue,numberValue,objectValue,listValue,defaultHint};',
      (name) => {
        if (name === 'vue') return vue;
        if (name === '/@/utils/strategyWording') return { strategyText: (value) => value };
        if (name === '/@/utils/strategyParameters') return helpers;
        return {};
      },
      {
        defineProps: () => props,
        withDefaults: (value) => value,
        defineEmits: () => (_event, value) => {
          emitted.push(value);
          props.modelValue = value;
        },
      },
    );
    return { ...state, props, emitted };
  }

  test('missing, explicit false/zero/empty values and precise decimal boundaries stay distinct', () => {
    assert.equal(
      helpers.parameterIssues(
        undefined,
        definition('DECIMAL', { required: true, missingPolicy: 'DEFAULT', defaultValue: '0' }),
        'x',
      ).length,
      0,
    );
    assert.equal(
      helpers.parameterIssues(
        undefined,
        definition('STRING', { required: true, missingPolicy: 'REJECT' }),
        'x',
      )[0].missing,
      true,
    );
    for (const [type, value] of [
      ['BOOLEAN', false],
      ['INTEGER', 0],
      ['DECIMAL', '0'],
      ['STRING', ''],
      ['LIST', []],
    ]) {
      const schema = definition(type, type === 'LIST' ? { items: definition('STRING') } : {});
      assert.equal(helpers.parameterIssues(value, schema, 'x').length, 0);
    }
    const decimal = definition('DECIMAL', { min: '-0.000000000000000001', max: '1' });
    assert.equal(helpers.parameterIssues('-0.000000000000000001', decimal, 'x').length, 0);
    assert.equal(helpers.parameterIssues('1.000000000000000001', decimal, 'x')[0].missing, false);
    assert.equal(helpers.parameterIssues('-0.000000000000000002', decimal, 'x')[0].missing, false);
  });

  test('nested required paths and list constraints give actionable feedback without inventing defaults', () => {
    const schema = definition('LIST', {
      minLength: 1,
      maxLength: 2,
      items: definition('OBJECT', {
        fields: [definition('STRING', { code: 'code', required: true, missingPolicy: 'REJECT' })],
      }),
    });
    const issues = helpers.parameterIssues([{}], schema, 'STAGE.items');
    assert.equal(issues[0].path, 'STAGE.items[0].code');
    assert.equal(issues[0].missing, true);
    assert.equal(helpers.parameterIssues([], schema, 'items')[0].missing, false);
    assert.equal(helpers.parameterIssues([{ code: false }], schema, 'items')[0].missing, false);
  });

  test('untouched default containers never emit and the first edit copies all default siblings', () => {
    const original = { first: 'A', second: false };
    const state = editor(
      definition('OBJECT', { missingPolicy: 'DEFAULT', defaultValue: original }),
      undefined,
    );
    assert.equal(state.emitted.length, 0);
    assert.deepEqual(plain(state.objectValue.value), {});
    state.setField('first', 'B');
    assert.deepEqual(plain(state.props.modelValue), { first: 'B', second: false });
    assert.deepEqual(original, { first: 'A', second: false });
    state.setField('first', undefined);
    assert.deepEqual(plain(state.props.modelValue), { second: false });
  });

  test('default lists are read-only hints; edits and deletion preserve explicit empty lists', () => {
    const state = editor(
      definition('LIST', {
        missingPolicy: 'DEFAULT',
        defaultValue: ['SSE', 'SZSE'],
        items: definition('STRING'),
      }),
      undefined,
    );
    assert.deepEqual(plain(state.listValue.value), []);
    assert.equal(state.emitted.length, 0);
    state.addItem();
    assert.deepEqual(plain(state.props.modelValue), ['SSE', 'SZSE', '']);
    state.removeItem(2);
    state.removeItem(1);
    state.removeItem(0);
    assert.deepEqual(plain(state.props.modelValue), []);
  });

  test('clearing boolean/number removes the raw field while false and zero remain explicit', () => {
    const state = editor(definition('BOOLEAN'), undefined);
    state.selectValue(false);
    assert.equal(state.props.modelValue, false);
    state.selectValue('');
    assert.equal(state.props.modelValue, undefined);
    state.numberValue(0);
    assert.equal(state.props.modelValue, 0);
    state.numberValue(undefined);
    assert.equal(state.props.modelValue, undefined);
  });
}
