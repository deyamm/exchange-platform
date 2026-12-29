# 工程基础与前端公共能力

基线、复用等级及验证口径见 [INDEX](INDEX.md)。这里的“直接复用”限定为当前契约；页面组件不承担后端最终校验，通用工程设施不替代业务事务。

<a id="cap-01"></a>
## CAP-01：HTTP 响应、错误与分页协议

- **语义与归属**：跨页面/服务一致的传输约定，属于公共技术层；内部 Python API 保留自己的裸响应/错误协议。
- **实际入口**：[ApiResponse](../../../backend/common/common-core/src/main/java/com/exchange/platform/common/core/result/ApiResponse.java)、[PageResult](../../../backend/common/common-core/src/main/java/com/exchange/platform/common/core/page/PageResult.java)、[GlobalExceptionHandler](../../../backend/common/common-service-starter/src/main/java/com/exchange/platform/common/server/advice/GlobalExceptionHandler.java)、[http.ts](../../../frontend/src/utils/http.ts)、[DataServiceClient](../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java)。
- **已有调用方**：M 主题/类型/执行/Dataset、A 主数据/指标/分析 Controller；前端业务 API；Java→Python 采集与分析 Feign 调用。
- **输入输出**：Java 成功响应 `code/message/data/requestId/timestamp`，常规分页 `pageNo/pageSize/total/records`；http.ts 成功时直接返回 `data`，无 code 的响应原样返回。A 分析结果专用结构使用 `rows`，关注成员页使用 MyBatis Page 的 `current/size/total/records`，不能统一强转 PageResult。
- **关键约束**：前端请求头 X-Request-Id 是追踪身份，只有业务显式持久化及去重才构成幂等；当前错误拦截器对 error.response 的读取不保证覆盖所有网络错误。Python 路由返回 dict/list 或 FastAPI detail，不能套用 Java 解包及异常格式；HTTP 路由/前缀必须三端核对。
- **对应测试**：未定位到上述通用拦截器/异常处理器的专用测试。[analysis-pagination.test.cjs](../../../frontend/tests/analysis-pagination.test.cjs) 是 API 参数及缓存分页的邻接测试；[test_metric_analysis_api.py](../../../data-server/tests/test_metric_analysis_api.py) 验证分析内部路由，不证明所有 Java↔Python 契约。
- **后续场景与建议**：P/S/B/H 新接口与 API 适配**直接复用**；新增错误/分页形状做**兼容扩展**并核对现有调用方；**不应复用**请求编号充当成交或事件去重凭证。

<a id="cap-02"></a>
## CAP-02：持久化接入与业务编号

- **语义与归属**：复用 Spring/MyBatis 工程装配、通用分页与元信息填充、业务编号生成；common 技术层。
- **实际入口**：[CommonServiceAutoConfiguration](../../../backend/common/common-service-starter/src/main/java/com/exchange/platform/common/server/config/CommonServiceAutoConfiguration.java)、[MybatisPlusConfig](../../../backend/common/common-service-starter/src/main/java/com/exchange/platform/common/server/config/MybatisPlusConfig.java)、[MybatisMetaObjectHandler](../../../backend/common/common-service-starter/src/main/java/com/exchange/platform/common/server/config/MybatisMetaObjectHandler.java)、[IdGenerator.generate](../../../backend/common/common-core/src/main/java/com/exchange/platform/common/core/util/IdGenerator.java)。
- **已有调用方**：collection/analytics server 依赖公共 starter 与 Mapper 基础设施；M 的执行、调度、摘要和留痕使用 IdGenerator。
- **输入输出**：MyBatis Page 查询产生分页结果；MetaObjectHandler 在适用字段自动填充；IdGenerator 输入前缀、输出“规范前缀-毫秒时间-随机字符”。合法前缀为 3～5 位英文字母，否则使用随机前缀。
- **关键约束**：自动配置受 classpath、缺省 Bean 与实体注解影响；不保证每个实体自动填充或跨库事务。编号须由所属表唯一约束兜底，不能用生成时间替代业务生效时点，也不保证连续/严格有序。没有据此确认鉴权、权限隔离或分布式锁已建成。
- **对应测试**：未定位到 common 的专用既有测试；业务 Mapper fixture 测试仅为邻接证据，不能证明自动装配/真实迁移运行。
- **后续场景与建议**：P/S/B/H 工程接入、实体及编号**直接复用**；账户事务、并发占用、事件唯一性需单独实现与验收，不是扩展 IdGenerator 即可获得。

<a id="cap-21"></a>
## CAP-21：标的搜索、范围选择与详情导航

- **语义与归属**：统一传递业务标的和范围，属于前端业务公共组件，后端语义见 [CAP-03](identity-and-dataset.md#cap-03)。
- **实际入口**：[TargetSearchBox](../../../frontend/src/components/common/TargetSearchBox.vue)、[AddTargetFormDialog](../../../frontend/src/components/common/AddTargetFormDialog.vue)、[TargetScopeSelector](../../../frontend/src/components/common/TargetScopeSelector.vue)、[TargetScopeSummary](../../../frontend/src/components/common/TargetScopeSummary.vue)、[useTargetNavigation](../../../frontend/src/utils/useTargetNavigation.ts)。
- **已有调用方**：关注标的、规则目标绑定、手工标签、筛选/排行范围、对比添加；股票/指数详情导航；P-02 PortfolioDraftEditor直接使用TargetSearchBox、searchMarketTargets与useTargetNavigation（完整身份逐项添加/导航）。
- **输入输出**：类型、关键字、已有选项或目标集合→选择事件返回业务 `targetType/targetCode/targetName` 或 `TargetScope`；导航消费类型及完整编码。ScopeSelector 用 open/value/targetType 和 confirm/cancel，不能假设所有组件统一使用 v-model。
- **关键约束**：不能截断代码后缀，不能用名称作主键；只覆盖股票/指数，现金不作为普通证券搜索结果。BOARD 当前仅 SW 一级；选项与成员是当前态。关注对话框到页面的字段适配仍须核对，不因组件统一就推定保存链正确。
- **对应测试**：[market-target.test.cjs](../../../frontend/tests/market-target.test.cjs)、[target-scope-index.browser.cjs](../../../frontend/tests/target-scope-index.browser.cjs)。旧 [03-05 记录](../modules/A/03-05-issues.md) 中前者有 A-12 旧添加契约失败，不能以部分导航断言通过声称整套组件全绿。
- **P-02复用证据**：[TASK-P-02-001](../../development/tasks/P/TASK-P-02-001.md#verification) Chrome综合交互覆盖搜索、完整后缀导航、筛选/移除及编辑隔离，API为桩；共享target-scope-index浏览器回归通过。组件源码未修改，不据此覆盖其他历史失败或完整A验收。
- **S-03实际使用**：[StrategyParameterField](../../../frontend/src/views/strategy/StrategyParameterField.vue)在`target-code`叶节点直接使用TargetSearchBox，保存完整业务编码；当前固定模板适用股票。组件源码未修改；[G3证据](../../development/tasks/S/TASK-S-03-001.md#verification)不含真实A/M搜索选项的端到端操作，不扩大原能力验证结论。
- **后续场景与建议**：S-03其他同形范围输入可**直接复用**；新增资产/历史范围回看做**兼容扩展**；账户持仓读取不能从关注列表派生。

<a id="cap-22"></a>
## CAP-22：指标选择、表达式与条件编辑

- **语义与归属**：前端共同编辑有限表达式协议，属于 A 业务公共组件，而非任意策略参数的动态表单平台。
- **实际入口**：[MetricSelector](../../../frontend/src/components/common/MetricSelector.vue)、[MetricExpressionEditor](../../../frontend/src/components/common/MetricExpressionEditor.vue)、[MetricConditionEditor](../../../frontend/src/components/common/MetricConditionEditor.vue)、[MetricConditionGroups](../../../frontend/src/components/common/MetricConditionGroups.vue)。
- **已有调用方**：提醒规则、筛选、排行、对比经表达式/条件组件使用选择器；指标表单消费来源元数据及单位约定。
- **输入输出**：MetricSelector 接收 open、targetType、selectedMetricCodes、selectionMode、allowedValueTypes，confirm 返回编码与已取元信息；表达式编辑器输入/输出 modelValue，并发出 capabilities；条件组保存独立表达式实例、常量字符串、连接符和观察窗口。
- **关键约束**：选择器服务端分页/检索、跨页选择与请求序号均有实现；表达式实例 ID 与 metricCode 不同，同一指标可出现多个窗口。精确常量不先转 JS Number。单位、报告选择、观察轴以服务端能力为准；前端选项不替代发布校验。不能把可编辑表达式扩展成任意 SQL 或任意代码执行。
- **对应测试**：[filtering.test.cjs](../../../frontend/tests/filtering.test.cjs) 覆盖分页选择、迟到响应、消费者替换语义；[temporal-metric.test.cjs](../../../frontend/tests/temporal-metric.test.cjs) 覆盖常量精度/单位/报告/窗口；[dataset-metric-metadata.test.cjs](../../../frontend/tests/dataset-metric-metadata.test.cjs) 为元数据表单邻接测试。
- **S-03实际使用及边界**：[StrategyParameterField](../../../frontend/src/views/strategy/StrategyParameterField.vue)对`metric-code`/`basis-metric`直接复用MetricSelector的单选编码协议。S固定条件结构与A表达式实例协议不同，使用S递归定义表单编辑条件列表，不创建A分析会话或改动共享条件编辑器。精确小数保持文本；缺省提示与显式填写分开。[G3证据](../../development/tasks/S/TASK-S-03-001.md#verification)覆盖草稿表单/迟到响应，未验证真实A/M选项选择全链，未提升CAP-22整体验证状态。
- **后续场景与建议**：同形指标选择**直接复用**；发布可信定义/单位/来源冻结归G4，不以选择器返回的前端元信息代替服务端解析。条件语义仍受ISSUE-010约束。

<a id="cap-23"></a>
## CAP-23：分析工作区、异步执行与证据回看

- **语义与归属**：维持“草稿、提交请求、已显示结果”的关系，展示同次执行证据；前端 A 分析公共能力。
- **实际入口**：[useAnalysisExecution](../../../frontend/src/utils/useAnalysisExecution.ts)、[AnalysisWorkspace](../../../frontend/src/components/common/AnalysisWorkspace.vue)、[AnalysisExecutionControls](../../../frontend/src/components/common/AnalysisExecutionControls.vue)、[AnalysisEvidence](../../../frontend/src/components/common/AnalysisEvidence.vue)、[AsOfTimePicker](../../../frontend/src/components/common/AsOfTimePicker.vue)。
- **已有调用方**：filtering/filtering.vue、ranking/index.vue、ranking/compare.vue 的执行、保存、历史抽屉和证据展示。
- **输入输出**：接收草稿请求及调用适配器，以操作身份提交有效响应；历史按 resultType/resultId 加载已保存上下文；AnalysisEvidence 接收 analysis/metadata/metrics/evidenceOptions，解析 expressionValues、inputSeries、conditionResults、observationPoints 引用。
- **关键约束**：失败可保留上次结果；加载快照不重新执行。只支持现有 V2 分析上下文及三种结果类型，结果过期是显式错误。AsOfTimePicker 的指定模式空值不能当 latest 执行。证据必须与原执行配对，SUMMARY 不含全部输入序列；这些组件不保证所有详情页、最近提醒组件均有迟到响应防护。
- **对应测试**：[analysis-execution.test.cjs](../../../frontend/tests/analysis-execution.test.cjs)、[analysis-pagination.test.cjs](../../../frontend/tests/analysis-pagination.test.cjs)、[temporal-metric.test.cjs](../../../frontend/tests/temporal-metric.test.cjs)。旧分析分页测试的排行复制用例失败见 [03-05 记录](../modules/A/03-05-issues.md)，须与已覆盖的请求身份场景区分。
- **后续场景与建议**：沿用三类分析页面时**直接复用**；S-07/B-06 任务原结果交互可**兼容扩展**适配器/上下文，不能将新业务结果伪装为 A 的 FILTERING/RANKING/COMPARISON。

<a id="cap-24"></a>
## CAP-24：图表容器、详情模型与行情表现算法

- **语义与归属**：图表渲染属于前端公共技术能力；行情及技术指标模型归 A-07/08/09/Python utils，两者复用等级不同。
- **实际入口**：[TargetEcharts](../../../frontend/src/components/common/TargetEcharts.vue)、[chart_utils](../../../data-server/app/utils/chart_utils.py)、[indicator_utils](../../../data-server/app/utils/indicator_utils.py)、[performance_utils](../../../data-server/app/utils/performance_utils.py)、[target_detail_utils](../../../data-server/app/utils/target_detail_utils.py)。
- **已有调用方**：指数行情图、股票行情/估值/财务/资金流明细；IndexService/StockService 详情使用图表、技术指标、展示精度及来源 meta 构造。
- **输入输出**：TargetEcharts 消费 option/loading/autoresize 等属性并负责 ECharts 生命周期；Python 消费行情序列，输出图表/区间表现/技术指标及展示字典。
- **关键约束**：前端 Number/后端 float 适合既有展示；build_meta 的 dataVersion 是展示日期，不是不可变 Dataset 版本或完整血缘。performance_utils 同时存在总体标准差与样本标准差等不同函数；指数区间年化按价格行数 len(window)/252 换算，波动率使用总体标准差，简化 Sharpe 为年化收益除以波动率，未按 planned 固化无风险配置和日超额收益口径。风险等级 placeholder、空的 Alpha/Beta 等不算已实现算法。不能因为使用252就推定满足投资净值、有效收益样本、现金流和归因要求。
- **对应测试**：未定位到图表生命周期和行情绩效内核的专用既有测试；[market-target.test.cjs](../../../frontend/tests/market-target.test.cjs) 只提供邻接导航证据，不能证明财务/绩效正确。
- **后续场景与建议**：P-06/B-04/H-07 图表容器**直接复用**，业务 option 由新模块提供；技术指标可在相同输入/口径下**兼容扩展**使用；投资绩效、资金收益和账务估值**仅参考设计**。**不应复用**行情简化 Sharpe 或 dataVersion 字段作为投资绩效验收/历史版本保证。

投资页面展示增量（TASK-OPT-001）：`frontend/src/utils/investmentDisplay.ts`提供十进制字符串/BigInt的金额2位、价格/净值4位、比例百分比2位、系数4位和数量原精度展示；`portfolioValuation.ts`兼容导出比例/偏离转换，P/S/B/H页面直接复用。已是百分数的字段用formatPercent，归一比例用formatRatio/ratioNumber，仅换算一次；不回写业务输入或历史证据，不构成新的绩效内核。
