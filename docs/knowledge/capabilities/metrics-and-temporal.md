# 指标、时间表达式与筛选排行

基线及验证口径见 [INDEX](INDEX.md)。共同原则是前端提交业务表达式，Java 绑定并冻结可信来源与能力，Python 按计划读取和计算；下游业务消费同次返回的值与证据，不再各自实现一份窗口算法。S/B 的数据执行沿用该边界：策略不能直连数据库或 Tushare，Java 不把大批明细绕回自身解析。

<a id="cap-06"></a>
## CAP-06：指标定义、单位和时间能力

- **语义与归属**：A-03 保存业务指标到 Dataset/标准字段的引用，解析类型、单位倍率、聚合与采样能力。资产类别声明和指标字段类型是两个维度。
- **实际入口**：[AppMetricServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AppMetricServiceImpl.java)、[MetricUnitPolicy](../../../backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/support/MetricUnitPolicy.java)、[MetricAggregationPolicy](../../../backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/support/MetricAggregationPolicy.java)、[MetricCapabilityResolver](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricCapabilityResolver.java)。
- **已有调用方**：指标维护/选择，规则条件，筛选/排行/对比统一分析计划；前端表达式编辑器消费 capabilities。
- **输入输出**：AppMetric + MetricDatasetExecutionView→dataType、semanticType、methods、geometricModes、inputScale、outputUnit、displayUnit/displayScale、periods/reportTypes/defaultPeriod 等只读能力；temporal() 将逻辑时间字段映射到物理 period/available/version 列。
- **关键约束**：来源字段类型从 Dataset 获取；单位用 CNY、PERCENT、RATIO 等协议编码，不将展示 `%` 当源单位编码。输入倍率以十进制字符串传递，PERCENT 源值×0.01 进入比例计算，展示转换与常量必须一致。FINANCIAL 的报告类型与可用时间控制采样；财务 Dataset 的 `availableTimeColumn` 统一绑定 `ann_date`，按该日 `00:00:00` 可见，不能使用次日零点或报告期末；缺少时间映射或不支持的周期拒绝，不任意扩大能力。指标主档是当前配置，不是不可变指标版本仓库。
- **对应测试**：[MetricAnalysisServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java) 的 coarsePolicyAndRightDependenciesAreCollected/能力拒绝等；[DatasetTemporalMetadataTest](../../../backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java)；[temporal-metric.test.cjs](../../../frontend/tests/temporal-metric.test.cjs)；[dataset-metric-metadata.test.cjs](../../../frontend/tests/dataset-metric-metadata.test.cjs)。其中不是所有文件均为策略发布语义测试。
D3/G4增量：A所属`StrategyMetricController → StrategyMetricServiceImpl`新增只读定义解析，`StrategyMetricClient`供S消费，复用上述单位/类型/时间能力与M受控绑定，不依赖A-server内部Service。S按[固定版本契约](../../contracts/strategy-version-v1.md)保存当次定义/来源描述；A/M复读比较是乐观复核，不是不可变指标仓库或分布式快照。条件按[确认决定](../../decisions/2026-12-24-condition-precedence.md)先AND再OR，既有内核与旧配置原义保持。

- **后续场景与建议**：S-02/03 的指标引用、S-05/B-02 时点计算依赖**直接复用**现有解析；发布版本固化完整依赖、增加资产/周期做**兼容扩展**。**不应复用**当前指标编码作为完整历史计算版本保证。

<a id="cap-07"></a>
## CAP-07：可信分析计划与统一表达式求值

| 要素 | 当前事实 |
| --- | --- |
| 语义与归属 | Java 的 A/support 编译并冻结计划、复核响应；Python 按计划受控读取与有限表达式计算。不是账户或业务结果提交服务 |
| Java 入口 | [MetricValueQueryServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java) → [MetricAnalysisService](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java) 的 compileDefinition/evaluate → [DataServiceClient.evaluateMetricAnalysis](../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java) |
| Python 入口 | [metric_analysis_api](../../../data-server/app/api/v1/metric_analysis_api.py) → [MetricAnalysisService](../../../data-server/app/service/analytics/metric_analysis_service.py) → [Evaluator](../../../data-server/app/service/analytics/expression_evaluator.py)；请求模型见 [metric_analysis.py](../../../data-server/app/schemas/analytics/metric_analysis.py) |
| 已有调用方 | A-10 ScreeningServiceImpl、A-11 RankingServiceImpl、A-12 ComparisonServiceImpl、提醒/标签评估和指标值查询 |
| 外部输入 | 资产类型、完整目标代码、指标表达式/条件组、groupOperator、asOfTime、schemaVersion=2、detailLevel；不接受外部表列/SQL |
| 内部输入 | executionId、planHash、effectiveAsOfTime、timezone=Asia/Shanghai、可信 bindings/readRange/单位能力、expressions/conditionGroups、可选 calendar |
| 输出 | metadata、各 target 的 expressionValues/inputSeries/conditionResults/observationPoints、三态结论、inputFingerprint，以及执行身份和 calculationVersion；数值用 Decimal 字符串 |
| 对应测试 | [MetricAnalysisServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java)；[test_metric_analysis_service.py](../../../data-server/tests/test_metric_analysis_service.py)；[test_expression_evaluator.py](../../../data-server/tests/test_expression_evaluator.py)；[test_metric_analysis_api.py](../../../data-server/tests/test_metric_analysis_api.py)；[test_converged_analysis.py](../../../data-server/tests/test_converged_analysis.py)。包含替身 DB/路由/真实 Evaluator 等不同层次，未在本次重跑 |

关键使用约束：

1. 两端版本为 `temporal-v4-report-series`；Java 每批至多 200 个目标，同次固定截止时间、计划及执行身份。Java 验证 schemaVersion、planHash、计算版本、目标/表达式完整性和证据引用；不能只检查 HTTP 200。
2. Python 按 Dataset 独立查询，在内存按目标汇合；不是任意跨表 SQL 引擎，也不是通过 DatasetReadService 代理。schema 白名单和合法标识符必须保持，映射由受信服务构造。Tushare 只能由 Python `ts_provider` 获取。
3. 财务按报告期、公告/可用时间、修订标识选择可见记录；公告日字段对应的 `00:00:00` 即可见边界，不使用次日零点。UNKNOWN、空值、非法计算、零/false 语义不同，不能统一补零。条件组实际 AND 优先于 OR；新业务若需要其他逻辑必须显式定义协议，不能根据旧文字顺序自行改算。
4. 当前配置：4 个异步工作槽、执行超时 60 秒、输入点上限 100000、响应点上限 10000；超限失败而非成功截断。它们是代码限额，不是吞吐或容量验收结果，Feign/部署超时需集成验证。
5. planHash 和 inputFingerprint 用于计划/输入一致性核验，不代表多 Dataset、跨批读取处于同一数据库快照；也不固定指标主档、历史范围或源数据内容。重新计算不保证恢复原结果。

**S-05首用**：[统一Runner](../modules/S/S-05.md)直接复用reader/Evaluator、单位及日历，S固定原发布binding后编译完整目标批次，不重复窗口计算。S财务计划仅对ann_date绑定设置当天零点可见，未改A其他调用者的date-only默认行为；具体限制及真实隔离SQL证据见[任务](../../development/tasks/S/TASK-S-05-001.md#verification)，不提升A全历史/生产覆盖结论。

**后续场景与建议**：S-05 四阶段中的条件/指标分析、B-02 历史指标计算**直接复用**上述内核及可信绑定；新增聚合方法、环境时钟/历史数据水位和冻结依赖做**兼容扩展**并双端验证。策略生命周期、决策、预算合并、账户提交不能借调用 evaluate 获得，必须按归属建设。**不应复用**任意 Python 执行入口替代有限表达式协议。

<a id="cap-08"></a>
## CAP-08：时间表达式、报告轴与已发布交易日历

- **语义与归属**：CAP-07 的时间计算子能力；区分观测时点、来源可用时间、采样周期、聚合窗口与观察窗口。日历事实由 A 主数据维护，Python/Java 消费。
- **实际入口**：Java [MetricAnalysisService](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java) 的 validateWindow、日历/readRange 编译；Python [Evaluator](../../../data-server/app/service/analytics/expression_evaluator.py) 的 load_sources/series/evaluate_compiled、[datetime_utils](../../../data-server/app/utils/datetime_utils.py) 的 validate_calendar/resolve_trade_date/get_previous_trade_date；前端表达式类型与组件见 [CAP-22](engineering-and-frontend.md#cap-22)。
- **已有调用方**：统一分析的筛选/排行/对比/提醒/标签；股票、指数、市场详情使用 resolve_trade_date；采集调度的 cron 不属于这套时间表达式。
- **输入输出**：samplePeriod、aggregation、financial、observation 等结构加 asOf/calendar/来源可见记录→按轴对齐的原值、聚合值、条件及证据；日历读取 cal_date/is_open/pretrade_date，缺失或前一交易日链不合法则失败。
- **关键约束**：CALENDAR/TRADE_BAR/REPORT_PERIOD 不能互换。财务按能力声明的报告类型与年度轴取样，公告日当天 `00:00:00` 起可见，不拼装旧连续季度轴；严格观察 ALL 不能跳过未知期间。详情 resolve_trade_date 未指定日期用 17:30 收盘就绪口径，显式日期保持原义但仍先查日历；它不是 09:15 配置生效窗口，也不保证该日有行情。日历发布与校验不能替代历史成分、公司行为及价格就绪事实。
- **对应测试**：[MetricAnalysisCalendarTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisCalendarTest.java)、[TradeCalendarMasterDataTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TradeCalendarMasterDataTest.java)、[test_expression_evaluator.py](../../../data-server/tests/test_expression_evaluator.py)、[test_metric_analysis_service.py](../../../data-server/tests/test_metric_analysis_service.py)。这些覆盖窗口、修订、日历及可见性，不覆盖 planned 的 09:15 生效/成交闭环。
- **后续场景与建议**：S 条件与 B 预热/历史指标沿 CAP-07 **直接复用**；P-03及H历史已有下述实际消费，B-02多日编排及长区间分段已在D6首用，独立明示范围验证见[REV-011](../../development/tasks/integration/TASK-REV-011.md#verification)。**不应复用**工作日 cron、当前日期默认值或详情 17:30 判定替代历史逻辑时钟；所选样本不证明全历史日历内容覆盖。


- **P-03首次消费增量（TASK-P-03-001）**：research的`PublishedTradingCalendar`复用已发布日历HTTP查询，新增无状态`TradingDayWindow`取严格晚于受信提交时间的首个交易日09:15；分页/缺日/前交易日链拒绝，归档截止复用日历。规则、P→真实A生产查询切片/MySQL及配置事务证据见[任务§12](../../development/tasks/P/TASK-P-03-001.md#verification)和[配置契约](../../contracts/portfolio-configuration.md)。A/Python时间表达式及17:30详情口径未修改；该局部实现没有升级为跨域统一运行服务，不证明H成交/权益或G4估值已验证。
- **H历史消费（D4/G4～G5）**：H直接复用PublishedTradingCalendar/TradingDayWindow及原权益/成交同步，不复制日历；新采用/新委托严格下一09:15，原已采用方案经H原事实校验在生效窗口执行。精确09:15/休市、权益先于数量方案、真实成交与下一实际状态证据见[REV-004](../../development/tasks/integration/TASK-REV-004.md#verification)及[H契约](../../contracts/h-historical-execution-v1.md)。370自然日查找窗口、缺日/来源拒绝及显式fixture边界保持，不证明完整B或全历史覆盖。

<a id="cap-09"></a>
## CAP-09：筛选、排行与多目标对比

| 要素 | 当前事实 |
| --- | --- |
| 业务语义/归属 | A-10～12 将范围、有限表达式、统一求值编排为交互分析结果 |
| 实现入口 | [ScreeningServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java)、[RankingServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/RankingServiceImpl.java)、[ComparisonServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ComparisonServiceImpl.java) 的 execute/saveResult/getSavedResult；筛选和排行另有 getResultPage |
| 已有调用方 | 前端筛选 filtering.vue、排行 ranking/index.vue、对比 ranking/compare.vue；历史抽屉及保存能力消费同次结果 |
| 输入输出 | 业务范围/指标表达式/条件/时点、排行多键与 TopN、对比目标及展示点→queryId、execution、total、rows 或对比矩阵；后续页读取缓存，不触发重算 |
| 关键约束与规则 | 筛选只保留 groupTruth=TRUE；排行前置条件与排序表达式同计划，缺失值始终靠后，多键按请求优先级，最终编码 ASC 破并列；TopN 默认 50，正值先裁剪，再生成全局序号。对比 displayPoints 是输出观察点，不把输入聚合窗口误当多期展示 |
| 对应测试 | [ScreeningConditionTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/ScreeningConditionTest.java)、[AnalysisResultPaginationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultPaginationTest.java)、[filtering.test.cjs](../../../frontend/tests/filtering.test.cjs)、[analysis-pagination.test.cjs](../../../frontend/tests/analysis-pagination.test.cjs)、[analysis-execution.test.cjs](../../../frontend/tests/analysis-execution.test.cjs)；专属多期矩阵及真实部署仍有旧验证缺口 |

**后续场景与建议**：投资研究页面交互可**直接复用**这些服务及 [缓存/快照](execution-and-lifecycle.md#cap-18)；S-03/05 选择标的优先复用统一求值与确定排序语义，若调用分析业务接口需**兼容扩展**完整输出、指定 TopN/实际代码和无页面裁剪的契约。已有证据只确认上述前端是消费者，未将规划策略列为已接入。

**不应复用**某一页/默认 Top50 作为策略完整候选集；也不能用 `queryId` 的暂存结果替代已发布策略依赖。B 的历史结果对比应比较 B 保存的原结果，不能重新执行 A 当前市场对比来恢复回测结果。
