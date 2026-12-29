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
  'portfolio layout: 1430px search row, dialog draft retention, drawer history and structure tabs',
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
      `export async function createAccountAnalysis(...args){return window.fixture.api('createAccountAnalysis',args);}
export async function getAccountAnalysis(...args){return window.fixture.api('getAccountAnalysis',args);}
export async function pageAccountAnalyses(...args){return window.fixture.api('pageAccountAnalyses',args);}
export async function getPortfolioStructure(...args){return window.fixture.api('getPortfolioStructure',args);}
export async function getPortfolioValuations(...args){return window.fixture.api('getPortfolioValuations',args);}
export async function calculatePortfolioValuations(...args){return window.fixture.api('calculatePortfolioValuations',args);}
export async function queryPortfolioCapabilities(...args){return window.fixture.api('queryPortfolioCapabilities',args);}
export async function queryPortfolioPage(...args){return window.fixture.api('queryPortfolioPage',args);}
export async function getPortfolio(...args){return window.fixture.api('getPortfolio',args);}
export async function createPortfolio(...args){return window.fixture.api('createPortfolio',args);}
export async function updatePortfolio(...args){return window.fixture.api('updatePortfolio',args);}
export async function copyPortfolio(...args){return window.fixture.api('copyPortfolio',args);}
export async function archivePortfolio(...args){return window.fixture.api('archivePortfolio',args);}
export async function deletePortfolio(...args){return window.fixture.api('deletePortfolio',args);}
export async function getPortfolioDraft(...args){return window.fixture.api('getPortfolioDraft',args);}
export async function savePortfolioDraft(...args){return window.fixture.api('savePortfolioDraft',args);}
export async function equalWeightPortfolioDraft(...args){return window.fixture.api('equalWeightPortfolioDraft',args);}
export async function validatePortfolioDraft(...args){return window.fixture.api('validatePortfolioDraft',args);}
export async function searchPortfolioBenchmarks(...args){return window.fixture.api('searchPortfolioBenchmarks',args);}
export async function getPortfolioConfigurations(...args){return window.fixture.api('getPortfolioConfigurations',args);}
export async function submitPortfolioConfiguration(...args){return window.fixture.api('submitPortfolioConfiguration',args);}
export async function cancelPortfolioConfiguration(...args){return window.fixture.api('cancelPortfolioConfiguration',args);}
export async function getPortfolioStrategy(...args){return window.fixture.api('getPortfolioStrategy',args);}
export async function getAccountPortfolio(...args){return window.fixture.api('getAccountPortfolio',args);}
export async function summarizeDailyAccounts(...args){return window.fixture.api('summarizeDailyAccounts',args);}
export async function createPortfolioPerformance(...args){return window.fixture.api('createPortfolioPerformance',args);}
export async function getPortfolioPerformanceReport(...args){return window.fixture.api('getPortfolioPerformanceReport',args);}
export async function getPortfolioPerformanceHistory(...args){return window.fixture.api('getPortfolioPerformanceHistory',args);}
export async function searchMarketTargets(){return [];}`,
    );
    await fs.writeFile(
      entry,
      `
        import {createApp} from 'vue';
        import ElementPlus from 'element-plus';
        import 'element-plus/dist/index.css';
        import {createRouter,createMemoryHistory} from 'vue-router';
        import List from '${frontend}/src/views/portfolio/PortfolioPage.vue';
        import Detail from '${frontend}/src/views/portfolio/PortfolioDetailPage.vue';
        const row={id:'P1',code:'OPT-1',name:'展示回归组合',portfolioType:'CUSTOM',source:'INDEPENDENT',assetTypes:['STOCK'],calculationProperty:'TRADABLE',status:'PUBLISHED',version:3,fixedAssetType:'STOCK',memberCount:1,netValue:'1.123456789',latestNavDate:'2026-12-17',capabilities:{canEdit:true,canCopy:true,canArchive:true,canDelete:false}};
        const member={assetType:'STOCK',assetCode:'600000.SH',assetName:'浦发银行',weightPercent:'50.123456789012',orderIndex:0};
        const metric={value:'0.5',reason:null};
        const structure={asOfDate:'2026-12-17',fromDate:'2026-12-17',toDate:'2026-12-18',configurationId:'C1',effectiveDate:'2026-12-17',snapshotId:'V1',snapshotRevision:1,weightBasis:'TOTAL',rules:{countDenominator:1,configuredDenominator:'1',currentDenominator:'1'},cash:{configuredWeight:'0.5',currentWeight:metric},diagnostics:[],distributions:{assetType:[],market:[],industry:[],board:[]},concentration:{topN:5,topWeight:metric,rankedMembers:[],industries:[]},members:[],correlation:{pairs:[],expectedDates:[],missingSnapshotDates:[],snapshots:[]}};
        window.fixture={api(name){
          if(name==='queryPortfolioCapabilities')return [{assetType:'STOCK',displayName:'股票',portfolioSupported:true}];
          if(name==='queryPortfolioPage')return {records:[row],total:1};
          if(name==='getPortfolio')return structuredClone(row);
          if(name==='getPortfolioDraft')return {version:3,members:[member],totalWeightPercent:'50.123456789012',cashWeightPercent:'49.876543210988',validForSubmission:true,validationErrors:[]};
          if(name==='getPortfolioConfigurations')return {version:3,fixedAssetType:'STOCK',initialNetValue:'1.0',pending:[],effective:null,history:[],historyTotal:0};
          if(name==='getPortfolioValuations')return {latest:null,lastAttempt:null,history:{records:[],total:0}};
          if(name==='getPortfolioPerformanceHistory')return {records:[],total:0};
          if(name==='getPortfolioStructure')return structuredClone(structure);
          if(name==='searchPortfolioBenchmarks')return [];
          throw Error('Unexpected API '+name);
        }};
        const router=createRouter({history:createMemoryHistory(),routes:[{path:'/portfolio',component:List},{path:'/portfolio/:id',component:Detail}]});
        await router.push('/portfolio'); await router.isReady();
        createApp({template:'<div style="margin-left:220px;padding:16px"><router-view /></div>'}).use(router).use(ElementPlus).mount('#app');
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
      await call('Emulation.setDeviceMetricsOverride', {
        width: 1430,
        height: 1100,
        deviceScaleFactor: 1,
        mobile: false,
      });
      await call('Page.navigate', {
        url: `http://127.0.0.1:${server.httpServer.address().port}/__scope_test.html`,
      });
      await waitFor(`document.body.innerText.includes('展示回归组合')`);
      const tops = await evaluate(
        `[...document.querySelectorAll('.search-form .el-form-item')].map(el=>Math.round(el.getBoundingClientRect().top))`,
      );
      assert.equal(
        new Set(tops).size,
        1,
        '1430px with a 220px sidebar keeps all six search items on one row',
      );
      assert.equal(
        await evaluate(
          `document.body.innerText.includes('1.1235') && document.body.innerText.includes('股票') && !!document.querySelector('.el-table .el-tag')`,
        ),
        true,
      );
      await click('详情');
      await waitFor(`!!document.querySelector('.portfolio-detail')`);
      const actions = await evaluate(
        `[...document.querySelectorAll('.heading-actions button')].map(el=>el.textContent.trim())`,
      );
      assert.deepEqual(actions.slice(-3), ['返回列表', '编辑草稿', '配置历史']);
      assert.equal(
        await evaluate(
          `document.querySelector('.heading-actions button.el-button--primary').textContent.trim()`,
        ),
        '返回列表',
      );
      assert.equal(
        await evaluate(`document.querySelector('.el-descriptions__body tr').children.length`),
        6,
      );
      await click('编辑草稿');
      await waitFor(`!!document.querySelector('.weight-input input')`);
      await setInput('.weight-input input', '51.123456789012');
      await evaluate(`document.querySelector('.el-dialog__headerbtn').click()`);
      await pause(350);
      await click('编辑草稿');
      await waitFor(`document.querySelector('.el-dialog').getBoundingClientRect().width>0`);
      assert.equal(
        await evaluate(`document.querySelector('.weight-input input').value`),
        '51.123456789012',
      );
      assert.equal(
        await evaluate(
          `document.querySelector('.draft-editor .el-table__body-wrapper').getBoundingClientRect().height<400`,
        ),
        true,
      );
      await evaluate(`document.querySelector('.el-dialog__headerbtn').click()`);
      await pause(350);
      await click('配置历史');
      await waitFor(`document.querySelector('.el-drawer')?.getBoundingClientRect().width>0`);
      assert.equal(
        await evaluate(`document.querySelector('.el-drawer').innerText.includes('暂无配置历史')`),
        true,
      );
      await evaluate(`document.querySelector('.el-drawer__close-btn').click()`);
      await pause(350);
      await evaluate(`document.querySelector('[data-testid="structure-query"]').click()`);
      await waitFor(`document.querySelectorAll('.portfolio-structure .el-tabs__item').length===3`);
      const sectionTabs = await evaluate(
        `[...document.querySelectorAll('.portfolio-structure .el-tabs__item')].map(el=>el.textContent.trim())`,
      );
      assert.deepEqual(sectionTabs, ['集中度与权重偏离', '行业集中度', '标的收益相关性']);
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
