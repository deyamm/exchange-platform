const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { randomUUID } = require('node:crypto');
const { test } = require('node:test');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const vue = require('vue');
const settle = () => new Promise(setImmediate);
const plain = (value) => JSON.parse(JSON.stringify(value));
const deferred = () => {
    let resolve, reject;
    const promise = new Promise((yes, no) => {
        resolve = yes;
        reject = no;
    });
    return { promise, resolve, reject };
};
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
            withDefaults: (value, defaults) => {
                for (const key of Object.keys(defaults))
                    if (value[key] === undefined)
                        value[key] = typeof defaults[key] === 'function' ? defaults[key]() : defaults[key];
                return value;
            },
            defineEmits:
                () =>
                (...args) =>
                    events.push(args),
            require: (name) => {
                if (name in dependencies) return dependencies[name];
                if (name === 'vue') return { ...vue, onMounted: () => {}, onBeforeUnmount: () => {} };
                if (name === 'element-plus')
                    return {
                        ElMessage: { success() {}, warning() {}, error() {} },
                        ElMessageBox: { confirm: async () => {} },
                    };
                if (name === '/@/types/metricAnalysis') return load('src/types/metricAnalysis.ts');
                if (name === '/@/types/alertrule/entity') return load('src/types/alertrule/entity.ts');
                if (name === '/@/types/appmetric/constants') return load('src/types/appmetric/constants.ts');
                if (name.endsWith('.vue')) return {};
                throw new Error(`Unexpected dependency: ${name}`);
            },
        },
        { filename: file }
    );
    return module.exports;
}
function harness(component, api, props, exposed) {
    const scope = vue.effectScope(),
        events = [];
    const reactiveProps = vue.reactive(props);
    const s = scope.run(() =>
        load(
            `src/views/appconfig/alertrule/${component}.vue`,
            { '/@/api/alertrule/alertRuleApi': api },
            `module.exports = { ${exposed} };`,
            reactiveProps,
            events
        )
    );
    return { s, props: reactiveProps, events, stop: () => scope.stop() };
}
const definition = {
    ruleCode: 'R',
    ruleName: '规则',
    ruleType: 'METRIC',
    metricCode: 'M301',
    metricName: '第301个指标',
    targetType: 'INDEX',
    metricCategory: 'FINANCE',
    unit: '%',
    condition: {
        id: 'c',
        left: { id: 'e', metricCode: 'M301', aggregation: { method: 'NONE' } },
        operator: 'GT',
        right: { kind: 'CONSTANT', value: '10' },
    },
    status: 'ENABLED',
    metricAvailable: true,
    targetCount: 2,
};
const page = (records, total = records.length) => ({ records, total, pageNo: 1, pageSize: 20 });

test('editor: existing metrics beyond the catalog page display immediately and save only the definition', async () => {
    const saves = [];
    const h = harness(
        'AlertRuleEditorDialog',
        { saveOrUpdateAlertRule: async (value) => saves.push(plain(value)) },
        { open: true, formData: definition },
        'form, selectedMetric, categoryText, typeText, submit, selectMetric'
    );
    try {
        assert.equal(h.s.selectedMetric.value.metricName, '第301个指标');
        assert.equal(h.s.categoryText.value, '财务');
        assert.equal(h.s.typeText.value, '指数');
        await h.s.submit();
        assert.deepEqual(saves[0], {
            ruleCode: 'R',
            ruleName: '规则',
            ruleType: 'METRIC',
            metricCode: 'M301',
            condition: definition.condition,
            status: 'ENABLED',
            description: '',
            notificationEnabled: true,
            tagCodes: [],
        });
        for (const field of ['targetCode', 'targetType', 'effectiveStartTime', 'effectiveEndTime', 'metricCategory'])
            assert.equal(field in saves[0], false);
    } finally {
        h.stop();
    }
});

test('editor: metric selection determines inherited metadata and closing invalidates old save completion', async () => {
    const pending = deferred();
    const h = harness(
        'AlertRuleEditorDialog',
        { saveOrUpdateAlertRule: () => pending.promise },
        { open: true, formData: definition },
        'form, selectedMetric, typeText, submit, selectMetric, saving'
    );
    try {
        h.s.selectMetric(
            ['S'],
            [{ metricCode: 'S', metricName: '股价', metricCategory: 'MARKET', targetType: 'STOCK', unit: '元' }]
        );
        assert.equal(h.s.typeText.value, '股票');
        const save = h.s.submit();
        await settle();
        h.props.open = false;
        h.props.formData = { ...definition, ruleCode: 'NEXT' };
        h.props.open = true;
        pending.resolve();
        await save;
        assert.equal(
            h.events.some((event) => event[0] === 'success'),
            false
        );
        assert.equal(h.s.saving.value, false);
    } finally {
        h.stop();
    }
});

test('target management: cleared selection and switching rules cannot submit an old target', async () => {
    const added = [];
    const h = harness(
        'AlertRuleTargetsDialog',
        { addAlertRuleTarget: async (...args) => added.push(plain(args)) },
        { open: true, rule: definition },
        'selectedTarget, canAdd, addTarget'
    );
    try {
        h.s.selectedTarget.value = { targetType: 'INDEX', targetCode: 'A', targetName: 'A' };
        assert.equal(h.s.canAdd.value, true);
        h.s.selectedTarget.value = null;
        await h.s.addTarget();
        assert.equal(added.length, 0);
        h.s.selectedTarget.value = { targetType: 'INDEX', targetCode: 'A', targetName: 'A' };
        h.props.rule = { ...definition, ruleCode: 'NEXT' };
        assert.equal(h.s.canAdd.value, false);
        await h.s.addTarget();
        assert.equal(added.length, 0);
        h.s.selectedTarget.value = { targetType: 'STOCK', targetCode: 'A', targetName: 'A' };
        assert.equal(h.s.canAdd.value, false);
    } finally {
        h.stop();
    }
});

test('target management: old add completion cannot clear a new rule selection', async () => {
    const pending = deferred();
    const h = harness(
        'AlertRuleTargetsDialog',
        { addAlertRuleTarget: () => pending.promise },
        { open: true, rule: definition },
        'selectedTarget, addTarget, revision'
    );
    try {
        h.s.selectedTarget.value = { targetType: 'INDEX', targetCode: 'A', targetName: 'A' };
        const add = h.s.addTarget();
        h.props.rule = { ...definition, ruleCode: 'NEXT' };
        h.s.selectedTarget.value = { targetType: 'INDEX', targetCode: 'B', targetName: 'B' };
        pending.resolve();
        await add;
        assert.equal(h.s.selectedTarget.value.targetCode, 'B');
        assert.equal(h.s.revision.value, 0);
        assert.equal(h.events.length, 0);
    } finally {
        h.stop();
    }
});

test('target list: failed removal keeps the tag; success removes only the selected binding and clamps the last page', async () => {
    let fail = true;
    const a = { id: 1, targetType: 'STOCK', targetCode: 'A', targetName: 'A' },
        b = { id: 2, targetType: 'STOCK', targetCode: 'B', targetName: 'B' };
    let rows = [a, b];
    const deletes = [];
    const h = harness(
        'AlertRuleTargetList',
        {
            queryAlertRuleTargets: async () => page(rows),
            removeAlertRuleTarget: async (...args) => {
                deletes.push(args);
                if (fail) throw Error('network');
                rows = [b];
                return 1;
            },
        },
        { ruleCode: 'R' },
        'targets, removeTarget, loadTargets, pageNo, deleting'
    );
    try {
        await h.s.loadTargets();
        await h.s.removeTarget(a);
        assert.deepEqual(plain(h.s.targets.value), [a, b]);
        assert.equal(h.s.deleting.value, false);
        fail = false;
        h.s.pageNo.value = 2;
        await h.s.removeTarget(a);
        assert.deepEqual(plain(h.s.targets.value), [b]);
        assert.equal(h.s.pageNo.value, 1);
        assert.deepEqual(deletes[0], ['R', 'STOCK', 'A']);
    } finally {
        h.stop();
    }
});

test('target list: a response from the old rule cannot replace the current list', async () => {
    const pending = [];
    const h = harness(
        'AlertRuleTargetList',
        {
            queryAlertRuleTargets: () => {
                const p = deferred();
                pending.push(p);
                return p.promise;
            },
        },
        { ruleCode: 'OLD' },
        'targets'
    );
    try {
        h.props.ruleCode = 'NEW';
        pending[1].resolve(page([{ id: 2, targetCode: 'NEW' }]));
        await settle();
        pending[0].resolve(page([{ id: 1, targetCode: 'OLD' }]));
        await settle();
        assert.equal(h.s.targets.value[0].targetCode, 'NEW');
    } finally {
        h.stop();
    }
});

for (const type of ['STOCK', 'INDEX'])
    test(`binding dialog: ${type} uses server type/category filtering and pages past 200`, async () => {
        const calls = [];
        const h = harness(
            'AlertRuleBindingDialog',
            {
                queryAlertRulePage: async (query) => {
                    calls.push(plain(query));
                    return page([{ ...definition, targetType: type }], 245);
                },
            },
            { open: true, targetType: type, targetCode: 'A' },
            'category, pageNo, total, loadRules, records'
        );
        try {
            await settle();
            h.s.category.value = 'FINANCE';
            await settle();
            h.s.pageNo.value = 12;
            await settle();
            await settle();
            assert.deepEqual(calls.at(-1), {
                selectable: true,
                targetType: type,
                bindingTargetCode: 'A',
                metricCategory: 'FINANCE',
                keyword: '',
                pageNo: 12,
                pageSize: 20,
            });
            assert.equal(h.s.total.value, 245);
            h.s.category.value = 'MARKET';
            assert.equal(h.s.pageNo.value, 1);
        } finally {
            h.stop();
        }
    });

test('binding dialog: stale query/add results after target switch or close cannot affect a new session', async () => {
    const pending = [],
        add = deferred();
    const h = harness(
        'AlertRuleBindingDialog',
        {
            queryAlertRulePage: () => {
                const p = deferred();
                pending.push(p);
                return p.promise;
            },
            addAlertRuleTarget: () => add.promise,
        },
        { open: true, targetType: 'STOCK', targetCode: 'A' },
        'records, loadRules, bind, loading, pending'
    );
    try {
        pending[0].resolve(page([{ ...definition, boundToTarget: false }]));
        await settle();
        const operation = h.s.bind(h.s.records.value[0]);
        h.props.targetCode = 'B';
        await settle();
        pending[1].resolve(page([{ ...definition, ruleCode: 'B' }]));
        await settle();
        add.resolve();
        await operation;
        assert.equal(h.s.records.value[0].ruleCode, 'B');
        assert.equal(h.events.length, 0);
        const stale = h.s.loadRules();
        h.props.open = false;
        await settle();
        pending[2].resolve(page([{ ruleCode: 'STALE' }]));
        await stale;
        assert.equal(h.s.records.value.length, 0);
    } finally {
        h.stop();
    }
});

test('binding dialog: already bound rows cannot be resubmitted and successful adds reload bound state without evaluating', async () => {
    const added = [];
    const h = harness(
        'AlertRuleBindingDialog',
        {
            queryAlertRulePage: async () => page([{ ...definition, boundToTarget: added.length > 0 }]),
            addAlertRuleTarget: async (...args) => added.push(plain(args)),
        },
        { open: true, targetType: 'INDEX', targetCode: 'A' },
        'records, bind, loadRules'
    );
    try {
        await h.s.loadRules();
        await h.s.bind({ ...definition, boundToTarget: true });
        assert.equal(added.length, 0);
        await h.s.bind(h.s.records.value[0]);
        assert.equal(added.length, 1);
        assert.equal(h.s.records.value[0].boundToTarget, true);
        await h.s.bind(h.s.records.value[0]);
        assert.equal(added.length, 1);
        assert.deepEqual(added[0], ['R', { targetType: 'INDEX', targetCode: 'A' }]);
    } finally {
        h.stop();
    }
});

test('shared selector API: original type, category, numeric filtering, paging and unit behavior remain intact', async () => {
    const calls = [];
    const api = load('src/api/commonSelectorApi.ts', {
        '/@/api/masterdata/masterDataApi': {},
        '/@/api/watchtarget/watchTargetApi': {},
        '/@/api/appmetric/appMetricApi': {
            queryAppMetricPage: async (query) => {
                calls.push(plain(query));
                return page(
                    [
                        {
                            metricCode: 'M',
                            metricName: '指标',
                            metricCategory: 'MARKET',
                            targetType: 'INDEX',
                            fieldType: 'DECIMAL',
                            unit: '%',
                        },
                        { metricCode: 'TEXT', fieldType: 'STRING', targetType: 'INDEX' },
                    ],
                    201
                );
            },
        },
    });
    const result = await api.querySelectableMetrics({
        targetType: 'INDEX',
        metricCategory: 'MARKET',
        keyword: 'M',
        pageNo: 3,
        pageSize: 20,
        allowedValueTypes: ['DECIMAL'],
    });
    assert.deepEqual(calls[0], {
        targetType: 'INDEX',
        metricCategory: 'MARKET',
        keyword: 'M',
        status: 'ENABLED',
        pageNo: 3,
        pageSize: 20,
    });
    assert.deepEqual(plain(result.records), [
        {
            metricCode: 'M',
            metricName: '指标',
            metricCategory: 'MARKET',
            targetType: 'INDEX',
            valueType: 'DECIMAL',
            unit: '%',
        },
    ]);
    assert.equal(result.total, 201);
    await api.querySelectableMetrics({});
    assert.equal(calls[1].targetType, undefined);
});

test('shared MetricSelector: fixed-type callers retain type constraint; optional type supports stock/index selection', async () => {
    const calls = [],
        props = vue.reactive({
            open: true,
            targetType: 'INDEX',
            selectionMode: 'MULTIPLE',
            selectedMetricCodes: ['M'],
            allowedValueTypes: [],
        });
    const scope = vue.effectScope();
    try {
        const s = scope.run(() =>
            load(
                'src/components/common/MetricSelector.vue',
                {
                    '/@/api/commonSelectorApi': {
                        querySelectableMetrics: async (q) => {
                            calls.push(plain(q));
                            return page([]);
                        },
                    },
                },
                'module.exports = { loadMetrics, selectedCodes };',
                props
            )
        );
        await s.loadMetrics();
        assert.equal(calls.at(-1).targetType, 'INDEX');
        assert.deepEqual([...s.selectedCodes.value], ['M']);
        props.targetType = undefined;
        await settle();
        await s.loadMetrics();
        assert.equal(calls.at(-1).targetType, undefined);
        props.targetType = 'STOCK';
        await settle();
        await s.loadMetrics();
        assert.equal(calls.at(-1).targetType, 'STOCK');
    } finally {
        scope.stop();
    }
});

test('detail entrypoints mount the binding dialog and close it when changing the route/target', () => {
    for (const file of ['targetdetail/TargetDetailPage.vue', 'indexdetail/IndexDetailPage.vue']) {
        const source = readFileSync(path.join(__dirname, '../src/views/appdisplay', file), 'utf8');
        assert.match(source, /<AlertRuleBindingDialog/);
        assert.doesNotMatch(source, /AlertRuleEditorDialog/);
        assert.match(source, /onBeforeRouteLeave\(\(\) => \{ alertDialogVisible.value = false \}\)/);
        assert.match(source, /async function handleSearch\(\): Promise<void> \{\s+alertDialogVisible.value = false/);
    }
});
