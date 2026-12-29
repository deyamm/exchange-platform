/** G3真实Vue/Element Plus/Chrome交互；配置API桩只证明页面行为，真实事务由JUnit覆盖。 */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test(
  'portfolio configurations: editor publication, pending guard, cancellation, identical resubmission and stale response',
  { timeout: 60000 },
  async () => {
    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'target-scope-index-'));
    const mock = path.join(directory, 'mock.ts');
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(
      mock,
      `
        const empty=id=>({version:2,asOf:'2026-12-17T01:14:00Z',fixedAssetType:null,initialNetValue:null,firstEffectiveDate:null,archivedAt:null,valuationCutoffDate:null,effective:null,pending:[],history:[],historyTotal:0,pageNo:1,pageSize:20});
        const get=id=>window.fixture.states[id] ||= empty(id);
        export async function searchMarketTargets(){return [];}
        export async function getPortfolioDraft(id){return {version:get(id).version,members:[{assetType:'STOCK',assetCode:'600000.SH',assetName:'浦发银行',weightPercent:'50.123456789012',orderIndex:0}],totalWeightPercent:'50.123456789012',cashWeightPercent:'49.876543210988',validForSubmission:true,validationErrors:[]};}
        export async function equalWeightPortfolioDraft(){return ['100'];}
        export async function savePortfolioDraft(){throw Error('本用例不应保存草稿');}
        export async function getPortfolioConfigurations(id,pageNo){
          const value=structuredClone(get(id));
          if(id==='slow') {value.fixedAssetType='INDEX'; await new Promise(resolve=>setTimeout(resolve,600));}
          return value;
        }
        export async function submitPortfolioConfiguration(id,version){
          window.fixture.calls.push({action:'submit',id,version});
          if(window.fixture.fail)throw {code:40902,message:'版本冲突，草稿保留'};
          const state=get(id);
          if(state.pending.length)throw Error('存在未生效配置');
          const record={id:'cfg-'+version,sourceVersion:version,assetType:'STOCK',submittedAt:'2026-12-17T01:14:00Z',effectiveDate:'2026-12-17',effectiveAt:'2026-12-17T01:15:00Z',status:'PENDING',endedAt:null,replacedBy:null,validFrom:'2026-12-17',validUntilExclusive:null,members:[{assetType:'STOCK',assetCode:'600000.SH',assetName:'浦发银行',weightPercent:'50.123456789012',orderIndex:0}],cashWeightPercent:'49.876543210988',canCancel:true};
          state.version++;state.fixedAssetType='STOCK';state.initialNetValue='1.0';state.firstEffectiveDate='2026-12-17';state.pending=[record];state.history.unshift(record);state.historyTotal=state.history.length;
          return structuredClone(state);
        }
        export async function cancelPortfolioConfiguration(id,configurationId,version){
          window.fixture.calls.push({action:'cancel',id,configurationId,version});
          const state=get(id);const record=state.pending[0];record.status='CANCELLED';record.canCancel=false;state.pending=[];state.version++;
          return structuredClone(state);
        }
    `,
    );
    await fs.writeFile(
      entry,
      `
        import {createApp, ref} from 'vue';
        import ElementPlus from 'element-plus';
        import 'element-plus/dist/index.css';
        import {createRouter,createMemoryHistory} from 'vue-router';
        import Editor from '/home/deyam/Stock/exchange-platform/frontend/src/views/portfolio/PortfolioDraftEditor.vue';
        import Configurations from '${frontend}/src/views/portfolio/PortfolioConfigurations.vue';
        const id=ref('stock'),version=ref(2),editable=ref(true),dirty=ref(false);
        window.fixture={id,version,editable,dirty,calls:[],states:{},fail:false};
        const router=createRouter({history:createMemoryHistory(),routes:[{path:'/',component:{template:'<div />'}}]});
        const changed=()=>{version.value=window.fixture.states[id.value].version;};
        createApp({components:{Editor,Configurations},setup(){return {id,version,editable,dirty,changed}},template:'<Editor :portfolio-id="id" :initial-asset-types="[]" :editable="editable" :master-version="version" @dirty-change="dirty=$event" @saved="changed" /><Configurations :portfolio-id="id" :master-version="version" :editable="editable" @changed="changed" />'})
          .use(router).use(ElementPlus).mount('#app');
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
            { find: '/@/api/commonSelectorApi', replacement: mock },
            { find: '/@/api/portfolio/portfolioApi', replacement: mock },
            { find: 'vue-router', replacement: path.join(frontend, 'node_modules/vue-router') },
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
      const click = async (text) => {
        await evaluate(
          `(()=>{const button=[...document.querySelectorAll('button')].find(el=>el.offsetParent!==null && !el.disabled && el.textContent.trim()===${JSON.stringify(
            text,
          )});if(!button)throw Error('Missing '+${JSON.stringify(text)});button.click()})()`,
        );
      };
      const setInput = async (selector, value) => {
        await evaluate(
          `(()=>{const input=document.querySelector(${JSON.stringify(
            selector,
          )});input.value=${JSON.stringify(
            value,
          )};input.dispatchEvent(new Event('input',{bubbles:true}))})()`,
        );
      };
      await call('Runtime.enable');
      await call('Page.navigate', {
        url: `http://127.0.0.1:${server.httpServer.address().port}/__scope_test.html`,
      });
      await waitFor(`document.body.innerText.includes('暂无配置历史')`);
      await setInput('.weight-input input', '51');
      await waitFor(
        `[...document.querySelectorAll('button')].some(el=>el.textContent.trim()==='发布已保存草稿'&&el.disabled)`,
      );
      await setInput('.weight-input input', '50.123456789012');
      await click('发布已保存草稿');
      await waitFor(`document.querySelector('.el-message-box')`);
      await pause(350); // 等待Element Plus确认框过渡完成后操作
      await click('确定');
      await pause(350);
      await waitFor(
        `document.body.innerText.includes('49.88')&&document.body.innerText.includes('提交完整调仓')`,
      );
      assert.equal(await evaluate('window.fixture.calls[0].version'), 2);
      assert.equal(await evaluate(`document.body.innerText.includes('初始基准：1.0000')`), true);
      assert.equal(
        await evaluate(
          `[...document.querySelectorAll('button')].find(el=>el.textContent.trim()==='提交完整调仓').disabled`,
        ),
        true,
      );
      assert.equal(await evaluate(`document.body.innerText.includes('存在未生效配置')`), true);
      assert.equal(await evaluate('window.fixture.calls.length'), 1);
      await click('撤销');
      await waitFor(`document.querySelector('.el-message-box')`);
      await pause(350); // 等待Element Plus确认框过渡完成后操作
      await click('确定');
      await pause(350);
      await waitFor(
        `document.body.innerText.includes('已撤销')&&document.body.innerText.includes('暂无待生效配置')`,
      );
      assert.equal(await evaluate('window.fixture.calls[1].configurationId'), 'cfg-2');
      assert.equal(await evaluate('window.fixture.calls[1].version'), 3);
      await waitFor(
        `[...document.querySelectorAll('button')].some(el=>el.textContent.trim()==='提交完整调仓'&&!el.disabled)`,
      );
      await click('提交完整调仓');
      await waitFor(`document.querySelector('.el-message-box')`);
      await pause(350);
      await click('确定');
      await pause(350);
      await waitFor(`window.fixture.calls.length===3`);
      assert.equal(await evaluate('window.fixture.calls[2].version'), 4);
      await click('撤销');
      await waitFor(`document.querySelector('.el-message-box')`);
      await pause(350);
      await click('确定');
      await pause(350);
      await waitFor(
        `[...document.querySelectorAll('button')].some(el=>el.textContent.trim()==='提交完整调仓'&&!el.disabled)`,
      );
      await evaluate('window.fixture.fail=true');
      await click('提交完整调仓');
      await waitFor(`document.querySelector('.el-message-box')`);
      await pause(350); // 等待Element Plus确认框过渡完成后操作
      await click('确定');
      await pause(350);
      await waitFor(`document.body.innerText.includes('版本冲突，草稿保留')`);
      assert.equal(await evaluate('window.fixture.calls.length'), 5);
      assert.equal(await evaluate(`document.body.innerText.includes('已撤销')`), true);
      // 从未生效的旧替换记录没有有效区间，不能显示为“延续”。
      await evaluate(
        `(()=>{const state=window.fixture.states.stock;state.history.unshift({...state.history[0],id:'legacy-replaced',status:'REPLACED',validFrom:null,validUntilExclusive:null,replacedBy:'cfg-2',endedAt:'2026-12-17T01:14:30Z'});state.historyTotal=state.history.length})()`,
      );
      await click('刷新配置');
      await waitFor(`document.body.innerText.includes('已失效')`);
      await evaluate(
        `document.querySelector('.configuration-card .el-table__expand-icon').click()`,
      );
      await waitFor(`document.querySelector('.record-detail')?.innerText.includes('来源版本')`);
      const legacyDetail = await evaluate(`document.querySelector('.record-detail').innerText`);
      assert.doesNotMatch(legacyDetail, /配置身份|替换为|生效日期|失效日期|延续/);
      await evaluate(`window.fixture.id.value='slow'`);
      await pause(50);
      await evaluate(`window.fixture.id.value='fresh';window.fixture.editable.value=false`);
      await pause(800);
      await waitFor(`document.body.innerText.includes('首次固定类别：尚未发布')`);
      assert.equal(await evaluate(`document.body.innerText.includes('INDEX')`), false);
      assert.equal(
        await evaluate(
          `[...document.querySelectorAll('button')].some(el=>el.textContent.trim()==='发布已保存草稿')`,
        ),
        false,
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
