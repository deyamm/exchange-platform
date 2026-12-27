# H日常策略账户与投资执行 v1

适用D7/G3 [TASK-H-09-002](../development/tasks/H/TASK-H-09-002.md)。H拥有账户绑定、实际资产、采用、方案和成交；S拥有固定版本、实例、事件、Runner状态和原决策。生产环境为`DAILY_ACCOUNT`，不以P/B对象存在为前提。历史账户继续使用[历史执行契约](h-historical-execution-v1.md)，不能通过本协议维护或更换。

## 身份、准入与管理方式

普通账户创建仍固定DAILY/CUSTOM。显式绑定空账户后切为STRATEGY；方式切换要求无持仓、PENDING委托、ACTIVE预留及待执行方案。STRATEGY带仓更换固定策略或安排允许保留资产，不能借此开放自主买卖。个人归属沿`account.owner-id`，本协议不建立多用户IAM。

`research_daily_strategy_binding`保存固定strategy/version/versionId、arrangement、MANUAL/AUTO、唯一instance及previousBindingId/endedAt。唯一非空active_account_key保证每户仅一个有效绑定。S environmentAttemptId固定为bindingId；S生命周期hook同时校验环境、账户、策略/版本、安排及唯一实例，通用S接口也不能绕过。

绑定和S准入分两步：先锁外`inspectConfiguration`检查新固定STOCK版本及安排，随后本地事务保存持久绑定；`admit`再执行可重试的Runner/状态准入。远程失败保留已预留绑定，返回明确错误，同一绑定可重试准入。绑定请求携带H expectedVersion，不把网络重发自动解释成再次更换。

更换事务先复查新根/传递制品仍ACTIVE且保留，再停止旧实例、取消旧事件/方案和未成交委托并释放占用、结束旧绑定、保存新绑定及账户版本。失败全部回滚。新实例状态独立，从H现有现金/持仓/成本取得状态；原成交、账务、快照和更换链保留。旧binding不可恢复，其迟到Runner结果沿S revision/token/lease和H精确绑定复查拒绝。新绑定尚未准入时，账户已处于策略管理，由明确重试完成下一步。

## 受信状态与计算边界

`DailyEnvironmentAdapter → DailyAccountStateReader`只用服务器上海Clock及实际H事实。准备阶段在H账户事务内同步到期公司行为/委托，复用`HistoricalAccountState.snapshot`投影真实金额、数量、移动成本、原取得日的交易日持有时长；客户端不提供时钟、行情或投资状态。

状态以binding/instance/logicalTime/accountVersion/窗口保存不可变原件；窗口分09:15前、权益后盘中、15:00后。跨窗口可保存新原件，旧原件不覆盖。最终提交只锁本地事实，核同日/窗口/修订和精确绑定，不远程取数。旧日、未来状态不能重建；缺价格、已发布日历或权益依据明确拒绝，不以目标冒充持仓或缺值填零。状态的asOf为S原逻辑时点，capturedAt记录实际受信准备时点。

固定Runner/SDK/制品字节及受限profile不变。BUILTIN/UPLOAD/DEVELOPMENT继续各自已有准入；自定义默认关闭，隔离测试显式启用不能视为生产启用。

## 采用、方案与执行

1. H只采用精确当前binding对应的原成功event/current run/decision，并复核运行修订和保存的实际输入。decisionId唯一；重复采用返回原记录。HOLD保留ADOPTED/NO_ACTION，NO_DECISION拒绝普通调仓，FAILED无可采用决策；显式合法全现金可以清仓。
2. VALID采用按实际采用时间及已发布日历选严格下一09:15；恰好09:15顺延下一开市日。相同实例新VALID取消此前未执行方案，保留原身份及原因。
3. 到effectiveDate的09:15后，显式预览或后台消费先处理权益，再使用H原现金/数量、可见参考价及固定费率调用现有`h-rebalance-v1`纯数量计算。保存原input/market/sizing、binding及accountVersion，状态READY。
4. MANUAL须显式确认；AUTO由有界后台按保存安排确认。确认携带expectedRevision，重新复核日期、当前绑定/启停、账户修订、完整input及逐笔参考价。变化要求重新预览；不能用旧预览执行新资产。
5. 先卖后买，委托身份为`H09:{executionId}:{assetCode}:{side}`，复用H原预留、成交、成本及ledger；单次确认的方案/所有订单/资金/持仓/实际结果同一SQL事务。SQL失败整次回滚。现金/费用或委托拒绝保留PARTIAL及原原因，卖出失败不继续买入；不提供撮合、滑点或部分成交模型。
6. 已完成确认按原ID幂等返回。未确认方案可按revision取消；取消不撤销已成交事实。方案跨effectiveDate后EXPIRED，不能补执行旧日；本协议没有额外15:00确认截止规则。

消费者按binding ID游标每批最多100户，每户最多20个未采用原决策及20个到期方案；重启可从原事实继续，SQL唯一性/锁负责跨进程幂等。依赖失败不写资产，当前待执行原件保留有界诊断和revision以供重试。GET从不触发消费。

## 锁、清理与原反馈

绑定/方式切换沿artifact gate→S instance→H account。gate内跨环境忙行使用NOWAIT及时40901拒绝，回滚后无关清理可继续。市场/Runner预检在gate外；方案/确认使用S→H事务而不取gate，远程慢调用不阻塞全局制品gate。H账户忙返回`DAILY_STATE_BUSY`，S实例忙沿既有实例锁诊断。

有效绑定（含尚未准入及暂停可恢复）、待执行PENDING_WINDOW/READY方案、现有lease/pin/根及传递引用共同保护制品。只有精确scope的已结束binding与STOPPED实例可解除该日常引用，其他引用仍生效。真清理保留版本定义、S/H原记录及原ID读取。

`DailyFeedbackProvider`复用原H反馈投影并按五项Scope校验。RESULT引用H execution；INVESTMENT_STATE引用准备状态，或`{executionId}:RESULT`中的实际结果。反馈只是原采用/方案/委托及资产引用，S不复制H账本。原读不依赖当前Runner、coverage、市场或制品可执行性；不存在的结果明确缺失。

## HTTP与页面

根路径`/api/v1/research/accounts/{id}/strategy-runtime`，沿既有ApiResponse/requestId及40001/40401/40901错误；JSON必须精确匹配各操作字段，拒绝时钟/持仓等额外覆盖。

| 方法 / 后缀 | 请求 / 结果 |
| --- | --- |
| GET 根、`/history?pageNo=1&pageSize=20` | 当前绑定（可null）；原采用分页与最多100条绑定历史，pageSize≤100 |
| POST `/binding` | expectedVersion、strategyId、version、arrangement、confirmationMode；返回持久绑定 |
| POST `/admit` | `{}`；建立或原读唯一实例 |
| POST `/status` | expectedRevision、running；返回S实例 |
| POST `/custom` | expectedVersion；条件满足后切回CUSTOM |
| GET `/executions/{executionId}`、`/states/{stateId}` | 仅当前个人所属日常账户原事实，跨户拒绝 |
| POST `/executions/{executionId}/preview` | `{}`；生成/刷新READY原方案 |
| POST `/executions/{executionId}/confirm`、`/cancel` | expectedRevision；确认或取消原方案 |

采用由受信服务及`DailyInvestmentJob`消费原决策，不提供客户端上传configuration。`account.daily.consumer-enabled`默认true、poll-ms默认5000；无绑定时不产生业务工作。AccountPage复用固定版本选择器，支持绑定/更换/准入重试、启停、触发、原方案/反馈、预览确认及取消；版本选择只是草稿。账户/写回/详情各自请求代次阻止旧响应跨身份；自主交易及策略委托取消在页面禁用且服务端拒绝。日常资金、权益、快照和收益兼容两种管理方式，核算协议保持。

本契约及G3任务完成不表示账户派生G4、S汇聚G5、G6独立验收或H/S完整模块完成。实际验证及来源边界只见任务证据。
