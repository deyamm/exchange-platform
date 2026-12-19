# 标的身份与 Dataset 数据访问

核验日期：2026-12-16（Asia/Shanghai）；代码基线 `master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。复用建议基于当前源码；测试存在、前期运行与本次运行分别说明，汇总见[验证记录](../../bootstrap/REUSE_GAP_ANALYSIS.md#validation)。

<a id="cap-03"></a>
## CAP-03 标的身份、范围与名称

- **能力名称与业务语义：** 用资产类型和完整编码识别市场标的，将当前业务范围展开为实际标的和名称。
- **当前实现入口：** [MarketTargetService](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MarketTargetService.java) 的 `findByCodes/resolveScope/validateScope/getScopeOptions`；[MasterDataService](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/MasterDataService.java) 的 `queryPublished`；[MarketAssetType](../../../backend/common/common-core/src/main/java/com/exchange/platform/common/core/enums/MarketAssetType.java)；[TargetScopeRequest](../../../backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/request/TargetScopeRequest.java)；当前指数成分为 [service/analytics/index_service.py](../../../data-server/app/service/analytics/index_service.py) 的 `get_index_constituent_codes`。
- **归属：** analytics 主数据技术层及 A-02 关注关系；为 A-05/A-06/A-10～A-12 提供支持。M 域拥有 Dataset 定义和数据生产，已发布主数据由 analytics 主数据服务维护，二者不能混称。
- **已有调用方：** Screening/Ranking/Comparison、AlertRule、TagService、AnalysisExecutionContextFactory；前端 `commonSelectorApi` 从已发布主数据搜索单个标的。GitNexus context 与源码依赖均可定位这些调用，接口/DI 图边不保证完整枚举。
- **输入输出与约束：** `MarketAssetType + codes` → `TargetRef(targetType,targetCode,targetName)`；`TargetScopeRequest` → 实际引用列表；options → 选择项。股票支持 ALL/BOARD/INDEX/WATCH_GROUP，指数支持 ALL/INDEX_TYPE/PUBLISHER/WATCH_GROUP；任意代码集合通过 findByCodes，**没有 CODES 范围类型**。主数据按 200 条自动翻页；WATCH_GROUP 直接读关注记录，不重新校验主数据、watchStatus 或组状态；BOARD/INDEX 取当前成分再查发布主数据，Python publisher/level 暂未参与查询。仅股票/指数进入当前市场分析链；枚举中的 FUND/FUTURE/BOND 不代表已有分析或交易能力。
- **对应测试：** [MarketTargetServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MarketTargetServiceTest.java)覆盖发布门禁、超过 2000 条、WATCH_GROUP 适配和三个分析服务；[AlertRuleTargetServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertRuleTargetServiceTest.java)覆盖规则绑定；[test_index_constituent_codes_api](../../../data-server/tests/test_index_constituent_codes_api.py)是 Python HTTP 契约入口，前期运行超时未完成，本次未重跑。当前成员测试不证明历史成员恢复。
- **后续场景：** P-02/P-03 候选标的、S-04 选择阶段、S-06 日常运行、B-02 历史范围、H-03/H-05 持仓标的身份和展示。
- **复用建议：** 当前身份与范围**直接复用**；历史成员、发布版本、退市/停牌和生效日期需**兼容扩展**。保存本次实际代码、名称和范围依据；回测**不应复用当前 resolveScope 结果冒充历史范围**。

2026-12-19实际使用方：[P-01研究主档](../modules/P/P-01.md)通过既有[MasterDataClient](../../../backend/data-analytics/data-analytics-client/src/main/java/com/exchange/platform/analytics/client/MasterDataClient.java)的publishedRows精确读取MARKET_ASSET_INDEX，research只依赖analytics-api/client，不跨库或依赖其server。非空基准必须完整编码且唯一匹配，保存服务端名称快照；清除/不设置基准不访问远程。隔离发布消费态下真实HTTP、错误资产类型/缺失/未发布拒绝及重启后快照保留通过，见[验证](../../acceptance/TASK-P-01-001.md)。未修改CAP-03实现，不证明采集发布生产闭环、全部范围解析或历史成员能力；P-02范围读取仍需按其首用契约适配。

2026-12-19 D1-G2新增[P-02当前范围消费者](../modules/P/P-02.md)：`InvestmentScopeClient → InvestmentScopeController/ServiceImpl`为严格投资出口，完整遍历发布股票，联合去重并保留逐来源成员；所有来源和排除逐一验证，启用关注组的全部组内记录不额外按watchStatus过滤。INDEX/BOARD经DataServiceClient新增只读方法调用Python`investment-constituent-codes`；IndexService使用真实基础身份及申万分类表确认SW1，不再让旧接口未使用的publisher/level变成假依据。旧MarketTargetService及旧成分路由保持原行为；A域行业选项的层级标记仅供选择展示，投资保存仍以实际来源层级为准，非SW1会明确拒绝。新契约见[资产配置](../../contracts/portfolio-asset-allocation.md)，真实隔离SQL/HTTP及回归结果见[验证](../../acceptance/TASK-P-02-001.md)。当前成员读取不等于历史成员能力或生产数据覆盖；research只保存自身当前配置及当次成员证据，不跨库访问analytics或来源表。


2026-12-19 D1-G4：`app.service.investment.manual_preview`复用BasicDataRepo现有SW层级和股票三级成分批量读取，严格核对完整股票代码、最新非未来日期、唯一实际成员及已发布SW三级→一级父链。缺失/歧义不采用展示别名/首项兜底，不把BOARD来源当实际归属；每个正权重必须有实际SW1行业。既有IndexService展示及A成分接口行为不变。行业SQL Decimal证据以字符串保存，由research通过既有客户端实际消费，不跨域直接读库。全现金不查询行业行；仅当前态观测、不提供历史可见性。详见[契约](../../contracts/portfolio-build.md)、[验证证据](../../acceptance/TASK-P-03-002.md)。

<a id="cap-04"></a>
## CAP-04 Dataset 元数据与受控行读取

- **能力名称与业务语义：** 以 Dataset/标准字段编码获取可信定义，将逻辑字段转换成服务端物理绑定，再读取标准行或最新指标值。
- **当前实现入口：** [CollectionDatasetMetadataClient](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/client/CollectionDatasetMetadataClient.java) 的 configuration/execution 两类批量读取；[DatasetRowReader](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/masterdata/DatasetRowReader.java) 的 read/readAll；[UnifiedDatasetRowReader](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/masterdata/UnifiedDatasetRowReader.java) 的 read；[DataServiceClient](../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java) 的 queryDatasetRows/queryDatasetMetricValues；[service/analytics/dataset_read_service.py](../../../data-server/app/service/analytics/dataset_read_service.py) 的 DatasetReadService。生产端为 [DatasetServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java)。
- **归属：** M-03 字段/类型、M-07 Dataset 和元数据；analytics 只读适配层；Python 受控 I/O。M-08 目录页尚未接入标准行明细，不能把 reader 存在视作页面已上线。
- **已有调用方：** 配置元数据被 A-03 指标配置读取；执行元数据被统一指标计划和 UnifiedDatasetRowReader 消费；行 reader 被 MasterDataPublishExecutor 和 MarketOverviewServiceImpl 的指数浏览使用。**统一时间分析共享元数据客户端，但有独立 history_sql 读取链，不调用 DatasetReadService**。
- **输入输出与约束：** 配置视图提供 Dataset 状态及标准字段；执行视图提供受控 StorageMapping 和时间元数据。`DatasetReadRequest(datasetCode,fieldCodes,filters,assetCodes,from,to,orderBy,pageNo,pageSize)` → 逻辑行 List，无 total。readAll 从给定页开始，短页/空页停止，最大单页 2000；会拒绝 null/超额页，不是跨页一致快照。过滤是逻辑字段到 scalar；Unified reader 只为请求 fieldCodes 解析列，过滤字段需有映射。Python 当前 orderBy 按物理标识符使用且固定 DESC，不能把通用逻辑排序/任意方向当已实现。连接按允许 schema 路由，不以 dataSourceCode 任意连接；SQL 值参数化，标识符校验。页面不传物理表列；内部可信计划包含它们，校验不等于独立鉴权。
- **对应测试：** [test_dataset_read_service](../../../data-server/tests/test_dataset_read_service.py) 的 DatasetReadTest 有 7 项 SQLite 隔离测试，覆盖空/零/缺失、参数化、非法标识符、过滤和分页上限；同文件 HTTP 类前期未完成。[DatasetTemporalMetadataTest](../../../backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java)有 3 项字段/时间元数据保存与执行绑定测试；[MetricAnalysisServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java)覆盖另一条计划链，本身不覆盖 reader 全链。
- **后续场景：** S-03/S-04 数据依赖解析、P-03 构建、B-02 历史行情/财务、H-04 公司行为数据、H-06 估值输入；前提是相应 Dataset 实际存在且满足时间语义。
- **复用建议：** 稳定编码、元数据客户端及合适的单页 I/O **直接复用**；历史字段/内容版本、稳定分页排序和时点快照需**兼容扩展**。不应直接把旧 latest-value 路径当财务披露/修订感知的统一时间分析入口，或把 readAll 当数据版本库。

证据延伸：[M-07](../modules/M/M-07.md)、[M-08](../modules/M/M-08.md)、[A-03](../modules/A/A-03.md)、[A-10](../modules/A/A-10.md)、[M 查询候选](../modules/M/03-03-common-capabilities.md)。
