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
  'account securities: Chrome settles an order and reloads order, position and cash through Gateway',
  { timeout: 150000 },
  async () => {
    const gateway = process.env.ACCOUNT_GATEWAY_URL;
    const resultFile = process.env.ACCOUNT_E2E_RESULT_FILE;
    const coordinationDir = process.env.ACCOUNT_E2E_COORD_DIR;
    const frontendPort = Number(process.env.ACCOUNT_FRONTEND_PORT || 8888);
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
          // 默认正式开发Origin；Java隔离编排可指定端口并同步限定Gateway Origin。
          host: 'localhost',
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
        url: `http://localhost:${frontendPort}/__account_gateway_test.html`,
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
      await click('模拟委托');
      await formInput('股票代码', '600000.SH');
      await formInput('数量（股）', '10');
      await click('预览');
      await waitFor(contains('生效日 / 参考价'));
      await click('提交委托');
      await waitFor(`![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null)`);
      await waitFor(contains('待处理'));
      assert.ok(coordinationDir, 'controlled business-clock coordination is required');
      await fs.writeFile(path.join(coordinationDir, 'order-pending'), 'ready');
      for (let i = 0; i < 400; i++) {
        try {
          await fs.access(path.join(coordinationDir, 'order-released'));
          break;
        } catch {
          await pause(50);
        }
        if (i === 399) throw Error('Timed out waiting for controlled order settlement');
      }
      await call('Page.reload');
      await waitFor(contains('H-UI-CASH'));
      await evaluate(
        `(()=>{const row=[...document.querySelectorAll('tr')].find(el=>el.innerText.includes('H-UI-CASH'));if(!row)throw Error('Missing account after settlement');row.click();})()`,
      );
      await waitFor(contains('已成交'));
      await waitFor(contains('900.00 元'));
      await waitFor(contains('10.000000000000000000'));
      const filled = await evaluate(
        `(async()=>{const page=await(await fetch('/api/v1/research/accounts')).json();const account=page.data.records.find(row=>row.code==='H-UI-CASH');const orders=await(await fetch('/api/v1/research/accounts/'+account.id+'/orders')).json();const positions=await(await fetch('/api/v1/research/accounts/'+account.id+'/positions')).json();return {account,orders:orders.data,positions:positions.data};})()`,
      );
      assert.equal(filled.account.cash, '900.00');
      assert.equal(filled.orders.total, 1);
      assert.equal(filled.orders.records[0].status, 'FILLED');
      assert.equal(filled.positions.total, 1);
      assert.equal(filled.positions.records[0].quantity, '10.000000000000000000');
      await waitFor(contains('0.00 元'));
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
      await waitFor(contains('1100.00 元'));
      await click('入金');
      await formInput('金额', '200');
      await formInput('原因', '页面外部入金');
      await click('提交');
      await waitFor(
        `![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null)`,
      );
      await waitFor(contains('1100.00 元'));
      await click('出金');
      await formInput('金额', '300.00');
      await formInput('原因', '页面外部出金');
      await click('提交');
      await waitFor(contains('800.00 元'));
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
      await waitFor(contains('800.00 元'));
      await waitFor(contains('页面外部出金'));
      await waitFor(contains('900.000000000000000000'));
      const persisted = await evaluate(
        `(async()=>{const page=await(await fetch('/api/v1/research/accounts')).json();const account=page.data.records.find(row=>row.code==='H-UI-CASH');const ledger=await(await fetch('/api/v1/research/accounts/'+account.id+'/ledger')).json();const orders=await(await fetch('/api/v1/research/accounts/'+account.id+'/orders')).json();const positions=await(await fetch('/api/v1/research/accounts/'+account.id+'/positions')).json();return {account,ledger:ledger.data,orders:orders.data,positions:positions.data};})()`,
      );
      assert.equal(persisted.account.cash, '800.00');
      assert.equal(persisted.account.name, '页面现金账户已编辑');
      assert.equal(persisted.ledger.total, 5);
      assert.equal(persisted.orders.records[0].status, 'FILLED');
      assert.equal(persisted.positions.records[0].quantity, '10.000000000000000000');
      await fs.writeFile(resultFile, JSON.stringify(persisted));
      // 送转可能留下不足一股的余额；页面必须允许小数卖出，并拒绝零数量。
      await click('模拟委托');
      await formInput('股票代码', '600000.SH');
      const directionPoint = await evaluate(
        `(()=>{const item=[...document.querySelectorAll('.el-dialog .el-form-item')].find(el=>el.offsetParent!==null && el.querySelector('label')?.textContent.trim()==='方向');const input=item.querySelector('.el-select input');input.scrollIntoView({block:'center'});const r=input.getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2}})()`,
      );
      await call('Input.dispatchMouseEvent', { type: 'mousePressed', ...directionPoint, button: 'left', clickCount: 1 });
      await call('Input.dispatchMouseEvent', { type: 'mouseReleased', ...directionPoint, button: 'left', clickCount: 1 });
      await waitFor(`[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.offsetParent!==null && el.textContent.trim()==='卖出')`);
      await evaluate(`[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.textContent.trim()==='卖出').click()`);
      await formInput('数量（股）', '0.0');
      await click('预览');
      await waitFor(contains('请输入有效股票代码和数量'));
      await formInput('数量（股）', '0.5');
      await click('预览');
      await waitFor(`document.querySelector('.el-dialog .el-descriptions')?.innerText.includes('生效日 / 参考价')`);
      await click('提交委托');
      await waitFor(`![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null)`);
      const fractionalOrder = await evaluate(
        `(async()=>{const r=await(await fetch('/api/v1/research/accounts/${persisted.account.id}/orders')).json();return r.data.records.find(row=>row.side==='SELL' && row.status==='PENDING')})()`,
      );
      assert.equal(fractionalOrder.quantity, '0.5');
      await waitFor(contains('9.500000000000000000'));
      await rowClick('600000.SH', '取消');
      await waitFor(contains('委托已取消'));
      const releasedPosition = await evaluate(
        `(async()=>{const r=await(await fetch('/api/v1/research/accounts/${persisted.account.id}/positions')).json();return r.data.records[0]})()`,
      );
      assert.equal(releasedPosition.quantity, '10.000000000000000000');
      assert.equal(releasedPosition.availableQuantity, '10.000000000000000000');
      // 日终形成必须经过真实闭市边界，原读及更正均经Gateway持久化。
      await input('input[data-testid="snapshot-date"], [data-testid="snapshot-date"] input', '2026-12-17');
      await click('形成日终快照');
      await waitFor(contains('目标交易日尚未闭市'));
      await fs.writeFile(path.join(coordinationDir, 'snapshots-ready'), 'ready');
      for (let i = 0; i < 400; i++) {
        try { await fs.access(path.join(coordinationDir, 'snapshots-closed')); break; }
        catch { await pause(50); }
        if (i === 399) throw Error('Timed out waiting for market close');
      }
      await click('形成日终快照');
      await waitFor(`document.querySelector('[data-testid="snapshot-detail"]')?.innerText.includes('910.00')`);
      const snapshotPage = await evaluate(`(async()=>await(await fetch('/api/v1/research/accounts/${persisted.account.id}/snapshots')).json())()`);
      assert.equal(snapshotPage.data.total, 1);
      const originalSnapshot = snapshotPage.data.records[0];
      assert.equal(originalSnapshot.cash, '800.00');
      assert.equal(originalSnapshot.marketValue, '110.00');
      assert.equal(originalSnapshot.totalAssets, '910.00');
      // 收益实际消费同一份H原快照；输入草稿变化不能改已保存结果区间。
      await input('input[data-testid="return-start"], [data-testid="return-start"] input', '2026-12-17');
      await input('input[data-testid="return-end"], [data-testid="return-end"] input', '2026-12-17');
      await click('计算并保存收益');
      await waitFor(`document.querySelector('[data-testid="return-detail"]')?.innerText.includes('910.00')`);
      await waitFor(`!!document.querySelector('[data-testid="return-chart"] canvas')`);
      const originalReturn = await evaluate(`(async()=>{const r=await(await fetch('/api/v1/research/accounts/${persisted.account.id}/returns')).json();const d=await(await fetch('/api/v1/research/accounts/${persisted.account.id}/returns/'+r.data.records[0].id)).json();return d.data})()`);
      const originalReturnResult = JSON.parse(originalReturn.resultJson);
      assert.equal(originalReturnResult.points[0].snapshotId, originalSnapshot.id);
      assert.equal(originalReturnResult.points[0].nav, '1.011111111111111111');
      assert.equal(originalReturnResult.points[0].investmentPnl, '10.00');
      assert.equal(originalReturnResult.benchmark.status, 'NOT_CONFIGURED');
      await input('input[data-testid="return-end"], [data-testid="return-end"] input', '2026-12-18');
      assert.ok(await evaluate(`document.querySelector('[data-testid="return-detail"] h4').textContent.includes('2026-12-17 至 2026-12-17')`));
      await fs.writeFile(path.join(coordinationDir, 'snapshot-formed'), originalSnapshot.id);
      for (let i = 0; i < 400; i++) {
        try { await fs.access(path.join(coordinationDir, 'snapshot-source-corrected')); break; }
        catch { await pause(50); }
        if (i === 399) throw Error('Timed out waiting for source correction');
      }
      await call('Page.reload');
      await waitFor(contains('H-UI-CASH'));
      await evaluate(`[...document.querySelectorAll('tr')].find(el=>el.innerText.includes('H-UI-CASH')).click()`);
      await click('查看快照');
      await waitFor(`document.querySelector('[data-testid="snapshot-detail"]')?.innerText.includes('910.00')`);
      await input('input[data-testid="snapshot-reason"], [data-testid="snapshot-reason"] input', '浏览器复核日线修订');
      await click('显式更正');
      await waitFor(`document.querySelector('[data-testid="snapshot-detail"]')?.innerText.includes('920.00')`);
      await waitFor(contains('已有后续修订'));
      await call('Page.reload');
      await waitFor(contains('H-UI-CASH'));
      await evaluate(`[...document.querySelectorAll('tr')].find(el=>el.innerText.includes('H-UI-CASH')).click()`);
      await waitFor(contains('已有后续修订'));
      await evaluate(`(()=>{const section=document.querySelector('[data-testid="account-snapshots"]');const row=[...section.querySelectorAll('tr')].find(el=>el.innerText.includes('已有后续修订'));row.querySelector('button').click()})()`);
      await waitFor(`document.querySelector('[data-testid="snapshot-detail"]')?.innerText.includes('910.00')`);
      const revisions = await evaluate(`(async()=>await(await fetch('/api/v1/research/accounts/${persisted.account.id}/snapshots')).json())()`);
      assert.equal(revisions.data.total, 2);
      assert.equal(revisions.data.records[0].totalAssets, '920.00');
      assert.equal(revisions.data.records[0].reason, '浏览器复核日线修订');
      assert.equal(revisions.data.records[1].totalAssets, '910.00');
      persisted.snapshots = revisions.data.records;
      await click('查看原收益');
      await waitFor(`document.querySelector('[data-testid="return-detail"]')?.innerText.includes('源快照或账户基准已变化')`);
      const staleReturn = await evaluate(`(async()=>{const r=await(await fetch('/api/v1/research/accounts/${persisted.account.id}/returns/${originalReturn.id}')).json();return r.data})()`);
      assert.equal(staleReturn.status, 'STALE');
      assert.equal(staleReturn.resultJson, originalReturn.resultJson);
      await input('input[data-testid="return-start"], [data-testid="return-start"] input', '2026-12-17');
      await input('input[data-testid="return-end"], [data-testid="return-end"] input', '2026-12-17');
      await click('计算并保存收益');
      await waitFor(`document.querySelector('[data-testid="return-detail"]')?.innerText.includes('920.00')`);
      const newReturn = await evaluate(`(async()=>{const r=await(await fetch('/api/v1/research/accounts/${persisted.account.id}/returns')).json();const d=await(await fetch('/api/v1/research/accounts/${persisted.account.id}/returns/'+r.data.records[0].id)).json();return d.data})()`);
      assert.equal(JSON.parse(newReturn.resultJson).points[0].investmentPnl, '20.00');
      assert.equal(JSON.parse(newReturn.resultJson).points[0].nav, '1.022222222222222222');
      assert.notEqual(newReturn.id, originalReturn.id);
      await call('Page.reload');
      await waitFor(contains('H-UI-CASH'));
      await evaluate(`[...document.querySelectorAll('tr')].find(el=>el.innerText.includes('H-UI-CASH')).click()`);
      await waitFor(`document.querySelector('[data-testid="account-returns"]')?.innerText.includes('源已变化，待重算')`);
      await evaluate(`(()=>{const section=document.querySelector('[data-testid="account-returns"]');const row=[...section.querySelectorAll('tr')].find(el=>el.innerText.includes('源已变化，待重算'));row.querySelector('button').click()})()`);
      await waitFor(`document.querySelector('[data-testid="return-detail"]')?.innerText.includes('910.00')`);
      persisted.returns = [originalReturn, newReturn];
      await fs.writeFile(resultFile, JSON.stringify(persisted));
      // 保留真实HTTP，只延迟旧账户响应，检查切换后详情和流水不会串户。
      const second = await evaluate(
        `(async()=>{const r=await(await fetch('/api/v1/research/accounts',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({eventId:'browser-second',code:'H-UI-SECOND',name:'第二账户',initialCash:'50.00'})})).json();return r.data})()`,
      );
      const secondLedger = await evaluate(
        `(async()=>await(await fetch('/api/v1/research/accounts/${second.id}/ledger')).json())()`,
      );
      assert.equal(secondLedger.data.total, 1, 'new account keeps its initial-funds source event');
      await call('Page.reload');
      await waitFor(contains('H-UI-SECOND'));
      slowAccountId = persisted.account.id;
      await evaluate(
        `(()=>{const row=[...document.querySelectorAll('tr')].find(el=>el.innerText.includes('H-UI-CASH'));row.click()})()`,
      );
      for (let i = 0; i < 100 && delayed.length < 6; i++) await pause(20);
      assert.ok(delayed.length >= 6, 'the original account requests must be delayed before switching');
      await evaluate(
        `(()=>{const row=[...document.querySelectorAll('tr')].find(el=>el.innerText.includes('H-UI-SECOND'));row.click()})()`,
      );
      await waitFor(`document.querySelector('h3')?.textContent==='第二账户'`);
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
