/** Chrome→Vite→Gateway→research verifies fixed backtest configuration and original reads. */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('回测固定任务页面经真实网关保存并按原ID重载', { timeout: 90000 }, async () => {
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
    const clickElement = async (expression) => {
      const point = await evaluate(
        `(()=>{const el=${expression};el.scrollIntoView({block:'center'});const rect=el.getBoundingClientRect();return {x:rect.x+rect.width/2,y:rect.y+rect.height/2}})()`,
      );
      await call('Input.dispatchMouseEvent', { type: 'mouseMoved', ...point });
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
    const fill = async (label, value, index = 0) => {
      const selector = `[...document.querySelectorAll('.backtest-page .el-form-item')].find(el=>el.querySelector('.el-form-item__label')?.textContent.trim()===${JSON.stringify(
        label,
      )}).querySelectorAll('input')[${index}]`;
      await evaluate(
        `(()=>{const el=${selector};el.focus();el.value=${JSON.stringify(
          value,
        )};el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',bubbles:true}));el.blur();})()`,
      );
    };
    const select = async (index, label) => {
      const control = `document.querySelectorAll('.backtest-page .el-select')[${index}]`;
      await waitFor(`!(${control}).querySelector('input').disabled`);
      await clickElement(`(${control}).querySelector('.el-input__wrapper')`);
      const option = `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.textContent.includes(${JSON.stringify(
        label,
      )}))`;
      await waitFor(`!!(${option})`);
      await evaluate(`(${option}).click()`);
    };
    await call('Emulation.setDeviceMetricsOverride', {
      width: 1440,
      height: 1200,
      deviceScaleFactor: 1,
      mobile: false,
    });
    await call('Runtime.enable');
    await call('Page.navigate', { url: `http://127.0.0.1:${frontendPort}/__strategy_test.html` });
    await waitFor(`document.body.innerText.includes('回测任务配置')`);
    await select(0, 'b01-browser');
    await waitFor(
      `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.textContent.includes('1.0.0'))`,
    );
    await select(1, '1.0.0');
    await waitFor(`document.body.innerText.includes('所选发布版本原配置')`);
    await fill('历史起止日期', '2026-12-22', 0);
    await fill('历史起止日期', '2026-12-23', 1);
    await fill('初始资金', '9007199254740993.01');
    await click('检查配置');
    await waitFor(
      `document.querySelector('[data-testid="validation"]')?.textContent.includes('配置有效：是')`,
    );
    await click('保存固定任务');
    await waitFor(
      `document.querySelector('[data-testid="task-id"]')?.textContent.startsWith('BTT')`,
    );
    const id = await evaluate(`document.querySelector('[data-testid="task-id"]').textContent`);
    await click('保存固定任务');
    await waitFor(
      `document.querySelectorAll('.el-table__body tr').length===1 && !document.querySelector('.el-form').classList.contains('busy')`,
    );
    const original = await evaluate(
      `fetch('/api/v1/research/backtest-tasks/'+${JSON.stringify(
        id,
      )}).then(r=>r.json()).then(r=>r.data)`,
    );
    assert.equal(original.request.initialCapital, '9007199254740993.01');
    assert.equal(original.plan.environment.initialCapital, '9007199254740993.01');
    assert.equal(original.observation.historicalExecutionReady, false);
    await call('Page.reload');
    await waitFor(
      `document.querySelector('[data-testid="task-id"]')?.textContent===${JSON.stringify(id)}`,
    );
    await click('复查当前依赖');
    await waitFor(`document.body.innerText.includes('当前观测（不改变原依据）')`);
    const reloaded = await evaluate(
      `fetch('/api/v1/research/backtest-tasks/'+${JSON.stringify(
        id,
      )}).then(r=>r.json()).then(r=>r.data)`,
    );
    assert.deepEqual(reloaded, original);
    await fs.writeFile(resultFile, JSON.stringify({ id, original }));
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
