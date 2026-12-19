# 任务 03-05 公共能力候选清单

核验：2026-12-16（Asia/Shanghai），exchange-platform，`c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。按概要设计 A-07～A-12 业务身份归档，工程目录不改变模块归属。候选表示已存在的可复用实现或需要约束的提炼方向，本任务不新增服务/重构。模块索引：[A-07](A-07.md)、[A-08](A-08.md)、[A-09](A-09.md)、[A-10](A-10.md)、[A-11](A-11.md)、[A-12](A-12.md)。

| 候选 | 现有入口/使用模块 | 能力与复用限制 | 核验状态 |
|---|---|---|---|
| C-01 业务标的与范围 | MarketTargetService；A-10/11，A-12 补名称 | TargetRef 与已发布主数据对接；ALL、板块/指数、关注组、指数类别/发布方。BOARD/INDEX 用当前成分，不固定历史成员；需保留实际解析代码。[MT] [ICODE] | Java 范围 12 项通过 |
| C-02 全量 Dataset 标准行读取 | DatasetRowReader.readAll；A-07 指数浏览 | 自动翻页，逻辑字段解耦物理表；DS_INDEX_BASIC 是当前页面固定来源。上层固定 cache key 和 desc 映射问题须先明确，不能直接作为通用缓存。[DR] [MJ] [IB] | 源码核验，无本模块专属运行验证 |
| C-03 交易日期解析 | datetime_utils.resolve_trade_date；A-07/08/09 | 依赖已发布日历，未指定时 17:30 收盘口径；显式日期也先读日历、再保留输入日期，不能保证当日有数据。[TIME] | 源码核验 |
| C-04 股票快照与市场分布 | market_utils、MarketService；A-07 | 快照复用、热门、成交/资金排名；涨跌停近似，concept 复用行业分组，不能作为精确独立概念计算。[MU] [MS] | 源码核验 |
| C-05 图表与详情模型 | indicator/chart/performance/target_detail_utils；A-08/09 | 技术指标、图表、展示精度、meta。float 展示与统一分析 Decimal 有别；风险/Alpha/Beta 预留不算可用计算。[SQ] [IM] [META] [SR] | 源码核验；专属详情测试未定位 |
| C-06 当前指数成分 | IndexService.get_index_constituent_codes；A-09、A-10/11 范围 | 内部 HTTP 不分页读取全部代码；publisherCode/level 当前忽略，不等同申万详情的 L3 展开。基础关系只有当前快照语义。[ICODE] [IWEIGHT] [PI] | Java 调用侧通过；Python HTTP 本次超时未完成 |
| C-07 时间分析计划与求值 | Java MetricAnalysisService + Python MetricAnalysisService/Evaluator；A-10/11/12 | 元数据受控绑定、表达式、报告/行情采样、三态、十进制数和证据；不允许客户端提交物理表列。无单一跨库不可变版本保证。[PLAN] [PYS] [PYE] | Java 7、Python 36 项通过，HTTP/读数服务子集未完成 |
| C-08 执行上下文/异步提交 | AnalysisExecutionContextFactory、useAnalysisExecution；A-10/11/12 | 固定 request/指标显示元数据/实际范围；操作序号防迟到覆盖，失败保留上次结果。不能推及 A-08/09 页面异步安全。[EX] [UX] [TP] [IP] | Node 多数场景通过；旧排行复制用例失败 |
| C-09 同次缓存/排序/分页 | AnalysisResultCache；A-10/11/12 | Redis Hash 保存 meta 与行，排序索引引用原行；默认 1800 秒；页长至多 200；41001 明确过期，不重算。key 无用户维度。[AC] | Java 分页 11 项通过，真实 Redis 未执行 |
| C-10 执行结果快照 | AnalysisSnapshotStore、app_result；A-10/11/12 → A-13 | 仅从服务端缓存保存 V2；结果类型/queryId/viewState 摘要去重，单行写完整 JSON；VERIFIED 表示来自服务端，不证明上游数据验收或身份授权。[AS] [SQL] | Mock Mapper 保存/恢复通过；正式库未核验 |
| C-11 证据与矩阵消费 | AnalysisEvidence、ComparisonServiceImpl；A-10/11/12 → A-15 | 统一 metadata/值/序列/观察点；对比使用 displayPoints，不把输入窗口当多期。变化率是前端 Number 派生，只用于展示。[CHECK] [CJ] [CG] [NM] | 共享证据与表达式 Node 7 项通过；专属多期矩阵未覆盖 |
| C-12 完整编码导航及应用侧挂接 | useTargetNavigation、关注对话框、规则绑定、最近提醒；A-07/08/09 | 用 targetType 与完整代码区分同码股票/指数；应用关联要单独查询。市场卡片未接导航，股票首屏 watch/alerts 仍为默认占位。[INAV] [TP] [IP] [MP] [SS] | 导航单测通过，详情完整链未验证 |

## 统一跨语言契约

1. 外部 Vue 调 Java `/api/v1/analytics/...`，Java 返回 ApiResponse；详情接口多数以 Map 透传。内部 Feign DataServiceClient 的 `/api/v1/data-analytics/...` 对应 FastAPI 裸 dict/list。HTTP 方法、alias 和 path 必须以 Controller、Feign 和 FastAPI 三层代码核对；静态图谱不证明 HTTP 连通。[CLIENT] [API] [TC] [PYAPI]
2. A-10～A-12 外部只提交业务指标编码、表达式实例和范围；Java 从 app_metric/采集域 Dataset 元数据生成物理绑定、时间能力和 readRange。AppMetric/主数据归应用域，Dataset 元数据及原始/加工数据归采集和数据服务域，分析不改写源表。[PLAN] [MT] [PYS]
3. 内部 POST `/metric-analysis/evaluate` 使用 schemaVersion=2、executionId、planHash、targetType、targetCodes、effectiveAsOfTime、timezone=Asia/Shanghai、bindings、expressions、conditionGroups/groupOperator、detailLevel，可附 calendar。Java 每批最多 200 个目标、同次共用截止时间/计划摘要；Python 只允许三个 schema 和合法标识符，按 Dataset 分别查询，再按目标在内存汇合。[CLIENT] [PLAN] [PYS]
4. 两端计算版本均为 `temporal-v4-report-series`。Python 返回 Decimal 数值字符串、metadata、targets、expressionValues/inputSeries/conditionResults/observationPoints、inputFingerprint 及执行身份/完整性标记；Java 校验版本、摘要、目标与表达式对应关系和证据引用，拒绝缺失/截断不一致响应。[PYE] [CHECK] [JMA]
5. Python 区分报告期、可用/公告时间和修订标识；优先可见修订，不用前端补数。条件 TRUE/FALSE/UNKNOWN，显式空值与非法计算不同；组内实际 AND 优先于 OR，观察 ALL 不能跳过未知期间。设计顺序表述差异见 [问题清单](03-05-issues.md)。[PYS] [PYE] [LOGIC]
6. Python 设置 4 个工作槽、单次执行 60 秒、输入点 100000/响应点 10000 等限制，超限/错误拒绝，不以成功截断替代；路由将 ValueError 映射 422、执行超时映射 504。尚未验证真实服务负载和 Feign 超时的运行组合。[PYS] [PYAPI]

## 数据版本、事务及存储边界

- 详情 meta.dataVersion 是展示日期，不是 Dataset/成分的不可变版本；详情财务读取最新记录，不能套用统一分析的 asOf 可见性语义。[META] [FR] [SF]
- execution 固定实际代码、请求、显示名称及证据；planHash/计算版本/指纹有助核验，但按 Dataset/批次独立连接取数，未看到统一跨库快照或对范围历史成员的版本锁定。数据变更后按同参数重算不保证得到原结果。[PLAN] [PYS] [MT] [EX]
- 执行只写临时缓存。缓存写入与过期设置在 Redis 事务中，排序 Lua 不复活已过期 Hash；不存在客户端通过分页触发最新计算的降级路径。[AC] [SCJ] [RJ]
- 显式保存以 app_result 单行存储请求、全部结果、execution、viewState；唯一 result_id 和 DuplicateKey 冲突处理支持重复保存幂等，没有跨 Redis/MySQL 分布式事务。历史按 resultId 读取，不依赖临时 queryId。[AS] [SQL]
- 结果类型 FILTERING/RANKING/COMPARISON；筛选 viewState 保留排序与 pageSize，排行保留 pageSize，对比清空。源码中缓存 key/快照查找没有用户归属条件，不能把 VERIFIED 当作授权边界。[AS] [AC]

本清单仅记录候选与现有边界；本次验证结果、未验证事项和日志入口见 [03-05-issues.md](03-05-issues.md)。

[AC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisResultCache.java#L29

[API]: ../../../../data-server/app/api/v1/analytics/analytics_api.py#L19

[AS]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java#L35

[CG]: ../../../../frontend/src/views/appconfig/ranking/compare.vue#L608

[CHECK]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java#L468

[CJ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ComparisonServiceImpl.java#L60

[CLIENT]: ../../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java#L24

[DR]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/masterdata/DatasetRowReader.java#L39

[EX]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisExecutionContextFactory.java#L25

[FR]: ../../../../data-server/app/repository/finance_data_repo.py#L63

[IB]: ../../../../frontend/src/views/appdisplay/marketoverview/IndexBasicExplorer.vue#L323

[ICODE]: ../../../../data-server/app/service/analytics/index_service.py#L82

[IM]: ../../../../data-server/app/service/analytics/index_service.py#L148

[INAV]: ../../../../frontend/src/utils/useTargetNavigation.ts#L50

[IP]: ../../../../frontend/src/views/appdisplay/indexdetail/IndexDetailPage.vue#L82

[IWEIGHT]: ../../../../data-server/app/service/analytics/index_service.py#L435

[JMA]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java#L86

[LOGIC]: ../../../../data-server/app/service/analytics/expression_evaluator.py#L1111

[META]: ../../../../data-server/app/utils/target_detail_utils.py#L414

[MJ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MarketOverviewServiceImpl.java#L35

[MP]: ../../../../frontend/src/views/appdisplay/marketoverview/MarketOverviewPage.vue#L1

[MS]: ../../../../data-server/app/service/analytics/market_service.py#L60

[MT]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MarketTargetService.java#L60

[MU]: ../../../../data-server/app/utils/market_utils.py#L241

[NM]: ../../../../frontend/tests/temporal-metric.test.cjs#L1

[PI]: ../../../../data-server/tests/test_index_constituent_codes_api.py#L15

[PLAN]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java#L320

[PYAPI]: ../../../../data-server/app/api/v1/metric_analysis_api.py#L12

[PYE]: ../../../../data-server/app/service/analytics/expression_evaluator.py#L22

[PYS]: ../../../../data-server/app/service/analytics/metric_analysis_service.py#L47

[RJ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/RankingServiceImpl.java#L60

[SCJ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java#L69

[SF]: ../../../../data-server/app/service/analytics/stock_service.py#L361

[SQ]: ../../../../data-server/app/service/analytics/stock_service.py#L148

[SQL]: ../../../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V2__application_display_management.sql#L1

[SR]: ../../../../data-server/app/utils/indicator_utils.py#L446

[SS]: ../../../../data-server/app/service/analytics/stock_service.py#L67

[TC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/WatchTargetController.java#L102

[TIME]: ../../../../data-server/app/utils/datetime_utils.py#L75

[TP]: ../../../../frontend/src/views/appdisplay/targetdetail/TargetDetailPage.vue#L1

[UX]: ../../../../frontend/src/utils/useAnalysisExecution.ts#L27
