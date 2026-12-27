# S 原决策、运行与反馈查询 v1

D4/G3 [TASK-S-06-001](../development/tasks/S/TASK-S-06-001.md#verification)交付。沿用[strategy-runtime-v1](strategy-runtime-v1.md)原事实身份及[strategy-runner-v1](strategy-runner-v1.md)结果；本协议只读，不改变计算、租约、决策提交或P/H资产归属。

## 原读与分页

前缀`/api/v1/research/strategy-runtime/queries`，沿既有ApiResponse/requestId。服务入口`StrategyRuntimeQueryService`，Controller与Mapper分层；SQL标识仅来自固定白名单，值绑定。GET不调用Runner、环境投资状态read/lock、当前指标/制品检查或行情读取。

| GET路径 | 语义 |
| --- | --- |
| `/instances`、`/events`、`/runs`、`/decisions` | 有界PageResult：pageNo/pageSize/total/records；实例、逻辑事件、worker尝试和原决策分别计数 |
| `/{kind}/{id}` | 精确原ID详情；kind限上述四类，不表示latest；不存在明确错误 |
| `/overview` | 身份/时间范围内各类状态计数及至多5条最近事件/决策，SQL聚合，不遍历结果JSON |
| `/decisions/{id}/feedback` | 独立的环境原反馈查询；环境失败不影响前一个S原读接口 |

列表支持精确`strategyId/version/instanceId/eventId/status`及`from/until`。空文本按未提供；ID有界；实例不接受eventId。pageNo=1..1000000，pageSize=1..100（默认1/20）。status按所查事实维度校验：实例RUNNING/STOPPED；事件PENDING/RUNNING/SUCCEEDED/FAILED/CANCELLED；run另有EXPIRED；决策VALID/HOLD/NO_DECISION。FAILED保留在run，不伪造FAILED决策。概况不接受eventId或跨维度status。

时间为Asia/Shanghai本地ISO，拒绝Z/偏移；区间`[from,until)`。过滤/排序使用各类`recordedAt`：实例created_at、事件created_at、run started_at、决策committed_at；不是logicalTime。按recordedAt DESC、id DESC稳定排序，同一次count/page在只读事务快照中；跨请求是活的事实列表，新记录可能改变页位置，不提供跨页冻结快照。列表只取小字段，不加载plan/result/state/代码；V14为实际查询补加索引，不改V13或原JSON。

## 原详情及缺失

详情包含小记录、当前保存的实例控制视图（固定身份/安排及当前修订）、固定versionId的原publication、原identity/event/investmentState/priorState/plan/result/diagnostic。实例控制修订不是历史worker的修订；后者在原identity/event中保存。原run的event.attemptId为环境尝试，列表attemptNo为worker重试序号，不混用。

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

`/strategy-runtime`动态路由/菜单，Vue页面、runtimeApi及strategyRuntime类型消费上述协议；查询条件和原kind/id写入URL，刷新恢复原ID。列表/详情/反馈分别保护请求顺序，失败提示并标识上次成功结果，旧响应不覆盖新身份。数值按原文本显示，原版本、参数、来源/指标、阶段或完整诊断可展开。

控制沿G2原接口：只有已注册执行适配器且非HISTORICAL_BACKTEST时展示启停/固定事件触发及适用取消/失败重试；服务端仍复核原修订/守卫。未注册适配不展示虚构对象创建；历史控制只属于受信任务，页面仅原读。G3浏览器使用明确的隔离环境适配夹具，不代表真实P/日常产品已接通。

## D7/G2 P原反馈引用

INDEPENDENT_PORTFOLIO已注册PortfolioFeedbackProvider；无P采用返回AWAITING_FEEDBACK，P源失败仍明确失败。RESULT为P原adoptionId，INVESTMENT_STATE为P原prepared stateId，CONFIGURATION为原PCFG，PERFORMANCE为该配置关联的P-04原PSNP（最多90条）；不新增SNAPSHOT种类、不复制净值结果。P adopt状态ADOPTED映射ADOPTED，其余映射REJECTED，NO_ACTION/HOLD详细原因保留；executionStatus独立PENDING/EFFECTIVE/REPLACED/CANCELLED/NO_ACTION。五项Scope、P归属/原配置ID须一致，清理/当前来源中断不阻碍原读；S原查询服务保持已有SPI，无GET采用/重算副作用。

## D7/G3 日常H原反馈引用

DAILY_ACCOUNT已接生产`DailyFeedbackProvider`，复用H历史反馈的原件投影及五项Scope校验；RESULT为H execution，INVESTMENT_STATE为H准备状态或execution的RESULT实际状态。原准备/方案/成交保留各自时点与修订，GET不创建状态、不处理到期账务或重取当前来源。结束绑定和真清理不删除原件；未采用/未生成与失败明确区分。H路由、绑定及执行规则见[日常执行契约](h-daily-execution-v1.md)，G5完整跨环境汇聚另计。
