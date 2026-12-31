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
  'strategy list and draft: routes, save isolation, history, creation and responsive layout',
  { timeout: 90000 },
  async () => {
    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'strategy-draft-layout-'));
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
      const template={templateCode:'complete',version:'1.0.0',name:'均线趋势策略',kind:'COMPLETE',source:'BUILTIN',implementationCode:'builtin-complete',implementationVersion:'1.0.0',implementationDigest:'a'.repeat(64),availability:'REFERENCEABLE',parameters:[{code:'strategy-code',name:'子策略稳定编码',description:'填写子策略稳定编码',type:'STRING',required:false,missingPolicy:'OMIT'},{code:'enabled',name:'启用保护',type:'BOOLEAN',required:false,missingPolicy:'DEFAULT',defaultValue:false},{code:'weight',name:'目标仓位',type:'DECIMAL',required:false,missingPolicy:'DEFAULT',defaultValue:'0'}],capabilities:{events:['DECISION','EXIT_RISK']}};
      function strategy(id){return {id,code:id,name:id==='alpha'?'均线趋势策略':'稳健配置策略',description:'跟随趋势，分散配置',status:'ACTIVE',mode:'COMPLETE',revision:0,styleTags:['稳健'],methodTags:['趋势'],validation:[],references:{COMPLETE:template},draft:{mode:'COMPLETE',template:{templateCode:'complete',version:'1.0.0',values:{enabled:false,weight:'0'}},events:{DECISION:{unit:'TRADING_DAY',interval:1},EXIT_RISK:{unit:'TRADING_DAY',interval:1}}}};}
      window.fixture={calls:[],writes:[],data:{alpha:strategy('alpha'),beta:strategy('beta')},versions:[],failSave:false,failDetail:false,hold:null,release:null,
        async get(url,config){
          this.calls.push({url,params:config?.params});
          if(url==='/api/v1/research/strategy-templates')return {records:[template,...['SELECTION','TIMING','POSITION','EXIT_RISK'].map(stage=>({...template,kind:'STAGE',stage,templateCode:'template-'+stage,parameters:[]}))],total:5};
          if(url==='/api/v1/research/strategies')return {records:Object.values(this.data),total:41};
          if(url.endsWith('/versions'))return {records:structuredClone(this.versions),total:this.versions.length};
          const id=decodeURIComponent(url.split('/')[5]);
          if(this.hold===id)await new Promise(resolve=>this.release=resolve);
          if(this.failDetail)throw Error('草稿暂时无法读取');
          return structuredClone(this.data[id]||strategy(id));
        },
        async put(url,body,config){
          this.writes.push({url,body,config});
          if(this.failSave)throw Error('草稿修订冲突');
          const id=url.split('/')[5];
          return this.data[id]={...this.data[id],...structuredClone(body),revision:this.data[id].revision+1};
        },
        async post(url,body,config){
          this.writes.push({url,body,config});
          const id=url.split('/')[5];
          if(url.endsWith('/versions')){const value={version:body.version,draftRevision:body.expectedRevision,createdAt:'2026-12-30T12:00:00'};this.versions.push(value);return value;}
          if(url.endsWith('/draft')){this.data[id].revision++;return structuredClone(this.data[id]);}
          if(url.endsWith('/status')){this.data[id].status=body.active?'ACTIVE':'INACTIVE';return structuredClone(this.data[id]);}
          if(url.endsWith('/copies')){const value={...structuredClone(this.data[id]),id:body.code,code:body.code,name:body.name};return this.data[value.id]=value;}
          const value={...strategy(body.code),...structuredClone(body),id:body.code,mode:body.draft.mode,status:'INACTIVE',references:{},validation:['SELECTION.template','TIMING.template','POSITION.template','EXIT_RISK.template']};
          return this.data[value.id]=value;
        }
      };
      const routes=dynamicRoutes[0].children.find(route => route.path === '/strategies').children.filter(route=>['strategies','strategyDraft'].includes(route.name));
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
                if (!req.url.startsWith('/strategies/config')) return next();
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
        url: `http://127.0.0.1:${server.httpServer.address().port}/strategies`,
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
        await pause(400);
        const result = await call('Page.captureScreenshot', {
          format: 'png',
          captureBeyondViewport: false,
        });
        await fs.writeFile(
          '/tmp/strategy-draft-' + name + '.png',
          Buffer.from(result.data, 'base64'),
        );
      };

      await waitFor(
        `document.querySelectorAll('.strategy-list .el-table__body-wrapper tbody tr').length===2`,
      );
      assert.equal(
        await evaluate(`window.fixture.calls.some(c=>c.url!=='/api/v1/research/strategies')`),
        false,
        'list loads no draft or template catalog',
      );
      await shot('list');
      assert.equal(await evaluate(`!!document.querySelector('.filter-field--template')`), false);
      assert.equal(
        await evaluate(
          `new Set([...document.querySelectorAll('.filter-field')].map(el=>Math.round(el.getBoundingClientRect().top))).size`,
        ),
        1,
      );
      await input('.filter-field--keyword input', '趋势');
      await click('button', '查询');
      await click('.el-pagination button.btn-next', '');
      await waitFor(`window.fixture.calls.at(-1).params.pageNo===2`);
      await click('.strategy-list button', '编辑草稿');
      await waitFor(bodyContains('alpha · 草稿修订号 0'));
      assert.equal(await evaluate('location.pathname'), '/strategies/config/draft');
      assert.equal(await evaluate(`!!document.querySelector('.strategy-list')`), false);
      assert.equal(await evaluate(`document.querySelectorAll('.template-slot').length`), 1);
      await waitFor(
        `document.querySelector('[data-parameter="enabled"] .el-select input')?.value==='否'`,
      );
      assert.equal(
        await evaluate(`document.querySelectorAll('.parameter input[type=checkbox]').length`),
        0,
      );
      assert.equal(
        await evaluate(
          `document.querySelector('[data-parameter="weight"] input[type=text]').value`,
        ),
        '0',
      );
      assert.equal(
        await evaluate(
          `document.querySelector('[data-parameter="strategy-code"]').innerText.includes('子策略编码')`,
        ),
        true,
      );
      assert.equal(
        await evaluate(`window.fixture.data.alpha.references.COMPLETE.parameters[0].name`),
        '子策略稳定编码',
        'display wording preserves fixed bytes',
      );
      await shot('detail');
      await input('.identity-grid .el-form-item:nth-child(2) input', '编辑后的策略');
      await input('.credential-panel input', 'temporary-key');
      await evaluate('window.fixture.failSave=true');
      await click('button', '保存草稿');
      await waitFor(bodyContains('草稿修订号冲突'));
      assert.equal(
        await evaluate(
          `document.querySelector('.identity-grid .el-form-item:nth-child(2) input').value`,
        ),
        '编辑后的策略',
      );
      await evaluate('window.fixture.failSave=false');
      await click('button', '保存草稿');
      await waitFor(bodyContains('alpha · 草稿修订号 1'));
      assert.deepEqual(await evaluate('window.fixture.writes.at(-1).body.draft.template.values'), {
        enabled: false,
        weight: '0',
      });
      assert.equal(
        await evaluate(`window.fixture.writes.at(-1).config.headers['X-Strategy-Check-Key']`),
        'temporary-key',
      );
      assert.equal(await evaluate(`location.search.includes('temporary-key')`), false);
      await click('.heading-actions button', '发布版本');
      await waitFor(`!!document.querySelector('.el-drawer .history')`);
      await input('.history input[placeholder="例如 1.0.0"]', '1.0.0');
      await click('.el-drawer button', '发布版本');
      await waitFor(`document.querySelector('.el-message-box')?.textContent.includes('发布确认')`);
      await click('.el-message-box button', '确定');
      await waitFor(`document.querySelector('.history .el-table').innerText.includes('1.0.0')`);
      assert.equal(await evaluate(`window.fixture.versions[0].draftRevision`), 1);
      await click('button', '恢复为草稿');
      await waitFor(
        `document.querySelector('.el-message-box')?.textContent.includes('从历史版本恢复')`,
      );
      await click('.el-message-box button', '确定');
      await waitFor(bodyContains('alpha · 草稿修订号 2'));
      await evaluate('window.beforeReload=true');
      await call('Page.reload');
      await waitFor(
        `!window.beforeReload && document.body.innerText.includes('alpha · 草稿修订号 0')`,
      );
      assert.equal(await evaluate(`new URLSearchParams(location.search).get('id')`), 'alpha');
      assert.equal(await evaluate(`document.querySelector('.credential-panel input').value`), '');
      await click('button', '返回列表');
      await waitFor(`document.querySelector('.filter-field--keyword input')?.value==='趋势'`);
      assert.equal(
        await evaluate(
          `window.fixture.calls.filter(c=>c.url==='/api/v1/research/strategies').at(-1).params.pageNo`,
        ),
        2,
      );
      // Old URLs retain the draft identity.
      await evaluate(`window.fixture.router.push('/strategies?id=beta')`);
      await waitFor(bodyContains('beta · 草稿修订号 0'));
      assert.equal(await evaluate('location.pathname'), '/strategies/config/draft');
      // In-flight detail cannot replace a newer selection.
      await evaluate(
        `window.fixture.hold='alpha';window.fixture.router.push('/strategies/config/draft?id=alpha')`,
      );
      await waitFor(`!!window.fixture.release`);
      await evaluate(`window.fixture.router.push('/strategies/config/draft?id=beta')`);
      await waitFor(bodyContains('beta · 草稿修订号 0'));
      await evaluate(`window.fixture.hold=null;window.fixture.release()`);
      await pause(100);
      assert.equal(await evaluate(`document.querySelector('.identity-grid input').value`), 'beta');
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
          `document.querySelector('.strategy-draft-page').scrollHeight>document.querySelector('.strategy-draft-page').clientHeight`,
        ),
        true,
      );
      await click('button', '返回列表');
      await waitFor(`!!document.querySelector('.strategy-list')`);
      await shot('narrow-list');
      assert.equal(await evaluate(`document.documentElement.scrollWidth<=innerWidth`), true);
      await evaluate(`window.fixture.router.push('/strategies?keyword=稳健&pageNo=1')`);
      await waitFor(
        `document.querySelector('.filter-field--keyword input')?.value==='稳健' && window.fixture.calls.at(-1).params?.keyword==='稳健'`,
      );
      await click('button', '新建策略');
      await waitFor(`!!document.querySelector('.el-dialog')`);
      await shot('create');
      assert.equal(
        await evaluate(
          `document.querySelector('.el-dialog').getBoundingClientRect().bottom <= innerHeight`,
        ),
        true,
      );
      assert.equal(
        await evaluate(`!!document.querySelector('.el-dialog .configuration-workspace')`),
        false,
      );
      assert.equal(
        await evaluate(`document.querySelectorAll('.el-dialog .el-form-item.is-required').length`),
        3,
      );
      assert.ok(
        await evaluate(
          `document.querySelector('.el-dialog .identity-grid input').placeholder.includes('64')`,
        ),
      );
      await input('.el-dialog .identity-grid input', 'new-strategy');
      await input('.el-dialog .identity-grid .el-form-item:nth-child(2) input', '新建策略');
      await click('.el-dialog button', '保存草稿');
      await waitFor(bodyContains('new-strategy · 草稿修订号 0'));
      assert.equal(await evaluate('location.pathname'), '/strategies/config/draft');
      await waitFor(`!document.querySelector('.el-dialog')`);
      assert.equal(
        await evaluate(`document.querySelectorAll('.stage-tabs .el-tabs__item').length`),
        4,
      );
      assert.equal(
        await evaluate(`document.querySelector('.identity-badges').innerText.includes('停用')`),
        true,
      );
      assert.equal(
        await evaluate(`window.fixture.writes.at(-1).body.draft.stages.SELECTION`),
        null,
      );
      assert.equal(
        await evaluate(`!!document.querySelector('.configuration-section .el-radio-group')`),
        false,
      );
      await shot('stage-tabs');
      await evaluate(`window.fixture.router.push('/strategies/config/draft')`);
      await waitFor(bodyContains('缺少策略编号'));
      assert.equal(await evaluate(`!!document.querySelector('.draft-form')`), false);
      await evaluate(
        `window.fixture.failDetail=true;window.fixture.router.push('/strategies/config/draft?id=alpha')`,
      );
      await waitFor(bodyContains('草稿暂时无法读取'));
      assert.equal(await evaluate(`!!document.querySelector('.draft-form')`), false);
      await evaluate(`window.fixture.failDetail=false`);
      await click('button', '重新加载');
      await waitFor(bodyContains('alpha · 草稿修订号 0'));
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
