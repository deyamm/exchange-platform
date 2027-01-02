/** P0/P1工作台的真实Vue/Element Plus/Chrome交互；HTTP桩不证明真实账务集成。 */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test(
  'account workspace: navigation, financial actions, original facts, invalidation, state retention and route isolation',
  { timeout: 120000 },
  async () => {
    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'target-scope-index-'));
    const mock = path.join(directory, 'mock.ts');
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(
      mock,
      `export default {
      async get(url, config) { return window.fixture.get(url, config); },
      async post(url, body) { return window.fixture.write(url, body); },
      async put(url, body) { return window.fixture.write(url, body); },
    };`,
    );
    await fs.writeFile(
      entry,
      `
      import {createApp} from 'vue';
      import ElementPlus from 'element-plus';
      import 'element-plus/dist/index.css';
      import {createRouter,createMemoryHistory} from 'vue-router';
      import {dynamicRoutes} from '${frontend}/src/router/route.ts';
      import List from '${frontend}/src/views/account/simulation/AccountPage.vue';
      import Detail from '${frontend}/src/views/account/simulation/AccountDetailPage.vue';
      const accounts = ['H1','H2','H3'].map((id,index)=>({id,code:'ACCOUNT-'+id,name:'工作台账户'+(index+1),accountType:'DAILY',currency:'CNY',managementMode:id==='H3'?'STRATEGY':'CUSTOM',status:'ENABLED',initialCash:'10000.00',cash:'7000.00',available:'6500.00',frozen:'500.00',shares:'10000',segment:1,valuationKind:'SECURITIES',version:1,businessTime:'2026-12-30T10:00:00+08:00',description:'账户说明',benchmark:null}));
      const point=(date,nav,status='VALID',block=1)=>({tradeDate:date,snapshotId:'SN1',segment:1,block,status,diagnostic:status==='MISSING'?'缺少快照':null,nav,dailyReturn:nav?'0.01':null,segmentReturn:nav?'0.03':null,cash:'6000.00',frozen:'0.00',marketValue:'4300.00',totalAssets:'10300.00',shares:'10000',netContributions:'10000.00',investmentPnl:'300.00',realizedPnl:'120.00',unrealizedPnl:'180.00',dividends:'0.00',fees:'5.00',reconciliationDifference:'0.00'});
      const result={schemaVersion:1,calculationVersion:'h-returns-v1',startDate:'2026-12-17',endDate:'2026-12-22',points:[point('2026-12-17','1.00'),point('2026-12-18',null,'MISSING',null),point('2026-12-21','1.02','VALID',2),point('2026-12-22','1.03','VALID',2)],summary:{status:'UNAVAILABLE',intervalReturn:null,intervalNetFlow:'0.00',intervalInvestmentPnl:'300.00',currentSegmentReturn:'0.03',validSamples:3,diagnostic:'所选区间包含缺失日终'},benchmark:{status:'BASIS_UNKNOWN',code:null,name:null,diagnostic:'基准口径未知',seriesType:null,returnBasis:null,commonDates:[],points:[],accountReturn:null,benchmarkReturn:null,excessReturn:null}};
      const saved={id:'R1',startDate:result.startDate,endDate:result.endDate,createdAt:'2026-12-23T16:00:00+08:00',status:'CURRENT',diagnostic:null,benchmarkCode:null,resultJson:JSON.stringify(result),inputJson:'{"original":true}'};
      const snapshot={id:'SN1',tradeDate:'2026-12-22',revision:1,previousId:null,reason:'首次形成',accountVersion:1,cash:'6000.00',frozen:'0.00',marketValue:'4300.00',totalAssets:'10300.00',formedAt:'2026-12-22T16:00:00+08:00',status:'VALID',invalidatedBy:null,basisJson:'{"saved":true}',positions:[{assetCode:'600000.SH',assetName:'历史持仓',quantity:'100',frozenQuantity:'0',averageCost:'40',price:'43',marketValue:'4300.00',sourceDate:'2026-12-22',valuationStatus:'VALUED',evidenceJson:'{"price":43}'}]};
      window.fixture={calls:[],writes:[],router:null,snapshot,saved,result,positionsFail:false,empty:false,disabled:false,held:null,release:null,cashHeld:null,cashRelease:null, get(url,config){
        this.calls.push({url,params:config?.params});
        if(url==='/api/v1/research/accounts')return {records:accounts,total:3};
        const id=url.split('/')[5]; const account=accounts.find(a=>a.id===id);
        if(account && url.endsWith('/'+id))return {...structuredClone(account),status:this.disabled?'DISABLED':account.status};
        if(url.endsWith('/reconciliation'))return {cash:account.cash,ledgerCash:account.cash,frozen:account.frozen,ledgerFrozen:account.frozen,reserved:account.frozen,consistent:true};
        if(url.endsWith('/ledger'))return {records:[{id:'L'+(config?.params?.pageNo||1),businessTime:'2026-12-30T10:00:00+08:00',eventType:'DEPOSIT',reason:'流水第'+(config?.params?.pageNo||1)+'页',cashDelta:'100.00',cashAfter:account.cash}],total:41};
        if(url.endsWith('/positions')){if(this.positionsFail)throw Error('行情读取失败'); if(this.held===id)return new Promise(resolve=>this.release=()=>resolve({records:[{assetCode:'OLD',assetName:'旧账户迟到持仓',quantity:'1',availableQuantity:'1',averageCost:'1',marketValue:'1',unrealizedPnl:'0',valuationStatus:'VALUED'}],total:1}));return {records:[{assetCode:'600000.SH',assetName:'当前持仓',quantity:'100',availableQuantity:'80',averageCost:'40',marketValue:'4500.00',unrealizedPnl:'500.00',valuationDate:'2026-12-29',valuationStatus:'VALUED'}],total:1};}
        if(url.endsWith('/orders'))return {records:this.order?[this.order]:[],total:this.order?1:0};
        if(url.endsWith('/corporate-actions'))return {records:[{id:'CA1',exDate:'2026-12-20',assetCode:'600000.SH',sourceKey:'EVENT-1',appliedAt:'2026-12-20T09:15:00',resultJson:'公司行动完整结果',sourceJson:'公司行动来源证据'}],total:1};
        if(url.endsWith('/snapshots')&&this.empty)return {records:[],total:0};
        if(url.endsWith('/snapshots'))return {records:[structuredClone(this.snapshot),...(this.oldSnapshot?[this.oldSnapshot]:[])],total:this.oldSnapshot?2:1};
        if(url.includes('/snapshots/'))return structuredClone(url.endsWith('/SN1')&&this.oldSnapshot?this.oldSnapshot:this.snapshot);
        if(url.endsWith('/daily-valuations'))return null;
        if(url.endsWith('/returns/series'))return this.empty?null:{...structuredClone(this.saved),id:null,startDate:config?.params?.startDate||this.saved.startDate,endDate:config?.params?.endDate||this.saved.endDate};
        if(url.endsWith('/returns')&&this.empty)return {records:[],total:0};
        if(url.endsWith('/returns'))return {records:[{...structuredClone(this.saved),resultJson:null,inputJson:null}],total:1};
        if(url.includes('/returns/'))return structuredClone(this.saved);
        if(url.endsWith('/strategy-runtime'))return id==='H3'?{id:'B1',version:'V1',arrangement:{DECISION:'09:14:00'},confirmationMode:'MANUAL',instanceId:'I3',instance:{id:'I3',revision:1,status:'RUNNING'}}:null;
        if(url.endsWith('/strategy-runtime/history'))return {records:[],total:0,bindings:[]};
        return {records:[],total:0};
      }, async write(url,body){this.writes.push({url,body:structuredClone(body)});const id=url.split('/')[5];const account=accounts.find(a=>a.id===id);
        if(url.endsWith('/cash-flows')){if(this.cashHeld===id)await new Promise(resolve=>this.cashRelease=resolve);account.cash='7100.00';account.available='6600.00';account.version++;return structuredClone(account);}
        if(url.endsWith('/orders/preview'))return {...body,assetName:'预览股票',effectiveDate:'2026-12-31',referencePrice:'43',fee:'0',requiredCash:'4300',availableCash:'6500',availableQuantity:'80',fingerprint:'FP1'};
        if(url.endsWith('/orders')){this.order={id:'O1',...body,status:'PENDING',effectiveDate:'2026-12-31',referencePrice:'43',diagnostic:null};account.version++;return this.order;}
        if(url.endsWith('/cancel')){this.order.status='CANCELLED';account.version++;return this.order;}
        if(url.endsWith('/corrections')){this.oldSnapshot={...this.snapshot,status:'SUPERSEDED'};this.snapshot={...this.snapshot,id:'SN2',revision:2,previousId:'SN1',reason:body.reason};this.saved.status='STALE';this.saved.diagnostic='源快照已变化，保留原结果，请显式重算';return structuredClone(this.snapshot);}
        if(url.endsWith('/returns')){this.saved={...this.saved,id:'R2',startDate:body.startDate,endDate:body.endDate,status:'CURRENT',diagnostic:null};return structuredClone(this.saved);}
        if(url.endsWith('/'+id)){account.name=body.name;account.version++;return structuredClone(account);}
        throw Error('Unexpected write '+url);
      }};
      const routes = dynamicRoutes[0].children.find(route => route.path === '/account').children.filter(route => ['account','accountDetail'].includes(route.name));
      void List; void Detail;
      const router = createRouter({history:createMemoryHistory(),routes:[{path:'/account',redirect:'/account/simulation'},...routes]});
      window.fixture.router = router;
      await router.push('/account'); await router.isReady();
      document.body.style.cssText='margin:0;background:#f4f6fa;font-family:Arial,sans-serif';
      createApp({template:'<div style="padding:24px;margin-left:220px"><router-view /></div>'}).use(router).use(ElementPlus).mount('#app');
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
            name: 'scope-test-entry',
            configureServer(server) {
              server.middlewares.use((req, res, next) => {
                if (req.url !== '/__scope_test.html') return next();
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
            { find: '/@/utils/http', replacement: mock },
            { find: 'vue-router', replacement: path.join(frontend, 'node_modules/vue-router') },
            { find: '/@', replacement: path.join(frontend, 'src') },
            {
              find: 'vue',
              replacement: path.join(frontend, 'node_modules/vue/dist/vue.esm-bundler.js'),
            },
            { find: 'element-plus', replacement: path.join(frontend, 'node_modules/element-plus') },
          ],
        },
        server: { host: '127.0.0.1', port: 0, fs: { allow: [frontend, directory] } },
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
      let port;
      for (let i = 0; i < 100; i++) {
        try {
          port = (await fs.readFile(`${directory}/profile/DevToolsActivePort`, 'utf8')).split(
            '\n',
          )[0];
          break;
        } catch {
          await pause(100);
        }
      }
      assert.ok(port, 'Chrome must start');
      const tabs = await (await fetch(`http://127.0.0.1:${port}/json/list`)).json();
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
        for (let i = 0; i < 100; i++) {
          if (await evaluate(expression)) return;
          await pause(50);
        }
        throw Error(
          `Timed out: ${expression}\n${await evaluate('document.body.innerText')}\n${errors.join(
            '\n',
          )}`,
        );
      };
      await call('Runtime.enable');
      await call('Emulation.setDeviceMetricsOverride', {
        width: 1430,
        height: 1100,
        deviceScaleFactor: 1,
        mobile: false,
      });
      await call('Page.navigate', {
        url: `http://127.0.0.1:${server.httpServer.address().port}/__scope_test.html`,
      });
      const click = async (selector, text) => {
        await evaluate(
          `(() => { const els=[...document.querySelectorAll(${JSON.stringify(
            selector,
          )})].filter(e=>e.getClientRects().length); const el=els.find(e=>e.textContent.trim()===${JSON.stringify(
            text,
          )}); if(!el)throw Error('Missing '+${JSON.stringify(text)});el.click();})()`,
        );
      };
      const input = async (selector, value) => {
        await evaluate(
          `(() => { const el=[...document.querySelectorAll(${JSON.stringify(
            selector,
          )})].find(e=>e.getClientRects().length);if(!el)throw Error('Missing input '+${JSON.stringify(
            selector,
          )});el.value=${JSON.stringify(
            value,
          )};el.dispatchEvent(new Event('input',{bubbles:true}));})()`,
        );
      };
      const tab = async (name) => {
        await click('.account-workspaces > .el-tabs__header [role=tab]', name);
      };
      const visibleText = (selector, text) =>
        `(()=>{return [...document.querySelectorAll(${JSON.stringify(
          selector,
        )})].some(el=>el.getClientRects().length&&el.innerText.includes(${JSON.stringify(
          text,
        )}));})()`;
      await waitFor(
        `document.querySelectorAll('.account-page .el-table__body-wrapper tbody tr').length === 3`,
      );
      await evaluate(
        `[...document.querySelector('.account-page .el-table__body-wrapper tbody tr').querySelectorAll('button')].find(e=>e.textContent.trim()==='详情').click()`,
      );
      await waitFor(visibleText('.account-header', '工作台账户1'));
      await waitFor(visibleText('.account-overview', '10300.00'));
      await waitFor(`!!document.querySelector('[data-testid=return-chart] canvas')`);
      assert.equal(
        await evaluate(`document.querySelector('#tab-overview').getAttribute('aria-selected')`),
        'true',
      );
      assert.equal(await evaluate(`window.fixture.writes.length`), 0, 'entry performs reads only');
      assert.equal(
        await evaluate(`document.querySelector('.metrics-grid').innerText.includes('7000.00')`),
        true,
        'current cash remains separate from historical 6000',
      );
      assert.equal(
        await evaluate(`document.querySelector('.metrics-grid').innerText.includes('—')`),
        true,
        'unavailable return is not zero',
      );
      assert.equal(await evaluate(`document.querySelector('#tab-strategy')===null`), true);
      await pause(350);
      let shot = await call('Page.captureScreenshot', {
        format: 'png',
        captureBeyondViewport: false,
      });
      await fs.writeFile('/tmp/task-opt-002-overview.png', Buffer.from(shot.data, 'base64'));
      await tab('资金管理');
      await waitFor(visibleText('#pane-funds', '流水第1页'));
      await click('#pane-funds .el-pager li', '2');
      await waitFor(visibleText('#pane-funds', '流水第2页'));
      await tab('收益分析');
      await waitFor(visibleText('[data-testid=return-detail]', '2026-12-17 至 2026-12-22'));
      await input(
        'input[data-testid=return-start], [data-testid=return-start] input',
        '2026-12-21',
      );
      await input('input[data-testid=return-end], [data-testid=return-end] input', '2026-12-22');
      await click('.daily-region [role=tab]', '盈亏分析');
      await waitFor(visibleText('.daily-region', '已实现盈亏'));
      await tab('资金管理');
      await waitFor(visibleText('#pane-funds', '流水第2页'));
      await click('#pane-funds button', '入金');
      await input('.el-dialog input[inputmode=decimal]', '100');
      await input('.el-dialog input[maxlength="500"]', '浏览器入金');
      await click('.el-dialog button', '提交');
      await waitFor(visibleText('.fund-metrics', '7100.00'));
      await tab('收益分析');
      assert.equal(
        await evaluate(
          `document.querySelector('input[data-testid=return-start], [data-testid=return-start] input').value`,
        ),
        '2026-12-21',
      );
      assert.equal(
        await evaluate(
          `document.querySelector('.daily-region [aria-selected=true]').textContent.trim()`,
        ),
        '盈亏分析',
      );
      assert.equal(
        await evaluate(
          `document.querySelector('[data-testid=return-detail] h4').textContent.includes('2026-12-17')`,
        ),
        true,
        'input changes never relabel original results',
      );
      await click('#pane-returns button', '已保存报告');
      await waitFor(visibleText('.el-drawer', '已保存收益报告'));
      const before = await evaluate(`window.fixture.writes.length`);
      await click('.el-drawer button', '查看收益');
      await waitFor(
        `!document.querySelector('.el-drawer__wrapper')||![...document.querySelectorAll('.el-drawer')].some(e=>e.getClientRects().length)`,
      );
      assert.equal(await evaluate(`window.fixture.writes.length`), before);
      await tab('日终与核算');
      await waitFor(visibleText('[data-testid=account-snapshots]', '2026-12-22'));
      await input(
        'input[data-testid=snapshot-date], [data-testid=snapshot-date] input',
        '2026-12-22',
      );
      await click('#pane-accounting button', '查询快照');
      await click('#pane-accounting button', '查看快照');
      await waitFor(visibleText('[data-testid=snapshot-detail]', '修订 1'));
      await input(
        'input[data-testid=snapshot-reason], [data-testid=snapshot-reason] input',
        '核对价格后更正',
      );
      await click('.el-drawer button', '显式更正');
      await waitFor(visibleText('.el-message-box', '2026-12-22'));
      await click('.el-message-box button', '确认更正');
      await waitFor(visibleText('[data-testid=snapshot-detail]', '修订 2'));
      assert.equal(
        await evaluate(
          `window.fixture.writes.find(w=>w.url.endsWith('/corrections')).url.endsWith('/SN1/corrections')`,
        ),
        true,
      );
      await evaluate(
        `document.querySelector('[data-testid=snapshot-detail]').closest('.el-drawer').querySelector('.el-drawer__close-btn').click()`,
      );
      await tab('收益分析');
      await waitFor(visibleText('[data-testid=return-detail]', '依据已变化，待重算'));
      assert.equal(
        await evaluate(`window.fixture.writes.filter(w=>w.url.endsWith('/returns')).length`),
        0,
        'correction does not auto calculate',
      );
      shot = await call('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false });
      await fs.writeFile('/tmp/task-opt-002-returns.png', Buffer.from(shot.data, 'base64'));
      await click('#pane-returns button', '查询收益');
      await waitFor(visibleText('[data-testid=return-detail]', '2026-12-21 至 2026-12-22'));
      assert.equal(await evaluate(`window.fixture.writes.filter(w=>w.url.endsWith('/returns')).length`),0);
      await click('#pane-returns button', '保存报告');
      await waitFor(`window.fixture.writes.filter(w=>w.url.endsWith('/returns')).length===1`);
      const writesAfterCalculation = await evaluate(`window.fixture.writes.length`);
      await click('#pane-returns button', '刷新');
      await pause(100);
      assert.equal(await evaluate(`window.fixture.writes.length`), writesAfterCalculation);
      await tab('资金管理');
      await click('#pane-funds button', '出金');
      await input('.el-dialog input[inputmode=decimal]', '10');
      await input('.el-dialog input[maxlength="500"]', '浏览器出金');
      await click('.el-dialog button', '提交');
      await waitFor(`window.fixture.writes.some(w=>w.body.direction==='WITHDRAW')`);
      await click('.header-actions button', '账户资料');
      await waitFor(visibleText('.el-drawer', '账户说明'));
      await click('.el-drawer button', '编辑资料');
      await input('.el-dialog input[maxlength="100"]', '修改后的账户');
      await click('.el-dialog button', '保存');
      await waitFor(visibleText('.account-header', '修改后的账户'));
      await evaluate(
        `[...document.querySelectorAll('.el-drawer')].find(e=>e.getClientRects().length).querySelector('.el-drawer__close-btn').click()`,
      );

      await tab('日终与核算');
      assert.equal(
        await evaluate(
          `document.querySelector('input[data-testid=snapshot-date], [data-testid=snapshot-date] input').value`,
        ),
        '2026-12-22',
      );
      await click('#pane-accounting .secondary-tabs > .el-tabs__header [role=tab]', '公司行动');
      await waitFor(visibleText('#pane-actions', 'EVENT-1'));
      await click('#pane-actions button', '查看');
      await waitFor(visibleText('.el-drawer', '公司行动完整结果'));
      await evaluate(
        `[...document.querySelectorAll('.el-drawer')].find(e=>e.getClientRects().length).querySelector('.el-drawer__close-btn').click()`,
      );
      await evaluate(`window.fixture.positionsFail=true`);
      await tab('持仓与交易');
      await waitFor(visibleText('#pane-trading', '行情读取失败'));
      await tab('资金管理');
      await click('#pane-funds button', '刷新流水');
      await waitFor(visibleText('#pane-funds', '流水第2页'));
      await evaluate(`window.fixture.positionsFail=false`);
      await tab('持仓与交易');
      await click('#pane-trading button', '刷新持仓');
      await waitFor(visibleText('#pane-positions', '当前持仓'));
      await click('#pane-trading .secondary-tabs > .el-tabs__header [role=tab]', '委托记录');
      await click('.header-actions button', '模拟委托');
      await input('.el-dialog input[placeholder="例如 600000.SH"]', '600000.SH');
      await input('.el-dialog input[inputmode=numeric]', '100');
      await click('.el-dialog button', '预览');
      await waitFor(visibleText('.el-dialog', '预览股票'));
      await click('.el-dialog button', '提交委托');
      await waitFor(visibleText('#pane-orders', '待处理'));
      await click('#pane-orders button', '取消');
      await waitFor(visibleText('#pane-orders', '已取消'));
      // Retain an old read in flight while changing the actual production route.
      await evaluate(`window.fixture.held='H1'`);
      await click('#pane-trading .secondary-tabs > .el-tabs__header [role=tab]', '当前持仓');
      await click('#pane-trading button', '刷新持仓');
      await waitFor(`!!window.fixture.release`);
      await evaluate(`window.fixture.router.push('/account/simulation/H2')`);
      await waitFor(visibleText('.account-header', '工作台账户2'));
      await evaluate(`window.fixture.release()`);
      assert.equal(await evaluate(`document.body.innerText.includes('旧账户迟到持仓')`), false);
      assert.equal(
        await evaluate(`document.querySelector('#tab-overview').getAttribute('aria-selected')`),
        'true',
      );
      // A late write must not close a new account's cash dialog or release its busy state.
      await tab('资金管理');
      await click('#pane-funds button', '入金');
      await input('.el-dialog input[inputmode=decimal]', '100');
      await input('.el-dialog input[maxlength="500"]', 'H2 delayed');
      await evaluate(`window.fixture.cashHeld='H2'`);
      await click('.el-dialog button', '提交');
      await waitFor(`!!window.fixture.cashRelease`);
      await evaluate(`window.fixture.router.push('/account/simulation/H3')`);
      await waitFor(visibleText('.account-header', '工作台账户3'));
      assert.equal(
        await evaluate(`document.querySelectorAll('.header-actions button').length`),
        3,
        'strategy account has no manual order action',
      );
      await tab('策略运行');
      await waitFor(visibleText('.account-strategy', 'I3'));
      await tab('资金管理');
      await click('#pane-funds button', '入金');
      await evaluate(`window.fixture.cashRelease()`);
      await pause(200);
      assert.equal(
        await evaluate(
          `[...document.querySelectorAll('.el-dialog')].some(e=>e.getClientRects().length&&e.textContent.includes('工作台账户3'))`,
        ),
        true,
      );
      await click('.el-dialog button', '取消');
      await call('Emulation.setDeviceMetricsOverride', {
        width: 768,
        height: 1100,
        deviceScaleFactor: 1,
        mobile: false,
      });
      await tab('账户概览');
      await pause(200);
      assert.equal(
        await evaluate(`document.documentElement.scrollWidth<=innerWidth+2`),
        true,
        'narrow screen does not overflow page',
      );
      shot = await call('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false });
      await fs.writeFile('/tmp/task-opt-002-narrow.png', Buffer.from(shot.data, 'base64'));
      // Missing saved facts remain empty even though current account cash is present.
      await evaluate(
        `window.fixture.empty=true;window.fixture.disabled=true;window.fixture.router.push('/account/simulation/H1')`,
      );
      await waitFor(visibleText('.account-header', '停用'));
      await waitFor(visibleText('.account-overview', '尚无日终快照'));
      assert.equal(
        await evaluate(`document.querySelector('.metrics-grid').innerText.includes('10300.00')`),
        false,
      );
      assert.equal(
        await evaluate(
          `[...document.querySelectorAll('.header-actions button')].find(e=>e.textContent.trim()==='模拟委托').disabled`,
        ),
        true,
      );
      await tab('资金管理');
      assert.equal(
        await evaluate(
          `[...document.querySelectorAll('#pane-funds button')].find(e=>e.textContent.trim()==='入金').disabled`,
        ),
        true,
      );
      await tab('收益分析');
      await waitFor(visibleText('#pane-returns', '暂无日终收益'));
      assert.equal(
        await evaluate(`document.querySelector('[data-testid=return-detail]')===null`),
        true,
      );
      await tab('账户概览');
      await click('.header-actions button', '账户资料');
      await waitFor(visibleText('.el-drawer', '策略管理设置与历史'));
      await click('.el-drawer button', '策略管理设置与历史');
      await waitFor(visibleText('.account-strategy', '绑定策略管理'));
      assert.equal(
        await evaluate(
          `[...document.querySelectorAll('.account-strategy button')].find(e=>e.textContent.trim()==='保存固定策略与安排').disabled`,
        ),
        true,
      );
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
