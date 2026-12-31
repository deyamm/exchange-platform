/** Chrome→Vite→Gateway→research verifies fixed backtest configuration and original reads. */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test(
  '回测21版本分页与过期响应隔离，经真实网关保存原固定配置',
  { timeout: 120000, skip: !process.env.STRATEGY_GATEWAY_URL },
  async () => {
    const gateway = process.env.STRATEGY_GATEWAY_URL;
    const frontendPort = Number(process.env.STRATEGY_FRONTEND_PORT);
    const resultFile = process.env.STRATEGY_E2E_RESULT_FILE;
    assert.ok(gateway && frontendPort && resultFile, '由隔离Java用例提供Gateway配置');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 's03-browser-'));
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(
      entry,
      `import {createApp} from 'vue';import {createRouter,createWebHistory} from 'vue-router';import ElementPlus from 'element-plus';import 'element-plus/dist/index.css';import Page from '${frontend}/src/views/backtest/tasks/BacktestTaskPage.vue';const router=createRouter({history:createWebHistory(),routes:[{path:'/:pathMatch(.*)*',component:Page}]});createApp({template:'<router-view />'}).use(ElementPlus).use(router).mount('#app');`,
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
          throw Error(
            result.exceptionDetails.exception?.description || result.exceptionDetails.text,
          );
        return result.result.value;
      };
      const waitFor = async (expression) => {
        for (let i = 0; i < 300; i++) {
          try {
            if (await evaluate(expression)) return;
          } catch {}
          await pause(50);
        }
        const screenshot = await call('Page.captureScreenshot', { format: 'png' });
        const screenshotPath = path.join(path.dirname(resultFile), 'b01-failure.png');
        await fs.writeFile(screenshotPath, Buffer.from(screenshot.data, 'base64'));
        throw Error(
          `timeout: ${expression}\n${await evaluate('document.body.innerText')}\n${await evaluate(
            'JSON.stringify([...document.querySelectorAll(".el-select")].map(el=>el.outerHTML))',
          )}\n${await evaluate(
            'JSON.stringify([...document.querySelectorAll(".el-select input")].map(el=>({value:el.value,expanded:el.getAttribute("aria-expanded"),rect:el.getBoundingClientRect().toJSON()})))',
          )}\nscreenshot=${screenshotPath}`,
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
        await evaluate(
          `(()=>{(${expression}).scrollIntoView({block:'center',behavior:'instant'});return new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r)))})()`,
        );
        const point = await evaluate(
          `(()=>{const rect=(${expression}).getBoundingClientRect();return {x:rect.x+rect.width/2,y:rect.y+rect.height/2}})()`,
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
        const selector = `[...document.querySelectorAll('.backtest-create-dialog .el-form-item')].find(el=>el.querySelector('.el-form-item__label')?.textContent.trim()===${JSON.stringify(
          label,
        )}).querySelectorAll('input')[${index}]`;
        await evaluate(
          `(()=>{const el=${selector};el.focus();el.value=${JSON.stringify(
            value,
          )};el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',bubbles:true}));el.blur();})()`,
        );
      };
      const select = async (index, label) => {
        const control = `document.querySelectorAll('.backtest-create-dialog .el-select')[${index}]`;
        await waitFor(`!(${control}).querySelector('input').disabled`);
        await clickElement(`(${control}).querySelector('.el-input__wrapper')`);
        await evaluate(`(${control}).querySelector('input').focus()`);
        await call('Input.dispatchKeyEvent', {
          type: 'keyDown',
          key: 'ArrowDown',
          code: 'ArrowDown',
          windowsVirtualKeyCode: 40,
        });
        await call('Input.dispatchKeyEvent', {
          type: 'keyUp',
          key: 'ArrowDown',
          code: 'ArrowDown',
          windowsVirtualKeyCode: 40,
        });
        const option = `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.textContent.trim()===${JSON.stringify(
          label,
        )})`;
        await waitFor(`!!(${option})`);
        await evaluate(`(${option}).click()`);
        await waitFor(`(${control}).querySelector('input').value===${JSON.stringify(label)}`);
      };
      await call('Emulation.setDeviceMetricsOverride', {
        width: 1440,
        height: 1200,
        deviceScaleFactor: 1,
        mobile: false,
      });
      await call('Runtime.enable');
      await call('Network.enable');
      // Response-stage interception delays genuine backend bytes, without replacing API data.
      await call('Fetch.enable', {
        patterns: [{ urlPattern: '*/strategies/*/versions*', requestStage: 'Response' }],
      });
      await call('Page.navigate', { url: `http://127.0.0.1:${frontendPort}/__strategy_test.html` });
      await waitFor(`document.body.innerText.includes('回测任务')`);
      await click('创建回测');
      const identities = await evaluate(
        `fetch('/api/v1/research/strategies?pageNo=1&pageSize=20').then(r=>r.json()).then(r=>r.data.records)`,
      );
      const strategyId = identities.find((item) => item.code === 'b01-browser').id;
      const otherId = identities.find((item) => item.code === 'b01-browser-other').id;
      const versionPage = await evaluate(
        `fetch('/api/v1/research/strategies/'+${JSON.stringify(
          strategyId,
        )}+'/versions?pageNo=1&pageSize=20').then(r=>r.json()).then(r=>r.data)`,
      );
      assert.equal(versionPage.total, 21);
      assert.equal(versionPage.records.length, 20);
      const fixed = await evaluate(
        `fetch('/api/v1/research/strategies/'+${JSON.stringify(
          strategyId,
        )}+'/versions/1.0.20').then(r=>r.json()).then(r=>r.data)`,
      );
      const versionInput = `document.querySelectorAll('.backtest-create-dialog .el-select input')[1]`;
      const snapshot = `JSON.parse(document.querySelector('.backtest-create-dialog .el-collapse pre').textContent)`;
      const pageEnabled = (direction) =>
        `(!!document.querySelector('[aria-label="版本分页"] .btn-${direction}') && !document.querySelector('[aria-label="版本分页"] .btn-${direction}').disabled)`;
      const enabled = (label) =>
        `[...document.querySelectorAll('button')].some(el=>el.textContent.trim()===${JSON.stringify(
          label,
        )}&&!el.disabled)`;
      await select(0, 'b01-browser · b01-browser');
      await waitFor(
        `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.textContent.trim()==='1.0.20')`,
      );
      holdWhen = (url) => url.pathname.endsWith(`/${strategyId}/versions/1.0.20`);
      await select(1, '1.0.20');
      await waitUntil(() => held.length === 1, 'fixed detail held');
      assert.equal(await evaluate(`document.body.innerText.includes('检查配置')`), false);
      assert.equal(await evaluate(enabled('保存任务')), false);
      await evaluate(`document.querySelector('[aria-label="版本分页"] .btn-next').click()`);
      await waitFor(`${pageEnabled('prev')} && !${pageEnabled('next')}`);
      assert.equal(await evaluate(`${versionInput}.value`), '1.0.20');
      await evaluate(`document.querySelector('[aria-label="版本分页"] .btn-prev').click()`);
      await waitFor(`${pageEnabled('next')} && !${pageEnabled('prev')}`);
      assert.equal(await evaluate(`${versionInput}.value`), '1.0.20');
      assert.equal(await evaluate(enabled('保存任务')), false);
      await releaseResponse();
      await waitFor(`document.body.innerText.includes('版本配置')`);
      assert.deepEqual(await evaluate(snapshot), fixed.snapshot);
      assert.equal(await evaluate(enabled('保存任务')), true);
      await fill('回测区间', '2026-12-22', 0);
      await fill('回测区间', '2026-12-23', 1);
      await fill('初始资金（元）', '9007199254740993.01');
      await click('保存任务');
      await waitFor(
        `document.querySelector('[data-testid="task-id"]')?.textContent.startsWith('BTT')`,
      );
      const id = await evaluate(`document.querySelector('[data-testid="task-id"]').textContent`);
      const replay = await evaluate(
        `fetch('/api/v1/research/backtest-tasks',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(${JSON.stringify(
          submitted[0].body,
        )})}).then(r=>r.json()).then(r=>r.data)`,
      );
      assert.equal(replay.id, id);
      const original = await evaluate(
        `fetch('/api/v1/research/backtest-tasks/'+${JSON.stringify(
          id,
        )}).then(r=>r.json()).then(r=>r.data)`,
      );
      assert.equal(original.request.initialCapital, '9007199254740993.01');
      assert.equal(original.request.version, '1.0.20');
      assert.deepEqual(original.plan.versions[fixed.id].snapshot, fixed.snapshot);
      assert.equal(original.plan.environment.initialCapital, '9007199254740993.01');
      assert.equal(original.observation.historicalExecutionReady, false);
      await evaluate('window.__backtestBeforeReload=true');
      await call('Page.reload');
      await waitFor(
        `window.__backtestBeforeReload===undefined && document.querySelector('[data-testid="task-id"]')?.textContent===${JSON.stringify(
          id,
        )}`,
      );
      await evaluate(
        `[...document.querySelectorAll('.el-tabs__item')].find(el=>el.textContent.trim()==='任务配置').click()`,
      );
      await click('复查依赖');
      await waitFor(`document.body.innerText.includes('当前依赖')`);
      const reloaded = await evaluate(
        `fetch('/api/v1/research/backtest-tasks/'+${JSON.stringify(
          id,
        )}).then(r=>r.json()).then(r=>r.data)`,
      );
      assert.deepEqual(reloaded, original);
      assert.equal(
        submitted.length,
        2,
        'save performs validation, same request replays the saved task',
      );
      assert.ok(submitted.every((item) => !item.url.endsWith('/validate')));
      assert.ok(submitted.every((item) => item.body.version === '1.0.20'));
      assert.equal(submitted[0].body.requestKey, submitted[1].body.requestKey);

      await evaluate(`document.querySelector('.el-drawer__close-btn').click()`);
      await waitFor(`!location.search.includes('taskId')`);
      await click('创建回测');
      // A different explicit version wins over a response from the previous selection.
      await select(0, 'b01-browser · b01-browser');
      await waitFor(pageEnabled('next'));
      holdWhen = (url) => url.pathname.endsWith(`/${strategyId}/versions/1.0.19`);
      await select(1, '1.0.19');
      await waitUntil(() => held.length === 1, 'old version held');
      await select(1, '1.0.18');
      await waitFor(enabled('保存任务'));
      const newer = await evaluate(snapshot);
      assert.notDeepEqual(
        newer,
        fixed.snapshot,
        'published versions carry distinct original values',
      );
      await releaseResponse();
      assert.equal(await evaluate(`${versionInput}.value`), '1.0.18');
      assert.deepEqual(await evaluate(snapshot), newer);

      // A response from another strategy cannot restore its old selection/snapshot.
      holdWhen = (url) => url.pathname.endsWith(`/${strategyId}/versions/1.0.17`);
      await select(1, '1.0.17');
      await waitUntil(() => held.length === 1, 'old strategy detail held');
      await select(0, 'b01-browser-other · b01-browser-other');
      await select(1, '1.0.0');
      await waitFor(enabled('保存任务'));
      const other = await evaluate(snapshot);
      await releaseResponse();
      assert.equal(await evaluate(`${versionInput}.value`), '1.0.0');
      assert.deepEqual(await evaluate(snapshot), other);

      // A late page must not replace the new strategy's list or finish its loading early.
      await select(0, 'b01-browser · b01-browser');
      await waitFor(pageEnabled('next'));
      holdWhen = (url) =>
        url.pathname.endsWith(`/${strategyId}/versions`) && url.searchParams.get('pageNo') === '2';
      await evaluate(`document.querySelector('[aria-label="版本分页"] .btn-next').click()`);
      await waitUntil(() => held.length === 1, 'old strategy page held');
      await select(0, 'b01-browser-other · b01-browser-other');
      await waitFor(`!${versionInput}.disabled`);
      await releaseResponse();
      assert.equal(await evaluate(`${versionInput}.value`), '');
      assert.equal(await evaluate(pageEnabled('next')), false);
      await select(1, '1.0.0');
      await waitFor(enabled('保存任务'));
      assert.deepEqual(await evaluate(snapshot), other);
      const otherVersions = await evaluate(
        `fetch('/api/v1/research/strategies/'+${JSON.stringify(
          otherId,
        )}+'/versions?pageNo=1&pageSize=20').then(r=>r.json()).then(r=>r.data.total)`,
      );
      assert.equal(otherVersions, 1);
      await fs.writeFile(
        resultFile,
        JSON.stringify({
          id,
          original,
          versionCount: versionPage.total,
          fixedVersionId: fixed.id,
          fixedSnapshot: fixed.snapshot,
          raceScenarios: [
            'detail-paging-detail',
            'version-change',
            'strategy-change',
            'stale-list',
          ],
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
  },
);

test(
  'backtest dialogs, save-time errors, navigation, analysis, comparison and responsive layout',
  { timeout: 90000 },
  async () => {
    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'backtest-layout-'));
    const mock = path.join(directory, 'http.ts');
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(
      mock,
      `export default {get(url,config){return window.fixture.get(url,config)},post(url,body){return window.fixture.post(url,body)},put(url,body){return window.fixture.put(url,body)}};`,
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
const page=(records,total=records.length)=>({records,total});
const request={strategyId:'strategy-1',version:'1.0.20',startDate:'2026-12-22',endDate:'2026-12-23',initialCapital:'9007199254740993.01'};
const available=(value)=>({status:'AVAILABLE',value,reason:null});
const statistics={fillCount:2,sellSampleCount:1,grossAmount:'500.00',fees:'0',realizedPnl:'50.00',unrealizedPnl:'20.00',dividends:'0',investmentPnl:'70.00',reconciliationDifference:'0',winRate:available('1'),profitLossRatio:{status:'UNAVAILABLE',value:null,reason:'暂无亏损样本'}};
const analysis=(id)=>({id:'analysis-'+id,status:'SUCCEEDED',calculationVersion:'test-v1',createdAt:'2026-12-31T10:00:00',inputDigest:'a'.repeat(64),result:{metrics:{cumulativeReturn:available('0.05'),annualizedReturn:available('0.1'),maxDrawdown:available('0.01'),annualizedVolatility:available('0.03'),sharpe:available('1.2345')},points:[{tradeDate:'2026-12-22',nav:'1.02',intervalReturn:'0.02',drawdown:'0'},{tradeDate:'2026-12-23',nav:'1.05',intervalReturn:'0.05',drawdown:'0'}],statistics,rules:{annualTradingDays:252,standardDeviation:'SAMPLE',minimumReturns:2,riskFreeDaily:null,execution:{}},benchmark:{status:'NOT_CONFIGURED',diagnostic:null,points:[]}}});
window.fixture={calls:[],writes:[],tasks:[],attempts:[],formed:false,failSave:true,
 async get(url,config){
  const params=config?.params||{};this.calls.push({url,params});
  if(url.endsWith('/strategies/config'))return page(Array.from({length:params.pageNo===2?1:20},(_,i)=>({id:'strategy-'+(params.pageNo===2?21:i+1),code:'S'+(params.pageNo===2?21:i+1),name:'趋势策略'+(params.pageNo===2?21:i+1)})),21);
  if(url.endsWith('/versions'))return page(Array.from({length:params.pageNo===2?1:20},(_,i)=>({id:'version-'+(params.pageNo===2?0:20-i),version:'1.0.'+(params.pageNo===2?0:20-i)})),21);
  if(url.includes('/versions/'))return {id:'version-'+url.split('.').at(-1),version:url.split('/').at(-1),snapshot:{identity:{name:'趋势策略'},effective:{mode:'COMPLETE'}}};
  if(url.endsWith('/backtest-tasks'))return structuredClone(page(this.tasks));
  if(url.endsWith('/attempts'))return page(this.attempts);
  if(url.endsWith('/events'))return page([{id:'event-1',sequenceNo:1,phase:'SNAPSHOT',status:'SUCCEEDED',logicalTime:'2026-12-23T15:00:00',evidence:{snapshotId:'snapshot-1'}}]);
  if(url.endsWith('/facts'))return page([{tradeDate:'2026-12-23',assetCode:'000001.SZ',side:'SELL',quantity:'100',price:'5',grossAmount:'500',realizedPnl:'50',fee:'0'}]);
  if(url.includes('/analysis'))return this.formed?analysis('one'):{status:'NOT_FORMED'};
  if(url.endsWith('/backtest-results'))return page(['one','two'].filter(id=>!params.taskId||params.taskId===id).map((id,i)=>({taskId:id,attemptId:'attempt-'+id,attemptNo:i+1,status:'SUCCEEDED',request,versionId:'v1',analysisId:'analysis-'+id,userLabels:this.labels||[]})));
  if(url.includes('/backtest/results/')){
   const id=url.split('/').at(-2);return {taskId:id,attemptId:'attempt-'+id,configuration:{id,status:'SUCCEEDED',request},attempt:{id:'attempt-'+id,attemptNo:1,status:'SUCCEEDED',accountId:'account-'+id,returnId:'return-'+id},analysis:analysis(id),automaticLabels:['系统标签'],annotation:{revision:0,labels:this.labels||[]}};
  }
  if(url.includes('/attempts/'))return this.attempts[0];
  if(url.includes('/backtest/tasks/'))return structuredClone(this.tasks.find(item=>url.endsWith('/'+item.id)));
  throw Error('Unhandled GET '+url);
 },
 async post(url,body){
  this.writes.push({url,body:structuredClone(body)});
  if(url.endsWith('/analysis')){this.formed=true;return analysis('one');}
  if(url.endsWith('/compare'))return {columns:body.results.map(identity=>({identity,metrics:analysis(identity.taskId).result.metrics,basis:{interval:request},statistics})),differences:[{dimension:'interval',different:true}]};
  if(url.endsWith('/check'))return {dependenciesAvailable:true,diagnostics:[]};
  if(url.endsWith('/attempts')){const attempt={id:'attempt-one',attemptNo:1,status:'SUCCEEDED',completedDays:2,totalDays:2,logicalTime:'2026-12-23T15:00:00',phase:'RETURNS',diagnostic:{},accountId:'account-1',instanceId:'instance-1'};this.attempts=[attempt];this.tasks[0].status='SUCCEEDED';return structuredClone(attempt);}
  if(this.failSave)throw {code:40001,message:'初始资金须大于0'};
  const task={id:'one',status:'CONFIGURED',request:structuredClone(body),plan:{rules:{}},observation:{configurationValid:true,dependenciesAvailable:true,historicalExecutionReady:false,diagnostics:[]},createdAt:'2026-12-31T10:00:00'};this.tasks=[task];return structuredClone(task);
 },
 async put(url,body){this.writes.push({url,body:structuredClone(body)});this.labels=body.labels;return {revision:1,labels:body.labels};}
};
const routes=dynamicRoutes[0].children.find(route => route.path === '/backtest').children.filter(route=>['backtestTasks','backtestResults'].includes(route.name));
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
                if (!req.url.startsWith('/backtest-')) return next();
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
        width: 1440,
        height: 1000,
        deviceScaleFactor: 1,
        mobile: false,
      });
      const click = async (label) => {
        const selector =
          "[...document.querySelectorAll('button')].reverse().find(el=>el.offsetParent!==null&&!el.disabled&&el.textContent.trim()===" +
          JSON.stringify(label) +
          ')';
        await waitFor('!!(' + selector + ')');
        await evaluate('(' + selector + ').click()');
        await pause(80);
      };
      const select = async (index, label) => {
        await evaluate(
          `document.querySelectorAll('.backtest-create-dialog .el-select')[${index}].querySelector('.el-input__wrapper').click()`,
        );
        await evaluate(
          `document.querySelectorAll('.backtest-create-dialog .el-select input')[${index}].focus()`,
        );
        await call('Input.dispatchKeyEvent', {
          type: 'keyDown',
          key: 'ArrowDown',
          code: 'ArrowDown',
          windowsVirtualKeyCode: 40,
        });
        await call('Input.dispatchKeyEvent', {
          type: 'keyUp',
          key: 'ArrowDown',
          code: 'ArrowDown',
          windowsVirtualKeyCode: 40,
        });
        const option = `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null&&el.textContent.trim()===${JSON.stringify(
          label,
        )})`;
        await waitFor('!!(' + option + ')');
        await evaluate('(' + option + ').click()');
        await pause(80);
      };
      const fill = async (label, value) =>
        evaluate(
          `(()=>{const input=[...document.querySelectorAll('.backtest-create-dialog .el-form-item')].find(el=>el.querySelector('.el-form-item__label')?.textContent.trim()===${JSON.stringify(
            label,
          )}).querySelector('input');input.value=${JSON.stringify(
            value,
          )};input.dispatchEvent(new Event('input',{bubbles:true}));input.dispatchEvent(new Event('change',{bubbles:true}));input.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',bubbles:true}));input.blur()})()`,
        );
      const screenshot = async (name) => {
        const shot = await call('Page.captureScreenshot', {
          format: 'png',
          captureBeyondViewport: false,
        });
        await fs.writeFile('/tmp/backtest-' + name + '.png', Buffer.from(shot.data, 'base64'));
      };
      await call('Page.navigate', {
        url: `http://127.0.0.1:${
          server.config.server.port || server.httpServer.address().port
        }/backtest/tasks`,
      });
      await waitFor(`document.querySelector('[data-testid="create-task"]')`);
      assert.equal(
        await evaluate(`!!document.querySelector('.backtest-page .el-form')`),
        false,
        'list is the main view',
      );
      await click('创建回测');
      await waitFor(`document.querySelector('.backtest-create-dialog input')`);
      assert.equal(await evaluate(`document.body.innerText.includes('检查配置')`), false);
      await select(0, 'S1 · 趋势策略1');
      await select(1, '1.0.20');
      await waitFor(`!document.querySelector('[data-testid="save-task"]').disabled`);
      await evaluate(`document.querySelector('[aria-label="版本分页"] .btn-next').click()`);
      await waitFor(`document.querySelector('[aria-label="版本分页"] .btn-next').disabled`);
      assert.equal(
        await evaluate(
          `document.querySelectorAll('.backtest-create-dialog .el-select input')[1].value`,
        ),
        '1.0.20',
      );
      await evaluate(`document.querySelector('[aria-label="版本分页"] .btn-prev').click()`);
      await evaluate(`document.querySelector('[aria-label="策略分页"] .btn-next').click()`);
      await waitFor(`document.querySelector('[aria-label="策略分页"] .btn-next').disabled`);
      assert.equal(
        await evaluate(
          `document.querySelectorAll('.backtest-create-dialog .el-select input')[0].value`,
        ),
        'S1 · 趋势策略1',
      );
      await fill('初始资金（元）', '0');
      await click('保存任务');
      await waitFor(
        `document.querySelector('.backtest-create-dialog .el-alert')?.textContent.includes('初始资金须大于0')`,
      );
      assert.equal(await evaluate(`window.fixture.tasks.length`), 0);
      await evaluate(`window.fixture.failSave=false`);
      await fill('初始资金（元）', '9007199254740993.01');
      await screenshot('create-desktop');
      await click('保存任务');
      await waitFor(`document.querySelector('[data-testid="task-id"]')?.textContent==='one'`);
      assert.equal(
        await evaluate(`window.fixture.writes.filter(item=>item.url.endsWith('/validate')).length`),
        0,
      );
      assert.equal(
        await evaluate(`window.fixture.tasks[0].request.initialCapital`),
        '9007199254740993.01',
      );
      assert.equal(await evaluate(`window.fixture.tasks[0].request.version`), '1.0.20');
      await click('启动回测');
      await waitFor(`document.querySelector('[data-testid="form-analysis"]')`);
      await click('生成分析');
      await waitFor(`document.querySelector('[data-testid="analysis-chart"] canvas')`);
      assert.equal(
        (
          await evaluate(
            `document.querySelector('[data-testid="metric-cumulativeReturn"]').textContent`,
          )
        ).trim(),
        '5.00%',
      );
      assert.ok(
        await evaluate(
          `document.querySelector('[data-testid="analysis-facts"]').textContent.includes('500.00')`,
        ),
      );
      assert.ok(
        await evaluate(
          `document.querySelector('[data-testid="task-detail"] .section-heading .el-tag').textContent.includes('已完成')`,
        ),
      );
      await screenshot('task-detail');
      await click('查看结果');
      await waitFor(`document.querySelector('[data-testid="result-detail"]')`);
      await waitFor(`document.querySelector('[data-testid="analysis-chart"] canvas')`);
      assert.equal(
        await evaluate(`!!document.querySelector('[data-testid="form-analysis"]')`),
        false,
        'result view reads saved analysis',
      );
      await click('编辑标签');
      await evaluate(
        `(()=>{const input=(document.querySelector('[data-testid="result-labels"] textarea') || document.querySelector('textarea[data-testid="result-labels"]'));input.value='趋势研究';input.dispatchEvent(new Event('input',{bubbles:true}))})()`,
      );
      await click('保存标签');
      await waitFor(
        `document.querySelector('[data-testid="result-detail"]').textContent.includes('趋势研究')`,
      );
      assert.deepEqual(await evaluate(`window.fixture.labels`), ['趋势研究']);
      await screenshot('result-detail');
      await evaluate(`document.querySelector('.el-drawer__close-btn').click()`);
      await waitFor(`!location.search.includes('attemptId')`);
      await click('重置');
      await waitFor(`document.querySelector('[data-testid="pick-attempt-two"]')`);
      await evaluate(`document.querySelector('[data-testid="pick-attempt-one"]').click()`);
      await pause(100);
      await evaluate(`document.querySelector('[data-testid="pick-attempt-two"]').click()`);
      await pause(100);
      await click('比较结果');
      await waitFor(`document.querySelector('[data-testid="comparison"]')`);
      assert.ok(
        await evaluate(
          `document.querySelector('[data-testid="comparison"]').textContent.includes('比较口径存在差异')`,
        ),
      );
      await screenshot('comparison');
      await evaluate(
        `document.querySelector('[aria-label="结果比较"] .el-dialog__headerbtn').click()`,
      );
      await call('Emulation.setDeviceMetricsOverride', {
        width: 390,
        height: 844,
        deviceScaleFactor: 1,
        mobile: false,
      });
      await evaluate(`document.querySelector('.layout-container > div').style.marginLeft='0'`);
      await pause(100);
      assert.ok(
        await evaluate(`document.documentElement.scrollWidth<=innerWidth+2`),
        'result page fits narrow screens',
      );
      await screenshot('results-mobile');
      await evaluate(`window.fixture.router.push('/backtest/tasks')`);
      await click('创建回测');
      await pause(200);
      assert.ok(
        await evaluate(
          `document.querySelector('.backtest-create-dialog').getBoundingClientRect().right<=innerWidth`,
        ),
      );
      assert.ok(
        await evaluate(
          `[...document.querySelectorAll('.backtest-create-dialog .el-form-item')].every(el=>el.getBoundingClientRect().right<=innerWidth)`,
        ),
      );
      await screenshot('create-mobile');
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
