# TASK-REV-012 D7组合、日常策略账户与反馈协作独立审查及阶段验收

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-012 / REVIEW / DONE；D7/G6明示范围PASSED |
| 阶段 / 范围 | D7/G6；ROADMAP D7明示功能组、两条生产闭环、账户只读派生与三环境原反馈及表现引用 |
| 建档依据 | 2026-12-27用户授权TASK-S-06-002收尾时给出下一建议并生成对应TASK，不自动启动 |
| 有效计划 | [ROADMAP D7](../../ROADMAP.md#阶段7组合日常策略账户与执行反馈协作)、[D7计划G6/§7](../../plans/TASK-KNW-009.md#integration) |
| 前置任务 | [G1固定身份](../P/TASK-P-01-002.md)、[G2理论环境](../P/TASK-P-03-002.md)、[G3日常账户](../H/TASK-H-09-002.md)、[G4只读派生](../P/TASK-P-01-003.md)、[G5汇聚](../S/TASK-S-06-002.md#handoff)；各自实际结果须启动时重核 |
| 授权 / 独立性 | 2026-12-28用户授权依AGENTS执行project-start、D7现有计划内task-development、实际代码/必要测试/复用判断/自检及task-closeout；按本任务REVIEW性质同时执行task-review。允许范围内必要修复及隔离服务验证，不授权stage/commit/push或生产启用，不生成D8计划。独立窗口核验G1～G5，不沿用其自评作为本次结论 |
| 关联问题 | ISSUE-030/R1、ISSUE-031/R2已修复并独立复核关闭；ISSUE-002/005来源与口径、ISSUE-004自定义隔离、ISSUE-011个人归属、ISSUE-018图限制保留 |

## 2. 审查基线与目标

实际启动为`master@1768e7eeafe41002a496c57953dbd9d7f13b3953`，暂存及工作区干净，G1～G5已提交；[G5交接](../S/TASK-S-06-002.md#handoff)中的旧未提交说明已由Git核销。本任务只保留自身未提交成果，不reset/stash/clean或提交前序内容。

依正式投资[需求V1.0](../../../baseline/planned/投资研究与管理需求规格说明书_V1.0.md)§10.1/10.2.2/10.4及§14.1/14.2/14.5/14.8/14.9/14.12适用D7范围、[概要V1.0](../../../baseline/planned/投资研究与管理概要设计说明_V1.0.md)§6.3～6.5/6.8、§7/9/10/11/13和D7计划§7矩阵，逐项映射实际实现及真实证据。P/H/S整模块全部正式功能与D8不从D7局部结果推定完成。

## 3. 必须独立核对与真实复验

| 主题 | 预期与原事实核对 |
| --- | --- |
| 固定身份与归属 | G1起固定发布及传递制品引用保护；P持理论配置/净值，H持方案/委托/成交/现金/数量/成本，S持计算与原决策，B持历史task/attempt。无第二Runner、资产账或通用交易平台 |
| P独立持续闭环 | 页面固定版本主档→实例/事件→统一Runner→P采用/配置→09:15有效窗口→真实估值/原快照→S反馈及下一事件实际漂移；无需H/B。含初次、持续、迟到顺延、休市、同窗替换、暂停/恢复/归档、HOLD/UNKNOWN/FAILED与合法全现金 |
| H日常人工/自动闭环 | 绑定→Runner→H独立采用→权益先于方案→参考价/账户版本/日期复核→先卖后买/实际成交→现金、数量、移动成本、冻结、日终及份额收益→反馈及下一实际状态。保持自定义账户自主操作与策略方式互斥 |
| 带仓更换与竞态 | 同版本/其他版本更换先验证，旧实例/事件/方案/未成交委托失效并释放占用；不撤既成交易/持仓/快照。失败无半绑定，同户并发只一个有效实例，历史禁换策略 |
| 统一账户组合 | 每个日常H恰一稳定只读身份，CUSTOM/STRATEGY、类型/来源/状态筛选和有界分页；未建P主档仍可读。HTTP和服务写通道拒绝，原日期/修订/缺值不伪造配置或净值 |
| 同版本三环境隔离 | 生产P/DAILY_ACCOUNT/B历史适配与同固定版本，覆盖两种模式、内置/UPLOAD/DEVELOPMENT及综合固定子版本；原对象/attempt/子状态不串写，历史时钟不受当前机器时间影响，不混入日常列表 |
| 原件与表现口径 | S五项Scope、P配置/快照、日常H收益、B精确task/attempt/analysis；计算、采用、生效和成交分列，失败/取消/无分析/STALE/零/未知明确；原决策时点与当前保存投影分开，无归因或异口径排名 |
| 离线、清理与页面 | 真清理可清理字节并停Runner/市场后，Chrome→Vite→Gateway按原ID刷新P/H/S/B既有原表现；GET不新增事实，源故障不遮蔽S原证据。完整应用菜单可达性与fixture壳边界分别说明；跨对象/attempt/详情/分页迟到响应不覆写 |
| 失败与共享回归 | SQL注入失败/取消/超时/租约/重复/旧worker、清理与创建/恢复/换绑定互斥；选定D1自定义股票/指数、D2日常、D4/D5原读/清理及D6 B原闭环和共享计算回归 |
| 来源和能力复用 | CAP-01～09/17/19/23/24按实际使用核验；行情/权益/日历/coverage的fixture、观测回放和新live分别记录，不以小样本提升全来源。缺必需源明确拒绝，缺可选环境不阻止核心原S查询 |

详细门槛直接沿[D7计划§7](../../plans/TASK-KNW-009.md#integration)及其后矩阵，不另造一套功能范围。工程规范以Standards为准；接口以P主档/配置/估值、S版本/Runner/runtime/原查询、H资金/日终/收益/日常与历史执行及B原结果契约为准。

## 4. 执行与完成门槛

1. 获新授权后核唯一窗口、Git/索引、前置任务和已知问题；复用有效计划，用源码补核图不能表达的Spring、路由、SQL及跨语言关系。
2. 独立审查正式需求覆盖、模块独立性、复用、契约、状态/事务、时点/精度、安全边界及知识一致性；保留可核查位置、严重程度与实际影响，不凭前序自检推定通过。
3. 沿已有JUnit/Node/unittest与临时隔离MySQL/Redis、真实Java/Python/M/A查询切片和Gateway/Chrome复验上述必需场景；禁止核心替代。记录基线/cwd/命令/环境/来源/数量/退出码、逐场景SQL原事实及未验证项。
4. 有阻塞发现则串行交回所属实现/FIX，不擅自改业务范围或大规模重构；没有必要真实验证不能通过。审查结论仅PASSED、CONDITIONAL（明确非阻塞接受项及跟进）或FAILED。
5. 按实际结论task-closeout维护证据、必要知识、STATUS/ISSUES/CURRENT；分别判断任务、D7阶段和模块，不自动启动D8或恢复旧P任务。允许审查任务DONE且结论FAILED，原实现与阶段不能因此通过。

## 5. 独立审查、复用判断与实际修复

审查范围为明确两点比较`3c03cc6fa4f582fa15dd990f4878abe125fc0bc2..1768e7eeafe41002a496c57953dbd9d7f13b3953`（D7 G1～G5，141个Git路径），加本任务工作区。不是以当前master对自身空diff判定安全。project-start及task-development沿既有有效计划，独立审查按task-review/gitnexus-review；只读P、H、S/前端专家lens分别核验所属实现，主窗口复核发现并独占写入，未启动其他业务任务。

| 编号 / 严重度 | 独立证据、影响及处理 |
| --- | --- |
| R1 / HIGH，原基线阻塞 | `PortfolioStrategyStateReader.prepare`原182行将P原快照各自HALF_EVEN舍入的currentWeight直接相加，严格拒绝大于1。生产calculate_day独立探针：五成员各20%，当日价1/1/1/1/2，NAV=1.2、现金0，而权重合计1.000000000000000001，下一Runner无法准备合法状态。复用H现有投影方法：从原endValue/netValue以18位DOWN计算Runner比例，现金为精确余数；保留原估值/权重证据，并严格复核原成分价值+现金=原NAV，非法值仍拒绝。没有改变Python估值口径或原快照。新增五成员真实估值→保存→次日收盘/开盘投影→统一HTTP Runner回归；其中五成员配置为显式隔离输入，不以此冒称五股策略配置生成也已测试 |
| R2 / MEDIUM，原基线路由失败 | `AccountStrategyRuntime.openOriginals`原322行跳`/strategy/runtime`，生产路由为`/strategy-runtime`。Vue Router实测前者matched为空、后者可达；原测试router.push空stub漏测。修复路径，新增加载生产dynamicRoutes的路由解析与instanceId断言，并在完整main/App/router/layout/菜单的Chrome流程实际点击H→S入口 |

H只读lens另核绑定先预检、同户唯一、S→H锁序、权益后数量计算、确认复核及先卖后买统一回滚、带仓更换与旧scope fencing、原日终/资金份额兼容，未确认其他缺陷。反馈/账户派生另核五项Scope、精确attempt、当前投影与原决策区别、只读写通道拒绝、空/未知/零及迟到响应，未确认其他缺陷。发现/修复不等于最终验证通过，最终结论见§8。

最终修复经P及前端/反馈lens只读复核，未发现剩余阻塞；前端lens独立复跑account-runtime文件通过，并指出整页重载断言可能读旧DOM。已统一复用loaderId变化后等待页面完成的reload helper，补核P/ACCOUNT原编码及H原账户ID，最后4项真实集成复验通过。主窗口承担架构/语言规范、范围完成条件及简单性自检，未新增并行写入者或其他业务任务。

复用结论：CAP-01/02、03～09受控身份/数据/日历、17/19原件及23/24适用交互继续直接复用；保留统一S Runner/原事件/租约、P配置/估值、H原账/权益/成交/收益、B原task/attempt/analysis。R1只在P→Runner适配边界兼容修复并复用H的DOWN约定，R2复用现有正式路由；没有新CAP、账本、Runner、迁移、框架或重要契约变更。CAP-24仅展示，不替代正式Decimal绩效；来源fixture/回放限制保留。

<a id="verification"></a>
## 6. 本轮验证证据

日期2026-12-28（Asia/Shanghai），基线如§5；Java17/Maven离线缓存、既有py311、Node/Vite/Chrome。每轮JUnit创建独立临时MySQL、Redis及schema，运行生产research服务、M/A所属生产查询切片、FastAPI和Gateway；未连业务库、未启生产自定义执行。外部权益/行情/coverage/profile为既有显式测试输入。浏览器测试壳和完整应用分别记录，未将mock/图/构建当业务集成。

| 轮次 / cwd / 本机日志 | 实际结果与边界 |
| --- | --- |
| 初次Java / backend / `/tmp/rev012-java-initial.log` | 退出1，集成夹具freePort被沙箱拒绝（Socket不允许操作）；10单测通过但真实集成未执行，非产品断言失败。之后经执行审批在沙箱外复验 |
| 基线独立复验 / backend / `/tmp/rev012-java-approved.log` | 退出0，68项=10单测+58真实集成，fail/error/skip均0。包含p01*/p03*/h09*/g5*、H历史真实链、B分析/取消/综合、S两模式原查询及各Gateway/Chrome；该轮编译早于R1修复，不作为修复后验证 |
| 修复中间轮 / backend / `/tmp/rev012-java-fixed.log` | 退出1，25项中24过/1失败：完整应用三环境/页面/刷新及H→S点击已跑完，测试最后写未提供的结果文件路径而失败；已删除无消费者的写文件动作。原失败保留，后续两轮复验通过 |
| 修复最终轮 / backend / `/tmp/rev012-java-final.log` | 退出0，25项=10单测+15真实集成，fail/error/skip均0；包含全部14项p03（原13项+新增五成员舍入）及三环境原读/完整应用。隔离证据目录`/tmp/s02-integration-3679104413619348680` |
| 重载加固及D1/D2回归 / backend / `/tmp/rev012-cross-regression.log` | 退出0，4项真实集成，fail/error/skip均0：D7完整应用H/P/ACCOUNT/S三环境/B逐页整页重载；D1股票/指数等14次Chrome→Gateway→原快照SQL对账（1.006、1.020、全现金/恢复、权益/修订/归档等）；D2原自定义账户权益/资金流/买卖清仓/日终/份额收益及待卖单停用拒绝。三环境证据目录`/tmp/s02-integration-1372554401089451692`，完整应用子日志`d7-app-browser.log`通过 |
| Node最终 / 仓库根 / `/tmp/rev012-node-final.log` | 退出0，strategy-runtime/portfolio-runtime/account-runtime/backtest-result/strategy-cleanup/strategy-history共6文件通过，skip0；包含新增生产路由解析。文件级汇总不虚增为业务场景数 |
| Python / data-server / `/tmp/rev012-python.log` | py311 `-B -m unittest discover -s tests -p test_portfolio_valuation.py -v`：15项通过，退出0；D1股票/指数、自然漂移、权益、缺失及开盘参考回归，不是全来源live |
| 前端构建 / frontend / `/tmp/rev012-build.log` | `npm run build -- --outDir /tmp/rev012-frontend-dist`退出0；已有deep选择器/大chunk提示，不等同TypeScript全量检查或业务验收 |

基线Java命令（cwd=`backend`）：

```sh
mvn -o -B -ntp -pl invest-research/invest-research-server -am \
  -Dsurefire.failIfNoSpecifiedTests=false \
  '-Dtest=StrategyRuntimeQueryServiceTest,PortfolioWeightRulesTest,StrategyTemplateIntegrationTest#p01*+p03*+h09*+g5*+historicalHRealBindingSizingTradesFeedbackAndNextActualState+b04FormalPerformanceOriginalFactsAndOfflineRead+b02CancelInFlightRunnerRejectsLateOutput+b02CustomCompleteAndCompositeKeepFixedChildrenAndAttemptState+originalRuntimeBrowserReadsBothModesCompositeFailuresAndControlsThroughGateway' test
```

最终修复复验沿同命令选择`StrategyRuntimeQueryServiceTest,PortfolioWeightRulesTest,StrategyTemplateIntegrationTest#p03*+g5ThreeEnvironmentsOriginalResultsAndOfflineBrowser`，日志`/tmp/rev012-java-final.log`。不同轮次存在重叠，不相加为唯一通过用例数。

重载加固及共享回归沿同命令选择`StrategyTemplateIntegrationTest#g5ThreeEnvironmentsOriginalResultsAndOfflineBrowser,PortfolioApiIntegrationTest#calculatesAndReadsPersistedSnapshotThroughGatewayInRealBrowser+accountD2FullLifecycleReconcilesActionsLiquidationSnapshotsAndReturns+accountD2PendingSellPreventsDisableUntilCancelled`。Node最终命令为`node --test frontend/tests/{strategy-runtime,portfolio-runtime,account-runtime,backtest-result,strategy-cleanup,strategy-history}.test.cjs`。

来源分层：P/H观测回放读取仓库内`docs/acceptance/h-d2-source-sample.json`的600000.SH原Dataset行，P预期`0.5+0.5*10.40/10.32=1.003875968992248062`，H按前收10.32买48股、现金504.64、日终1003.84；删去后日行情则拒绝且原快照不变。其余日历、身份、coverage、权益和股票/指数行情是明确fixture；M/A使用生产查询切片而非完整采集/发布，D1夹具仅装载所需M迁移、不代表全M迁移验收。本轮没有新live来源，也未启生产自定义执行。

## 7. D7出口映射及图证据

| 计划§7 / 正式范围 | 源码及本轮验证入口 |
| --- | --- |
| G1固定身份、传递保留及全部手工拒绝；FR-P-01 | PortfolioService/StrategyVersion/ArtifactCleanup、V23；p01FixedIdentity/TransitiveCleanup/Modes/Concurrent/CleanupWins/BusyRows/StrictHttp与主档Chrome |
| G2无H/B持续理论闭环、09:15/休市/迟到、同窗替换/暂停恢复归档、HOLD/UNKNOWN/失败/全现金；FR-P-03/04 | PortfolioStrategyService/StateReader/EnvironmentAdapter、原配置及估值、V24；p03*原13场景及新增五成员边界，下一原漂移/批次持有期、SQL/并发/来源缺失与Chrome |
| G3日常人工/AUTO、权益/先卖后买/数量成本/冻结/份额收益、带仓换版本/失败回滚/同户竞态；FR-H-01/09及02～07适用兼容 | DailyInvestmentService/StateReader/Adapter、H原资金/订单/权益/日终/收益、V25；18项h09*与历史真实H链，SQL第二笔失败/迟到/忙行/旧scope与Chrome |
| G4每户唯一只读派生、无P主档、筛选分页/日期修订缺失、HTTP及服务写拒绝；FR-P-01/02、H-01 | AccountPortfolioService/Identity、PortfolioService及统一页面；7项p01Account*含并发账修订、离线NAV/现金流及全部写路由；无第二账本 |
| G5五项Scope/精确attempt、原件/表现分页、零/UNKNOWN/STALE、环境故障不遮S、离线GET无写；FR-S-06/07适用部分 | QueryService/FeedbackProviders/Account及BacktestFeedbackReader、S原页面；7项Query单测、g5三环境/失败B/清理原读及前端迟到测试，26张重点事实表前后完整行JSON相同 |
| 三环境同固定版本、两模式三来源、综合子状态隔离及既有回归 | 基线58项包含生产P/DAILY_ACCOUNT/HISTORICAL_BACKTEST、原B控制/分析、阶段/完整及UPLOAD/DEVELOPMENT综合、原清理/lease/慢H；运行实际原Scope而非只测枚举。市场/身份/coverage/日历为fixture或既有600000.SH观测回放，未取新live |
| 完整应用菜单与离线原ID | g5三环境新增完整main/App/router/layout/menu流程：停止P/H、删除行情/coverage并停Python后实际点击H→S，重载独立P/ACCOUNT派生/S三环境原ID/B精确attempt分析。原测试壳继续覆盖创建/持续执行/分页/迟到/真清理原读；完整应用身份来自测试cookie及会话，不是生产IAM验收 |

<a id="graph"></a>
专用GitNexus MCP本窗口未暴露，使用Docker wrapper。启动status：索引93783d3落后HEAD一提交，schema4、runner=current、incompleteReasons=[]、graph/FTS可用、vector不可用；1295个已索引非Markdown SHA256均匹配工作区，未误报源码失时。主窗口context正确定位StrategyRuntimeQueryServiceImpl；P修复前impact定位PortfolioStrategyServiceImpl/PortfolioEnvironmentAdapter等6个直接依赖（MEDIUM），逐一用源码核真实调用，通配import不当业务调用。D7范围detect_changes命令退出0但无内容，不作完整影响覆盖。CLI不提供explain/pdg_query，污点及控制依赖专项未执行；原索引有PDG也不能替代此限制。

修复后单writer `gitnexus-docker analyze --index-only --pdg`退出0，70550节点/163776边/1326流程，索引同HEAD1768e7e，indexedAt=`2026-12-28T01:41:47.255Z`。最终`detect_changes --scope all`退出0，文本输出7文件/9符号/720流程、critical；将H的openOriginals连接到Publish/Cleaned及无关后端。按精确文件再impact报459个直接依赖/652总影响、CRITICAL，仍含TagService等不可能的调用，且候选UID混入别的文件片段；这些结果不采作真实业务影响，不以工具critical推定产品缺陷，也不宣称完整图审查。实际H Vue模板、生产路由、唯一跳转与真实Chrome/SQL补核，P真实调用另核。最终生产修复已入索引，之后漂移仅回归脚本与收尾Markdown；大于512KiB的Java集成文件仍不入图。ISSUE-018保持OPEN，不为图语义异常反复重建或扩围修工具。

## 8. 最终结论及交接

结论：**PASSED（D7有效计划§7及ROADMAP明示功能组范围）**，本地变更READY；TASK-REV-012为DONE。原基线R1/R2阻塞已修复，独立复核与最终真实集成通过；无本次D7剩余阻塞。P独立持续闭环、H人工/AUTO实际资产闭环、带仓更换/失效竞态、ACCOUNT只读派生、同固定版本三环境与原反馈/表现、真清理/离线读取及选定共享回归均有本轮复验。原沙箱初始化和测试结果文件失败如实保留，不相加重叠轮次或把构建当验收。

实现、独立审查、真实集成和D7适用业务出口分别核验；P/S/H整模块仍为PARTIAL（P-04实现沿既有IMPLEMENTED，验证仍PARTIAL），旧TASK-P-01-001继续PAUSED。全市场/live、完整M采集/A发布、生产启用/IAM、多租户/跨平台、极限规模和D8区间跟踪/归因/高级表现均不在此结论。ISSUE-002/004/005/011/018等既有边界未整体关闭。

已同步P-01/P-03/P-04、H-09及S-06/S-07知识、P配置的Runner投影契约、STATUS/ISSUES/CURRENT。不修改正式设计、ROADMAP范围或D7既有计划，不生成D8计划，不stage/commit/push。

收尾自检：最终16个已跟踪文件（2生产代码、3测试、11文档）均属于本任务；暂存区及未跟踪交付为空。`git diff --check`退出0；11份变更Markdown的348个本地链接/锚点和220行表格校验无错误。无新增依赖/迁移、未改正式基线及范围；既有复用边界、失败记录和未验项保留。

<a id="handoff"></a>
### 恢复检查点

当前无活动开发任务，上一任务TASK-REV-012已DONE；实际HEAD仍为master@1768e7eeafe41002a496c57953dbd9d7f13b3953，起始干净。本任务P状态适配、H→S链接、Java/Node/Chrome回归及相关任务/契约/知识/状态文档均未暂存提交，须保护；无数据库迁移、Python生产代码、依赖、AGENTS/Skills或索引缓存交付。测试临时日志和数据库目录在/tmp，不入Git。后续仅按新授权开始任务或处理提交，不恢复旧P任务、不启动D8或生成其计划。

隔离服务由JUnit AfterAll及浏览器finally清理；最终宿主只读进程核验未见本任务MySQL/Redis/Python/Java/Vite/Chrome存活，原宿主MySQL/Redis及既有浏览器/Java未动。没有本任务需交接的常驻进程。最终Git差异/未跟踪与文档链接校验见收尾自检，后续窗口先核实际Git再按新授权操作。
