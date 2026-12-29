const { readFileSync } = require('node:fs');
const ts = require('typescript');
const cache = new Map();
module.exports = function load(name = 'investmentDisplay') {
  if (cache.has(name)) return cache.get(name);
  const source = readFileSync(`${__dirname}/../src/utils/${name}.ts`, 'utf8');
  const module = { exports: {} };
  const code = ts.transpileModule(source, {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
  }).outputText;
  new Function('module', 'exports', 'require', code)(module, module.exports, (path) =>
    load(path.split('/').at(-1)),
  );
  cache.set(name, module.exports);
  return module.exports;
};
