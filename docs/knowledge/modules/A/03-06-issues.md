# 任务 03-06 遗留问题与验证记录

核验日期：2026-12-16（Asia/Shanghai）。仓库 exchange-platform，分支 master，HEAD `c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。按业务模块 [A-13](A-13.md)、[A-14](A-14.md)、[A-15](A-15.md) 核验，不按工程目录重划模块；[公共能力候选](03-06-common-capabilities.md)仅描述现有复用面。

输入：baseline/existing 中概要设计 V1.3（主要 §5.3.13～15、§6.8、§7.2.6～7），需求 V1.1 FR-13～15；bootstrap 的 BASELINE、REPOSITORY_INVENTORY、CODE_INTELLIGENCE；当前源码、迁移与测试。bootstrap 的提交早于本次，历史测试结果未当作本次运行证据。[D] [R]

状态口径：“已实现”表示链路有实际代码，运行验证以本页为准；“部分实现”有明确能力或展示缺口；“未实现”限于核验到的空入口/未接交互；“尚未验证”表示缺乏运行或覆盖证据，不直接认定缺陷。

## 遗留问题清单

| 编号 | 模块/性质 | 事实与后续使用限制 |
|---|---|---|
| I-01 | A-13；版本限制 | 只读取 schemaVersion=2，旧记录拒绝恢复，没有本次可用的旧格式迁移入口；不可擅自重算替代历史。[SR] |
| I-02 | A-13；历史范围/容量 | 最近列表固定十条，不是全部历史检索；持久分页每次读完整 JSON 再切片，大矩阵读取成本、保留/清理策略尚未验证。[REC] [SC] [RK] |
| I-03 | A-13；隔离边界 | 保存去重与最近列表无用户维度。VERIFIED 不是授权结论；多用户历史隔离未验收，不能将当前模型直接宣称为用户私有历史。[SS] [REC] |
| I-04 | A-13/15；日期语义 | source_data_time 保存请求 asOfTime，可为空；详情 dataVersion 实际为日期。它们均不能替代每个表达式 actualDataTime 或不可变输入版本。[SC] [CP] [PMETA] [EUI] |
| I-05 | A-14；历史粒度 | 标签来源原行滚动更新，仅保存 latestAttempt/lastDeterminate；消息查询仅 recent，未提供历史分页、已读/处理更新交互。不是完整审计或消息中心。[TW] [MC] [CARD] |
| I-06 | A-14；交互风险未复现 | RecentAlertMessages 无请求序号，切换标的时旧响应可能覆盖新列表；已有 TagTargetsDialog 会话隔离不能覆盖该组件。未运行浏览器复现，保留为待验证。[MESSAGES] [TAGUI] |
| I-07 | A-15；部分/未实现 | build_meta 固定三个库名，不能指向具体来源字段或采集批次；市场“数据说明”按钮未绑定行为。不能以有来源行/按钮认定完整来源查询。[PMETA] [MARKETUI] |
| I-08 | A-15；展示缺口 | 详情头部只展示 partialData，不逐项展开 warnings；证据弹窗翻译部分状态、未知代码原样显示，未直接呈现全部 reason/failureReason。缺失原因完整解释尚未交付。[STOCKUI] [INDEXUI] [EUI] |
| I-09 | A-13～15；复现限制 | planHash/输入指纹用于核对与排查；保存结构未存完整物理计划，来源也不含完整采集日志关联。共享截止时间和证据不等于跨库一致读事务，不能承诺逐字节重放上游数据库。[SS] [METAOUT] [PSQL] [PS] |
| I-10 | A-13；既有测试失配 | analysis-execution 导入 analysis-pagination，后者第 366 行用例调用页面已无的 copyRule，产生唯一失败。未修复测试或扩展业务动作；回看用例通过不能抹去套件失败。[NFAIL] [NEXEC] |
| I-11 | 共用；部署尚未验证 | 本次只用受控夹具/临时实例；正式 Flyway 版本、真实 HTTP/Feign、调度、浏览器 DOM、多用户授权及容量均未验收，不由图谱调用边或单测代替。 |
| I-12 | 文档交接；已核验更新 | 正式设计、规范及模块知识已纳入 Git。当前知识入口见 [PROJECT](../../../context/PROJECT.md)，新增文件的跟踪与忽略状态按 [GIT-011](../../../standards/git.md#git-011) 核对，不将本机文件存在等同于已提交。 |
| I-13 | A-14；既有集成测试错误 | TagIntegrationTest 年度增长场景第 414 行保存规则被“单位与指标语义不匹配”校验拒绝，12 项中 11 通过、1 错误。该场景后续状态断言未运行；测试夹具/元数据与语义契约的适配原因未完整定位，本次不修复。[JTERR] |

## GitNexus 核验过程与边界

使用 [gitnexus-exploring 技能](</home/deyam/.agents/skills/gitnexus-exploring/SKILL.md>)。HTTP MCP list_repos 完整一页只有 exchange-platform（容器路径 /workspace）；读取 repository context 并用 Docker wrapper `status --json` 确认 up-to-date、contentDrift=current、runnerIdentity=current。索引时间 `2026-12-15T10:50:25.698Z`，提交与 HEAD 相同；没有启动索引写入器。

query 定位 AnalysisSnapshotStore/AnalysisHistoryController、TagService、build_meta、AnalysisEvidence 及相关页面/测试；context 核对快照、标签服务和 Python build_meta 调用方；trace 确认 ScreeningServiceImpl.saveResult → AnalysisSnapshotStore.save、TagController.evidence → TagService.evidence，各一条 CALLS。跨 HTTP 的前缀、计划结构、Python SQL 和返回校验以实际源码逐项核对。[SC] [SS] [TC] [TE] [CLIENT] [PSCHEMA] [PSQL] [VERIFY]

部分 query 结果含 fullSymbol/server.port 等异常 File 项、class context 有不相干引用或输出截断，未据此扩展业务依赖。没有业务符号编辑/公共接口重构，不需要变更 impact。收尾 detect_changes 的实际结果见本页末尾；图谱不是运行正确性证明。

## 测试环境与实际结果

环境：Node.js v22.22.2、OpenJDK 17.0.15、Maven 3.9.15、Conda Python 3.11.15。Java/Python 源码复制到 `/tmp/task03-06-verification/backend`、`data-server`，排除 target/字节码；前端读取工作区已有依赖。Maven 离线运行，显式使用 `/home/deyam/anaconda3/envs/py311/bin/python`；无依赖安装、业务/测试/配置修改。Node 用例是 Vue/TS 脚本及依赖替身，不是完整浏览器；Java 单测用 Mock Mapper/Redis/Feign 和真实 Evaluator，Python 数值测试不连接业务库。[PG] [JMETRIC] [NEXEC] [PTEST] [PCON]

| 执行 | 本次结果 | 本机日志（非长期交付） |
|---|---|---|
| Java AnalysisResultPaginationTest | 11 项通过 | java.log |
| Java MetricAnalysisServiceTest | 7 项通过 | java.log |
| Java AlertMessageServiceTest | 5 项通过 | java.log |
| 首轮条件集成类 | MySQL 快照、标签、Redis 三类因未开集成开关而跳过；不算通过 | java.log |
| Node analysis-execution.test.cjs | 38 项：37 通过、1 失败，退出 1；失败为导入的 copyRule 旧用例 | node-analysis-execution.test.cjs.log |
| Node tag.test.cjs | 8 项通过，退出 0 | node-tag.test.cjs.log |
| Node alert-rule.test.cjs | 13 项通过，退出 0 | node-alert-rule.test.cjs.log |
| Python expression_evaluator + converged_analysis | 20+16=36 项通过，退出 0 | python.log |

启用隔离集成测试后，沙箱外重跑：

| 执行 | 本次结果 | 日志 |
|---|---|---|
| AnalysisExecutionMySqlTest | 1 项通过；V2 精度、8 路并发重复保存、10000 行回读、最近 10 条投影和插入失败不留残行 | java-integration-escalated.log |
| AnalysisResultCacheIntegrationTest | 4 项通过；真实 Redis 分页/TTL、执行身份、空结果、共享排序索引 | 同上 |
| TagIntegrationTest | 12 项：11 通过、1 错误；年度增长场景在规则保存时报单位/语义不匹配，后续断言未执行 | 同上 |

重跑总计 17 项，16 通过、1 错误、0 跳过，Maven 退出 1。首轮单元测试合计 23 项通过，另 3 个条件集成类跳过；不能把第一次类级跳过数当作已执行集成用例数，也不能把集成错误抹去。[MYSQL] [REDIS] [JTAG] [JTERR]

源码核对确认 MySQL 夹具使用 `mysqld --no-defaults`、临时目录、随机 localhost 端口和自建测试库，Redis 也在临时端口启动；不读取项目数据库连接配置。[FIX] [REDIS] 首次启用集成测试在沙箱中因本地 socket 被拒绝而发生环境错误，随后通过环境审批在沙箱外重跑。未连接正式数据库、正式 Redis 或第三方源，临时迁移通过不证明正式数据库已升级。

可复现命令（工作目录为临时副本 backend）：

```sh
mvn -o -B -ntp -pl data-analytics/data-analytics-server -am \
  -Danalytics.python=/home/deyam/anaconda3/envs/py311/bin/python \
  -Dtest=AnalysisResultPaginationTest,MetricAnalysisServiceTest,AlertMessageServiceTest,AnalysisExecutionMySqlTest,TagIntegrationTest,AnalysisResultCacheIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
mvn -o -B -ntp -pl data-analytics/data-analytics-server -am \
  -Danalytics.python=/home/deyam/anaconda3/envs/py311/bin/python \
  -Danalytics.alert.mysql.integration=true -Danalytics.redis.integration=true \
  -Dtest=AnalysisExecutionMySqlTest,TagIntegrationTest,AnalysisResultCacheIntegrationTest \
  -Dsurefire.failIfNoSpecifiedTests=false test
```

Python 工作目录为临时副本 data-server：

```sh
env PYTHONPATH=.:tests /home/deyam/anaconda3/envs/py311/bin/python -B \
  -m unittest test_expression_evaluator test_converged_analysis -v
```

Node 在仓库根目录分别运行 `node frontend/tests/analysis-execution.test.cjs`、`node frontend/tests/tag.test.cjs`、`node frontend/tests/alert-rule.test.cjs`。未把 bootstrap 或 03-04/05 历史结果计入本次测试；没有新增测试或修复业务代码。

## 收尾核验

三份模块文档均包含模板要求的 12 节，另交付 9 项公共能力候选、13 项遗留问题。逐一检查五份文档的证据引用、目标文件、行号及本地链接，未发现无效引用。

开始记录的 888 份工程源码、配置、测试、契约及相关文件复算 SHA-256，变化为 0；本机复查文件为 `/tmp/task03-06-verification/final-audit.json`。未修改业务源码、测试、配置或数据库迁移，未执行修复、重构或新增业务开发。

GitNexus `detect_changes(scope=all, repo=exchange-platform)` 返回 changed_files=3、changed_count=0、affected_count=0、risk_level=low。三个文件均为任务前已有计划文档删除；最终 `git status --short` 与开始相同。新知识文档受根 `.gitignore` 的 docs/ 规则影响，图谱不检测其内容，已另按实际文件审阅；未强制暂存、提交或修改忽略策略。

[D]: ../../../../docs/baseline/existing/数据应用与分析概要设计说明_V1.3.md#L303

[R]: ../../../../docs/baseline/existing/数据应用与分析需求规格说明书_V1.1.md#L403

[SR]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java#L76

[REC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/mapper/AppResultMapper.java#L12

[SC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java#L137

[RK]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/RankingServiceImpl.java#L131

[SS]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java#L36

[CP]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ComparisonServiceImpl.java#L171

[PMETA]: ../../../../data-server/app/utils/target_detail_utils.py#L414

[EUI]: ../../../../frontend/src/components/common/AnalysisEvidence.vue#L1

[TW]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/TagEvaluationWriter.java#L156

[MC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/AlertMessageController.java#L30

[CARD]: ../../../../frontend/src/components/common/AlertMessageCard.vue#L1

[MESSAGES]: ../../../../frontend/src/components/common/RecentAlertMessages.vue#L23

[TAGUI]: ../../../../frontend/src/views/appconfig/tag/TagTargetsDialog.vue#L1

[MARKETUI]: ../../../../frontend/src/views/appdisplay/marketoverview/MarketOverviewPage.vue#L22

[STOCKUI]: ../../../../frontend/src/views/appdisplay/targetdetail/TargetDetailPage.vue#L41

[INDEXUI]: ../../../../frontend/src/views/appdisplay/indexdetail/IndexDetailPage.vue#L38

[METAOUT]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java#L574

[PSQL]: ../../../../data-server/app/service/analytics/metric_analysis_service.py#L47

[PS]: ../../../../data-server/app/service/analytics/metric_analysis_service.py#L150

[NFAIL]: ../../../../frontend/tests/analysis-pagination.test.cjs#L366

[NEXEC]: ../../../../frontend/tests/analysis-execution.test.cjs#L1

[JTERR]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TagIntegrationTest.java#L396

[TC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/TagController.java#L109

[TE]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java#L223

[CLIENT]: ../../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java#L40

[PSCHEMA]: ../../../../data-server/app/schemas/analytics/metric_analysis.py#L140

[VERIFY]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java#L467

[PG]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultPaginationTest.java#L190

[JMETRIC]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java#L86

[PTEST]: ../../../../data-server/tests/test_expression_evaluator.py#L1

[PCON]: ../../../../data-server/tests/test_converged_analysis.py#L1

[MYSQL]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisExecutionMySqlTest.java#L32

[REDIS]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultCacheIntegrationTest.java#L72

[JTAG]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TagIntegrationTest.java#L33

[FIX]: ../../../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertRuleMySqlFixture.java#L39
