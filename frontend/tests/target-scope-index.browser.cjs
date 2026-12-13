/** Focused Vue/Element Plus operation test for stock scopes built from indices. */
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { test } = require('node:test');
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

test('stock index scope: retain selections across categories, confirm summary, reopen and cancel', { timeout: 60000 }, async () => {
    const { createServer } = require('vite');
    const vue = require('@vitejs/plugin-vue');
    const frontend = path.resolve(__dirname, '..');
    const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'target-scope-index-'));
    const mock = path.join(directory, 'mock.ts');
    const entry = path.join(directory, 'entry.js');
    await fs.writeFile(mock, `export async function queryEnabledTargetScopeGroups(){return []}`);
    await fs.writeFile(entry, `
        import {createApp, ref} from 'vue';
        import ElementPlus from 'element-plus';
        import 'element-plus/dist/index.css';
        import Selector from '${frontend}/src/components/common/TargetScopeSelector.vue';
        import Summary from '${frontend}/src/components/common/TargetScopeSummary.vue';
        const options = {
            board: [], watchGroup: [], publisher: [],
            index: [
                {code:'000300.SH', name:'沪深300', indexCategory:'SIZE'},
                {code:'000905.SH', name:'中证500', indexCategory:'SIZE'},
                {code:'000991.SH', name:'全指医药', indexCategory:'THEMATIC'},
                {code:'801010.SI', name:'行业指数不可选', indexCategory:'INDUSTRY'}
            ],
            indexType: [
                {code:'SIZE',name:'规模指数'}, {code:'THEMATIC',name:'主题指数'},
                {code:'INDUSTRY',name:'行业指数'}
            ]
        };
        createApp({components:{Selector,Summary},setup(){
            const scope=ref({targetType:'STOCK',scopeType:'ALL',scopeValues:[]});
            const open=ref(true), targetType=ref('STOCK');
            window.fixture={scope,open,targetType,confirms:[]};
            function confirm(value){scope.value=value;open.value=false;window.fixture.confirms.push(value)}
            return {scope,open,targetType,options,confirm};
        },template:
            '<button id="reopen" @click="open=true">重开</button>' +
            '<Summary :scope="scope" :options="options" />' +
            '<Selector :open="open" :target-type="targetType" :value="scope" :index-options="options.index" ' +
            ':index-type-options="options.indexType" @confirm="confirm" @cancel="open=false" />'
        }).use(ElementPlus).mount('#app');
    `);
    let server, chrome, ws;
    const errors = [];
    try {
        server = await createServer({
            configFile: false, root: frontend, logLevel: 'error',
            plugins: [vue(), {name:'scope-test-entry', configureServer(server) {
                server.middlewares.use((req,res,next) => {
                    if(req.url !== '/__scope_test.html') return next();
                    res.setHeader('Content-Type','text/html');
                    res.end(`<html><body><div id="app"></div><script type="module" src="/@fs${entry}"></script></body></html>`);
                });
            }}],
            optimizeDeps: {entries:[entry]},
            resolve: {alias:[
                {find:'/@/api/commonSelectorApi',replacement:mock},
                {find:'/@',replacement:path.join(frontend,'src')},
                {find:'vue',replacement:path.join(frontend,'node_modules/vue/dist/vue.esm-bundler.js')},
                {find:'element-plus',replacement:path.join(frontend,'node_modules/element-plus')}
            ]},
            server: {host:'127.0.0.1',port:0,fs:{allow:[frontend,directory]}}
        });
        await server.listen();
        chrome = spawn(process.env.CHROME_BIN || '/opt/google/chrome/chrome', [
            '--headless=new','--no-sandbox','--disable-dev-shm-usage','--disable-gpu',
            '--remote-debugging-port=0',`--user-data-dir=${directory}/profile`,'about:blank'
        ], {stdio:'ignore'});
        let port;
        for(let i=0;i<100;i++) {
            try {port=(await fs.readFile(`${directory}/profile/DevToolsActivePort`,'utf8')).split('\n')[0];break;}
            catch {await pause(100);}
        }
        assert.ok(port,'Chrome must start');
        const tabs=await (await fetch(`http://127.0.0.1:${port}/json/list`)).json();
        ws=new WebSocket(tabs.find(tab=>tab.type==='page').webSocketDebuggerUrl);
        await once(ws,'open');
        let serial=0;
        const pending=new Map();
        ws.addEventListener('message',event=>{
            const message=JSON.parse(event.data);
            if(message.id){
                const item=pending.get(message.id);pending.delete(message.id);
                if(message.error)item.reject(Error(JSON.stringify(message.error)));else item.resolve(message.result);
            }
            if(message.method==='Runtime.exceptionThrown') errors.push(message.params.exceptionDetails.text);
        });
        const call=(method,params={})=>new Promise((resolve,reject)=>{
            const id=++serial;pending.set(id,{resolve,reject});ws.send(JSON.stringify({id,method,params}));
        });
        const evaluate=async expression=>{
            const result=await call('Runtime.evaluate',{expression,returnByValue:true,awaitPromise:true});
            if(result.exceptionDetails)throw Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text);
            return result.result.value;
        };
        const waitFor=async expression=>{
            for(let i=0;i<100;i++){if(await evaluate(expression))return;await pause(50);}
            throw Error(`Timed out: ${expression}\n${await evaluate('document.body.innerText')}\n${errors.join('\n')}`);
        };
        const dialog=`[...document.querySelectorAll('.el-dialog')].find(el=>el.offsetParent!==null)`;
        const clickText=async (selector,text,root=dialog)=>{
            await evaluate(`(()=>{const el=[...(${root}).querySelectorAll(${JSON.stringify(selector)})].find(el=>el.textContent.trim()===${JSON.stringify(text)});if(!el)throw Error('Missing '+${JSON.stringify(text)});el.click()})()`);
        };
        const chooseCategory=async name=>{
            await evaluate(`(${dialog}).querySelector('.el-select').click()`);
            await waitFor(`document.querySelectorAll('.el-select-dropdown__item').length>0`);
            await clickText('.el-select-dropdown__item',name,'document');
        };
        await call('Runtime.enable');
        await call('Page.navigate',{url:`http://127.0.0.1:${server.httpServer.address().port}/__scope_test.html`});
        await waitFor(`document.body.innerText.includes('选择股票范围')`);
        await clickText('.el-radio','指数');
        await waitFor(`(${dialog}).querySelectorAll('.el-checkbox').length===3`);
        assert.equal(await evaluate(`(${dialog}).textContent.includes('行业指数不可选')`),false);
        // Empty selection is rejected.
        await clickText('button','确定');
        await waitFor(`document.body.innerText.includes('请至少选择一个指数')`);
        assert.equal(await evaluate('window.fixture.confirms.length'),0);
        await chooseCategory('规模指数');
        await waitFor(`(${dialog}).querySelectorAll('.el-checkbox').length===2`);
        await clickText('.el-checkbox','沪深300');
        await chooseCategory('主题指数');
        await waitFor(`(${dialog}).querySelectorAll('.el-checkbox').length===1`);
        await clickText('.el-checkbox','全指医药');
        assert.equal(await evaluate(`(${dialog}).textContent.includes('2 个指数')`),true);
        await chooseCategory('规模指数');
        await waitFor(`(${dialog}).querySelectorAll('.el-checkbox').length===2`);
        assert.equal(await evaluate(`(${dialog}).querySelector('.el-checkbox input').checked`),true);
        // Searching narrows the list while preserving hidden selected indices.
        await evaluate(`(()=>{const input=(${dialog}).querySelector('input[placeholder="搜索名称"]');input.value='中证';input.dispatchEvent(new Event('input',{bubbles:true}))})()`);
        await waitFor(`(${dialog}).querySelectorAll('.el-checkbox').length===1`);
        assert.equal(await evaluate(`(${dialog}).textContent.includes('2 个指数')`),true);
        await clickText('button','确定');
        await waitFor(`window.fixture.confirms.length===1 && document.querySelector('.summary-detail').textContent==='指数：沪深300、全指医药'`);
        assert.deepEqual(await evaluate('JSON.parse(JSON.stringify(window.fixture.scope.value))'),{
            targetType:'STOCK',scopeType:'INDEX',scopeValues:['000300.SH','000991.SH']
        });
        await evaluate(`document.querySelector('#reopen').click()`);
        await waitFor(`(${dialog})?.querySelectorAll('.el-checkbox').length===3`);
        assert.equal(await evaluate(`(${dialog}).querySelectorAll('.el-checkbox.is-checked').length`),2);
        await clickText('.el-checkbox','中证500');
        await clickText('button','取消');
        assert.equal(await evaluate('window.fixture.confirms.length'),1);
        assert.deepEqual(await evaluate('JSON.parse(JSON.stringify(window.fixture.scope.value.scopeValues))'),['000300.SH','000991.SH']);
        // The stock-only index constituent scope is absent for INDEX targets.
        await evaluate(`window.fixture.targetType.value='INDEX';window.fixture.open.value=true`);
        await waitFor(`(${dialog})?.textContent.includes('全部指数')`);
        assert.equal(await evaluate(`[...(${dialog}).querySelectorAll('.el-radio')].some(el=>el.textContent.trim()==='指数')`),false);
        assert.deepEqual(errors,[]);
    } finally {
        if(ws)ws.close();
        if(chrome){chrome.kill('SIGTERM');await once(chrome,'exit').catch(()=>{});}
        if(server)await server.close();
        await fs.rm(directory,{recursive:true,force:true});
    }
});
