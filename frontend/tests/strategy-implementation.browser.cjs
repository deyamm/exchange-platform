/** 真实Chrome→Gateway→research→Python→隔离SQL；独立Vite挂载正式页面及Router。 */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('受信内置登记、只读定义、显式检查及刷新原身份', { timeout: 115000 }, async () => {
  const gateway = process.env.STRATEGY_GATEWAY_URL;
  const resultFile = process.env.STRATEGY_E2E_RESULT_FILE;
  const frontendPort = Number(process.env.STRATEGY_FRONTEND_PORT);
  assert.ok(gateway && resultFile && frontendPort, '必须由隔离Java编排提供环境');
  const frontend = path.resolve(__dirname, '..');
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 's04-browser-'));
  const entry = path.join(directory, 'entry.js');
  await fs.writeFile(
    entry,
    `
    import {createApp} from 'vue';
    import {createRouter, createWebHistory} from 'vue-router';
    import ElementPlus from 'element-plus';
    import 'element-plus/dist/index.css';
    import Page from '${frontend}/src/views/strategies/implementations/StrategyImplementationPage.vue';
    import DetailPage from '${frontend}/src/views/strategies/implementations/StrategyImplementationDetailPage.vue';
    import DraftPage from '${frontend}/src/views/strategies/config/StrategyDraftPage.vue';
    import StrategyPage from '${frontend}/src/views/strategies/config/StrategyPage.vue';
    import TemplatePage from '${frontend}/src/views/strategies/templates/StrategyTemplatePage.vue';
    import TemplateDetailPage from '${frontend}/src/views/strategies/templates/StrategyTemplateDetailPage.vue';
    const page=new URLSearchParams(location.search).get('page');
    const selectedPage=page==='strategy'?StrategyPage:page==='templates'?TemplatePage:Page;
    const router=createRouter({history:createWebHistory(), routes:[{path:'/strategies/config',component:StrategyPage},{path:'/strategies/config/draft',component:DraftPage},{path:'/strategies/templates',component:TemplatePage},{path:'/strategies/templates/detail',component:TemplateDetailPage},{path:'/strategies/implementations',component:Page},{path:'/strategies/implementations/detail',component:DetailPage},{path:'/:pathMatch(.*)*', component:selectedPage}]});
    createApp({template:'<router-view />'}).use(ElementPlus).use(router).mount('#app');
  `,
  );
  let server, chrome, ws;
  const errors = [];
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
          name: 's04-production-page',
          configureServer(vite) {
            vite.middlewares.use((req, res, next) => {
              if (
                !req.url.startsWith('/__strategy_test.html') &&
                !req.url.startsWith('/strategies/implementations') &&
                !req.url.startsWith('/strategies')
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
      optimizeDeps: { entries: [entry] },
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
    let debuggingPort;
    for (let i = 0; i < 100; i++) {
      try {
        debuggingPort = (
          await fs.readFile(`${directory}/profile/DevToolsActivePort`, 'utf8')
        ).split('\n')[0];
        break;
      } catch {
        await pause(100);
      }
    }
    assert.ok(debuggingPort, 'Chrome启动成功');
    const tabs = await (await fetch(`http://127.0.0.1:${debuggingPort}/json/list`)).json();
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
        throw Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
      return result.result.value;
    };
    const waitFor = async (expression) => {
      for (let i = 0; i < 400; i++) {
        if (await evaluate(expression)) return;
        await pause(50);
      }
      throw Error(
        `超时: ${expression}\n${await evaluate('document.body.innerText')}\n${errors.join(
          '\n',
        )}\n${await evaluate(
          `JSON.stringify([...document.querySelectorAll('.el-select')].map(el=>el.outerHTML))`,
        )}`,
      );
    };
    const click = async (label, within = 'document') => {
      const expression = `[...${within}.querySelectorAll('button')].find(el=>el.offsetParent!==null && !el.disabled && el.textContent.trim()===${JSON.stringify(
        label,
      )})`;
      await waitFor(`!!(${expression})`);
      await evaluate(`(${expression}).click()`);
    };
    const contains = (text) => `document.body.innerText.includes(${JSON.stringify(text)})`;
    const clickElement = async (expression) => {
      await evaluate(`(${expression}).scrollIntoView({block:'center'})`);
      await waitFor(
        `(()=>{const el=${expression};const r=el.getBoundingClientRect();return el.contains(document.elementFromPoint(r.x+r.width/2,r.y+r.height/2))})()`,
      );
      await call('Input.dispatchMouseEvent', { type: 'mouseMoved', x: 0, y: 0 });
      const point = await evaluate(
        `(()=>{const r=(${expression}).getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2}})()`,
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
    await call('Emulation.setDeviceMetricsOverride', {
      width: 1440,
      height: 1100,
      deviceScaleFactor: 1,
      mobile: false,
    });
    await call('Runtime.enable');
    await call('Page.navigate', { url: `http://127.0.0.1:${frontendPort}/__strategy_test.html` });
    await waitFor(contains('暂无已登记版本'));
    await waitFor(`document.querySelectorAll('.el-select-dropdown__item').length >= 2`);
    await waitFor(
      `!![...document.querySelectorAll('.el-form-item')].find(el=>el.innerText.includes('内置版本'))?.querySelector('input')`,
    );
    await clickElement(
      `[...document.querySelectorAll('.el-form-item')].find(el=>el.innerText.includes('内置版本')).querySelector('input')`,
    );
    await waitFor(
      `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.offsetParent!==null && el.textContent.trim()==='builtin-selection@1.0.0')`,
    );
    await evaluate(
      `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.textContent.trim()==='builtin-selection@1.0.0').click()`,
    );
    await click('登记所选版本');
    // Admission currently returns to the list; use its explicit detail entry.
    await waitFor(
      `document.querySelector('.versions-card .el-table__body')?.innerText.includes('builtin-selection')`,
    );
    await click(
      '详情',
      `[...document.querySelectorAll('.versions-card .el-table__row')].find(el=>el.innerText.includes('builtin-selection'))`,
    );
    await waitFor(
      `document.querySelector('.detail')?.innerText.includes('builtin-selection@1.0.0')`,
    );
    await waitFor(`!!document.querySelector('.detail code')?.textContent`);
    const digest = await evaluate(`document.querySelector('.detail code').textContent`);
    assert.match(digest, /^[a-f0-9]{64}$/);
    assert.equal(
      await evaluate(
        `document.querySelector('.detail').innerText.includes('以已发布版本和运行准入检查为准')`,
      ),
      true,
    );
    assert.equal(
      await evaluate(`document.querySelector('.detail').innerText.includes('false')`),
      true,
    );
    assert.equal(
      await evaluate(`document.querySelectorAll('.summary input,.detail .el-table input').length`),
      0,
      '固定定义只读',
    );
    await click('重新检查');
    await waitFor(
      `![...document.querySelectorAll('button')].some(el=>el.textContent.includes('重新检查') && el.disabled)`,
    );
    const persisted = await evaluate(
      `(async()=>{const r=await(await fetch('/api/v1/research/strategy-implementations/builtin-selection/versions/1.0.0')).json();return r.data})()`,
    );
    assert.equal(persisted.latestCheck.declarationStatus, 'PASSED');
    assert.equal(persisted.latestCheck.dependencyStatus, 'SATISFIED');
    assert.equal(persisted.digest, digest);
    await call('Page.reload');
    await waitFor(
      `document.querySelector('.detail code')?.textContent===${JSON.stringify(digest)}`,
    );
    await waitFor(`document.querySelector('.detail')?.innerText.includes('参数定义')`);
    assert.equal(await evaluate(`new URL(location.href).searchParams.get('version')`), '1.0.0');
    assert.equal(
      await evaluate(`document.querySelector('.detail').innerText.includes('参数定义')`),
      true,
    );
    // G2: actual file input, admission, local original download, fixed template selection and publication.
    const capability = process.env.STRATEGY_CHECK_KEY;
    assert.ok(capability, 'isolated orchestration supplies the scoped test capability');
    const fill = async (label, value) => {
      const expression = `[...document.querySelectorAll('.el-form-item')].find(el=>el.innerText.trim().startsWith(${JSON.stringify(
        label,
      )}))?.querySelector('input,textarea')`;
      await waitFor(`!!(${expression})`);
      await evaluate(
        `(()=>{const el=${expression};el.value=${JSON.stringify(
          value,
        )};el.dispatchEvent(new Event('input',{bubbles:true}))})()`,
      );
    };
    await click('返回列表');
    await waitFor(`!!document.querySelector('.strategy-implementations')`);
    await evaluate(
      `[...document.querySelectorAll('.el-collapse-item__header')].find(el=>el.textContent.includes('单文件上传')).click()`,
    );
    await waitFor(
      `document.querySelector('[data-testid="strategy-source-file"]')?.offsetParent!==null`,
    );
    await fill('操作密钥', capability);
    const sourcePath = path.resolve(
      frontend,
      '../data-server/app/strategy_skeletons/complete_skeleton.py',
    );
    const { root: dom } = await call('DOM.getDocument');
    const { nodeId } = await call('DOM.querySelector', {
      nodeId: dom.nodeId,
      selector: '[data-testid="strategy-source-file"]',
    });
    await call('DOM.setFileInputFiles', { nodeId, files: [sourcePath] });
    await fill('实现编码', 'custom-complete');
    await fill('模板编码', 'template-browser-custom');
    await click('检查并登记实现及模板');
    await waitFor(
      `document.querySelector('.versions-card .el-table__body')?.innerText.includes('custom-complete')`,
    );
    await click(
      '详情',
      `[...document.querySelectorAll('.versions-card .el-table__row')].find(el=>el.innerText.includes('custom-complete'))`,
    );
    await waitFor(`document.querySelector('.detail')?.innerText.includes('custom-complete@1.0.0')`);
    await waitFor(`document.querySelector('.detail')?.innerText.includes('文件上传')`);
    await fill('操作密钥', capability);
    await click('查看源文件');
    await waitFor(
      `document.querySelector('.detail .source-content')?.textContent.includes('STRATEGY_DECLARATION')`,
    );
    await call('Browser.setDownloadBehavior', { behavior: 'allow', downloadPath: directory });
    await click('下载源文件');
    const download = path.join(directory, 'custom-complete@1.0.0.py');
    for (let i = 0; i < 100; i++) {
      if (await fs.stat(download).catch(() => null)) break;
      await pause(50);
    }
    assert.deepEqual(await fs.readFile(download), await fs.readFile(sourcePath));
    const sourceDigest = require('node:crypto')
      .createHash('sha256')
      .update(await fs.readFile(sourcePath))
      .digest('hex');
    await call('Page.navigate', {
      url: `http://127.0.0.1:${frontendPort}/__strategy_test.html?page=templates&code=template-browser-custom&version=1.0.0`,
    });
    await waitFor(
      `document.querySelector('.detail')?.innerText.includes('template-browser-custom@1.0.0')`,
    );
    await evaluate(
      `[...document.querySelectorAll('.el-collapse-item__header')].find(el=>el.textContent.includes('文件摘要')).click()`,
    );
    await waitFor(
      `document.querySelector('.detail code')?.textContent===${JSON.stringify(sourceDigest)}`,
    );
    await call('Page.navigate', {
      url: `http://127.0.0.1:${frontendPort}/__strategy_test.html?page=strategy`,
    });
    await waitFor(`document.body.innerText.includes('策略列表')`);
    await fill('操作密钥', capability);
    await click('新建策略');
    await fill('策略编码', 'browser-custom-published');
    await fill('名称', 'Browser custom publication');
    await evaluate(
      `[...document.querySelectorAll('.draft-form .el-radio')].find(el=>el.textContent.includes('完整模板')).click()`,
    );
    assert.equal(
      await evaluate(`document.querySelectorAll('.el-dialog .template-slot').length`),
      0,
    );
    await click('保存草稿');
    await waitFor(
      `document.body.innerText.includes('browser-custom-published · 草稿修订号 0') && !document.querySelector('.el-dialog')`,
    );
    await waitFor(`document.querySelectorAll('.template-slot').length===1`);
    await clickElement(`document.querySelector('[data-stage="COMPLETE"] .el-select input')`);
    await waitFor(
      `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.offsetParent!==null && el.textContent.includes('complete开发骨架'))`,
    );
    await evaluate(
      `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.textContent.includes('complete开发骨架')).click()`,
    );
    for (const event of ['DECISION', 'EXIT_RISK']) {
      await waitFor(`document.querySelector('[data-event="${event}"] input')`);
      await evaluate(
        `(()=>{const el=document.querySelector('[data-event="${event}"] input');el.value='1';el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));el.blur()})()`,
      );
    }
    await evaluate(
      `(()=>{const el=document.querySelector('.credential-panel input');el.value=${JSON.stringify(
        capability,
      )};el.dispatchEvent(new Event('input',{bubbles:true}))})()`,
    );
    await click('保存草稿');
    await waitFor(`document.body.innerText.includes('browser-custom-published · 草稿修订号 1')`);
    await click('启用策略');
    await waitFor(`document.querySelector('.identity-badges')?.innerText.includes('启用')`);
    await click('发布版本');
    await waitFor(`document.querySelector('.history input[placeholder="例如 1.0.0"]')`);
    await evaluate(
      `(()=>{const input=document.querySelector('.history input[placeholder="例如 1.0.0"]');input.value='1.0.0';input.dispatchEvent(new Event('input',{bubbles:true}))})()`,
    );
    await click('发布版本', "document.querySelector('.history')");
    await waitFor(`!!document.querySelector('.el-message-box')`);
    await click('确定');
    await waitFor(
      `document.querySelector('.history .el-table__body')?.innerText.includes('1.0.0')`,
    );
    const publication = await evaluate(`(async()=>{
      const strategy=(await(await fetch('/api/v1/research/strategies?keyword=browser-custom-published')).json()).data.records[0];
      return (await(await fetch('/api/v1/research/strategies/'+strategy.id+'/versions/1.0.0')).json()).data;
    })()`);
    assert.equal(publication.snapshot.templates.COMPLETE.implementationDigest, sourceDigest);
    assert.equal(publication.snapshot.effective.template.values.window, 0);
    assert.equal(publication.snapshot.effective.template.values.enabled, false);
    assert.equal(publication.snapshot.effective.template.values.exposure, '0');
    assert.equal(publication.snapshot.implementations.COMPLETE.source, 'CANDIDATE');
    assert.deepEqual(errors, []);
    await fs.writeFile(
      resultFile,
      JSON.stringify({
        implementationCode: persisted.implementationCode,
        version: persisted.version,
        digest,
        customDigest: sourceDigest,
        customVersionId: publication.id,
        declarationStatus: persisted.latestCheck.declarationStatus,
        dependencyStatus: persisted.latestCheck.dependencyStatus,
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
});
