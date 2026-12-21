
/** @type {import('prettier').Config} */
module.exports = {
  // 每行期望的字符宽度
  printWidth: 100,

  // 使用两个空格缩进
  tabWidth: 2,
  useTabs: false,

  // 语句末尾保留分号
  semi: true,

  // 字符串使用单引号
  singleQuote: true,

  // 仅在必要时为对象属性添加引号
  quoteProps: 'as-needed',

  // JSX 属性使用双引号
  jsxSingleQuote: false,

  // 多行结构尽可能添加尾随逗号
  trailingComma: 'all',

  // 对象大括号内部保留空格
  bracketSpacing: true,

  // 多行标签的结束尖括号独占一行
  bracketSameLine: false,

  // 箭头函数参数始终保留括号
  arrowParens: 'always',

  // 标签属性不强制每行一个
  singleAttributePerLine: false,

  // 保留 Markdown 原有换行
  proseWrap: 'preserve',

  // 遵循 HTML 空白字符规则
  htmlWhitespaceSensitivity: 'css',

  // Vue 脚本和样式不额外缩进
  vueIndentScriptAndStyle: false,

  // 统一使用 LF 换行符
  endOfLine: 'lf',
};