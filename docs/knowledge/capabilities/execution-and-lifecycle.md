# 任务执行、版本与结果生命周期

基线、证据范围及复用分级见 [INDEX](INDEX.md)。同名的“任务”“版本”“快照”具有不同业务身份，不能因为已有表和编号就跨域复用状态。

<a id="cap-10"></a>
## CAP-10：采集模板与处理器注册

- **语义、归属与入口**：M-01/Python [Registry](../../../data-server/app/core/registry.py) 的 register_task_template/register_handler/get_all_task_templates/execute；[collection_api](../../../data-server/app/api/v1/collection/collection_api.py) 提供当前模板，Java [CollectionTaskServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java) 同步。
- **已有调用方**：Python 采集任务注册模板与 handler；TaskRunService 动态按 handlerName 执行，Java 拉取模板目录。
- **输入输出**：taskCode→TaskTemplateInfo，handlerName→异步函数；TaskRunRequest→TaskRunResult。未找到 handler 返回失败结果。
- **约束**：内存当前态、同键覆盖；模板版本号不选择历史 Python 源码，不提供策略制品隔离、引用锁或沙箱。
- **对应测试**：未定位到 Registry/模板同步的专用既有测试；[M-01](../modules/M/M-01.md) 为源码及历史邻接核验，旧临时探针不是持久测试。
- **后续场景与建议**：新增 M 采集任务可**直接复用**；S-02/04 模板与实现登记**仅参考设计**，**不应复用**当前 handler 字典充当不可变策略模板/制品仓库。

<a id="cap-11"></a>
## CAP-11：字段标准化与基础清洗

- **语义、归属与入口**：M-03/06 的 [normalize.py](../../../data-server/app/tasks/pipeline/normalize.py)、[clean.py](../../../data-server/app/tasks/pipeline/clean.py)，由 [BaseCollectTask](../../../data-server/app/tasks/pipeline/base_collector.py) 调用，处理来源→标准字段→物理字段及行级规则。
- **已有调用方**：继承 BaseCollectTask 的采集处理器，按批标准化、清洗、映射后写入。
- **输入输出**：已下发字段/列映射、类型与规则、原始行→有效行和 ProblemRecord；转换包含日期、Decimal 及逻辑/物理类型。
- **约束**：clean_rows 支持 NOT_NULL/GT_ZERO/NON_NEGATIVE，未知规则跳过；必须在正确标准化阶段调用。无映射报错，必填/唯一键空值排除；批内重复保留，空值不自动填默认值，未知类型可透传。Java ruleCodes 未形成完整 cleaningRules 内容/版本闭环，M-04 规则仓库未实现。
- **对应测试**：未定位到持久的转换/清洗专项测试；[03-01 核验记录](../modules/M/03-01-issues.md) 有当时隔离探针，不能当作当前可执行仓库测试，也不能用下游 Dataset 读取测试替代。
- **后续场景与建议**：同契约的新采集任务**直接复用**；新增标准类型和规则**兼容扩展**。策略参数、财务可见性和交易合法性校验语义不同，**不应复用**行清洗机制默默丢弃业务配置或成交事件。

<a id="cap-12"></a>
## CAP-12：受限物理写入、目标表创建与结构核对

- **语义、归属与入口**：M/Python [writer.py](../../../data-server/app/tasks/pipeline/writer.py) 的 write_rows；M [DataSourceServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataSourceServiceImpl.java) 的 createTableIfMissing；[CollectionTaskServiceImpl.confirmStorageMapping](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java) 消费建表能力。
- **已有调用方**：BaseCollectTask.write 与采集存储映射确认流程。
- **输入输出**：受控 schema/table、列定义、唯一键、写入策略及物理行→数据库写入行数；Java 表/列定义→建表或结构检查。
- **约束**：schema 白名单、标识符检查、参数化数据值；按 schema 选连接，MySQL APPEND/UPSERT，无唯一键时插入；OVERWRITE 未完整支持。唯一性依赖实际数据库索引，返回提交行数不保证净新增行数。既有表仅核对请求列/类型，不是自动 schema 迁移；DDL、Java 元数据与 Python 分批提交不构成跨库原子事务。
- **对应测试**：未定位到 writer/动态 DDL 的专用持久测试；[test_dataset_read_service.py](../../../data-server/tests/test_dataset_read_service.py) 是邻接读取测试，不能证明写入及并发正确。
- **后续场景与建议**：新增采集目标沿原约束**直接复用**；新存储/写入策略需**兼容扩展**。H 的资金、持仓、成交及 P 的配置确认**不应复用**通用 UPSERT/OVERWRITE 替代所属服务事务。

<a id="cap-13"></a>
## CAP-13：采集运行、配置快照、分批执行与回调

- **语义与归属**：M-05/06/07 负责一次采集的运行身份、可信上下文、执行受理及结果归集；不是项目级可靠任务平台。
- **入口**：[ExecutionServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java) 的 createTaskRun/executeTaskRun/processTaskRunCallback；[collection_api](../../../data-server/app/api/v1/collection/collection_api.py)、[TaskRunService](../../../data-server/app/service/collection/task_run_service.py)、[BaseCollectTask](../../../data-server/app/tasks/pipeline/base_collector.py)、[SpringClient](../../../data-server/app/client/spring_client.py)。
- **已有调用方**：采集执行 Controller、ExecutionSchedulerJob；Python Registry/具体采集器；Dataset 登记、运行详情与监控消费回调事实。
- **输入输出**：TaskRunCreateRequest→runId 与 execution_config_snapshot；可信 TaskRunExecuteRequest→RUNNING 受理；handler 分批 collect→normalize→clean→map→write，最终 TaskRunResult 回调→状态、ResultSummary、日志/问题/异常及 SUCCESS 后 Dataset 登记。
- **约束**：requestId 只在创建时查询防重，不等于执行/回调幂等；BackgroundTasks 不是持久队列，无跨服务仅执行一次保证。各批独立提交，失败不整体回滚。快照冻结参数/映射/列和版本号，但执行仍有当前映射及动态主数据依赖，未冻结规则内容、完整模板或历史 handler。Java 最终只把 SUCCESS 当成功，不能承诺 PARTIAL_SUCCESS。回调无可靠投递确认/重试及完整补偿保证。
- **对应测试**：未定位到完整采集调度/回调/重复执行闭环的专用持久测试；[DatasetTemporalMetadataTest](../../../backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java) 仅为元数据邻接。限制来自 [M-05](../modules/M/M-05.md)、[M-06](../modules/M/M-06.md)、[M-07](../modules/M/M-07.md) 及当前源码。
- **后续场景与建议**：继续新增 M 采集任务可按现有约束**直接复用**；S-05/B-01 的任务身份、事件、尝试、取消、租约和提交**仅参考设计**。S-05按[自身运行契约](../../contracts/strategy-runtime-v1.md)、B按[D6执行契约](../../contracts/backtest-execution-v1.md)建设所属持久事实；不提升CAP-13为通用可靠任务平台。**不应复用**M TaskRun 的表和状态冒充策略实例或历史账户尝试。

<a id="cap-14"></a>
## CAP-14：采集调度、周期表达式与动态参数

- **语义、归属与入口**：M-05 [ExecutionSchedulerJob](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/scheduler/ExecutionSchedulerJob.java)、[MasterDataTokenResolver](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/MasterDataTokenResolver.java)、前端 [schedule.ts](../../../frontend/src/utils/schedule.ts)。
- **已有调用方**：采集任务创建页面、Java 轮询调度、执行前动态上下文解析。
- **输入输出**：周期/时分秒→Spring 六段 cron；计划触发时间及参数树→日期占位符展开；MASTER token→当前已发布主数据值；到期调度→TaskRun。
- **约束**：WEEKDAY 只是 MON-FRI，不覆盖节假日；cron 步进不是持续时长保证。日期基准需区分计划触发日与处理日；MASTER 展开值没有完整回写成可重放快照。未形成分布式调度租约、数据就绪事件、补偿或跨域历史逻辑时钟。
- **对应测试**：未定位到上述调度/参数展开的专用既有测试；[TradeCalendarMasterDataTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TradeCalendarMasterDataTest.java) 只测日历事实，不能证明调度遵循交易日。
- **后续场景与建议**：采集 cron 构建/展示可**直接复用**；S-05 周期输入可**兼容扩展**；策略事件安排、09:15 生效和 B-02 历史推进**仅参考设计**，不直接使用当前时间/工作日调度运行历史账户。

<a id="cap-15"></a>
## CAP-15：按运行身份查询监控与追溯上下文

- **语义、归属与入口**：M-08/09 [MonitorServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/MonitorServiceImpl.java) 的分页/getTrace；[ExecutionServiceImpl.getTaskRunDetail](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java)；[ExecutionConverter](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/converter/ExecutionConverter.java)。
- **已有调用方**：监控页面、执行详情；TracePage/前端声明存在，但旧知识定位路由未挂接及 URL 与后端不一致。
- **输入输出**：runId、创建时间和分页→日志/异常/问题；runId→TaskRun、已有配置快照、摘要及留痕聚合。
- **约束**：实际过滤主要是 runId/createdAt，不能承诺 taskCode/logLevel/处理状态均生效。Trace 缺完整 Dataset/规则版本链，三类留痕可全量加载；摘要不保证唯一/最新。完整历史回放、差异比较、字段级血缘、独立结果检索及运行概况聚合没有完整实现证据。
- **对应测试**：未定位到监控/追溯专用既有测试；[M-08](../modules/M/M-08.md)、[M-09](../modules/M/M-09.md) 的相邻读取测试不覆盖此链。
- **后续场景与建议**：M 的运行排障查询**直接复用**后端实际入口，页面需另核路由；S-07/B-06 的运行上下文聚合**仅参考设计**，不向 M 的监控表混写投资领域审计。

<a id="cap-16"></a>
## CAP-16：采集定义版本与业务修订号

- **语义、归属与入口**：M-01 [CollectionTaskServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java) 同步任务字段版本；M-03 [DataTypeServiceImpl.publishDataTypeVersion](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataTypeServiceImpl.java) 发布已保存字段快照。A 规则/标签另有 configVersion/activationVersion/revision 等并发身份。
- **已有调用方**：采集配置、Dataset 结构、采集执行快照；规则/标签提交复核使用各自修订号，未存在统一版本服务消费者。
- **输入输出**：模板 outputFields 内容→新/现有模板版本；逻辑字段集合+版本请求→类型字段 JSON 快照；业务修改→相应修订号。
- **约束**：模板字段变化只与最新比较，顺序及描述也影响判断；同字段内容仍可能改写其他模板业务信息。类型 fields 保存为全量集合，发布读已保存字段，删除类型会清版本；并非通用不可变定义、依赖图或引用保护机制。元数据历史、清洗规则内容版本及历史代码均不完整。
- **对应测试**：未定位到模板版本/类型发布并发及引用删除的专用既有测试；[DatasetTemporalMetadataTest](../../../backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java) 为消费版本结构的邻接测试；规则并发见 CAP-20 测试。
- **后续场景与建议**：现有 M 类型快照的结构读取**直接复用**；S-02/03/04 的不可变模板、策略和实现依赖图**仅参考设计**。**不应复用**模板同步版本或 activationVersion 替代固定策略依赖与制品可执行性。
- **S首用增量**：[S-04](../modules/S/S-04.md)提供本域固定实现版本、独立制品字节及原声明/检查记录；[S-02](../modules/S/S-02.md)提供不可变模板及固定实现引用；[S-03](../modules/S/S-03.md)发布不可变策略版本、可信依赖快照和可查询传递闭包，真实并发/回滚/升级/失效原读见[TASK-S-03-002](../../development/tasks/S/TASK-S-03-002.md#verification)。D5清理以摘要墓碑、同一gate下引用写入互斥及远程操作pin保护直接/传递/可恢复引用，保留固定定义和原结果；gate内遇跨远程H行忙即NOWAIT回滚，协议主存[清理契约](../../contracts/strategy-implementation-v1.md#d5-cleanup)，真实验证见[TASK-INT-003](../../development/tasks/integration/TASK-INT-003.md#verification)。未来B/P引用首次接入必须参与同一协议并验证后方可开放。S只参考M版本模式，不改变CAP-16既有M语义或建立统一版本服务；Runner和原读现状见[S-05](../modules/S/S-05.md)/[S-06](../modules/S/S-06.md)，不提升CAP-16为统一运行平台。

<a id="cap-17"></a>
## CAP-17：冻结分析请求与展示上下文

- **语义、归属与入口**：A-10～13 [AnalysisExecutionContextFactory.create](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisExecutionContextFactory.java)，组织本次实际请求、范围、指标与表达式展示元数据。
- **已有调用方**：ScreeningServiceImpl、RankingServiceImpl、ComparisonServiceImpl；缓存/保存/历史回看使用该上下文。
- **输入输出**：request + resolvedCodes + Evaluation→V2 AnalysisExecutionContextView，含 executionId、executedAt、request、displayMetadata、resolvedScope(targetCodes/count)。
- **约束**：保存的是该次执行可展示的上下文，不会冻结上游数据库、历史范围或 handler；executedAt 是执行上下文生成时间，不等于数据日期。对象与原值/证据应成对存取，不在回看时加载当前指标名覆盖历史名称。
- **对应测试**：[MetricAnalysisServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java)、[AnalysisResultPaginationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultPaginationTest.java)、[analysis-execution.test.cjs](../../../frontend/tests/analysis-execution.test.cjs)。
- **后续场景与建议**：三类分析**直接复用**；S-06/07/B-06 证据封装做**兼容扩展**，加入原业务事件/版本/尝试身份；不能据 resolvedScope 声称已建历史成员服务。

<a id="cap-18"></a>
## CAP-18：同次分析完整结果缓存、排序与分页

- **语义、归属与入口**：A/support [AnalysisResultCache](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisResultCache.java) 的 store/page/all/orderedPage；Redis Hash 存 meta 和结果行，排序索引引用原始行。
- **已有调用方**：筛选、排行、对比的本次结果浏览及保存。这里的“完整”指业务输出集合：排行已执行 TopN 裁剪，不是全部候选。
- **输入输出**：ResultType、queryId、执行请求/上下文、输出 rows→有 TTL 的结果；queryId+页/排序→原次数据分页，缓存空结果仍有 meta。
- **约束**：默认 TTL 1800 秒，最大页长 200；过期返回业务错误 41001，不重新求值。写入和 TTL 用 Redis 事务，排序 Lua 防止复活过期 Hash；未据此获得数据库持久性。key 无用户维度，不能当多用户授权或账户隔离；all 会读取全部输出。
- **对应测试**：[AnalysisResultPaginationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultPaginationTest.java) 使用 fixture；[AnalysisResultCacheIntegrationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultCacheIntegrationTest.java) 为真实 Redis 条件集成入口；[analysis-pagination.test.cjs](../../../frontend/tests/analysis-pagination.test.cjs)。不得把 fixture 通过记为 Redis 集成通过。
- **后续场景与建议**：研究页面结果浏览**直接复用**；新增结果类型/归属隔离需**兼容扩展**。**不应复用**临时 queryId 作为 S/B 必需运行输入、长期结果或账户状态。

<a id="cap-19"></a>
## CAP-19：V2 原结果快照、最近记录与精确 JSON

- **语义、归属与入口**：A-13 [AnalysisSnapshotStore](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java)、[AnalysisParameterCodec](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisParameterCodec.java)、[AppResultMapper](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/mapper/AppResultMapper.java)。
- **已有调用方**：三类分析保存/恢复、AnalysisHistoryController 最近记录；Codec 支持请求与快照读回。
- **输入输出**：由业务服务从服务端缓存取得原请求、全部输出、execution 和规范化 viewState→app_result 单行完整 V2 JSON/resultId；resultId→原结果；recent→按原执行时间最近 10 条摘要。BigDecimal 通过存储专用包装成对写入/恢复。
- **约束**：确定性 resultId 基于类型/queryId/viewState 去重，并处理唯一冲突；不是配置版本号。只接收现有 V2 形状，VERIFIED 表示来自服务端执行缓存，不证明数据质量、账户权限或上游已验收。分页需先加载整个快照 JSON；无 Redis/MySQL 分布式事务；存储包装不应泄漏为新公共协议。
- **对应测试**：[AnalysisResultPaginationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultPaginationTest.java)、[AnalysisExecutionMySqlTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisExecutionMySqlTest.java)、[analysis-execution.test.cjs](../../../frontend/tests/analysis-execution.test.cjs)；前两者分别含替身及条件 MySQL 验证入口，实际结果须逐次核验。
- **后续场景与建议**：A 三类原结果**直接复用**；S 诊断/B 结果快照可**兼容扩展**版本化序列化及原结果读取模式，业务表/身份/授权仍归 S/B。**不应复用**app_result 原样存 H 账本、净值修订、策略发布版本或海量回测明细。

<a id="cap-20"></a>
## CAP-20：规则评估提交复核、提醒及标签来源

- **语义与归属**：A-05/06/14 的业务能力：远程计算后复核版本与绑定，通知去重，来源隔离，合成标的当前有效标签；不承担账户入账。
- **实际入口**：[AlertEvaluationWriter](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AlertEvaluationWriter.java)、[TagEvaluationWriter](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/TagEvaluationWriter.java)、[TagService](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java)、[AlertMessageServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertMessageServiceImpl.java)、[TagQueryMapper](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/mapper/TagQueryMapper.java)。
- **已有调用方**：规则定时/手动评估、手工/规则标签管理；股票/指数详情近期提醒、标的标签及来源反查。
- **输入输出**：带 rule/configVersion/binding 与标签激活/修订/租约身份的 WorkItem/Ticket + 同次求值结果→运行水位、唯一提醒、独立标签来源及有效状态；recent 读原消息证据，limit 为 1～50。
- **约束**：提醒消息身份包含规则/绑定/版本/数据时点/输入指纹；同水位不再次通知，标签可同周期更新。Tag claim 使用租约，提交复核；这些锁/租约语义与账户修订不同。一规则最多一个标签；手工来源共享且非用户隔离；有效视图 ACTIVE 优先于 PENDING，来源行历史 state 不等于当前有效标签。来源证据可更新，不是完整评估日志。最近提醒未形成已读/处理全生命周期。
- **对应测试**：[AlertMessageServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertMessageServiceTest.java)、[AlertRuleLifecycleIntegrationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertRuleLifecycleIntegrationTest.java)、[TagIntegrationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TagIntegrationTest.java)、[tag.test.cjs](../../../frontend/tests/tag.test.cjs)、[alert-rule.test.cjs](../../../frontend/tests/alert-rule.test.cjs)。旧集成记录有观察点引用/年度增长单位错误，浏览器有超时，见 [03-04](../modules/A/03-04-issues.md) 与 [03-06](../modules/A/03-06-issues.md)；不是全场景已通过。
- **后续场景与建议**：新研究页查询标的标签/提醒可**直接复用**当前 API。S-05/H-09 的“远程计算外置、提交时复核版本/租约”**仅参考设计**；B-06 结果标签应按结果身份建设，不能塞入 target_tag_source。**不应复用**标签租约或消息去重键证明交易和资金仅入账一次。

## 版本和结果的语义对照

| 现有标识/对象 | 能说明什么 | 不能说明什么 |
| --- | --- | --- |
| TaskTemplateVersion/DataTypeVersion | 采集字段定义或逻辑字段发布快照 | 历史 Python 实现、不可变策略依赖闭包 |
| execution_config_snapshot/runId | 某次采集配置证据及运行身份 | 全部动态参数/来源内容/规则可重放 |
| configVersion/activationVersion/revision/lease | 相应规则、标签状态与并发有效性 | 全局版本、账户状态修订、持久任务租约 |
| schemaVersion=2 | JSON 协议形状 | 业务定义第二版或数据第二版 |
| calculationVersion | 当前计算规则版本声明 | 相应历史二进制/源码制品可执行 |
| planHash/inputFingerprint | 计划或输入摘要一致性 | 来源数据完整冻结、多库快照或完整血缘 |
| queryId/executionId | 一次分析及其临时结果定位 | 长期结果可用、完整策略候选或授权 |
| resultId/V2 snapshot | 已保存原结果及展示依据 | 账户账本、可恢复运行状态、任意旧协议兼容 |
| 详情 dataVersion | 当前展示所用日期标记 | Dataset 内容版本或不可变发布版本 |
