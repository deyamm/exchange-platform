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
  'portfolio layout: independent draft retention and account holdings, snapshots, analysis tabs and history',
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
      `export async function getAccountSnapshots(...args){return window.fixture.api('getAccountSnapshots',args);}
export async function getAccountSnapshot(...args){return window.fixture.api('getAccountSnapshot',args);}
export async function getAccountReturns(...args){return window.fixture.api('getAccountReturns',args);}
export async function createAccountAnalysis(...args){return window.fixture.api('createAccountAnalysis',args);}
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
        const account={id:'H1',businessTime:'2026-12-18 09:15:00',version:3,cash:'5000',available:'4800',frozen:'200',shares:'10000',managementMode:'CUSTOM'};
        const position={assetCode:'600000.SH',assetName:'浦发银行',quantity:'100',frozenQuantity:'0',averageCost:'10.1234',remainingCost:'1012.34',marketValue:'1000',weight:'0.166666666666666667'};
        const snapshot={id:'SNAP1',tradeDate:'2026-12-18',revision:1,status:'VALID',totalAssets:'6000',marketValue:'1000',cash:'5000',accountVersion:3,formedAt:'2026-12-18 16:00:00',positions:[{...position,price:'10',sourceDate:'2026-12-18'}]};
        const report={id:'ANALYSIS1',returnId:'RETURN1',portfolioId:'ACCOUNT:H1',fromDate:'2026-12-17',toDate:'2026-12-18',createdAt:'2026-12-18 17:00:00',result:{sourceStatus:'CURRENT',sourceDiagnostic:null,metrics:{intervalReturn:metric,maxDrawdown:metric,annualizedVolatility:metric,sharpe:{value:'1.5'}},summary:{intervalInvestmentPnl:'100',intervalNetFlow:'0'},points:[{tradeDate:'2026-12-17',nav:'1',dailyReturn:null,status:'VALID',snapshotId:'SNAP0'},{tradeDate:'2026-12-18',nav:'1.01',dailyReturn:'0.01',status:'VALID',snapshotId:'SNAP1'}],benchmark:{code:null,status:'NOT_CONFIGURED',diagnostic:null,commonDates:[],accountReturn:null,benchmarkReturn:null,excessReturn:null},structure:{tradeDate:'2026-12-18',snapshotId:'SNAP1',revision:1,accountVersion:3,cash:'5000',cashWeight:metric,topWeight:metric,members:[{...position,weight:metric}],distributions:{assetType:[{label:'STOCK',count:1,marketValue:'1000',weight:metric}],market:[{label:'SSE',count:1,marketValue:'1000',weight:metric}],industry:[{label:'UNKNOWN',count:1,marketValue:'1000',weight:metric}],board:[]}},contributions:{contributionSum:'100',investmentPnl:'100',reconciliationDifference:'0',feeTreatment:'费用已计入',members:[],assetTypes:[{label:'STOCK',contribution:'100'}],industries:[]},componentMarketPerformance:{diagnostic:'成分股行情',daily:[],correlation:{reason:null,pairs:[]}}}};
        window.fixture={accountMode:false,creates:0,failCreate:false,api(name){
          if(name==='queryPortfolioCapabilities')return [{assetType:'STOCK',displayName:'股票',portfolioSupported:true}];
          if(name==='queryPortfolioPage')return {records:[row],total:1};
          if(name==='getPortfolio')return structuredClone(window.fixture.accountMode?{...row,id:'ACCOUNT:H1',name:'账户布局回归',source:'ACCOUNT',accountId:'H1',status:'ENABLED',capabilities:{canEdit:false}}:row);
          if(name==='getAccountPortfolio')return {source:{account,netValue:'1.01',latestSnapshot:snapshot,strategyVersion:null},positions:{records:[position],total:21},currentTotalAssets:null,currentCashWeight:null,valuationDate:null,diagnostic:'缺少有效日终估值'};
          if(name==='getAccountSnapshots')return {records:[snapshot],total:21};
          if(name==='getAccountSnapshot')return structuredClone(snapshot);
          if(name==='getAccountReturns')return {records:[{id:'RETURN1',startDate:'2026-12-17',endDate:'2026-12-18',status:'STALE',createdAt:'2026-12-18 17:00:00'}],total:21};
          if(name==='pageAccountAnalyses')return {records:[report],total:21};
          if(name==='getAccountAnalysis')return structuredClone(report);
          if(name==='createAccountAnalysis'){window.fixture.creates++;if(window.fixture.failCreate)throw Error('分析服务暂不可用');return structuredClone(report);}
          if(name==='getPortfolioDraft')return {version:3,members:[member],totalWeightPercent:'50.123456789012',cashWeightPercent:'49.876543210988',validForSubmission:true,validationErrors:[]};
          if(name==='getPortfolioConfigurations')return {version:3,fixedAssetType:'STOCK',initialNetValue:'1.0',pending:[],effective:null,history:[],historyTotal:0};
          if(name==='getPortfolioValuations')return {latest:null,lastAttempt:null,history:{records:[],total:0}};
          if(name==='getPortfolioPerformanceHistory')return {records:[],total:0};
          if(name==='getPortfolioStructure')return structuredClone(structure);
          if(name==='searchPortfolioBenchmarks')return [];
          throw Error('Unexpected API '+name);
        }};
        const router=createRouter({history:createMemoryHistory(),routes:[{path:'/portfolio',component:List},{path:'/portfolio/:id',component:Detail}]});
        window.testRouter=router;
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
            { find: '/@/api/account/accountApi', replacement: mock },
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
      await evaluate(
        `[...document.querySelectorAll('.el-drawer__close-btn')].find(el=>el.offsetParent!==null).click()`,
      );
      await pause(350);
      await evaluate(`document.querySelector('[data-testid="structure-query"]').click()`);
      await waitFor(`document.querySelectorAll('.portfolio-structure .el-tabs__item').length===3`);
      const sectionTabs = await evaluate(
        `[...document.querySelectorAll('.portfolio-structure .el-tabs__item')].map(el=>el.textContent.trim())`,
      );
      assert.deepEqual(sectionTabs, ['集中度与权重偏离', '行业集中度', '标的收益相关性']);
      // The account workspace keeps one analysis instance across all five tabs.
      await evaluate(
        `window.fixture.accountMode=true;window.testRouter.push('/portfolio/ACCOUNT:H1')`,
      );
      await waitFor(
        `document.querySelector('.account-meta') && document.body.innerText.includes('浦发银行')`,
      );
      const accountTab = async (name) => {
        await evaluate(`document.querySelector('.account-tabs #tab-${name}').click()`);
        await waitFor(
          `document.querySelector('.account-tabs #tab-${name}').getAttribute('aria-selected')==='true'`,
        );
      };
      assert.deepEqual(
        await evaluate(
          `[...document.querySelectorAll('.account-tabs > .el-tabs__header .el-tabs__item')].map(el=>el.textContent.trim())`,
        ),
        ['股票持仓', '日终历史', '组合结构', '组合表现', '分析历史'],
      );
      assert.equal(
        await evaluate(
          `document.querySelector('.asset-summary .featured strong').textContent.trim()`,
        ),
        '—',
      );
      assert.equal(
        await evaluate(
          `document.querySelector('.asset-summary').innerText.includes('缺少有效日终估值')`,
        ),
        true,
      );
      assert.equal(
        await evaluate(
          `document.querySelector('.account-tabs #pane-positions').innerText.includes('21')`,
        ),
        true,
      );
      await accountTab('snapshots');
      await click('查看详情');
      await waitFor(
        `document.querySelector('[data-testid="account-portfolio-original"]')?.textContent.includes('SNAP1')`,
      );
      await evaluate(
        `[...document.querySelectorAll('.el-drawer__close-btn')].find(el=>el.offsetParent!==null).click()`,
      );
      await pause(350);
      await accountTab('structure');
      await click('选择收益区间');
      await waitFor(`document.querySelector('.el-dialog')?.innerText.includes('待重算')`);
      await click('分析此区间');
      await waitFor(
        `document.querySelector('[data-testid="account-structure"]')?.innerText.includes('上交所')`,
      );
      assert.equal(
        await evaluate(
          `document.querySelector('.account-tabs #tab-structure').getAttribute('aria-selected')`,
        ),
        'true',
      );
      assert.equal(
        await evaluate(
          `document.querySelector('[data-testid="account-structure"]').innerText.includes('未分类')`,
        ),
        true,
      );
      await pause(350);
      await accountTab('performance');
      await waitFor(
        `document.querySelector('[data-testid="account-analysis"]')?.innerText.includes('50.00%')`,
      );
      await pause(200);
      await fs.writeFile(
        '/tmp/account-portfolio-performance.png',
        Buffer.from((await call('Page.captureScreenshot', { format: 'png' })).data, 'base64'),
      );
      await click('选择收益区间');
      await waitFor(`document.querySelector('.el-dialog')?.getBoundingClientRect().width>0`);
      await evaluate(`window.fixture.failCreate=true`);
      await click('分析此区间');
      await waitFor(`document.querySelector('.el-dialog')?.innerText.includes('保留上次成功结果')`);
      assert.equal(
        await evaluate(`window.testRouter.currentRoute.value.query.accountAnalysis`),
        'ANALYSIS1',
      );
      await evaluate(`document.querySelector('.el-dialog__headerbtn').click()`);
      await pause(350);
      await accountTab('analysis-history');
      await click('查看结果');
      await waitFor(
        `document.querySelector('.account-tabs #tab-performance').getAttribute('aria-selected')==='true'`,
      );
      assert.equal(
        await evaluate(`window.fixture.creates`),
        2,
        'switching tabs and reading history never creates an analysis',
      );
      await accountTab('positions');
      await fs.writeFile(
        '/tmp/account-portfolio-desktop.png',
        Buffer.from((await call('Page.captureScreenshot', { format: 'png' })).data, 'base64'),
      );
      await call('Emulation.setDeviceMetricsOverride', {
        width: 780,
        height: 1100,
        deviceScaleFactor: 1,
        mobile: false,
      });
      await pause(150);
      assert.equal(
        await evaluate(`document.documentElement.scrollWidth<=window.innerWidth`),
        true,
        'account layout must stay within the viewport',
      );
      const cardTops = await evaluate(
        `[...document.querySelectorAll('.asset-summary .metric-card')].map(el=>Math.round(el.getBoundingClientRect().top))`,
      );
      assert.equal(new Set(cardTops).size, 2, 'summary adapts to two columns at tablet width');
      await fs.writeFile(
        '/tmp/account-portfolio-tablet.png',
        Buffer.from((await call('Page.captureScreenshot', { format: 'png' })).data, 'base64'),
      );
      await evaluate(`window.testRouter.push('/portfolio')`);
      await waitFor(`document.querySelector('.portfolio-page')`);
      await evaluate(
        `window.testRouter.push({path:'/portfolio/ACCOUNT:H1',query:{accountAnalysis:'ANALYSIS1'}})`,
      );
      await waitFor(
        `document.querySelector('.account-tabs #tab-performance')?.getAttribute('aria-selected')==='true'`,
      );
      await waitFor(
        `document.querySelector('[data-testid="account-analysis"]')?.innerText.includes('50.00%')`,
      );
      assert.equal(
        await evaluate(`window.fixture.creates`),
        2,
        'URL restores the saved report without calculating again',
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
