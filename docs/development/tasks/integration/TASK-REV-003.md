# TASK-REV-003 D3策略配置独立审查与阶段验收

## 1. 审查任务基本信息

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-003 / REVIEW / DONE；D3适用范围PASSED |
| 域 / 子系统 / 阶段 | S策略配置管理，S-01～04的D3适用范围；D3/G5 |
| 实施任务 | [G1](../S/TASK-S-04-001.md)、[G2](../S/TASK-S-02-001.md)、[G3](../S/TASK-S-03-001.md)、[G4](../S/TASK-S-03-002.md) |
| 建档基线 | master@be9fc3577b3c8df30f51932cee83f16d5da5239d，加G4未提交成果；审查启动重新核对Git |
| 授权 / 独立性 | 用户明确授权project-start、D3范围task-development（实际代码、必要测试、复用判断、自检）及task-closeout；本任务独立复核G1～G4/G5并修复审查发现。未授权暂存/提交/推送；不生成D4计划 |
| 实际启动基线 | master@07f6c84482a2ee5a5408d41723612eef0f614a05；G4全部47路径已提交，启动工作区/暂存区干净，旧未提交说明已失效 |

## 2. 审查对象及范围

按[D3有效计划G5](../../plans/TASK-KNW-004.md#groups)独立复核受信实现→固定模板→两模式草稿→完整发布→升级/失效→历史原读与复制闭环。包含实际A/M定义元数据及Python受信检查、浏览器/Gateway/隔离MySQL；不建设Runner、投资算法、P/H/B执行、自定义上传/隔离沙箱或全历史内容平台。

## 3. 审查依据

[ROADMAP D3](../../ROADMAP.md)、[D3计划的正式覆盖及验证门槛](../../plans/TASK-KNW-004.md)、投资需求V1.0 §8.6～8.9、§10.2.1.1～4、§14.4，概要V1.0 §6.5、§7.2.2、§12；适用[Standards](../../../standards/INDEX.md)。条件语义采用[先AND再OR决定](../../../decisions/2026-12-24-condition-precedence.md)，不再将ISSUE-010当未确认前置。

## 4. 被审查代码及知识基线

先按project-start核对CURRENT、Git/暂存/忽略成果、前序任务检查点及GitNexus当前状态，保护G4全部未提交源码/测试/契约/知识；不能仅审查已跟踪diff或只用旧报告。索引/MCP缓存、FTS和跨语言/DI图限制按ISSUE-018及源码补核。

## 5. 业务需求覆盖

逐项映射D3计划§6：S-01身份/标签/复制/启停/查询，S-02六个固定内置模板及不可变定义，S-03两模式配置/缺省/事件/发布/历史/可用性，S-04内置登记/检查/原制品及依赖。完整模块与本阶段子范围分开，D5其他来源和D4运行联验不可提前通过。

## 6. 模块职责及独立性

无P/H/B对象和Runner仍应完成定义/发布/历史；必要模板、制品、指标或子版本失效必须拒绝新增固定引用。S持有身份/版本/闭包，A解析指标，M解析来源；不得跨域写表或复用app_result/可覆盖Registry保存S事实。

## 7. 架构及代码规范符合性

核验Controller/Service接口与实现/Mapper边界、Python纯参数检查、前端草稿/原版本/观测隔离和异步请求世代；检查真实代理、事务、迁移与分页。发现缺陷关联本任务或FIX，未经授权不广泛重构。

## 8. 公共能力复用

核验CAP-01/02、04/06/07/08、21/22真实使用，A解析入口及M的definitionIdentity兼容性，DataServiceClient增量方法及已有消费者回归。不能把声明检查当代码执行、历史覆盖或统一版本平台。

## 9. 接口及数据契约

按[草稿](../../../contracts/strategy-draft-v1.md)、[模板](../../../contracts/strategy-template-v1.md)、[实现](../../../contracts/strategy-implementation-v1.md)、[版本](../../../contracts/strategy-version-v1.md)核验实际HTTP、单位/十进制、原值/默认、条件连接方向、错误、历史分页及可用性。验证实际A/M响应，不能用返回常量替代。

## 10. 状态、版本及事务

覆盖同版本唯一、同身份修订冲突、发布期间编辑、版本/闭包中途失败回滚、固定制品摘要、原读不远程取值、停用不改历史。明确本地SQL原子性与跨服务乐观复核边界，不把复读描述为分布式快照。

## 11. 数据一致性及计算正确性

验证0/false/空串/空集合/缺失/null、精确预算、结构/枚举/依赖/跨参数、AND优先反例及三态/单位、固定子版本传递环/自引用/环境和资产。升级模板/实现/指标/来源不得改变旧快照；没有历史成员/披露/水位/预热/Runner证明不得标可运行。

## 12. 安全及运行隔离

核验客户端物理字段/SQL/制品路径拒绝、只读解析、原字节身份、不执行制品源码、不输出凭据、临时服务仅回环及清理；个人受信部署不声称多用户IAM已验收。

## 13. 测试及验证证据

本次基线及完整命令、退出码、数量和限制见§21。必要Java/JUnit、Python 3.11 unittest、Node、前端构建及Chrome→Gateway→research→隔离MySQL闭环均已重跑；初次沙箱内Socket/TestClient失败分别记录为环境限制/中断，获批沙箱外复跑结果作为最终证据，不隐藏早期结果。G4报告引用的本地A/M忽略测试仍未改变跟踪策略。

## 14. 已有功能影响及回归

实际影响决定回归：G1～G3必需，M绑定增量和A分析/条件/提醒/标签按真实调用核验；P/H共享适配只有受影响才扩展。使用GitNexus及源码交叉验证，图空/异常不视为无影响。

## 15. 知识成果完整性

核对S模块/能力知识、契约/决定、任务结果、STATUS/CURRENT/ISSUES及真实链接；不重复保存全量验证流水。按实际证据更新，区分开发自检与独立验收。

## 16. 审查发现及严重程度

发现一项MEDIUM缺陷：旧`selection-config-v1`被Java与Python无条件接受于所有类型/阶段。将POSITION声明的validator替换为旧选股协议后，声明被接受，导致仓位固定权重等专属跨参数规则可被绕过。已收窄兼容范围并用双端正反样本复验；其余G1～G4审查未发现可确认缺陷。

## 17. 需要修复的事项

已按本轮task-development授权在本任务内修复：Python`validate_declaration`及Java`StrategyDeclarationRules`仅允许STAGE/SELECTION使用旧validator；补Python/Java测试，确保SELECTION兼容且POSITION、EXIT_RISK、COMPLETE错配拒绝；修正共用声明样例中COMPLETE原先错误使用选股validator。修复后Java/Python必要套件均通过。

## 18. 需要人工确认的事项

目前无新增决定请求；ISSUE-001/003/004/012/013仍按对应历史数据/制品/隔离/部署范围判定，不能因D3部分闭环通过整体关闭。超出既有确认范围的重大变更另行授权。

## 19. 审查结论

D3/G5适用范围结论：PASSED。按需求§8.6～8.9、§10.2.1.1～4、§14.4及计划§5～10逐项复核了S-01～04正式D3覆盖、模块边界、A/M及CAP复用、契约、事务/版本、精度/缺省、隔离、真实浏览器与数据库闭环。D3适用正式范围均有实现及必要验证，无阻止出口的未解决缺陷。S-04完整模块、S-02的D5来源、D4 Runner/停止运行验收、历史成员/内容覆盖及D5隔离均未因此标完成。

## 20. 后续处理建议及交接

任务DONE，唯一活动任务已清除。G1～G4实施及本次复核/修复成果未暂存、未提交、未推送。后续D4/D5需按ROADMAP及授权独立立项；本任务按用户要求不生成D4计划。

### 当前恢复检查点

审查/修复完成，无仍运行的测试或服务。起始HEAD为`07f6c84482a2ee5a5408d41723612eef0f614a05`，最终仅有本报告、CURRENT/STATUS/ISSUES、S-04知识、Java/Python声明校验与测试及共享样例的本地修改；暂存区为空，未授权提交/推送。GitNexus索引单写入器已在代码修复后刷新，源码同HEAD；随后只有Markdown状态/任务/知识变化。ISSUE-018的跨语言、DI、入口及分支预算限制继续适用。

<a id="implementation"></a>
## 21. 实际复核、修复及验证结果

### 复用与自检

沿用research所属声明/参数校验入口及固定schema，不新增通用validator框架。Python继续复用既有受信validator映射，Java继续在同一共享声明检查器独立复核；通过小范围准入条件确保历史selection协议不跨阶段。按需求及契约源码交叉核验G1～G4；A/M只读元数据冻结、S本域事实和跨域归属与正式边界相符。`StrategyVersionServiceImpl`发布锁内会调用远端A元数据复核，可能增加锁等待；属现有设计的远程乐观复核边界，未形成已复现正确性故障，不扩大修改。

### 测试证据

| 检查 | 基线/命令与cwd | 结果与范围 |
|---|---|---|
| Python规则及既有回归 | HEAD `07f6c84` + 本任务源码；`/home/deyam/anaconda3/envs/py311/bin/python -m unittest -v tests.test_strategy_templates tests.test_strategy_implementation tests.test_expression_evaluator`，cwd `data-server` | 沙箱内TestClient初次挂起并终止；获批沙箱外最终退出0，38 tests OK（原范围37项+阶段validator正反例1项），含真实HTTP夹具、原字节/参数规则、表达式三态与精度；`/tmp/rev003-python-final3.log` |
| Java/A/M模块及真实G5 | HEAD `07f6c84` +本任务源码；`mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest=StrategyTemplateIntegrationTest,StrategyImplementationIntegrationTest,StrategyDraftRulesTest,StrategyDeclarationRulesTest,StrategyIdentityServiceTest,ScreeningConditionTest,MetricAnalysisServiceTest,DatasetTemporalMetadataTest -Danalytics.python=/home/deyam/anaconda3/envs/py311/bin/python -Dsurefire.failIfNoSpecifiedTests=false test`，cwd `backend` | 首次沙箱Socket限制及错配样例失败均保留；获批沙箱外修复后退出0/BUILD SUCCESS：research74项、A13项、M3项，共90项，失败/错误/skip均0；G5内含两模式真实发布、A/M冻结/变化复查、升级与旧原读、并发/回滚/传递闭包，以及Chrome→Vite→Gateway→research→Python→隔离MySQL实际浏览器操作；`/tmp/rev003-java-final2.log` |
| Node前端逻辑 | `node --test frontend/tests/strategy-identity.test.cjs frontend/tests/strategy-history.test.cjs`，cwd仓库根 | 退出0，2个测试文件通过；覆盖身份/草稿及历史页异步世代/失败保留；非真实浏览器证据 |
| 前端构建 | `npm run build -- --outDir /tmp/rev003-frontend-final`，cwd `frontend` | 退出0；构建通过，不等同独立TypeScript全类型检查 |
| 差异与图 | `git diff --check`退出0；Docker单writer `gitnexus-docker analyze --index-only --pdg`退出0；`detect_changes --scope compare --base_ref 54833fd`完成 | 修复源码刷新后40,252 nodes/227,327 edges/1,183 flows；全D3比较134文件/379符号/151影响符号，风险标签critical；`validate_declaration` impact亦报114项/critical且混入无关Portfolio等同名/通用流程。MCP旧staleness未即时更新。以实际清单、源码调用、契约和必要测试核定，不把宽泛图扩散视为D3缺陷或图空视为无影响；图截断/跨语言限制继续适用。随后仅文档变化，未重复重建 |

真实闭环仅限隔离MySQL/Redis、临时受控A/M定义、受信部署制品和本地Gateway/Chrome；无生产库、live行情、全量历史成员/披露水位、Runner或自定义代码隔离验收。实施实现/修复与本次独立复核、真实集成证据分列；D3适用出口通过不表示S模块完整实现。
