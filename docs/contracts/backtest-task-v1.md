# B-01 固定任务配置局部契约 v1

适用D6/G1 [TASK-B-01-001](../development/tasks/B/TASK-B-01-001.md)。B拥有任务计划及创建请求身份；S拥有原版本与闭包；后续G2/G3拥有尝试编排并经H维护账务。本组不创建账户、实例、事件、执行尝试或回测结果。仅个人受限部署，不构成安全多用户开放证明。

## 接口与输入

根路径 `/api/v1/research/backtest-tasks`，沿用research网关、ApiResponse及requestId；应用40001非法配置、40401不存在、40901幂等/引用冲突、50301必要依赖不可用。配置本身无PUT/DELETE；启动/进度/取消/失败从头重试见兼容新增的[B执行契约](backtest-execution-v1.md)，不提供暂停续跑。

| 方法 / 路径 | 行为 |
| --- | --- |
| POST 根 | 同创建身份及相同内容返回原任务，异内容40901；新任务先校验配置及必要依赖，通过后一次保存固定计划和全部摘要引用，失败返回具体原因且不写入任务或引用 |
| POST `/validate` | 同输入静态预览；不保存B任务/引用、不执行策略 |
| GET 根 | pageNo≥1、pageSize 1～100，默认1/20；按createdAt、id倒序；仅id/status/request/createdAt摘要，不批量加载闭包/日历 |
| GET `/{id}` | 只读原配置、原固定闭包/日历/规则及创建时观测；无远程调用 |
| POST `/{id}/check` | 显式当前观测及matchesOriginalPlan；不写回原计划/原观测 |

POST配置严格接收 `requestKey,strategyId,version,startDate,endDate,initialCapital`，仅可增加 `benchmarkCode`。字段全部文本、非空；可选基准不配置时省略，不接收null/空串。requestKey为8～64位ASCII字母/数字/短横线；是B业务幂等身份，与交换requestId不同。strategyId为明确S身份，version为固定三段版本；不接受latest、owner、账户ID、初始持仓、类型/方案、模板、客户端快照或策略参数覆盖。

initialCapital为正人民币元文本，最多16位整数和2位小数，沿用H `DECIMAL(18,2)`边界，不转浮点、不归一化原填写。日期为严格ISO日期，起始≤结束，结束早于北京时间当前日期；请求区间最多24900自然日，最终含前后交易边界的冻结日历仍受既有Runner 25000条限制。此限制是现有读取能力边界，不是绩效或市场数据覆盖承诺。

## 不可变计划及诊断

V19 `research_backtest_task`保存唯一request_key、原请求、root versionId、初始CONFIGURED状态、plan_json、observation_json及Asia/Shanghai实际createdAt；G3仅更新最新尝试状态摘要，没有业务更新原配置入口。CONFIGURED仅表示已保存配置，不表示可运行或历史执行成功。

plan schemaVersion=1保存root及全部传递版本原snapshot（含构建模式、模板/实现摘要、原填写、生效值、指标/来源、能力、事件周期）、输入声明/指标/已声明择时回看需求、请求日期及精确资金/可选基准、已发布交易日历行和摘要、统一日级规则。无原代码副本或可信执行事件。S新发布/草稿/停用不覆盖原任务；GET不调用Runner、日历、行情或自定义参数钩子。

静态检查复用S `inspectConfiguration`，共享原Runner固定字节/旧构建/环境/股票能力准入，不使用D3 `runnable=false`作为拒绝或通过依据。自定义声明只允许现有SDK实际支持的market-assets/CURRENT输入；未知受限依赖明确拒绝，不通过伪造H状态调用一次策略来校验。版本/闭包/字节不可用拒绝新增引用，原任务仍可读。

日历经既有 `PublishedTradingCalendar/TradingDayWindow/StrategyRunnerCompiler` 和A已发布生产查询取得，验证全部分页、日期连续、开市状态及pretrade链，冻结开始前一交易日至结束后首个交易日。起止原日期不改写；实际推进集合是原闭区间内的交易日，空集合拒绝；非交易日端点在规则中显式为 `INCLUSIVE_TRADING_DAYS_WITHIN_REQUEST`。该日历不替代指标表达式或自定义预热、逐日数据完整性，G3按原声明逐事件核验预热及有效数据时点，详见B执行契约。

规则 `backtest-daily-v1` 固定Asia/Shanghai、09:15、前收盘/除权除息参考价、初始空持仓、零佣金/税/滑点及有效全额成交假设；策略参数和周期只从原版本来。当前H部署`account.trade.fee`须为零，非零时新增配置/校验明确拒绝；已有任务的GET及同请求身份创建重放仍读原事实，显式check报告不兼容，不修改原计划。启动及重试在任何H/S初始化写入前复核部署费用与原`rules.commission`相等，见[账户初始化契约](backtest-account-v1.md)。可选基准经已发布完整指数身份及所选历史期间解析；无基准不查指数身份/行情。生产收益口径未证实则UNVERIFIED，不默认价格/全收益口径。

observation分开表示configurationValid、dependenciesAvailable、historicalExecutionReady（静态观测恒false；运行结果另见attempt）、实际checkedAt、来源覆盖声明、warmupCoverage/historicalContentCoverage及diagnostics。来源端点日期声明存在仅为DECLARED_ONLY；真实事件水位留G3复核，不能将日初水位当收盘可用证明。声明缺失/不足为UNAVAILABLE、dependenciesAvailable=false并保留具体原因；新增任务在保存前返回50301及具体原因，不保存任务或引用，修复后可用同一requestKey重试。已有任务的同键重放和GET仍只读保存记录，不因当前依赖故障拒绝。绝不据此宣称整段历史已验。check返回当次观测，不把依赖故障抹去原依据，也不写失败回测尝试。

2026-12-31交互调整：任务列表通过“创建回测”打开弹窗，“保存任务”直接调用POST根路径完成校验和保存，不再显示独立的“检查配置”按钮；`/validate`保留兼容预览能力。保存成功回到列表第一页并打开任务详情，列表显示中文状态；详情以taskId/attemptId保留执行记录定位。策略及发布版本候选每页20条，使用标准分页，不改变已选版本。结果详情、标签编辑及比较各有独立入口。

## B持久引用与S清理

V19 `research_backtest_artifact_reference(task_id,version_id,digest)`主键保证同任务/闭包版本/摘要不重复，digest索引供S清理查询。可在以后启动或重试的任务长期保护；不依赖S当前启停、运行实例或短期operation pin，也不因FAILED/STOPPED自动释放。G5仅兼容排除任务SUCCEEDED且已有完整原成功分析、无活动尝试的不可重跑身份，引用行仍保留；全部条件见[原结果清理边界](backtest-result-v1.md#比较口径及清理边界)。无归档/删除产品功能。

创建先在事务外完成远程静态检查及日历/基准/来源观测，再以READ_COMMITTED短事务取得既有artifact gate，复查幂等、完整固定版本及原制品保留，原子保存任务和所有引用。gate内只有本地元数据/摘要/行锁，没有HTTP或自定义执行。SQL失败任务和引用一起回滚；清理确认同gate复算B引用，新增B引用使旧preview失效，至多创建或清理一方成功。

S清理impact兼容增加 `backtestTasks:[{id,versionId,status}]`，非空时blockers增加BACKTESTTASKS；按共享摘要保护直接及传递版本，保留原10001条溢出拒绝规则。前端展示回测引用数量和业务阻止原因。原清理确认、墓碑、pin及H NOWAIT机制保持原契约。
