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
  'portfolio valuation: original snapshots, weights, revision, failure and late response',
  { timeout: 60000 },
  async () => {
    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'p04-browser-'));
    const mock = path.join(directory, 'mock.ts');
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(
      mock,
      `
      import http from '/@/utils/http';
      const original=id=>({id:id+'-snapshot',tradeDate:'2026-12-17',revision:1,configurationId:'C1',previousSnapshotId:null,revisesSnapshotId:null,valid:true,invalidatedBy:null,revisionReason:null,createdAt:'2026-12-17T12:00:00Z',result:{tradeDate:'2026-12-17',previousDate:'2026-12-16',configurationId:'C1',netValue:'1.006000000000000000',dailyReturn:'0.006000000000000000',cashValue:'0.3',cashWeight:'0.298210735586481113',equalNetValue:'1.0075',equalReturn:'0.0075',equalObservation:true,members:[{assetCode:'600000.SH',assetName:'原成分',configuredWeight:'0.5',currentWeight:'0.501988071570576541',beginValue:'0.5',endValue:'0.505',referencePrice:'10',close:'10.1',dailyReturn:'0.01'}],evidence:{events:[],quotes:{'600000.SH':{close:'10.1'}}}}});
      export async function getPortfolioValuations(id,pageNo){
        window.fixture.reads.push({id,pageNo});
        if(id==='slow') await new Promise(resolve=>setTimeout(resolve,500));
        if(window.fixture.readFail) return http.get('/__test/portfolio-valuation-rejected');
        if(id==='empty') return {latest:null,history:{pageNo:1,pageSize:20,total:0,records:[]},lastAttempt:null};
        const snapshot=original(id);
        return {latest:snapshot,history:{pageNo:pageNo||1,pageSize:20,total:1,records:[snapshot]},lastAttempt:window.fixture.revised?{throughDate:'2026-12-17',finishedAt:'2026-12-17T12:00:00Z',calculatedDays:1,complete:false,diagnostic:'后续日期需重新补算'}:null};
      }
      export async function getPortfolioConfigurations(){return {version:4,fixedAssetType:'STOCK',initialNetValue:'1.0',effective:null,pending:[],history:[],historyTotal:0,archivedAt:'2026-12-18T12:00:00Z',valuationCutoffDate:'2026-12-17'};}
      export async function cancelPortfolioConfiguration(){throw Error('not editable in this fixture');}
      export async function submitPortfolioConfiguration(){throw Error('not editable in this fixture');}
      export async function calculatePortfolioValuations(id,request){
        window.fixture.calls.push({id,...request});
        if(window.fixture.fail) throw {code:50303,message:'BD-08 600000.SH 缺少收盘价'};
        window.fixture.revised=!!request.revisesSnapshotId;
        return {calculatedDays:1,latestDate:request.throughDate,complete:true,diagnostic:null};
      }
    `,
    );
    await fs.writeFile(
      entry,
      `
      import {createApp,ref} from 'vue';
      import ElementPlus from 'element-plus';
      import 'element-plus/dist/index.css';
      import Valuations from '${frontend}/src/views/portfolio/PortfolioValuations.vue';
      import Configurations from '${frontend}/src/views/portfolio/PortfolioConfigurations.vue';
      const id=ref('stock');
      const latest=ref({id:'stock-snapshot',tradeDate:'2026-12-17',revision:1,configurationId:'C1',previousSnapshotId:null,revisesSnapshotId:null,valid:true,invalidatedBy:null,revisionReason:null,createdAt:'2026-12-17T12:00:00Z',result:{netValue:'1.006000000000000000'}});
      window.fixture={id,reads:[],calls:[],fail:false,readFail:false,revised:false};
      createApp({components:{Valuations,Configurations},setup(){return {id,latest}},template:'<><Valuations :portfolio-id="id" @latest="latest=$event" /><Configurations :portfolio-id="id" :master-version="4" :editable="false" :latest-snapshot="latest" /></>'})
        .use(ElementPlus).mount('#app');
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
                if (req.url === '/__test/portfolio-valuation-rejected') {
                  res.setHeader('Content-Type', 'application/json');
                  res.end(JSON.stringify({ code: 50303, message: '原记录暂不可读，显示上次结果' }));
                  return;
                }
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
          `Timed out: ${expression}\n${await evaluate('(document.body?.innerText || "")')}\n${errors.join(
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

      await waitFor(`(document.body?.innerText || "").includes('1.006000000000000000')`);
      assert.equal(await evaluate(`(document.body?.innerText || "").includes('截止日原快照净值 1.006000000000000000')`), true);
      await click('原依据');
      await waitFor(`(document.body?.innerText || "").includes('0.198807')`);
      assert.equal(await evaluate(`(document.body?.innerText || "").includes('50.198807')`), true);
      await evaluate(`document.querySelector('.el-dialog__headerbtn').click()`);
      await pause(400);
      // 日期选择器的真实输入/确认流程。
      await evaluate(
        `(()=>{const input=document.querySelector('.el-date-editor input');input.value='2026-12-18';input.dispatchEvent(new Event('input',{bubbles:true}));input.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',bubbles:true}));input.blur()})()`,
      );
      await pause(300);
      await click('顺序补算');
      await waitFor(`window.fixture.calls.length===1`);
      assert.equal(await evaluate(`window.fixture.calls[0].throughDate`), '2026-12-18');
      await waitFor(`(document.body?.innerText || "").includes('本次完成1个交易日')`);
      await evaluate(`window.fixture.fail=true`);
      await click('顺序补算');
      await waitFor(`(document.body?.innerText || "").includes('缺少收盘价')`);
      assert.equal(
        await evaluate(`(document.body?.innerText || "").includes('1.006000000000000000')`),
        true,
      );
      await evaluate(`window.fixture.fail=false`);
      await click('显式修订');
      await waitFor(`document.querySelector('.el-message-box')`);
      await pause(350);
      await setInput('.el-message-box input', '分红数据更正');
      await click('确定');
      await waitFor(`window.fixture.calls.some(call=>call.revisesSnapshotId==='stock-snapshot')`);
      assert.equal(await evaluate(`window.fixture.calls.at(-1).reason`), '分红数据更正');
      await waitFor(`(document.body?.innerText || "").includes('后续日期需重新补算')`);
      await evaluate(`window.fixture.readFail=true`);
      await click('刷新原记录');
      await waitFor(`(document.body?.innerText || "").includes('原记录暂不可读')`);
      assert.equal(
        await evaluate(`(document.body?.innerText || "").includes('1.006000000000000000')`),
        true,
      );
      await evaluate(`window.fixture.readFail=false;window.fixture.id.value='slow'`);
      await pause(60);
      await evaluate(`window.fixture.id.value='empty'`);
      await pause(800);
      await waitFor(`(document.body?.innerText || "").includes('尚无成功估值；发布初始1.0不属于日终结果')`);
      assert.equal(
        await evaluate(`(document.body?.innerText || "").includes('1.006000000000000000')`),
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
