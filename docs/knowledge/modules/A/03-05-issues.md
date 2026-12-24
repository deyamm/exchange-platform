# 任务 03-05 遗留问题与验证记录

核验日期：2026-12-16（Asia/Shanghai）。代码基线 master，`c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。设计输入为 baseline/existing 中概要设计 V1.3、需求 V1.1，并核对 bootstrap 的工程基线、清单和代码智能说明；bootstrap 原核验提交较旧，本文结论以当前实际代码为准。

状态用语：“已实现”表示已定位实际链路，只有标明测试结果的场景获得运行验证；“部分实现”存在明确占位或约束；“未实现”有空入口/未接交互证据；“尚未验证”保留运行/覆盖的不确定性，不作为缺陷定论。六模块见 [A-07](A-07.md)、[A-08](A-08.md)、[A-09](A-09.md)、[A-10](A-10.md)、[A-11](A-11.md)、[A-12](A-12.md)。

## 遗留问题清单

| 编号 | 模块/性质 | 事实、证据与后续核验点 |
|---|---|---|
| I-01 | A-07；部分/未实现 | coreIndustryIndexList 固定空；concept 使用 industry 分组；watch-targets/overview 返回 null。不能按页面标题认定概念/行业与自选概览已完整交付。[MS] [MU] [MC] |
| I-02 | A-07；交互缺口 | 数据说明/刷新行情无绑定，概览卡片/热门行未接详情导航；指数浏览仅提供加自选、没有详情入口，未满足 FR-07 导航要求。市场核心概览区空白；错误只 console 输出，部分缺失格式化为 0。[MP] [IB] |
| I-03 | A-07；复用风险 | getIndexBasic 缓存 key 固定 indexBasic，未含 Dataset 编码；请求 desc 而映射 description。需以后验证多来源缓存隔离与描述字段，当前未运行复现。[MJ] |
| I-04 | A-07；近似口径 | 涨跌停按 ±9.8%，热门为快照规则打分、sectorName 沿用行业；不能解释为交易制度精确计数或独立概念资金模型。[MS] [MU] |
| I-05 | A-08；部分实现 | Python watch 默认 NONE、alerts/events 空数组；页面虽可写关注/绑定规则/查最近提醒，首屏未聚合实际关注、规则和标签来源。[SS] [WATCH] [TP] |
| I-06 | A-08；部分/时点限制 | 风险固定 MEDIUM、Alpha/Beta/相关性返回 None；四表取最新记录，无 tradeDate/公告截止过滤，明细按当前自然年回溯。历史行情不能代表当时可见的财务。[SR] [SF] [FR] |
| I-07 | A-08/09；尚未验证 | 未定位详情专属自动化测试；复权、估值通道、行业权重、日期联动、实际单位/数据完整性未运行验证。股票/指数页面没有分析页的统一操作序号，快速切换迟到响应风险未复现。[TP] [IP] [UX] |
| I-08 | A-09；契约不一致 | Java 指数详情/行情/成分/成分页的 tradeDate 为必传，前端 API 和 Python 声明可选。漏传的 Java 请求会被参数校验拒绝；页面空串传输/无行情下链路尚未实测。成分概览 page/pageSize 参数未用于服务调用。[TC] [IA] [API] |
| I-09 | A-09；分页/缓存限制 | Java Page 只设置 records 不设置 total；页面依赖初次 totalCount。Redis 成分 List 未设 TTL；空结果不形成存在标记，分页可反复建缓存；页长未上限约束。[TJ] [IC] [ICON] [ICACHE] |
| I-10 | A-09/10/11；范围版本差异 | 普通成分查询不按日期；申万详情 L1/L2 可展开 L3，而全量代码接口直接读指定指数，忽略 publisher/level。按 asOfTime 求指标不固定历史成员，代码注释的历史承诺不可替代实际 SQL。[BR] [ICODE] [IWEIGHT] [MT] |
| I-11 | A-10/11；业务语义差异 | 2026-12-24用户确认先AND再OR，A概要§6.5.3已按[正式决定](../../../decisions/2026-12-24-condition-precedence.md)同步；反例A=TRUE、B=C=FALSE时A OR B AND C为TRUE。既有算法/旧配置不迁移、历史结果不重算；双端回归及ISSUE-010结论见[TASK-S-03-002](../../../development/tasks/S/TASK-S-03-002.md#verification)。[D] [LOGIC] |
| I-12 | A-11；测试契约不一致 | analysis-pagination 第 366 行用例调用 copyRule，当前页面无该函数/复制动作；连带 execution/filtering 导入该用例失败。记录既有失败，不据此宣称核心排序失败。[NP] [RP] [NE] [NF] |
| I-13 | A-12；测试契约不一致 | market-target 第 93 行用例向 addTarget 传对象；当前 addTarget 无参并从 searchTarget.value 读取，期望添加记录实际为空。需未来适配夹具后核验实际交互。[NT] [CP] |
| I-14 | A-12；身份/精度限制 | 后端未逐个确认证券代码实际类型与存在性；名称找不到回退编码。变化率在前端用 Number，不能继承 Decimal 字符串的高精度保证。[CJ] [CV] [CG] |
| I-15 | A-10～12；快照/隔离限制 | 同次计划和 evidence 不等于跨库一致读事务或不可变输入版本；缓存/快照无用户维度；VERIFIED 不是授权或来源验收。真实 Redis/MySQL、并发修改与大结果容量尚未验证。[PLAN] [PYS] [AC] [AS] |
| I-16 | 共用；Python 验证未完成 | IndexConstituentCodesApiTest 首项及 ServiceTest 首项分别在 45 秒限制内无结果；退出 124，没有断言失败/通过结论。原因未定位，未擅自修改测试或业务代码。[PI] [PS] |
| I-17 | 文档交接 | docs/ 仍被 Git 忽略，新知识文件不会自动进入 Git。现有三份计划删除是任务前状态，保持原样；后续窗口需从此工作区读取，跨机器共享另定策略。 |

## GitNexus 过程与证据边界

使用 [gitnexus-exploring 技能](</home/deyam/.agents/skills/gitnexus-exploring/SKILL.md>)。HTTP MCP list_repos 完整一页只有 exchange-platform，绑定该仓库并读取 repository context；Docker wrapper status --json 报 up-to-date、contentDrift=current、runnerIdentity=current，索引时间 2026-12-15T10:50:25.698Z、提交与本次 HEAD 相同，未启动索引写入器。

query 定位市场/详情和筛选/排行/对比及 Python 统一分析；context 核对 MarketOverviewServiceImpl、WatchTargetServiceImpl、StockService、IndexService、ScreeningServiceImpl、RankingServiceImpl、ComparisonServiceImpl。部分 query definitions 出现 fullSymbol/server.port 这样的非正常 File 条目，class context 存在异常关联，长结果有截断；这些不作为业务依赖证明。

trace 确认 `ScreeningServiceImpl.execute → MetricValueQueryServiceImpl.evaluate → MetricAnalysisService.evaluate → DataServiceClient.evaluateMetricAnalysis`（3 条 CALLS）和 `WatchTargetController.getTargetQuoteDetail → WatchTargetServiceImpl.getTargetQuoteDetail → DataServiceClient.getTargetQuoteDetail`（2 条 CALLS）。跨 HTTP 的 Python 路由、依赖注入、SQL 及返回结构逐一读实际源码确认；未把静态调用边当作完整业务/运行链。[SCJ] [ME] [PLAN] [CLIENT] [TC] [TJ] [API] [PYS]

本任务无业务符号编辑或接口重构，未执行变更 impact；收尾 detect_changes 记录见文末。图谱与测试各有边界，不能相互替代。

## 测试环境及实际结果

运行环境：Node.js v22.22.2、OpenJDK 17.0.15、Maven 3.9.15、Conda Python 3.11.15。

代码复制到 `/tmp/task03-05-verification/backend` 和 `data-server`，排除 target/字节码；前端读取当前工作区已有依赖。Java/Maven 离线运行，显式指定已有 Conda Python 3.11；未启动正式服务、执行迁移、连接正式数据库/Redis/第三方源，未安装依赖、修改业务/测试文件。Java 使用 Mock Redis/Mapper/Feign、真实 Python Evaluator 夹具；Python 读取服务测试使用替身连接，API 使用 TestClient；Node 是 TS/Vue 脚本与依赖替身，不是完整浏览器。[JFIX] [JPG] [JMA] [PI] [PS] [NP]

日志目录 `/tmp/task03-05-verification/` 仅是本机复查入口，不属于长期交付；实际结果固化如下：

| 命令/文件 | 本次结果 | 日志 |
|---|---|---|
| Maven AnalysisResultPaginationTest、MarketTargetServiceTest、MetricAnalysisServiceTest | 11+12+7=30 项通过，无失败/错误/跳过，退出 0 | java-analysis.log |
| Python test_expression_evaluator、test_converged_analysis | 20+16=36 项通过，退出 0 | python-expression.log |
| node analysis-pagination.test.cjs | 13 项：12 通过、1 失败，退出 1；copyRule 缺失 | node-pagination.log |
| node analysis-execution.test.cjs | 38 项：37 通过、1 失败，退出 1；含导入 pagination 的 13 项，失败同上 | node-execution.log |
| node filtering.test.cjs | 20 项：19 通过、1 失败，退出 1；含导入 pagination 的 13 项，失败同上 | node-filtering.log |
| node market-target.test.cjs | 5 项：4 通过、1 失败，退出 1；对比旧添加契约 | node-target.log |
| node temporal-metric.test.cjs | 7 项全过，退出 0 | node-temporal.log |
| Python index_constituent_codes_api + metric_analysis_api + metric_analysis_service 组合 | 停在 IndexConstituentCodesApiTest 首项，45 秒 timeout，退出 124；后续模块未运行 | python-api.log |
| Python metric_analysis_service 单独执行 | 停在 test_decimal_results_identity_and_missing_target_preserved，45 秒 timeout，退出 124 | python-service.log |

最初一次 node --test 对五个文件只给出 1 文件通过/4 文件失败（node-analysis.log）；随后直接 node 逐文件执行取得上面的逐用例结果。重复导入用例不可相加为独立覆盖数。没有把 bootstrap/03-04 历史结果当作本次通过结果。

可复现命令（工作目录为临时副本 backend）：

```sh
mvn -o -B -ntp -pl data-analytics/data-analytics-server -am   -Danalytics.python=/home/deyam/anaconda3/envs/py311/bin/python   -Dtest=AnalysisResultPaginationTest,MarketTargetServiceTest,MetricAnalysisServiceTest   -Dsurefire.failIfNoSpecifiedTests=false test
```

Python 工作目录为临时副本 data-server：

```sh
env PYTHONPATH=.:tests /home/deyam/anaconda3/envs/py311/bin/python -B   -m unittest test_expression_evaluator test_converged_analysis -v
timeout -k 5s 45s env PYTHONPATH=.:tests /home/deyam/anaconda3/envs/py311/bin/python -B   -m unittest test_index_constituent_codes_api test_metric_analysis_api test_metric_analysis_service -v
timeout -k 5s 45s env PYTHONPATH=.:tests /home/deyam/anaconda3/envs/py311/bin/python -B   -m unittest test_metric_analysis_service -v
```

Node 在仓库根目录直接执行 `node frontend/tests/<上述文件名>`。本次未执行：全量 Maven/Python、浏览器 DOM、真实服务间 HTTP/Feign、正式 Flyway 版本、真实数据完整性、并发容量和用户授权边界。

## 收尾核验

六份模块文档各有模板要求的 12 节，另形成 12 项公共能力候选和 17 项遗留问题；源码引用与文件链接逐一检查。对开始时记录的 902 个源码、配置、测试、契约文件复算 SHA-256，变化为 0（本机 final-audit.json）。未改业务代码、测试、配置或迁移。

GitNexus detect_changes(scope=all) 返回 changed_files=3、changed_count=0、affected_count=0、risk_level=low；三个文件是任务前已有计划删除。新文档受 docs/ 忽略规则影响，图谱不检测其内容，另按实际文件审阅。最终 git status 与开始相同；未提交或强制暂存文档。

[AC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisResultCache.java#L29

[API]: ../../../../data-server/app/api/v1/analytics/analytics_api.py#L19

[AS]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java#L35

[BR]: ../../../../data-server/app/repository/basic_data_repo.py#L192

[CG]: ../../../../frontend/src/views/appconfig/ranking/compare.vue#L608

[CJ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ComparisonServiceImpl.java#L60

[CLIENT]: ../../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java#L24

[CP]: ../../../../frontend/src/views/appconfig/ranking/compare.vue#L327

[CV]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ComparisonServiceImpl.java#L182

[D]: ../../../../docs/baseline/existing/数据应用与分析概要设计说明_V1.3.md#L277

[FR]: ../../../../data-server/app/repository/finance_data_repo.py#L63

[IA]: ../../../../frontend/src/api/indexdetail/indexDetailApi.ts#L1

[IC]: ../../../../frontend/src/views/appdisplay/indexdetail/components/tabs/ConstituentsTab.vue#L753

[ICACHE]: ../../../../data-server/app/service/analytics/index_service.py#L239

[ICODE]: ../../../../data-server/app/service/analytics/index_service.py#L82

[ICON]: ../../../../data-server/app/service/analytics/index_service.py#L177

[IP]: ../../../../frontend/src/views/appdisplay/indexdetail/IndexDetailPage.vue#L82

[IWEIGHT]: ../../../../data-server/app/service/analytics/index_service.py#L435

[JFIX]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TemporalTestSupport.java#L93

[JMA]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java#L86

[JPG]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultPaginationTest.java#L64

[LOGIC]: ../../../../data-server/app/service/analytics/expression_evaluator.py#L1111

[MC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/MarketOverviewController.java#L43

[ME]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java#L69

[MJ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MarketOverviewServiceImpl.java#L35

[MP]: ../../../../frontend/src/views/appdisplay/marketoverview/MarketOverviewPage.vue#L1

[MS]: ../../../../data-server/app/service/analytics/market_service.py#L60

[MT]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MarketTargetService.java#L60

[MU]: ../../../../data-server/app/utils/market_utils.py#L241

[NE]: ../../../../frontend/tests/analysis-execution.test.cjs#L1

[NF]: ../../../../frontend/tests/filtering.test.cjs#L1

[NP]: ../../../../frontend/tests/analysis-pagination.test.cjs#L366

[NT]: ../../../../frontend/tests/market-target.test.cjs#L93

[PI]: ../../../../data-server/tests/test_index_constituent_codes_api.py#L15

[PLAN]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java#L320

[PS]: ../../../../data-server/tests/test_metric_analysis_service.py#L130

[PYS]: ../../../../data-server/app/service/analytics/metric_analysis_service.py#L47

[RP]: ../../../../frontend/src/views/appconfig/ranking/index.vue#L343

[SCJ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java#L69

[SF]: ../../../../data-server/app/service/analytics/stock_service.py#L361

[SR]: ../../../../data-server/app/utils/indicator_utils.py#L446

[SS]: ../../../../data-server/app/service/analytics/stock_service.py#L67

[TC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/WatchTargetController.java#L102

[TJ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/WatchTargetServiceImpl.java#L176

[TP]: ../../../../frontend/src/views/appdisplay/targetdetail/TargetDetailPage.vue#L1

[UX]: ../../../../frontend/src/utils/useAnalysisExecution.ts#L27

[WATCH]: ../../../../data-server/app/utils/target_detail_utils.py#L354

[IB]: ../../../../frontend/src/views/appdisplay/marketoverview/IndexBasicExplorer.vue#L323
