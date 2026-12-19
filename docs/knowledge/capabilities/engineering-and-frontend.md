# 工程基础与前端公共组件

核验日期：2026-12-16（Asia/Shanghai）；代码基线 `master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。复用建议基于当前源码；测试存在、前期运行与本次运行分别说明，汇总见[验证记录](../../bootstrap/REUSE_GAP_ANALYSIS.md#validation)。

<a id="cap-01"></a>
## CAP-01 工程基础协议与请求追踪

- **能力名称与业务语义：** 统一 Java 响应、分页、错误转换、请求追踪及服务基础装配，让 M、A 和后续投资业务遵守同一协议。
- **当前实现入口：** [ApiResponse](../../../backend/common/common-core/src/main/java/com/exchange/platform/common/core/result/ApiResponse.java)、[PageResult](../../../backend/common/common-core/src/main/java/com/exchange/platform/common/core/page/PageResult.java)、[GlobalExceptionHandler](../../../backend/common/common-service-starter/src/main/java/com/exchange/platform/common/server/advice/GlobalExceptionHandler.java)、[RequestIdHolder](../../../backend/common/common-service-starter/src/main/java/com/exchange/platform/common/server/support/RequestIdHolder.java)、[CommonServiceAutoConfiguration](../../../backend/common/common-service-starter/src/main/java/com/exchange/platform/common/server/config/CommonServiceAutoConfiguration.java)、[utils/http.ts](../../../frontend/src/utils/http.ts)。
- **归属：** `common-core`、`common-service-starter` 和前端公共工具层；不归单一 M/A 模块。
- **已有调用方：** 采集、执行、Dataset、主数据、指标和分析 Controller；两项 Java server 依赖 starter；前端各业务 API 通过 `http.ts` 发请求。starter 提供 MyBatis 分页、审计字段填充、异常处理和 RestTemplate 的条件装配。
- **输入输出与约束：** `ApiResponse<T>` = code/message/data/requestId/timestamp，成功 code=0；`PageResult<T>` = pageNo/pageSize/total/records。业务异常可返回 HTTP 200 + 非零 code；参数验证返回 HTTP 400；未捕获异常为 HTTP 500。Axios 有 code 时解包 data，否则透传裸响应；内部 Python API 的 list/map 仍是独立协议。每次请求生成 X-Request-Id，不能因此承诺写入幂等。分页总数和参数校验仍由具体服务保证；DTO 注解需要有效的 Controller 校验入口。
- **对应测试：** 未定位公共 core/starter/http 拦截器的专属套件。[AnalysisResultPaginationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultPaginationTest.java)覆盖具体服务分页而非整个公共协议；[MetricAnalysisServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java)覆盖具体计算响应。不能把这些相邻测试作为统一异常/鉴权验收。
- **后续场景：** P/S/B/H 的 CRUD、分页、任务状态和结果查询沿用响应与错误语义；业务错误码和字段约束由新增模块明确。
- **复用建议：** **直接复用**现有依赖、协议与装配；错误码/字段变更需兼容现有客户端。自动装配、请求编号和 token 透传不构成已完成的权限、分布式事务或全链路幂等能力。

2026-12-18 工程使用方增量：[invest-research](../../../backend/invest-research/README.md) 的 api 依赖 common-core，server 依赖 common-service-starter，沿用三模块分层和统一基础装配。当前只创建工程入口及连接配置，无业务 API、Feign 接口或业务状态；构建验证见 [TASK-COM-001](../../development/tasks/common/TASK-COM-001.md)，不提高 CAP-01 的整体完整性/业务验证结论。

2026-12-19使用方增量：[P-01研究主档](../modules/P/P-01.md)实际复用ApiResponse/PageResult、业务/校验异常、审计/分页装配及http.ts；未修改公共实现。真实隔离research/MySQL/Flyway/网关/浏览器链通过，字段绑定格式错误只在本模块Advice补齐。证据见[TASK-P-01-001](../../acceptance/TASK-P-01-001.md)；仅提升该消费场景的验证证据，不证明完整鉴权、幂等或其他模块验收。

2026-12-19 D1-G2：[P-02资产配置](../modules/P/P-02.md)沿用同一响应、异常和http.ts，新增本模块配置入口；未知配置字段在新接口范围内拒绝，不全局改变旧请求绑定。配置并发号与请求追踪/主档号分开，未将requestId当幂等业务键。


<a id="cap-02"></a>
## CAP-02 前端选择、表达式编辑与分析工作区

- **能力名称与业务语义：** 统一选择标的/指标、编辑时间条件、展示同次计算依据，并处理草稿、提交、失败和历史回看状态。
- **当前实现入口：** [components/common/TargetScopeSelector.vue](../../../frontend/src/components/common/TargetScopeSelector.vue)、[components/common/TargetSearchBox.vue](../../../frontend/src/components/common/TargetSearchBox.vue)、[components/common/MetricSelector.vue](../../../frontend/src/components/common/MetricSelector.vue)、[components/common/MetricExpressionEditor.vue](../../../frontend/src/components/common/MetricExpressionEditor.vue)、[components/common/MetricConditionEditor.vue](../../../frontend/src/components/common/MetricConditionEditor.vue)、[components/common/MetricConditionGroups.vue](../../../frontend/src/components/common/MetricConditionGroups.vue)、[components/common/AsOfTimePicker.vue](../../../frontend/src/components/common/AsOfTimePicker.vue)、[components/common/AnalysisEvidence.vue](../../../frontend/src/components/common/AnalysisEvidence.vue)、[components/common/AnalysisExecutionControls.vue](../../../frontend/src/components/common/AnalysisExecutionControls.vue)、[components/common/AnalysisWorkspace.vue](../../../frontend/src/components/common/AnalysisWorkspace.vue)、[utils/useAnalysisExecution.ts](../../../frontend/src/utils/useAnalysisExecution.ts)；数据适配在 [api/commonSelectorApi.ts](../../../frontend/src/api/commonSelectorApi.ts)。
- **归属：** 前端共享目录，服务于 A-03/A-05/A-06/A-10～A-15；组件物理位置不改变业务数据所有权。
- **已有调用方：** 筛选、排行、对比使用选择器/表达式/工作区/执行历史；提醒编辑器使用指标和条件组件；关注及详情使用标的选择与证据/消息组件。历史抽屉由 Controls 查询最近十条，`useAnalysisExecution` 本身负责请求序号与当前上下文。
- **输入输出与约束：** 范围组件输入 open/targetType/value 和选项，输出 confirm(scope)/cancel；指标组件输入 SINGLE/MULTIPLE、已有编码和可选类型，输出编码及最小指标元数据。表达式编辑器按 capabilities 生成 V2 表达式，条件组件生成 TemporalCondition；Evidence 输入 analysis/metadata，不另取最新数据。`begin/current/commit/finish/cancel` 防止迟到覆盖，commit 只接受有 request/displayMetadata 的 V2 上下文。关注组选项目前只读第一页 200 条，allowedValueTypes 只在当前指标页过滤，不能承诺全目录匹配。范围 UI 能选不等于服务端支持；当前 Java BOARD 只接受 SW 一级。
- **对应测试：** [temporal-metric.test](../../../frontend/tests/temporal-metric.test.cjs)覆盖表达式和证据；[dataset-metric-metadata.test](../../../frontend/tests/dataset-metric-metadata.test.cjs)覆盖元数据表单及指标字段；[analysis-execution.test](../../../frontend/tests/analysis-execution.test.cjs)、[analysis-pagination.test](../../../frontend/tests/analysis-pagination.test.cjs)、[market-target.test](../../../frontend/tests/market-target.test.cjs)有生命周期、分页和选择行为。后三项前期存在旧 copyRule/对比添加契约失配，不能宣称全部通过；本次运行前两项成功，TAP 仅报告文件级各 1 pass。
- **后续场景：** S-04 逻辑配置复用表达式与条件组件；P-02/P-03 候选范围与指标选择；B-04/B-06 原结果依据和历史状态展示。新表单仍按各模块业务字段设计。
- **复用建议：** **直接复用**可兼容的 props/events/表达式模型；为新结果类型**兼容扩展**上下文和历史接口。场景主档、ViewConfig JSON 和模板页面**仅参考设计**，目前没有通用动态业务页面平台，也不能由组件代替服务端来源/单位/权限校验。

证据延伸：[M 基础协议候选](../modules/M/03-01-common-capabilities.md)、[A 前端候选](../modules/A/03-04-common-capabilities.md)、[A-13 回看](../modules/A/A-13.md)。

2026-12-19使用方增量：P-01的PortfolioFormDialog直接复用TargetSearchBox（target-type=INDEX），沿用完整targetCode及props/events，未改共享组件。实际页面经真实analytics搜索、网关及research保存验证通过；旧target-scope-index浏览器回归通过。主档自身以请求序号/草稿隔离保护列表和弹窗，不复用不匹配的分析执行上下文。结果见[本次证据](../../acceptance/TASK-P-01-001.md)，不提升其他表达式/工作区的完整验证结论。

2026-12-19 D1-G2前端使用增量：AssetAllocationDialog直接复用TargetSearchBox(STOCK)及TargetScopeSelector；范围选项由完整A域出口传入，避免把单页关注组选项当全量。业务草稿和已保存范围证据隔离，完整成员本地分页展示；没有修改公共组件或把投资状态放入分析工作区。测试及旧指数选择回归见[TASK-P-02-001](../../acceptance/TASK-P-02-001.md)。
