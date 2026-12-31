# S 原决策、运行与反馈查询 v1

D4/G3 [TASK-S-06-001](../development/tasks/S/TASK-S-06-001.md#verification)交付。沿用[strategy-runtime-v1](strategy-runtime-v1.md)原事实身份及[strategy-runner-v1](strategy-runner-v1.md)结果；本协议只读，不改变计算、租约、决策提交或P/H资产归属。

## 原读与分页

前缀`/api/v1/research/strategy-runtime/queries`，沿既有ApiResponse/requestId。服务入口`StrategyRuntimeQueryService`，Controller与Mapper分层；SQL标识仅来自固定白名单，值绑定。GET不调用Runner、环境投资状态read/lock、当前指标/制品检查或行情读取。

| GET路径 | 语义 |
| --- | --- |
| `/instances`、`/events`、`/runs`、`/decisions` | 有界PageResult：pageNo/pageSize/total/records；实例、逻辑事件、worker尝试和原决策分别计数 |
| `/{kind}/{id}` | 精确原ID详情；kind限上述四类，不表示latest；不存在明确错误 |
| `/overview` | 身份范围内各类状态计数及至多5条最近事件/决策，SQL聚合，不遍历结果JSON |
| `/decisions/{id}/feedback` | 独立的环境原反馈查询；环境失败不影响前一个S原读接口 |

列表支持精确`strategyId/version/instanceId/eventId/status`。空文本按未提供；ID有界；实例不接受eventId。pageNo=1..1000000，pageSize=1..100（默认1/20）。status按所查事实维度校验：实例RUNNING/STOPPED；事件PENDING/RUNNING/SUCCEEDED/FAILED/CANCELLED；run另有EXPIRED；决策VALID/HOLD/NO_DECISION。FAILED保留在run，不伪造FAILED决策。概况不接受eventId或跨维度status。列表与概况均不提供记录时间筛选，旧链接中的`from/until`参数忽略，不再校验或参与SQL条件。

显示时间为Asia/Shanghai本地ISO。各类`recordedAt`对应实例created_at、事件created_at、run started_at、决策committed_at；不是logicalTime，仅用于显示及排序。按recordedAt DESC、id DESC稳定排序，同一次count/page在只读事务快照中；跨请求是活的事实列表，新记录可能改变页位置，不提供跨页冻结快照。列表只取小字段，不加载plan/result/state/代码；V14为实际查询补加索引，不改V13或原JSON。

## 原详情及缺失

详情包含小记录、当前保存的实例控制视图（固定标识/安排及当前修订）、固定versionId的原publication、原identity/event/investmentState/priorState/plan/result/diagnostic。实例控制修订不是历史worker的修订；后者在原identity/event中保存。原run的event.attemptId为环境尝试，列表attemptNo为worker重试序号，不混用。

实例/事件详情不会隐式装载“最新一次输出”；须按其run/decision原ID读取。事件详情提供原triggerSource/currentAttemptId等控制事实；run/decision详情读取对应原run的计划/异常，decision结果取原决策。plan/result缺失为JSON null并分别标`NOT_RETAINED`，有原证据为`RETAINED`；未编译、未调用、超限省略及失败原因以原诊断为准，不补造旧计划。固定publication在未产生计划时仍可查，若原publication自身缺失也明确null。

run的FAILED/CANCELLED/EXPIRED与留存result.status可不同。原输出VALID不说明提交；只有decisionId引用指向原提交事实，仍不说明环境已采用。详情不暴露worker租约token。没有当前可运行性/数据覆盖/环境适配也能原读；实际清理操作和清理后专项仍属D5。

configuration沿原协议：weights/exposure/cashWeight均为绝对比例Decimal文本，1表示100%，零值不省略；不经JS Number中转。全现金须显式allCash=true且现金1、证券合计0；HOLD可带配置或null，NO_DECISION/FAILED不可变为清仓。阶段型只展示原阶段依据；完整型展示实际诊断，综合保留原children/合并依据，不虚构四阶段。

## 环境反馈只读适配

`StrategyFeedbackProvider`为受信Java SPI，每环境只注册一个owner。`read(Scope)`只查询环境拥有的原事实，不计算、不交易、不向S复制账本；无公开反馈写入/上传API。Scope固定decisionId、instanceId、environment、executionObjectId、environmentAttemptId，由S原决策/实例构造，不能由浏览器指定。

| 返回status | 含义 |
| --- | --- |
| NOT_CONNECTED | 该环境尚无已注册反馈producer，records=[] |
| AWAITING_FEEDBACK | 已连接但owner尚无此原决策反馈，records=[] |
| AVAILABLE | 有受信原引用；采用/处理状态属于owner事实，不能从计算状态推导 |

producer返回至多100个Feedback，每条携带`source,feedbackId,revision`及与Scope一致的五项身份、`adoptionStatus(PENDING/ADOPTED/REJECTED),executionStatus,effectiveAt,reason,references`。executionStatus由owner定义、长度有界，effectiveAt未生效可null。每条references≤100，kind限CONFIGURATION/PLAN/ORDER/TRADE/INVESTMENT_STATE/RESULT/PERFORMANCE，id为原业务ID文本（不执行任意URL）。实际状态/配置/方案/订单/成交/绩效通过所属原引用读取；S不重算收益或保存金额账。

幂等身份为Scope下的`(source,feedbackId)`：producer负责原引用稳定、修订及实际业务状态真实性；S单次响应中相同内容去重，同身份不同修订/内容冲突、异决策/实例/环境/对象/attempt或非法引用拒绝。owner可在后续原查询返回更新后的revision，不在S另建历史反馈账。producer失败、null、超限或冲突不返回“暂无反馈”空成功。G3消费者已由D4/G4的生产`HistoricalFeedbackProvider`首用，H采用/方案/订单/成交及实际状态均读原引用，协议见[h-historical-execution-v1](h-historical-execution-v1.md)；G5独立阶段复核另计，P/日常仍待后续。

## 页面与控制

`/strategy-runtime`动态路由/菜单提供列表，`/strategy-runtime/detail`提供独立详情；`StrategyRuntimeDetailPage`装配`StrategyRuntimeDetail`，runtimeApi及strategyRuntime类型消费上述协议。列表查询条件和详情kind/id分别写入URL，刷新恢复记录编号；旧列表URL携带id时跳转详情，返回列表恢复已提交筛选与页码。列表/详情/反馈分别保护请求顺序，失败提示并标识上次成功结果，旧响应不覆盖新身份。数值按原文本显示，原版本、参数、来源/指标、阶段或完整诊断可展开。

控制沿G2原接口：只有已注册执行适配器且非HISTORICAL_BACKTEST时展示启停/固定事件触发及适用取消/失败重试；服务端仍复核原修订/守卫。未注册适配不展示虚构对象创建；历史控制只属于受信任务，页面仅原读。G3浏览器使用明确的隔离环境适配夹具，不代表真实P/日常产品已接通。

## D7/G2 P原反馈引用

INDEPENDENT_PORTFOLIO已注册PortfolioFeedbackProvider；无P采用返回AWAITING_FEEDBACK，P源失败仍明确失败。RESULT为P原adoptionId，INVESTMENT_STATE为P原prepared stateId，CONFIGURATION为原PCFG，PERFORMANCE为该配置关联的P-04原PSNP（最多90条）；不新增SNAPSHOT种类、不复制净值结果。P adopt状态ADOPTED映射ADOPTED，其余映射REJECTED，NO_ACTION/HOLD详细原因保留；executionStatus独立PENDING/EFFECTIVE/REPLACED/CANCELLED/NO_ACTION。五项Scope、P归属/原配置ID须一致，清理/当前来源中断不阻碍原读；S原查询服务保持已有SPI，无GET采用/重算副作用。

## D7/G3 日常H原反馈引用

DAILY_ACCOUNT已接生产`DailyFeedbackProvider`，复用H历史反馈的原件投影及五项Scope校验；RESULT为H execution，INVESTMENT_STATE为H准备状态或execution的RESULT实际状态。原准备/方案/成交保留各自时点与修订，GET不创建状态、不处理到期账务或重取当前来源。结束绑定和真清理不删除原件；未采用/未生成与失败明确区分。H路由、绑定及执行规则见[日常执行契约](h-daily-execution-v1.md)，G5完整跨环境汇聚另计。

## D7/G5 跨环境原件、表现引用与保存投影

在既有`/strategy-runtime/queries/decisions/{decisionId}/feedback`旁兼容增加三个只读GET，原反馈结构、采用及交易规则不变；五项Scope始终由服务端原decision→instance恢复，不接受HTTP上传对象、环境或attempt。S只编排查询；P/H/B所属adapter校验原件归属，不新增S资产副本。

| 路径（相对上述feedback根） | 行为 |
| --- | --- |
| `/results?pageNo=1&pageSize=20` | `PageResult<Reference>`，页号1～1000000、页长1～100；独立发现已有表现，不创建分析。P仅原采用的配置关联快照，含失效修订，trade_date/revision/id倒序；日常H为本账户原收益区间，沿H既有排序；B精确原attempt及已有原分析，最多2项，不选择最新attempt。未形成分析无分析引用，失败分析仍带原失败状态 |
| `/originals/{referenceKind}/{referenceId}` | 读取指定环境原件，不能仅凭ID存在或出现在别的决策引用中通过；旧原件即使不在当前发现页仍可按ID读取。允许既有七类及`BACKTEST_ATTEMPT`、`BACKTEST_ANALYSIS`；拒绝任意URL/未知类型/异对象或attempt。不允许借此放宽普通H历史HTTP权限 |
| `/projection?pageNo=1&pageSize=20` | 可选当前保存投影，与原run.investmentState分开。P为最新日期原修订及有效性；H日常复用H所属账户派生只读接口，含数量/成本、原日终修订和缺值原因，持仓有界；历史仅保存绑定状态，不取当前市场或伪装当前估值 |

原件及投影响应为`{scope,basis,temporalRole,kind,referenceId,data}`；`basis`分别为THEORETICAL、SIMULATED_DAILY、SIMULATED_HISTORICAL，时序角色分别为ORIGINAL和CURRENT_SAVED_PROJECTION。`data`保留环境原ID/日期/修订/状态/失效依据；日常收益补充ACCOUNT_INTERVAL_NOT_SINGLE_DECISION，不能据账户区间绩效归因单次决策。B原尝试保留task/attempt及固定配置，原分析由三重身份核验。

P的RESULT、INVESTMENT_STATE、CONFIGURATION、PERFORMANCE沿原adoption/state/configuration/snapshot读取；配置成员权重为绝对比例十进制文本。H的RESULT/CONFIGURATION/PLAN读取精确原execution，ORDER/TRADE还须存在于该execution原result.orders，TRADE须实际FILLED；原成交金额、数量、费用保持十进制文本。INVESTMENT_STATE只读execution所保存的actualState，不创建准备状态。日常收益从H原读返回CURRENT/STALE及原输入/结果，归整个账户区间；停止/结束旧绑定仍按原绑定身份查询。

projection附`comparison`：仅当原配置存在完整权重/现金比例、投影有明确日期、有效同修订估值及完整持仓集合时，返回AVAILABLE与`rows[{assetCode,targetWeight,actualWeight,difference}]`；difference为实际减目标，单位ABSOLUTE_WEIGHT（1=100%），保持BigDecimal十进制文本。完整集合中不存在的成员为0；不完整页、null权重/现金、失效估值、无原目标、历史绑定均UNKNOWN及原因。比较明确是“原目标与所示日期当前保存投影”，不是原决策时点偏离、收益归因或交易建议。原时点依据仍为原run.investmentState，不用当前数据回填。

详情页`/strategy-runtime/detail`提供保存记录按钮、表现分页和记录编号刷新；URL保存`referenceKind/referenceId/environmentPage`，原件、表现列表、当前投影分别隔离迟到响应。原S详情、原反馈、表现引用、原件及当前投影失败分别显示；源失败不返回伪空，不遮蔽原S证据。GET不调用Runner、行情、同步、采用、成交或分析形成；已有读接口可能回显当前生命周期/失效状态，不能将其当作不可变原计算字段。实现与实际验证主存[TASK-S-06-002](../development/tasks/S/TASK-S-06-002.md#verification)，完整D7出口和D8不随此兼容接口完成。

## D8/G4 区间表现与贡献原件

相对`/decisions/{id}/feedback`兼容新增GET `/analyses`：可选`fromDate/toDate`须同时提供，ISO上海业务日期，按原分析闭区间**精确匹配**（允许同日）；同时省略则分页发现全部已保存区间。该日期筛选仅用于分析区间，列表取消记录时间筛选不影响此接口。pageNo=1～1000000、pageSize=1～100，默认1/20。缺单侧日期/倒序/分页非法40001；原decision缺失40401；环境未连接/归属冲突40901；源失败明确错误，不伪装成无数据。

返回`PageResult<{kind,id,fromDate,toDate,attribution}>`，只查已有分析，不计算/估值/形成原件。P/H摘要SQL只选原ID与日期、created_at/id倒序，同一分页count/records共享RR视图；不加载全历史JSON。B保持精确原task/attempt，原日期取固定task.plan.environment，已有原分析才列出，失败/取消未形成分析则空列表，仍可沿原`results`回看attempt诊断。

| 新原件kind / 环境 | 归属及范围 | attribution |
| --- | --- | --- |
| PORTFOLIO_ANALYSIS / INDEPENDENT_PORTFOLIO | 原采用所属portfolioId的P-06/07保存报告，可能跨多个配置；不将区间贡献称为某次采用因果收益 | PORTFOLIO_INTERVAL_NOT_SINGLE_DECISION |
| ACCOUNT_ANALYSIS / DAILY_ACCOUNT | 精确原日常绑定的accountId→`ACCOUNT:<id>` P账户来源报告；原H收益、实际贡献/费用/外部资金流仍归所属原分析/H事实 | ACCOUNT_INTERVAL_NOT_SINGLE_DECISION |
| BACKTEST_ANALYSIS / HISTORICAL_BACKTEST | 沿既有B读取，限定原instance/account/attempt/task，不能改用当前或最近attempt | BACKTEST_ATTEMPT_INTERVAL |

既有`/originals/{kind}/{id}`兼容接受前两种新kind，沿原decision/instance构造五项Scope，不信任HTTP输入环境或对象。P适配器验证原采用Scope及报告portfolioId；H适配器验证原绑定（含ENDED）和`ACCOUNT:<accountId>`报告归属；B原三重身份守卫不变。原ID不必出现在本次发现页或日期筛选中，不能以新筛选重算旧报告。原报告完整`result`不改写，P/H附上述attribution；没有S收益/归因副本或新表。P原件读取不再依赖无关快照发现页的可用性。

前端`StrategyRuntimeDetail`将决策目标、采用/处理/实际成交反馈、当前持仓快照及已保存区间分析分列。分析日期/分页写入`analysisFrom/analysisTo/analysisPage`，原ID沿既有`referenceKind/referenceId`整页恢复。区间发现独立代次、loading/错误/上次成功范围，切身份/路由/卸载使迟到响应失效；编辑日期不改写已提交查询口径。`StrategyPerformanceOriginal`只展示所属原结果：P加权/等权、H实际、B历史分列，零值保留精确文本，不可用原因及失败诊断保留。P首日前收与H/B原起点、基准共同日期、原风险配置、贡献单位/核对和费用依据明确；B缺贡献时不从目标权重推算。

原分析中的sourceStatus/current等均是**保存时**状态，不在GET重验或回写；当前H原收益GET仍可返回STALE。跨区间/环境不作无口径排名。新查询与原件支持停止/换绑定/制品清理后的离线原读，实际验证及边界见[TASK-S-07-001](../development/tasks/S/TASK-S-07-001.md#verification)。G5最终集成和独立审查另计。

页面用语以具体业务对象为准：“原XX”表示保存时的记录，不表示另一套业务对象；展示统一使用“策略决策”“当前持仓快照”“总资产占比”“净投入资金”等词语。协议字段、枚举、存储值及固定版本声明保持兼容，历史文案只在展示层转换。
