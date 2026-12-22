/** 使用真实P API的Chrome集成用例；浏览器只连Vite，由Vite代理至正式Gateway。 */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test(
  'portfolio valuation: Chrome calculates through production Gateway and reads the persisted original',
  { timeout: 80000 },
  async () => {
    const gateway = process.env.PORTFOLIO_GATEWAY_URL;
    const spec = JSON.parse(process.env.PORTFOLIO_E2E_SPEC || '{}');
    const portfolioId = spec.id;
    const resultFile = process.env.PORTFOLIO_E2E_RESULT_FILE;
    assert.ok(gateway, 'isolated Gateway URL is required');
    assert.ok(portfolioId, 'isolated portfolio id is required');
    assert.ok(resultFile, 'snapshot result path is required');

    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'portfolio-gateway-browser-'));
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(
      entry,
      `
        import {createApp} from 'vue';
        import ElementPlus from 'element-plus';
        import 'element-plus/dist/index.css';
        import {createMemoryHistory,createRouter} from 'vue-router';
        import Detail from '${frontend}/src/views/portfolio/PortfolioDetailPage.vue';
        import List from '${frontend}/src/views/portfolio/PortfolioPage.vue';
        const router=createRouter({history:createMemoryHistory(),routes:[{path:'/portfolio/:id',component:Detail},{path:'/portfolio',component:List}]});
        window.testRouter=router;
        await router.push(${JSON.stringify(spec.crud)} && !sessionStorage.getItem('portfolio-crud-complete')?'/portfolio':'/portfolio/${portfolioId}');
        await router.isReady();
        createApp({template:'<router-view />'}).use(router).use(ElementPlus).mount('#app');
      `,
    );

    let server, chrome, ws;
    const errors = [];
    try {
      server = await createServer({
        configFile: false,
        root: frontend,
        logLevel: 'error',
        plugins: [
          vue(),
          {
            name: 'portfolio-gateway-test-entry',
            configureServer(vite) {
              vite.middlewares.use((req, res, next) => {
                if (req.url !== '/__portfolio_gateway_test.html') return next();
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
            { find: 'vue-router', replacement: path.join(frontend, 'node_modules/vue-router') },
            { find: '/@', replacement: path.join(frontend, 'src') },
            {
              find: 'vue',
              replacement: path.join(frontend, 'node_modules/vue/dist/vue.esm-bundler.js'),
            },
            { find: 'element-plus', replacement: path.join(frontend, 'node_modules/element-plus') },
          ],
        },
        server: {
          // 与Gateway正式application.yml允许的本地开发Origin一致；端口占用时明确失败。
          host: 'localhost',
          port: 8888,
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
          debuggingPort = (await fs.readFile(`${directory}/profile/DevToolsActivePort`, 'utf8')).split(
            '\n',
          )[0];
          break;
        } catch {
          await pause(100);
        }
      }
      assert.ok(debuggingPort, 'Chrome must start');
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
          `Timed out: ${expression}\n${await evaluate('(document.body?.innerText || "")')}\n${errors.join('\n')}`,
        );
      };
      const click = async (text) => {
        const labels = JSON.stringify(text === '确定' ? ['确定', 'OK'] : [text]);
        await waitFor(`[...document.querySelectorAll('button')].some(el=>el.offsetParent!==null && !el.disabled && ${labels}.includes(el.textContent.trim()))`);
        await evaluate(
          `(()=>{const button=[...document.querySelectorAll('button')].find(el=>el.offsetParent!==null && !el.disabled && ${labels}.includes(el.textContent.trim()));if(!button)throw Error('Missing '+${JSON.stringify(text)});button.click()})()`,
        );
      };
      const input = async (selector, value) => {
        await waitFor(`document.querySelector(${JSON.stringify(selector)})?.offsetParent!==null && !!document.querySelector(${JSON.stringify(selector)})`);
        await evaluate(
          `(()=>{const el=document.querySelector(${JSON.stringify(selector)});el.value=${JSON.stringify(value)};el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));})()`,
        );
      };
      const rowClick = async (key, text) => evaluate(
        `(()=>{const row=[...document.querySelectorAll('tr')].find(el=>el.innerText.includes(${JSON.stringify(key)}) && [...el.querySelectorAll('button')].some(button=>button.textContent.trim()===${JSON.stringify(text)}));const button=row&&[...row.querySelectorAll('button')].find(el=>el.textContent.trim()===${JSON.stringify(text)});if(!button)throw Error('Missing row action');button.click()})()`,
      );
      const contains = (value) => `(document.body?.innerText || '').includes(${JSON.stringify(value)})`;
      await call('Runtime.enable');
      await call('Page.navigate', {
        url: 'http://localhost:8888/__portfolio_gateway_test.html',
      });

      if (spec.crud) {
        await waitFor(contains('INT-BROWSER-GATEWAY'));
        await click('新建组合');
        await input('.el-dialog input[maxlength="64"]', 'INT-UI-CRUD');
        await input('.el-dialog input[maxlength="100"]', '浏览器主档');
        await click('保存');
        await waitFor(`![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null) && ${contains('INT-UI-CRUD')}`);
        await rowClick('INT-UI-CRUD', '编辑');
        await input('.el-dialog input[maxlength="100"]', '浏览器已编辑');
        await click('保存');
        await waitFor(`![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null) && ${contains('浏览器已编辑')}`);
        await rowClick('INT-UI-CRUD', '复制');
        await input('.el-dialog input[maxlength="64"]', 'INT-UI-COPY');
        await input('.el-dialog input[maxlength="100"]', '浏览器副本');
        await click('保存');
        await waitFor(`![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null) && ${contains('INT-UI-COPY')}`);
        await rowClick('INT-UI-CRUD', '删除');
        await waitFor(`document.querySelector('.el-message-box')`);
        await click('确定');
        await waitFor(`!${contains('INT-UI-CRUD')}`);
        await rowClick('INT-UI-COPY', '归档');
        await waitFor(`document.querySelector('.el-message-box')`);
        await pause(350);
        await click('确定');
        await waitFor(`[...document.querySelectorAll('tr')].some(el=>el.innerText.includes('INT-UI-COPY') && el.innerText.includes('已归档'))`);
        await evaluate(`sessionStorage.setItem('portfolio-crud-complete','1')`);
        await evaluate(`window.testRouter.push('/portfolio/${portfolioId}')`);
      }
      await waitFor(`document.querySelector('.el-date-editor input') && !document.querySelector('.valuations .el-loading-mask')`);
      if (spec.startEmpty) await waitFor(contains('尚无成功估值；发布初始1.0不属于日终结果'));
      if (spec.revisionDate) {
        await rowClick(spec.revisionDate, '显式修订');
        await waitFor(`document.querySelector('.el-message-box input')`);
        await pause(350);
        await input('.el-message-box input', '隔离来源现金分红更正');
        await click('确定');
      } else if (!spec.readOnly) {
        await evaluate(
          `(()=>{const input=document.querySelector('.el-date-editor input');input.value=${JSON.stringify(spec.throughDate)};input.dispatchEvent(new Event('input',{bubbles:true}));input.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',bubbles:true}));input.blur()})()`,
        );
        await pause(300);
        await click('顺序补算');
      }
      await waitFor(contains(spec.expectedNav));
      if (spec.expectedDays !== undefined) await waitFor(contains(`本次完成${spec.expectedDays}个交易日`));
      for (const text of spec.expectedText || []) await waitFor(contains(text));
      await waitFor(contains(`当前权重与现金漂移来自 ${spec.expectedDate} 原快照`));
      // 整页重载后必须仍能读到原事实；每个场景再对照SQL，而非只检查计算响应。
      await call('Page.reload');
      await waitFor(contains(spec.expectedNav));
      await waitFor(contains(`当前权重与现金漂移来自 ${spec.expectedDate} 原快照`));
      await evaluate(
        `(()=>{const row=[...document.querySelectorAll('.valuations tr')].find(el=>el.innerText.includes(${JSON.stringify(spec.expectedDate)})&&el.innerText.includes('有效原记录'));if(!row)throw Error('Missing valid snapshot');[...row.querySelectorAll('button')].find(el=>el.textContent.trim()==='原依据').click()})()`,
      );
      await waitFor(`document.querySelector('.el-dialog__body')?.innerText.includes('原快照')`);
      const snapshotId = await evaluate(
        `(()=>{const text=document.querySelector('.el-dialog__body').innerText;return text.match(/原快照\\s+([^\\s·]+)/)?.[1]||null})()`,
      );
      assert.ok(snapshotId, 'the original snapshot id must be shown by the page');
      await fs.writeFile(resultFile, snapshotId);
      assert.deepEqual(errors, []);
    } finally {
      if (ws) ws.close();
      if (chrome) {
        chrome.kill('SIGTERM');
        await once(chrome, 'exit').catch(() => {});
      }
      if (server) await server.close();
      await fs.rm(directory, { recursive: true, force: true });
    }
  },
);
