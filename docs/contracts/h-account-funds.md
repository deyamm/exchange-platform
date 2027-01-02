# H账户与资金基础契约（D2/G1）

来源：TASK-H-01-001；基线c8b4b2c加任务工作区。局部实现契约，不改变正式需求，不宣称全平台IAM或统一收益能力完成。

## 操作与归属

D2/G5停用守卫补齐：在账户行锁和本地事务内同时核验ACTIVE现金预留及PENDING委托；卖单无现金预留也不得绕过停用检查。取消或处理完毕后可用新version停用，拒绝不改变账户版本、冻结数量或原流水；沿用40901，无HTTP字段或迁移变化。

普通HTTP `/api/v1/research/accounts` 仅服务配置的单个个人归属（`account.owner-id`，默认PERSONAL）；创建服务端固定DAILY/CUSTOM；D7/G3显式固定策略绑定后可切为DAILY/STRATEGY，资金/读取兼容两种日常方式。系统沿既有个人应用部署边界，没有可信登录主体，因此不接收owner/type/task/attempt作为授权凭据，不宣称多用户对象授权。生产多用户开放前仍需ISSUE-011；不新建IAM。历史账户只由进程内service的HistoricalContext(taskId, attemptId, businessTime)初始化，固定HISTORICAL/STRATEGY；同上下文一账户。日常读写限定owner+DAILY，历史读写必须精确匹配所属task/attempt，没有公共历史维护路由。

创建POST：eventId、code、name、description、initialCash、benchmarkCode（可空）；GET列表/详情；PUT基础全量替换name/description/benchmarkCode（可空清除）+version；POST /{id}/status：enabled+version。编码规范大写且不可编辑，初始资金不可编辑，停用保留账务且存在ACTIVE预留或PENDING委托时拒绝；停用拒绝新增资金变动/冻结。内部释放/结算保留安全收尾入口。无策略绑定/账户组合派生。

POST /{id}/cash-flows：eventId、direction(DEPOSIT/WITHDRAW)、amount、reason；GET /{id}/ledger?pageNo=1&pageSize=20。响应复用ApiResponse/PageResult。GET /{id}/reconciliation核对现金=流水cashDelta合计、冻结=流水frozenDelta合计=ACTIVE预留合计。内部reserve/release/settle没有HTTP路由；结算引用原预留且实际金额<=预留，唯一终态，重试返回原事件结果。G1不伪造委托/成交，真实使用方G2后接入。

## 数值、时点与事实

CNY元：严格十进制字符串，0～9999999999999999.99，最多2位小数，正入出金/预留/结算；初始允许0。拒绝科学计数、符号、空、NaN、浮点JSON和超精度。余额DECIMAL(18,2)，份额/净值DECIMAL(38,18)，Python局部精度60、HALF_EVEN。所有业务/审计时点由服务器Clock或历史上下文提供，UTC DATETIME(3)存储，HTTP带+08:00偏移。

初始及外部流由Python实际HTTP `/api/v1/research/account-cash-flow/evaluate` 执行份额法，Java提供cashBefore/sharesBefore/segment/amount/direction及显式businessTime，版本1、h-cash-flow-v1。输出cashAfter/sharesAfter/navBefore/segment/segmentEnded，保留原计划+结果。初始0无有效段；正初始资金净值1；全额出金终止当前段，后续正入金新段。纯现金的preAssets=cashBefore，为当时有效估值，不读取未来行情。冻结不减少现金或份额。结算扣现金但不赎份额，标记估值待确认，阻止后续外部资金流继续以现金代替证券总资产；G2必须提供真实估值后才解除，无现金估值旁路。

## 幂等与事务

创建按owner+accountType+createEventId唯一，历史按task+attempt唯一；资金事件按accountId+eventId唯一，预留按accountId+reservationId唯一。同身份规范化内容不同40901；版本冲突40902；非法/不足40001；越界账户40401；依赖不可用50301。重试读保存的原响应（可能旧版本），当前详情另查；查询不触发写入。失败事件不保留成功标记，可同键安全重试。账户行FOR UPDATE确保跨实例串行化，本地事务原子写主档/现金/预留/不可变流水/份额依据/原响应；Python只纯计算，无远程写事务。数据库唯一键作为并发最终保护；无Redis账本。

## 模型及阶段边界

V5新增research_account、research_account_event、research_account_reservation。主档保留现金/冻结/份额/净值段与修订；event同时为不可变资金流水、幂等原响应、初始/外部流前估值和份额依据；reservation表达真实预留身份与终态。无S/B/P写依赖，不建未来委托/持仓/快照/收益表。可选基准只读A的MARKET_ASSET_INDEX已发布查询，无基准无A调用。独立验证、真实依赖集成、浏览器及独立审查结论分别记录任务，不凭本契约判为通过。

## G2证券账务增量

V6新增`research_account_order`、`research_account_position`、`research_account_action`并在账户上保存`securities_date`。委托eventId与规范化资产/方向/数量绑定；账户版本在任何到期订单/权益同步后、创建新委托前重新核验。买单预留实际费用后的金额，卖单冻结可用数量；取消释放，拒绝/成交将对应H reservation或position及不可变H event与订单/持仓在同一账户锁/事务结算。

费用配置默认`account.trade.fee=0.00`，非负且最多2位小数；G2默认全量成交，无撮合或部分成交。Python `/research/accounting/trade/evaluate`、`/corporate-action/evaluate`和`/market/evaluate`仅返回纯计算/受控读取结果；Java核对结果后写H事实。账户订单状态为PENDING/FILLED/REJECTED/CANCELLED。依赖/行情异常保持PENDING并保存diagnostic，定时重试；明确不可成交的业务结果为REJECTED且释放预留/冻结。`AccountOrderView.diagnostic`是此局部账务事实查询诊断。

资金流若账户valuationKind=SECURITIES，需逐持仓计算现金流前估值并在H event calculationJson内保存逐项行情与sourceDate证据。任何持仓缺价时整笔外部现金流失败，不更新现金、份额或流水；估值不按现金余额替代证券资产。BD-11事件来源本次隔离集成为JUnit fixture，真实供应商覆盖未由G2通过。

D7/G3方式切换、策略实例及更换释放未成交占用见[日常执行契约](h-daily-execution-v1.md)；不改变本协议金额/份额/事件幂等和个人归属。策略账户自主交易由独立服务端守卫拒绝，日常出入金仍沿原实际证券估值。

## 日常账务归属

操作时间按上海日终截止（默认17:30）分配交易日，严格早于截止计当天，整点及以后顺延，休市日顺延；首次保存的当天截止设置固定。成功操作保存归属日期，幂等重放不重新分配。出入金继续按操作时点资产估值调整份额，不参加整日收益。完整账务状态在业务事务完成时与资金、持仓一同保存，细节见[日终维护](h-account-snapshots.md)。名称、说明和基准修改不改变金融账务时间或使资产快照失效。
