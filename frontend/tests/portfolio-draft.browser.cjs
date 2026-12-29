/** P-02真实Vue/Element Plus/Chrome交互；API桩只验证页面行为，真实事务另由JUnit覆盖。 */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test(
  'portfolio draft: preserve decimal edits, equal preview, order, failure input and target changes',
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
        const draft = id => window.fixture.drafts[id] ||= {version:1,members:[],totalWeightPercent:'0',cashWeightPercent:'100',validForSubmission:false,validationErrors:[]};
        export async function getPortfolioConfigurations(id){return {version:draft(id).version,fixedAssetType:null,pending:[]};}
        export async function submitPortfolioConfiguration(id,version){
          if(draft(id).members[0]?.assetType==='INDEX') throw Error('指数组合提交前标的权重合计必须为100%');
          return {version:version+1,fixedAssetType:'STOCK',pending:[{id:'C1'}]};
        }
        export async function getPortfolioDraft(id){
            const value=structuredClone(draft(id));
            if(id==='slow') await new Promise(resolve=>setTimeout(resolve,600));
            return value;
        }
        export async function searchMarketTargets(keyword,type){
            return [{targetType:type,targetCode:type==='INDEX'?'000300.SH':'600000.SH',targetName:type==='INDEX'?'沪深300':'浦发银行'},
                {targetType:type,targetCode:type==='INDEX'?'000905.SH':'000001.SZ',targetName:type==='INDEX'?'中证500':'平安银行'}];
        }
        export async function savePortfolioDraft(id,version,members){
            window.fixture.calls.push(structuredClone({id,version,members}));
            if(window.fixture.failSave) throw {code:40902,message:'保存失败，请保留编辑'};
            const value={...draft(id),version:version+1,members:structuredClone(members)};
            window.fixture.drafts[id]=value;
            return structuredClone(value);
        }
        export async function equalWeightPortfolioDraft(id,version,count){
            const base=100000000000000n/BigInt(count);
            const format=value=>String(value/1000000000000n)+'.'+String(value%1000000000000n).padStart(12,'0');
            return Array.from({length:count},(_,i)=>format(i===count-1?100000000000000n-base*BigInt(count-1):base));
        }
        export async function validatePortfolioDraft(id,version){
            if(draft(id).members[0]?.assetType==='INDEX') throw Error('指数组合提交前标的权重合计必须为100%');
            return structuredClone(draft(id));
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
        import Editor from '${frontend}/src/views/portfolio/PortfolioDraftEditor.vue';
        const id=ref('stock');
        const editable=ref(true);
        const masterVersion=ref(1);
        const lastDirty=ref(false);
        const router=createRouter({history:createMemoryHistory(),routes:[{path:'/',component:{template:'<div />'}},
            {path:'/stock/:targetCode',name:'targetDetail',component:{template:'<div />'}},
            {path:'/index/:fullSymbol',name:'indexDetail',component:{template:'<div />'}}]});
        window.fixture={id,editable,masterVersion,lastDirty,calls:[],drafts:{},failSave:false,router};
        createApp({components:{Editor},setup(){return {id,editable,masterVersion,lastDirty}},template:'<Editor :portfolio-id="id" :initial-asset-types="[]" :editable="editable" :master-version="masterVersion" @dirty-change="lastDirty=$event" />'})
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
      const searchAndAdd = async (index) => {
        await waitFor(`document.querySelector('.stock-search-box input')`);
        await setInput('.stock-search-box input', '0');
        await waitFor(`document.querySelectorAll('.candidate-item').length===2`);
        await evaluate(`document.querySelectorAll('.candidate-item')[${index}].click()`);
      };
      await call('Runtime.enable');
      await call('Page.navigate', {
        url: `http://127.0.0.1:${server.httpServer.address().port}/__scope_test.html`,
      });
      await waitFor(`document.body.innerText.includes('暂无草稿成员')`);
      await searchAndAdd(0);
      await searchAndAdd(1);
      await waitFor(`document.querySelectorAll('.weight-input input').length===2`);
      assert.equal(await evaluate(`document.querySelector('.weight-input input').value`), '0');
      await setInput('.weight-input input', '50.123456789012');
      await evaluate(
        `(()=>{const input=document.querySelectorAll('.weight-input input')[1];input.value='20';input.dispatchEvent(new Event('input',{bubbles:true}))})()`,
      );
      await waitFor(`document.body.innerText.includes('29.88')`);
      assert.equal(await evaluate('window.fixture.calls.length'), 0);
      await evaluate(
        `(()=>{const button=[...document.querySelectorAll('.el-table__body-wrapper tbody tr button')].find(el=>el.textContent.includes('600000.SH'));button.click()})()`,
      );
      await waitFor(`window.fixture.router.currentRoute.value.name==='targetDetail'`);
      assert.equal(
        await evaluate(`window.fixture.router.currentRoute.value.params.targetCode`),
        '600000.SH',
      );
      await evaluate(
        `(()=>{const row=[...document.querySelectorAll('.el-table__body-wrapper tbody tr')].find(el=>el.textContent.includes('000001.SZ'));const button=[...row.querySelectorAll('button')].find(el=>el.textContent.trim()==='移除');button.click()})()`,
      );
      await waitFor(`document.querySelectorAll('.el-table__body-wrapper tbody tr').length===1`);
      await searchAndAdd(1);
      await waitFor(`document.querySelectorAll('.weight-input input').length===2`);
      await click('保存草稿');
      await waitFor(
        `window.fixture.calls.length===1 && !document.body.innerText.includes('有未保存编辑')`,
      );
      assert.equal(
        await evaluate('window.fixture.calls[0].members[0].weightPercent'),
        '50.123456789012',
      );
      assert.equal(
        await evaluate(
          `[...document.querySelectorAll('button')].find(el=>el.textContent.trim()==='保存草稿').disabled`,
        ),
        true,
      );
      await setInput('.weight-input input', '50.123456789013');
      await waitFor(`window.fixture.lastDirty.value`);
      await setInput('.weight-input input', '50.123456789012');
      await waitFor(`!window.fixture.lastDirty.value`);
      assert.equal(
        await evaluate(
          `[...document.querySelectorAll('button')].find(el=>el.textContent.trim()==='保存草稿').disabled`,
        ),
        true,
      );
      await click('等权分配');
      await waitFor(`document.querySelector('.weight-input input').value==='50.000000000000'`);
      assert.equal(await evaluate('window.fixture.calls.length'), 1);
      await evaluate(`document.querySelector('button[aria-label="下移"]').click()`);
      await click('保存草稿');
      await waitFor(`window.fixture.calls.length===2`);
      assert.equal(await evaluate('window.fixture.calls[1].members[0].assetCode'), '000001.SZ');
      await evaluate('window.fixture.failSave=true');
      await setInput('.weight-input input', '45.123456789012');
      await click('保存草稿');
      await waitFor(`document.body.innerText.includes('保存失败，请保留编辑')`);
      assert.equal(
        await evaluate(`document.querySelector('.weight-input input').value`),
        '45.123456789012',
      );
      await evaluate(`window.fixture.failSave=false;window.fixture.id.value='index'`);
      await waitFor(
        `document.querySelector('.weight-input input')===null && !document.querySelector('.el-loading-mask')`,
      );
      await evaluate(`document.querySelector('.target-search .el-select').click()`);
      await waitFor(`document.querySelectorAll('.el-select-dropdown__item').length===2`);
      await evaluate(
        `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.textContent.trim()==='指数').click()`,
      );
      await searchAndAdd(0);
      await setInput('.weight-input input', '70');
      await click('保存草稿');
      await waitFor(`!document.body.innerText.includes('有未保存编辑')`);
      await click('发布已保存草稿');
      await waitFor(`document.querySelector('.el-message-box')`);
      await pause(350);
      await click('确定');
      await waitFor(`document.body.innerText.includes('指数组合提交前标的权重合计必须为100%')`);
      await evaluate(
        `window.fixture.drafts.slow={version:1,members:[{assetType:'STOCK',assetCode:'600000.SH',assetName:'旧响应',weightPercent:'1',orderIndex:0}],totalWeightPercent:'1',cashWeightPercent:'99',validForSubmission:true,validationErrors:[]};window.fixture.id.value='slow'`,
      );
      await pause(50);
      await evaluate(`window.fixture.id.value='fresh'`);
      await pause(800);
      await waitFor(
        `document.body.innerText.includes('暂无草稿成员') && !document.body.innerText.includes('旧响应')`,
      );
      // 发布会更新主档版本：干净编辑副本刷新，未保存输入必须保留。
      await evaluate(
        `window.fixture.drafts.fresh={version:2,members:[{assetType:'STOCK',assetCode:'600000.SH',assetName:'发布后版本',weightPercent:'40',orderIndex:0}],totalWeightPercent:'40',cashWeightPercent:'60',validForSubmission:true,validationErrors:[]};window.fixture.masterVersion.value=2`,
      );
      await waitFor(`document.querySelector('.weight-input input')?.value==='40'`);
      await setInput('.weight-input input', '41.123456789012');
      await waitFor(`window.fixture.lastDirty.value===true`);
      await evaluate(`window.fixture.drafts.fresh.version=3;window.fixture.masterVersion.value=3`);
      await pause(200);
      assert.equal(
        await evaluate(`document.querySelector('.weight-input input').value`),
        '41.123456789012',
      );
      await evaluate(`window.fixture.editable.value=false;window.fixture.id.value='stock'`);
      await waitFor(
        `document.body.innerText.includes('此组合的草稿配置只读') && document.body.innerText.includes('000001.SZ')`,
      );
      assert.equal(
        await evaluate(
          `document.querySelectorAll('.weight-input input, .target-search, .actions').length`,
        ),
        0,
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
