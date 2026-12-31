/** Chrome→Vite→Gateway→research verifies the strategy editor, draft read and status retention. */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('策略草稿选择固定模板、保存并刷新原读', { timeout: 90000 }, async () => {
  const gateway = process.env.STRATEGY_GATEWAY_URL;
  const frontendPort = Number(process.env.STRATEGY_FRONTEND_PORT);
  const resultFile = process.env.STRATEGY_E2E_RESULT_FILE;
  assert.ok(gateway && frontendPort && resultFile, '由隔离Java用例提供Gateway配置');
  const frontend = path.resolve(__dirname, '..');
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 's03-browser-'));
  const entry = path.join(directory, 'entry.js');
  await fs.writeFile(
    entry,
    `import {createApp} from 'vue';import {createRouter,createWebHistory} from 'vue-router';import ElementPlus from 'element-plus';import 'element-plus/dist/index.css';import Page from '${frontend}/src/views/strategies/config/StrategyPage.vue';import DraftPage from '${frontend}/src/views/strategies/config/StrategyDraftPage.vue';const router=createRouter({history:createWebHistory(),routes:[{path:'/strategies/config',component:Page},{path:'/strategies/config/draft',component:DraftPage},{path:'/:pathMatch(.*)*',component:Page}]});createApp({template:'<router-view />'}).use(ElementPlus).use(router).mount('#app');`,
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
              if (
                !req.url.startsWith('/__strategy_test.html') &&
                !req.url.startsWith('/strategies/config')
              )
                return next();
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
    ws.addEventListener('message', (event) => {
      const message = JSON.parse(event.data);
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
    const evaluate = async (expression) => {
      const result = await call('Runtime.evaluate', {
        expression,
        returnByValue: true,
        awaitPromise: true,
      });
      if (result.exceptionDetails)
        throw Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
      return result.result.value;
    };
    const waitFor = async (expression) => {
      for (let i = 0; i < 300; i++) {
        try {
          if (await evaluate(expression)) return;
        } catch {}
        await pause(50);
      }
      const selects = await evaluate(
        `(()=>({selects:[...document.querySelectorAll('.template-picker input')].map(el=>({disabled:el.disabled,readonly:el.readOnly,value:el.value})),options:[...document.querySelectorAll('.el-select-dropdown__item')].map(el=>({text:el.textContent,visible:el.offsetParent!==null}))}))()`,
      );
      throw Error(
        `timeout: ${expression}\n${await evaluate(
          'document.body.innerText',
        )}\nselect state: ${JSON.stringify(selects)}`,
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
      await evaluate(`(${expression}).scrollIntoView({block:'center'})`);
      await waitFor(
        `(()=>{const el=${expression};const rect=el.getBoundingClientRect();return el.contains(document.elementFromPoint(rect.x+rect.width/2,rect.y+rect.height/2))})()`,
      );
      // Leave the previous pointer target, including a control replaced during route navigation.
      await call('Input.dispatchMouseEvent', { type: 'mouseMoved', x: 0, y: 0 });
      const point = await evaluate(
        `(()=>{const rect=(${expression}).getBoundingClientRect();return {x:rect.x+rect.width/2,y:rect.y+rect.height/2}})()`,
      );
      // Element Plus guards menu clicks with mouseenter, just as an actual pointer interaction does.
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
    const fill = async (label, value) => {
      const selector = `[...document.querySelectorAll('.draft-form .el-form-item')].find(el=>el.querySelector('.el-form-item__label')?.textContent===${JSON.stringify(
        label,
      )}).querySelector('input,textarea')`;
      await evaluate(
        `(()=>{const el=${selector};el.value=${JSON.stringify(
          value,
        )};el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));})()`,
      );
    };
    const selectTemplate = async (slot, code) => {
      const base = `document.querySelector('[data-stage="${slot}"]')`;
      await waitFor(
        `!!${base}.querySelector('.el-select input') && !document.querySelector('.el-overlay.is-drawer')`,
      );
      await clickElement(`${base}.querySelector('.el-select input')`);
      await waitFor(
        `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.offsetParent!==null && el.textContent.includes(${JSON.stringify(
          code,
        )}))`,
      );
      await evaluate(
        `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.textContent.includes(${JSON.stringify(
          code,
        )})).click()`,
      );
    };
    await call('Emulation.setDeviceMetricsOverride', {
      width: 1440,
      height: 1200,
      deviceScaleFactor: 1,
      mobile: false,
    });
    const reload = async () => {
      const before = (await call('Page.getFrameTree')).frameTree.frame.loaderId;
      await call('Page.reload');
      for (let i = 0; i < 300; i++) {
        const frame = (await call('Page.getFrameTree')).frameTree.frame;
        if (frame.loaderId !== before) {
          await waitFor(`document.readyState==='complete'`);
          return;
        }
        await pause(50);
      }
      throw Error('页面没有完成导航');
    };
    await call('Runtime.enable');
    await call('Page.navigate', { url: `http://127.0.0.1:${frontendPort}/__strategy_test.html` });
    await waitFor(
      `!![...document.querySelectorAll('button')].find(el=>el.textContent.includes('新建策略'))`,
    );
    console.log('create identity');
    await click('新建策略');
    await waitFor(`!!document.querySelector('.el-dialog')`);
    await fill('策略编码', 'browser-stage');
    await fill('名称', 'Browser stage');
    await fill('投资风格', 'value');
    await fill('投资方法', 'trend');
    assert.equal(
      await evaluate(`document.querySelectorAll('.el-dialog .template-slot').length`),
      0,
    );
    await click('保存草稿');
    await waitFor(
      `document.body.innerText.includes('browser-stage · 草稿修订号 0') && !document.querySelector('.el-dialog')`,
    );
    for (const [slot, name] of Object.entries({
      SELECTION: '内置标的选择模板',
      TIMING: '内置择时模板',
      POSITION: '内置仓位管理模板',
      EXIT_RISK: '内置退出风控模板',
    })) {
      await evaluate(`document.querySelector('#tab-${slot}').click()`);
      console.log('configure stage', slot);
      await selectTemplate(slot, name);
    }
    await evaluate(`document.querySelector('#tab-SELECTION').click()`);
    await waitFor(`document.querySelector('[data-parameter="include-suspended"] .el-select')`);
    await clickElement(
      `document.querySelector('[data-parameter="include-suspended"] .el-select input')`,
    );
    await waitFor(
      `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.offsetParent!==null && el.textContent.trim()==='否')`,
    );
    await evaluate(
      `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.textContent.trim()==='否').click()`,
    );
    for (const event of ['DECISION', 'EXIT_RISK']) {
      await evaluate(
        `(()=>{const el=document.querySelector('[data-event="${event}"] input');el.value='1';el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));el.blur()})()`,
      );
    }
    await click('保存草稿');
    await waitFor(`document.body.innerText.includes('browser-stage · 草稿修订号 1')`);
    const staged = await evaluate(
      `(async()=>{const r=await(await fetch('/api/v1/research/strategies?keyword=browser-stage')).json();return r.data.records[0]})()`,
    );
    assert.equal(staged.status, 'INACTIVE');
    assert.equal(staged.draft.mode, 'STAGE');
    assert.equal(Object.keys(staged.draft.stages).length, 4);
    assert.equal(staged.draft.stages.SELECTION.values['include-suspended'], false);
    assert.deepEqual(staged.draft.stages.POSITION.values, {});
    assert.equal(staged.draft.events.DECISION.interval, 1);
    assert.equal(staged.draft.events.EXIT_RISK.interval, 1);
    await reload();
    await waitFor(
      `document.body.innerText.includes('browser-stage · 草稿修订号 1') && document.querySelector('[data-parameter="include-suspended"] .el-select input')?.value==='否'`,
    );
    await fill('名称', 'Browser stage edited');
    await click('保存草稿');
    await waitFor(`document.body.innerText.includes('草稿修订号 2')`);
    await click('返回列表');
    console.log('create identity');
    await click('新建策略');
    await fill('策略编码', 'browser-complete');
    await fill('名称', 'Browser complete');
    await evaluate(
      `[...document.querySelectorAll('.el-dialog .el-radio')].find(el=>el.textContent.includes('完整模板')).click()`,
    );
    await click('保存草稿');
    await waitFor(
      `document.body.innerText.includes('browser-complete · 草稿修订号 0') && !document.querySelector('.el-dialog')`,
    );
    console.log('configure complete');
    await selectTemplate('COMPLETE', '内置完整策略模板');
    await waitFor(`document.querySelector('[data-parameter="universe"]')`);
    await click('保存草稿');
    await waitFor(`document.body.innerText.includes('browser-complete · 草稿修订号 1')`);
    const persisted = await evaluate(
      `(async()=>{const r=await(await fetch('/api/v1/research/strategies?keyword=browser-complete')).json();return r.data.records[0]})()`,
    );
    assert.equal(persisted.draft.mode, 'COMPLETE');
    assert.equal('stages' in persisted.draft, false);
    assert.equal(persisted.draft.template.templateCode, 'template-complete');
    assert.deepEqual(persisted.draft.template.values, {});
    assert.ok(persisted.validation.includes('COMPLETE.universe'));
    await reload();
    await waitFor(
      `document.body.innerText.includes('browser-complete · 草稿修订号 1') && document.querySelectorAll('.template-slot').length===1`,
    );
    const copied = await evaluate(
      `(async()=>{const r=await(await fetch('/api/v1/research/strategies/${persisted.id}/copies',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({code:'browser-copy',name:'Browser copy'})})).json();return r.data})()`,
    );
    assert.deepEqual(copied.draft, persisted.draft);
    assert.notEqual(copied.id, persisted.id);
    const stopped = await evaluate(
      `(async()=>{const r=await(await fetch('/api/v1/research/strategies/${persisted.id}/status',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({active:false})})).json();return r.data})()`,
    );
    assert.equal(stopped.status, 'INACTIVE');
    assert.deepEqual(stopped.draft, persisted.draft);
    await reload();
    await waitFor(
      `document.body.innerText.includes('browser-complete') && document.body.innerText.includes('停用')`,
    );
    // G4: prepare a valid persisted draft through the real gateway, then publish via the product UI.
    await evaluate(`(async()=>{
      await fetch('/api/v1/research/strategies/${persisted.id}/status',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({active:true})});
      const current=(await(await fetch('/api/v1/research/strategies/${persisted.id}')).json()).data;
      const draft=structuredClone(current.draft);draft.template.values.universe=['600000.SH'];
      draft.events={DECISION:{unit:'TRADING_DAY',interval:1},EXIT_RISK:{unit:'TRADING_DAY',interval:1}};
      const body={code:current.code,name:current.name,description:current.description,styleTags:current.styleTags,methodTags:current.methodTags,draft,expectedRevision:current.revision};
      const r=await(await fetch('/api/v1/research/strategies/${persisted.id}',{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})).json();
      if(r.code!==0)throw Error(JSON.stringify(r));
    })()`);
    await reload();
    await click('发布版本');
    await waitFor(`document.querySelector('.history input[placeholder="例如 1.0.0"]')`);
    await evaluate(
      `(()=>{const el=document.querySelector('.history input[placeholder="例如 1.0.0"]');el.value='1.0.0';el.dispatchEvent(new Event('input',{bubbles:true}));})()`,
    );
    await click('发布版本', "document.querySelector('.history')");
    await waitFor(`document.querySelector('.el-message-box')?.textContent.includes('发布确认')`);
    await click('确定', "document.querySelector('.el-message-box')");
    await waitFor(`document.querySelector('.history .el-table')?.innerText.includes('1.0.0')`);
    await click('查看版本');
    await waitFor(
      `[...document.querySelectorAll('.history .el-collapse-item__header')].some(el=>el.textContent.includes('原版本 1.0.0'))`,
    );
    await evaluate(
      `[...document.querySelectorAll('.history .el-collapse-item__header')].find(el=>el.textContent.includes('原版本 1.0.0')).click()`,
    );
    await waitFor(
      `document.querySelector('.history pre')?.textContent.includes('AND_BEFORE_OR_V1')`,
    );
    await click('复查可用性');
    await waitFor(`document.querySelector('.history')?.textContent.includes('本次检查结果')`);
    await click('恢复为草稿');
    await waitFor(
      `document.querySelector('.el-message-box')?.textContent.includes('从历史版本恢复')`,
    );
    await click('确定', "document.querySelector('.el-message-box')");
    await waitFor(`document.body.innerText.includes('browser-complete · 草稿修订号 3')`);
    await reload();
    await click('历史版本');
    await waitFor(`document.querySelector('.history .el-table')?.innerText.includes('1.0.0')`);
    await fs.writeFile(
      resultFile,
      JSON.stringify({ stage: staged, complete: persisted, copy: copied }),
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
});
