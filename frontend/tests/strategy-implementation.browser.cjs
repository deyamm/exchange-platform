/** 真实Chrome→Gateway→research→Python→隔离SQL；独立Vite挂载正式页面及Router。 */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('受信内置登记、只读定义、显式检查及刷新原身份', { timeout: 115000 }, async () => {
  const gateway = process.env.STRATEGY_GATEWAY_URL;
  const resultFile = process.env.STRATEGY_E2E_RESULT_FILE;
  const frontendPort = Number(process.env.STRATEGY_FRONTEND_PORT);
  assert.ok(gateway && resultFile && frontendPort, '必须由隔离Java编排提供环境');
  const frontend = path.resolve(__dirname, '..');
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 's04-browser-'));
  const entry = path.join(directory, 'entry.js');
  await fs.writeFile(
    entry,
    `
    import {createApp} from 'vue';
    import {createRouter, createWebHistory} from 'vue-router';
    import ElementPlus from 'element-plus';
    import 'element-plus/dist/index.css';
    import Page from '${frontend}/src/views/strategy/StrategyImplementationPage.vue';
    const router=createRouter({history:createWebHistory(), routes:[{path:'/:pathMatch(.*)*', component:Page}]});
    createApp({template:'<router-view />'}).use(ElementPlus).use(router).mount('#app');
  `,
  );
  let server, chrome, ws;
  const errors = [];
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
          name: 's04-production-page',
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
      optimizeDeps: { entries: [entry] },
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
    let debuggingPort;
    for (let i = 0; i < 100; i++) {
      try {
        debuggingPort = (
          await fs.readFile(`${directory}/profile/DevToolsActivePort`, 'utf8')
        ).split('\n')[0];
        break;
      } catch {
        await pause(100);
      }
    }
    assert.ok(debuggingPort, 'Chrome启动成功');
    const tabs = await (await fetch(`http://127.0.0.1:${debuggingPort}/json/list`)).json();
    ws = new WebSocket(tabs.find((tab) => tab.type === 'page').webSocketDebuggerUrl);
    await once(ws, 'open');
    let serial = 0;
    const pending = new Map();
    ws.addEventListener('message', (event) => {
      const message = JSON.parse(event.data);
      if (message.id) {
        const item = pending.get(message.id);
        pending.delete(message.id);
        if (message.error) item.reject(Error(JSON.stringify(message.error)));
        else item.resolve(message.result);
      }
      if (message.method === 'Runtime.exceptionThrown')
        errors.push(message.params.exceptionDetails.text);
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
      for (let i = 0; i < 400; i++) {
        if (await evaluate(expression)) return;
        await pause(50);
      }
      throw Error(
        `超时: ${expression}\n${await evaluate('document.body.innerText')}\n${errors.join(
          '\n',
        )}\n${await evaluate(
          `JSON.stringify([...document.querySelectorAll('.el-select')].map(el=>el.outerHTML))`,
        )}`,
      );
    };
    const click = async (label) => {
      const expression = `[...document.querySelectorAll('button')].find(el=>el.offsetParent!==null && !el.disabled && el.textContent.trim()===${JSON.stringify(
        label,
      )})`;
      await waitFor(`!!(${expression})`);
      await evaluate(`(${expression}).click()`);
    };
    const contains = (text) => `document.body.innerText.includes(${JSON.stringify(text)})`;
    const clickElement = async (expression) => {
      const point = await evaluate(
        `(()=>{const el=${expression};el.scrollIntoView({block:'center'});const r=el.getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2}})()`,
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
    await call('Emulation.setDeviceMetricsOverride', {
      width: 1440,
      height: 1100,
      deviceScaleFactor: 1,
      mobile: false,
    });
    await call('Runtime.enable');
    await call('Page.navigate', { url: `http://127.0.0.1:${frontendPort}/__strategy_test.html` });
    await waitFor(contains('暂无已登记版本'));
    await waitFor(`document.querySelectorAll('.el-select-dropdown__item').length >= 2`);
    await waitFor(
      `!![...document.querySelectorAll('.el-form-item')].find(el=>el.innerText.includes('受信内置版本'))?.querySelector('input')`,
    );
    await clickElement(
      `[...document.querySelectorAll('.el-form-item')].find(el=>el.innerText.includes('受信内置版本')).querySelector('input')`,
    );
    await waitFor(
      `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.offsetParent!==null && el.textContent.trim()==='builtin-selection@1.0.0')`,
    );
    await evaluate(
      `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.textContent.trim()==='builtin-selection@1.0.0').click()`,
    );
    await click('登记所选版本');
    await waitFor(
      `document.querySelector('.detail')?.innerText.includes('builtin-selection@1.0.0')`,
    );
    await waitFor(`!!document.querySelector('.detail code')?.textContent`);
    const digest = await evaluate(`document.querySelector('.detail code').textContent`);
    assert.match(digest, /^[a-f0-9]{64}$/);
    assert.equal(
      await evaluate(`document.querySelector('.detail').innerText.includes('尚未接入运行框架')`),
      true,
    );
    assert.equal(
      await evaluate(`document.querySelector('.detail').innerText.includes('false')`),
      true,
    );
    assert.equal(
      await evaluate(`document.querySelectorAll('.detail input').length`),
      0,
      '固定定义只读',
    );
    await click('重新检查原字节与依赖');
    await waitFor(
      `![...document.querySelectorAll('button')].some(el=>el.textContent.includes('重新检查原字节') && el.disabled)`,
    );
    const persisted = await evaluate(
      `(async()=>{const r=await(await fetch('/api/v1/research/strategy-implementations/builtin-selection/versions/1.0.0')).json();return r.data})()`,
    );
    assert.equal(persisted.latestCheck.declarationStatus, 'PASSED');
    assert.equal(persisted.latestCheck.dependencyStatus, 'SATISFIED');
    assert.equal(persisted.digest, digest);
    await call('Page.reload');
    await waitFor(
      `document.querySelector('.detail code')?.textContent===${JSON.stringify(digest)}`,
    );
    await waitFor(`document.querySelector('.detail')?.innerText.includes('固定参数定义')`);
    assert.equal(await evaluate(`new URL(location.href).searchParams.get('version')`), '1.0.0');
    assert.equal(
      await evaluate(`document.querySelector('.detail').innerText.includes('固定参数定义')`),
      true,
    );
    assert.deepEqual(errors, []);
    await fs.writeFile(
      resultFile,
      JSON.stringify({
        implementationCode: persisted.implementationCode,
        version: persisted.version,
        digest,
        declarationStatus: persisted.latestCheck.declarationStatus,
        dependencyStatus: persisted.latestCheck.dependencyStatus,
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
