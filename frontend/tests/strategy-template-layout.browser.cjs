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
  'template pages: navigation, filters, registration, checks, stale responses and responsive layout',
  { timeout: 90000 },
  async () => {
    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'template-layout-'));
    const mock = path.join(directory, 'http.ts');
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(
      mock,
      `export default {
    get(url,config){return window.fixture.get(url,config)},
    post(url,body,config){return window.fixture.post(url,body,config)}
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
    function template(code,version='1.0.0') {return {
      templateCode:code,version,name:code==='alpha'?'均线择时模板':'仓位控制模板',source:'BUILTIN',kind:code==='beta'?'COMPLETE':'STAGE',stage:code==='beta'?null:'TIMING',description:'按均线信号调整持仓。',
      implementationCode:'builtin-'+code,implementationVersion:version,implementationDigest:'a'.repeat(64),availability:'REFERENCEABLE',diagnostic:'最近静态检查通过',createdAt:'2026-12-30T14:00:00',
      parameters:[{code:'enabled',name:'启用',type:'BOOLEAN',required:false,missingPolicy:'DEFAULT',defaultValue:false},{code:'window',name:'观察期',type:'INTEGER',required:true,missingPolicy:'REJECT',defaultValue:0},{code:'memo',name:'备注',type:'STRING',required:false,missingPolicy:'OMIT',defaultValue:''},{code:'optional',name:'可选项',type:'STRING',required:false,missingPolicy:'OMIT'},{code:'null',name:'空值',type:'OBJECT',required:false,missingPolicy:'DEFAULT',defaultValue:null}],
      capabilities:{environments:['DAILY_ACCOUNT','HISTORICAL_BACKTEST'],events:['DECISION'],assetTypes:['STOCK'],inputContract:'input-v1',outputContract:'output-v1',dataDependencies:[],runtimeDependencies:[]}
    };}
    window.fixture={calls:[],writes:[],hold:null,release:null,holdCheck:false,releaseCheck:null,holdRegistration:false,releaseRegistration:null,failDetail:false,failCheck:false,failList:false,failCatalog:false,empty:false,
      async get(url,config){
        this.calls.push({url,params:config?.params});
        if(url.endsWith('/builtins')){if(this.failCatalog)throw Error('目录暂时不可用');return [{templateCode:'builtin-selection',version:'1.0.0'}];}
        if(url==='/api/v1/research/strategy-templates'){if(this.failList)throw Error('列表暂时不可用');return {records:this.empty?[]:[template('alpha'),template('beta','2.0.0')],total:this.empty?0:41};}
        const code=decodeURIComponent(url.split('/')[5]),version=decodeURIComponent(url.split('/')[7]);
        if(this.hold===code)await new Promise(resolve=>this.release=resolve);
        if(this.failDetail)throw Error('暂时无法读取模板');
        return template(code,version);
      },
      async post(url,body,config){
        this.writes.push({url,body,config});
        if(url.endsWith('/checks')) {
          const code=decodeURIComponent(url.split('/')[5]),version=decodeURIComponent(url.split('/')[7]);
          if(this.holdCheck)await new Promise(resolve=>this.releaseCheck=resolve);
          if(this.failCheck)throw Error('关联实现检查失败');
          return {...template(code,version),availability:'UNAVAILABLE',diagnostic:'关联实现文件缺失'};
        }
        if(this.holdRegistration)await new Promise(resolve=>this.releaseRegistration=resolve);
        return template(body.templateCode,body.version);
      }
    };
    const routes=dynamicRoutes[0].children.find(route => route.path === '/strategies').children.filter(route=>['strategyTemplates','strategyTemplateDetail'].includes(route.name));
    const router=createRouter({history:createWebHistory(),routes});
    window.fixture.router=router;
    await router.push(location.pathname+location.search);
    await router.isReady();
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
                if (!req.url.startsWith('/strategies/templates')) return next();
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
        url: `http://127.0.0.1:${server.httpServer.address().port}/strategies/templates`,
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
      const navigate = async (query) => {
        await evaluate(
          `window.fixture.router.push({path:'/strategies/templates/detail',query:${JSON.stringify(
            query,
          )}})`,
        );
      };
      const shot = async (name) => {
        await pause(150);
        const result = await call('Page.captureScreenshot', {
          format: 'png',
          captureBeyondViewport: false,
        });
        await fs.writeFile(
          '/tmp/strategy-template-' + name + '.png',
          Buffer.from(result.data, 'base64'),
        );
      };
      await waitFor(
        `document.querySelectorAll('.versions-card .el-table__body-wrapper tbody tr').length===2`,
      );
      assert.equal(await evaluate(`!!document.querySelector('.template-detail')`), false);
      assert.equal(
        await evaluate(`window.fixture.calls.some(c=>c.url.includes('/versions/'))`),
        false,
        'list does not fetch details',
      );
      assert.equal(
        await evaluate(`!!document.querySelector('input[type=password]')`),
        false,
        'key is requested only for checking',
      );
      await shot('list');
      await input('.filters input', '均线');
      await click('button', '查询');
      await click('.el-pagination button.btn-next', '');
      await waitFor(`window.fixture.calls.at(-1).params.pageNo===2`);
      await click('.versions-card button', '详情');
      await waitFor(bodyContains('alpha@1.0.0'));
      assert.equal(await evaluate(`location.pathname`), '/strategies/templates/detail');
      assert.equal(await evaluate(`!!document.querySelector('.versions-card')`), false);
      assert.equal(
        await evaluate(`window.fixture.writes.length`),
        0,
        'viewing detail performs reads only',
      );
      await waitFor(bodyContains('日常账户 / 历史回测'));
      assert.equal(
        await evaluate(`document.querySelectorAll('.parameters-card input').length`),
        0,
        'parameter definitions remain readonly',
      );
      assert.equal(
        await evaluate(
          `document.querySelector('.parameters-card').innerText.includes('布尔值') && document.querySelector('.parameters-card').innerText.includes('使用默认值')`,
        ),
        true,
      );
      const defaults = await evaluate(
        `[...document.querySelectorAll('.parameters-card code')].map(e=>e.textContent)`,
      );
      assert.deepEqual(defaults, ['false', '0', '""', '未声明', 'null']);
      assert.equal(
        await evaluate(`document.querySelector('.overview-card a').getAttribute('href')`),
        '/strategies/implementations/detail?code=builtin-alpha&version=1.0.0',
      );
      await shot('detail');
      await evaluate(`window.beforeReload=true`);
      await call('Page.reload');
      await waitFor(`!window.beforeReload && document.body.innerText.includes('alpha@1.0.0')`);
      assert.equal(await evaluate(`new URLSearchParams(location.search).get('version')`), '1.0.0');
      await click('button', '返回列表');
      await waitFor(`document.querySelector('.filters input')?.value==='均线'`);
      assert.equal(await evaluate(`window.fixture.calls.find(c=>c.params)?.params.pageNo`), 2);
      // Legacy links redirect to the same exact version.
      await evaluate(`window.fixture.router.push('/strategies/templates?code=beta&version=2.0.0')`);
      await waitFor(bodyContains('beta@2.0.0'));
      assert.equal(await evaluate(`location.pathname`), '/strategies/templates/detail');
      assert.equal(
        await evaluate(`document.querySelector('.status-tags').innerText.includes('阶段模板')`),
        false,
      );
      await navigate({});
      await waitFor(bodyContains('缺少模板编码或版本'));
      await evaluate(`window.fixture.failDetail=true`);
      await navigate({ code: 'alpha', version: '1.0.0' });
      await waitFor(bodyContains('暂时无法读取模板'));
      await evaluate(`window.fixture.failDetail=false`);
      await click('button', '重新加载');
      await waitFor(bodyContains('alpha@1.0.0'));
      // A late load cannot replace the next version.
      await evaluate(`window.fixture.hold='alpha'`);
      await navigate({ code: 'alpha', version: '2.0.0' });
      await waitFor(`!!window.fixture.release`);
      await navigate({ code: 'beta', version: '2.0.0' });
      await waitFor(bodyContains('beta@2.0.0'));
      await evaluate(`window.fixture.hold=null;window.fixture.release()`);
      await pause(100);
      assert.equal(await evaluate(`document.querySelector('.identity').textContent`), 'beta@2.0.0');
      // Checking sends only the selected identity and explicit key; failure preserves the definition.
      await input('.capability-form input', 'check-key');
      await evaluate(`window.fixture.failCheck=true`);
      await click('button', '重新检查');
      await waitFor(bodyContains('关联实现检查失败'));
      assert.equal(await evaluate(`document.querySelector('.identity').textContent`), 'beta@2.0.0');
      assert.equal(
        await evaluate(`window.fixture.writes.at(-1).config.headers['X-Strategy-Check-Key']`),
        'check-key',
      );
      assert.equal(await evaluate(`location.search.includes('check-key')`), false);
      await evaluate(`window.fixture.failCheck=false;window.fixture.holdCheck=true`);
      await click('button', '重新检查');
      await waitFor(`!!window.fixture.releaseCheck`);
      await navigate({ code: 'alpha', version: '1.0.0' });
      await waitFor(bodyContains('alpha@1.0.0'));
      await evaluate(`window.fixture.holdCheck=false;window.fixture.releaseCheck()`);
      await pause(100);
      assert.equal(
        await evaluate(`document.querySelector('.identity').textContent`),
        'alpha@1.0.0',
      );
      assert.equal(await evaluate(`document.querySelector('.capability-form input').value`), '');
      assert.equal(await evaluate(`document.body.innerText.includes('关联实现文件缺失')`), false);
      await click('button', '重新检查');
      await waitFor(bodyContains('关联实现文件缺失'));
      assert.equal(
        await evaluate(`document.querySelector('.status-tags').innerText.includes('不可用')`),
        true,
      );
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
          `document.querySelector('.template-detail-page').scrollHeight>document.querySelector('.template-detail-page').clientHeight`,
        ),
        true,
      );
      await click('button', '返回列表');
      await waitFor(`!!document.querySelector('.versions-card')`);
      await shot('narrow-list');
      assert.equal(await evaluate(`document.documentElement.scrollWidth<=innerWidth`), true);
      await evaluate(`window.fixture.failList=true`);
      await click('button', '查询');
      await waitFor(bodyContains('列表暂时不可用'));
      assert.equal(
        await evaluate(
          `document.querySelectorAll('.versions-card .el-table__body-wrapper tbody tr').length`,
        ),
        2,
        'failed query preserves last results',
      );
      await evaluate(`window.fixture.failList=false;window.fixture.empty=true`);
      await click('button', '重置');
      await waitFor(bodyContains('暂无已登记模板版本'));
      // Exact builtin registration opens the dedicated page.
      const selectBuiltin = async () => {
        const point = await evaluate(
          `(()=>{const el=document.querySelector('.builtin-registration input');el.scrollIntoView({block:'center'});const r=el.getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2}})()`,
        );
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
        await waitFor(
          `[...document.querySelectorAll('.el-select-dropdown__item')].some(e=>e.getClientRects().length&&e.textContent.trim()==='builtin-selection@1.0.0')`,
        );
        await click('.el-select-dropdown__item', 'builtin-selection@1.0.0');
      };
      await selectBuiltin();
      await click('button', '登记所选版本');
      await waitFor(bodyContains('builtin-selection@1.0.0'));
      assert.equal(await evaluate(`location.pathname`), '/strategies/templates/detail');
      assert.deepEqual(
        await evaluate(`JSON.parse(JSON.stringify(window.fixture.writes.at(-1).body))`),
        {
          templateCode: 'builtin-selection',
          version: '1.0.0',
        },
      );
      // Pending registration cannot steal navigation from an explicitly selected row.
      await click('button', '返回列表');
      await waitFor(`!!document.querySelector('.builtin-registration')`);
      await evaluate(`window.fixture.empty=false;window.fixture.holdRegistration=true`);
      await click('button', '查询');
      await waitFor(
        `document.querySelectorAll('.versions-card .el-table__body-wrapper tbody tr').length===2`,
      );
      await selectBuiltin();
      await click('button', '登记所选版本');
      await waitFor(`!!window.fixture.releaseRegistration`);
      await click('.versions-card button', '详情');
      await waitFor(bodyContains('alpha@1.0.0'));
      await evaluate(`window.fixture.holdRegistration=false;window.fixture.releaseRegistration()`);
      await pause(100);
      assert.equal(
        await evaluate(`document.querySelector('.identity').textContent`),
        'alpha@1.0.0',
      );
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
