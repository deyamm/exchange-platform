const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { randomUUID } = require('node:crypto');
const { test } = require('node:test');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const vue = require('vue');
const plain = (v) => JSON.parse(JSON.stringify(v));
const settle = () => new Promise(setImmediate);
const deferred = () => {
    let resolve, reject;
    const promise = new Promise((a, b) => {
        resolve = a;
        reject = b;
    });
    return { promise, resolve, reject };
};
const page = (records) => ({ records, total: records.length });
/** 在隔离 VM 中加载 Vue 脚本和受控依赖，不挂载实际应用。 */
function load(file, dependencies = {}, exposed = '', props = {}, events = []) {
    const source = readFileSync(path.join(__dirname, '..', file), 'utf8');
    const script = file.endsWith('.vue') ? parse(source).descriptor.scriptSetup.content : source;
    const output = ts.transpileModule(`${script}\n${exposed}`, {
        compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
    }).outputText;
    const module = { exports: {} };
    vm.runInNewContext(
        output,
        {
            module,
            exports: module.exports,
            crypto: { randomUUID },
            defineProps: () => props,
            defineEmits:
                () =>
                (...args) =>
                    events.push(args),
            require: (name) => {
                if (name in dependencies) return dependencies[name];
                if (name === 'vue') return { ...vue, onMounted: () => {}, onBeforeUnmount: () => {} };
                if (name === 'element-plus')
                    return { ElMessage: { success() {}, warning() {} }, ElMessageBox: { confirm: async () => {} } };
                if (name === '/@/types/metricAnalysis') return load('src/types/metricAnalysis.ts');
                if (name === '/@/types/alertrule/entity') return load('src/types/alertrule/entity.ts');
                if (name === '/@/types/appmetric/constants') return load('src/types/appmetric/constants.ts');
                if (name === '/@/types/tag') return load('src/types/tag.ts');
                if (name.endsWith('.vue')) return {};
                throw Error(`Unexpected dependency ${name}`);
            },
        },
        { filename: file }
    );
    return module.exports;
}
/** 为组件逻辑场景创建独立响应式作用域，收集事件并提供清理入口。 */
function harness(component, api, props, exposed, extra = {}) {
    const scope = vue.effectScope(),
        events = [],
        p = vue.reactive(props);
    const s = scope.run(() =>
        load(
            `src/views/appconfig/${component}.vue`,
            { '/@/api/tag/tagApi': api, ...extra },
            `module.exports={${exposed}}`,
            p,
            events
        )
    );
    return { s, props: p, events, stop: () => scope.stop() };
}
const tag = { tagCode: 'T', tagName: '行业龙头', targetType: 'STOCK', color: '#409EFF', status: 'ENABLED' };
const target = { targetType: 'STOCK', targetCode: 'A', targetName: '公司A' };

test('manual: deduplicates selection and saves feature/basis separately from tag definition', async () => {
    const calls = [];
    const h = harness(
        'tag/ManualTagDialog',
        { saveManualTags: async (...args) => calls.push(plain(args)) },
        { open: true, tag },
        'select,selected,description,basis,reviewAt,submit'
    );
    try {
        h.s.select(target);
        h.s.select({ ...target });
        assert.equal(h.s.selected.value.length, 1);
        h.s.description.value = '市占率第一';
        h.s.basis.value = '年报';
        await h.s.submit();
        assert.deepEqual(calls, [
            [
                'T',
                {
                    targets: [{ targetType: 'STOCK', targetCode: 'A' }],
                    featureDescription: '市占率第一',
                    judgementBasis: '年报',
                    reviewAt: null,
                },
            ],
        ]);
        assert.ok(h.events.some((e) => e[0] === 'success'));
    } finally {
        h.stop();
    }
});
test('manual: failed save keeps values and stale save cannot close a reopened session', async () => {
    const pending = deferred();
    const h = harness(
        'tag/ManualTagDialog',
        { saveManualTags: () => pending.promise },
        { open: true, tag, target },
        'submit,selected,description,saving'
    );
    try {
        h.s.description.value = '保留';
        const save = h.s.submit();
        await settle();
        h.props.open = false;
        h.props.open = true;
        pending.resolve();
        await save;
        assert.equal(h.events.length, 0);
        assert.equal(h.s.saving.value, false);
        assert.equal(h.s.selected.value[0].targetCode, 'A');
    } finally {
        h.stop();
    }
    const failed = harness(
        'tag/ManualTagDialog',
        {
            saveManualTags: async () => {
                throw Error('fixture');
            },
        },
        { open: true, tag, target },
        'submit,description,selected'
    );
    try {
        failed.s.description.value = '保留';
        await failed.s.submit();
        assert.equal(failed.s.description.value, '保留');
        assert.equal(failed.s.selected.value.length, 1);
        assert.equal(failed.events.length, 0);
    } finally {
        failed.stop();
    }
});
test('manual: selection is bounded at 200', () => {
    const h = harness('tag/ManualTagDialog', {}, { open: true, tag }, 'select,selected');
    try {
        for (let i = 0; i < 201; i++) h.s.select({ ...target, targetCode: String(i) });
        assert.equal(h.s.selected.value.length, 200);
    } finally {
        h.stop();
    }
});
test('rule editor: tag-only output and optimistic version are sent with full condition', async () => {
    const calls = [];
    const definition = {
        ruleCode: 'R',
        ruleName: '成长',
        ruleType: 'METRIC',
        metricCode: 'M',
        targetType: 'STOCK',
        status: 'ENABLED',
        configVersion: 8,
        notificationEnabled: false,
        outputTags: [{ tagCode: 'T', tagName: '高成长' }],
        condition: {
            id: 'c',
            left: { id: 'm', metricCode: 'M', aggregation: { method: 'NONE' } },
            operator: 'GT',
            right: { kind: 'CONSTANT', value: '20' },
            observation: { mode: 'ALL', window: { unit: 'YEAR', basis: 'REPORT_PERIOD', length: 3 } },
        },
    };
    const h = harness(
        'alertrule/AlertRuleEditorDialog',
        {},
        { open: true, formData: definition },
        'submit,maintainTag,notificationEnabled,tagCode',
        {
            '/@/api/alertrule/alertRuleApi': { saveOrUpdateAlertRule: async (q) => calls.push(plain(q)) },
        }
    );
    try {
        await h.s.submit();
        assert.equal(calls[0].notificationEnabled, false);
        assert.deepEqual(calls[0].tagCodes, ['T']);
        assert.equal(calls[0].expectedConfigVersion, 8);
        assert.deepEqual(calls[0].condition, definition.condition);
        h.s.maintainTag.value = false;
        await h.s.submit();
        assert.equal(calls.length, 1);
    } finally {
        h.stop();
    }
});
test('rule editor: reopening new rule clears previous output and version; same-type metric retains preselected tag', () => {
    const h = harness(
        'alertrule/AlertRuleEditorDialog',
        {},
        {
            open: true,
            formData: {
                ruleCode: 'R',
                ruleName: '旧规则',
                ruleType: 'METRIC',
                notificationEnabled: false,
                configVersion: 9,
                outputTags: [{ tagCode: 'T', tagName: '成长' }],
            },
        },
        'form,tagCode,maintainTag,notificationEnabled,selectMetric',
        { '/@/api/alertrule/alertRuleApi': {} }
    );
    try {
        h.props.open = false;
        h.props.formData = undefined;
        h.props.open = true;
        assert.equal(h.s.notificationEnabled.value, true);
        assert.equal(h.s.maintainTag.value, false);
        assert.equal(h.s.form.configVersion, undefined);
        h.props.open = false;
        h.props.formData = {
            ruleCode: '',
            ruleName: '',
            ruleType: 'METRIC',
            targetType: 'STOCK',
            outputTags: [{ tagCode: 'T', tagName: '成长' }],
        };
        h.props.open = true;
        h.s.selectMetric(['M'], [{ metricCode: 'M', targetType: 'STOCK' }]);
        assert.equal(h.s.tagCode.value, 'T');
        h.s.selectMetric(['I'], [{ metricCode: 'I', targetType: 'INDEX' }]);
        assert.equal(h.s.tagCode.value, '');
    } finally {
        h.stop();
    }
});
test('target sources: late responses and evidence cannot cross target/dialog sessions', async () => {
    const requests = [],
        evidence = deferred();
    const h = harness(
        'tag/TagTargetsDialog',
        {
            queryTagTargets: async () => page([]),
            queryTagSources: () => {
                const r = deferred();
                requests.push(r);
                return r.promise;
            },
            getTagEvidence: () => evidence.promise,
        },
        { open: true, tag },
        'showSources,sources,target,evidence,proof,evidenceOpen'
    );
    try {
        h.s.showSources(target);
        h.s.showSources({ ...target, targetCode: 'B' });
        requests[1].resolve(page([{ id: 2, sourceType: 'MANUAL' }]));
        await settle();
        requests[0].resolve(page([{ id: 1, sourceType: 'RULE' }]));
        await settle();
        assert.equal(h.s.sources.value[0].id, 2);
        const operation = h.s.evidence({ id: 2 });
        h.props.open = false;
        evidence.resolve({ latestAttempt: {} });
        await operation;
        assert.equal(h.s.evidenceOpen.value, false);
        assert.deepEqual(plain(h.s.proof.value), {});
    } finally {
        h.stop();
    }
});
test('target sources: manual removal uses full target identity and refreshes only after success', async () => {
    const calls = [];
    const h = harness(
        'tag/TagTargetsDialog',
        {
            queryTagTargets: async () => page([]),
            queryTagSources: async () => page([]),
            removeManualTag: async (...args) => calls.push(plain(args)),
        },
        { open: true, tag },
        'showSources,remove'
    );
    try {
        h.s.showSources(target);
        await settle();
        await h.s.remove({ sourceType: 'RULE' });
        assert.equal(calls.length, 0);
        await h.s.remove({ sourceType: 'MANUAL' });
        assert.deepEqual(calls, [['T', target]]);
        assert.ok(h.events.some((e) => e[0] === 'changed'));
    } finally {
        h.stop();
    }
});
test('tag API URL-encodes codes and scopes deletion to manual source', async () => {
    const calls = [];
    const http = {
        get: async (...args) => calls.push(['get', ...plain(args)]),
        post: async (...args) => calls.push(['post', ...plain(args)]),
        delete: async (...args) => calls.push(['delete', ...plain(args)]),
    };
    const api = load('src/api/tag/tagApi.ts', { '/@/utils/http': { default: http, __esModule: true } });
    await api.removeManualTag('a/b', { targetType: 'INDEX', targetCode: 'x/y' });
    assert.deepEqual(calls[0], [
        'delete',
        '/api/v1/analytics/tags/a%2Fb/manual-targets/x%2Fy',
        { params: { targetType: 'INDEX' } },
    ]);
});
