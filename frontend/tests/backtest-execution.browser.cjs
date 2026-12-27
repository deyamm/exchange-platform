/** Chrome→Gateway→durable B scheduler→S Runner→H→SQL controls, retry, progress and reload. */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('真实回测启动、运行中取消、全新重试、进度与重载原读', { timeout: 120000 }, async () => {
  const gateway = process.env.STRATEGY_GATEWAY_URL;
  const frontendPort = Number(process.env.STRATEGY_FRONTEND_PORT);
  const resultFile = process.env.STRATEGY_E2E_RESULT_FILE;
  assert.ok(gateway && frontendPort && resultFile, '由隔离Java用例提供Gateway配置');
  const frontend = path.resolve(__dirname, '..');
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 's03-browser-'));
  let server;
  let chrome;
  let ws;
  try {
    const { createServer, loadConfigFromFile } = require('vite');
    const loaded = await loadConfigFromFile(
      { command: 'serve', mode: 'development' },
      path.join(frontend, 'vite.config.ts'),
      frontend,
    );
    // Use the real main/App/router/layout/menu, with only the isolated Gateway address changed.
    server = await createServer({
      ...loaded.config,
      configFile: false,
      root: frontend,
      logLevel: 'error',
      server: {
        ...loaded.config.server,
        host: '127.0.0.1',
        port: frontendPort,
        open: false,
        strictPort: true,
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
    await call('Emulation.setDeviceMetricsOverride', {
      width: 1440,
      height: 1000,
      deviceScaleFactor: 1,
      mobile: false,
    });
    await call('Network.setCookie', {
      name: 'token',
      value: 'isolated-d6',
      url: `http://127.0.0.1:${frontendPort}`,
    });
    await call('Page.addScriptToEvaluateOnNewDocument', {
      source: `sessionStorage.setItem('exchange-sys-data-collection:userInfo',JSON.stringify({userName:'admin',photo:'',time:0,roles:['admin'],authBtnList:[]}))`,
    });
    const taskId = process.env.BACKTEST_TASK_ID;
    assert.ok(taskId);
    await call('Page.navigate', {
      url: `http://127.0.0.1:${frontendPort}/#/backtest-tasks?taskId=${taskId}`,
    });
    await waitFor(
      `document.querySelector('[data-testid="start-backtest"]') && !document.querySelector('[data-testid="start-backtest"]').disabled`,
    );
    await click('启动回测');
    await waitFor(`document.querySelector('[data-testid="backtest-attempt"]')`);
    const read = () =>
      evaluate(
        `fetch('/api/v1/research/backtest-tasks/${taskId}/attempts').then(r=>r.json()).then(r=>r.data.records[0])`,
      );
    let original;
    for (let i = 0; i < 300; i++) {
      original = await read();
      if (original.currentEventId) break;
      await pause(50);
    }
    assert.ok(original.currentEventId, 'production scheduler reached actual Runner');
    await click('刷新进度');
    await waitFor(`!document.querySelector('[data-testid="cancel-backtest"]').disabled`);
    await click('取消执行');
    await fs.writeFile(resultFile + '.cancelled', 'cancelled');
    for (let i = 0; i < 300; i++) {
      original = await read();
      if (original.status === 'CANCELLED') break;
      await pause(50);
    }
    assert.equal(original.status, 'CANCELLED');
    await click('刷新进度');
    await waitFor(
      `document.querySelector('[data-testid="start-backtest"]').textContent.trim()==='从头重试' && !document.querySelector('[data-testid="start-backtest"]').disabled`,
    );
    await click('从头重试');
    let done;
    for (let i = 0; i < 500; i++) {
      done = await read();
      if (['SUCCEEDED', 'FAILED'].includes(done.status)) break;
      await pause(50);
    }
    assert.equal(done.status, 'SUCCEEDED', JSON.stringify(done));
    assert.notEqual(done.id, original.id);
    assert.notEqual(done.accountId, original.accountId);
    assert.equal(done.completedDays, 2);
    assert.ok(done.returnId);
    await click('刷新进度');
    await waitFor(
      `document.querySelector('[data-testid="backtest-attempt"]').textContent.includes('历史执行已完成')`,
    );
    await evaluate('window.__backtestBeforeReload=true');
    await call('Page.reload');
    await waitFor(
      `window.__backtestBeforeReload===undefined && document.querySelector('[data-testid="backtest-attempt"]')?.textContent.includes(${JSON.stringify(
        done.id,
      )}) && document.body.innerText.includes('历史执行已完成')`,
    );

    // The failed original remains addressable after a successful retry and a full app reload.
    await call('Page.navigate', {
      url: `http://127.0.0.1:${frontendPort}/#/backtest-tasks?taskId=${taskId}&attemptId=${original.id}`,
    });
    await waitFor(
      `document.querySelector('[data-testid="backtest-attempt"]')?.textContent.includes(${JSON.stringify(
        original.id,
      )})`,
    );
    await call('Page.reload');
    await waitFor(
      `document.querySelector('[data-testid="backtest-attempt"]')?.textContent.includes(${JSON.stringify(
        original.id,
      )})`,
    );
    assert.ok(
      await evaluate(
        `document.body.innerText.includes('回测任务') && document.body.innerText.includes('回测结果')`,
      ),
      'real menus render',
    );
    const reloaded = await read();
    assert.deepEqual(reloaded, done);
    await waitFor(
      `document.querySelectorAll('[data-testid="backtest-execution"] .receipt').length>0`,
    );
    const starts = submitted.filter((item) => item.url.endsWith('/attempts'));
    assert.equal(starts.length, 2);
    assert.equal(starts[1].body.previousAttemptId, original.id);
    assert.ok(
      starts.every((item) =>
        Object.keys(item.body).every((key) => ['requestKey', 'previousAttemptId'].includes(key)),
      ),
    );
    await fs.writeFile(resultFile, JSON.stringify({ taskId, original, done }));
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
