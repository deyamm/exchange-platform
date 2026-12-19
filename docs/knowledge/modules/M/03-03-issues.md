# 任务 03-03 遗留问题与验证记录

核验日期：2026-12-15（Asia/Shanghai）。范围：M-08、M-09。基线：`exchange-platform/master/c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。本次仅知识沉淀，不修改业务代码、不修复以下问题。

## 遗留问题清单

“未实现”指本次仓库源码/迁移/入口检索未发现；“静态识别”不等于生产故障已复现。

| 编号 | 模块/性质 | 已核验证据与影响 |
|---|---|---|
| E-01 | M-08；部分实现 | 缺统一查询入口/结果分区；数据集后端筛选比页面多，监控只三 Tab。目录、监控、执行详情分散。[DatasetPage](../../../../frontend/src/views/collectionMonitor/dataset/DatasetPage.vue)、[MonitorPage](../../../../frontend/src/views/collectionMonitor/monitor/MonitorPage.vue)、[DatasetController](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/controller/DatasetController.java#L54) |
| E-02 | M-08；契约不一致 | queryResults 声明 `/api/v1/collection/monitor/results`，采集 Controller 未见该路由，前端未见其页面消费者；独立摘要检索/结果明细页面未形成。摘要仍可从运行详情及数据集详情读取。[queryApi](../../../../frontend/src/api/monitor/queryApi.ts#L29)、[TaskRunController](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/controller/TaskRunController.java#L102) |
| E-03 | M-08；静态识别 | 三类留痕接收 taskCode 但服务不用；logLevel 在 Controller 未传下去。用户只填任务可能仍读全局记录；需另行修复才可依赖任务过滤。主题/类型/异常类型/处理状态筛选未形成。[MonitorController](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/controller/MonitorController.java#L38)、[MonitorServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/MonitorServiceImpl.java#L69) |
| E-04 | M-08/M-09；上游数据完整性 | 回调未写 logContent/traceId，问题/异常列表整体 JSON 存 message，类型和样本/上下文为空；Converter 又未复制 exceptionContext；问题表 dataTypeCode 展示无来源。查询接口存在不保证诊断内容可用。[callback](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L324)、[Converter](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/converter/ExecutionConverter.java#L97)、[MonitorPage](../../../../frontend/src/views/collectionMonitor/monitor/MonitorPage.vue) |
| E-05 | M-08；部分/未实现 | Dataset 后端详情有 latestTaskRun/latestResultSummary，页面未显示；未发现按任务聚合运行概况专用能力。[getDetail](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java#L208)、[DatasetDetailPage](../../../../frontend/src/views/collectionMonitor/dataset/DatasetDetailPage.vue)、[MonitorController](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/controller/MonitorController.java) |
| E-06 | M-09；入口契约不一致 | TracePage 未在当前 route.ts 注册；默认 themeConfig.isRequestRoutes=false；getTrace 请求多一段 `/task-runs`，实际后端为 `/monitor/{runId}/trace`。未发现从任务/结果/异常页面跳转 TracePage 的调用。部署动态菜单未核验。[TracePage](../../../../frontend/src/views/collectionMonitor/monitor/TracePage.vue)、[queryApi](../../../../frontend/src/api/monitor/queryApi.ts#L58)、[route](../../../../frontend/src/router/route.ts#L300)、[themeConfig](../../../../frontend/src/stores/themeConfig.ts#L134)、[Controller](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/controller/MonitorController.java#L93) |
| E-07 | M-09；展示契约不一致 | 前端读 taskTemplateVersionNo/dataTypeVersionNo 和顶层 storageMappingCode/executionParamsJson；Java 返回 taskTemplateVersion/dataTypeVersion/snapshotContent；嵌套 JSON 未解析。taskRun.datasetCode 未由 Converter 赋值，实际在 snapshot 上；templateVersion 虽返回但页面未展示。[TracePage](../../../../frontend/src/views/collectionMonitor/monitor/TracePage.vue#L26)、[SnapshotView](../../../../backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/response/execution/ExecutionConfigSnapshotView.java)、[Converter](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/converter/ExecutionConverter.java#L23) |
| E-08 | M-09；历史检索/异常路径 | triggerType 虽被 Controller 接收但未进入查询 wrapper；缺主题/类型条件。getTrace 缺 snapshot 时继续解引用，存在空指针路径，未运行复现；转换为 Integer 的非空判断不能验证 int 版本有效性。[queryTaskRuns](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L243)、[getTrace](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/MonitorServiceImpl.java#L142) |
| E-09 | M-09；追溯不完整 | 快照有配置/映射/列/版本编号，但未加载 DataTypeVersion 字段内容，无规则版本/内容持久化及聚合，也无 Dataset 对象；Python 可接外置 cleaningRules 不补足链路。Trace 页仅显示三类留痕数量。[Snapshot 生成](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L517)、[TraceView](../../../../backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/response/monitor/TraceView.java)、[clean](../../../../data-server/app/tasks/pipeline/base_collector.py#L202) |
| E-10 | M-08/M-09；版本/重试限制 | Snapshot 保存 token 而运行时展开当前主数据，未保存展开实值；FAILED 同 runId 重试，无 attempt；回调重复 insert 摘要且无终态防重，摘要查询无排序 LIMIT 1，不能保证唯一最新。failureCount 取异常计数，非全部清洗问题行。[buildExecuteRequest](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L552)、[TokenResolver](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/MasterDataTokenResolver.java#L29)、[V16](../../../../backend/data-collection/data-collection-server/src/main/resources/db/migration/V16__create_result_summary_table.sql)、[成功结果](../../../../data-server/app/tasks/pipeline/base_collector.py#L225) |
| E-11 | M-08/M-09；数据归属/保留限制 | Dataset 后续成功执行覆盖当前版本与来源；物理 APPEND/UPSERT 未形成 runId 历史行切片。删除运行同时删快照，无关联保留保护；Trace 全量留痕缺容量边界，不是完整审计归档服务。[登记](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java#L141)、[删除](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L228)、[writer](../../../../data-server/app/tasks/pipeline/writer.py)、[getTrace](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/MonitorServiceImpl.java#L142) |
| E-12 | 两模块；尚未验证 | 未运行页面/API/MySQL/Flyway/真实回调链；无专用查询/追溯测试发现；日期时区、事务隔离、并发/迟到回调、超大整数、权限与脱敏尚未核验。既有邻接测试不能补足这些证据 |
| E-13 | 文档交接限制 | docs 被现有 .gitignore 忽略；4 份本次成果依赖工作区保留，普通 git status/detect_changes 不包含它们。未改忽略规则、未强制纳入 Git。核验开始已有三份计划文件删除，本次保持不动 |

## GitNexus 使用与证据边界

使用 [gitnexus-exploring 技能](</home/deyam/.agents/skills/gitnexus-exploring/SKILL.md>)。通过 HTTP MCP list_repos 绑定唯一仓库 exchange-platform（容器路径 /workspace），读取 context resource，所有查询显式指定 repo；Docker wrapper status 返回 up-to-date、contentDrift=current、runnerIdentity=current，索引提交与本次 HEAD 一致，未重建索引。

query 定位 MonitorServiceImpl、快照/摘要、Dataset 读取及测试；中文检索返回 CJK 分词警告且追溯关键词无结果，改用英文类名定位。部分结果有异常路径元数据；context 确认 getTrace、DatasetServiceImpl.getDetail，query_rows context 未找到。没有把“图谱无结果”当未实现证明；无实现结论另检索 Controller/Service、前端路由/API、实体、迁移及测试（含忽略项）。

trace 最初 queryExecutionTrace → toSnapshotView 返回异常路径/no_path，文件提示 CLI 又未找到起点；随后 HTTP MCP 显式 source/target 文件确认 getTrace → toSnapshotView 单 CALLS 边。Controller 调用、DTO、HTTP、JSON 字段及动态主数据展开以实际源码补核，图谱结果不证明完整业务依赖或运行正确性。本次没有业务符号修改/公共接口重构，因此未作变更 impact 或启动额外索引写入器。

## 本次测试与验证

目录：`/tmp/task03-03-verification/`。环境：Java 17.0.15、Maven 3.9.15、Node 22.22.2、现有 Conda Python 3.11.15；未安装依赖。测试只使用临时后端副本、Mockito DAO、内存 SQLite/engine 替身或前端 API 桩；没有启动业务应用、访问正式库/数据源、执行迁移或调用写接口。

| 检查 | 实际命令和结果 | 覆盖边界 |
|---|---|---|
| Java | `/tmp/task03-03-verification/backend` 下 `mvn -o -B -ntp -pl data-collection/data-collection-server -am -Dtest=DatasetTemporalMetadataTest -Dsurefire.failIfNoSpecifiedTests=false test`，退出 0；3 项通过、0 失败/错误/跳过。日志 java-test.log | [DatasetTemporalMetadataTest](../../../../backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java)，校验元数据及执行绑定；不验证查询/Trace |
| Python | `data-server` 下 `timeout -s KILL 50s env PYTHONPATH=.:tests /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest test_dataset_read_service.DatasetReadTest -v`，退出 0；7 项通过。日志 python-test.log | [DatasetReadTest](../../../../data-server/tests/test_dataset_read_service.py#L77)，隔离读取/过滤/分页/null/参数校验；未运行同文件 HTTP 类或全量套件 |
| 前端 | 仓库根 `node --test frontend/tests/dataset-metric-metadata.test.cjs`，退出 0；TAP 文件级 pass=1、fail=0。日志 frontend-test.log | [元数据脚本测试](../../../../frontend/tests/dataset-metric-metadata.test.cjs)，不计作两个独立 TAP 项或完整浏览器链路；测试文件受忽略规则覆盖 |

未新增测试。未发现 MonitorService/getTrace、三类留痕查询、queryTaskRuns、TracePage 的专用既有测试；本次未用其他任务旧日志充当验证记录。文档任务且未改业务代码，相关子集通过后不重复全量构建。

## 文档与工作区交接检查

两份模块文档均具备完整 1～12 节；四份成果的本地文件链接均存在，模块证据编号无缺失。对 source-before.json 中 918 个源码、配置、契约和测试文件逐一复核 SHA-256，变化为 0；检查记录在 `/tmp/task03-03-verification/final-check.json`。

编辑后 HTTP MCP detect_changes(scope=all) 返回 changed_files=3、changed_count=0、affected_count=0、risk_level=low，无 changed_symbols/affected_processes。三项仍为任务开始时已有计划文档删除；本次四份新增文档受 docs 忽略规则覆盖，另作上述文档检查。最终 GitNexus status 仍为 up-to-date、contentDrift=current。没有提交文件、改动忽略规则或业务代码，也未将图谱零变更作为运行正确性证明。
