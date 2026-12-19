# 03-04 遗留问题清单与核验记录

核验日期：2026-12-16（Asia/Shanghai）。范围 A-01～A-06，代码基线 `c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。本次仅写知识文档，运行现有测试；不修复下列问题。

## 遗留问题

| 编号 | 模块/性质 | 已核验证据、影响及后续动作 |
|---|---|---|
| I-01 | A-02；部分实现 | 成员保存实际上替换全部组集合，与注释不一致；编辑页传 targetGroups，表单只处理 groupCodes+锁定组。多组关系可能被删除。需维护/测试任务明确正式语义，当前未运行复现。[WJ][WP][WF][WE] |
| I-02 | A-04；契约不一致 | UI/API 使用 fields/sortRules，Java 使用 fieldConfig/sortConfig，HTTP 无转换；保存/回显闭环不成立。实际 HTTP 对多余字段忽略还是拒绝未验证。[VF][VA][VE][VR][VV][HTTP] |
| I-03 | A-01/A-04；入口/消费缺口 | 静态路由未注册两页，appConfig 却重定向未注册场景页；默认 isRequestRoutes=false。动态菜单未验证；未找到目标展示页消费 ViewConfig。[RO][TH][VA] |
| I-04 | A-01/A-04；约束缺口 | 场景/视图保存 Controller 未 @Valid；排序号未用于场景查询；场景删除无视图引用保护，视图无场景有效性、JSON schema、默认项互斥保证。[SC][SR][SS][VC][VS][VSC] |
| I-05 | A-02；数据一致性 | 分组删除仅删主档；watch_target 无成员复合唯一键/组外键；保存无发布身份验证，空集合可删全部组；DELETE 省略类型/组扩大范围。[TG][WSC][WJ][WD] |
| I-06 | A-02；范围口径 | WATCH_GROUP 直接读取关注行，不检查组状态/观察状态，不恢复历史成员，可能含无效或结束观察标的；调用方需明确口径。[MT][MTT] |
| I-07 | A-03；版本与选项边界 | 指标绑定当前 Dataset 版本，不冻结物理映射；Dataset 选项仅前 200。普通编辑无配置版本，并不提供与规则同等的并发/历史保证。[AM][AA][MSC] |
| I-08 | A-05；兼容限制 | expectedConfigVersion 可省略，旧客户端可绕过乐观冲突检测；METRIC、IN_APP、单标签是现有支持边界。不得描述为全面支持所有枚举类型/渠道。[RS][TSO] |
| I-09 | A-06；复用限制 | 手工来源全局共享，principal 缺失为 anonymous；reviewAt 只存字段；证据只保留最近尝试/最近确定内容，不是不可变评估历史。[TC][TSM][TWC] |
| I-10 | A-05/A-06；集成测试错误 | TagIntegrationTest 年度增长率用例在保存规则时报“单位与指标语义不匹配”；生命周期用例提交 edited 证据报“条件观察点引用无效”。需核对夹具和协议，未认定是生产缺陷，本次未修复。[JT][JL][RW][UP] |
| I-11 | A-05/A-06；浏览器未通过 | 内存 API DOM 测试等待规则弹窗“继承指标”超时（脚本第 227 行），后续标签等断言未执行。不能将组件单测通过扩展成页面端到端通过。[NB][RF] |
| I-12 | 全部；尚未验证 | A-01/A-04 无专属测试，A-02 组关系保存未覆盖；部署 Flyway 状态、实际 Feign HTTP、正式调度/数据、容量与故障恢复均未核验。临时库通过不证明部署库正确。 |
| I-13 | 文档交接 | 根忽略规则包含 docs/，本次文档默认不进入 Git；保留原有三份计划文件删除，不改忽略规则，不强制暂存。后续窗口依赖当前工作区或另行确定共享方案。 |

## GitNexus 使用与证据边界

按 [gitnexus-exploring 技能](</home/deyam/.agents/skills/gitnexus-exploring/SKILL.md>)，HTTP MCP `list_repos` 绑定唯一 exchange-platform（容器 /workspace），读 repository context；Docker wrapper `status --json` 返回 up-to-date、contentDrift=current、runnerIdentity=current，提交与 HEAD 相同，未重建索引。首次沙箱调用 Docker socket EPERM，按权限机制重试成功。

对 AppScene/WatchTarget、AppMetric/ViewConfig、AlertRule/Tag 和 Python 分析进行 query；逐个 context 六个主要 ServiceImpl/TagService，并 context Python evaluate_metric_analysis。CJK query 有分词警告，一次 Python 相关 query 返回异常文件名；只把正常结果用于定位，没有采信异常路径。

trace 使用文件提示确认 `evaluateEnabledRules → evaluateBatch → MetricValueQueryServiceImpl.evaluate → MetricAnalysisService.evaluate → DataServiceClient.evaluateMetricAnalysis` 共 4 条 CALLS 边；跨 HTTP 的 FastAPI 前缀、schema、计算实现及写入事务均另读源码确认。[RE][MAE][DC][PYAPI][PYR][PYM][PYS][RW] 初次 trace 多传了不支持参数，移除后成功；没有业务符号编辑/重构，未进行变更 impact 或启动索引写入器。

## 测试与验证记录

环境：Node v22.22.2；Java 17/Maven 3.9.15；已有 Conda Python 3.11。Java 和 Python 源码复制到 `/tmp/task03-04-verification`，Maven 离线运行；前端用现有依赖。临时 MySQL fixture 使用 `--no-defaults`、独立 datadir、随机本机端口，不读取项目数据库配置；测试结束由 fixture 关闭。浏览器使用临时 Vite/Chrome 和内存 API。[FIX][NB] 未连接正式数据库或外部数据源，未改业务代码、测试或迁移。

| 验证 | 本次结果 | 证据/日志（位于 `/tmp/task03-04-verification/`） |
|---|---|---|
| Node 规则组件 | 13 项通过、退出 0 | `node frontend/tests/alert-rule.test.cjs`；`node-alert-direct.log`。[NR] |
| Node 标签组件 | 8 项通过、退出 0 | `node frontend/tests/tag.test.cjs`；`node-tag-direct.log`。[NT] |
| Node Dataset 元数据 | 2 项通过、退出 0 | `node frontend/tests/dataset-metric-metadata.test.cjs`；`node-metadata.log`。邻接元数据覆盖，不等同指标 CRUD 全覆盖。[NM] |
| Python 表达式 | 20 项通过、退出 0 | 临时 data-server 下 `env PYTHONPATH=.:tests /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest test_expression_evaluator -v`；`python-test.log`。[PT] |
| Java 规则/绑定/消息/范围 | 26 项通过（6+3+5+12），退出 0 | 临时 backend 下 Maven 命令见后；`java-test-py311.log`。包含真实 Python Evaluator、Mock Mapper，不是真实 Feign HTTP。[JR][JB][JM][JMT][TEMP] |
| Java 指标计划 | 7 项通过、退出 0 | 同命令仅改 `-Dtest=MetricAnalysisServiceTest`；`java-metric-test.log`，Mock 读取客户端、真实 Python Evaluator。[JMA][TEMP] |
| Java 临时 MySQL | 18 项中 16 通过、2 错误，退出 1，无跳过 | TagIntegrationTest 11/12；Lifecycle 5/6。命令启用 integration 属性，见后；`java-mysql-test-escalated.log`。[JT][JL] |
| 浏览器 DOM | 1 项失败、退出 1 | `node frontend/tests/alert-rule.browser.cjs`；`browser-test-escalated.log`，失败见 I-11；后续场景未完成。[NB] |

Java 单元测试命令（工作目录为临时副本 backend）：

```sh
mvn -o -B -ntp -pl data-analytics/data-analytics-server -am   -Danalytics.python=/home/deyam/anaconda3/envs/py311/bin/python   -Dtest=AlertRuleServiceTest,AlertRuleTargetServiceTest,AlertMessageServiceTest,MarketTargetServiceTest   -Dsurefire.failIfNoSpecifiedTests=false test
```

MySQL 集成运行增加 `-Danalytics.alert.mysql.integration=true`，test 改为 `TagIntegrationTest,AlertRuleLifecycleIntegrationTest`。第一次沙箱执行因本机 SocketException/不允许操作未进入业务验证，获得环境权限后重跑得到上述 18 项结果。浏览器首次同样因 listen EPERM 失败，重跑后得到真正的 DOM 超时。两类环境失败日志分别为 `java-mysql-test.log`、`browser-test.log`，不能算业务断言失败。

Java 单元首轮未指定 analytics.python，默认 Python 环境使 Evaluator 子进程无可解析输出并发生 Mockito 连带错误（26 项中 4 失败、3 错误）；显式指定已有 Python 3.11 后全部通过。首轮日志 `java-test.log` 保留。前端最初 `node --test` 仅显示两个文件级结果；之后逐文件直接执行，以上采用直接执行得到的 13/8 用例统计。

未执行：全量 Maven/Python、真实业务 HTTP/页面数据链、全部浏览器场景、生产服务配置和运行迁移检查。既有 bootstrap 中的历史结果没有冒充本次结果。

收尾核验：8 份文档链接/引用均有效，6 份模块文档各有完整 12 节。对本次开始记录的 902 个源码、测试和契约文件逐一复算 SHA-256，未发现变化（`final-audit.json`）。GitNexus `detect_changes(scope=all)` 返回 changed_files=3、changed_count=0、affected_count=0、risk_level=low；三个文件是开始时已有的计划文档删除，不是本次业务变更。本次新文档被忽略，因此还按文件实际内容检查，未将图谱检测结果作为文档完整性的证明。最终 `git status --short` 与开始相同，未提交或强制暂存文档。

[WJ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/WatchTargetServiceImpl.java#L84
[WP]: ../../../../frontend/src/views/appconfig/watchtarget/WatchTargetPage.vue#L406
[WF]: ../../../../frontend/src/views/appconfig/watchtarget/WatchTargetFormDialog.vue#L142
[WE]: ../../../../frontend/src/types/watchtarget/entity.ts#L4
[VF]: ../../../../frontend/src/views/appconfig/viewconfig/ViewConfigFormDialog.vue#L109
[VA]: ../../../../frontend/src/api/viewconfig/viewConfigApi.ts#L6
[VE]: ../../../../frontend/src/types/viewconfig/entity.ts#L3
[VR]: ../../../../backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/request/ViewConfigSaveRequest.java#L9
[VV]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/converter/ViewConfigConverter.java#L13
[HTTP]: ../../../../frontend/src/utils/http.ts#L20
[RO]: ../../../../frontend/src/router/route.ts#L333
[TH]: ../../../../frontend/src/stores/themeConfig.ts#L134
[SC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/AppSceneController.java#L32
[SR]: ../../../../backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/request/SceneSaveRequest.java#L10
[SS]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AppSceneServiceImpl.java#L28
[VC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/ViewConfigController.java#L29
[VS]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ViewConfigServiceImpl.java#L27
[VSC]: ../../../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V1__application_config_management.sql#L76
[TG]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/TargetGroupServiceImpl.java#L26
[WSC]: ../../../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V1__application_config_management.sql#L32
[WD]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/WatchTargetServiceImpl.java#L142
[MT]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MarketTargetService.java#L75
[MTT]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MarketTargetServiceTest.java#L196
[AM]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AppMetricServiceImpl.java#L85
[AA]: ../../../../frontend/src/api/appmetric/appMetricApi.ts#L12
[MSC]: ../../../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V1__application_config_management.sql#L52
[RS]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertRuleServiceImpl.java#L105
[TSO]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java#L256
[TC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/TagController.java#L17
[TSM]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java#L135
[TWC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/TagEvaluationWriter.java#L132
[JT]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TagIntegrationTest.java#L32
[JL]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertRuleLifecycleIntegrationTest.java#L28
[RW]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AlertEvaluationWriter.java#L77
[UP]: ../../../../backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/support/MetricUnitPolicy.java#L6
[NB]: ../../../../frontend/tests/alert-rule.browser.cjs#L11
[RF]: ../../../../frontend/src/views/appconfig/alertrule/AlertRuleEditorDialog.vue#L1
[RE]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertMessageServiceImpl.java#L62
[MAE]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java#L315
[DC]: ../../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java#L40
[PYAPI]: ../../../../data-server/app/api/v1/analytics/analytics_api.py#L19
[PYR]: ../../../../data-server/app/api/v1/metric_analysis_api.py#L12
[PYM]: ../../../../data-server/app/schemas/analytics/metric_analysis.py#L140
[PYS]: ../../../../data-server/app/service/analytics/metric_analysis_service.py#L150
[FIX]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertRuleMySqlFixture.java#L39
[NR]: ../../../../frontend/tests/alert-rule.test.cjs#L99
[NT]: ../../../../frontend/tests/tag.test.cjs#L76
[NM]: ../../../../frontend/tests/dataset-metric-metadata.test.cjs#L38
[PT]: ../../../../data-server/tests/test_expression_evaluator.py#L62
[JR]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertRuleServiceTest.java#L17
[JB]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertRuleTargetServiceTest.java#L15
[JM]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertMessageServiceTest.java#L21
[JMT]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MarketTargetServiceTest.java#L43
[TEMP]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TemporalTestSupport.java#L93
[JMA]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java#L20
