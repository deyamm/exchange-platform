# 指标、时间表达式、筛选排行与详情计算

核验日期：2026-12-16（Asia/Shanghai）；代码基线 `master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。复用建议基于当前源码；测试存在、前期运行与本次运行分别说明，汇总见[验证记录](../../bootstrap/REUSE_GAP_ANALYSIS.md#validation)。

<a id="cap-05"></a>
## CAP-05 指标能力、表达式与统一求值

- **能力名称与业务语义：** 将应用指标、时间表达式和条件编译为可信计划，在 Python 中按统一单位、采样、聚合、财务口径和三态逻辑求值。
- **当前实现入口：** [MetricValueQueryServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java) 的 temporalCapabilities/evaluate/queryMetricValues；[MetricAnalysisService](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java) 的 compileDefinition/evaluate；[MetricCapabilityResolver](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricCapabilityResolver.java)；[MetricUnitPolicy](../../../backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/support/MetricUnitPolicy.java)、[MetricAggregationPolicy](../../../backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/support/MetricAggregationPolicy.java)；Python [service/analytics/metric_analysis_service.py](../../../data-server/app/service/analytics/metric_analysis_service.py)、[service/analytics/expression_evaluator.py](../../../data-server/app/service/analytics/expression_evaluator.py)、[schemas/analytics/metric_analysis.py](../../../data-server/app/schemas/analytics/metric_analysis.py)。
- **归属：** A-03 配置、A-05/A-06 条件计算与 A-10～A-12 共享支持层，Python 计算服务；当前不是独立部署的通用计算产品。
- **已有调用方：** MetricValueQueryService → Java MetricAnalysisService → DataServiceClient.evaluateMetricAnalysis → Python 路由/服务/Evaluator；筛选、排行、对比、提醒批次和标签规则消费它。Java 两跳到 Feign 的 trace 已确认，跨语言 HTTP 路径另以源码核对。
- **输入输出与约束：** Java 输入 target type/codes、Definition（表达式/条件组）、groupOperator、asOf、schemaVersion=2、detailLevel。内部计划含 executionId/planHash/Asia/Shanghai/bindings/readRange/calendar；Python 输出 complete/truncated、metadata、各 target 的 expressionValues/inputSeries/conditionResults/observationPoints/inputFingerprint。数值为 Decimal 字符串，计算版本 `temporal-v4-report-series`，Java 校验身份、版本、目标和证据引用。支持 NONE/AVG/SUM/MIN/MAX/GEO_AVG/CGR，按来源能力拒绝不合法类型/周期；CGR 的 N 区间需要 N+1 点。百分比归一为比例，来源单位编码按 inputScale 换算，displayScale 只服务展示。组内 AND 优先于 OR，UNKNOWN 不视为 TRUE。Java 每批 200 目标/最多 200 指标依赖；Python 4 个槽、执行体 60 秒、输入点 100000/响应点 10000 等边界；不保证服务等待/端到端总耗时或跨 Dataset 同一数据库快照。FULL/AUTO 才可能保留完整序列，超限拒绝，不以成功截断替代。
- **对应测试：** [MetricAnalysisServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java)有 7 项身份/分批/完整性/单位等场景；[test_expression_evaluator](../../../data-server/tests/test_expression_evaluator.py)20 项和 [test_converged_analysis](../../../data-server/tests/test_converged_analysis.py)16 项覆盖三态、可见修订、报告/当季口径、采样及公式，本次 36 项通过；[test_metric_analysis_service](../../../data-server/tests/test_metric_analysis_service.py)、[test_metric_analysis_api](../../../data-server/tests/test_metric_analysis_api.py)有服务/HTTP 测试，前期超时未完成，本次未执行；[temporal-metric.test](../../../frontend/tests/temporal-metric.test.cjs)覆盖前端契约。
- **后续场景：** S-04 选股/择时/仓位及退出条件，P-03 候选计算，B-02 各逻辑决策时点统一求值。它不直接提供权重分配、成交或账户绩效。
- **复用建议：** **直接复用**统一 DSL、能力策略、受控计划和求值内核；新增能力做**兼容扩展**并同步两端版本/测试。不能复用为自动可重放的数据内容版本保证；新策略 SDK 和完整结果入口仍需设计实现。

<a id="cap-06"></a>
## CAP-06 时间窗口、交易日历与调度表达

- **能力名称与业务语义：** 明确报告期、数据可见时间、修订、观察轴、交易日和调度日期，避免日期字段混用。
- **当前实现入口：** Java [MetricAnalysisService](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java) 的 CalendarWindow/sourceRange/snapshot；[utils/datetime_utils.py](../../../data-server/app/utils/datetime_utils.py) 的 resolve_trade_date/validate_calendar；Evaluator 的窗口和可见性处理；M [ExecutionSchedulerJob](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/scheduler/ExecutionSchedulerJob.java)、[MasterDataTokenResolver](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/MasterDataTokenResolver.java) 的日期/MASTER 参数解析；前端 [utils/schedule.ts](../../../frontend/src/utils/schedule.ts)。
- **归属：** A 统一时间分析/详情支持，M-05 调度参数支持，主数据日历技术层；这些入口的时间语义不同。
- **已有调用方：** Java 分批前统一生成 readRange 和 calendar；Python 按已发布日历验证缺日/重复/前交易日链；股票/指数详情通过 resolve_trade_date 选择默认展示日；M 调度页生成 cron、Job 展开日期参数。
- **输入输出与约束：** 表达式/截止时间 → 读取边界和日历快照；日历行 cal_date/is_open/pretrade_date → 合法交易日期；调度表单 → 六字段 cron。统一分析固定一次有效 asOf；财务可见时间与报告期分开。详情无日期时使用当前日历和 17:30 口径，显式日期虽先读日历仍原样返回，不能保证该日有行情。MON-FRI 只是工作日 cron，不含节假日；字段步进不等于连续时间间隔。M 的 fireDate 与 prev/nextDate 基准不同，MASTER 展开的是当前主数据，值未回写快照。历史策略必须使用逻辑时钟，不能调用当前时间兜底代替历史事件。
- **对应测试：** [MetricAnalysisCalendarTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisCalendarTest.java)和 CAP-05 Python 两组数值测试覆盖日历链、周/月边界、预热和财务披露；未发现独立 cron/MASTER/历史调度恢复测试，本次未跑 Java 日历/详情 HTTP。
- **后续场景：** B-02 历史时钟、S-06 日常决策触发、H-03 成交时点、H-06 估值时点和 P-06 绩效采样。成交必须晚于信号可见时间，现有日历不能自动提供成交模型。
- **复用建议：** 时间表达式/日历验证**直接复用**；历史日历版本、历史事件推进和停牌/交易规则**兼容扩展**。`schedule.ts` 和 M 日期占位符**仅参考设计**用于新运行调度，不能作为回测金融时钟。

<a id="cap-07"></a>
## CAP-07 条件筛选、多键排行与标的对比

- **能力名称与业务语义：** 对同次指标分析结果进行条件命中、多键稳定排序/Top-N、全局 rank 和按观察期组织对比矩阵。
- **当前实现入口：** [ScreeningServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java)、[RankingServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/RankingServiceImpl.java)、[ComparisonServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ComparisonServiceImpl.java) 的 execute/getResultPage/saveResult/getSavedResult；对应 Controller 为同名业务 Controller，前端 API 为 [api/screeningApi.ts](../../../frontend/src/api/screeningApi.ts)、[api/rankingApi.ts](../../../frontend/src/api/rankingApi.ts)、[api/comparisonApi.ts](../../../frontend/src/api/comparisonApi.ts)。
- **归属：** A-10 条件筛选、A-11 指标排行、A-12 标的对比。当前筛选和排序在 Java，Python 负责底层表达式求值；planned 所述 Python 公共筛选排行层不是现有独立 SDK。
- **已有调用方：** filtering/filtering.vue、ranking/index.vue、ranking/compare.vue；共享 CAP-03、CAP-05、CAP-08，历史回看由 A-13 消费。未发现投资策略或回测调用方。
- **输入输出与约束：** 输入目标范围/代码、V2 表达式/条件、asOf；筛选返回 TRUE 命中行；排序仅允许本次表达式 id、ASC/DESC；排行按规则顺序多键排序，代码作最终并列键、空值后置、Top-N 后 rank=i+1；它不是加权评分或仓位算法。对比按 displayPoints 生成矩阵，不将输入窗口当多个显示期。页面输出 queryId/execution、rows/矩阵和证据，页长≤200；UNKNOWN 不入选。持久回看读取原快照，分页不能重新计算。
- **对应测试：** [AnalysisResultPaginationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultPaginationTest.java)11 项覆盖排序合法性/过期/Top-N/全局 rank/快照；[MarketTargetServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MarketTargetServiceTest.java)覆盖三业务入口完整范围；前端 [analysis-pagination.test](../../../frontend/tests/analysis-pagination.test.cjs)前期 12 通过/1 旧 copyRule 失败，[market-target.test](../../../frontend/tests/market-target.test.cjs)前期含旧对比契约失败。专属多期对比矩阵完整链未充分覆盖。
- **后续场景：** S-04 标的选择阶段、P-03 组合构建和 B-02 历史选择采用相同条件/排序口径；B-06/P-06～08 可参考矩阵组织，但输入必须来自对应保存的业务结果。
- **复用建议：** 表达式和稳定排序口径**直接复用**；为策略增加完整结果/证据适配是**兼容扩展**，当前尚无该适配。**不应复用**页面分页/临时 queryId 作为策略输入或把当前对比当历史比较；没有现成权重/相关性/归因计算。

<a id="cap-12"></a>
## CAP-12 详情技术指标、图表与区间表现工具

- **能力名称与业务语义：** 把单标的历史行情转成技术指标、图表和区间展示统计，提供区别于 CAP-05 的详情计算链。
- **当前实现入口：** [utils/indicator_utils.py](../../../data-server/app/utils/indicator_utils.py) 的 calculate_technical_indicator_rows、MA/EMA/MACD 等；[utils/chart_utils.py](../../../data-server/app/utils/chart_utils.py) 的 build_technical_charts；[utils/performance_utils.py](../../../data-server/app/utils/performance_utils.py) 的 build_index_range_performance、annualized_volatility_from_pct、max_drawdown_from_rows；前端 [components/common/TargetEcharts.vue](../../../frontend/src/components/common/TargetEcharts.vue)。
- **归属：** A-08/A-09 详情和 Python 展示工具层，非组合/账户统一绩效服务。
- **已有调用方：** StockService、IndexService 及行情/技术图表标签页；GitNexus query/context 定位技术指标流程和指数表现消费者，源码 import/call 交叉核对。
- **输入输出与约束：** 行情行/指标参数 → 带技术指标的行、图表数据及百分数统计，使用 float、展示精度和默认 252 年化。build_index_range_performance 内部升序整理，但 max_drawdown_from_rows 单独调用按输入顺序扫描，需调用方先统一顺序。价格区间收益没有外部现金流分段、账户估值和费用口径；风险等级及 alpha/beta 为占位入口，不能视为有效计算。不得把这里的百分数直接混用 CAP-05 的归一比例。
- **对应测试：** 当前测试目录未定位详情技术指标/绩效工具专属套件；CAP-05 表达式测试不覆盖这些函数。使用前需以排序、负/缺失价格、停牌、样本长度和指标公式验证，本次只核验源码。
- **后续场景：** P-06、B-04、H-07 可参考图表与公式组织；S-04 如要使用技术指标需显式纳入受控指标绑定和预热规则，不能把详情页面输出直接接策略。
- **复用建议：** 图表展示在契约吻合时**直接复用**；组合/账户绩效**仅参考设计**，占位风险/alpha/beta **不应复用**为已实现指标。新绩效内核必须按 planned §13 的资金流、基准、样本和版本契约验收。

证据延伸：[A-03](../modules/A/A-03.md)、[A-08](../modules/A/A-08.md)、[A-09](../modules/A/A-09.md)、[A-10～12 候选](../modules/A/03-05-common-capabilities.md)。
