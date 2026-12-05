const {test}=require('node:test');
const assert=require('node:assert/strict');
const {readFileSync}=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const ts=require('typescript');
const {parse}=require('@vue/compiler-sfc');
const vue=require('vue');
const {randomUUID}=require('node:crypto');
function load(file, props={}, exposed='', events=[], capabilities={}) {
  const content=readFileSync(path.join(__dirname,'..',file),'utf8');
  const source=file.endsWith('.vue')?parse(content).descriptor.scriptSetup.content:content;
  const code=ts.transpileModule(source+'\n'+exposed,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2020}}).outputText;
  const module={exports:{}};
  vm.runInNewContext(code,{module,exports:module.exports,crypto:{randomUUID},defineProps:()=>props,
    defineEmits:()=>(...args)=>events.push(args),require:name=>{
      if(name==='vue') return vue;
      if(name==='/@/types/metricAnalysis')return load('src/types/metricAnalysis.ts');
      if(name==='/@/api/metricValueApi')return {getMetricTemporalCapabilities:async()=>capabilities};
      if(name.endsWith('.vue'))return {};
      throw Error('Unexpected import '+name);
    }});
  return module.exports;
}
const plain=x=>JSON.parse(JSON.stringify(x));
test('shared expressions preserve decimal strings, all units, CGR/GEO parameters and independent clone IDs',()=>{
  const types=load('src/types/metricAnalysis.ts');
  const c=types.newTemporalCondition('CLOSE'); c.right={kind:'METRIC',expression:types.rawExpression('CLOSE')};
  c.right.expression.aggregation={method:'AVG',window:{length:60,unit:'TRADE_DAY',basis:'TRADE_BAR'}};
  c.observation={mode:'ALL',window:{length:30,unit:'TRADE_DAY',basis:'CALENDAR'}};
  const clone=types.cloneCondition(c);
  assert.notEqual(clone.id,c.id);assert.notEqual(clone.left.id,c.left.id);assert.notEqual(clone.right.expression.id,c.right.expression.id);
  assert.deepEqual(plain(clone.observation),plain(c.observation));
  assert.equal(types.outputUnit({...c.left,aggregation:{method:'CGR',rateBasis:'ANNUALIZED'}},'元'),'RATIO');
  assert.deepEqual(plain(types.capabilityBases({periods:[{unit:'HALF_YEAR',bases:['REPORT_PERIOD','CALENDAR']}]},'HALF_YEAR')),['REPORT_PERIOD','CALENDAR']);
});
test('shared editor emits finite CGR, GEO, NONE sampling and MA60 definitions without stale options',async()=>{
  const events=[], props=vue.reactive({modelValue:{id:'e',metricCode:'CLOSE',aggregation:{method:'NONE'}}});
  const caps={methods:['NONE','AVG','CGR','GEO_AVG'],geometricModes:['VALUE'],periods:[{unit:'TRADE_DAY',bases:['CALENDAR','TRADE_BAR']},{unit:'HALF_YEAR',bases:['CALENDAR']}]};
  const scope=vue.effectScope();
  const editor=scope.run(()=>load('src/components/common/MetricExpressionEditor.vue',props,
    'module.exports={changeMethod,setAggregation,ma60,changeSample};',events,caps));
  try {
    await new Promise(setImmediate);
    editor.changeMethod('CGR');let e=plain(events.at(-1)[1]);assert.equal(e.aggregation.rateBasis,'PER_PERIOD');assert.ok(e.aggregation.window);
    props.modelValue=e;editor.setAggregation({rateBasis:'ANNUALIZED'});assert.equal(events.at(-1)[1].aggregation.rateBasis,'ANNUALIZED');
    editor.changeMethod('GEO_AVG');assert.equal(events.at(-1)[1].aggregation.geometricMode,'VALUE');
    editor.changeMethod('NONE');assert.deepEqual(plain(events.at(-1)[1].aggregation),{method:'NONE'});
    props.modelValue=plain(events.at(-1)[1]);editor.changeSample('HALF_YEAR');assert.deepEqual(plain(events.at(-1)[1].samplePeriod),{unit:'HALF_YEAR',basis:'CALENDAR'});
    editor.ma60();assert.deepEqual(plain(events.at(-1)[1].aggregation),{method:'AVG',window:{length:60,unit:'TRADE_DAY',basis:'TRADE_BAR'}});
  } finally {scope.stop();}
});
test('condition editor keeps precise constants and derives observation period from the expression',()=>{
  const events=[],props=vue.reactive({modelValue:{id:'c',left:{id:'e',metricCode:'ROE',aggregation:{method:'AVG',window:{length:3,unit:'YEAR',basis:'REPORT_PERIOD'}}},operator:'GT',right:{kind:'CONSTANT',value:''}}});
  const editor=load('src/components/common/MetricConditionEditor.vue',props,'module.exports={changeConstant,toggleObservation,changeOperator};',events);
  editor.changeConstant('0.123456789012345678');assert.equal(events.at(-1)[1].right.value,'0.123456789012345678');
  editor.toggleObservation(true);assert.deepEqual(plain(events.at(-1)[1].observation.window),{length:3,unit:'YEAR',basis:'REPORT_PERIOD'});
  editor.changeOperator('IS_NULL');assert.equal(events.at(-1)[1].right,undefined);
});
