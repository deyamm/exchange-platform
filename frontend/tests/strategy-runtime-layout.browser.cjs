/** 正式列表/详情路由与 Chrome 交互回归；HTTP 桩不代表后端集成。 */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test(
  'runtime list and detail: navigation, saved queries, evidence, failures and responsive layout',
  { timeout: 90000 },
  async () => {
    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'runtime-layout-'));
    const mock = path.join(directory, 'http.ts');
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(
      mock,
      `export default {
      get(url,config){return window.fixture.get(url,config)},
      post(url,body,config){return window.fixture.post(url,body,config)},
      put(url,body,config){return window.fixture.put(url,body,config)}
    };`,
    );
    await fs.writeFile(
      entry,
      `
      import {createApp} from 'vue';
      import {createRouter,createWebHistory} from 'vue-router';
      import ElementPlus from 'element-plus';
      import 'element-plus/dist/index.css';
      import '${frontend}/src/theme/app.scss';
      import {dynamicRoutes} from '${frontend}/src/router/route.ts';
      const root='/api/v1/research/strategy-runtime/queries';
      function record(id='decision-one',kind='decisions'){return {id,instanceId:'instance-one',strategyId:'strategy-one',version:'1.0.0',environment:'DAILY_ACCOUNT',executionObjectId:'account-one',environmentAttemptId:'daily-run-one',eventId:'event-one',runId:'run-one',decisionId:kind==='decisions'?id:'decision-one',status:kind==='decisions'?'VALID':'SUCCEEDED',logicalTime:'2026-12-30T09:15:00',recordedAt:'2026-12-30T09:16:00',finishedAt:'2026-12-30T09:16:01',attemptNo:1};}
      function detail(id,kind){return {record:record(id,kind),instance:{id:'instance-one',strategyId:'strategy-one',version:'1.0.0',environment:'DAILY_ACCOUNT',executionObjectId:'account-one',environmentAttemptId:'daily-run-one',status:'RUNNING',revision:3,arrangement:{DECISION:'daily'}},productControlsSupported:true,publication:{identity:{mode:'STAGE'}},event:{actualTime:'2026-12-30T09:15:10'},result:{status:'VALID',configuration:{weights:{'000001.SZ':'0.5','000002.SZ':'0'},exposure:'0.5',cashWeight:'0.5'},evidence:{calculation:{timing:{status:'SUCCESS'}}}},investmentState:{positions:[]},priorState:{},planAvailability:'RETAINED',resultAvailability:'RETAINED'};}
      function evidence(){return {kind:'ACCOUNT_ANALYSIS',referenceId:'analysis-one',basis:'日常模拟账户',data:{fromDate:'2026-12-01',toDate:'2026-12-30',status:'SUCCEEDED',result:{sourceStatus:'SUCCEEDED',metrics:{intervalReturn:{status:'AVAILABLE',value:'0'},sharpe:{status:'AVAILABLE',value:'0'}},contributions:{status:'AVAILABLE',members:[{assetCode:'000001.SZ',contribution:'0',beginValue:'100',endValue:'100',netInvestmentCash:'0'}]},rules:{riskFreeConfigId:'risk-free-one'},benchmark:{code:'000300.SH',status:'AVAILABLE'}}}};}
      window.fixture={calls:[],writes:[],failList:false,failDetail:false,failFeedback:false,hold:null,release:null,
        async get(url,config){
          this.calls.push({url,params:config?.params});
          if(url===root+'/overview')return {instances:{RUNNING:1},events:{SUCCEEDED:2},runs:{SUCCEEDED:2},decisions:{VALID:2},recentEvents:[record('event-one','events')],recentDecisions:[record()]};
          if(['/decisions','/events','/runs','/instances'].some(kind=>url===root+kind)){
            if(this.failList)throw Error('列表暂时不可用');
            const kind=url.split('/').at(-1);return {records:[record(kind==='decisions'?'decision-one':kind+'-one',kind),record(kind+'-two',kind)],total:41};
          }
          if(url.endsWith('/feedback/analyses'))return {records:[{id:'analysis-one',kind:'ACCOUNT_ANALYSIS',fromDate:'2026-12-01',toDate:'2026-12-30'}],total:1};
          if(url.endsWith('/feedback/results'))return {records:[{kind:'ACCOUNT_ANALYSIS',id:'analysis-one'}],total:1};
          if(url.includes('/feedback/originals/'))return evidence();
          if(url.endsWith('/feedback/projection'))return {kind:'INVESTMENT_STATE',referenceId:'state-one',data:{asOf:'2026-12-30'},comparison:{status:'AVAILABLE',asOf:'2026-12-30',reason:'原目标与所示日期的当前保存投影并列',rows:[{assetCode:'000001.SZ',targetWeight:'0.5',actualWeight:'0.4',difference:'-0.1'}]}};
          if(url.endsWith('/feedback')){
            if(this.failFeedback)throw Error('执行反馈暂时不可用');
            return {status:'AVAILABLE',records:[{source:'DAILY_ACCOUNT',feedbackId:'feedback-one',revision:1,adoptionStatus:'ADOPTED',executionStatus:'EFFECTIVE',effectiveAt:'2026-12-30',reason:'已完成采用',references:[{kind:'ACCOUNT_ANALYSIS',id:'analysis-one'}]}]};
          }
          const id=decodeURIComponent(url.split('/').at(-1)),kind=url.split('/').at(-2);
          if(this.hold===id)await new Promise(resolve=>this.release=resolve);
          if(this.failDetail)throw Error('记录暂时不可用');
          return detail(id,kind);
        },
        async post(url,body){this.writes.push({url,body});return {};}
      };
      const routes=dynamicRoutes[0].children.find(route => route.path === '/strategies').children.filter(route=>['strategyRuntime','strategyRuntimeDetail'].includes(route.name));
      const router=createRouter({history:createWebHistory(),routes});window.fixture.router=router;
      await router.push(location.pathname+location.search);await router.isReady();
      document.body.style.cssText='margin:0;background:#f4f6fa;font-family:Arial,sans-serif';
      createApp({template:'<div class="layout-container" style="height:100vh"><div style="position:relative;height:100%;margin-left:200px;flex:1;min-width:0"><router-view style="width:100%" /></div></div>'}).use(router).use(ElementPlus).mount('#app');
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
                if (!req.url.startsWith('/strategies/runtime')) return next();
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
          errors.push(
            message.params.exceptionDetails.exception?.description ||
              message.params.exceptionDetails.text,
          );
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
        url: `http://127.0.0.1:${server.httpServer.address().port}/strategies/runtime`,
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
      const bodyContains = (text) => `document.body.innerText.includes(${JSON.stringify(text)})`;
      const shot = async (name) => {
        await pause(150);
        const result = await call('Page.captureScreenshot', {
          format: 'png',
          captureBeyondViewport: false,
        });
        await fs.writeFile('/tmp/runtime-' + name + '.png', Buffer.from(result.data, 'base64'));
      };

      await waitFor(
        `document.querySelectorAll('.runtime-list-page .el-table__body-wrapper tbody tr').length===2`,
      );
      assert.equal(
        await evaluate(
          `window.fixture.calls.some(c=>!c.url.endsWith('/decisions')&&!c.url.endsWith('/overview'))`,
        ),
        false,
        'list does not fetch details',
      );
      await shot('list');
      await input('.runtime-filters .el-form-item:nth-child(2) input', 'strategy-one');
      await click('button', '查询');
      await click('.el-pagination button.btn-next', '');
      await waitFor(
        `window.fixture.calls.filter(c=>c.url.endsWith('/queries/decisions')).at(-1).params.pageNo===2`,
      );
      // The committed scope stays stable while the next query is being edited.
      await input('.runtime-filters .el-form-item:nth-child(2) input', 'unsaved');
      assert.equal(await evaluate(`!!document.querySelector('.list-scope')`), false);
      await click('.runtime-list-page button', '详情');
      await waitFor(bodyContains('decision-one'));
      await waitFor(`!!document.querySelector('.identity-summary')`);
      assert.equal(await evaluate('location.pathname'), '/strategies/runtime/detail');
      assert.equal(await evaluate(`!!document.querySelector('.runtime-list-page')`), false);
      assert.equal(
        await evaluate(`document.querySelector('.configuration').textContent.includes('50.00%')`),
        true,
      );
      assert.equal(
        await evaluate(`document.querySelector('.configuration').textContent.includes('0.00%')`),
        true,
        'zero weights remain visible',
      );
      await waitFor(bodyContains('已采用'));
      await shot('detail');
      await click('.environment-evidence button', '查看记录');
      await waitFor(`!!document.querySelector('.performance-original')`);
      assert.equal(
        await evaluate(`new URLSearchParams(location.search).get('referenceId')`),
        'analysis-one',
      );
      assert.equal(
        await evaluate(
          `document.querySelector('.performance-original').textContent.includes('净投入资金')`,
        ),
        true,
      );
      await click('button', '读取当前持仓快照');
      await waitFor(bodyContains('-10.00'));
      assert.equal(
        await evaluate(
          `document.querySelector('.projection-section').textContent.includes('当前保存投影')`,
        ),
        false,
      );
      await shot('analysis');
      await evaluate('window.beforeReload=true');
      await call('Page.reload');
      await waitFor(`!window.beforeReload && !!document.querySelector('.performance-original')`);
      assert.equal(
        await evaluate(
          `document.querySelector('.identity-summary').textContent.includes('decision-one')`,
        ),
        true,
      );
      await click('button', '返回列表');
      await waitFor(
        `document.querySelector('.runtime-filters .el-form-item:nth-child(2) input')?.value==='strategy-one'`,
      );
      assert.equal(
        await evaluate(
          `window.fixture.calls.filter(c=>c.url.endsWith('/queries/decisions')).at(-1).params.pageNo`,
        ),
        2,
      );
      await evaluate(`window.fixture.failList=true`);
      await input('.runtime-filters .el-form-item:nth-child(2) input', 'bad-filter');
      await click('button', '查询');
      await waitFor(bodyContains('保留上次成功列表'));
      assert.equal(
        await evaluate(
          `document.querySelector('.runtime-list-page .el-table').textContent.includes('decision-one')`,
        ),
        true,
      );
      assert.equal(
        await evaluate(
          `document.querySelector('.runtime-list-page .el-table').textContent.includes('bad-filter')`,
        ),
        false,
      );
      await evaluate(
        `window.fixture.failList=false;window.fixture.router.push('/strategies/runtime?kind=decisions&id=legacy-record')`,
      );
      await waitFor(
        `location.pathname==='/strategies/runtime/detail' && document.querySelector('.identity-summary')?.textContent.includes('legacy-record')`,
      );
      // Crossing identities rejects a pending detail and keeps its feedback isolated.
      await evaluate(
        `window.fixture.hold='slow';window.fixture.router.push('/strategies/runtime/detail?kind=decisions&id=slow')`,
      );
      await waitFor(`!!window.fixture.release`);
      await evaluate(
        `window.fixture.router.push('/strategies/runtime/detail?kind=decisions&id=fast')`,
      );
      await waitFor(`document.querySelector('.identity-summary')?.textContent.includes('fast')`);
      await evaluate(`window.fixture.hold=null;window.fixture.release()`);
      await pause(100);
      assert.equal(
        await evaluate(`document.querySelector('.identity-summary').textContent.includes('slow')`),
        false,
      );
      await evaluate(`window.fixture.failFeedback=true`);
      await click('button', '刷新反馈');
      await waitFor(bodyContains('执行反馈暂不可用'));
      assert.equal(await evaluate(`!!document.querySelector('.configuration')`), true);
      await call('Emulation.setDeviceMetricsOverride', {
        width: 590,
        height: 900,
        deviceScaleFactor: 1,
        mobile: false,
      });
      await shot('narrow-detail');
      assert.equal(await evaluate(`document.documentElement.scrollWidth<=innerWidth`), true);
      assert.equal(
        await evaluate(
          `document.querySelector('.runtime-detail-page').scrollHeight>document.querySelector('.runtime-detail-page').clientHeight`,
        ),
        true,
      );
      await click('button', '返回列表');
      await waitFor(`!!document.querySelector('.runtime-list-page')`);
      await shot('narrow-list');
      assert.equal(await evaluate(`document.documentElement.scrollWidth<=innerWidth`), true);
      await evaluate(`window.fixture.router.push('/strategies/runtime/detail')`);
      await waitFor(bodyContains('请选择记录类型并输入记录编号'));
      assert.equal(await evaluate(`!!document.querySelector('.identity-summary')`), false);
      await evaluate(
        `window.fixture.failDetail=true;window.fixture.router.push('/strategies/runtime/detail?kind=decisions&id=missing')`,
      );
      await waitFor(bodyContains('记录暂时不可用'));
      assert.equal(await evaluate(`!!document.querySelector('.identity-summary')`), false);
      assert.deepEqual(errors, []);
    } finally {
      if (ws) ws.close();
      if (chrome && chrome.exitCode === null) {
        chrome.kill('SIGTERM');
        await once(chrome, 'exit').catch(() => {});
      }
      if (server) await server.close();
      await fs.rm(directory, { recursive: true, force: true });
    }
  },
);
