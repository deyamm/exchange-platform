/** 使用真实H API的Chrome集成用例；浏览器只连Vite，由Vite代理至正式Gateway。 */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test(
  'account cash: Chrome creates, edits, deposits, withdraws and reloads through Gateway',
  { timeout: 100000 },
  async () => {
    const gateway = process.env.ACCOUNT_GATEWAY_URL;
    const resultFile = process.env.ACCOUNT_E2E_RESULT_FILE;
    assert.ok(gateway, 'isolated Gateway URL is required');
    assert.ok(resultFile, 'account result path is required');

    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'account-gateway-browser-'));
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(
      entry,
      `
        import {createApp} from 'vue';
        import ElementPlus from 'element-plus';
        import 'element-plus/dist/index.css';
        import List from '${frontend}/src/views/account/AccountPage.vue';
        createApp(List).use(ElementPlus).mount('#app');
      `,
    );

    let server, chrome, ws;
    const errors = [];
    let dropCashResponse = false;
    let responseDropped = false;
    let slowAccountId = '';
    const delayed = [];
    try {
      server = await createServer({
        configFile: false,
        root: frontend,
        logLevel: 'error',
        plugins: [
          vue(),
          {
            name: 'account-gateway-test-entry',
            configureServer(vite) {
              vite.middlewares.use((req, res, next) => {
                if (dropCashResponse && req.method === 'POST' && req.url.endsWith('/cash-flows')) {
                  dropCashResponse = false;
                  const chunks = [];
                  req.on('data', (chunk) => chunks.push(chunk));
                  req.on('end', async () => {
                    const response = await fetch(gateway + req.url, {
                      method: 'POST',
                      headers: { 'Content-Type': 'application/json' },
                      body: Buffer.concat(chunks).toString(),
                    });
                    const committed = await response.json();
                    assert.equal(committed.code, 0);
                    responseDropped = true;
                    req.socket.destroy();
                  });
                  return;
                }
                if (
                  slowAccountId &&
                  req.method === 'GET' &&
                  req.url.startsWith('/api/v1/research/accounts/' + slowAccountId)
                ) {
                  delayed.push(next);
                  return;
                }
                if (req.url !== '/__account_gateway_test.html') return next();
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
          debuggingPort = (
            await fs.readFile(`${directory}/profile/DevToolsActivePort`, 'utf8')
          ).split('\n')[0];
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
          throw Error(
            result.exceptionDetails.exception?.description || result.exceptionDetails.text,
          );
        return result.result.value;
      };
      const waitFor = async (expression) => {
        for (let i = 0; i < 400; i++) {
          if (await evaluate(expression)) return;
          await pause(50);
        }
        throw Error(
          `Timed out: ${expression}\n${await evaluate(
            '(document.body?.innerText || "")',
          )}\n${errors.join('\n')}`,
        );
      };
      const click = async (text) => {
        const labels = JSON.stringify(text === '确定' ? ['确定', 'OK'] : [text]);
        await waitFor(
          `[...document.querySelectorAll('button')].some(el=>el.offsetParent!==null && !el.disabled && ${labels}.includes(el.textContent.trim()))`,
        );
        await evaluate(
          `(()=>{const button=[...document.querySelectorAll('button')].find(el=>el.offsetParent!==null && !el.disabled && ${labels}.includes(el.textContent.trim()));if(!button)throw Error('Missing '+${JSON.stringify(
            text,
          )});button.click()})()`,
        );
      };
      const input = async (selector, value) => {
        await waitFor(
          `document.querySelector(${JSON.stringify(
            selector,
          )})?.offsetParent!==null && !!document.querySelector(${JSON.stringify(selector)})`,
        );
        await evaluate(
          `(()=>{const el=document.querySelector(${JSON.stringify(
            selector,
          )});el.value=${JSON.stringify(
            value,
          )};el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));})()`,
        );
      };
      const rowClick = async (key, text) =>
        evaluate(
          `(()=>{const row=[...document.querySelectorAll('tr')].find(el=>el.innerText.includes(${JSON.stringify(
            key,
          )}) && [...el.querySelectorAll('button')].some(button=>button.textContent.trim()===${JSON.stringify(
            text,
          )}));const button=row&&[...row.querySelectorAll('button')].find(el=>el.textContent.trim()===${JSON.stringify(
            text,
          )});if(!button)throw Error('Missing row action');button.click()})()`,
        );
      const contains = (value) =>
        `(document.body?.innerText || '').includes(${JSON.stringify(value)})`;
      await call('Runtime.enable');
      await call('Page.navigate', {
        url: 'http://localhost:8888/__account_gateway_test.html',
      });

      const formInput = async (label, value) => {
        await waitFor(
          `[...document.querySelectorAll('.el-dialog .el-form-item')].some(el=>el.offsetParent!==null && el.querySelector('label')?.textContent.trim()===${JSON.stringify(
            label,
          )})`,
        );
        await evaluate(
          `(()=>{const item=[...document.querySelectorAll('.el-dialog .el-form-item')].find(el=>el.offsetParent!==null && el.querySelector('label')?.textContent.trim()===${JSON.stringify(
            label,
          )});const input=item?.querySelector('input,textarea');if(!input)throw Error('Missing input '+${JSON.stringify(
            label,
          )});input.value=${JSON.stringify(
            value,
          )};input.dispatchEvent(new Event('input',{bubbles:true}));})()`,
        );
      };
      await waitFor(contains('模拟账户'));
      await click('新建账户');
      await formInput('账户编码', 'H-UI-CASH');
      await formInput('账户名称', '页面现金账户');
      await formInput('初始资金', '1000.00');
      await formInput('指数基准', '000300.SH');
      // 同一个事件循环连击，组件必须阻止第二次提交。
      await evaluate(
        `(()=>{const button=[...document.querySelectorAll('.el-dialog button')].find(el=>el.textContent.trim()==='创建');button.click();button.click();})()`,
      );
      await waitFor(contains('1000.00 元'));
      await waitFor(contains('沪深300'));
      await click('入金');
      await formInput('金额', '200.00');
      await formInput('原因', '页面外部入金');
      dropCashResponse = true;
      await click('提交');
      await waitFor(`!!document.querySelector('.el-message--error')`);
      assert.equal(responseDropped, true);
      // 服务已提交但响应丢失，重载后同义金额必须重用未决事件身份。
      await call('Page.reload');
      await waitFor(contains('H-UI-CASH'));
      await evaluate(
        `(()=>{const row=[...document.querySelectorAll('tr')].find(el=>el.innerText.includes('H-UI-CASH'));row.click()})()`,
      );
      await waitFor(contains('1200.00 元'));
      await click('入金');
      await formInput('金额', '200');
      await formInput('原因', '页面外部入金');
      await click('提交');
      await waitFor(
        `![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null)`,
      );
      await waitFor(contains('1200.00 元'));
      await click('出金');
      await formInput('金额', '300.00');
      await formInput('原因', '页面外部出金');
      await click('提交');
      await waitFor(contains('900.00 元'));
      await click('编辑资料');
      await formInput('账户名称', '页面现金账户已编辑');
      await formInput('指数基准', '');
      await click('保存');
      await waitFor(contains('未设置基准'));
      await waitFor(contains('页面现金账户已编辑'));
      await click('停用');
      await waitFor(
        `[...document.querySelectorAll('button')].some(el=>el.textContent.trim()==='启用')`,
      );
      await click('启用');
      await waitFor(
        `[...document.querySelectorAll('button')].some(el=>el.textContent.trim()==='停用')`,
      );
      await call('Page.reload');
      await waitFor(contains('H-UI-CASH'));
      await evaluate(
        `(()=>{const row=[...document.querySelectorAll('tr')].find(el=>el.innerText.includes('H-UI-CASH'));if(!row)throw Error('Missing account');row.click();})()`,
      );
      await waitFor(contains('900.00 元'));
      await waitFor(contains('页面外部出金'));
      await waitFor(contains('900.000000000000000000'));
      const persisted = await evaluate(
        `(async()=>{const page=await(await fetch('/api/v1/research/accounts')).json();const account=page.data.records.find(row=>row.code==='H-UI-CASH');const ledger=await(await fetch('/api/v1/research/accounts/'+account.id+'/ledger')).json();return {account,ledger:ledger.data};})()`,
      );
      assert.equal(persisted.account.cash, '900.00');
      assert.equal(persisted.account.name, '页面现金账户已编辑');
      assert.equal(persisted.ledger.total, 3);
      await fs.writeFile(resultFile, JSON.stringify(persisted));
      // 保留真实HTTP，只延迟旧账户响应，检查切换后详情和流水不会串户。
      const second = await evaluate(
        `(async()=>{const r=await(await fetch('/api/v1/research/accounts',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({eventId:'browser-second',code:'H-UI-SECOND',name:'第二账户',initialCash:'50.00'})})).json();return r.data})()`,
      );
      await call('Page.reload');
      await waitFor(contains('H-UI-SECOND'));
      slowAccountId = persisted.account.id;
      await evaluate(
        `(()=>{const row=[...document.querySelectorAll('tr')].find(el=>el.innerText.includes('H-UI-CASH'));row.click()})()`,
      );
      for (let i = 0; i < 100 && delayed.length < 3; i++) await pause(20);
      assert.equal(delayed.length, 3);
      await evaluate(
        `(()=>{const row=[...document.querySelectorAll('tr')].find(el=>el.innerText.includes('H-UI-SECOND'));row.click()})()`,
      );
      await waitFor(
        `document.querySelector('h3')?.textContent==='第二账户' && document.querySelector('.ledger')?.innerText.includes('50.00')`,
      );
      slowAccountId = '';
      delayed.splice(0).forEach((next) => next());
      await pause(500);
      assert.equal(await evaluate(`document.querySelector('h3').textContent`), '第二账户');
      assert.equal(
        await evaluate(`document.querySelector('.ledger').innerText.includes('页面外部出金')`),
        false,
      );
      // 真实业务拒绝后对话框可重试，旧余额及流水保持一致。
      await click('出金');
      await formInput('金额', '51.00');
      await formInput('原因', '超额拒绝');
      await click('提交');
      await waitFor(contains('可用资金不足'));
      assert.equal(await evaluate(`document.querySelector('h3').textContent`), '第二账户');
      const unchanged = await evaluate(
        `(async()=>{const r=await(await fetch('/api/v1/research/accounts/${second.id}')).json();return r.data.cash})()`,
      );
      assert.equal(unchanged, '50.00');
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
