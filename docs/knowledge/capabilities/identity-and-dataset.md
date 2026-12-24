# 标的身份、Dataset 与主数据复用

基线及证据边界见 [INDEX](INDEX.md)。这些能力跨域使用，但数据所有权仍保留在 M/A；“公共”不意味着统一存入 common 或允许调用方操作来源表。

<a id="cap-03"></a>
## CAP-03：标的身份、查名与范围解析

| 要素 | 当前事实 |
| --- | --- |
| 业务语义 | 以资产类型及完整编码唯一识别业务标的；范围解析得到本次实际目标集合，名称仅用于展示 |
| 实现入口 | [MarketAssetType](../../../backend/common/common-core/src/main/java/com/exchange/platform/common/core/enums/MarketAssetType.java)；[MarketTargetService](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MarketTargetService.java) 的 findByCodes/resolveScope/validateScope/getScopeOptions；[IndexService.get_index_constituent_codes](../../../data-server/app/service/analytics/index_service.py) |
| 归属 | 类型枚举在 common-core；业务标的/范围服务在 A/support，依赖 A 已发布主数据、关注分组以及 Python 成分查询 |
| 已有调用方 | ScreeningServiceImpl、RankingServiceImpl、ComparisonServiceImpl、AlertRuleServiceImpl、TagService、AnalysisExecutionContextFactory；前端搜索与范围选择 |
| 输入 | MarketAssetType、完整 codes；或 TargetScopeRequest（targetType、scopeType、scopeValues，板块带发布方/层级） |
| 输出 | TargetRef(targetType,targetCode,targetName) 列表及范围选项；不存在的编码不会凭名称补造 |
| 对应测试 | [MarketTargetServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MarketTargetServiceTest.java)；[market-target.test.cjs](../../../frontend/tests/market-target.test.cjs)；[test_index_constituent_codes_api.py](../../../data-server/tests/test_index_constituent_codes_api.py)。后者及浏览器旧运行存在未完成记录，见 [03-05 问题](../modules/A/03-05-issues.md) |

关键限制：

- 枚举包含某资产不等于分析服务支持该资产；MarketTargetService 当前接受 STOCK/INDEX。按投资需求，独立组合支持股票和指数且不混选可交易与指标类资产；股票可参与模拟证券交易，指数仅作指标类组合成分，策略投资对象为股票。现金作为可交易组合及账户事实处理，不伪造证券编码加入搜索。
- ALL、INDEX_TYPE、PUBLISHER 查询当前发布主数据；BOARD/INDEX 取当前成分，再查已发布股票。WATCH_GROUP 直接读取 WatchTarget，不重新验证发布状态；不能一概宣称所有范围均发布校验。
- 股票范围支持 ALL/BOARD/INDEX/WATCH_GROUP，指数支持 ALL/INDEX_TYPE/PUBLISHER/WATCH_GROUP；MARKET 为 PUBLISHER 的兼容别名。BOARD 限 SW 一级；Python 成分代码入口当前忽略 publisherCode/level，不等同详情中的多层行业展开。
- 当前范围接口没有 asOf 成员版本；主数据/关注组/成分变化会改变同条件重算集合。保存 resolvedCodes 是本次执行证据，不会使上游具备任意历史成员恢复能力。

**投资实际消费**：P-01可选基准及P-02成员已通过MasterDataClient.publishedRows复用完整身份；P-02的PortfolioMemberResolver在research边界补精确唯一匹配及当前存续校验，未扩展共享client或A接口。见[P-02知识](../modules/P/P-02.md)。

**后续场景与建议**：S-03 的股票候选范围和 H-03 的股票交易标的查验可**直接复用**现有身份能力；发布时仍须核验返回集合完整性。投资环境适用性、可交易能力、历史范围为**兼容扩展**。**不应复用**关注组当前成员重建回测历史，或以 INDEX 可分析推断其可以进入模拟交易。

<a id="cap-04"></a>
## CAP-04：Dataset 元数据、可信绑定与标准行读取

| 要素 | 当前事实 |
| --- | --- |
| 业务语义 | 调用方用稳定 datasetCode/逻辑字段访问数据，由服务端解析当前标准字段和受控物理映射 |
| M 入口 | [DatasetServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java)：目录、详情、元数据、指标配置/执行视图及 registerSuccessfulRun；[DataCollectionClient](../../../backend/data-collection/data-collection-client/src/main/java/com/exchange/platform/collection/client/feign/DataCollectionClient.java) |
| A 入口 | [CollectionDatasetMetadataClient](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/client/CollectionDatasetMetadataClient.java)；[DatasetRowReader](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/masterdata/DatasetRowReader.java) 的 read/readAll；[UnifiedDatasetRowReader](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/masterdata/UnifiedDatasetRowReader.java) |
| Python 入口 | [DatasetReadService](../../../data-server/app/service/analytics/dataset_read_service.py) 的 query_rows/query_dataset_values；内部路由见 [analytics_api](../../../data-server/app/api/v1/analytics/analytics_api.py) |
| 数据归属 | M 拥有 Dataset 主档、逻辑结构及映射；A 拥有指标定义/主数据绑定，不改写来源 Dataset；Java 负责策略可信计划，Python 负责按计划受控只读 I/O |
| 已有调用方 | 指标配置与 MetricAnalysisService 使用元数据 client；MasterDataPublishExecutor、MarketOverviewServiceImpl 指数基础浏览使用 DatasetRowReader；Python analytics 内部行/值接口使用 DatasetReadService |
| 输入输出 | 配置视图：编码→标准字段/类型/元数据；执行视图：编码→物理绑定及逻辑字段映射。DatasetReadRequest 含逻辑字段、filters、assetCodes、from/to、orderBy、pageNo/pageSize，返回标准字段 Map 列表；readAll 自动翻页，单页上限 2000，无 total |
| 对应测试 | [DatasetTemporalMetadataTest](../../../backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java) 覆盖结构化元数据和执行绑定；[test_dataset_read_service.py](../../../data-server/tests/test_dataset_read_service.py) 覆盖行/值读取、参数与标识符；[MetricReaderMySqlTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricReaderMySqlTest.java) 是需隔离 MySQL 的读取集成入口；[dataset-metric-metadata.test.cjs](../../../frontend/tests/dataset-metric-metadata.test.cjs) 是表单邻接测试 |

两条读取链必须区分：

```mermaid
flowchart TD
  M[M Dataset 元数据] --> J[Java 可信绑定]
  J --> R[UnifiedDatasetRowReader]
  R --> D[Python DatasetReadService]
  D --> ROW[标准行或最新值]
  J --> P[Java MetricAnalysisService 计划]
  P --> E[Python MetricAnalysisService 专用历史读取]
  E --> V[Evaluator 时间表达式和证据]
```

统一指标分析的 Python MetricAnalysisService 有独立 history_sql/readRange 读取路径，**没有委托 DatasetReadService**。标准行访问不自动获得可用时间、修订选择或观察窗口语义；内部物理映射由可信 Java 端生成，不能开放浏览器任意传表列。

关键约束：

- 配置视图与执行视图权限/用途不同，前者不应泄露或要求物理列。Dataset 当前结构引用类型版本，但映射和元数据仍有当前态依赖，不是数据内容版本库。
- Python 按 schema 选择 engine；dataSourceCode 不是任意连接路由。合法标识符与参数化值只是访问约束，不代替来源绑定可信性及业务授权。
- readAll 依页长终止、会把全量结果装入内存；多页期间没有统一不可变快照。Python 行读取默认倒序，orderBy/逻辑别名到物理列的假设应以实际映射核对，不能笼统承诺任意稳定排序。
- SUCCESS 后登记资产与 Python 物理写入不同事务；登记失败不等于物理数据未写入。目录中存在 Dataset 不证明数据质量合格、历史内容冻结或每次运行有独立切片。M-08 原始数据浏览未因此自动接通。

**后续场景与建议**：S 的可信数据依赖、P 的行情来源、H 的估值数据、B 的数据准备应优先沿本能力**直接复用**逻辑标识与绑定；历史可见性计算使用 [CAP-07/08](metrics-and-temporal.md)。跨库/跨批内容版本、水位和大集合流式读取需**兼容扩展**。**不应复用**当前态 readAll 当历史范围版本，也不让新页面绕过 M 的映射管理直连物理库。

策略模板中的可复用标量指标引用 A-03 `AppMetric`；Tushare 关系/事件数据仍走 Python `ts_provider`，不能伪装成当前 `AppMetric` 的直接来源。策略版本须冻结数据绑定、时间规则和计算定义，P/H 状态由所属业务服务提供。

**P-04首用增量**：PortfolioValuationData直接经DataCollectionClient冻结固定股票/指数日线执行元数据，Python PortfolioValuationService实际调用DatasetReadService.query_rows，逐标的/精确日读取两行上限以识别重复，校验完整身份/时间映射，不另建行情仓库。原计划/消费行随P快照保存。真实M查询切片、SQL与Python HTTP已在[TASK-P-04-001](../../development/tasks/P/TASK-P-04-001.md#verification)验证；供应商覆盖、完整采集发布和历史内容版本仍未据此获得保证。

D3/G4增量：`MetricDatasetExecutionView`兼容增加`definitionIdentity`，M生产DatasetService填充类型定义版本、存储映射身份、来源状态及不含凭据的端点/库摘要，既有读取字段/调用语义不变。A/S首次消费用于发布冻结和失效诊断，见[策略版本契约](../../contracts/strategy-version-v1.md)；不代表源内容快照、历史成员或行情覆盖已建成。

<a id="cap-05"></a>
## CAP-05：主数据发布、值标准化与已发布查询

| 要素 | 当前事实 |
| --- | --- |
| 业务语义 | 将配置来源 Dataset 的逻辑字段转换成受管主数据，发布后经统一类型/查询接口消费 |
| 实现入口 | [MasterDataServiceImpl.queryPublished](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MasterDataServiceImpl.java)、[MasterDataPublishExecutor](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/masterdata/MasterDataPublishExecutor.java)、[MasterDataTypeRegistry](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/masterdata/MasterDataTypeRegistry.java)、[MasterDataValidator](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/utils/masterdata/MasterDataValidator.java)、[MasterDataValueConverter](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/utils/masterdata/MasterDataValueConverter.java) |
| 归属 | A 主数据技术能力；不是 A-01 应用场景配置或 M-02 数据主题管理。M 只提供来源 Dataset |
| 已有调用方 | MarketTargetService 的股票/指数查询、统一分析交易日历读取、Python datetime_utils、M 的 MasterDataTokenResolver；发布器调用 DatasetRowReader.readAll |
| 输入输出 | PublishPlan/同步批次/逻辑字段映射→标准字段转换、业务键 upsert、批次状态与计数；PublishedMasterDataQueryRequest(typeCode、等值/IN、关键字、排序和分页)→PageResult<Map> |
| 对应测试 | [TradeCalendarMasterDataTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TradeCalendarMasterDataTest.java) 有纯验证和需显式开关的 MySQL 用例；[MarketTargetServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MarketTargetServiceTest.java) 为查询消费者测试；不据此宣称所有主数据类型的发布链均通过 |

**关键约束**：发布器校验批次与计划匹配、字段类型/业务键，对日历同日多所相同数据合并、冲突拒绝；候选行数低于已有数量 70% 时拒绝覆盖。实际写入是 upsert，未据批次表得到历史完整数据视图；查询要求存在发布批次但读当前正式表。旧成员的失效、删除及历史恢复不能从“已发布”三个字推定。

**P调用证据**：[TASK-P-02-001 §12](../../development/tasks/P/TASK-P-02-001.md#verification)通过真实Feign→生产MasterDataController/MasterDataServiceImpl/MasterDataTypeRegistry/MasterDataStore及隔离MySQL，覆盖当前股票/指数查询与未发布拒绝；发布/来源写协作者未参与，不能据此声称完整M→A采集发布或历史版本已验。生产research只依赖analytics-client，A-server仅test-scope装配查询切片。

**后续场景与建议**：P/S/H 当前标的和 B 的交易日历事实查询**直接复用**已发布入口；新增主数据种类、存续区间、历史版本和发布水位做**兼容扩展**。**不应复用**主数据 upsert 当策略不可变版本发布，也不能把“最新发布批次 ID”当作可重放的数据内容快照。

## 复用时的数据所有权

| 对象 | 唯一事实归属 | 消费方式 |
| --- | --- | --- |
| Dataset 定义、类型快照、存储映射 | M | Collection client/受控执行视图 |
| 发布的股票、指数、交易日历 | A 主数据 | queryPublished；历史要求另补显式契约 |
| 范围条件及本次实际代码 | 业务请求/本次执行 | 保存实际 resolvedScope，不伪称来源历史版本 |
| 指标绑定、计划及计算证据 | A 分析及 Python 计算 | 业务指标编码→可信计划→同次返回值与证据 |
| 组合成员、策略状态、资金/持仓 | 对应 P/S/H（规划） | 不能改用 WatchTarget 或 Dataset 行充当业务事实 |
