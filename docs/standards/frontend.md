# 前端开发规范

## 1. 文档信息

- 规范标识：FE；版本：1.1；规则更新日期：2026-12-20（Asia/Shanghai）。
- 核验代码基线：master@cbecc5c00e86cd8b2f4d48905f9731debad49b3a。
- 适用范围：frontend/ 中的 Vue 业务页面、公共组件、TypeScript、API 适配、导航及图表。
- 文档状态：正式规范；仅“已生效”规则约束适用的新开发/本次修改，待确认规则不具强制效力；不要求追溯改造全部历史代码。
- 主要依据见第 5 节；级别、来源、设计文件状态及冲突处理统一见 [INDEX](INDEX.md)。

## 2. 规范目标及职责边界

本文件只维护前端内部组织与交互；接口响应/时间/数值语义引用 api，业务归属引用 architecture，测试和安全分别引用 testing/security。浏览器校验不替代后端业务校验。

## 3. 已有工程实践

工程使用 Vue 3.3.13、TypeScript 5、Vite 4.3.9、Element Plus、ECharts、Pinia 和 Vue Router；路径别名 /@/ 指向 src。已有 views/api/types 分工、common 选择/表达式组件、utils/useAnalysisExecution.ts，以及 Element Plus 表单/表格/弹窗。存在模板遗留目录和混合命名，不以全量重排为新增功能前提。

## 4. 开发规范

<a id="fe-001"></a>
### FE-001：沿用工程栈与就近组织

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：业务页面放 src/views 的所属功能目录，HTTP 方法放 src/api，契约类型放 src/types，跨页面稳定 UI 放 src/components/common，纯格式化/Composable 放 src/utils 的既有模式。使用 /@/ 别名与现有依赖，不为新页面引入第二套组件库或状态框架。
- 适用范围：新增和修改前端业务代码。
- 参考依据：[E1](#fe-e1)、[E2](#fe-e2)。

<a id="fe-002"></a>
### FE-002：命名与 Vue 单文件组件职责

- 规则级别：SHOULD。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：新独立组件用 PascalCase.vue，局部页面沿用邻近 Page/FormDialog 或 index.vue 等命名；函数/变量 camelCase，类型 PascalCase，常量和枚举映射沿用既有 UPPER_SNAKE_CASE。优先使用 script setup lang=ts；页面组合请求/表单/显示，组件通过明确 props/emits 交换，不直接修改父输入，不以命名统一为由重命名现有路由文件。
- 适用范围：组件、变量及页面组织。
- 参考依据：[E2](#fe-e2)、[E3](#fe-e3)。

<a id="fe-003"></a>
### FE-003：公共组件、Composable 和业务页面边界

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：复用 TargetScopeSelector/TargetSearchBox、MetricSelector、表达式/条件编辑器、AsOfTimePicker、AnalysisEvidence 等已兼容能力。Composable 管状态生命周期与竞争控制，页面负责具体业务 API 适配；不把业务数据归属和服务端能力判断转移到组件，也不由公共 Evidence 重新查询最新指标。新抽象遵循 [ARCH-005](architecture.md#arch-005)。
- 适用范围：选择器、条件编辑和分析工作区。
- 参考依据：[E4](#fe-e4)、[E5](#fe-e5)。

<a id="fe-004"></a>
### FE-004：可复用契约类型与受控转换

- 规则级别：SHOULD。
- 规则来源：新增规范建议。
- 生效状态：已生效。
- 规则内容：跨组件/页面使用 src/types 中已有目标、表达式、执行及业务类型，避免再定义不兼容副本；明确 nullable/optional 和枚举。API 方法声明解包后的 Promise<T>，新增代码不以 any 绕过契约；处理异构旧响应时在适配点校验/收窄类型并注明原因。类型声明和运行校验各自保留，不把 TypeScript 当成接口已验证。
- 适用范围：TypeScript 模型和 API 适配。
- 参考依据：[E1](#fe-e1)、[E5](#fe-e5)、[E6](#fe-e6)；[API-002](api.md#api-002)。

<a id="fe-005"></a>
### FE-005：统一 HTTP 和页面请求生命周期

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：通过 utils/http.ts 和所属 api 方法发请求，按 [API-002](api.md#api-002) 消费解包结果。每次请求有加载、成功/空数据及失败分支；finally 或等效结束逻辑需防迟到请求结束新请求的 loading。切换目标/离开页面时失效旧响应；取消前端接收不等于后台任务已取消。
- 适用范围：列表、详情、分析与轮询。
- 参考依据：[E3](#fe-e3)、[E5](#fe-e5)、[E6](#fe-e6)。

<a id="fe-006"></a>
### FE-006：草稿、已执行结果及历史状态隔离

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：分析页分别保存可编辑草稿与 committed 执行上下文；以提交时复制的请求发起，使用 begin/current/commit/finish/cancel 或等价已验证机制，只有最新 token 的完整 V2 上下文可提交。编辑草稿不能改变已显示结果、元数据或依据；失败保留上次成功结果并明确提示，保存引用成功执行，历史回看读取原快照。
- 适用范围：筛选、排行、对比及相同交互扩展。
- 参考依据：[E5](#fe-e5)、[E7](#fe-e7)；结果语义 [API-009](api.md#api-009)。

<a id="fe-007"></a>
### FE-007：列表、表单、详情与配置页面

- 规则级别：SHOULD。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：列表沿用 Element Plus 查询表单、稳定业务 row-key、有界分页与状态映射；查询条件变化重置到第一页。表单用独立编辑副本，校验后提交，保存中限制重复操作，成功后按当前查询刷新；删除/发布显示对象及后果。详情按业务对象加载，配置保存、启停、发布区分动作，不把页面未保存字段当已发布结果。
- 适用范围：CRUD、配置、主数据和详情。
- 参考依据：[E2](#fe-e2)、[E3](#fe-e3)、[E8](#fe-e8)。

<a id="fe-008"></a>
### FE-008：页面本地状态和全局状态边界

- 规则级别：SHOULD。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：草稿、分页、执行 token 和当前结果优先保留在页面/Composable；Pinia 沿用主题、用户、菜单、路由等跨页面状态。只有稳定的跨页面业务共享需求才新建 store，明确清理边界，不能把临时 queryId 作为永久全局业务事实。
- 适用范围：状态管理及页面复用。
- 参考依据：[E5](#fe-e5)、[E9](#fe-e9)。

<a id="fe-009"></a>
### FE-009：路由、菜单及导航一致

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：新增页面接入 router/route.ts 的 dynamicRoutes 或当前实际动态装配路径，核对 name/path/component/meta 与 keep-alive 名称和导航参数；菜单可见与路由可达同时核验。业务详情链接使用完整标识，不从名称反查；前端 roles/按钮隐藏不构成服务端授权，权限要求引用 [SEC-002](security.md#sec-002)。
- 适用范围：新增路由、菜单、详情跳转。
- 参考依据：[E9](#fe-e9)。

<a id="fe-010"></a>
### FE-010：图表、数值和结果依据

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：图表优先复用 TargetEcharts；显式排序时间轴、单位、缺失点和数据日期，按 [API-006](api.md#api-006) 显示归一数值，不把展示舍入写回计算输入。结果依据来自同次 analysis/displayMetadata，缺失显示未知/无数据及原因；图表 resize/listener/instance 在离开时清理，不重复创建泄漏实例。
- 适用范围：分析、市场详情与结果图表。
- 参考依据：[E4](#fe-e4)、[E10](#fe-e10)。

<a id="fe-011"></a>
### FE-011：状态、样式与业务注释

- 规则级别：SHOULD。
- 规则来源：新增规范建议。
- 生效状态：已生效。
- 规则内容：使用现有 Element Plus 和 theme 样式，页面局部样式优先 scoped；加载、成功但无记录、查询失败、上次结果、任务运行中分别展示。复杂状态切换、单位换算、时间口径和竞争控制写原因注释，不注释复述语法。保持可维护拆分，不为局部页面构建通用动态页面引擎。
- 适用范围：所有新页面及复杂交互。
- 参考依据：[E3](#fe-e3)、[E5](#fe-e5)、[E10](#fe-e10)。

<a id="fe-012"></a>
### FE-012：规划投资页面遵守对象边界

- 规则级别：MUST。
- 规则来源：已确认设计约束。
- 生效状态：已生效。
- 规则内容：阶段组合型策略按四阶段模板配置和展示；完整实现型策略选择一个完整策略模板，不强制展示四阶段中间配置。回测入口只显示已发布策略及环境参数，逻辑摘要只读。独立组合的配置/调仓记录、策略投资决策、账户调仓方案与实际成交/持仓分别展示；代码制品页展示版本引用状态，不提供在线代码编辑器。
- 适用范围：后续投资相关页面，当前不表示已有。
- 参考依据：[E11](#fe-e11) §5.3.2、§6、§10；[FE-010](#fe-010)。

<a id="fe-013"></a>
### FE-013：组件、脚本、样式格式与必要注释

- 规则级别：MUST。
- 规则来源：已确认设计约束（2026-12-19用户明确要求）。
- 生效状态：已生效。
- 规则内容：Vue、TypeScript/JavaScript及CSS保持一致缩进和LF换行，优先沿用 `frontend/.prettierrc.js` 的风格及本地已有格式工具。以可读性决定长行折行，可采用更窄行宽并按语义拆分属性/参数；模板多属性标签分行、父子元素清晰缩进，避免嵌套结构或多个控件挤在一行。脚本方法、条件分支和异常处理展开，独立语句分行；样式规则及各声明分行。保持模板文本、事件绑定、请求顺序及样式属性值不变。为组件职责、类型/类、函数/方法及草稿隔离、异步竞争、状态变更等关键过程添加简洁说明，避免复述语法。按实际职责组织，不为格式或注释拆出无复用价值的组件、Composable、类或流程层。
- 适用范围：新增及本次修改的Vue组件、TS/JS脚本、样式和前端测试；不自动格式化无关文件。
- 参考依据：本次明确整理要求；工程风格见 `.prettierrc.js`，职责及状态边界见 FE-002/003/005/006/011。

## 5. 典型参考实现与依据

<a id="fe-e1"></a>
- E1：[前端 package.json](../../frontend/package.json) — 依赖及 dev/build/lint-fix 入口；tsconfig.json 为 strict 与别名配置。
<a id="fe-e2"></a>
- E2：[主题管理页](../../frontend/src/views/collectionconfig/datatopic/DataTopicPage.vue) — 树/列表/分页和表单拆分的局部参考。
<a id="fe-e3"></a>
- E3：[主题表单](../../frontend/src/views/collectionconfig/datatopic/DataTopicFormDialog.vue) — 弹窗表单与 props/emits；目录编码历史实现不是并发编号标准。
<a id="fe-e4"></a>
- E4：[前端公共能力目录](../knowledge/capabilities/engineering-and-frontend.md) — CAP-21～24，组件清单、当前消费者及适用限制。
<a id="fe-e5"></a>
- E5：[分析执行 Composable](../../frontend/src/utils/useAnalysisExecution.ts) — 草稿复制、sequence、V2 commit、作用域清理。
<a id="fe-e6"></a>
- E6：[筛选 API](../../frontend/src/api/screeningApi.ts) — 业务 API 和旧类型宽松差异。
<a id="fe-e7"></a>
- E7：[筛选页面](../../frontend/src/views/appconfig/filtering/filtering.vue) — 当前实际路由页面；不是 filtering/index.vue。
<a id="fe-e8"></a>
- E8：[采集配置页](../../frontend/src/views/collectionconfig/collectiontask/TaskConfigPage.vue) — 配置/映射交互参考，发布/版本问题见 M 知识。
<a id="fe-e9"></a>
- E9：[业务路由](../../frontend/src/router/route.ts) — dynamicRoutes 与 meta；相邻 index.ts 和 dynamic 路由装配配合，stores 维护全局 UI 状态。
<a id="fe-e10"></a>
- E10：[公共图表](../../frontend/src/components/common/TargetEcharts.vue) — ResizeObserver、resize、dispose 和 loading。
<a id="fe-e11"></a>
- E11：[投资研究与管理概要设计 V1.0](../baseline/planned/投资研究与管理概要设计说明_V1.0.md) — §5.3.2、§6、§10 的目标交互及对象边界。

参考入口用于理解对应场景，不代表整个文件的每种历史写法都被推荐。

## 6. 当前实现边界

- PascalCase 组件与 index.vue/compare.vue 混用，旧 any、Promise<T>|any 和较大页面存在；新增代码遵循明确类型和就近组织，不全量改名。
- utils/http.ts 的错误分支存在状态码/错误体判断差异；不能视为已完成登录鉴权验收。
- 范围选项可见不保证后端所有体系/层级可用；关注组选项分页及指标筛选能力有限，使用前核验服务支持。
- 旧 Node 测试曾引用不存在的 filtering/index.vue 或 copyRule；已有测试文件不代表已通过，见 testing。

## 7. 待确认事项

<a id="fe-q1"></a>
- **FE-Q1**：是否统一清理旧 any、组件命名和模板页面尚无专项授权。影响范围广且有路由/测试兼容成本；建议只随业务改动局部收敛，集中迁移单独立项。

## 8. 规范维护要求

规则的级别、来源或生效状态变化按 [INDEX 的维护约定](INDEX.md#maintenance) 留存依据与影响。只维护本文件责任范围；跨文件规则引用其主维护位置。修改共享契约前核对调用方及历史数据，不以本规范授权无关重构或生产数据操作。


2026-12-19增量：按用户明确要求新增FE-013，约束本次及后续授权修改的可读格式、必要注释与有限拆分；不授权批量改写历史文件或调整业务行为。
