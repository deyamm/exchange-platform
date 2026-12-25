# TASK-REV-004 D4真实集成与独立出口验收

## 1. 任务基本信息

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 | TASK-REV-004 / REVIEW，D4/G5 |
| 状态 | **DONE**；D4/G5明示适用出口 **PASSED**，S/H整模块仍PARTIAL |
| 来源 | [ROADMAP D4](../../ROADMAP.md)、[D4有效计划G5/§8](../../plans/TASK-KNW-006.md#integration)；[G4](../H/TASK-H-09-001.md)下一建议 |
| 授权 | 2026-12-25用户明确授权project-start、依D4有效计划执行本任务、必要代码/测试/复用判断/自检及task-closeout；不生成D5计划。未授权Git暂存/提交/推送 |
| 本次基线 | `master@5e3087135f0f337802bedfa21d5a44586c06d1cd`，起始工作区及暂存区干净；G4全部成果已提交，旧交接的未提交摘要失时 |
| 前置 | G1 [TASK-S-05-001](../S/TASK-S-05-001.md)、G2 [TASK-S-05-002](../S/TASK-S-05-002.md)、G3 [TASK-S-06-001](../S/TASK-S-06-001.md)、G4 [TASK-H-09-001](../H/TASK-H-09-001.md)实际最终代码/测试及交接 |
| 适用模块 | S-05/06/07、H-01及H-09历史功能，H-02～06实际复用范围，D3固定版本 |

## 2. 目标及范围

串行独立复核D4正式功能映射及真实D3固定版本→统一Runner/可靠事件→原决策→H历史采用/方案/真实成交/原反馈→下一事件闭环。独立检查身份/版本、时间可见性、条件优先级、权益/参考价/数量、锁序/租约/幂等/回滚和代码原读边界，按证据判定D4适用出口。

不建设B产品驱动器或账本，不启动P/日常环境/D5用户代码或D7模式；不把有限种子/供应商回放外推全历史来源覆盖。不自动恢复TASK-P-01-001或TASK-REV-001。

## 3. 复用及审查依据

正式投资需求§14.5/14.9和概要§6.5/6.8/9.5～9.8；D4计划G5/§8；strategy-version/runner/runtime/original-query及[h-historical-execution-v1](../../../contracts/h-historical-execution-v1.md)、H资金/快照契约；适用Standards和已确认条件/H公司行为决定。GitNexus只辅助定位/影响，以源码、SQL、HTTP和运行证据确认，不依赖旧通过摘要。

## 4. 有效计划与验证门槛

1. 已获本次授权，project-start重核唯一窗口、Git/未提交保护、G4最终证据/问题及索引；按task-review执行独立阶段审查。
2. 核对G1～G4正式功能覆盖和原证据，不用测试夹具替代Runner、H资金/权益/成交、事件提交或原反馈核心实现。
3. 运行必要真实隔离MySQL/HTTP/Python及生产H/S协作：固定绑定/两个attempt/日常隔离、09:14/09:15/休市、权益先行/先卖后买、实际状态/原引用对账、保持/无决策/全现金、并发/租约/取消/失效/中途SQL失败及恢复。
4. Chrome经Gateway原ID读取真实H反馈及原运行/异常，断开当前Runner/市场后原读仍成立；重验受影响D3/H/P共享回归。
5. 发现按严重度及实际影响处理，阻塞不能给通过；必要修复保留原任务等待条件，不能擅改正式设计/扩围。task-closeout更新独立结论、STATUS/ISSUES/CURRENT及必要模块/证据。

## 5. 实际审查、实现与复用判断

独立复核D4起点`b50873ab9356e05a6893edcb1bff0f492cc89ead`至本次HEAD的122文件变更，并核对当前源码、正式需求/设计、G1～G4原证据及真实运行结果。依gitnexus-review Skill分H历史、S运行、Python计算/制品三个只读审查方向；根窗口负责唯一仓库写入。发现修复后由对应只读审查方向复核，不能用开发自检代替独立复核。

| 复用选择 | 实际处理与理由 |
| --- | --- |
| 直接复用 | D3不可变实现/模板/发布/闭包，Runner/Evaluator/受控Dataset及原来源复核；S持久事件、租约、失败/原决策事务；H原账户锁、资金/持仓/权益/委托/成交及原反馈查询。未复制账本、表达式引擎、日历或成交公式 |
| 兼容扩展 | AccountOrderService新增显式已采用方案入口，普通历史新委托继续使用原签名；Runner原5/6参evaluate保留委派，新增retainResponse供运行事实留存；V16仅新增nullable重启边界，不改旧迁移、旧事件身份或已有发布 |
| 必要新增 | 六个2.0.1固定制品/模板承载算法修正，沿原登记/摘要/发布流程。共享algorithmSource/runtimeSources整束固定，因此六个新版本同时冻结；原2.0.0字节和模板未覆盖 |
| 不新增 | 无通用队列/调度平台、制品平台、B产品驱动器、P/日常适配、自定义代码隔离或清理设施；没有新CAP编号和D5计划 |

## 6. 发现及修复闭环

| 编号 / 严重度 | 原问题与实际影响 | 修复、回归及复核 |
| --- | --- | --- |
| F1 / HIGH | G4允许恰好09:15的新决策/新历史委托当日成交，违反投资需求§12.5及概要§6.8.1严格下一窗口规则 | 新采用和普通历史委托统一使用TradingDayWindow.next；此前已采用的到期方案经historicalPlanPreview/Submit验证原account/attempt、ADOPTED/PENDING_WINDOW、decisionTime、effectiveDate精确窗口及稳定eventId后使用原生效日。实际成交仍走H原事务；新增精确边界/提前借道拒绝测试，原先卖后买测试改为09:14采用→09:15成交。H独立复核通过 |
| F2 / MEDIUM | 同日停止跨过安排时点再启动，会补跑停止期间已过事件；内存/日期游标不能保存精确停用边界 | V16和实例Mapper持久化可信重启schedule_not_before，调度过滤及trigger事务内共同拒绝边界前新事件，已存在事件身份保持。真实测试10点停→15点启且重启服务，不补14点、仍执行18点；S独立复核通过 |
| F3 / MEDIUM | Python已返回DTO，但后置协议/来源复核失败时原输出未赋回runtime，导致原证据丢失 | 解码后、后置复查前retainResponse，失败沿既有run留存路径保存；12MiB上限/resultOmitted及不生成决策保持。真实Python计算后延迟回包并移除coverage，验证原VALID可读但无决策/状态推进；S独立复核通过 |
| F4 / MEDIUM | 持有期已达上限，但可选主动退出条件UNKNOWN先求值抛错，阻断确定到期退出 | 先判断max-hold-days，再求可选条件；未到期UNKNOWN仍拒绝。新增2.0.1制品/模板，Python纯测试验证确定退出；旧2.0.0原字节仍可读，当前部署明确EXECUTION_NOT_SUPPORTED，不静默升级旧引用。六个新Java模板digest与制品SHA256、checker/算法/runtimeSources已由Python审查方向逐一复核通过 |

F1～F4均在本任务内修复并复核，无新增跨任务未决发现。2.0.0发布的原证据保留；运行需显式登记、配置并发布2.0.1，不能重写旧发布以取得修复。当前部署只支持匹配的受信构建，保留既有不兼容明确拒绝契约；不承诺跨部署执行旧构建。

## 7. D4正式覆盖与真实出口场景

下表对应[D4计划§5/§8](../../plans/TASK-KNW-006.md#integration)及需求§14.5/14.9的适用范围。真实隔离样本验收不等于live来源或完整模块验收。

| 正式功能 / 计划场景 | 本轮独立核验与实际证据 |
| --- | --- |
| S-05运行配置/固定实例，H-01历史绑定 | 真实生产H/S服务固定版本/安排/task/attempt；historicalHIsolationFixedBindingConcurrentAdoptionAndDailyGuards验证两个历史attempt与日常共存、同户并发/异上下文/换策略和主动交易守卫。P/日常合成适配只证明协议隔离，不称真实产品集成 |
| S-05统一计算、手动/定时/历史及条件检查 | runnerUsesFixedExecutableVersionsCompleteUniverseAndActualSqlInputs、runnerCompleteCompositeAndLegacyAdmissionUseActualFixedPublications验证两模式/综合同Runner、固定引用及完整候选；warmup/index/financialAnnDate用例和Python测试验证实际SQL/Evaluator、缺覆盖/预热/未来记录拒绝。发布覆盖元数据为显式fixture |
| S-05可靠生命周期/状态提交 | runtimeAtomicOriginalDecision、LateResultFences、ExpiredLease、SqlFailure、PendingWorkSurvivesRestart、LeaseExpiringDuringEnvironmentLockWait、Scheduler、SameDayRestart、FixedCadence等真实MySQL/HTTP用例验证唯一事件、租约/取消/世代、失败重试、重启及原子提交；失败、无决策和全现金不混同 |
| S-06原决策/配置/依据/反馈 | 原publication/plan/result/decision和H原Scope/稳定引用对账；originalQueries及分页/概况测试验证原读不执行、不用最新定义补证。H真实采用/订单/成交/实际状态反馈与下一事件状态一致 |
| S-07概况/记录/回看/异常/保留基础 | 真实Gateway/Chrome原ID刷新、分页筛选、成功/失败/迟到记录及管理控制；新增historicalHBrowserReadsOriginalFeedbackWithRunnerAndMarketOffline在真实H成交后停Python、清当前指标/价格/制品，仍原读六类H引用及成功/失败run，原JSON和run/order数量不变 |
| H-09历史采用/方案/自动确认/追踪四项功能 | historicalHRealBindingSizingTradesFeedbackAndNextActualState、CorporateActionsPrecedeSizingAndActualState、DecisionKindsAndExplicitCash等核对真实资金/权益/参考价/数量及先卖后买；09:14/精确09:15/休市、缺价/不足/过期、SQL回滚重试、并发采用/状态修订/时钟迟到均验证，下一事件消费实际持仓而非上次目标 |
| D3与H/P共享回归 | 最终统一Java命令覆盖全部现有research测试类；Python账户纯计算/市场/现金流及Evaluator回归、原页面Node测试和前端构建。未改变A/M定义归属、普通H交易和P接口契约 |

## 8. 验证环境、命令及原始失败

日期2026-12-25，Asia/Shanghai；本次HEAD加工作区成果。Java17/Maven离线缓存，Python3.11解释器`/home/deyam/anaconda3/envs/py311/bin/python`。集成使用既有harness临时MySQL/Redis、Spring M/A/research、真实FastAPI及Gateway/Chrome/Vite。未连接默认业务库或live供应商；市场/权益供应商和覆盖元数据为显式fixture，生产Dataset reader/Runner/H核算/SQL事务没有替换为桩。

| 验证 | 命令、cwd、数量与结论 |
| --- | --- |
| 最终Java完整相关回归 | backend：`mvn -o -B -ntp -pl invest-research/invest-research-server -am '-Dtest=StrategyTemplateIntegrationTest,StrategyRunnerProtocolTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyIdentityServiceTest,StrategyImplementationIntegrationTest,PortfolioWeightRulesTest,TradingDayWindowTest,StrategyRuntimeQueryServiceTest,PortfolioApiIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false test`；185项，failure0/error0/skip0，exit0，BUILD SUCCESS；`/tmp/rev004-java-all-final.log`。其中StrategyTemplateIntegrationTest 48项、PortfolioApiIntegrationTest 62项 |
| 修复定向真实集成 | 同Maven参数，`-Dtest=StrategyTemplateIntegrationTest#historicalH*+runtimeSameDayRestart*+runtimeLateResultFences*`：13项，failure0/error0/skip0、exit0；`/tmp/rev004-new-integration-second.log`，隔离证据`/tmp/s02-integration-9103285084608724555`；包含真实H离线原读浏览器 |
| Java规则/D3回归 | 同Maven参数，`-Dtest=StrategyRunnerProtocolTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyIdentityServiceTest,StrategyImplementationIntegrationTest,PortfolioWeightRulesTest,TradingDayWindowTest,StrategyRuntimeQueryServiceTest`：75项，failure0/error0/skip0、exit0；`/tmp/rev004-java-rules-final.log`。最终统一命令再次覆盖最终代码 |
| 最终Python | data-server：`/home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_account_calculation tests.test_account_market tests.test_account_cash_flow tests.test_strategy_runner tests.test_strategy_implementation tests.test_expression_evaluator -v`：73项全通过，failure0/error0/skip0、exit0；`/tmp/rev004-python-final.log` |
| Node原页面回归 | 仓库根：`node --test frontend/tests/strategy-runtime.test.cjs`：1文件通过，failure0/skip0、exit0；`/tmp/rev004-frontend-unit.log`。真实浏览器另由Java harness启动，不将该文件1 pass虚增成业务场景数 |
| 前端构建 | frontend：`npm run build -- --outDir /tmp/rev004-frontend-dist`，exit0；`/tmp/rev004-frontend-build.log`。既有deep选择器/chunk告警，未改变生产前端行为 |

最终集成原证据：S模板/运行/H历史`/tmp/s02-integration-9595264336013987844`，D3实现`/tmp/s04-integration-3024348311532972502`；目录内保留隔离服务日志及真实浏览器输出。完整Java末尾有隔离服务拆除期间的调度/JDBC关闭诊断；JUnit最终185项无failure/error/skip，进程核验无测试服务残留，不将关闭日志计为额外业务测试。

保留失败事实：初次Java规则68项中1项因沙箱Socket禁止启动错误（`/tmp/rev004-java-rules.log`）；获批重跑75项通过（启动成功后执行完整8项制品测试，而非仅统计BeforeAll错误1项）。新增2.0.1模板曾复制旧digest，定向13项因登记40001失败（`/tmp/rev004-new-integration.log`、隔离证据`/tmp/s02-integration-15979580013536811701`）；修正实际SHA256并独立复核后13项全部通过。完整模板套件首次沙箱启动Socket失败1项（`/tmp/rev004-java-template-final.log`、`/tmp/s02-integration-11369596632504198084`）；按权限规则获批执行最终统一命令。上述失败不隐去，也不当作业务断言已执行。初次digest更新脚本使用旧主机Python不支持的removeprefix失败，随后以指定py311更新成功；未修改旧制品字节。

<a id="gitnexus"></a>
## 9. GitNexus及影响限制

启动MCP可用，旧索引d901ed5；Docker单writer刷新到实际HEAD，启动日志`/tmp/rev004-index-start.log`，58,483节点/319,135边/1,257流程。D4区间detect_changes：122文件/126符号/1,257流程、CRITICAL；不是最终业务风险结论。

已查HistoricalInvestmentServiceImpl context及必要影响：AccountOrderService/StrategyRuntimeService/StrategyRunnerService为LOW/1实现但遗漏DI调用；QueryService为CRITICAL且误连M/A；exit_targets为CRITICAL/196直接依赖且包含嵌入制品源码误连。H explain为0、类级PDG controls为0，不证明没有风险。以接口/注入/HTTP/SQL、制品原字节及真实回归补核；原索引提示2,540跨语言字段缺推断及入口/分支预算截断，ISSUE-018保留。

最终增量`gitnexus-docker analyze --index-only --pdg`退出1（`/tmp/rev004-index-final.log`），status记录incremental-in-progress；未采信这份不完整图。随后唯一writer执行`gitnexus-docker analyze --index-only --pdg --force`退出0（`/tmp/rev004-index-rebuild.log`），60,108节点/135,693边/728簇/1,257流程。重建status索引提交同HEAD、runner=current、incompleteReasons为空；收尾5个Markdown变更导致contentDrift=drifted，源码已纳入，不因此再建图（`/tmp/rev004-index-rebuilt-status.json`）。

重建后的`gitnexus-docker detect_changes --scope all`退出0（`/tmp/rev004-detect-final.json`，CLI文本输出）：当时27个已跟踪文件/91符号/24流程、CRITICAL，定位到PreviewOrder/SubmitOrder/Control等真实影响入口；不是业务低风险保证。未跟踪V16/六个制品以实际Git清单及源码补核。新图仍有2,543跨语言字段缺推断、1,806入口未入选、39条walk预算截断、6条深度截断和1,739个callee分支省略；ISSUE-018不关闭。之后只更新收尾Markdown。

<a id="verification"></a>
## 10. 独立出口判定

**D4/G5明示适用出口：PASSED。** 四项发现均修复并经独立只读方向复核，无剩余出口阻塞。

| 完成层级 | 实际结论及边界 |
| --- | --- |
| 实际代码 | F1～F4修复、V16、新2.0.1制品/模板和必要回归已实现；原账本/旧制品/原发布保留 |
| 单元/模块及独立复核 | Java规则75项、Python73项、Node原页面1文件和前端构建通过；三个只读方向复核通过 |
| 真实依赖集成 | 最终统一Java185项全通过，其中StrategyTemplateIntegrationTest 48项、PortfolioApiIntegrationTest 62项；另有13项修复定向通过。真实MySQL/HTTP/Python及Gateway/Chrome H原反馈离线原读通过，不重复加总成独立场景数 |
| 适用业务验收 | 第7节映射及D4计划§8全部明示场景有实际证据，D3固定版本→S→H真实历史协作出口PASSED；任务DONE |

本结论不升级S-02～07或H-01～09整模块，不覆盖live/全历史来源、D5自定义隔离/清理、D6完整B多日绩效、D7 P/日常/IAM。

自检已核对兼容签名/原委托事务/时钟窗口/版本原字节/12MiB原证据边界及正式设计一致性。`git diff --check`通过；本次修改Markdown的321个本地链接/锚点全部可解析。最终Git为29个已跟踪变更文件、7个未跟踪成果（V16及六个2.0.1制品），无成果被忽略、暂存区空，HEAD未变；AGENTS/Skills/正式基线/ROADMAP均未修改。`.gitnexus`、target、缓存及构建输出仍为派生成果，不纳入交付。测试harness、浏览器、Gateway及夹具MySQL/Redis/Python进程匹配核验无残留。

<a id="handoff"></a>
## 11. 交接

最终验证及收尾完成，当前无活动开发任务，等待下一任务明确授权。TASK-P-01-001继续PAUSED，TASK-REV-001未启动；不生成D5计划或自动启动下一任务。Git保持本次基线，所有成果未暂存/未提交；保护代码、V16、新2.0.1制品/模板、测试及知识/契约，不reset/stash/clean。下一窗口先核Git/未提交保护、CURRENT及授权；既有harness已收回本窗口服务/浏览器进程，未保留业务服务指针。
