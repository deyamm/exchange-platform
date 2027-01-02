/** 使用真实P API的Chrome集成用例；浏览器只连Vite，由Vite代理至正式Gateway。 */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test(
  'portfolio valuation: Chrome calculates through production Gateway and reads the persisted original',
  { timeout: 80000 },
  async () => {
    const gateway = process.env.PORTFOLIO_GATEWAY_URL;
    const spec = JSON.parse(process.env.PORTFOLIO_E2E_SPEC || '{}');
    const portfolioId = spec.id;
    const resultFile = process.env.PORTFOLIO_E2E_RESULT_FILE;
    assert.ok(gateway, 'isolated Gateway URL is required');
    assert.ok(portfolioId, 'isolated portfolio id is required');
    assert.ok(resultFile, 'snapshot result path is required');

    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'portfolio-gateway-browser-'));
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(
      entry,
      `
        import {createApp} from 'vue';
        import ElementPlus from 'element-plus';
        import 'element-plus/dist/index.css';
        import {createMemoryHistory,createRouter} from 'vue-router';
        import Detail from '${frontend}/src/views/portfolio/PortfolioDetailPage.vue';
        import List from '${frontend}/src/views/portfolio/PortfolioPage.vue';
        import Account from '${frontend}/src/views/account/simulation/AccountPage.vue';
        import Summary from '${frontend}/src/views/account/summary/AccountSummaryPage.vue';
        const router=createRouter({history:createMemoryHistory(),routes:[{path:'/portfolio/:id',component:Detail},{path:'/portfolio',component:List},{path:'/account',component:Account},{path:'/account/summary',component:Summary}]});
        window.testRouter=router;
        await router.push(${JSON.stringify(
          spec.strategy,
        )} ? (sessionStorage.getItem('p01-strategy-id') ? '/portfolio/'+sessionStorage.getItem('p01-strategy-id') : '/portfolio') : ${JSON.stringify(
        spec.crud,
      )} && !sessionStorage.getItem('portfolio-crud-complete')?'/portfolio':'/portfolio/${portfolioId}');
        await router.isReady();
        if (${JSON.stringify(
          spec.accountAnalysis,
        )} && sessionStorage.getItem('h08-report')) await router.replace({query:{accountAnalysis:sessionStorage.getItem('h08-report')}});
        createApp({template:'<router-view />'}).use(router).use(ElementPlus).mount('#app');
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
            name: 'portfolio-gateway-test-entry',
            configureServer(vite) {
              vite.middlewares.use((req, res, next) => {
                if (req.url !== '/__portfolio_gateway_test.html') return next();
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
            { find: 'vue-router', replacement: path.join(frontend, 'node_modules/vue-router') },
            { find: '/@', replacement: path.join(frontend, 'src') },
            {
              find: 'vue',
              replacement: path.join(frontend, 'node_modules/vue/dist/vue.esm-bundler.js'),
            },
            { find: 'element-plus', replacement: path.join(frontend, 'node_modules/element-plus') },
          ],
        },
        server: {
          // 临时端口不占用用户开发服务；代理按正式允许的开发Origin发送，测试不覆盖CORS策略。
          host: 'localhost',
          port: 0,
          fs: { allow: [frontend, directory] },
          proxy: {
            '/api': {
              target: gateway,
              changeOrigin: true,
              headers: { origin: 'http://localhost:8888' },
            },
          },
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
      assert.ok(debuggingPort, 'Chrome must start');
      const tabs = await (await fetch(`http://127.0.0.1:${debuggingPort}/json/list`)).json();
      ws = new WebSocket(tabs.find((tab) => tab.type === 'page').webSocketDebuggerUrl);
      await once(ws, 'open');
      let serial = 0;
      const pending = new Map();
      const held = [];
      const completed = new Set();
      let holdWhen = () => false;
      ws.addEventListener('message', (event) => {
        const message = JSON.parse(event.data);
        if (message.method === 'Fetch.requestPaused') {
          if (holdWhen(new URL(message.params.request.url))) held.push(message.params);
          else call('Fetch.continueRequest', { requestId: message.params.requestId });
        }
        if (message.method === 'Network.loadingFinished') completed.add(message.params.requestId);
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
        for (let i = 0; i < 400; i++) {
          if (await evaluate(expression)) return;
          await pause(50);
        }
        throw Error(
          `Timed out: ${expression}\n${await evaluate(
            '(document.body?.innerText || "")',
          )}\n${await evaluate(
            'JSON.stringify({url:location.href,readyState:document.readyState,html:document.documentElement.outerHTML.slice(0,4000)})',
          )}\n${errors.join('\n')}`,
        );
      };
      const click = async (text) => {
        const labels = JSON.stringify(text === '确定' ? ['确定', 'OK'] : [text]);
        await waitFor(
          `[...document.querySelectorAll('button')].some(el=>el.offsetParent!==null && !el.disabled && ${labels}.includes(el.textContent.trim()))`,
        );
        await evaluate(
          `(()=>{const button=[...document.querySelectorAll('button')].find(el=>el.offsetParent!==null && !el.disabled && ${labels}.includes(el.textContent.trim()));if(!button)throw Error('Missing '+${JSON.stringify(
            text,
          )});button.click()})()`,
        );
      };
      const input = async (selector, value) => {
        await waitFor(
          `document.querySelector(${JSON.stringify(
            selector,
          )})?.offsetParent!==null && !!document.querySelector(${JSON.stringify(selector)})`,
        );
        await evaluate(
          `(()=>{const el=document.querySelector(${JSON.stringify(
            selector,
          )});el.value=${JSON.stringify(
            value,
          )};el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));})()`,
        );
      };
      const rowClick = async (key, text) => {
        await waitFor(
          `[...document.querySelectorAll('tr')].some(el=>el.innerText.includes(${JSON.stringify(
            key,
          )}) && [...el.querySelectorAll('button')].some(button=>button.textContent.trim()===${JSON.stringify(
            text,
          )}))`,
        );
        return evaluate(
          `(()=>{const row=[...document.querySelectorAll('tr')].find(el=>el.innerText.includes(${JSON.stringify(
            key,
          )}) && [...el.querySelectorAll('button')].some(button=>button.textContent.trim()===${JSON.stringify(
            text,
          )}));const button=row&&[...row.querySelectorAll('button')].find(el=>el.textContent.trim()===${JSON.stringify(
            text,
          )});if(!button)throw Error('Missing row action');button.click()})()`,
        );
      };
      const waitHeld = async () => {
        for (let i = 0; i < 300 && held.length === 0; i++) await pause(50);
        assert.equal(
          held.length,
          1,
          'real Gateway response must reach the response-stage interceptor',
        );
      };
      const releaseHeld = async () => {
        const response = held.shift();
        holdWhen = () => false;
        await call('Fetch.continueRequest', { requestId: response.requestId });
        for (let i = 0; i < 300 && !completed.has(response.networkId); i++) await pause(50);
        assert.ok(completed.has(response.networkId));
        await evaluate(
          'new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve)))',
        );
      };
      const contains = (value) =>
        `(document.body?.innerText || '').includes(${JSON.stringify(value)})`;
      await call('Runtime.enable');
      if (spec.strategy || spec.runtime || spec.account) {
        await call('Network.enable');
        await call('Fetch.enable', {
          patterns: [{ urlPattern: '*/api/v1/research/*', requestStage: 'Response' }],
        });
      }
      await call('Page.navigate', {
        url: `http://localhost:${server.httpServer.address().port}/__portfolio_gateway_test.html`,
      });

      if (spec.accountAnalysis) {
        await waitFor(`document.querySelector('.account-tabs #tab-performance')`);
        await evaluate(`document.querySelector('.account-tabs #tab-performance').click()`);
        await click('选择收益区间');
        await waitFor(`(() => {
          const inputs=[...document.querySelectorAll('.el-dialog .el-date-editor input')];
          return inputs.length===2 && inputs.every(el=>el.value==='2026-12-17');
        })()`);
        await click('查询分析');
        await waitFor(`document.querySelector('[data-testid="account-contribution"]')`);
        await click('保存报告');
        await waitFor(
          `document.querySelector('[data-testid="account-contribution"]')?.innerText.includes('差额 0.00')`,
        );
        await waitFor('!!window.testRouter.currentRoute.value.query.accountAnalysis');
        const reportId = await evaluate(
          'window.testRouter.currentRoute.value.query.accountAnalysis',
        );
        assert.ok(reportId);
        await evaluate(`sessionStorage.setItem('h08-report',${JSON.stringify(reportId)})`);
        await call('Page.reload', { ignoreCache: true });
        await waitFor(
          `document.querySelector('[data-testid="account-analysis"]')?.textContent.includes(${JSON.stringify(
            reportId,
          )})`,
        );
        await evaluate(`window.testRouter.push('/account/summary')`);
        await waitFor(`!!document.querySelector('[data-testid="account-summary"] .el-select')`);
        await evaluate(
          `document.querySelector('[data-testid="account-summary"] .el-select').click()`,
        );
        for (const code of spec.accountCodes) {
          await waitFor(
            `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.innerText.includes(${JSON.stringify(
              code,
            )}))`,
          );
          await evaluate(
            `[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.innerText.includes(${JSON.stringify(
              code,
            )})).click()`,
          );
        }
        await evaluate(`document.body.click()`);
        await input('[data-testid="account-summary"] .el-date-editor input', '2026-12-17');
        await evaluate(
          `document.querySelector('[data-testid="account-summary"] .el-date-editor input').blur()`,
        );
        await click('汇总');
        await waitFor(contains('2026-12-17 · 完整汇总'));
        await waitFor(contains(spec.summaryTotal));
        await fs.writeFile(resultFile, reportId);
        assert.deepEqual(errors, []);
        return;
      }
      if (spec.performance) {
        await waitFor(`document.querySelector('#tab-performance')`);
        await evaluate(`document.querySelector('#tab-performance').click()`);
        const section = '[data-testid="portfolio-performance"]';
        const setDate = async (index, value) => {
          await evaluate(`(() => {
            const el=document.querySelectorAll('${section} .el-date-editor input')[${index}];
            el.value=${JSON.stringify(value)};
            el.dispatchEvent(new Event('input',{bubbles:true}));
            el.dispatchEvent(new Event('change',{bubbles:true}));
            el.blur();
          })()`);
        };
        await waitFor(`document.querySelectorAll('${section} .el-date-editor input').length===2`);
        await setDate(0, '2026-12-17');
        await setDate(1, spec.expectedDate);
        await evaluate(`document.querySelector('[data-testid="performance-query"]').click()`);
        await waitFor(`document.querySelector('[data-testid="performance-basis"]')`);
        await click('保存报告');
        await waitFor(
          `document.querySelector('[data-testid="performance-basis"]')?.innerText.includes('已保存报告') && document.querySelector('${section}')?.innerText.includes('PPERF')`,
        );
        const basis = await evaluate(
          `document.querySelector('[data-testid="performance-basis"]').innerText`,
        );
        assert.match(basis, /2026-12-17/);
        const reportId = (await evaluate(`document.querySelector('${section}').innerText`)).match(/PPERF[A-Za-z0-9_-]+/)[0];
        await waitFor(`document.querySelector('${section}')?.innerText.includes('1.81%')`);
        const text = await evaluate(`document.querySelector('${section}').innerText`);
        assert.match(text, /2.26%/);
        assert.match(text, /UNKNOWN/);
        assert.match(text, /NOT_CONFIGURED/);
        assert.match(text, /区间收益/);
        assert.match(text, /现金收益 0.00%/);
        assert.match(text, /差异 0.00%/);
        await evaluate(`(() => {
          const title=[...document.querySelectorAll('${section} .el-collapse-item__header')].find(x=>x.innerText.includes('每日净值'));
          title.click();
        })()`);
        await waitFor(
          `document.querySelector('${section}')?.innerText.includes(${JSON.stringify(
            spec.expectedSnapshotId,
          )})`,
        );
        await setDate(0, '2000-01-01');
        assert.equal(
          await evaluate(
            `document.querySelector('[data-testid="performance-basis"]').innerText.includes('2026-12-17')`,
          ),
          true,
        );
        await evaluate(`document.querySelector('[data-testid="performance-query"]').click()`);
        await waitFor(
          `document.querySelector('${section}')?.innerText.includes('保留上次成功结果')`,
        );
        assert.equal(
          await evaluate(
            `document.querySelector('[data-testid="performance-basis"]').innerText.includes('已保存报告') && document.querySelector('${section}').innerText.includes('${reportId}')`,
          ),
          true,
        );
        await evaluate('window.__p06ReloadMarker=true');
        await call('Page.reload');
        await waitFor(`!window.__p06ReloadMarker && document.querySelector('#tab-performance')`);
        await evaluate(`document.querySelector('#tab-performance').click()`);
        await waitFor(`document.querySelector('${section}')?.innerText.includes('查看结果')`);
        await evaluate(`(() => {
          const button=[...document.querySelectorAll('${section} button')].find(x=>x.innerText.includes('查看结果'));
          button.click();
        })()`);
        await waitFor(
          `document.querySelector('[data-testid="performance-basis"]')?.innerText.includes('已保存报告') && document.querySelector('${section}')?.innerText.includes('${reportId}')`,
        );
        assert.equal(
          await evaluate(`document.querySelector('${section}').innerText.includes('1.81%')`),
          true,
        );
        await fs.writeFile(resultFile, spec.expectedSnapshotId);
        assert.deepEqual(errors, []);
        return;
      }

      if (spec.structure) {
        const section = '[data-testid="portfolio-structure"]';
        const setDate = async (index, value) => {
          await evaluate(`(() => {
            const el=document.querySelectorAll('${section} .el-date-editor input')[${index}];
            el.value=${JSON.stringify(value)};
            el.dispatchEvent(new Event('input',{bubbles:true}));
            el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',bubbles:true}));
            el.blur();
          })()`);
        };
        const query = async () => {
          await evaluate(`document.querySelector('[data-testid="structure-query"]').click()`);
          await waitFor(`!document.querySelector('${section} .el-loading-mask')`);
        };
        const verify = async () => {
          await waitFor(`document.querySelectorAll('${section} .el-date-editor input').length===3`);
          await setDate(0, spec.expectedDate);
          await setDate(1, '2026-12-17');
          await setDate(2, spec.expectedDate);
          await query();
          await waitFor(
            `document.querySelector('[data-testid="structure-basis"]')?.innerText.includes(${JSON.stringify(
              spec.expectedSnapshotId,
            )})`,
          );
          await waitFor(`document.querySelector('${section}')?.innerText.includes('70.53%')`);
          await evaluate(`document.querySelector('${section} details.basis summary').click()`);
          await evaluate(
            `[...document.querySelectorAll('${section} .el-tabs__item')].find(el=>el.innerText.includes('标的收益相关性')).click()`,
          );
          await waitFor(`document.querySelector('${section}')?.innerText.includes('1.0000')`);
          const text = await evaluate(`document.querySelector('${section}').innerText`);
          assert.match(text, /数量包含零权重成员/);
          assert.match(text, /现金单列/);
          assert.match(text, /UNKNOWN/);
          assert.match(text, /共同有效日期/);
          assert.match(text, /2026-12-17/);
          assert.match(text, /2026-12-18/);

          const cells = await evaluate(`(() => {
            const row=[...document.querySelectorAll('${section} .el-table__row')].find(el =>
              el.innerText.includes('600000.SH') && el.innerText.includes('000001.SZ') &&
              el.innerText.includes('1.0000'));
            return row ? [...row.querySelectorAll('td .cell')].map(el=>el.innerText.trim()) : [];
          })()`);
          assert.equal(cells[2], '2', 'actual correlation row displays two common samples');
        };
        await verify();
        await setDate(0, '2026-12-16');
        await setDate(1, '2026-12-16');
        await setDate(2, '2026-12-16');
        assert.equal(
          await evaluate(
            `document.querySelector('[data-testid="structure-basis"]').innerText.includes('2026-12-18')`,
          ),
          true,
        );
        await query();
        await waitFor(
          `document.querySelector('${section}')?.innerText.includes('保留上次成功结果')`,
        );
        assert.match(
          await evaluate(`document.querySelector('${section}').innerText`),
          /指定日期没有已生效的P原配置/,
        );
        assert.equal(
          await evaluate(
            `document.querySelector('[data-testid="structure-basis"]').innerText.includes(${JSON.stringify(
              spec.expectedSnapshotId,
            )})`,
          ),
          true,
        );
        await evaluate('window.__p05ReloadMarker=true');
        await call('Page.reload');
        await waitFor(`!window.__p05ReloadMarker && !!document.querySelector('${section}')`);
        await verify();
        await fs.writeFile(resultFile, spec.expectedSnapshotId);
        assert.deepEqual(errors, []);
        return;
      }

      if (spec.account) {
        const derived = 'ACCOUNT:' + spec.accountId;
        const section = '[data-testid="account-portfolio"]';
        const showSnapshots = async () => {
          await evaluate(`document.querySelector('.account-tabs #tab-snapshots').click()`);
          await rowClick(spec.date, '查看详情');
        };
        const checkSnapshot = async () => {
          await waitFor(
            `document.querySelector('[data-testid="account-portfolio-original"]')?.textContent.includes(${JSON.stringify(
              spec.snapshotId,
            )})`,
          );
          await evaluate(
            `[...document.querySelectorAll('.el-drawer__close-btn')].find(el=>el.offsetParent!==null).click()`,
          );
          await pause(350);
        };
        const showAccountDetails = async () => {
          await waitFor(`document.querySelector('.account-details')`);
          await evaluate(`document.querySelector('.account-details').open=true`);
        };
        const signal = async (phase) => {
          await fs.writeFile(`${resultFile}.${phase}`, phase);
          for (let i = 0; i < 400; i++) {
            try {
              await fs.access(`${resultFile}.${phase}-ready`);
              return;
            } catch {
              await pause(50);
            }
          }
          throw Error('Java fixture phase timed out: ' + phase);
        };
        const select = async (label, option) => {
          const point = await evaluate(
            `(() => { const item=[...document.querySelectorAll('.el-form-item')].find(el=>el.querySelector('.el-form-item__label')?.textContent.trim()===${JSON.stringify(
              label,
            )}); if(!item)throw Error('Missing filter'); const el=item.querySelector('.el-input__wrapper'); el.scrollIntoView({block:'center'}); const r=el.getBoundingClientRect(); return {x:r.x+r.width/2,y:r.y+r.height/2}; })()`,
          );
          await call('Input.dispatchMouseEvent', { type: 'mouseMoved', ...point });
          await call('Input.dispatchMouseEvent', {
            type: 'mousePressed',
            ...point,
            button: 'left',
            clickCount: 1,
          });
          await call('Input.dispatchMouseEvent', {
            type: 'mouseReleased',
            ...point,
            button: 'left',
            clickCount: 1,
          });
          await waitFor(
            `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.offsetParent!==null&&el.textContent.trim()===${JSON.stringify(
              option,
            )})`,
          );
          await evaluate(
            `(() => { [...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null&&el.textContent.trim()===${JSON.stringify(
              option,
            )}).click(); })()`,
          );
        };
        await waitFor(
          `document.querySelector('${section}') && document.querySelector('${section}').textContent.includes(${JSON.stringify(
            spec.accountId,
          )}) && ${contains('500.00')}`,
        );
        await waitFor(contains('50.00%'));
        assert.equal(
          await evaluate(`!!document.querySelector('.valuations,.draft-editor,.runtime-card')`),
          false,
        );
        await showSnapshots();
        await checkSnapshot();
        await click('查看账户');
        await waitFor(
          `document.querySelector('.account-page .detail h3')?.textContent.trim()==='P01-ACCOUNT-BROWSER' && document.querySelector('.account-page .detail')?.innerText.includes('500.00')`,
        );
        assert.equal(
          await evaluate('window.testRouter.currentRoute.value.query.account'),
          spec.accountId,
        );
        await evaluate(`window.testRouter.push('/portfolio/${derived}')`);
        await waitFor(`document.querySelector('${section}') && ${contains('500.00')}`);
        await call('Page.reload');
        await waitFor(`document.querySelector('${section}') && ${contains('500.00')}`);
        await showSnapshots();
        await checkSnapshot();

        // Hold the completed original H response, then move to another P account identity.
        holdWhen = (url) => url.pathname.endsWith('/snapshots/' + spec.snapshotId);
        await showSnapshots();
        await waitHeld();
        await evaluate(`window.testRouter.push('/portfolio/ACCOUNT:${spec.otherAccountId}')`);
        await waitFor(
          `document.querySelector('${section}')?.textContent.includes(${JSON.stringify(
            spec.otherAccountId,
          )})`,
        );
        await releaseHeld();
        assert.equal(
          await evaluate(
            `document.querySelector('[data-testid="account-portfolio-original"]')!==null`,
          ),
          false,
        );
        await evaluate(`window.testRouter.push('/portfolio/${derived}')`);
        await waitFor(
          `document.querySelector('${section}')?.textContent.includes(${JSON.stringify(
            spec.accountId,
          )})`,
        );
        await signal('rebind');
        await click('刷新记录');
        await showAccountDetails();
        await waitFor(contains('策略管理'));
        await waitFor(contains('1.0.0'));
        await waitFor(
          `document.querySelector('.heading h2')?.textContent.trim()==='P01-ACCOUNT-UPDATED'`,
        );
        assert.equal(await evaluate(`window.testRouter.currentRoute.value.params.id`), derived);

        // Current market input is unavailable; original H snapshots still load by their own ID.
        await signal('offline');
        await click('刷新记录');
        await showSnapshots();
        await checkSnapshot();
        await waitFor(contains('500.00'));
        await evaluate(`window.testRouter.push('/portfolio')`);
        await waitFor(
          `document.querySelector('.portfolio-page table') && !document.querySelector('.el-loading-mask')`,
        );
        await select('来源', '账户');
        await click('查询');
        await waitFor(
          `document.querySelectorAll('.el-table__body-wrapper tbody tr').length===20 && !document.querySelector('.el-loading-mask')`,
        );
        assert.equal(
          await evaluate(
            `document.querySelector('.el-table__body-wrapper').innerText.includes('独立')`,
          ),
          false,
        );
        // A late ACCOUNT list response cannot replace the newer independent-source page.
        holdWhen = (url) =>
          url.pathname.endsWith('/portfolios') && url.searchParams.get('source') === 'ACCOUNT';
        await click('查询');
        await waitHeld();
        await select('来源', '独立');
        await click('查询');
        await waitFor(
          `document.querySelectorAll('.el-table__body-wrapper tbody tr').length===1 && ${contains(
            'P01-INDEPENDENT-BROWSER',
          )} && !document.querySelector('.el-loading-mask')`,
        );
        await releaseHeld();
        assert.equal(
          await evaluate(`document.querySelectorAll('.el-table__body-wrapper tbody tr').length`),
          1,
        );
        assert.equal(
          await evaluate(
            `document.querySelector('.el-table__body-wrapper').innerText.includes('账户')`,
          ),
          false,
        );
        await select('来源', '账户');
        await click('查询');
        await waitFor(
          `document.querySelectorAll('.el-table__body-wrapper tbody tr').length===20 && !document.querySelector('.el-loading-mask')`,
        );
        await evaluate(`document.querySelector('.btn-next').click()`);
        await waitFor(
          `document.querySelectorAll('.el-table__body-wrapper tbody tr').length===3 && !document.querySelector('.el-loading-mask')`,
        );
        await select('类型', '策略');
        await select('状态', '账户启用');
        await click('查询');
        await waitFor(
          `document.querySelectorAll('.el-table__body-wrapper tbody tr').length===1 && ${contains(
            'P01-ACCOUNT-BROWSER',
          )} && !document.querySelector('.el-loading-mask')`,
        );
        await rowClick('P01-ACCOUNT-BROWSER', '详情');
        await waitFor(
          `document.querySelector('${section}') && document.querySelector('${section}').textContent.includes(${JSON.stringify(
            spec.accountId,
          )})`,
        );
        await showSnapshots();
        await checkSnapshot();
        await fs.writeFile(
          resultFile,
          JSON.stringify({ id: derived, snapshotId: spec.snapshotId }),
        );
        assert.deepEqual(errors, []);
        return;
      }

      if (spec.runtime) {
        const signal = async (phase) => {
          await fs.writeFile(`${resultFile}.${phase}`, phase);
          for (let i = 0; i < 400; i++) {
            try {
              await fs.access(`${resultFile}.${phase}-ready`);
              return;
            } catch {
              await pause(50);
            }
          }
          throw Error('Java fixture clock/source phase timed out: ' + phase);
        };
        const waitAdoptions = async (total) => {
          await waitFor(
            `fetch('/api/v1/research/portfolios/${portfolioId}/strategy-runtime/adoptions').then(r=>r.json()).then(r=>r.data.total>=${total})`,
          );
          await click('刷新运行与采用');
          await waitFor(
            `document.querySelectorAll('.runtime-card tbody tr').length >= ${total} && !document.querySelector('.runtime-card .el-loading-mask')`,
          );
        };
        await waitFor(contains('尚无运行实例'));
        await click('建立固定运行安排');
        await waitFor(contains('原实例：'));
        await click('恢复策略调仓');
        await waitFor(contains('运行中'));
        await click('受理决策事件');
        await waitFor(contains('事件已受理'));
        await waitAdoptions(1);
        const firstInstance = await evaluate(
          `document.querySelector('.runtime-card').innerText.match(/原实例：([^；]+)/)[1].trim()`,
        );
        await waitFor(contains('PENDING'));
        await signal('close');
        await waitFor(`document.querySelector('.valuations .el-date-editor input')`);
        await input('.valuations .el-date-editor input', '2026-12-23');
        await evaluate(
          `(()=>{const el=document.querySelector('.valuations .el-date-editor input');el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',bubbles:true}));el.blur()})()`,
        );
        await pause(300);
        await click('计算至所选日期');
        await waitFor(contains('1.0050'));
        await signal('next');
        await click('受理决策事件');
        await waitAdoptions(2);
        await rowClick('ADOPTED', '组合状态');
        await waitFor(
          `document.querySelector('.original')?.textContent.includes('0.502487562189054726')`,
        );
        await waitFor(`document.querySelector('.original')?.textContent.includes('holdingDays')`);
        await evaluate(
          `[...document.querySelectorAll('.el-dialog__headerbtn')].find(el=>el.offsetParent!==null).click()`,
        );
        await call('Page.reload');
        await waitFor(contains(firstInstance));
        await waitFor(contains('1.0050'));
        await waitFor(contains('ADOPTED'));
        // Hold the genuine original response, switch P, then release the old bytes.
        holdWhen = (url) =>
          url.pathname.endsWith('/portfolios/' + portfolioId + '/strategies/runtime');
        await click('刷新运行与采用');
        await waitHeld();
        await evaluate(`window.testRouter.push('/portfolio/${spec.otherId}')`);
        await waitFor(contains('P03-BROWSER-OTHER'));
        await waitFor(contains('尚无运行实例'));
        await releaseHeld();
        assert.equal(
          await evaluate(
            `document.querySelector('.runtime-card').innerText.includes(${JSON.stringify(
              firstInstance,
            )})`,
          ),
          false,
        );
        await evaluate(`window.testRouter.push('/portfolio/${portfolioId}')`);
        await waitFor(contains(firstInstance));
        await signal('offline');
        await click('刷新运行与采用');
        await waitFor(contains('ADOPTED'));
        await rowClick('ADOPTED', '组合状态');
        await waitFor(
          `document.querySelector('.original')?.textContent.includes('0.502487562189054726')`,
        );
        await evaluate(
          `[...document.querySelectorAll('.el-dialog__headerbtn')].find(el=>el.offsetParent!==null).click()`,
        );
        await rowClick('ADOPTED', '策略执行反馈');
        await waitFor(`document.querySelector('.original')?.textContent.includes('AVAILABLE')`);
        await fs.writeFile(
          resultFile,
          JSON.stringify({ id: portfolioId, instanceId: firstInstance }),
        );
        assert.deepEqual(errors, []);
        return;
      }

      if (spec.strategy) {
        await waitFor(contains('P01-BROWSER'));
        await click('新建组合');
        await evaluate(
          `(()=>{const radio=[...document.querySelectorAll('.el-dialog .el-radio')].find(el=>el.innerText.includes('策略组合'));radio.click()})()`,
        );
        await waitFor(`document.querySelector('.strategy-picker .el-select')`);
        const choose = async (index, label) => {
          const control = `document.querySelectorAll('.strategy-picker .el-select')[${index}]`;
          await waitFor(`!(${control}).querySelector('input').disabled`);
          const point = await evaluate(
            `(()=>{const el=(${control}).querySelector('.el-input__wrapper');el.scrollIntoView({block:'center'});const r=el.getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2}})()`,
          );
          await call('Input.dispatchMouseEvent', {
            type: 'mousePressed',
            ...point,
            button: 'left',
            clickCount: 1,
          });
          await call('Input.dispatchMouseEvent', {
            type: 'mouseReleased',
            ...point,
            button: 'left',
            clickCount: 1,
          });
          await waitFor(
            `[...document.querySelectorAll('.el-select-dropdown__item')].some(el=>el.offsetParent!==null && el.innerText.includes(${JSON.stringify(
              label,
            )}))`,
          );
          await evaluate(
            `(()=>{const el=[...document.querySelectorAll('.el-select-dropdown__item')].find(el=>el.offsetParent!==null && el.innerText.includes(${JSON.stringify(
              label,
            )}));el.click()})()`,
          );
        };
        // Hold genuine Gateway bytes, switch identity, then let the old detail finish.
        holdWhen = (url) => url.pathname.endsWith(`/${spec.strategyId}/versions/1.0.0`);
        await choose(0, spec.strategyCode);
        await choose(1, '1.0.0');
        await waitHeld();
        await choose(0, 'p01-browser-other');
        await choose(1, '1.0.0');
        await waitFor(
          `document.querySelector('.strategy-picker pre')?.textContent.includes('p01-browser-other')`,
        );
        await releaseHeld();
        assert.equal(
          await evaluate(
            `JSON.parse(document.querySelector('.strategy-picker pre').textContent).identity.code`,
          ),
          'p01-browser-other',
        );
        holdWhen = (url) => url.pathname.endsWith(`/${spec.strategyId}/versions`);
        await choose(0, spec.strategyCode);
        await waitHeld();
        await choose(0, 'p01-browser-other');
        await choose(1, '1.0.0');
        await releaseHeld();
        assert.equal(
          await evaluate(`document.querySelectorAll('.strategy-picker .el-select input')[1].value`),
          '1.0.0',
        );

        await choose(0, spec.strategyCode);
        await choose(1, '1.0.0');
        await waitFor(contains('固定策略配置（只读）'));
        await input('.el-dialog input[maxlength="64"]', 'P01-BROWSER');
        await input('.el-dialog input[maxlength="100"]', '浏览器策略组合');
        await click('保存');
        await waitFor(contains('组合编码已存在'));
        assert.equal(
          await evaluate(`document.querySelector('.el-dialog input[maxlength="100"]').value`),
          '浏览器策略组合',
        );
        await input('.el-dialog input[maxlength="64"]', 'P01-UI-G1');
        await click('保存');
        await waitFor(
          `![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null) && ${contains(
            'P01-UI-G1',
          )}`,
        );
        await rowClick('P01-UI-G1', '编辑');
        await input('.el-dialog input[maxlength="100"]', '浏览器策略已编辑');
        await click('保存');
        await waitFor(
          `![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null) && ${contains(
            '浏览器策略已编辑',
          )}`,
        );
        await rowClick('P01-UI-G1', '详情');
        await waitFor(contains(spec.versionId));
        await waitFor(contains('尚无运行实例'));
        await waitFor(contains('净值尚未生成'));
        const id = await evaluate(`window.testRouter.currentRoute.value.params.id`);
        holdWhen = (url) => url.pathname.endsWith('/portfolios/' + spec.initialPortfolioId);
        await evaluate(`window.testRouter.push('/portfolio/${spec.initialPortfolioId}')`);
        await waitHeld();
        await evaluate(`window.testRouter.push('/portfolio/${id}')`);
        await waitFor(`document.querySelector('.heading h2')?.textContent==='浏览器策略已编辑'`);
        await releaseHeld();
        assert.equal(
          await evaluate(`document.querySelector('.heading h2').textContent`),
          '浏览器策略已编辑',
        );
        await evaluate(`sessionStorage.setItem('p01-strategy-id',${JSON.stringify(id)})`);
        await call('Page.reload');
        await waitFor(contains(spec.versionId));
        await waitFor(contains('尚无运行实例'));
        await evaluate(`window.testRouter.push('/portfolio')`);
        await waitFor(contains('P01-UI-G1'));
        holdWhen = (url) =>
          url.pathname.endsWith('/portfolios') && url.searchParams.get('keyword') === 'P01-BROWSER';
        await input('.el-form--inline input', 'P01-BROWSER');
        await click('查询');
        await waitHeld();
        await input('.el-form--inline input', 'P01-UI-G1');
        await click('查询');
        await waitFor(
          `[...document.querySelectorAll('tr')].some(el=>el.innerText.includes('P01-UI-G1'))`,
        );
        await releaseHeld();
        assert.equal(
          await evaluate(
            `[...document.querySelectorAll('tr')].some(el=>el.innerText.includes('P01-BROWSER'))`,
          ),
          false,
        );
        await input('.el-form--inline input', '');
        await click('查询');
        await waitFor(contains('P01-BROWSER'));
        await rowClick('P01-UI-G1', '归档');
        await waitFor(`document.querySelector('.el-message-box')`);
        await pause(350);
        await click('确定');
        await waitFor(
          `[...document.querySelectorAll('tr')].some(el=>el.innerText.includes('P01-UI-G1') && el.innerText.includes('已归档'))`,
        );
        await rowClick('P01-BROWSER', '删除');
        await waitFor(`document.querySelector('.el-message-box')`);
        await pause(350);
        await click('确定');
        await waitFor(`!${contains('P01-BROWSER')}`);
        await fs.writeFile(resultFile, JSON.stringify({ id, versionId: spec.versionId }));
        assert.deepEqual(errors, []);
        return;
      }

      if (spec.crud) {
        await waitFor(contains('INT-BROWSER-GATEWAY'));
        await click('新建组合');
        await input('.el-dialog input[maxlength="64"]', 'INT-UI-CRUD');
        await input('.el-dialog input[maxlength="100"]', '浏览器主档');
        await click('保存');
        await waitFor(
          `![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null) && ${contains(
            'INT-UI-CRUD',
          )}`,
        );
        await rowClick('INT-UI-CRUD', '编辑');
        await input('.el-dialog input[maxlength="100"]', '浏览器已编辑');
        await click('保存');
        await waitFor(
          `![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null) && ${contains(
            '浏览器已编辑',
          )}`,
        );
        await rowClick('INT-UI-CRUD', '复制');
        await input('.el-dialog input[maxlength="64"]', 'INT-UI-COPY');
        await input('.el-dialog input[maxlength="100"]', '浏览器副本');
        await click('保存');
        await waitFor(
          `![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null) && ${contains(
            'INT-UI-COPY',
          )}`,
        );
        await rowClick('INT-UI-CRUD', '删除');
        await waitFor(`document.querySelector('.el-message-box')`);
        await click('确定');
        await waitFor(`!${contains('INT-UI-CRUD')}`);
        await rowClick('INT-UI-COPY', '归档');
        await waitFor(`document.querySelector('.el-message-box')`);
        await pause(350);
        await click('确定');
        await waitFor(
          `[...document.querySelectorAll('tr')].some(el=>el.innerText.includes('INT-UI-COPY') && el.innerText.includes('已归档'))`,
        );
        await evaluate(`sessionStorage.setItem('portfolio-crud-complete','1')`);
        await evaluate(`window.testRouter.push('/portfolio/${portfolioId}')`);
      }
      await waitFor(`document.querySelector('#tab-valuations')`);
      await evaluate(`document.querySelector('#tab-valuations').click()`);
      await waitFor(
        `document.querySelector('.valuations') && !document.querySelector('.valuations .el-loading-mask')`,
      );
      if (spec.revisionDate) {
        await rowClick(spec.revisionDate, '修正当日估值');
        await waitFor(`document.querySelector('.el-message-box input')`);
        await pause(350);
        await input('.el-message-box input', '隔离来源现金分红更正');
        await click('确定');
      }
      await waitFor(contains(Number(spec.expectedNav).toFixed(4)));
      await click('配置历史');
      await waitFor(`document.querySelector('.el-drawer')?.getBoundingClientRect().width>0`);
      for (const text of spec.expectedText || []) await waitFor(contains(text));
      await waitFor(contains(`当前权重与现金漂移来自 ${spec.expectedDate} 的估值记录`));
      await evaluate(`document.querySelector('.el-drawer__close-btn').click()`);
      await pause(350);
      // 整页重载后必须仍能读到原事实；每个场景再对照SQL，而非只检查计算响应。
      await call('Page.reload');
      await waitFor(`document.querySelector('#tab-valuations')`);
      await evaluate(`document.querySelector('#tab-valuations').click()`);
      await waitFor(contains(Number(spec.expectedNav).toFixed(4)));
      await click('配置历史');
      await waitFor(contains(`当前权重与现金漂移来自 ${spec.expectedDate} 的估值记录`));
      await evaluate(`document.querySelector('.el-drawer__close-btn').click()`);
      await pause(350);
      await evaluate(
        `(()=>{const row=[...document.querySelectorAll('.valuations tr')].find(el=>el.innerText.includes(${JSON.stringify(
          spec.expectedDate,
        )})&&el.innerText.includes('有效记录'));if(!row)throw Error('Missing valid snapshot');[...row.querySelectorAll('button')].find(el=>el.textContent.trim()==='查看计算依据').click()})()`,
      );
      await waitFor(`document.querySelector('.el-dialog__body')?.innerText.includes('估值记录')`);
      const snapshotId = await evaluate(
        `(()=>{const text=document.querySelector('.el-dialog__body').innerText;return text.match(/估值记录\\s+([^\\s·]+)/)?.[1]||null})()`,
      );
      assert.ok(snapshotId, 'the original snapshot id must be shown by the page');
      await fs.writeFile(resultFile, snapshotId);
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
