# 任务执行、版本与结果管理

核验日期：2026-12-16（Asia/Shanghai）；代码基线 `master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。复用建议基于当前源码；测试存在、前期运行与本次运行分别说明，汇总见[验证记录](../../bootstrap/REUSE_GAP_ANALYSIS.md#validation)。

<a id="cap-08"></a>
## CAP-08 同次执行上下文、临时缓存与持久分析快照

- **能力名称与业务语义：** 将一次分析的请求、实际范围、展示定义及原结果配对保存；Redis 服务同次分页，MySQL 服务明确保存后的回看。
- **当前实现入口：** [AnalysisExecutionContextFactory](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisExecutionContextFactory.java) 的 create；[AnalysisResultCache](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisResultCache.java) 的 store/page/all/orderedPage；[AnalysisSnapshotStore](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java) 的 save/read/recent；[AnalysisParameterCodec](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisParameterCodec.java)；[AppResultMapper](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/mapper/AppResultMapper.java)；[AnalysisHistoryController](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/AnalysisHistoryController.java)。
- **归属：** A-10～A-12 生产分析结果，A-13 消费保存/回看，A-15 消费证据；是 analytics 内部支持层。
- **已有调用方：** 三个分析服务及前端 useAnalysisExecution/AnalysisExecutionControls；A-14 的提醒/标签来源是另一种读模型，不由此快照服务统一管理。
- **输入输出与约束：** create(request,resolvedCodes,evaluation) → V2 execution（沿用 evaluation.executionId，冻结 request/displayMetadata/resolvedScope）；cache(type,queryId,rows,execution) → 结果页，默认 TTL=1800 秒、最大页长200、41001表示过期。Redis Hash/排序索引引用原行，空结果仍存 meta；无用户维度。save 只从服务端缓存读取完整结果，以 result type+queryId+规范化 viewState 生成确定性 resultId，单行 app_result JSON 保存 request/result/execution/viewState，唯一键冲突复查去重。read 仅接受 V2，移除 queryId，按 resultId 回看；recent 取最近10条摘要。BigDecimal 包装/还原必须用 codec 成对完成，不把存储包装作为对外协议。VERIFIED 仅证明服务端保存来源；不是数据验收或身份授权。MySQL 与 Redis 无跨库原子提交；大快照分页需先读全量 JSON。
- **对应测试：** [AnalysisResultPaginationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultPaginationTest.java)覆盖 Mock 保存/恢复；[AnalysisExecutionMySqlTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisExecutionMySqlTest.java)覆盖精度、8路重复保存、10000行回读和最近摘要；[AnalysisResultCacheIntegrationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultCacheIntegrationTest.java)覆盖真实临时 Redis 的 TTL/空结果/排序。后两类有显式系统属性开关，默认跳过；[03-06 前期记录](../modules/A/03-06-issues.md)分别有1/4项通过，本次不计为重新执行。前端 analysis-execution 有旧 copyRule 失败。
- **后续场景：** P/S/B/H 的结果展示可采用“原请求+实际输入+原结果+证据”的形状；B-06 保存大量净值/成交/持仓明细需新持久存储设计；不能直接扩展单行 JSON 承担账户事实。
- **复用建议：** 现有三类分析**直接复用**；新增业务结果类型/归属/有界明细查询需**兼容扩展或独立业务存储**。queryId、最近十条和 V2 分析快照**不应复用**为策略运行账本、回测任务状态或不可变配置版本库。

<a id="cap-09"></a>
## CAP-09 采集任务注册、分批执行与跨语言结果

- **能力名称与业务语义：** 注册采集模板/handler，创建运行并下发执行上下文，分批标准化/清洗/写入后回调摘要和留痕。
- **当前实现入口：** [ExecutionServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java) 的 createTaskRun/executeTaskRun/processTaskRunCallback；[DataServiceClient](../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java) 的 fetchCurrentTaskTemplates/executeTaskRunByServer；[TaskRunExecuteRequest](../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/dto/TaskRunExecuteRequest.java)、[TaskExecuteResult](../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/dto/TaskExecuteResult.java)；Python [core/registry.py](../../../data-server/app/core/registry.py)、[api/v1/collection/collection_api.py](../../../data-server/app/api/v1/collection/collection_api.py)、[service/collection/task_run_service.py](../../../data-server/app/service/collection/task_run_service.py)、[client/spring_client.py](../../../data-server/app/client/spring_client.py)；分批处理在 [tasks/pipeline/base_collector.py](../../../data-server/app/tasks/pipeline/base_collector.py)。
- **归属：** M-01 模板目录、M-05 调度、M-06 任务执行、M-07 结果登记。TaskRun 属于采集业务，不是所有异步业务的共同运行实体。
- **已有调用方：** 当前基础数据/行情等采集任务模块注册模板和 handler，M 执行页面与 ExecutionSchedulerJob 发起，Monitor 读取结果；当前无策略/回测消费者。
- **输入输出与约束：** taskCode/handlerName/runId/模板版本/参数/映射 → HTTP RUNNING 受理、后台执行、最终 TaskRunResult 回调（camelCase，含计数、位置、摘要、问题/日志）。Registry 内存按键覆盖、按当前 handler 路由，版本号不加载历史代码。BackgroundTasks 不持久恢复；SpringClient 目前单次回调且不 raise_for_status；Java 没有完整终态/重复/迟到回调防护。requestId 的创建防重不覆盖执行。流水线每批独立提交：[tasks/pipeline/normalize.py](../../../data-server/app/tasks/pipeline/normalize.py)的日期/Decimal转换可局部复用，[tasks/pipeline/clean.py](../../../data-server/app/tasks/pipeline/clean.py)只有基础行规则且规则配置未闭环，[tasks/pipeline/writer.py](../../../data-server/app/tasks/pipeline/writer.py)按schema路由 APPEND/UPSERT，批内去重关闭、无整任务回滚，不是账户账务 writer。
- **对应测试：** 未定位 M 创建→调度→Python执行→回调→Dataset登记的专属闭环套件；现有 DatasetTemporalMetadataTest 和 DatasetReadTest 仅覆盖下游元数据/读数。test_converged_analysis 是财务/行情表达式测试，**不覆盖采集任务执行**。M-01/05～07 前期记录也明确此测试缺口。
- **后续场景：** S-05 可参考模板声明/登记；S-06、B-01 可参考运行身份、受理与最终结果分离；H-06 估值任务可参考有界批处理。不同业务需自己的持久状态与错误语义。
- **复用建议：** 模板声明、DTO映射和纯转换函数**兼容扩展**；采集执行/回调**仅参考设计**。当前 BackgroundTasks、TaskRun 和 writer **不应直接复用**为回测运行器或账户入账服务。可靠执行、租约、重试/取消、回调幂等须另落实；此判定不指定新的队列产品。

<a id="cap-10"></a>
## CAP-10 模板/字段版本与执行配置快照

- **能力名称与业务语义：** 区分稳定业务编码、模板/字段发布版本与一次运行使用的配置证据，支持采集运行追溯。
- **当前实现入口：** [CollectionTaskServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java) 的模板同步版本识别；[DataTypeServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataTypeServiceImpl.java) 的字段发布快照；[ExecutionServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java) 的运行快照生成；[ExecutionConfigSnapshot](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/entity/execution/ExecutionConfigSnapshot.java)；[DatasetServiceImpl](../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java) 的 registerSuccessfulRun 和元数据读取。
- **归属：** M-01 模板、M-03 类型字段、M-05 配置快照、M-07 当前 Dataset，M-08/M-09 读取。A-05 configVersion、A-06 activationVersion、计算版本分别归其业务对象，不与这些版本合并。
- **已有调用方：** 执行请求/详情/Trace、Dataset 当前资产目录、分析元数据绑定。A-03 等配置主档没有统一配置历史服务。
- **输入输出与约束：** outputFields JSON 的 Java MD5 识别新模板版本（顺序/描述参与，只比较最新）；类型发布保存字段集合；runId关联配置/参数/映射/列及模板/类型版本；SUCCESS 回调按 datasetCode 登记当前资产。模板版本不保留完整历史可执行代码；快照不完整冻结规则内容、动态 MASTER 展开值，执行/回调仍有当前映射读取。Dataset 是当前态 upsert，无内容版本；登记与物理写入分事务，统计成功不是质量证明。不能承诺同参数重算得到原结果。
- **对应测试：** [DatasetTemporalMetadataTest](../../../backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java)覆盖3项时间元数据回读/校验/切换；无不可变制品、模板同步并发、运行快照完整回放或成功登记闭环专属测试。CAP-08 的分析快照测试不能替代本项验证。
- **后续场景：** P-01～P-03 组合版本、S-02/S-03 模板/策略版本、S-05 实现制品、B-01 冻结运行依赖和 H-06 估值快照可参考身份与快照分层。
- **复用建议：** 类型/字段版本读取**直接复用**；对象分层**仅参考设计**，历史版本选择、代码制品保留/删除保护、依赖摘要和内容快照需**兼容扩展或新增独立对象**。不应把字段哈希、展示 dataVersion、planHash 或 calculationVersion 当完整不可变业务版本。

<a id="cap-11"></a>
## CAP-11 标的标签、提醒来源与同次计算依据

- **能力名称与业务语义：** 按完整标的身份读取标签当前有效状态、独立来源、最近提醒和当次计算依据。
- **当前实现入口：** [TagService](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java)、[TagEvaluationWriter](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/TagEvaluationWriter.java)、[AlertEvaluationWriter](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AlertEvaluationWriter.java)、[TagQueryMapper](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/mapper/TagQueryMapper.java)及 target_tag_effective 视图；[AlertMessageServiceImpl](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertMessageServiceImpl.java) 的最近提醒；[components/common/RecentAlertMessages.vue](../../../frontend/src/components/common/RecentAlertMessages.vue)、[components/common/AlertMessageCard.vue](../../../frontend/src/components/common/AlertMessageCard.vue)、[components/common/AnalysisEvidence.vue](../../../frontend/src/components/common/AnalysisEvidence.vue)。
- **归属：** A-05/A-06 产生规则/标签，A-14 查询来源，A-15 查询计算依据；消息和标签来源归 analytics，Dataset归 M。
- **已有调用方：** 标签管理、提醒规则及来源弹窗，股票/指数详情、筛选/排行/对比明细；服务端计算写入通过专用 writer 事务/版本复核。
- **输入输出与约束：** tagCode+type+code/sourceId 或规则绑定 → 有效状态/来源/最近证据；targetType+targetCode+limit(1～50) → 原提醒及名称快照。有效视图按来源/版本/新鲜度聚合，历史来源 state 不等于当前有效状态；手工来源共享，单规则最多一个标签，非完整历史审计。提醒幂等键是 rule/binding/version/dataTime/fingerprint 的特定业务身份，不能当通用幂等键。计算依据须与 metadata/指纹配对，FULL/AUTO才有更完整输入，详情 build_meta 的日期/三库概述不是字段级血缘。
- **对应测试：** [TagIntegrationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TagIntegrationTest.java)、[AlertRuleLifecycleIntegrationTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertRuleLifecycleIntegrationTest.java)、[AlertMessageServiceTest](../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertMessageServiceTest.java)、[tag.test](../../../frontend/tests/tag.test.cjs)、[alert-rule.test](../../../frontend/tests/alert-rule.test.cjs)、[temporal-metric.test](../../../frontend/tests/temporal-metric.test.cjs)；前期 TagIntegration 年度增长场景有单位/语义错误，套件非全过；详见[03-06记录](../modules/A/03-06-issues.md)。
- **后续场景：** S-07 决策依据、S-08 运行异常及 P-03 候选解释可采用证据组件；B-06 回测标签为任务字符串集合，不能直接复用绑定市场标的的标签表。
- **复用建议：** 当前标的查询和证据展示**直接复用**；其他实体的标签、运行事件、历史审计**仅参考设计**。专用 writer 的版本复核思想可兼容扩展，不能绕过其业务约束调用作通用提交器。

证据延伸：[M 执行候选](../modules/M/03-02-common-capabilities.md)、[M 追溯候选](../modules/M/03-03-common-capabilities.md)、[A 回看/证据候选](../modules/A/03-06-common-capabilities.md)。
