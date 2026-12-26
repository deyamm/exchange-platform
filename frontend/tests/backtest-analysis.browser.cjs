/** Chrome→Gateway→durable B scheduler→S Runner→H→SQL controls, retry, progress and reload. */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('正式分析精确文本、原曲线与停Python后的Chrome重载', { timeout: 120000 }, async () => {
  const gateway = process.env.STRATEGY_GATEWAY_URL;
  const frontendPort = Number(process.env.STRATEGY_FRONTEND_PORT);
  const resultFile = process.env.STRATEGY_E2E_RESULT_FILE;
  assert.ok(gateway && frontendPort && resultFile, '由隔离Java用例提供Gateway配置');
  const frontend = path.resolve(__dirname, '..');
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 's03-browser-'));
  const entry = path.join(directory, 'entry.js');
  await fs.writeFile(
    entry,
    `import {createApp} from 'vue';import {createRouter,createWebHistory} from 'vue-router';import ElementPlus from 'element-plus';import 'element-plus/dist/index.css';import Page from '${frontend}/src/views/backtest/BacktestTaskPage.vue';const router=createRouter({history:createWebHistory(),routes:[{path:'/:pathMatch(.*)*',component:Page}]});createApp({template:'<router-view />'}).use(ElementPlus).use(router).mount('#app');`,
  );
  let server;
  let chrome;
  let ws;
  try {
    const { createServer } = require('vite');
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
              if (!req.url.startsWith('/__strategy_test.html')) return next();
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
    const held = [];
    const completed = new Set();
    const submitted = [];
    let holdWhen = () => false;
    ws.addEventListener('message', (event) => {
      const message = JSON.parse(event.data);
      if (message.method === 'Fetch.requestPaused') {
        if (holdWhen(new URL(message.params.request.url))) held.push(message.params);
        else call('Fetch.continueRequest', { requestId: message.params.requestId });
      }
      if (message.method === 'Network.loadingFinished') completed.add(message.params.requestId);
      if (message.method === 'Network.requestWillBeSent') {
        const request = message.params.request;
        if (
          request.method === 'POST' &&
          request.url.includes('/backtest-tasks') &&
          request.postData
        )
          submitted.push({ url: request.url, body: JSON.parse(request.postData) });
      }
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
    const waitUntil = async (predicate, label) => {
      for (let i = 0; i < 300; i++) {
        if (predicate()) return;
        await pause(50);
      }
      throw Error(`timeout: ${label}`);
    };
    const releaseResponse = async () => {
      const response = held.shift();
      assert.ok(response, 'real Gateway response was held');
      holdWhen = () => false;
      await call('Fetch.continueRequest', { requestId: response.requestId });
      await waitUntil(() => completed.has(response.networkId), 'delayed response finishes');
      // Let Vue consume the completed HTTP response before inspecting rendered state.
      await evaluate('new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))');
    };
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
      throw Error(
        `timeout: ${expression}\n${await evaluate('document.body.innerText')}\n${await evaluate(
          'JSON.stringify([...document.querySelectorAll(".el-select")].map(el=>el.outerHTML))',
        )}`,
      );
    };
    const click = async (label, within = 'document') => {
      const expression = `[...${within}.querySelectorAll('button')].find(el=>el.offsetParent!==null && !el.disabled && el.textContent.trim()===${JSON.stringify(
        label,
      )})`;
      await waitFor(`!!(${expression})`);
      await evaluate(`(${expression}).click()`);
    };
    await call('Runtime.enable');
    await call('Network.enable');
    const taskId = process.env.BACKTEST_TASK_ID;
    assert.ok(taskId);
    await call('Page.navigate', {
      url: `http://127.0.0.1:${frontendPort}/__strategy_test.html?taskId=${taskId}`,
    });
    await waitFor(
      `document.querySelector('[data-testid="form-analysis"]') && !document.querySelector('[data-testid="form-analysis"]').disabled`,
    );
    await click('计算并保存正式分析');
    await waitFor(`document.querySelector('[data-testid="analysis-id"]')?.textContent`);
    const analysisId = await evaluate(
      `document.querySelector('[data-testid="analysis-id"]').textContent`,
    );
    const metric = await evaluate(
      `document.querySelector('[data-testid="metric-cumulativeReturn"]').textContent`,
    );
    assert.equal(metric.trim(), '0.050000000000000000');
    assert.match(
      await evaluate(`document.querySelector('[data-testid="analysis-statistics"]').textContent`),
      /500.00/,
    );
    await waitFor(`document.querySelector('[data-testid="analysis-chart"] canvas')`);
    await waitFor(
      `document.querySelector('[data-testid="analysis-facts"]').textContent.includes('500.00')`,
    );
    const attempt = await evaluate(
      `fetch('/api/v1/research/backtest-tasks/${taskId}/attempts').then(r=>r.json()).then(r=>r.data.records[0])`,
    );
    const original = await evaluate(
      `fetch('/api/v1/research/backtest-tasks/${taskId}/attempts/${attempt.id}/analysis/${analysisId}').then(r=>r.json()).then(r=>r.data)`,
    );
    assert.equal(original.id, analysisId);
    await fs.writeFile(
      resultFile + '.formed',
      JSON.stringify({ taskId, attemptId: attempt.id, analysisId }),
    );
    await waitUntil(
      () => require('node:fs').existsSync(resultFile + '.offline'),
      'Java stops actual Python service',
    );
    await evaluate('window.__analysisBeforeReload=true');
    await call('Page.reload');
    await waitFor(
      `window.__analysisBeforeReload===undefined && document.querySelector('[data-testid="analysis-id"]')?.textContent===${JSON.stringify(
        analysisId,
      )}`,
    );
    assert.equal(
      (
        await evaluate(
          `document.querySelector('[data-testid="metric-cumulativeReturn"]').textContent`,
        )
      ).trim(),
      metric.trim(),
    );
    await waitFor(`document.querySelector('[data-testid="analysis-chart"] canvas')`);
    await waitFor(
      `document.querySelector('[data-testid="analysis-facts"]').textContent.includes('500.00')`,
    );
    const reloaded = await evaluate(
      `fetch('/api/v1/research/backtest-tasks/${taskId}/attempts/${attempt.id}/analysis/${analysisId}').then(r=>r.json()).then(r=>r.data)`,
    );
    assert.deepEqual(reloaded, original);
    assert.equal(submitted.filter((item) => item.url.endsWith('/analysis')).length, 1);
    await fs.writeFile(resultFile, JSON.stringify({ taskId, attempt, original, reloaded }));
  } finally {
    if (ws) ws.close();
    if (chrome && chrome.exitCode === null) {
      chrome.kill('SIGTERM');
      await once(chrome, 'exit').catch(() => {});
    }
    if (server) await server.close();
    await fs.rm(directory, { recursive: true, force: true });
  }
});
