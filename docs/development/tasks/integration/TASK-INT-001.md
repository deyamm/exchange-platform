# TASK-INT-001 D1 独立自定义组合端到端集成与验收

## 1. 任务基本信息

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 名称 / 状态 | TASK-INT-001 / INTEGRATION / D1独立组合阶段集成与适用验收 / DONE（本任务及D1隔离适用范围完成；不代表整P模块或D1阶段完成） |
| 域/子系统/阶段 | P-01～04阶段1闭环，接现有网关、M/A日历/主数据/Dataset、Python及前端；不扩展D1之外业务 |
| 起始基线/知识版本 | 启动基线master@aae6f39493c02f458b7cf6578cf40e1040e67528；工作区干净，G4已提交。原P-01任务保持PAUSED，本集成任务覆盖其D1适用基础路径，不自动恢复原任务 |
| 前置任务/问题/提交授权 | G1/G2/G3/G4对应任务子范围；G4原快照/规则及证据见[TASK-P-04-001](../P/TASK-P-04-001.md#verification)。P-01 G1仍PAUSED，不自动恢复；ISSUE-012、002/005按本闭环适用项核验；ISSUE-019已按2026-12-22决定取消拆股要求而关闭。无提交/推送授权 |

## 2. 集成目标

在隔离环境按真实浏览器请求经现有网关到P Java API，协作真实M受控Dataset元数据及A已发布身份/交易日历，通过Python HTTP计算并将配置、有效链、失败尝试及原快照持久化；再经只读API页面回看同一原事实。证明股票/指数组合无S/H独立运行，重要配置、日历、行情、公司行为、截止及失败/更正能沿所有参与者保持身份、时间、状态和Decimal口径。按D1已授权公司行为范围（分红、送股、转增）验收。

## 3. 业务闭环及适用场景

覆盖组合创建/查询/草稿、完整配置发布与09:15生效、日级估值、自然漂移/历史等权、失败后补齐、重复/并发请求、显式历史修订及后继顺序重算、归档截止和原结果查看。股票包含全现金已声明场景、现金分红/送转；指数只用自身序列。适用需求V1.0 §10.1.1/§10.1.2.1/2及§14.1/2，概要§5.3.1.1/2、§6.3/4/8，范围调整见[决定](../../../decisions/2026-12-22-d1-corporate-actions.md)。

不含P-05～07、P-01策略/账户视图、P-03策略采用反馈、S/H/B、组合持仓账、H成交、回测、独立拆股、其他资产类型或正式数据平台重建。外部数据只按已授权凭证/隔离样本使用；无须连业务库或启动有写副作用采集。如果真实供应商隔离凭证不可用，明确拆开记录真实HTTP/受控source fixture与live覆盖未验，不得以Mock全链路宣称覆盖。

## 4. 必须参与模块

| 参与者 | 角色及入口 |
| --- | --- |
| P-01 | `/api/v1/research/portfolios`、生命周期/摘要及独立基础页面；验证真实创建、类别锁、删除/归档边界 |
| P-02 | draft/equal-weight/validate与配置/当前/偏离显示；核验保存草稿不被页面副本覆盖 |
| P-03 | configurations API、09:15已发布日历逻辑生效与冻结原记录/替换撤销 |
| P-04 | `/valuations`补算、原快照和修订API；原事实由V4表保存 |
| M | DataCollectionClient生产元数据及DataServiceClient受控行读取实际协作；实际Dataset为专用隔离schema数据 |
| A | MasterDataClient生产已发布股票/指数身份与MARKET_TRADE_CAL查询；独立隔离schema及正式查询实现 |
| Python data-server | 实际FastAPI内部估值路由及DatasetReadService；仅隔离schema和明确source fixture/授权外部读取 |
| 前端/网关 | 实际组合页面经已运行/隔离网关HTTP路由调用；禁止浏览器传物理表绑定或假设内部服务可被外网直达 |

## 5. 可选参与模块

S/H/B及CAP-24表现图表不参与。Tushare真实授权端可作为P-04已选BD-11来源的隔离只读证据；若不能使用，固定fixture只能验适配/HTTP契约，不代表供应商覆盖。

## 6. 参与模块当前状态

当前状态动态见[STATUS](../../STATUS.md)。TASK-P-04-001完成仅表示G4实际功能与其必要任务内验证交付；P-01仍有PAUSED G1基础CRUD/全栈覆盖条件，ISSUE-012仍OPEN。P-01～04和D1都不可因该开发任务DONE自动变成整模块/阶段完成。集成发现模块缺陷时回原模块范围修复，不在本任务复制业务实现。

## 7. 公共能力前置条件

直接复用CAP-04/05/08及既有HTTP错误/分页/持久化、DataCollectionClient/DatasetReadService；P-02精确Decimal权重规则和P-03生效窗口由所属服务提供。D1首用验证不能升级到S/H/B全局通过。必须验证物理绑定服务端产生、当前发布/映射只读、时间链完整、来源身份/值一致、结果与配置版本匹配；依赖缺失明确拒绝。CAP-19仅参考A原结果查询模式，不复用其表/可变分析状态。

## 8. 数据及接口契约

- P主资源、draft及configuration契约见`docs/contracts/portfolio-{master,draft,configuration}.md`；估值见`portfolio-valuation.md`，ApiResponse/分页及版本沿原契约。
- Python Java客户端新增evaluatePortfolio；schemaVersion=1、calculationVersion=`p-theory-v1`、日期为ISO、Decimal为字符串、未知字段拒绝。浏览器不能送入datasetCode之外的任意物理schema/table/column计划；M映射/身份/时间字段都由可信服务编译并保留原证据。
- 业务日期/09:15/18:00以上收盘口径用Asia/Shanghai；持久化/服务Instant UTC。初始净值1.0非成功日终值，returnRate为最近成功日当日收益。权益来源覆盖、公告可见性及送转比例按BD-10/11和范围决定；无数据不得补零。
- 错误、失败attempt、部分完成、revision/current_slot语义以估值契约为准；任何页面展示必须回看持久化成功快照，不能只看请求响应猜测完成。

## 9. 业务执行顺序

创建组合→草稿校验/保存→完整发布→P用真实A交易日历确认09:15边界并冻结配置→到期依次读取前日/当日固定Dataset绑定和适用权益→Python计算权益/送转、当日配置、常规收益→Java验证完整身份/数值/成员对账、逐日本地事务保存输入/结果→摘要/详情再次读原快照。重试只补最近有效链下一交易日；显式修订须用户确认原快照与原因、新记录原子使该日/后继失效，随后重新顺序补算。归档锁内固定末日，仅达到该日后终止。

## 10. 模块职责及数据归属

M owns Dataset definitions/mappings and admitted price rows; A owns published identity/calendar (not P valuation); P owns its configuration revisions, theoretical units/values, NAV, attempt and snapshot chain. Python is controlled read/calculation implementation, not owner of P persisted results. Gateway only routes/authenticates per existing deployment. No P state is a H accounting/position/cash truth. A/P/M SQL data must be isolated test schemas; fixture cannot replace production module code.

## 11. 业务状态及结果传递

Configuration is immutable after ACCEPTED apart from permitted lifecycle fields. Replaced/cancelled never becomes active. P daily attempts are separate from successful immutable source/result snapshots; one date/revision/current slot protected by SQL plus portfolio lock. UI shows pending request, partial diagnostic, and last successful record distinctly. Each response and evidence ties to portfolio/config/date/previous snapshot/calculation/schema version. Previous price correction requires predecessor revision first. Current chain invalidation does not erase old result or revision reason. Archive blocks later dates and retains readable history.

## 12. 模块独立性保护

Run stock and index flows without S/H/B; verify each own-series semantics, cash behavior, and no index constituent-company events. No account capital, cost, fills, or strategy context may appear. Failure to read required M/A/Python dependency stops that business date, without a core-replacement fake store/calculation. Existing scope supports CUSTOM/INDEPENDENT only.

## 13. 正常业务场景

| 场景 | 独立预期 |
| --- | --- |
| 首日股票50% A/20% B/30%现金；A涨1%、B涨0.5% | NAV=1.006；完整链路原表及页面均可查询相同18位值 |
| 既有50/30/20组合现金分红后45/30/25，再涨2%/1% | NAV=1.012；现金归集到现金，权益不是额外收益 |
| 每股送股0.1、转增0.2 | `stk_div=0.3`仅计算一次，期初参考价/理论单位与价值守恒 |
| 后续完整调仓 | 调仓前后NAV连续，新成员不领取调仓前权益，之后自然漂移 |
| 零权重历史成员/全现金空档/成员恢复 | 零权重身份进入等权；合法STOCK全现金当日无等权收益但基准续接；恢复成员时参考线连续 |
| INDEX满配 | 只读指数自身点位及前序，不将其成分股事件加入P权益 |
| cutoff末日及其后请求 | cutoff日可补齐，后续不新建结果，原历史仍读 |

## 14. 边界及失败场景

缺绑定/缺日历链/缺price/身份不符/两行重复/无schema或可见性不完整/事件冲突/参考价不符/前序close已更正：失败且持久化诊断，不造成功净值。Python/数据库失败不留半日结果；已提交前日保留，补齐后继续。重复、并发请求最多一个结果生效。旧revision请求40904。插入新revision事务故障必须旧current_slot原样回滚；失败尝试独立记录。17:59不得算当日、18:00后允许已收盘日。09:14/09:15、周末节日按发布日历，不按本机工作日猜。页面目标切换迟到响应不得串到另一组合；页面错误保留上次成功结果并明确诊断。

## 15. 事务、幂等及数据一致性

每交易日P本地transaction锁主档、核对/插入单日快照/失效链并与草稿配置/归档写入串行；M/A/Python参与者均为只读远端请求，不作分布式原子事务承诺。每个日期成功最多有一个current_slot。修订内容ready之后在事务内invalidate+insert；DB constraint/trigger故障回滚均须检验。缓存/HTTP重复不会重复净值乘数。来源更新不修改原快照JSON；显式新revision记录替换原因与旧ID。

## 16. 真实依赖验证方式

先读取当前隔离环境、路由配置、迁移和fixture，不连任何项目业务库。逐服务列明实际部署进程、端口、schema、Python解释器、Gateway进程与fixture来源；用API调用及数据库事实证明网关不是绕过。公开第三方源不是默认测试依赖。实际验证使用生产M查询/A生产查询切片、真实Python FastAPI、隔离MySQL/Redis及生产Gateway application；专用M schema依据实际适用迁移建立，跳过V29硬编码basic_info，外部Tushare由sample JSON fixture代替。真实完整UI→Gateway→P/M/A/Python路径已在§18覆盖；M/A完整采集发布和live来源仍单列，不假设隔离种子代表完整发布链。

## 17. 集成验收标准

所有§13场景沿真实已授权闭环到持久化原行及可查询页面通过；§14数据/时间/并发/事务边界有实际断言；旧G1 CRUD关键基础路径和本阶段完整发布/取消/删除/归档边界实际覆盖（尊重原P-01任务授权，不自动解除PAUSED以外限制）；接口无Mock替代核心模块；源字段/状态可追溯；相关缺陷归属明确。任务必须执行独立task-review并完成D1适用业务验收才可DONE。供应商live覆盖若凭证/安全环境不具备则分维度记录未验，不让fixture冒报live；不能自动扩大至业务数据库或有副作用采集。

## 18. 实际集成结果

<a id="verification"></a>

2026-12-22，`master@aae6f39493c02f458b7cf6578cf40e1040e67528`加本任务工作区；无业务库/付费源访问，无采集执行。最终验证：

| 验证面 | 环境与可重跑命令 | 结果及边界 |
| --- | --- | --- |
| Gateway制品准备 | `backend`；Java17/Maven3.9.15；`mvn -o -pl gateway-server -am -DskipTests package` | 退出0；生成本地可执行Gateway jar，供下项独立进程使用。此项仅打包 |
| P规则、真实依赖及浏览器闭环 | `backend`；`mvn -o -pl invest-research/invest-research-server -am -Dtest=PortfolioApiIntegrationTest,PortfolioWeightRulesTest,TradingDayWindowTest -Dsurefire.failIfNoSpecifiedTests=false test`；临时MySQL/Redis、P/M/A随机HTTP端口、真实FastAPI、独立Gateway jar、Node22.22.2/Chrome/Vite | 退出0；28项JUnit通过，0失败/错误/跳过（P集成22、权重3、日历3）。其中1项JUnit串行调用14次Chrome用例，每次页面请求经Gateway→同一隔离P→生产M/A查询切片→真实Python HTTP/SQL→P SQL，再整页重载查询同一原快照ID/日期/18位净值；不是14项额外JUnit |
| Gateway默认路由 | `backend`；`mvn -o -pl gateway-server -am test` | 退出0；1项通过。默认research上游仍为8083，本项下游是HTTP探针；前项真实P链通过`RESEARCH_SERVICE_URL`兼容注入随机上游，不能以本项探针替代真实P链 |
| Vue/Chrome局部回归 | 仓库根；`node --test frontend/tests/portfolio-valuation.browser.cjs` | 退出0；1项通过（最终复跑约4.6秒）。估值/修订API主体为桩；读取失败分支通过实际`http.get`请求测试Vite HTTP端点返回的`{code:50303,message}`，确认页面显示服务端诊断且保留1.006原快照；同时覆盖竞态、原快照/修订及截止卡联动。此分支不替代Gateway全链证据 |
| Python估值/受控读取 | `data-server`；`/home/deyam/anaconda3/envs/py311/bin/python -m unittest tests.test_portfolio_valuation tests.test_dataset_read_service` | 退出0；19项通过（估值11、读取8）。包括事件冲突/覆盖/schema、参考价/前序更正拒绝、精确送0.1转0.2守恒等；受控读取使用隔离SQLite及FastAPI TestClient，不冒报MySQL服务集成 |
| 前端构建 | `frontend`；`npm run build -- --outDir /tmp/int001-frontend-dist` | 退出0，2561 modules transformed；既有`::v-deep`弃用警告保留，不等于类型检查 |
| 源码/索引/差异 | GitNexus Docker `analyze --index-only --pdg`、`status --json`、`detect_changes --scope all`；`git diff --check` | 最终单writer索引成功，status=`up-to-date`、contentDrift=`current`，覆盖990个文件；detect_changes为15文件/3符号/0受影响流程/low风险。GitNexus报告跨语言属性关联省略及流程预算截断；ISSUE-018保留，索引不能替代源码和真实运行证据。`git diff --check`通过 |

真实浏览器用例位于`frontend/tests/portfolio-gateway.browser.cjs`，由`PortfolioApiIntegrationTest.calculatesAndReadsPersistedSnapshotThroughGatewayInRealBrowser`编排。浏览器未替换API/http工具，实际挂载PortfolioPage/PortfolioDetailPage及内部草稿、配置、估值组件；Vite仅代理`/api`到Gateway，页面使用生产配置允许的`http://localhost:8888`，端口占用明确失败。Gateway只覆盖HTTP端口及research上游，路径/谓词/请求客户端和业务计算不替换。每次Chrome结束后JUnit按页面原ID查询`research_portfolio_snapshot`的日期、net_value、result_json，并复核有效链/历史数。

14次操作与原事实核对覆盖：

| 次序 | 场景 / 原事实断言 |
| --- | --- |
| 1 | 基础页面创建、编辑、复制、删除、归档；数据库确认删除/归档事实。主组合首日补算为`1.006000000000000000`，完整页面重载及SQL同ID |
| 2～4 | 删除18日A行情后明确失败，17日成功快照保留；补齐后只补1日到`1.012055000000000000`，再请求补0日，原ID不变 |
| 5～6 | B零权重仍参与历史等权：加权`1.005`、等权`1.0075`；INDEX满配为`1.02`且外部权益provider调用数不变 |
| 7～8 | 完整调仓为全现金，18日净值`1.006`、现金100%、等权当日不适用；22日恢复成员后净值`1.1066`、等权`1.10825` |
| 9～10 | 归档cutoff为18日，补算至22日只产17/18日，页面显示截止原净值`1.012055`；重复请求0日，不生成截止后记录 |
| 11～13 | 50/30/20现金分红例净值`1.012`、现金`0.25`；来源更正后页面显式修订18日为`0.987`，原18/22日保留失效且旧result不变；再顺序补22日，后继引用新前序 |
| 14 | 每股送0.1、转0.2，stk_div=0.3且两条重复来源行只计一次，18日与17日均为`1.15`、现金`0.3`，页面/SQL原事实相同 |

§14其余时间、并发、事务及数据拒绝由上述22项真实P集成与6项规则、19项Python分层覆盖：09:14/09:15与周末节日、17:59拒绝/18:00允许、缺日历/身份/行情/重复行、草稿/发布并发和回滚、估值并发幂等、修订插入故障回滚、40904旧修订拒绝。不是所有异常都用浏览器重复；规则级来源缺schema/冲突/参考价拒绝不冒报live覆盖。

本次修复：配置卡共享P-04原快照，已保存/归档截止结果不再误称未生成；估值页兼容HTTP拒绝的ApiResponse.message对象并保留上次成功事实。Gateway的`RESEARCH_SERVICE_URL`仅兼容扩展既有research URI，默认值及路径不变。复用现有CAP-01/02、CAP-04/05/08、正式API/Decimal内核、隔离夹具和Node/Chrome工具；无需新增公共能力/框架、跨域状态或业务接口。

首次沙盒执行因本地socket权限失败、Python TestClient受限停滞，按既有隔离范围提升权限后通过。组合验证曾遇Spring list覆盖绑定错误，改为URI环境占位；浏览器随机Origin导致403，改用正式配置允许的localhost:8888。上述调试失败不作为通过，最终结果以上表为准。外部Tushare仅使用明确JSON fixture；M数据/发布批次为隔离种子，生产查询实现真实参与，不代表完整M采集→A发布流程或真实供应商覆盖。

## 19. 发现的问题及责任归属

独立复审最终结论PASSED：14次真实浏览器原记录/SQL对账补齐原全链证据缺口；错误诊断复核确认P使用的`http.ts`拒绝`ApiResponse` body，局部Chrome用例经真实客户端验证诊断显示及原快照保留。最终复审确认实现、测试和收尾证据一致。

ISSUE-012的D1浏览器/Gateway/P缺口已有真实运行补证，原TASK-P-01-001仍PAUSED，不擅自恢复/关闭。完整M采集/A发布与供应商live覆盖继续单列未验；其余跨阶段问题不据D1局部结果全局关闭。ISSUE-019仅按取消独立拆股范围CLOSED，ISSUE-018工具精度限制保留。

## 20. 相关知识更新

按实际更新P-01～04知识、STATUS、CURRENT及ISSUE-012；不修改CAP契约或提升到S/H/B全局通过。P自有配置/原快照和M/A只读协作边界保留。任务完成、D1隔离适用验收、整模块及live覆盖分开记录。

## 21. 任务收尾及交接

当前DONE，仅本任务和D1隔离适用场景完成。完整M采集/A发布、供应商live覆盖仍未验证；整P模块及D1阶段未完成。TASK-REV-001仅建议、PLANNED，不自动启动；TASK-P-01-001仍PAUSED。无S/H/B或P-05～07建设；无提交/推送。

### 当前恢复检查点

基线`master@aae6f39493c02f458b7cf6578cf40e1040e67528`，启动工作区干净，本次修改未暂存/提交。保护本任务前端3组件、浏览器用例、P集成测试、Gateway兼容URI/默认路由测试、精确测试白名单及任务/知识文档；最终Git清单均未暂存/提交。最终Java28项、Python19项、Chrome全链14次/SQL对账、Gateway1项、局部Chrome1项及前端构建通过；独立复审PASSED；GitNexus为up-to-date，detect_changes为15文件/3符号/0流程/low；索引跨语言限制见ISSUE-018。未授权提交/推送；下一建议TASK-REV-001为PLANNED，不自动启动。
