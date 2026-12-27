# B-03 历史账户受信适配 v1

适用[D6/G2任务](../development/tasks/B/TASK-B-03-001.md)，消费[B原计划](backtest-task-v1.md)及[H历史执行](h-historical-execution-v1.md)。这是进程内受信账户服务，本服务没有Controller或前端入口。[G3执行契约](backtest-execution-v1.md)负责持久尝试控制/历史事件调度，[G4分析契约](backtest-analysis-v1.md)负责消费完整成功结果的原H事实形成正式绩效。

## 生命周期及固定关系

`BacktestAccountService.initialize(taskId,attemptId)`仅接收原B任务及显式尝试身份；不接初始持仓、参数、版本覆盖、金额或基准覆盖。使用原计划首个交易日09:14（上海+08:00）初始化空持仓、原精确资金、H份额1.0原点及原计划指数身份。原版本事件安排统一为15:00:00，周期仍来自原发布版本；收盘决策进入严格下一09:15窗口。安排不是策略参数，也不提供用户覆盖入口。

每次初始化先核对当前H部署`account.trade.fee`与原计划`rules.commission`数值相等；不相等报40901，在H账户、关系预留或S实例写入前拒绝。服务重启及失败后的新尝试同样复核，不得以部署变化覆盖固定零费用计划；原读及终结仍沿原事实，不依赖该写入准入。G6修复与重启/重试证据见[TASK-REV-011](../development/tasks/integration/TASK-REV-011.md#verification)。

优先复用H已有唯一(owner,HISTORICAL,task,attempt)账户及V15绑定的唯一(task,attempt)/instance关系，不新增第二份关系/账本表或G3尝试状态机。账户创建请求及编码由task/attempt的稳定摘要生成；H原INITIAL与请求同事务。H绑定保留→S准入仍沿既有两阶段，失败保留同身份可重试的初始化事实，不宣称跨阶段原子或静默创建另一个账户。G3 durable attempt的本地账户创建及H reserve分别与活尝试/租约复核共用短事务；reserve只处理固定元数据和预留，不取行情/Runner，之后仍在锁外S准入。过期或已取消初始化不能创建/复活关系。已成功初始化核对原资金、基准、版本和安排后返回原关系，冲突受信占用拒绝；已失效尝试拒绝重新初始化。新尝试必须使用新attempt身份和全新H/S状态，B原计划及持久制品保护继续保留。

`original`只读原B计划/H账户/绑定；失效后仍可查，不取行情、重新绑定或恢复实例。H原快照/收益按账户及task/attempt读取，不能跨户只凭结果ID读取。

## 投资及日终

`advance/adopt`传递原task/attempt、账户及显式上海业务时点给`HistoricalInvestmentService`；采用/权益/委托/成交/反馈及S→H锁序均沿原H服务。`terminate`沿原S停止→H失效，保留原事实和B长期制品引用；失败须沿同身份重试，不将未完成终结当成功。部分初始化无账户/无绑定时终结只关闭已存在事实，不为清理调用初始化。没有历史主动出入金、普通自主交易或换策略能力。

`close`要求精确15:00，先调用H advance，再调用H-06 formHistorical。两步是可重试阶段：快照失败不伪称已保存日终，也不撤销已确认的H成交；重试仍沿同一逻辑点和CLOSE日期身份。H快照主/明细/请求/指针为同一本地事务，SQL/行情失败不留下半份快照。H形成须匹配active绑定、精确逻辑时钟、H账务修订、task/attempt和+08:00；非现金持仓要求当日证券同步已完成，无到期PENDING委托且资金/预留核对一致。

H历史路径不使用机器updatedAt判断历史日期，不替换全局Clock。估值可见上限始终为目标日15:00；formedAt仍为实际持久化时间，basis保存逻辑businessTime/securitiesDate。同日同账务返回原版本，异账务/失效拒绝；终结后拒绝新形成。日常入口及更正守卫保持，未新增历史账务重放/更正接口。

## 原收益与规模

H-07 calculateHistorical消费H原快照/资金原流水，AccountReturnPlan在原schemaVersion=1上兼容增加可空origin；旧日常计划origin=null，仍为366自然日日终到日终收益。origin保存唯一原INITIAL的eventId/version/capital/shares/segment/businessTime，起点必须为原INITIAL所在交易日，原资金与份额须相等且正值，禁止后续外部入出金。Python复核原事件身份与数值/时间，不构造伪日终快照。

历史首个日收益=首日日终NAV/1−1；历史区间收益=终点NAV/1−1，区间投资盈亏=终点原资产−初始资金−期间净外部流。缺快照/失效/账务不一致/非正分母仍诊断并断段，不能因有origin跨断点连算。每日后续收益、盈亏构成及Decimal/HALF_EVEN沿h-returns-v1；此输出不是B-04完整成功任务的正式绩效。

历史上限沿B原区间24900自然日差/最多25000日期，日历每370日分段经同一A发布查询完整分页，跨段核对pretrade链，缺日不推测。H持有交易日数从原成交取得日读取同一分段日历，不能因持有超过370日静默清零。单日2000持仓、20000资金事件仍保留；收益估值明细累计最多100000条，原输入及原结果各最多8MiB，超限明确拒绝并保留原账，不截断或分块生成不同口径的成功结果。支持所选长区间不代表所有来源/最大规模均已验收。

基准身份从原B计划继承，不按机器当前日期重查/替换原指数。可选行情及口径沿[H收益契约](h-account-returns.md)，无基准零调用；缺绑定/价格、未知收益口径明确不可用，账户收益独立。基准比较仍标明共同日期日终同起点，不能把共同日期子区间误称INITIAL以来正式基准绩效。
