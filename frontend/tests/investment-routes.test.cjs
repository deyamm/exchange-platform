/** Navigation and source-path checks only; no business services are exercised. */
const assert = require('node:assert/strict');
const { existsSync, readFileSync, readdirSync, statSync } = require('node:fs');
const path = require('node:path');
const { test } = require('node:test');
const vm = require('node:vm');
const ts = require('typescript');
const { parse } = require('@vue/compiler-sfc');
const { createRouter, createMemoryHistory } = require('vue-router');

const src = path.resolve(__dirname, '../src');

/** Keep the production records and redirects, substituting only lazy component loading. */
function routes() {
  const source = readFileSync(path.join(src, 'router/route.ts'), 'utf8').replace(
    /import\((['"])(.*?)\1\)/g,
    'Promise.resolve({ default: {} })',
  );
  const module = { exports: {} };
  vm.runInNewContext(
    ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText,
    { module, exports: module.exports },
  );
  return module.exports.dynamicRoutes;
}

/** Exercise the same flattening functions used by frontEnd.ts to install menu routes. */
function installedRoutes() {
  const source = readFileSync(path.join(src, 'router/index.ts'), 'utf8');
  const ast = ts.createSourceFile('index.ts', source, ts.ScriptTarget.Latest, true);
  const functions = ast.statements
    .filter(
      (node) =>
        ts.isFunctionDeclaration(node) &&
        ['formatFlatteningRoutes', 'formatTwoStageRoutes'].includes(node.name?.text),
    )
    .map((node) => node.getText(ast))
    .join('\n');
  const module = { exports: {} };
  vm.runInNewContext(
    ts.transpileModule(functions, { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText,
    { module, exports: module.exports, pinia: {}, useKeepALiveNames: () => ({ setCacheKeepAlive() {} }) },
  );
  return module.exports.formatTwoStageRoutes(module.exports.formatFlatteningRoutes(routes()));
}

test('investment menus have four domain entries and the requested second-level pages', () => {
  const domains = routes()[0].children;
  const expected = [
    ['/backtest', '回测管理', ['回测任务', '回测结果']],
    ['/strategies', '投资策略管理', ['策略配置', '策略运行与决策', '策略模板', '策略实现']],
    ['/account', '账户与持仓管理', ['模拟账户', '多账户汇总']],
    ['/portfolio', '资产组合管理', []],
  ];
  for (const [url, title, pages] of expected) {
    const record = domains.find((item) => item.path === url);
    assert.equal(record.meta.title, title);
    assert.equal(record.meta.isHide, false);
    assert.deepEqual(
      Array.from(record.children || []).filter((item) => !item.meta.isHide).map((item) => item.meta.title),
      pages,
    );
    for (const child of record.children || []) {
      assert.ok(child.path.startsWith(`${record.path}/`), child.path);
    }
  }
  assert.equal(domains.find((item) => item.name === 'portfolioDetail').meta.isHide, true);
});

for (const [mode, factory] of [['nested', routes], ['installed', installedRoutes]]) {
  test(`${mode} domain redirects retain old bookmark queries and hashes`, async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: factory() });
    for (const [from, to, name] of [
      ['/backtest', '/backtest/tasks', 'backtestTasks'],
      ['/strategies', '/strategies/config', 'strategies'],
      ['/account', '/account/simulation', 'account'],
      ['/backtest-tasks', '/backtest/tasks', 'backtestTasks'],
      ['/backtest-results', '/backtest/results', 'backtestResults'],
      ['/strategy-runtime', '/strategies/runtime', 'strategyRuntime'],
      ['/strategy-runtime/detail', '/strategies/runtime/detail', 'strategyRuntimeDetail'],
      ['/strategy-templates', '/strategies/templates', 'strategyTemplates'],
      ['/strategy-templates/detail', '/strategies/templates/detail', 'strategyTemplateDetail'],
      ['/strategy-implementations', '/strategies/implementations', 'strategyImplementations'],
      ['/strategy-implementations/detail', '/strategies/implementations/detail', 'strategyImplementationDetail'],
      ['/account-summary', '/account/summary', 'accountSummary'],
      ['/strategies/draft', '/strategies/config/draft', 'strategyDraft'],
      ['/account/H1', '/account/simulation/H1', 'accountDetail'],
    ]) {
      await router.push({ path: from, query: { id: 'S1', account: 'H1', pageNo: '2' }, hash: '#saved' });
      assert.equal(router.currentRoute.value.path, to);
      assert.equal(router.currentRoute.value.name, name);
      assert.deepEqual(router.currentRoute.value.query, { id: 'S1', account: 'H1', pageNo: '2' });
      assert.equal(router.currentRoute.value.hash, '#saved');
    }
  });

  test(`${mode} list, draft and detail links retain their route identities`, async () => {
    const router = createRouter({ history: createMemoryHistory(), routes: factory() });
    const destinations = {
      '/backtest/tasks': 'backtestTasks',
      '/backtest/results': 'backtestResults',
      '/strategies/config': 'strategies',
      '/strategies/config/draft': 'strategyDraft',
      '/strategies/runtime': 'strategyRuntime',
      '/strategies/runtime/detail': 'strategyRuntimeDetail',
      '/strategies/templates': 'strategyTemplates',
      '/strategies/templates/detail': 'strategyTemplateDetail',
      '/strategies/implementations': 'strategyImplementations',
      '/strategies/implementations/detail': 'strategyImplementationDetail',
      '/account/simulation': 'account',
      '/account/simulation/H1': 'accountDetail',
      '/account/summary': 'accountSummary',
      '/portfolio': 'portfolio',
      '/portfolio/ACCOUNT:H1': 'portfolioDetail',
    };
    for (const [url, name] of Object.entries(destinations)) {
      await router.push({ path: url, query: { id: 'fixed-id', version: '1.0' } });
      assert.equal(router.currentRoute.value.name, name, url);
      assert.equal(router.currentRoute.value.query.id, 'fixed-id');
      const location = router.resolve({ name, params: router.currentRoute.value.params });
      assert.equal(location.path, url);
    }
  });
}

/** Resolve both runtime and type imports, including external scoped SFC styles. */
function verifyReferences(file, visited) {
  if (visited.has(file)) return;
  visited.add(file);
  let source = readFileSync(file, 'utf8');
  if (file.endsWith('.vue')) {
    const { descriptor, errors } = parse(source, { filename: file });
    assert.equal(errors.length, 0, file);
    source = [descriptor.script?.content, descriptor.scriptSetup?.content].filter(Boolean).join('\n');
    for (const style of descriptor.styles) {
      if (style.src) resolveReference(file, style.src, visited);
    }
  }
  const imports = ts.preProcessFile(source, true, true).importedFiles;
  for (const item of imports) resolveReference(file, item.fileName, visited);
}

function resolveReference(file, reference, visited) {
  if (!reference.startsWith('.') && !reference.startsWith('/@/')) return;
  const base = reference.startsWith('/@/')
    ? path.join(src, reference.slice(3))
    : path.resolve(path.dirname(file), reference);
  const resolved = [base, `${base}.ts`, `${base}.d.ts`, path.join(base, 'index.ts')]
    .find((candidate) => existsSync(candidate) && !statSync(candidate).isDirectory());
  assert.ok(resolved, `${path.relative(src, file)} -> ${reference}`);
  if (/\.(vue|ts)$/.test(resolved)) verifyReferences(resolved, visited);
}

test('relocated investment views contain only Vue files and all imports and styles resolve', () => {
  const visited = new Set();
  function walk(folder) {
    for (const entry of readdirSync(folder, { withFileTypes: true })) {
      const file = path.join(folder, entry.name);
      if (entry.isDirectory()) walk(file);
      else {
        assert.ok(file.endsWith('.vue'), file);
        verifyReferences(file, visited);
      }
    }
  }
  for (const domain of ['backtest', 'strategies', 'account', 'portfolio']) {
    walk(path.join(src, 'views', domain));
  }
  const routeSource = readFileSync(path.join(src, 'router/route.ts'), 'utf8');
  for (const match of routeSource.matchAll(/import\(['"]([^'"]*\/views\/(?:backtest|strategies|account|portfolio)\/[^'"]+)['"]\)/g)) {
    resolveReference(path.join(src, 'router/route.ts'), match[1], visited);
  }
});
