# B 历史执行与原证据 v1

适用[D6/G3](../development/tasks/B/TASK-B-02-001.md)，消费[B固定计划](backtest-task-v1.md)、[历史账户](backtest-account-v1.md)、[S运行](strategy-runtime-v1.md)。B拥有运行控制和执行回执；S拥有实例/事件/worker尝试/决策，H拥有全部账户、采用、方案、委托/成交、日终及原收益。B不增加资产账或第二策略引擎。G4正式绩效由[B分析契约](backtest-analysis-v1.md)兼容消费原事实，G5原结果/标签/比较由[结果契约](backtest-result-v1.md)兼容消费。

## HTTP 与身份

根路径 `/api/v1/research/backtest-tasks/{taskId}/attempts`；沿research Gateway、ApiResponse、requestId及个人owner隔离。taskId须属于当前owner，attemptId须精确属于该task；不接受客户端owner、账户、实例、时钟或参数覆盖。

| 方法 / 路径 | 行为 |
| --- | --- |
| POST 根 | 接受异步启动；严格文本字段 `requestKey`，失败/取消后从头重试另带 `previousAttemptId` |
| GET 根 | pageNo 1～1000000、pageSize 1～100，默认1/20；attemptNo倒序 |
| GET `/{id}` | 原进度/诊断及H/S引用，不取行情或启动计算 |
| GET `/{id}/events` | sequenceNo正序有界分页，原边界回执及证据引用 |
| POST `/{id}/cancel` | 持久取消请求；终态重复调用返回原状态 |

requestKey为8～64位ASCII字母/数字/短横线，同task/同key/同前序返回同一个原attempt；异前序40901。第一次启动不带前序；以后仅最后FAILED/CANCELLED允许显式新key和该前序ID重试。SUCCEEDED不重跑，旧任务计划始终不变；新尝试创建新H账户、S实例及父子状态。B attempt与S worker attempt不是同一身份。非法输入40001，不存在/异任务40401，控制冲突40901，依赖错误保留在运行诊断，不伪装HTTP接收失败或成功执行。

任务页面URL以`taskId/attemptId`固定原身份；显式旧attempt通过该task所属GET读取，不要求出现在当前分页，也不静默替换成最新尝试。切换/新建任务清除旧attempt；URL清除attempt后重新选择最新尝试，旧异步请求不得恢复原选择。选择尝试更新URL，刷新仍读取同一原身份。

## 状态与并发

`QUEUED → RUNNING → TERMINATING → SUCCEEDED/FAILED`；QUEUED/RUNNING可持久化CANCEL_REQUESTED，安全边界后经TERMINATING成为CANCELLED。运行出错/中断进入FAILED；取消优先于同时出现的执行异常。task.status仅为最新attempt摘要，原plan/request/创建观测不变。

短READ_COMMITTED事务按task→attempt锁序操作，唯一(task,requestKey)、(task,attemptNo)及nullable active_task_key兜底。H/S远程工作不持B锁或全局制品gate。每进程一个执行线程、无无限内存任务队列；SQL持久待处理记录为权威。默认轮询3秒，独立维护心跳，数据库上海时间60秒租约；过期租约不可续活。重启只终结过期工作，不从cursor续跑；QUEUED尚未执行的工作可首次领取。

取消先存flag，再尽力取消当前S事件并阻止迟到提交；已成功S事件不可取消时仍保留B取消。远程操作期间的取消等待该操作安全返回，原已确认H成交与日终不撤销。下一操作前复核B状态/token/租约；S/H还按既有实例世代/active/实际状态复核。终结先停S再失效H/取消未到期方案，失败留TERMINATING和活动预留，由维护只重试终结；不能提前放行新attempt。S原operation pin继续服从实际远程退出确认，不因B终态强行释放。

初始化的本地H账户创建及关系预留分别在B活状态/租约保护的短事务中完成；关系预留不含行情/Runner。之后沿既有H两阶段准入；取消或中断关闭已预留关系，迟到S准入不能复活。部分初始化可能留下只读空账户或失效绑定，按原task/attempt保留；终结不重新初始化缺失依赖。

## 历史时钟与必要输入

初始化取原首个交易日09:14，逐个原交易日先09:15应用权益/到期方案，再15:00推进H、执行EXIT_RISK和DECISION、采用原S决策、形成原日终；结束核对已完成交易日数并调用H原INITIAL收益。收盘新方案仅进入下个实际交易日09:15，终日以外不执行，终结将其标CANCELLED，原PENDING_WINDOW回执仍保留。HOLD/NO_DECISION不作清仓。

运行前核对冻结日历与同区间发布内容；不同即失败，不替换原计划。指标/原数据由统一S Compiler/Runner/受控A读取负责，遵守原声明、周期、历史成员、披露时间、覆盖水位及预算。B采用前额外以原metricPlans、固定策略范围和原结果evidence逐必要候选/字段/全部displayPoints核验VALID、非null、inputComplete及长度；显式内置股票范围外的缺行不作为必要输入，自定义/未限定选股范围仍保守核验全批次；缺失不能静默缩候选或以NO_DECISION完成成功回测。错误含历史时点、标的、来源、字段/指标、预热长度和环节；S/H原错误保留完整依据。自定义输入仍仅支持既有SDK声明，未知能力拒绝，不静默换内置实现。

日线表达式沿A既有上海17:30可用边界：15:00事件的多日预热只读此前已可用的交易日，不能把当日收盘值提前计入预热。H15:00日终估值和下一09:15参考价仍沿所属H契约。预热只读取，未进入原正式区间的日期不创建快照、收益点或交易。

## 原证据及边界

V20 `research_backtest_attempt`持久控制、计数、逻辑时点/环节、诊断及原account/instance/event/return引用；workerToken/lease不对外展示。`research_backtest_event`按attempt/sequence保存ACCEPTED、STARTED、COMPLETED、终态回执。远程失败可只有STARTED，H/S原身份仍可追溯；不补造成功回执或重算遗失的原结果。

原S run保存原plan/输入实际投资状态/原输出/异常；B回执保存event/run/decision、H采用/方案、日终和原收益引用。H原事实通过所属原读或S反馈核对，B不复制账本。失败/取消中间事实只供诊断，H原收益也不是B正式绩效。GET均SQL原读，离线不调用市场/Runner。B原计划长期制品引用继续保护待执行与可重试身份，没有归档/删除入口；G5只将已有正式原分析的不可重跑成功身份退出B清理阻止项，引用行保留，详见[结果契约](backtest-result-v1.md)。

所选隔离来源、样本与资源证据见任务；不是live、全市场/最大区间、生产IAM或完整D6验收。数量/JSON上限沿S/H/B既有契约，超限失败，不能裁剪为成功。
