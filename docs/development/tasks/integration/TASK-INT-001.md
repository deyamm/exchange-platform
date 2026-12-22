# TASK-INT-001 D1 独立自定义组合端到端集成与验收

## 1. 任务基本信息

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 名称 / 状态 | TASK-INT-001 / INTEGRATION / D1独立组合阶段集成与适用验收 / PLANNED（本窗口仅生成，未授权启动） |
| 域/子系统/阶段 | P-01～04阶段1闭环，接现有网关、M/A日历/主数据/Dataset、Python及前端；不扩展D1之外业务 |
| 起始基线/知识版本 | 创建时master@c8ddf37b46d136043392ef783bd628088e0aa1b8；预计接续TASK-P-04-001及P-01原有暂停工作区，实际启动必须重核HEAD、状态和知识 |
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

先读取当前隔离环境、路由配置、迁移和fixture，不连任何项目业务库。逐服务列明实际部署进程、端口、schema、Python解释器、容器/本地网关和fixture来源；用API调用及数据库事实证明网关不是绕过。公开第三方源不是默认测试依赖。实际P-04任务使用生产M查询/A生产查询切片、真实Python FastAPI、随机HTTP端口和专用隔离MySQL/Redis；M夹具仅因V29硬编码basic_info而跳过该迁移并执行适用迁移，外部Tushare由sample JSON fixture代替。G5必须重新判断既有夹具是否可覆盖真实完整UI→网关路由，不能假设上一轮隔离栈已常驻。

## 17. 集成验收标准

所有§13场景沿真实已授权闭环到持久化原行及可查询页面通过；§14数据/时间/并发/事务边界有实际断言；旧G1 CRUD关键基础路径和本阶段完整发布/取消/删除/归档边界实际覆盖（尊重原P-01任务授权，不自动解除PAUSED以外限制）；接口无Mock替代核心模块；源字段/状态可追溯；相关缺陷归属明确。任务必须执行独立task-review并完成D1适用业务验收才可DONE。供应商live覆盖若凭证/安全环境不具备则分维度记录未验，不让fixture冒报live；不能自动扩大至业务数据库或有副作用采集。

## 18. 实际集成结果

尚未启动；无通过结论。TASK-P-04-001的Java/Python/浏览器回归不能替代本任务真实网关全链、独立task-review及D1业务验收。执行后按场景、代码/知识基线、环境/命令、数量/结果/退出码及未覆盖依赖逐项记录。

## 19. 发现的问题及责任归属

ISSUE-012基础CRUD/全链缺口仍OPEN；P-01 G1按用户既有安排PAUSED，集成运行前尊重任务输入与模块授权。真实M全采集发布流程、live source coverage和其适用验收分别核对，不用一条P读切片覆盖它们。ISSUE-019因用户范围取消独立拆股而CLOSED；不是来源覆盖验证通过。新发现由模块/能力/环境负责人归属，不在集成任务旁建替代。

## 20. 相关知识更新

按实情更新P-01～04、CAP-04/05/08及业务契约、ISSUES、STATUS；引用原场景证据，分离独立/真实依赖/业务验收状态。不重复写源代码，也不把D1通过延伸为P完整模块、阶段7/8完成。

## 21. 任务收尾及交接

本文件仅为下一项建议，未授权、未启动；当前唯一已完成任务是TASK-P-04-001 G4，不自动切换活动任务。G5启动时先重新核验HEAD、Git状态、必要Python/依赖、GitNexus、用户原有P-01 PAUSED任务与可隔离网关方案；确保一个开发窗口串行负责。成功条件为§17及task-review/D1适用验收完成。无提交/推送授权。

### 当前恢复检查点

尚未开始。创建时工作基线为master@c8ddf37b46d136043392ef783bd628088e0aa1b8；TASK-P-04-001当前G4及本次新文档均为未提交成果，启动时先以实际`git status --short`、`git diff`及被忽略本地文件重核，不重置/暂存/覆盖。不存在依赖于保持运行的本任务服务；实际G4本窗口临时MySQL/Redis/Python/Chrome/Vite已退出，专属早期失败测试临时数据库已核实退出并清理。没有启动集成/审查或写入下项里程碑。首个动作是只读环境/路由/隔离权限清单，满足后逐项运行真实闭环。
