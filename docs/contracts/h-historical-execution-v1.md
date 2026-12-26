# H 历史绑定与投资执行 v1

适用D4/G4 [TASK-H-09-001](../development/tasks/H/TASK-H-09-001.md)，目标见投资需求§10.4.1.1/10.4.2.3及[D4计划G4](../development/plans/TASK-KNW-006.md#groups)。H拥有绑定、采用、方案、委托、成交及实际状态；S拥有固定实例及原决策，B后续只驱动可信时钟。没有新增历史HTTP控制或B私有账本。

## 受信入口、固定身份与锁序

`HistoricalInvestmentService`是进程内入口：`bind(context,account,strategy,version,arrangement)`、`advance(context,account)`、`adopt(context,account,decision)`、`execution(context,account,executionId)`、`originalOrder(context,account,orderId)`、`binding(context,account)`和`invalidate(context,account)`。context沿`AccountService.HistoricalContext(taskId,attemptId,businessTime)`；驱动使用上海`+08:00`业务时点。普通Controller不能注入context、历史日期、持仓或资金。

先由H-01 initializeHistorical创建HISTORICAL/STRATEGY账户；task/attempt精确匹配账户及固定绑定。V15新增`research_historical_binding`，account主键及task/attempt、instance唯一键保护一个账户永久绑定同一策略发布版本与安排；历史禁止换版本/安排，失效attempt不能重新启用。H提交绑定保留后才调用S创建/启动，S环境lock在账户锁内填入唯一instanceId；并发只有一个实例完成准入，失败可按同一固定绑定重试。

锁序为S实例→其事件/尝试/策略身份（由S执行路径负责）→H账户→H绑定。S引用写入、bind保留及invalidate终结短事务先取制品gate；gate内对H可能跨远程工作持有的实例/账户/绑定用`FOR UPDATE NOWAIT`，MySQL 3572转换为40901 `HISTORICAL_STATE_BUSY`，回滚整个短事务。重试仍须沿原固定身份、当前修订及有效attempt检查。H advance/adopt仍先锁S实例再锁H，不取gate，保留原H锁及资产事务；因此慢H不会通过gate冻结无关S清理。bind的H保留事务提交后才进入S，invalidate先停止S再独立标记H失效；两阶段失败仍按原固定绑定重试，不伪称跨事务原子。S适配器lock只读已保存H状态并本地锁定，没有行情HTTP或反向调用S。H事务内的Python只是纯计算，不能被当作分布式业务提交。

## 时钟与实际状态

`advance`拒绝倒退、跨过运行中事件或跳过待执行方案的09:15；同点可安全重试。历史定时器不使用机器时钟。先调用H历史synchronize应用已到期权益/委托，再形成环境实际状态，最后确认到窗口的方案。缺日历、来源或价格使当次事务回滚，不推测无事件。

`HistoricalEnvironmentAdapter`默认注册HISTORICAL_BACKTEST；`HistoricalAccountState`保存实际H修订、现金/数量/成本/净值/持有交易日数及权重。开盘前沿前一交易日收盘估值，09:15后沿有效参考价，收盘后沿可见收盘；持有时长从原FILLED订单跨零事实和已发布日历恢复。原持仓取得事实或日历缺失明确拒绝，D6/G2持有时长兼容同一A已发布日历分段读取，边界及验证范围见[B历史账户契约](backtest-account-v1.md)；市场/证券单次补齐仍保留原有界窗口，B日级调用不得跳过待执行窗口或漏日。

S read/lock复核唯一实例、版本/attempt、active、精确逻辑时钟、账户原修订及保存状态，比较完整状态；下一事件读取实际成交后状态，绝不把上次目标当成交。`account.history.adapter-enabled=false`只供显式替代适配的隔离测试，默认生产启用。

## 采用、原方案与自动确认

V15 `research_account_execution`按decisionId全局唯一；保存account/instance/version/attempt、原逻辑时点、原configuration、采用及执行状态、修订、方案和实际结果。采用重新核对S原提交事件/currentAttempt/run成功、固定绑定及S实例修订、实际H状态。异账户/版本/实例/attempt明确拒绝；过期或资产修订变化记录REJECTED/STALE原因。

VALID合法配置才产生普通调仓；HOLD无论有无configuration都记录NO_ACTION，NO_DECISION记录拒绝，FAILED没有可采用S原决策。显式全现金以原合法配置为准，持有股票时可生成卖出方案，不能从null/未知推导清仓。新VALID替代尚未确认旧方案时，旧原记录保留CANCELLED和新decision引用。

新采用统一按严格下一09:15窗口选择生效日：09:15之前可在该开市日生效，恰好09:15及之后均进入下一开市日。此前已采用且到期的方案才在本窗口自动确认；不能把新决策采用和旧方案确认混为同一时点行为。确认时先完成公司行为，保存真实账户修订、实际状态、参考价/行情输入证据、生效日及Python sizing原输入/输出。配置不改写、不归一化；股票/CNY限制沿H现有边界，指数不可交易。

`h-rebalance-v1`是新增H纯计算，Java调用`POST /api/v1/research/accounting/rebalance/evaluate`：cash/fee单位CNY、quantities单位股、prices为每股CNY、weights为绝对比例Decimal文本。目标按权益后总资产×权重/参考价向下取整数股；卖出可包含送转余股。代码按完整身份稳定排序，先卖后买，费用及可用现金限制买入，零数量保留原因。金额HALF_EVEN到分，数量/比例18位，原S权重不变；省略权重表示目标0而不是遗漏数据。

Java按原行顺序沿显式`historicalPlanPreview/Submit`→historicalSynchronize；方案入口复核H原execution的account/attempt、ADOPTED/PENDING、原decisionTime严格早于生效切换、精确到期窗口和固定委托eventId，才能使用原effectiveDate。普通`historicalPreview/Submit`保持新委托严格下一窗口规则。执行继续先复核真实卖出FILLED及回款，再允许买入。每笔委托eventId固定于execution/stock/side，原H订单/资金事件及成交继续各自幂等。部分或不足记录PARTIAL及原因/实际状态；无假成交。整次确认SQL/HTTP失败回滚全部新增账务/委托/权益，另事务只保存待执行方案diagnostic修订，保留原身份在同点重试；过期窗口不自动补成交。

## 原读及反馈

`execution`只读原configuration/plan/result，`originalOrder`只读本attempt原预览、委托及成交结果，不取行情或执行。H日常Controller、资金流、预览/提交/列表及定时批次保持DAILY/CUSTOM守卫；历史自主交易、换策略和外部入出金均无普通入口。

`HistoricalFeedbackProvider`实现[strategy-original-query-v1](strategy-original-query-v1.md)首个生产owner，按S构造的五项Scope精确读取原采用；无原采用返回AWAITING_FEEDBACK。稳定source=H/feedbackId=executionId，revision随原业务处理/诊断更新。CONFIGURATION/PLAN/RESULT引用H execution，ORDER/TRADE引用原H orderId（仅FILLED有TRADE），INVESTMENT_STATE引用execution结果中的原状态ID。references最多100，优先保留原RESULT/PLAN/实际状态，订单引用是有界预览，完整明细通过RESULT/PLAN及originalOrder读取；不复制S资产账。

本契约不包含日常策略账户/人工确认/带仓更换（D7）、B任务多日编排（D6/G3）、P环境或D5用户代码隔离；日终/收益/基准继承受信适配已由D6/G2补入，见[B契约](backtest-account-v1.md)。实现及三维验证见任务/STATUS；D4/G5独立阶段证据见[TASK-REV-004](../development/tasks/integration/TASK-REV-004.md)。

## D6/G3 本地预留协作

`HistoricalInvestmentService.reserve`从原bind拆出其本地固定关系预留阶段，供B在活attempt及租约保护的短事务内调用；bind仍先reserve再按原两阶段刷新/准入，不改变已有受信调用签名或账务语义。预留只读本地原版本并写H关系，原artifact gate/NOWAIT约束保持，无行情/Runner。B取消/中断后关闭已预留关系，迟到准入由active守卫拒绝。详细控制归[B执行契约](backtest-execution-v1.md)。
