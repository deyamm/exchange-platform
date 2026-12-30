# S 实例、可靠事件及原决策提交 v1

适用D4/G2 [TASK-S-05-002](../development/tasks/S/TASK-S-05-002.md)。沿用[strategy-runner-v1](strategy-runner-v1.md)计算协议及[strategy-version-v1](strategy-version-v1.md)原发布。S拥有实例、事件、worker尝试和原决策；执行环境拥有当前投资状态、采用及资产事实。

## 实例与受信环境

`StrategyRuntimeService`为Java内部统一入口。创建固定`strategyId/version/versionId/environment/executionObjectId/environmentAttemptId`及`arrangement`，初始STOPPED；没有换版本、换对象或覆盖参数操作。运行安排恰好覆盖原发布`effective.events`，各值为上海本地`HH:mm:ss`，不改变原版本的交易日周期。实例修订随启停及成功提交递增，Runner状态单独保留自身revision。

环境由服务端`StrategyEnvironmentAdapter`注册，互斥`INDEPENDENT_PORTFOLIO/DAILY_ACCOUNT/HISTORICAL_BACKTEST`；缺适配器明确拒绝，不创建替代P/H对象。G2测试SQL夹具只作隔离用例；G4已接入生产H历史适配，固定H时钟/实际状态和锁序见[h-historical-execution-v1](h-historical-execution-v1.md)，D7/G2已接生产P适配，日常G3生产适配见[h-daily-execution-v1](h-daily-execution-v1.md)。适配器职责：

- `logicalTime(instance)`提供受信当前时钟，历史由task/attempt提供，不能按机器日期推进。
- `read(instance,time)`在事务外校验对象/固定绑定/attempt、可运行性、能力及必要数据就绪，返回G1只读状态。
- `lock(instance,time)`在同一research短事务中锁定所属环境当前事实；拒绝已停用/重绑定/失效attempt及未就绪数据，并返回原读取的相同完整状态。不得做HTTP、跨库分布式锁或另存S资产账。S引用写入先取制品gate，再沿实例→事件→尝试→策略身份/模板→环境的锁序，沿用所属资产事务并联验。H可能跨远程读取持有的实例/账户/绑定行，在gate内必须`FOR UPDATE NOWAIT`；MySQL 3572映射为40901 `HISTORICAL_STATE_BUSY`并回滚整个短事务，及时释放gate。调用方按同一固定标识重读当前修订后重试，不得忙等或假定已有部分提交；其他SQL错误原样保留。未来P/日常适配也须避免在gate内等待远程工作所属行。

同一环境/执行对象只有一个RUNNING实例：`active_object_key=hash([environment,executionObjectId])`唯一，STOPPED为NULL。S侧唯一键不替代G4账户所属事务的绑定占用。环境attempt固定于实例，worker重试不更换它；两个历史attempt必须有独立对象/实例/状态。

## 事件、尝试和恢复

逻辑事件唯一键为`(instance_id,event_type,logical_time)`，逻辑时间必须是保存安排在指定日的时点，且不晚于受信环境时钟、属于已发布开市日。MANUAL/SCHEDULED/HISTORICAL共用该键；requestId及网络重试不会新造有效决策。首个触发来源原样保存。普通/风险各按原版本周期；未到期沿G1返回HOLD且无配置，不绕过周期。

事件`PENDING→RUNNING→SUCCEEDED/FAILED/CANCELLED`；FAILED可显式重试为PENDING，原记录不覆盖；SUCCEEDED/CANCELLED不可重试。每次claim新建`research_strategy_run`，attempt_no递增，状态`RUNNING→SUCCEEDED/FAILED/CANCELLED/EXPIRED`；租约token及当前attempt共同隔离迟到结果。

同一实例最多一个计算占用，待处理事件按逻辑时间及同点EXIT_RISK优先；计算仍由G1负责退出优先。MySQL实例锁串行状态推进，事件/尝试锁内均使用当前锁定读，避免Repeatable Read旧快照。成功提交每逻辑事件最多一条原决策。晚于已提交状态的旧事件重试不能倒退状态，G1拒绝未来priorState。

租约使用数据库`UTC_TIMESTAMP(6)+8h`，默认180秒，部署可设`strategy.runtime.lease-seconds=30..600`；无心跳或无限续租。超时结果安全拒绝；未返回的到期占用由下一worker把旧尝试EXPIRED并重排同一事件、新建attempt。若原持有者先检测到到期并返回，则原尝试EXPIRED、事件FAILED，按失败流程显式重试。停止/取消不承诺杀死远程HTTP；它们立即使旧响应不可提交。实例停止同时取消未claim事件，释放有效对象占用；重启实例从受信当前日恢复安排；V16的`schedule_not_before`保存精确受信重启时点，仅显式重启设置，首次启动仍沿原当日受理规则。调度过滤与触发事务内复核共同拒绝早于该边界的新事件，已有原事件保持原身份/终态，不补跑显式停止期间事件；当日后续安排及服务重启后的边界继续有效。

既有Spring scheduler默认每5秒tick，可用`strategy.runtime.scheduler-enabled=false`关闭；每次扫描20个实例、每实例最多补5个自然日，持久schedule_date恢复服务离线期间的漏触发，日历缺失不推进游标。历史实例不由机器调度器造事件。每轮处理最多20个PENDING或已到期RUNNING事件，未到期占用不会挤占恢复查询；多进程以SQL锁和唯一键兜底，内存游标不承担可靠性。

## 原子提交与原证据

事务边界为claim/输入留存/最终提交，G1编译、M/A读取和Python HTTP均在事务外。G1兼容增加`validate`及带`retainPlan`回调的evaluate；原evaluate签名继续可用；另增`retainResponse`回调，在解码原DTO后、协议/来源/固定依赖复查前捕获返回值。复查拒绝时也沿原12MiB限制留存已返回原响应，不保存任意Feign错误正文，不据原VALID响应形成决策。HTTP前保存原计划证据，含原发布/子版本、实际生效参数、候选、coverage及metricPlans；旧内置计划保留原制品字节，D5/G3自定义artifactBase64不复制到run JSON，保留固定摘要/完整声明及覆盖原wire的planHash，具体形状和重新准入见[Runner契约](strategy-runner-v1.md#d5-custom)。失败编译仍保留事件、固定版本引用和异常，不伪造未产生的计划。

提交重新锁实例、事件和尝试，复核RUNNING、实例修订、当前attempt、token、数据库租约；按固定顺序锁根/传递子策略启停世代及原模板/实现/制品，比较原快照/摘要。S-01新增`activation_revision`，仅实际启停转换递增，停用后再启用也拒绝旧结果。环境锁内比较完整投资状态；所有可能阻塞的准入锁后再次验证租约。

一次短事务写入原决策result_json、原尝试结果/终态、事件终态及实例新Runner状态并释放占用。事件和run各有决策唯一键。SQL任一步失败则全部回滚；单独短事务保留失败及已返回的原结果，无可采用半决策。取消/过期旧attempt的晚响应可追加原结果，不改变旧终态或新尝试。JSON原证据上限12MiB（MEDIUMTEXT留余量），超限拒绝；超限响应不保存或采用配置，原尝试保留resultOmitted诊断并进入失败终态，不因失败记录重复超限而遗留RUNNING。

| G1结果 | G2落存及采用语义 |
| --- | --- |
| VALID | SUCCEEDED原决策及合法配置，可供后续环境独立判断采用 |
| HOLD | SUCCEEDED原决策；到期且目标等于实际时有配置，未到期时配置null；两者都不产生普通调仓 |
| NO_DECISION | SUCCEEDED计算记录/原决策，configuration/state=null，不推进Runner状态，无可采用配置 |
| FAILED或计算/准入异常 | FAILED尝试/诊断，若有原输出则保留；不创建可采用原决策、不推进状态 |

明确全现金可为VALID或HOLD的非null配置，必须`allCash=true,cashWeight=1`且证券权重合计为0（原输出可保留零权重项）；不是NO_DECISION、FAILED或null。决策从不表示采用/成交，G3反馈关联和G4真实采用另行交付。

## 最小HTTP控制

前缀`/api/v1/research/strategy-runtime`，沿既有ApiResponse/requestId及BusinessException；个人部署信任边界不等于多用户鉴权已验收。

| 路径 | 操作/请求 |
| --- | --- |
| POST `/instances` | 精确6字段`strategyId,version,environment,executionObjectId,environmentAttemptId,arrangement`；不接受任意持仓/资金/物理绑定；历史创建仅内部服务 |
| GET `/instances/{id}` | 原控制视图，不取数/执行 |
| POST `/instances/{id}/status` | 精确`running:boolean,expectedRevision:非负整数`；旧修订冲突拒绝 |
| POST `/instances/{id}/events` | 精确`eventType`；按受信当前日及保存安排手动受理，尚未到时拒绝 |
| GET `/events/{id}` | 原受理/状态视图，不执行或复查代码 |
| POST `/events/{id}/cancel`、`/retry` | 原事件控制，无参数覆盖 |

历史实例的创建、手动触发、启停及事件控制不向普通HTTP操作开放，由受信任务管理。原决策/运行分析列表、分页、反馈及页面由G3的[strategy-original-query-v1](strategy-original-query-v1.md)消费上述原事实；制品清理与活跃引用保护见[清理契约](strategy-implementation-v1.md#d5-cleanup)，S没有删除原实例/版本/决策入口。

## D6/G3 历史B驱动兼容

历史实例不再由通用S work轮询领取，B按原交易日/事件顺序显式execute，防止通用worker提前执行或以S worker重试代替B从头新尝试。日常/独立实例轮询保持。B采用前通过`StrategyHistoricalInputs`核验留存metricPlans与原输出evidence的每个必要候选/字段及预热点完整性；缺失时B失败并保留原S输出/决策，B不采用；既有S/H历史NO_DECISION原决策与拒绝采用语义保持，不能以NO_DECISION静默完成回测。该准入不改固定Python构建或日常策略语义。B状态与原证据见[B执行契约](backtest-execution-v1.md)。

## D7/G2 P适配兼容

`StrategyEnvironmentAdapter.created/stopped`为default空hook，在既有S创建/停止本地事务中调用；P保存终身唯一binding/撤销待生效项，H原调用不变。生产INDEPENDENT_PORTFOLIO由P所属适配器提供真实理论状态，准备远程在gate外、最终锁只复核本地原事实；无H/B前置、无状态上传。P的唯一/生命周期/时间/批次和反馈规则见[配置](portfolio-configuration.md#d7-g2策略采用及运行控制)/[估值](portfolio-valuation.md)。固定Runner输入/SDK/构建未改变，DAILY_ACCOUNT由D7/G3接入，H固定binding/方式更换、实际状态与原反馈见[H日常执行](h-daily-execution-v1.md)。固定安排校验抽取共享StrategyArrangementRules，原语义保持。
