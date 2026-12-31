/** Chrome→Vite→Gateway→research reads original S evidence and real H feedback. */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('原运行两模式/综合/异常、记录编号刷新、分页筛选及受信控制边界', { timeout: 90000 }, async () => {
  const gateway = process.env.STRATEGY_GATEWAY_URL;
  const frontendPort = Number(process.env.STRATEGY_FRONTEND_PORT);
  const ids = process.env.STRATEGY_ORIGINAL_IDS.split(',');
  const failedRun = process.env.STRATEGY_FAILED_RUN;
  const failedEvent = process.env.STRATEGY_FAILED_EVENT;
  const controlInstance = process.env.STRATEGY_CONTROL_INSTANCE;
  const historicalExecution = process.env.STRATEGY_H_EXECUTION;
  assert.ok(
    gateway && frontendPort && ids.length === (historicalExecution ? 1 : 3),
    '由隔离Java用例提供Gateway配置',
  );
  const frontend = path.resolve(__dirname, '..');
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 's03-browser-'));
  const entry = path.join(directory, 'entry.js');
  await fs.writeFile(
    entry,
    `import {createApp} from 'vue';import {createRouter,createWebHistory} from 'vue-router';import ElementPlus from 'element-plus';import 'element-plus/dist/index.css';import RuntimePage from '${frontend}/src/views/strategies/runtime/StrategyRuntimePage.vue';import RuntimeDetailPage from '${frontend}/src/views/strategies/runtime/StrategyRuntimeDetailPage.vue';import ImplementationPage from '${frontend}/src/views/strategies/implementations/StrategyImplementationPage.vue';import ImplementationDetailPage from '${frontend}/src/views/strategies/implementations/StrategyImplementationDetailPage.vue';const Page=new URLSearchParams(location.search).get('page')==='implementation'?ImplementationPage:RuntimePage;const router=createRouter({history:createWebHistory(),routes:[{path:'/strategies/runtime/detail',component:RuntimeDetailPage},{path:'/strategies/runtime',component:RuntimePage},{path:'/strategies/implementations',component:ImplementationPage},{path:'/strategies/implementations/detail',component:ImplementationDetailPage},{path:'/:pathMatch(.*)*',component:Page}]});createApp({template:'<router-view />'}).use(ElementPlus).use(router).mount('#app');`,
  );
  let server;
  let chrome;
  let ws;
  try {
    const { createServer, loadConfigFromFile } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    server = await createServer({
      configFile: false,
      root: frontend,
      logLevel: 'error',
      plugins: [
        vue(),
        {
          name: 's03-test-page',
          configureServer(vite) {
            vite.middlewares.use((req, res, next) => {
              if (
                !req.url.startsWith('/__strategy_test.html') &&
                !req.url.startsWith('/strategies/implementations') &&
                !req.url.startsWith('/strategies/runtime')
              )
                return next();
              res.setHeader('Content-Type', 'text/html');
              res.end(
                `<html><body><div id="app"></div><script type="module" src="/@fs${entry}"></script></body></html>`,
              );
            });
          },
        },
      ],
      resolve: {
        alias: [
          { find: '/@', replacement: path.join(frontend, 'src') },
          { find: 'vue-router', replacement: path.join(frontend, 'node_modules/vue-router') },
          {
            find: 'vue',
            replacement: path.join(frontend, 'node_modules/vue/dist/vue.esm-bundler.js'),
          },
          { find: 'element-plus', replacement: path.join(frontend, 'node_modules/element-plus') },
        ],
      },
      server: {
        host: '127.0.0.1',
        port: frontendPort,
        strictPort: true,
        fs: { allow: [frontend, directory] },
        proxy: { '/api': { target: gateway, changeOrigin: true } },
      },
    });
    if (process.env.STRATEGY_D7_APP_SPEC) {
      await server.close();
      const loaded = await loadConfigFromFile(
        { command: 'serve', mode: 'development' },
        path.join(frontend, 'vite.config.ts'),
        frontend,
      );
      // Load production main/App/router/layout/menu; only the isolated Gateway address changes.
      server = await createServer({
        ...loaded.config,
        configFile: false,
        root: frontend,
        logLevel: 'error',
        server: {
          ...loaded.config.server,
          host: '127.0.0.1',
          port: frontendPort,
          strictPort: true,
          open: false,
          proxy: { '/api': { target: gateway, changeOrigin: true } },
        },
      });
    }
    await server.listen();
    chrome = spawn(
      process.env.CHROME_BIN || '/opt/google/chrome/chrome',
      [
        '--headless=new',
        '--no-sandbox',
        '--disable-dev-shm-usage',
        '--disable-gpu',
        '--remote-debugging-port=0',
        `--user-data-dir=${directory}/profile`,
        'about:blank',
      ],
      { stdio: 'ignore' },
    );
    let debugPort;
    for (let i = 0; i < 100; i++) {
      try {
        debugPort = (await fs.readFile(`${directory}/profile/DevToolsActivePort`, 'utf8')).split(
          '\n',
        )[0];
        break;
      } catch {
        await pause(100);
      }
    }
    assert.ok(debugPort, 'Chrome starts');
    const tabs = await (await fetch(`http://127.0.0.1:${debugPort}/json/list`)).json();
    ws = new WebSocket(tabs.find((tab) => tab.type === 'page').webSocketDebuggerUrl);
    await once(ws, 'open');
    let serial = 0;
    const pending = new Map();
    ws.addEventListener('message', (event) => {
      const message = JSON.parse(event.data);
      if (!message.id) return;
      const item = pending.get(message.id);
      pending.delete(message.id);
      if (message.error) item.reject(Error(JSON.stringify(message.error)));
      else item.resolve(message.result);
    });
    const call = (method, params = {}) =>
      new Promise((resolve, reject) => {
        const id = ++serial;
        pending.set(id, { resolve, reject });
        ws.send(JSON.stringify({ id, method, params }));
      });
    const evaluate = async (expression) => {
      const result = await call('Runtime.evaluate', {
        expression,
        returnByValue: true,
        awaitPromise: true,
      });
      if (result.exceptionDetails)
        throw Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
      return result.result.value;
    };
    const waitFor = async (expression) => {
      for (let i = 0; i < 300; i++) {
        try {
          if (await evaluate(expression)) return;
        } catch {}
        await pause(50);
      }
      throw Error(`timeout: ${expression}\n${await evaluate('document.body.innerText')}`);
    };
    const click = async (label, within = 'document') => {
      const expression = `[...${within}.querySelectorAll('button')].find(el=>el.offsetParent!==null && !el.disabled && el.textContent.trim()===${JSON.stringify(
        label,
      )})`;
      await waitFor(`!!(${expression})`);
      await evaluate(`(${expression}).click()`);
    };
    const clickElement = async (expression) => {
      const point = await evaluate(
        `(()=>{const el=${expression};el.scrollIntoView({block:'center'});const rect=el.getBoundingClientRect();return {x:rect.x+rect.width/2,y:rect.y+rect.height/2}})()`,
      );
      await call('Input.dispatchMouseEvent', {
        type: 'mousePressed',
        button: 'left',
        clickCount: 1,
        ...point,
      });
      await call('Input.dispatchMouseEvent', {
        type: 'mouseReleased',
        button: 'left',
        clickCount: 1,
        ...point,
      });
    };
    const fill = async (label, value) => {
      const selector = `[...document.querySelectorAll('.editor .el-form-item')].find(el=>el.querySelector('.el-form-item__label')?.textContent===${JSON.stringify(
        label,
      )}).querySelector('input,textarea')`;
      await evaluate(
        `(()=>{const el=${selector};el.value=${JSON.stringify(
          value,
        )};el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));})()`,
      );
    };
    const selectTemplate = async (slot, code) => {
      const base = `document.querySelector('[data-stage="${slot}"]')`;
      await clickElement(`${base}.querySelector('.el-select')`);
      await waitFor(
        `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.offsetParent!==null && el.textContent.includes(${JSON.stringify(
          code,
        )}))`,
      );
      await evaluate(
        `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.textContent.includes(${JSON.stringify(
          code,
        )})).click()`,
      );
    };
    await call('Emulation.setDeviceMetricsOverride', {
      width: 1440,
      height: 1200,
      deviceScaleFactor: 1,
      mobile: false,
    });
    const reload = async () => {
      const before = (await call('Page.getFrameTree')).frameTree.frame.loaderId;
      await call('Page.reload');
      for (let i = 0; i < 300; i++) {
        const frame = (await call('Page.getFrameTree')).frameTree.frame;
        if (frame.loaderId !== before) {
          await waitFor(`document.readyState==='complete'`);
          return;
        }
        await pause(50);
      }
      throw Error('页面没有完成导航');
    };
    await call('Runtime.enable');
    if (process.env.STRATEGY_D7_APP_SPEC) {
      const spec = JSON.parse(process.env.STRATEGY_D7_APP_SPEC);
      await call('Network.enable');
      await call('Network.setCookie', {
        name: 'token',
        value: 'isolated-d7',
        url: `http://127.0.0.1:${frontendPort}`,
      });
      await call('Page.addScriptToEvaluateOnNewDocument', {
        source: `sessionStorage.setItem('exchange-sys-data-collection:userInfo',JSON.stringify({userName:'admin',photo:'',time:0,roles:['admin'],authBtnList:[]}))`,
      });
      const visit = async (route, marker) => {
        await call('Page.navigate', { url: `http://127.0.0.1:${frontendPort}/#${route}` });
        await waitFor(`!!document.querySelector(${JSON.stringify(marker)})`);
      };
      await visit(`/account?account=${spec.accountId}`, '.account-page');
      await waitFor(`document.body.innerText.includes('查看运行记录')`);
      await reload();
      await waitFor(`document.body.innerText.includes('查看运行记录')`);
      assert.ok(
        await evaluate(
          `document.body.innerText.includes('独立组合') && document.body.innerText.includes('策略运行')`,
        ),
        'production menus render',
      );
      await click('查看运行记录');
      await waitFor(
        `location.hash.includes('/strategies/runtime') && location.hash.includes(${JSON.stringify(
          spec.instanceId,
        )}) && !!document.querySelector('.strategy-runtime')`,
      );
      await visit(`/portfolio/${spec.portfolioId}`, '.portfolio-detail');
      await waitFor(
        `document.querySelector('.portfolio-detail .heading')?.textContent.includes(${JSON.stringify(
          spec.portfolioCode,
        )})`,
      );
      await reload();
      await waitFor(
        `document.querySelector('.portfolio-detail .heading')?.textContent.includes(${JSON.stringify(
          spec.portfolioCode,
        )})`,
      );
      await visit(`/portfolio/ACCOUNT:${spec.accountId}`, '.portfolio-detail');
      await waitFor(
        `document.querySelector('.portfolio-detail .heading')?.textContent.includes(${JSON.stringify(
          spec.accountCode,
        )}) && document.querySelector('[data-testid="account-portfolio"]')?.textContent.includes(${JSON.stringify(
          spec.accountId,
        )})`,
      );
      await reload();
      await waitFor(
        `document.querySelector('.portfolio-detail .heading')?.textContent.includes(${JSON.stringify(
          spec.accountCode,
        )}) && document.querySelector('[data-testid="account-portfolio"]')?.textContent.includes(${JSON.stringify(
          spec.accountId,
        )})`,
      );
      for (const item of spec.cases) {
        const query = new URLSearchParams({ kind: 'decisions', id: item.decision });
        await visit('/strategies/runtime?' + query, '.strategy-runtime');
        await waitFor(
          `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
            item.decision,
          )})`,
        );
        // Production parent layout must keep this page mounted on original-id query edits.
        await waitFor(
          `document.querySelector('.interval-tracking')?.textContent.includes(${JSON.stringify(
            item.id,
          )})`,
        );
        await evaluate(`window.__d8RuntimeElement=document.querySelector('.strategy-runtime');
          (()=>{const el=document.querySelector('.interval-tracking input');el.value='2026-12-01';
          el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));el.blur();})()`);
        await evaluate(
          `[...document.querySelectorAll('.interval-tracking .el-table__row')].find(el=>el.textContent.includes(${JSON.stringify(
            item.id,
          )})).querySelector('button').click()`,
        );
        await waitFor(
          `document.querySelector('.environment-original h4')?.textContent.includes(${JSON.stringify(
            item.id,
          )})`,
        );
        assert.ok(
          await evaluate(`window.__d8RuntimeElement===document.querySelector('.strategy-runtime')`),
          'query preserves production page instance',
        );
        assert.equal(
          await evaluate(`document.querySelector('.interval-tracking input').value`),
          '2026-12-01',
          'query preserves independent date draft',
        );
        const savedScope = await evaluate(`document.querySelector('.analysis-scope').textContent`);
        await call('Network.setBlockedURLs', { urls: ['*feedback/analyses*'] });
        await click('查询已有区间分析');
        await waitFor(
          `document.querySelector('.interval-tracking .el-alert')?.textContent.includes('保留所示范围')`,
        );
        assert.equal(
          await evaluate(`document.querySelector('.analysis-scope').textContent`),
          savedScope,
          'failed navigation preserves successful scope',
        );
        assert.ok(
          await evaluate(
            `document.querySelector('.interval-tracking').textContent.includes(${JSON.stringify(
              item.id,
            )})`,
          ),
          'failed navigation preserves original rows',
        );
        await call('Network.setBlockedURLs', { urls: [] });
        await click('刷新反馈');
        await waitFor(
          `document.querySelector('.feedback')?.textContent.includes('采用') && !document.querySelector('.feedback .el-alert')`,
        );
        await reload();
        await waitFor(
          `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
            item.decision,
          )})`,
        );
      }
      await visit(
        `/backtest/results?taskId=${spec.taskId}&attemptId=${spec.attemptId}`,
        '.result-page',
      );
      await waitFor(
        `document.querySelector('[data-testid="result-analysis-id"]')?.textContent===${JSON.stringify(
          spec.analysisId,
        )}`,
      );
      await reload();
      await waitFor(
        `document.querySelector('[data-testid="result-analysis-id"]')?.textContent===${JSON.stringify(
          spec.analysisId,
        )}`,
      );
      return;
    }
    /** Navigation uses a real page URL and original-id route, preserving it across browser reload. */
    const navigate = async (query) => {
      const before = (await call('Page.getFrameTree')).frameTree.frame.loaderId;
      await call('Page.navigate', {
        url: `http://127.0.0.1:${frontendPort}/__strategy_test.html?${new URLSearchParams(query)}`,
      });
      await waitFor(
        `document.readyState==='complete' && !!document.querySelector('${
          query.page === 'implementation' ? '.implementation-detail-page' : '.strategy-runtime'
        }')`,
      );
      for (let i = 0; i < 200; i++) {
        if ((await call('Page.getFrameTree')).frameTree.frame.loaderId !== before) return;
        await pause(50);
      }
      throw Error('original route navigation did not finish');
    };
    if (process.env.STRATEGY_S07_SPEC) {
      const spec = JSON.parse(process.env.STRATEGY_S07_SPEC);
      for (const entry of spec.cases) {
        await navigate({
          kind: 'decisions',
          id: entry.decision,
          referenceKind: entry.kind,
          referenceId: entry.id,
        });
        await waitFor(
          `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
            entry.decision,
          )})`,
        );
        await waitFor(
          `document.querySelector('.environment-original h4')?.textContent.includes(${JSON.stringify(
            entry.id,
          )})`,
        );
        await waitFor(
          `document.querySelector('.interval-tracking')?.textContent.includes(${JSON.stringify(
            entry.id,
          )})`,
        );
        const text = await evaluate(`document.querySelector('.performance-original').textContent`);
        assert.ok(text.includes('区间表现与贡献'));
        assert.ok(text.includes('不代表单次决策') || text.includes('对应回测任务'));
        assert.ok(text.includes('比较基准'));
        if (entry.kind === 'ACCOUNT_ANALYSIS') assert.ok(text.includes('0.000000000000000000'));
        if (entry.kind === 'PORTFOLIO_ANALYSIS') assert.ok(text.includes('理论收益比率'));
        if (entry.kind === 'BACKTEST_ANALYSIS') assert.ok(text.includes('5.00%'));
        await reload();
        await waitFor(
          `document.querySelector('.environment-original h4')?.textContent.includes(${JSON.stringify(
            entry.id,
          )})`,
        );
        assert.ok((await evaluate(`location.search`)).includes(entry.id));
      }
      // Successful assertions and test exit are consumed by the owning Java fixture.
      return;
    }
    if (process.env.STRATEGY_G5_SPEC) {
      const spec = JSON.parse(process.env.STRATEGY_G5_SPEC);
      for (const entry of spec.cases) {
        await navigate({ kind: 'decisions', id: entry.decision });
        await waitFor(
          `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
            entry.decision,
          )})`,
        );
        await waitFor(
          `document.querySelector('.environment-evidence')?.textContent.includes(${JSON.stringify(
            entry.id,
          )})`,
        );
        assert.ok(
          (await evaluate(`document.querySelector('.environment-basis').textContent`)).includes(
            ({ 理论组合: '独立组合', 历史模拟回测: '历史回测' })[entry.basis] || entry.basis,
          ),
        );
        if (entry.basis === '日常模拟账户') {
          const original = await (
            await fetch(
              `${gateway}/api/v1/research/strategy-runtime/queries/decisions/${entry.decision}`,
            )
          ).json();
          const href = await evaluate(
            `[...document.querySelectorAll('.environment-evidence a')].find(el=>el.textContent==='查看账户').href`,
          );
          assert.equal(
            new URL(href).searchParams.get('account'),
            original.data.instance.executionObjectId,
          );
        }
        const button = `[...document.querySelectorAll('.environment-evidence .el-table__row')].find(el=>el.textContent.includes(${JSON.stringify(
          entry.id,
        )})).querySelector('button')`;
        await evaluate(`(${button}).click()`);
        await waitFor(
          `document.querySelector('.environment-original h4')?.textContent.includes(${JSON.stringify(
            entry.id,
          )})`,
        );
        assert.ok((await evaluate(`location.search`)).includes(entry.id));
        await reload();
        await waitFor(
          `document.querySelector('.environment-original h4')?.textContent.includes(${JSON.stringify(
            entry.id,
          )})`,
        );
        if (entry.kind === 'BACKTEST_ANALYSIS') {
          assert.ok(
            (
              await evaluate(`document.querySelector('.environment-original-json').textContent`)
            ).includes('0.050000000000000000'),
          );
        }
        await click('读取当前持仓快照');
        await waitFor(
          `!document.querySelector('.environment-evidence')?.textContent.includes('读取当前持仓快照...') && document.querySelector('.environment-evidence')?.textContent.includes('偏离')`,
        );
        assert.ok(
          (await evaluate(`document.querySelector('.identity-summary').textContent`)).includes(
            entry.decision,
          ),
        );
      }
      // Hold an actual old environment response while the SPA selects another original attempt.
      const first = spec.cases[0],
        second = spec.cases[1];
      let held;
      const onPaused = (event) => {
        const message = JSON.parse(event.data);
        if (message.method === 'Fetch.requestPaused') held = message.params;
      };
      ws.addEventListener('message', onPaused);
      await call('Fetch.enable', {
        patterns: [
          {
            urlPattern: `*/decisions/${first.decision}/feedback/originals/*`,
            requestStage: 'Response',
          },
        ],
      });
      const spa = async (entry, withReference = true) =>
        evaluate(
          `document.querySelector('#app').__vue_app__.config.globalProperties.$router.push({query:${JSON.stringify(
            {
              kind: 'decisions',
              id: entry.decision,
              ...(withReference ? { referenceKind: entry.kind, referenceId: entry.id } : {}),
            },
          )}})`,
        );
      await spa(first);
      for (let i = 0; i < 250 && !held; i++) await pause(40);
      assert.ok(held, 'old original response reached the production transport');
      await spa(second);
      await waitFor(
        `document.querySelector('.environment-original h4')?.textContent.includes(${JSON.stringify(
          second.id,
        )})`,
      );
      await call('Fetch.continueRequest', { requestId: held.requestId });
      await pause(200);
      assert.ok(
        (await evaluate(`document.querySelector('.environment-original h4').textContent`)).includes(
          second.id,
        ),
      );
      await call('Fetch.disable');
      ws.removeEventListener('message', onPaused);
      // A real failed environment request leaves the independently read S decision on screen.
      const failResults = (event) => {
        const message = JSON.parse(event.data);
        if (message.method === 'Fetch.requestPaused')
          void call('Fetch.failRequest', {
            requestId: message.params.requestId,
            errorReason: 'Failed',
          });
      };
      ws.addEventListener('message', failResults);
      await call('Fetch.enable', {
        patterns: [{ urlPattern: '*/feedback/results?*', requestStage: 'Request' }],
      });
      await spa(first, false);
      await waitFor(
        `document.querySelector('.environment-evidence')?.textContent.includes('表现记录读取失败')`,
      );
      assert.ok(
        (await evaluate(`document.querySelector('.identity-summary').textContent`)).includes(
          first.decision,
        ),
      );
      await call('Fetch.disable');
      ws.removeEventListener('message', failResults);
      return;
    }
    if (historicalExecution) {
      await navigate({ kind: 'decisions', id: ids[0] });
      await waitFor(
        `document.querySelector('.feedback')?.textContent.includes(${JSON.stringify(
          historicalExecution,
        )})`,
      );
      await waitFor(`document.querySelector('.feedback')?.textContent.includes('已完成')`);
      const feedbackText = await evaluate(`document.querySelector('.feedback').textContent`);
      assert.ok(feedbackText.includes('ADOPTED'));
      assert.ok(feedbackText.includes(process.env.STRATEGY_H_ORDER));
      for (const reference of [
        'CONFIGURATION',
        'PLAN',
        'RESULT',
        'ORDER',
        'TRADE',
        'INVESTMENT_STATE',
      ]) {
        assert.ok(feedbackText.includes(reference), reference);
      }
      assert.equal(await evaluate(`document.querySelectorAll('.controls').length`), 0);
      await reload();
      await waitFor(
        `document.querySelector('.feedback')?.textContent.includes(${JSON.stringify(
          historicalExecution,
        )})`,
      );
      assert.ok((await evaluate('location.search')).includes(ids[0]));
      await click('刷新反馈');
      await waitFor(`!document.querySelector('.feedback .el-loading-mask')`);
      assert.equal(await evaluate(`document.querySelector('.feedback').textContent`), feedbackText);
      await navigate({ kind: 'runs', id: process.env.STRATEGY_H_RUN });
      await waitFor(
        `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
          process.env.STRATEGY_H_RUN,
        )})`,
      );
      await waitFor(`document.querySelector('.original')?.textContent.includes('计算成功')`);
      await navigate({ kind: 'runs', id: failedRun });
      await waitFor(
        `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
          failedRun,
        )})`,
      );
      await waitFor(`document.querySelector('.original')?.textContent.includes('失败')`);
      assert.ok(
        await evaluate(`document.querySelector('.original')?.textContent.includes('未保存')`),
      );
      assert.equal(await evaluate(`document.querySelectorAll('.configuration').length`), 0);
      await navigate({ kind: 'events', id: failedEvent });
      await waitFor(
        `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
          failedEvent,
        )})`,
      );
      assert.ok(
        await evaluate(
          `document.querySelector('.original-links')?.textContent.includes('本事件全部尝试')`,
        ),
      );
      if (process.env.STRATEGY_CLEANUP_CODE) {
        await navigate({
          page: 'implementation',
          code: process.env.STRATEGY_CLEANUP_CODE,
          version: '1.0.0',
        });
        await waitFor(
          `document.querySelector('.detail')?.textContent.includes('已清理，历史保留')`,
        );
        assert.ok(
          await evaluate(
            `Array.from(document.querySelectorAll('.detail button')).find(b=>b.textContent.includes('下载源文件'))?.disabled`,
          ),
        );
        assert.ok(
          await evaluate(
            `Array.from(document.querySelectorAll('.detail button')).find(b=>b.textContent.includes('重新检查'))?.disabled`,
          ),
        );
        assert.ok(
          await evaluate(
            `document.querySelector('.detail')?.textContent.includes('源代码已清理') || document.querySelector('.detail')?.textContent.includes('代码已清理，不可执行')`,
          ),
        );
        assert.ok(
          await evaluate(`document.querySelector('.detail')?.textContent.includes('参数定义')`),
        );
        const source = await evaluate(
          `fetch('/api/v1/research/strategy-implementations/${process.env.STRATEGY_CLEANUP_CODE}/versions/1.0.0/content').then(r=>r.json()).then(r=>r.code)`,
        );
        assert.notEqual(source, 0);
      }
      return;
    }
    await navigate({ kind: 'decisions', id: ids[0], pageSize: '1' });
    await waitFor(
      `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
        ids[0],
      )})`,
    );
    await waitFor(`document.querySelector('.feedback')?.textContent.includes('尚无执行反馈')`);
    assert.equal(await evaluate(`document.querySelectorAll('.controls').length`), 0);
    assert.ok(
      await evaluate(`document.querySelector('.configuration')?.textContent.includes('50.00%')`),
    );
    assert.ok(
      await evaluate(
        `!document.querySelector('.original')?.textContent.includes('阶段结果与依据')`,
      ),
    );
    await reload();
    await waitFor(
      `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
        ids[0],
      )})`,
    );
    assert.ok((await evaluate('location.search')).includes(ids[0]));
    await click('返回列表');
    await waitFor(`document.querySelector('.overview')?.textContent.includes('策略决策')`);
    await waitFor(`document.querySelectorAll('.el-table__body-wrapper tbody tr').length>0`);
    const first = await evaluate(
      `document.querySelector('.el-table__body-wrapper tbody tr')?.textContent`,
    );
    await evaluate(`document.querySelector('.el-pagination .btn-next').click()`);
    await waitFor(`document.querySelector('.el-pagination .number.is-active')?.textContent==='2'`);
    await waitFor(
      `document.querySelector('.el-table__body-wrapper tbody tr')?.textContent!==${JSON.stringify(
        first,
      )}`,
    );
    await navigate({ kind: 'decisions', id: ids[1] });
    await waitFor(
      `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
        ids[1],
      )})`,
    );
    assert.ok(
      await evaluate(
        `document.querySelector('.original')?.textContent.includes('阶段结果与依据')`,
      ),
    );
    await navigate({ kind: 'decisions', id: ids[2] });
    await waitFor(
      `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
        ids[2],
      )})`,
    );
    assert.ok(
      await evaluate(
        `document.querySelector('.original')?.textContent.includes('完整实现 / 综合子决策与合并依据')`,
      ),
    );
    await evaluate(
      `[...document.querySelectorAll('.original .el-collapse-item__header')].find(el=>el.textContent.includes('综合子决策')).click()`,
    );
    await waitFor(`document.querySelector('.original pre')?.textContent.includes('children')`);
    await navigate({ kind: 'runs', id: failedRun });
    await waitFor(
      `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
        failedRun,
      )})`,
    );
    await waitFor(`document.querySelector('.original')?.textContent.includes('失败')`);
    assert.ok(
      await evaluate(`document.querySelector('.original')?.textContent.includes('未保存')`),
    );
    assert.equal(await evaluate(`document.querySelectorAll('.configuration').length`), 0);
    await navigate({ kind: 'runs', instanceId: controlInstance, status: 'FAILED' });
    await waitFor(
      `document.querySelector('.el-table__body-wrapper tbody')?.textContent.includes(${JSON.stringify(
        failedRun,
      )})`,
    );
    await click('详情');
    await waitFor(
      `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
        failedRun,
      )})`,
    );
    await click('停止实例');
    await click('确定', "document.querySelector('.el-message-box')");
    await waitFor(`document.querySelector('.controls')?.textContent.includes('启动实例')`);
    assert.ok(
      await evaluate(
        `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
          failedRun,
        )})`,
      ),
    );
    await navigate({ kind: 'events', id: failedEvent });
    await waitFor(
      `document.querySelector('.identity-summary')?.textContent.includes(${JSON.stringify(
        failedEvent,
      )})`,
    );
    assert.ok(
      await evaluate(
        `document.querySelector('.original-links')?.textContent.includes('本事件全部尝试')`,
      ),
    );
  } finally {
    if (ws) ws.close();
    if (chrome && chrome.exitCode === null) {
      chrome.kill('SIGTERM');
      await once(chrome, 'exit').catch(() => {});
    }
    if (server) await server.close();
    // Chrome helper processes may finish profile writes just after the parent exits.
    await fs.rm(directory, { recursive: true, force: true, maxRetries: 10, retryDelay: 100 });
  }
});
