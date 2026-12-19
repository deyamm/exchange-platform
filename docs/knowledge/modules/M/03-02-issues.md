# 任务 03-02 遗留问题与验证记录

核验日期：2026-12-15（Asia/Shanghai）。范围：[M-05](M-05.md)、[M-06](M-06.md)、[M-07](M-07.md)；基线 `master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。以下为实现差距/使用限制，未进行业务修复，不表示都属于概要设计本期承诺。

## 遗留问题清单

| 编号 | 模块/性质 | 已核验事实、影响与证据 |
|---|---|---|
| E-01 | M-05；部分实现 | UI 按当前模板显示参数，Java 只检查配置存在，不按配置启用状态、模板参数模式或 taskCode 一致性校验；其他调用方不能依赖 UI 约束。[ExecutionServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L388)、[TaskRunCreateDialog](../../../../frontend/src/views/collectionexecute/execution/TaskRunCreateDialog.vue#L483) |
| E-02 | M-05；调度可靠性限制 | 调度先提交任务后条件更新游标，未预先抢占/校验更新数量；没有调度时刻唯一键。同一运行的执行也先读状态后提交，存在并发重复风险，未做运行复现。[Job](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/scheduler/ExecutionSchedulerJob.java#L77)、[executeTaskRun](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L174) |
| E-03 | M-05；设计/展示口径差异 | “交易日”为 MON-FRI；prevDate/nextDate 按实际处理日，fireDate 按计划日。日期积压、节假日和 cron 字段步进不能当作交易日历/精确时长间隔。[schedule.ts](../../../../frontend/src/utils/schedule.ts#L14)、[Job](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/scheduler/ExecutionSchedulerJob.java#L170) |
| E-04 | M-05/M-07；快照与版本限制 | 快照无完整规则/模板/类型字段内容，registry 只按当前 handlerName 路由；执行/回调重新读取当前映射，校验/登记可能偏离实际快照写入位置。配置变更后重试不能承诺历史重放。[ExecutionServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L474)、[registry.py](../../../../data-server/app/core/registry.py) |
| E-05 | M-05；动态依赖限制 | MASTER 参数在执行时读取当前发布主数据、解析值不回写快照；解析在 Python 调用 try/catch 之外，失败不走设置 FAILED 的分支。[MasterDataTokenResolver](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/MasterDataTokenResolver.java)、[buildExecuteRequest](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L556) |
| E-06 | M-06/M-04；规则闭环未实现 | ruleCodesJson 未转换为 cleaningRules/发布版本内容，基础清洗函数存在不能证明配置规则生效。承接任务 03-01 的 Q-04/Q-12。[M-04](M-04.md)、[base_collector.py](../../../../data-server/app/tasks/pipeline/base_collector.py#L202) |
| E-07 | M-06；存储与结果限制 | 批内去重被注释，每批独立事务；后批失败不能回滚前批；writer 返回 len(rows)，非净新增数；不具备完整 OVERWRITE。[normalize.py](../../../../data-server/app/tasks/pipeline/normalize.py)、[writer.py](../../../../data-server/app/tasks/pipeline/writer.py) |
| E-08 | M-06/M-07；投递及计数限制 | BackgroundTasks 无持久恢复/执行去重；回调一次发送且不 raise_for_status、不重试。主流程 problems.extend 绕过 add_problems；问题计数/上限不可靠，failureCount 是异常次数，有问题仍可 SUCCESS。[TaskRunService](../../../../data-server/app/service/collection/task_run_service.py)、[SpringClient](../../../../data-server/app/client/spring_client.py)、[base_collector.py](../../../../data-server/app/tasks/pipeline/base_collector.py)、[TaskRuntime](../../../../data-server/app/tasks/pipeline/task_runtime.py) |
| E-09 | M-07；状态/幂等部分实现 | PENDING 仅用于定时创建响应视图，未见运行记录进入该状态及完整状态变更历史；回调无终态校验/防重，result_summary.run_id 无唯一键；重复/迟到回调和快速回调与 RUNNING 更新竞态可能覆盖终态。详情 LIMIT 1 不保证最新摘要。[callback](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L314)、[ExecutionConverter](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/converter/ExecutionConverter.java#L123)、[V16](../../../../backend/data-collection/data-collection-server/src/main/resources/db/migration/V16__create_result_summary_table.sql) |
| E-10 | M-07；日志/身份/异常边界部分实现 | RunLog.logContent 未写，问题/异常按包保存且类型/上下文为空；datasetCode/表名匹配检查未完整覆盖数据源/schema，登记读当前配置。registerSuccessfulRun 有 REQUIRES_NEW 与捕获，但登记前读取配置/映射在捕获外，不能承诺所有异常均保留外层成功结果。[callback](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L314) |
| E-11 | M-07；设计一对一/统计部分实现 | V29 删除映射 datasetCode 唯一索引，前置校验仅条件比较 table_name；统计异常空 catch，可能保留旧值。统计/登记成功均不能当作数据质量验收。[DatasetServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java#L115)、[统计](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java#L758)、[V29](../../../../backend/data-collection/data-collection-server/src/main/resources/db/migration/V29__alter_storage_mapping_drop_dataset_index.sql) |
| E-12 | M-07；删除及错误信息限制 | 后端删除运行仅删运行/快照，无 RUNNING/引用保护或关联清理；可能断开 Dataset 来源。Python str(exc) 与 Java 异常直接保存，未发现统一业务化/脱敏，不应直接当作适合公开展示的信息。[ExecutionServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L228)、[TaskRunService](../../../../data-server/app/service/collection/task_run_service.py) |
| E-13 | 全部；尚未验证 | 无本次真实采集、MySQL writer、Flyway、跨语言 HTTP、callback 幂等/乱序、登记/统计和 Spring 事务运行证据。已有测试通过不补足主链路验收；未发现上述链路专用既有测试 |
| E-14 | 文档交接限制 | docs 被现有 .gitignore 忽略；本次 5 份成果需通过工作区保留才能被后续窗口使用。未修改忽略规则、未强制加入 Git。原有三份计划文档删除保持不动 |

## GitNexus 使用与证据边界

使用 [gitnexus-exploring 技能](</home/deyam/.agents/skills/gitnexus-exploring/SKILL.md>)。HTTP MCP list_repos 返回唯一仓库 exchange-platform（Docker 路径 /workspace），后续 query/context/trace 显式绑定该仓库；读取 context resource，host wrapper `gitnexus-docker status --json` 返回 up-to-date、contentDrift=current、runnerIdentity=current，索引提交与当前 HEAD 一致，未重建或运行索引写入器。

query 用于定位 ExecutionSchedulerJob、ExecutionServiceImpl、DataServiceClient、collection_api 和结果对象；部分 Python/测试关键词返回弱相关或异常元数据，测试入口以实际文件补核。context 核对 executeTaskRun、registerSuccessfulRun 等；接口/依赖注入调用被标记 lower-bound，未将调用方数量视为完整依赖。

trace 确认 Java executeTaskRun → DataServiceClient.executeTaskRunByServer（单个 CALLS 边）。Python task_run_executor → write_rows 返回 no_path、truncated=true，且中间定位异常；不据此判断链路不存在。跨语言 HTTP 路径、字段别名、registry 动态 handler、写入和回调均以实际源码交叉确认。

## 本次验证记录

验证目录：`/tmp/task03-02-verification/`。环境：Java 17.0.15、Maven 3.9.15、Node 22.22.2、现有 Conda Python 3.11.15；未安装或升级依赖。后端源码复制到临时目录且排除 target，Maven 离线运行；Python 使用 SQLite/engine 替身，Java 使用 Mockito DAO，前端使用现有测试脚本 API 桩。没有启动业务应用、执行迁移、调用真实数据源或回调。

| 检查 | 实际命令、结果 | 覆盖边界 |
|---|---|---|
| Java 元数据既有测试 | 临时 backend 下 `mvn -o -B -ntp -pl data-collection/data-collection-server -am -Dtest=DatasetTemporalMetadataTest -Dsurefire.failIfNoSpecifiedTests=false test`；退出 0，3 项通过、0 失败/错误/跳过；日志 java-test.log | 元数据保存/校验/执行绑定；未覆盖运行创建/执行/回调/登记。源文件 [DatasetTemporalMetadataTest](../../../../backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java) |
| Python 下游读取既有测试 | data-server 下 `timeout -s KILL 50s env PYTHONPATH=.:tests /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest test_dataset_read_service.DatasetReadTest -v`；退出 0，7 项通过；日志 python-test.log | 单类隔离 SQLite 读取；未运行同文件 HTTP 测试类或全量套件，不验证采集/物理写入。[test_dataset_read_service.py](../../../../data-server/tests/test_dataset_read_service.py) |
| 前端元数据既有测试 | 仓库根 `node --test frontend/tests/dataset-metric-metadata.test.cjs`；退出 0，TAP 文件级 pass=1、fail=0；日志 frontend-test.log | 脚本含 Dataset 元数据表单和指标字段语义测试，实际报告只有测试文件进程级统计，不宣称两个独立 TAP 用例或浏览器交互通过。该测试文件被 Git 忽略。[脚本](../../../../frontend/tests/dataset-metric-metadata.test.cjs) |

本次不重复全量构建/测试：未修改业务源码，现有相关测试执行已完成；未将 bootstrap 或任务 03-01 的测试结果算成本次结果。无调度/采集流水线专用既有测试可直接补足主链路，故如实标注尚未验证。

## 文档与工作区交接检查

三份模块文档均具备完整 1～12 节，五份成果的本地相对链接均可解析。对核验前 source-before.json 记录的 918 个源码、配置、契约和测试文件逐项复核 SHA-256，变化为 0；结果记录在 final-check.json。最终 Git 状态仍仅有开始时已存在的三份计划文档删除；未修改业务源码、输入文档或既有模块成果。

编辑后 HTTP MCP detect_changes(scope=all) 返回 changed_files=3、changed_count=0、affected_count=0、risk_level=low，无 changed_symbols/affected_processes。3 个文件为原有计划文档删除；五份成果受 docs 忽略规则覆盖，不在图谱检测范围内，已另做文档检查。本次未提交文件，也未将图谱无代码变更结果当作运行正确性证明。
