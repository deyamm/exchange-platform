/** Real Vue/Element Plus DOM smoke test with in-memory API fixtures. Requires local Chrome and Node 22. */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test(
    'alert rules: create, manage/remove targets, and bind existing stock/index rules in actual Element Plus dialogs',
    { timeout: 90000 },
    async () => {
        const { createServer } = require('vite');
        const vue = require('@vitejs/plugin-vue');
        const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'alert-rule-browser-'));
        const frontend = path.resolve(__dirname, '..');
        const mock = path.join(directory, 'mock.ts');
        const entry = path.join(directory, 'entry.js');
        const empty = path.join(directory, 'Empty.vue'),
            header = path.join(directory, 'Header.vue');
        await fs.writeFile(empty, '<template><span /></template>');
        await fs.writeFile(
            header,
            `<template><button class="detail-alert-entry" @click="$emit('create-alert')">详情添加提醒</button></template>`
        );
        await fs.writeFile(
            mock,
            `
        const rules = Array.from({length: 42}, (_, i) => ({ruleCode: 'R'+i, ruleName: '规则'+i, ruleType:'METRIC', metricCode:'M', metricName:'数值指标', metricCategory:'MARKET', targetType:i%2?'INDEX':'STOCK', condition:{id:'condition',left:{id:'value',metricCode:'M',aggregation:{method:'NONE'}},operator:'GT',right:{kind:'CONSTANT',value:'10'}}, unit:'%', status:'ENABLED', metricAvailable:true}));
        const targets = new Map(); let id=0;
        window.fixture={rules, targets, saves:[], queries:[], detailCalls:0, failRemove:false};
        const enriched = r => ({...r,targetCount:(targets.get(r.ruleCode)||[]).length});
        export async function queryAlertRulePage(q) {
            window.fixture.queries.push({...q});
            const all=rules.filter(r=>(!q.targetType||q.targetType===r.targetType)&&(!q.metricCategory||q.metricCategory===r.metricCategory)&&(!q.keyword||r.ruleName.includes(q.keyword)||r.ruleCode.includes(q.keyword)));
            return {total:all.length,records:all.slice((q.pageNo-1)*q.pageSize,q.pageNo*q.pageSize).map(r=>({...enriched(r),boundToTarget:(targets.get(r.ruleCode)||[]).some(t=>t.targetType===q.targetType&&t.targetCode===q.bindingTargetCode)}))};
        }
        export async function getAlertRule(code){return enriched(rules.find(r=>r.ruleCode===code));}
        export async function saveOrUpdateAlertRule(r){window.fixture.saves.push(r); rules.unshift({...r,targetType:'STOCK',metricCategory:'MARKET',metricName:'数值指标',metricAvailable:true});return r;}
        export async function refreshRuleTags(){return {accepted:true};}
        export async function deleteAlertRule(code){rules.splice(rules.findIndex(r=>r.ruleCode===code),1);}
        export async function updateAlertRuleStatus(code,status){rules.find(r=>r.ruleCode===code).status=status;}
        export async function queryAlertRuleTargets(code,pageNo=1,pageSize=20){const all=targets.get(code)||[];return {total:all.length,records:all.slice((pageNo-1)*pageSize,pageNo*pageSize)};}
        export async function addAlertRuleTarget(code,target){const list=targets.get(code)||[]; const existing=list.find(t=>t.targetCode===target.targetCode&&t.targetType===target.targetType);if(existing)return existing;const item={...target,id:++id,targetName:'已发布标的',targetCount:list.length+1};list.push(item);targets.set(code,list);return item;}
        export async function removeAlertRuleTarget(code,type,targetCode){if(window.fixture.failRemove)throw Error('expected failure');const list=(targets.get(code)||[]).filter(t=>t.targetType!==type||t.targetCode!==targetCode);targets.set(code,list);return list.length;}
        export async function searchMarketTargets(keyword,type){window.fixture.search={keyword,type};return [{targetType:type,targetCode:keyword,targetName:'已发布标的'}];}
        export async function getMetricTemporalCapabilities(){return {units:['TRADE_DAY'],bases:['CALENDAR','TRADE_BAR'],methods:['NONE','AVG','CGR'],defaultUnit:'TRADE_DAY',defaultBasis:'CALENDAR'};}
        export async function querySelectableMetrics(q){return {total:1,records:[{metricCode:'M',metricName:'数值指标',metricCategory:'MARKET',targetType:q.targetType || 'STOCK',valueType:'DECIMAL',unit:'%'}]};}
        export async function queryTargetDetailShell(q){window.fixture.detailCalls++;return {targetProfile:{fullSymbol:q.fullSymbol,name:'测试股票',targetType:'STOCK'},meta:{}};}
        export async function queryTargetOverviewDetail(){return {overview:{}};}
        export async function queryIndexDetail(code){window.fixture.detailCalls++;return {profile:{fullSymbol:code,name:'测试指数'},meta:{}};}
        export async function saveOrUpdateWatchTarget(){}
        const tags=[],manual=new Map();window.fixture.tags=tags;window.fixture.manual=manual;
        export async function queryTags(){return {records:tags.map(t=>({...t})),total:tags.length};}
        export async function getTag(code){return tags.find(t=>t.tagCode===code);}
        export async function saveTag(t){const i=tags.findIndex(v=>v.tagCode===t.tagCode);if(i<0)tags.push(t);else tags[i]=t;return t;}
        export async function setTagStatus(code,status){const tag=tags.find(t=>t.tagCode===code);tag.status=status;return tag;}
        export async function deleteTag(code){tags.splice(tags.findIndex(t=>t.tagCode===code),1);}
        export async function saveManualTags(code,data){manual.set(code,data);return {processed:data.targets.length};}
        export async function removeManualTag(code){manual.delete(code);}
        export async function queryTagTargets(code){const d=manual.get(code);const records=(d?.targets||[]).map(t=>({...t,targetName:'已发布标的',state:'ACTIVE',activeSourceCount:1,pendingSourceCount:0}));return {records,total:records.length};}
        export async function queryTagSources(code){const d=manual.get(code);const records=d?[{id:1,sourceType:'MANUAL',state:'ACTIVE',featureDescription:d.featureDescription,judgementBasis:d.judgementBasis}]:[];return {records,total:records.length};}
        export async function getTagEvidence(){return {};}
        export async function queryTagRules(){return {records:[],total:0};}
        export async function queryTargetTags(){return {records:[],total:0};}
    `
        );
        await fs.writeFile(
            entry,
            `
        import {createApp} from 'vue';import {createRouter,createMemoryHistory} from 'vue-router';import ElementPlus from 'element-plus';import 'element-plus/dist/index.css';
        import Page from '${frontend}/src/views/appconfig/alertrule/AlertRulePage.vue';
        import Stock from '${frontend}/src/views/appdisplay/targetdetail/TargetDetailPage.vue';
        import Index from '${frontend}/src/views/appdisplay/indexdetail/IndexDetailPage.vue';
        const router=createRouter({history:createMemoryHistory(),routes:[{path:'/',component:{template:'<span />'}},{path:'/stock/:targetCode',component:Stock},{path:'/index/:fullSymbol',component:Index}]});
        window.testRouter=router;
        createApp({components:{Page},setup(){return {show(t){return router.push(t==='STOCK'?'/stock/A':'/index/A')}}},
        template:${JSON.stringify(
            '<button id="stock-entry" @click="show(\'STOCK\')">股票入口</button><button id="index-entry" @click="show(\'INDEX\')">指数入口</button><Page/><router-view/>'
        )}}).use(router).use(ElementPlus).mount('#app');
    `
        );
        let server, chrome, ws;
        const errors = [];
        try {
            server = await createServer({
                configFile: false,
                root: frontend,
                logLevel: 'error',
                plugins: [
                    {
                        name: 'alert-detail-panels',
                        enforce: 'pre',
                        resolveId(source, importer) {
                            if (
                                source.startsWith('./components/') &&
                                /\/(TargetDetailPage|IndexDetailPage)\.vue$/.test(importer || '')
                            )
                                return source.includes('HeaderCard') ? header : empty;
                        },
                    },
                    vue(),
                    {
                        name: 'alert-test-entry',
                        configureServer(server) {
                            server.middlewares.use((req, res, next) => {
                                if (req.url !== '/__alert_test.html') return next();
                                res.setHeader('Content-Type', 'text/html');
                                res.end(
                                    `<html><head></head><body><div id="app"></div><script type="module" src="/@fs${entry}"></script></body></html>`
                                );
                            });
                        },
                    },
                ],
                optimizeDeps: { entries: [entry] },
                resolve: {
                    alias: [
                        { find: '/@/api/alertrule/alertRuleApi', replacement: mock },
                        { find: '/@/api/tag/tagApi', replacement: mock },
                        { find: '/@/api/commonSelectorApi', replacement: mock },
                        { find: '/@/api/metricValueApi', replacement: mock },
                        {
                            find: /^\/@\/api\/(targetdetail\/targetDetailApi|indexdetail\/indexDetailApi|watchtarget\/watchTargetApi)$/,
                            replacement: mock,
                        },
                        {
                            find: /^\/@\/components\/common\/(RecentAlertMessages|AddTargetFormDialog)\.vue$/,
                            replacement: empty,
                        },
                        { find: '/@', replacement: path.join(frontend, 'src') },
                        {
                            find: 'vue-router',
                            replacement: path.join(frontend, 'node_modules/vue-router/dist/vue-router.mjs'),
                        },
                        { find: 'vue', replacement: path.join(frontend, 'node_modules/vue/dist/vue.esm-bundler.js') },
                        { find: 'element-plus', replacement: path.join(frontend, 'node_modules/element-plus') },
                    ],
                },
                server: { host: '127.0.0.1', port: 0, fs: { allow: [frontend, directory] } },
            });
            server.middlewares.use('/__alert_test', (_req, res) => {
                res.setHeader('Content-Type', 'text/html');
                res.end(
                    `<html><head></head><body><div id="app"></div><script type="module" src="/@fs${entry}"></script></body></html>`
                );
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
                { stdio: 'ignore' }
            );
            let port;
            for (let attempt = 0; attempt < 100; attempt++) {
                try {
                    port = (await fs.readFile(`${directory}/profile/DevToolsActivePort`, 'utf8')).split('\n')[0];
                    break;
                } catch {
                    await pause(100);
                }
            }
            assert.ok(port, 'Chrome DevTools must start');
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
                        message.params.exceptionDetails.exception?.description || message.params.exceptionDetails.text
                    );
            });
            const call = (method, params = {}) =>
                new Promise((resolve, reject) => {
                    const id = ++serial;
                    pending.set(id, { resolve, reject });
                    ws.send(JSON.stringify({ id, method, params }));
                });
            const evaluate = async (expression) => {
                const result = await call('Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true });
                if (result.exceptionDetails)
                    throw Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
                return result.result.value;
            };
            const waitFor = async (expression) => {
                for (let i = 0; i < 120; i++) {
                    if (await evaluate(expression)) return;
                    await pause(50);
                }
                throw Error(
                    `Timed out: ${expression}\n${await evaluate('document.body.innerText')}\n${errors.join('\n')}`
                );
            };
            const click = async (text, within = 'document') => {
                await evaluate(
                    `(() => {const items=[...${within}.querySelectorAll('button')].filter(el=>el.offsetParent!==null);const button=items.find(el=>el.textContent.trim()===${JSON.stringify(
                        text
                    )});if(!button)throw Error('Missing button '+${JSON.stringify(text)});button.click()})()`
                );
            };
            const visibleDialog = `([...document.querySelectorAll('.el-dialog')].filter(el=>el.offsetParent!==null).at(-1))`;
            await call('Runtime.enable');
            await call('Emulation.setFocusEmulationEnabled', { enabled: true });
            await call('Page.bringToFront');
            const address = server.httpServer.address();
            await call('Page.navigate', { url: `http://127.0.0.1:${address.port}/__alert_test.html` });
            await waitFor(`document.body.innerText.includes('规则0')`);
            await click('新建规则');
            await waitFor(`document.body.innerText.includes('新建提醒规则')`);
            assert.equal(
                await evaluate(`${visibleDialog}.querySelectorAll('.stock-search-box,.el-date-editor').length`),
                0
            );
            await evaluate(
                `(()=>{const i=${visibleDialog}.querySelector('input');i.value='浏览器新规则';i.dispatchEvent(new Event('input',{bubbles:true}))})()`
            );
            await click('选择指标', visibleDialog);
            await waitFor(
                `document.body.innerText.includes('选择指标') && ${visibleDialog}.querySelector('.metric-options')`
            );
            await evaluate(`${visibleDialog}.querySelector('.el-radio').click()`);
            await click('确定', visibleDialog);
            await waitFor(`${visibleDialog}.textContent.includes('继承指标')`);
            await evaluate(
                `(()=>{const i=${visibleDialog}.querySelector('.comparison > .el-input input');i.value='15';i.dispatchEvent(new Event('input',{bubbles:true}));i.dispatchEvent(new Event('change',{bubbles:true}));i.blur()})()`
            );
            await click('保存', visibleDialog);
            await waitFor(`window.fixture.saves.length===1 && document.body.innerText.includes('浏览器新规则')`);
            const saved = await evaluate('JSON.parse(JSON.stringify(window.fixture.saves[0]))');
            assert.equal(saved.condition.right.value, '15');
            assert.equal(saved.condition.left.aggregation.method, 'NONE');
            assert.equal('targetCode' in saved, false);
            await click('管理标的');
            await waitFor(`${visibleDialog}.querySelector('.stock-search-box input')`);
            await pause(350);
            await evaluate(`${visibleDialog}.querySelector('.stock-search-box input').focus()`);
            await call('Input.insertText', { text: 'A' });
            try {
                await waitFor(`${visibleDialog}.querySelector('.candidate-item')`);
            } catch (error) {
                throw Error(
                    `${error.message}\nSearch state: ${JSON.stringify(
                        await evaluate(
                            `({search:window.fixture.search,html:${visibleDialog}.querySelector('.stock-search-box').outerHTML,active:document.activeElement?.outerHTML})`
                        )
                    )}`
                );
            }
            await evaluate(`${visibleDialog}.querySelector('.candidate-item').click()`);
            await click('添加标的', visibleDialog);
            await waitFor(`${visibleDialog}.querySelector('.target-tags .el-tag')`);
            await evaluate('window.fixture.failRemove=true');
            await evaluate(`${visibleDialog}.querySelector('.el-tag__close').click()`);
            await waitFor(`document.body.innerText.includes('解除关联失败')`);
            assert.equal(await evaluate(`${visibleDialog}.querySelectorAll('.target-tags .el-tag').length`), 1);
            await evaluate('window.fixture.failRemove=false');
            await evaluate(`${visibleDialog}.querySelector('.el-tag__close').click()`);
            await waitFor(`${visibleDialog}.textContent.includes('尚未绑定标的')`);
            await evaluate(`${visibleDialog}.querySelector('.el-dialog__headerbtn').click()`);
            await pause(300);
            for (const type of ['STOCK', 'INDEX']) {
                await evaluate(
                    `document.querySelector(${JSON.stringify(
                        type === 'STOCK' ? '#stock-entry' : '#index-entry'
                    )}).click()`
                );
                await waitFor(
                    `document.querySelector('.detail-alert-entry') && !document.querySelector('.page-content .el-loading-mask')`
                );
                await click('详情添加提醒');
                await waitFor(`${visibleDialog}.querySelectorAll('.el-table__body tr').length===20`);
                assert.equal(
                    await evaluate(`${visibleDialog}.querySelectorAll('.el-input-number,.stock-search-box').length`),
                    0
                );
                assert.equal(await evaluate('window.fixture.queries.at(-1).targetType'), type);
                assert.equal(await evaluate('window.fixture.queries.at(-1).selectable'), true);
                assert.equal(await evaluate('window.fixture.queries.at(-1).bindingTargetCode'), 'A');
                const detailCalls = await evaluate('window.fixture.detailCalls');
                await click('添加', visibleDialog);
                await waitFor(`${visibleDialog}.textContent.includes('已添加')`);
                assert.equal(
                    await evaluate('window.fixture.detailCalls'),
                    detailCalls,
                    'binding must not reload detail or fetch fake messages'
                );
                await evaluate(`${visibleDialog}.querySelector('.btn-next').click()`);
                await waitFor(`window.fixture.queries.at(-1).pageNo===2`);
                await evaluate(`window.testRouter.push('/')`);
                await waitFor(`![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null)`);
            }
            await evaluate(`document.querySelector('#tab-tags').click()`);
            await waitFor(`document.body.innerText.includes('新建标签')`);
            await click('新建标签');
            await waitFor(`${visibleDialog}.textContent.includes('公共说明')`);
            await evaluate(
                `(()=>{const i=${visibleDialog}.querySelector('input');i.value='行业龙头';i.dispatchEvent(new Event('input',{bubbles:true}))})()`
            );
            await click('保存', visibleDialog);
            await waitFor(
                `window.fixture.tags.length===1 && ![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null)`
            );
            await waitFor(
                `[...document.querySelectorAll('button')].some(b=>b.offsetParent!==null&&b.textContent.trim()==='手工打标')`
            );
            await click('手工打标');
            await waitFor(`${visibleDialog}.querySelector('.stock-search-box input')`);
            await pause(350);
            await evaluate(`${visibleDialog}.querySelector('.stock-search-box input').focus()`);
            await call('Input.insertText', { text: 'A' });
            await waitFor(`${visibleDialog}.querySelector('.candidate-item')`);
            await evaluate(`${visibleDialog}.querySelector('.candidate-item').click()`);
            await evaluate(
                `(()=>{const i=${visibleDialog}.querySelector('textarea');i.value='细分市场份额第一';i.dispatchEvent(new Event('input',{bubbles:true}))})()`
            );
            await click('保存手工标签', visibleDialog);
            await waitFor(
                `window.fixture.manual.size===1 && ![...document.querySelectorAll('.el-dialog')].some(el=>el.offsetParent!==null)`
            );
            await click('查看标的');
            await waitFor(`${visibleDialog}.textContent.includes('已发布标的')`);
            await click('查看来源', visibleDialog);
            await waitFor(`${visibleDialog}.textContent.includes('细分市场份额第一')`);
            await click('移除手工来源', visibleDialog);
            await waitFor(`document.querySelector('.el-message-box')`);
            await waitFor(`document.querySelector('.el-message-box__btns .el-button--primary')?.offsetParent!==null`);
            await evaluate(`document.querySelector('.el-message-box__btns .el-button--primary').click()`);
            await waitFor(`window.fixture.manual.size===0`);
            assert.deepEqual(await evaluate('window.fixture.tags.map(t=>t.tagName)'), ['行业龙头']);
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
    }
);
