/** Chrome→Gateway→durable B scheduler→S Runner→H→SQL controls, retry, progress and reload. */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('原结果标签、矩阵与清理制品停Python后的Chrome重载', { timeout: 120000 }, async () => {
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
          request.url.includes('/backtest/tasks') &&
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
    const identities = JSON.parse(process.env.BACKTEST_RESULT_IDENTITIES);
    const [one, two] = identities;
    const url = `http://127.0.0.1:${frontendPort}/#/backtest/results?taskId=${one.taskId}&attemptId=${one.attemptId}`;
    await call('Page.navigate', { url });
    await waitFor(
      `document.querySelector('[data-testid="result-analysis-id"]')?.textContent===${JSON.stringify(
        one.analysisId,
      )}`,
    );
    await waitFor(
      `document.querySelector('[data-testid="result-events"]').textContent.includes('planId')`,
    );
    await click('编辑标签');
    await evaluate(
      `(()=>{const input=document.querySelector('[data-testid="result-labels"] textarea')||document.querySelector('textarea[data-testid="result-labels"]');input.value=['Chrome研究','独立标签'].join(String.fromCharCode(10));input.dispatchEvent(new Event('input',{bubbles:true}));})()`,
    );
    await click('保存标签');
    await waitFor(
      `document.querySelector('[data-testid="result-detail"]').textContent.includes('独立标签')`,
    );
    await click('编辑标签');
    await evaluate(
      `(()=>{const input=document.querySelector('[data-testid="result-labels"] textarea')||document.querySelector('textarea[data-testid="result-labels"]');input.value='未保存草稿';input.dispatchEvent(new Event('input',{bubbles:true}));const filter=document.querySelector('.result-page .el-form input');filter.value='未提交筛选';filter.dispatchEvent(new Event('input',{bubbles:true}));})()`,
    );
    await click('取消');
    await evaluate(`document.querySelector('.el-drawer__close-btn').click()`);
    await click('重置');
    for (const identity of identities) {
      await evaluate(
        `document.querySelector('[data-testid="pick-${identity.attemptId}"]').click()`,
      );
      await pause(100);
    }
    assert.ok(
      await evaluate(
        `document.body.innerText.includes('回测任务') && document.body.innerText.includes('回测结果')`,
      ),
      'real menus render',
    );
    assert.equal(
      await evaluate(
        `(document.querySelector('[data-testid="result-labels"] textarea')||document.querySelector('textarea[data-testid="result-labels"]')).value`,
      ),
      '未保存草稿',
    );
    assert.equal(await evaluate(`document.querySelector('.result-page .el-form input').value`), '');
    await click('比较结果');
    await waitFor(
      `document.querySelector('[data-testid="comparison"]')?.textContent.includes('不可用')`,
    );
    const original = await evaluate(
      `fetch('/api/v1/research/backtest-results/${one.taskId}/${one.attemptId}').then(r=>r.json()).then(r=>r.data)`,
    );
    assert.deepEqual(original.annotation.labels.sort(), ['Chrome研究', '独立标签'].sort());
    const matrix = await evaluate(
      `fetch('/api/v1/research/backtest-results/compare',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({results:${JSON.stringify(
        identities,
      )}})}).then(r=>r.json()).then(r=>r.data)`,
    );
    assert.equal(matrix.columns.length, 2);
    assert.equal(matrix.columns[1].metrics.annualizedReturn.status, 'UNAVAILABLE');
    await evaluate(
      `document.querySelector('[aria-label="结果比较"] .el-dialog__headerbtn').click()`,
    );
    // Hold a real old-detail HTTP response, then switch identities before releasing it.
    await call('Fetch.enable', {
      patterns: [{ urlPattern: '*backtest-results*', requestStage: 'Response' }],
    });
    holdWhen = (url) => url.pathname.endsWith('/' + two.attemptId);
    await evaluate(`document.querySelector('[data-testid="open-${two.attemptId}"]').click()`);
    await waitUntil(() => held.length === 1, 'old original response held');
    await evaluate(`document.querySelector('[data-testid="open-${one.attemptId}"]').click()`);
    await waitFor(
      `document.querySelector('[data-testid="result-analysis-id"]')?.textContent===${JSON.stringify(
        one.analysisId,
      )}`,
    );
    await releaseResponse();
    assert.equal(
      await evaluate(`document.querySelector('[data-testid="result-analysis-id"]').textContent`),
      one.analysisId,
    );
    await call('Fetch.disable');
    await fs.writeFile(resultFile + '.formed', JSON.stringify({ identities }));
    await waitUntil(
      () => require('node:fs').existsSync(resultFile + '.offline'),
      'Java cleans actual bytes and stops Python',
    );
    await evaluate('window.__resultBeforeReload=true');
    await call('Page.reload');
    await waitFor(
      `window.__resultBeforeReload===undefined && document.querySelector('[data-testid="result-analysis-id"]')?.textContent===${JSON.stringify(
        one.analysisId,
      )}`,
    );
    await waitFor(
      `document.querySelector('[data-testid="comparison"]')?.textContent.includes('不可用')`,
    );
    await waitFor(
      `document.querySelector('[data-testid="result-detail"]').textContent.includes('独立标签')`,
    );
    const reloaded = await evaluate(
      `fetch('/api/v1/research/backtest-results/${one.taskId}/${one.attemptId}').then(r=>r.json()).then(r=>r.data)`,
    );
    const reloadedMatrix = await evaluate(
      `fetch('/api/v1/research/backtest-results/compare',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({results:${JSON.stringify(
        identities,
      )}})}).then(r=>r.json()).then(r=>r.data)`,
    );
    assert.deepEqual(reloaded, original);
    assert.deepEqual(reloadedMatrix, matrix);
    await fs.writeFile(
      resultFile,
      JSON.stringify({
        original,
        reloaded,
        matrix,
        reloadedMatrix,
        identities,
        races: ['late-detail'],
      }),
    );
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
