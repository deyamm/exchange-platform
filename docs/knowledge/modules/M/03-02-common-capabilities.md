# 任务 03-02 公共能力候选清单

核验日期：2026-12-15（Asia/Shanghai）。基线：`master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。范围：[M-05](M-05.md)、[M-06](M-06.md)、[M-07](M-07.md)。以下记录现有能力及限制，不是新增开发或抽取计划；与[任务 03-01 清单](03-01-common-capabilities.md)衔接，编号独立。

| 编号 | 能力与归属 | 已有调用/输入输出 | 复用限制与代码证据 |
|---|---|---|---|
| E-C01 | 周期表达式构建/展示；M-05 前端 | 调度创建页输入周期与时分秒，生成 Spring 六字段 cron | “交易日”只是 MON-FRI，不含节假日日历；间隔是 cron 字段步进，不能承诺持续时长间隔。[schedule.ts](../../../../frontend/src/utils/schedule.ts) |
| E-C02 | 递归动态参数解析；M-05 | Job 解析日期占位符；执行前 MasterDataTokenResolver 解析 MASTER 字符串 | 日期时间基准有计划时间/处理日期之分；主数据从分析服务读当前发布数据，解析值未回写快照，不是可重放参数快照。[ExecutionSchedulerJob](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/scheduler/ExecutionSchedulerJob.java)、[MasterDataTokenResolver](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/MasterDataTokenResolver.java) |
| E-C03 | 运行身份及配置快照；M-05（承接 C-10） | 一个 runId 关联配置/参数/映射/列和版本号；M-06 消费 | 缺规则版本内容与历史处理器代码；执行及登记仍读当前映射。requestId 只覆盖创建防重，不覆盖执行/回调。[ExecutionServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java) |
| E-C04 | 分批采集流水线；M-06 | handler → BaseCollectTask，collect_batches → normalize/clean/map/write → TaskRunResult | BackgroundTasks 非持久队列；每批独立提交，不能保证整任务回滚/重放。[base_collector.py](../../../../data-server/app/tasks/pipeline/base_collector.py) |
| E-C05 | 字段转换/受限写入；M-06（承接 C-07～09） | 两层 normalize；write_rows 消费映射及物理行 | Decimal/日期转换可复用；批内去重关闭；MySQL APPEND/UPSERT、schema 固定路由；返回提交行数而非净新增数，清洗规则码未接通规则内容。[normalize.py](../../../../data-server/app/tasks/pipeline/normalize.py)、[writer.py](../../../../data-server/app/tasks/pipeline/writer.py)、[clean.py](../../../../data-server/app/tasks/pipeline/clean.py) |
| E-C06 | 跨语言执行结果模型；M-06/M-07 | Java DTO ↔ Pydantic camelCase；RUNNING 受理及最终 callback | 结果契约有摘要/位置/问题，但无回调幂等、重试或投递确认保证，最终 PARTIAL_SUCCESS 没有独立语义。[Java DTO](../../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/dto/TaskExecuteResult.java)、[Python 模型](../../../../data-server/app/schemas/collection_task/task_template.py)、[SpringClient](../../../../data-server/app/client/spring_client.py) |
| E-C07 | 稳定数据集登记；M-07 | SUCCESS 后按 datasetCode 建档/更新，按执行模板版本保持 assetType | 只表示当前资产；身份/物理位置比较不完整、登记与写入分事务、登记异常仅服务日志，不是质量合格证明或内容版本库。[DatasetServiceImpl.registerSuccessfulRun](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java#L135) |
| E-C08 | 结构化元数据及分析执行绑定；M-07 | Dataset 当前字段结构、元数据、指标配置/执行绑定供分析域使用 | 当前态 upsert，不维护元数据历史；统计失败静默；Java/Python/前端已有相邻测试通过，覆盖不含登记闭环。[DatasetServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java)、[DatasetTemporalMetadataTest](../../../../backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java) |

尚不能列为已具备的公共能力：可靠任务队列、分布式调度租约、全链路仅执行一次、回调幂等/补偿、完整状态审计、历史 Python 代码回放、跨语言/跨批原子事务和 Dataset 内容版本。验证范围与遗留事项见[问题清单](03-02-issues.md)。
