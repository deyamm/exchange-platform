/** 真实Chrome→Gateway→research→Python→隔离SQL；独立Vite挂载正式页面及Router。 */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('固定模板登记、原定义、实现引用及刷新', { timeout: 115000 }, async () => {
  const gateway = process.env.STRATEGY_GATEWAY_URL;
  const resultFile = process.env.STRATEGY_E2E_RESULT_FILE;
  const frontendPort = Number(process.env.STRATEGY_FRONTEND_PORT);
  assert.ok(gateway && resultFile && frontendPort, '必须由隔离Java编排提供环境');
  const frontend = path.resolve(__dirname, '..');
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 's02-browser-'));
  const entry = path.join(directory, 'entry.js');
  await fs.writeFile(
    entry,
    `
    import {createApp} from 'vue';
    import {createRouter, createWebHistory} from 'vue-router';
    import ElementPlus from 'element-plus';
    import 'element-plus/dist/index.css';
    import Page from '${frontend}/src/views/strategies/templates/StrategyTemplatePage.vue';
    import DetailPage from '${frontend}/src/views/strategies/templates/StrategyTemplateDetailPage.vue';
    const router=createRouter({history:createWebHistory(), routes:[{path:'/strategies/templates',component:Page},{path:'/strategies/templates/detail',component:DetailPage},{path:'/:pathMatch(.*)*', component:Page}]});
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
          name: 's02-production-page',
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
    await waitFor(contains('暂无已登记模板版本'));
    const implementations = await evaluate(`(async()=>{
      const catalog=await(await fetch('/api/v1/research/strategy-implementations/builtins')).json();
      for(const item of catalog.data) {
        const result=await(await fetch('/api/v1/research/strategy-implementations',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(item)})).json();
        if(result.code!==0) throw Error(JSON.stringify(result));
      }
      return catalog.data;
    })()`);
    assert.ok(implementations.length >= 7);
    for (const suffix of [
      'selection',
      'timing',
      'position',
      'exit-risk',
      'complete',
      'composite',
    ]) {
      if (suffix !== 'selection') {
        await click('返回列表');
        await waitFor(`!!document.querySelector('.builtin-registration')`);
      }
      const identity = 'template-' + suffix + '@1.0.0';
      await clickElement(
        `[...document.querySelectorAll('.el-form-item')].find(el=>el.innerText.includes('内置模板版本')).querySelector('input')`,
      );
      await waitFor(
        `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.offsetParent!==null && el.textContent.trim()===${JSON.stringify(
          identity,
        )})`,
      );
      await evaluate(
        `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.textContent.trim()===${JSON.stringify(
          identity,
        )}).click()`,
      );
      await click('登记所选版本');
      await waitFor(
        `document.querySelector('.detail')?.innerText.includes(${JSON.stringify(identity)})`,
      );
      await waitFor(`document.querySelector('.detail')?.innerText.includes('最近静态检查通过')`);
    }
    const persisted = await evaluate(
      `(async()=>{const r=await(await fetch('/api/v1/research/strategy-templates/template-composite/versions/1.0.0')).json();return r.data})()`,
    );
    assert.equal(persisted.kind, 'COMPLETE');
    assert.equal(persisted.stage, null);
    assert.equal(persisted.availability, 'REFERENCEABLE');
    assert.equal(persisted.implementationCode, 'builtin-composite');
    assert.match(persisted.implementationDigest, /^[a-f0-9]{64}$/);
    assert.equal(
      await evaluate(`document.querySelectorAll('.parameters-card input').length`),
      0,
      '固定定义只读',
    );
    assert.equal(
      await evaluate(
        `document.querySelector('.detail a').getAttribute('href').includes('code=builtin-composite')`,
      ),
      true,
    );
    await click('重新检查');
    await waitFor(
      `![...document.querySelectorAll('button')].some(el=>el.textContent.includes('重新检查') && el.disabled)`,
    );
    await call('Page.reload');
    await waitFor(
      `document.querySelector('.identity')?.textContent===${JSON.stringify(
        'template-composite@1.0.0',
      )}`,
    );
    await evaluate(
      `[...document.querySelectorAll('.el-collapse-item__header')].find(el=>el.textContent.includes('文件摘要')).click()`,
    );
    await waitFor(
      `document.querySelector('.overview-card code')?.textContent===${JSON.stringify(
        persisted.implementationDigest,
      )}`,
    );
    assert.equal(
      await evaluate(`new URL(location.href).searchParams.get('code')`),
      'template-composite',
    );
    assert.equal(await evaluate(`new URL(location.href).searchParams.get('version')`), '1.0.0');
    assert.deepEqual(errors, []);
    await fs.writeFile(resultFile, JSON.stringify(persisted));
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
