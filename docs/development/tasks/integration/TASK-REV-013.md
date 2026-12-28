# TASK-REV-013 D8/G5组合分析、多账户与策略表现独立验收

## 1. 任务基本信息

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-013 / REVIEW / DONE |
| 阶段 / 范围 | ROADMAP D8/G5：P-05/06/07、H-08、S-07阶段8明示范围及必要既有使用方回归 |
| 前置 | G1 [TASK-P-05-001](../P/TASK-P-05-001.md)、G2 [TASK-P-06-001](../P/TASK-P-06-001.md)、G3 [TASK-H-08-001](../H/TASK-H-08-001.md)、G4 [TASK-S-07-001](../S/TASK-S-07-001.md)交付与交接；启动时逐一核对实际状态 |
| 建档基线 | master@63c9b34c4313b2b71859125e760852195b74bc75加S-07本地成果；正式审查须重新界定Git起止/未提交代码和索引 |
| 授权 / 独立性 | 2026-12-28用户明确授权本任务project-start、D8范围task-development、必要代码/测试/复用判断/自检及task-closeout；本窗口在G4交接后独立串行执行审查/真实验收，发现D8缺陷按本次授权修复并分列复验。不生成D9计划，不提交/推送 |

## 2. 审查依据及边界

[ROADMAP D8](../../ROADMAP.md#阶段8组合分析多账户与运行表现)、[D8有效计划G5](../../plans/TASK-KNW-010.md#5-最终集成验证与审查g5)、投资需求FR-P-05～07/FR-H-08/FR-S-07及§14.3/14.5/14.11，概要§6.4.4/6.9；适用Standards和四项实施任务中的正式契约。仅D8适用范围，阶段9、全市场live、生产IAM/多租户/极限规模不自动纳入。

## 3. 正式功能及模块职责

逐项复核P结构分布/集中度/相关性、独立及ACCOUNT表现/基准/历史/贡献，H多日常账户汇总，S六项运行分析功能映射和本阶段区间跟踪。核对代码、原数据归属及必要输入/可选依赖：独立P不依赖H；H不依赖创建P对象；S只引用P/H/B原件，不建第二账本/计算内核。实现完整、独立验证、真实集成、业务验收和阶段出口分别判定。

## 4. 启动、影响分析与复用检查

按project-start→task-review执行独立审查，依本次授权进入task-development修复并复验，最终task-closeout；读取CURRENT及G4交接，核对Git/单窗口所有权/未提交文件和必要忽略成果，不reset/stash或自动提交。核验GitNexus MCP/runner/内容及索引源码漂移，按专用Skill做必要query/context/impact/detect_changes；跨语言HTTP、SQL、Spring注入和图下界以源码与运行补核。复用CAP-01/02、04/05/08、23/24及H/B/P纯计算，核对实际消费者/接口兼容，不凭图或历史报告判通过。

## 5. 必须真实验证矩阵

| 场景 | 独立核验与通过门槛 |
| --- | --- |
| 独立P闭环 | 真实P-03配置→P-04原快照→P-05结构/相关性→P-06表现/基准→P-07贡献；共同有效日期、缺失/样本/零方差、历史分类、现金/权益及贡献闭合；原事实前后不变 |
| ACCOUNT实际分析 | 真实H身份、资金/成交/权益、日终/原收益→P账户分析；费用和外部流、退出成分、原币种金额贡献与净投资盈亏核对；GET不重算H收益、不写账；STALE与原分析保存时状态分列 |
| H-08去重和完整性 | 至少两个真实日常账户；排除B历史账本和独立P，ACCOUNT入口不重复计入；日期/币种/缺值和不完整资产提示；独立于可选P运行 |
| S表现及执行差异 | 同固定版本的真实P/日常H/B原决策→采用/方案/成交反馈→原绩效/适用贡献；完整五项Scope、原区间/ID/attempt；原目标、采用、实际状态及当前保存投影分列；未知/失败/取消/失效/零值与非单次因果归因明确 |
| 保留/离线 | 停用、更换版本/绑定及真实可执行字节清理后，停Python/移除测试行情仍通过Gateway/Chrome按原ID整页重载；P/H/B/S完整事实行不变，不触发Runner或形成分析 |
| UI/契约/回归 | 真实生产页面、路由/菜单、Gateway及隔离持久化，区间/原件分页、迟到/失败/卸载；原数值/起点/基准和高级导航；既有P独立/ACCOUNT、H收益、B精确attempt和S原查询回归 |

只复用既有测试设施。Mock不代替计算/账务集成，fixture来源与观测回放/live分列。按TEST-009/010记录日期/基线、cwd、命令/环境、退出码/数量、原ID/断言及未测范围；不得把G1～G4自检报告原样作为独立证据。

## 6. 问题、修复及知识完整性

核对ISSUE-001/002/005/011/013/017/018适用边界，不因选定样例通过全局关闭。发现出口阻塞时形成位置/证据/影响/严重度/解除条件；修复关联实施或FIX任务，保持单窗口串行，不擅改正式设计或扩大源码范围。任务、模块知识、契约、复用映射、STATUS/CURRENT须与实际结果一致。

## 7. 实际范围、复用及正式功能核对

2026-12-28（Asia/Shanghai）启动实际基线为 master@4b37781d6162784e630445f59125a212a4332adf，暂存区/工作区干净，G1～G4已提交；不是建档时的63c9b34加本地成果。独立审查对象为4431b0b..4b37781（99个文件）及本任务必要修复，不把实现任务自评直接当独立结论。主窗口串行写入；三个只读专业审查分别检查P理论分析、H/ACCOUNT、S/UI，修复后复核未发现已证实残留。修复后的自检、专业复核和实际集成结果分列如下，不声称修复者自检本身就是独立验收。

| 正式功能 | 源码及本轮验证映射 | 结果和范围 |
| --- | --- | --- |
| P-05 结构分布 | PortfolioStructureService/Mapper、portfolio_structure.py；p05OriginalStructure、CashZeroWeightsAndIndex、h08实际分析 | 原类别/市场、数量/配置/实际分母、现金独列；ACCOUNT无目标权重；历史行业/板块UNKNOWN，不用当前分类回填 |
| P-05 集中度 | 原结构计算及PortfolioStructure.vue；p05*、Python结构测试 | Top N稳定排序、零权重、零分母、概念交叉分类；真实历史行业来源仍有限 |
| P-05 相关性 | 原快照正常收益及H原行情适配；缺日/单样本/零方差/限额测试 | 共同有效日期及排除原因可读；独立P无H/B前置，ACCOUNT遵守重核状态 |
| P-06 表现展示 | PortfolioPerformanceService、portfolio_performance.py、AccountPortfolioAnalysisService | 原加权/等权、理论净值与H实际收益/成分行情分列，起点和风险参数明确；新增高NAV真实HTTP回归 |
| P-06 基准比较 | H共同日归一/BD-09 reader、B/P纯风险；p06BenchmarkBasis及Python H/B/P回归 | 同区间共同日期、原证据保存；无配置/价格或口径未知不补造指标，生产来源全覆盖未验 |
| P-06 历史查看 | PortfolioPerformanceReportService、P详情/S原件查询 | 原ID/区间/修订、幂等并发、失败无半份、长曲线关键点、离线重载及原事实不变 |
| P-07 成分贡献 | 理论价值链接、account_analysis.contributions、前端原件 | 原成分/退出成分与类别/行业汇总；理论比例和账户原币种金额分列；R3补ACCOUNT分类汇总 |
| P-07 贡献核对 | p06Dividend/Bonus/MemberExits、h08ActualAnalysis、Python账务用例 | 理论现金0/权益不重计；实际扣外部流、费用只含一次，净投资盈亏闭合，实际差额公开 |
| H-08 资产汇总 | AccountPortfolioServiceImpl.summarize、AccountSummaryPage | 双日常账户原日终→同日现金/证券/总额真实HTTP及Gateway/Chrome；100+200=300.00 |
| H-08 账户去重 | DAILY/owner过滤及唯一ID集合；h08Aggregates、HistoricalDate、S/H双模式 | 重复ID只算一次；B历史、独立P及ACCOUNT重复入口不进入第二份资产 |
| H-08 口径比较 | 原日期/币种/水位、已保存H returnId | 不同起点/基准不简单平均；币种差异不自动换汇，原账版本变化有诊断 |
| H-08 分布分析 | 原账户比例/证券分布和选择比较页面 | 全部有效才给完整合计；零分母不可用，部分分布只作诊断 |
| H-08 汇总校验 | RR原主明细核对、缺日/失效/损坏拒绝测试 | 缺日complete=false、总额null；不补0，查询不形成日终/收益或改变H账 |
| S-07 运行概况 | StrategyRuntimeQueryService.overview、QueryMapper/Sql及原运行页面 | 固定策略/版本/实例聚合；查询单测和原运行Gateway/Chrome回归 |
| S-07 执行记录 | instances/events/runs查询、原ID筛选分页 | 逻辑时间、记录时间、worker与环境attempt分开；有界分页同读快照 |
| S-07 决策回看 | detail、feedbackOriginal及StrategyPerformanceOriginal | 原publication/plan/result及五项Scope，不用当前定义覆盖；P/H/B原分析按精确ID回看 |
| S-07 运行异常 | 原run/diagnostic、失败B精确attempt及UI错误隔离 | 失败/取消/未形成/UNKNOWN/合法零分开；缺环境反馈不遮蔽S原证据 |
| S-07 差异与表现 | 原目标/采用/成交/当前保存投影、feedbackAnalyses及P/H/B适配 | 原闭区间发现、分页/指定ID；贡献不是单次决策因果归因；R4补生产页面query复用/失败保留 |
| S-07 历史保留 | 原定义/绑定/原ID、实际代码清理与停Python后查询 | P/H/B原分析、H原收益和完整应用原路由离线可读；原事实完整行不变 |

复用判断已核对能力目录、investment-reuse-map、相关模块及真实调用：直接复用CAP-01/02的HTTP/分页/事务、CAP-04/05/08受控读取/发布日历、CAP-23/24既有展示与请求隔离；H份额收益和B/P纯风险继续共用。P独立理论、ACCOUNT实际账务、S原件编排保持所属边界。本轮仅兼容修复P乘积舍入校验、H重核点消费、ACCOUNT可选分类字段及既有reuseOnQuery路由机制；没有新增公共CAP/框架、账表、计算服务、H收益副本或S账本。旧已保存原件不在GET补分类；投资复用映射的消费者和协议未改变，无需重复追加同义摘要。

## 8. 发现、修复及复核

四项均为MEDIUM，原实现会阻止本次相应范围验收；已在本任务授权内修复，不另开活动任务。下列发现均有源码或修复前失败证据，不把图噪声当业务缺陷。

| 编号 | 原问题、位置及影响 | 本轮处理与解除证据 |
| --- | --- | --- |
| R1 | portfolio_performance.py固定1e-15绝对容差误拒绝P-04合法高NAV；成分价值和等权链两处可触发50303 | 按18位原字段乘积传播上界q×(abs(left)+abs(right)+1)+q²，q=5e-19核对；原差额照录。单股0.75→3000→4000、权重1/0定向先红，修复后合法输入通过，额外1e-14篡改仍拒绝；真实Java→Python原等权NAV=5333.333333333333333333通过，P原事实不变 |
| R2 | account_analysis.py只看快照VALID，使H原收益重核INCONSISTENT仍显示可用结构/行情分母 | 以重核原点状态守卫终点结构和逐日行情权重；合法SEGMENT_ENDED零资产仍可读资产且比例不可用。新增不一致回归先红后绿；修正原零资金测试fixture的INITIAL segment=0以符合真实资金规则 |
| R3 | ACCOUNT贡献只有标的、缺FR-P-07要求的类别/行业汇总 | 从同份原标的金额汇总STOCK/CASH、UNKNOWN历史行业，现金贡献0；前端字段可选以兼容旧原件、GET不补算。Python及真实含费清仓集成核对STOCK=-1.00、CASH=0.00、UNKNOWN=-1.00，与贡献/净投资盈亏一致且费用只计一次 |
| R4 | StrategyRuntimePage在翻页请求前清空成功分析/范围；生产父布局query变化重挂页面，日期草稿丢失 | 同kind/id保留成功分析与scope，只有真实提交区间变化才同步日期，换身份/卸载继续失效旧请求；S运行/P详情启用既有reuseOnQuery。Node真实第3页源失败保留第2页先红后绿；完整应用Chrome验证DOM实例/日期草稿不变、阻断发现请求保留scope和原行，异身份迟到探针通过 |

三专业只读复核确认上述修复符合原职责/契约，未发现已证实剩余阻塞；账务分类不引入历史行业假数据，舍入修复不修改P-04原净值。账户分析及P表现契约、五份模块知识已增量同步。

<a id="verification"></a>
## 9. 实际验证证据

日期2026-12-28（Asia/Shanghai），代码基线为§7 HEAD加本任务工作区。Java17.0.15/Maven离线本地依赖、Python /home/deyam/anaconda3/envs/py311/bin/python、Node22、既有Vite/Vue及Chrome /opt/google/chrome/chrome。JUnit自建临时MySQL/Redis、真实research/M/A受控查询、Python HTTP、正式Gateway和Chrome页面，不连接业务库。股票/指数元数据、交易日、价格及权益provider为隔离fixture，核心账务/估值/统计/持久化实际执行；不称为live或生产来源验收。沙箱内socket限制的一次Java启动和中止的Python TestClient运行不作业务结论，随后以获准沙箱外环境完成验证。

| 轮次 / cwd | 实际命令或入口、日志 | 结果与作用 |
| --- | --- | --- |
| 修复前定向 / data-server及仓库根 | 新增R1/R2 Python测试和S翻页失败Node断言；/tmp/rev013-repro-python.log、/tmp/rev013-repro-node.log | 原实现断言失败，建立问题复现；不是最终失败结论 |
| 独立Java基线 / backend | 下列JAVA_SUITE选择器；/tmp/rev013-java-baseline.log | 39项通过，退出0；P/H22、S查询9、S集成8。本窗口独立重跑，但跨修复期间，不能独作最终同版证据 |
| 修复后Java / backend | 同JAVA_SUITE；/tmp/rev013-java-final.log | 39项：38通过/1失败，退出1。P/H22及S查询9通过，S集成7通过；唯一新增完整应用Chrome断言因坐标点击未触发超时，原分析列表已正确加载。失败轮保留，未伪称单轮全绿 |
| 最终定向Java / backend | 下列JAVA_FOCUSED；/tmp/rev013-java-focused.log | 2项通过、退出0，BUILD SUCCESS：新增高NAV真实HTTP及修正为DOM button.click后的三环境/三套Chrome路径。覆盖前轮唯一失败及新增Java断言；重叠轮次不相加为独立场景总数 |
| 最终Python / data-server | /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_portfolio_structure tests.test_portfolio_performance tests.test_account_analysis tests.test_account_returns tests.test_backtest_analysis tests.test_portfolio_valuation；/tmp/rev013-python-final.log | 70项通过、退出0，含三项修复回归和H/B/P共享计算；先前旧零资产fixture错误已修正 |
| 最终Node / 仓库根 | node --test frontend/tests/strategy-runtime.test.cjs frontend/tests/portfolio-runtime.test.cjs frontend/tests/account-runtime.test.cjs frontend/tests/backtest-result.test.cjs；/tmp/rev013-node-final.log | 4个文件通过、退出0；不把外层文件数写成内部业务场景数。覆盖S分页/迟到/失败及P/H/B相邻前端回归 |
| 最终前端构建 / frontend | npm run build -- --outDir /tmp/rev013-frontend-dist；/tmp/rev013-build.log | 退出0；既有deep/chunk体积警告保留。构建不等于完整TypeScript检查 |
| 静态及收尾 / 仓库根 | git diff --check、管理/模块/契约Markdown相对链接及锚点核对、Git跟踪/忽略/进程核对 | 通过；细节及边界见§11 |

JAVA_SUITE（在backend执行，无网络下载）：

~~~sh
mvn -o -B -ntp -pl invest-research/invest-research-server -am '-Dtest=PortfolioApiIntegrationTest#p05*+p06*+h08*+accountD2FullLifecycleReconcilesActionsLiquidationSnapshotsAndReturns+accountReturnsOriginalSharesCashFlowsAndOriginalReads,StrategyRuntimeQueryServiceTest,StrategyTemplateIntegrationTest#g5ThreeEnvironmentsOriginalResultsAndOfflineBrowser+g5FailedBacktestRetainsExactAttemptWithoutAnalysis+p03ArchiveCleanupRetainsOriginalsAndPauseProtection+h09EndedBindingAllowsCleanupAndOfflineOriginals+historicalHRealBindingSizingTradesFeedbackAndNextActualState+b04FormalPerformanceOriginalFactsAndOfflineRead+originalRuntimeBrowserReadsBothModesCompositeFailuresAndControlsThroughGateway+h08StrategyAndCustomAccountsUseSameOriginalFacts' -Dsurefire.failIfNoSpecifiedTests=false test
~~~

JAVA_FOCUSED：

~~~sh
mvn -o -B -ntp -pl invest-research/invest-research-server -am '-Dtest=PortfolioApiIntegrationTest#p06LargeOriginalNavUsesRoundingBoundAcrossRealHttp,StrategyTemplateIntegrationTest#g5ThreeEnvironmentsOriginalResultsAndOfflineBrowser' -Dsurefire.failIfNoSpecifiedTests=false test
~~~

### 9.1 原ID、数值及离线无写证据

最终三环境临时证据目录 /tmp/s02-integration-15838254389663972883，d8-acceptance.json和s07/g5/d7-app-browser.log均成功；必要身份及断言固化在本节，不依赖临时目录长期存在。P/H区间12-23～24，B区间12-22～23；股票000001.SZ，其他P/H回归含600000.SH、指数及显式权益样本。

| 原来源 | 可追溯ID及已断言原值 |
| --- | --- |
| P理论 | portfolio=PORT-1798446548870-DPAEIS0MIR，decision=SDC-1798446549267-2K2LQPBFWS，analysis=PPERF-1798446549636-IKO4LKDYOR；旧快照NAV=1.005000000000000000，当前保存投影首成分权重0.504975001237562497，贡献AVAILABLE；原决策holdings仍为空，不被投影回写 |
| H实际 | account=ACCT-1798446546777-W1JHITM6MW，decision=SDC-1798446547304-BE1GV8BG8W，return=HRET-1798446548711-GODEYHE3ZM，analysis=PPERF-1798446549734-ZQUYBHA0WW；原区间收益0.000000000000000000、NAV=1.000000000000000000、贡献reconciled=true。换绑定后真实外部入金使原收益STALE，已保存P分析完整result不变 |
| B历史 | task=BTT-1798446541904-QT4YIUH0MO，attempt=BTA-1798446541937-2OJ8N3CTCC，decision=SDC-1798446543075-NBNH2XQO29，analysis=BPA-1798446546750-CCOFWTJMCA；累计收益0.050000000000000000，按精确attempt离线回读 |

在停止原P/H绑定、更换H绑定、删除两张隔离行情表数据、停止Python后，经正式Gateway/Chrome读取三环境原件，含完整生产布局/菜单和整页刷新。前后比较的是有序完整JSON行，不仅COUNT。27张表及基线行数为：account 2、account_event 7、account_position 2、account_order 2、account_action 0、account_reservation 2、account_snapshot 4、account_snapshot_head 4、account_snapshot_position 3、account_return 2、daily_strategy_binding 2、daily_account_state 2、portfolio 1、portfolio_draft_member 0、portfolio_configuration 1、portfolio_snapshot 2、strategy_instance 4、strategy_event 6、strategy_run 6、strategy_decision 6、portfolio_adoption 1、account_execution 5、backtest_task 1、backtest_attempt 1、backtest_event 44、backtest_analysis 1、portfolio_performance 3（均research_前缀）。完整行相等，Python确已退出；读取不触发Runner、交易、估值或形成分析。

真实可执行字节清理另由p03ArchiveCleanupRetainsOriginalsAndPauseProtection、h09EndedBindingAllowsCleanupAndOfflineOriginals实跑复核，UPLOAD/DEVELOPMENT相关固定制品清理后原S/H/P信息离线可读；与三环境内置样本的停机回看分列，不伪称同一fixture覆盖全部来源。P/H Gateway浏览器分别核对结构、表现/贡献、双账户汇总、生成原分析与按ID刷新；S测试壳验证详细原值/错误，完整应用验证正式父布局和路由，不能互相替代。

<a id="graph"></a>
## 10. GitNexus及影响分析限制

MCP可用并执行list_repos/query/context/impact/detect_changes/explain/pdg_query；Docker单writer以既有index-only/PDG刷新生产修复，最终74,867节点、253,802边、593 clusters、1,338 flows，HEAD=4b37781，schema4/runner=current，incompleteReasons=[]，graph/FTS可用、vector不可用。D8比较范围detect_changes为99文件/203符号/1322流程，risk=critical；修复后all检测为21文件/9符号/1049流程，risk=critical。保留原风险等级，不据噪声降级。

图存在异常UID/无关Publish/Get流程、Spring DI及跨语言漏边；PortfolioPerformanceServiceImpl虽exact found但方法详情空，超512KiB的StrategyTemplateIntegrationTest仍跳过索引。calculate_account_analysis、calculate_performance和loadRoute的CRITICAL影响以rg实际调用、正式协议及真实用例补核。两个Java事实读取适配的explain零taint finding不构成安全证明；account_analysis初次有控制边，最终controls查询total=0，不能声称新增守卫已由PDG证明。生产修复已入图；最终status核对为10项内容漂移：四份管理文档、五份模块知识及浏览器测试断言，HEAD/runner保持一致，不为消除stale反复重建。ISSUE-018继续OPEN。

<a id="handoff"></a>
## 11. 最终结论与交接

审查结论PASSED，任务DONE；仅适用于ROADMAP D8及有效计划G5明示的隔离来源/个人环境范围。四项已证实MEDIUM发现修复并复验，当前无本轮未解除的产品阻塞。实现、独立验证、真实集成、业务验收及阶段出口分别判定：

| 层级 | 最终判定 |
| --- | --- |
| 实现及复用 | D8选定功能已交付；P-05/06/07因完整历史分类/来源覆盖继续PARTIAL，H-08/S-07正式功能具备保持IMPLEMENTED；无第二套账本或重复绩效内核 |
| 独立验证 | 本轮独立审查、复现、专业修复复核和必要回归通过；完整模块三维验证继续PARTIAL，不把fixture扩为所有来源 |
| 真实集成 | 真实P→Python原分析、H账务→原收益→P账户分析、双日常汇总、S→P/H/B原件、Gateway/Chrome及离线无写在明示矩阵通过 |
| 业务验收 | FR-P-05三项、P-06三项、P-07两项、H-08五项、S-07六项在已披露来源/缺失语义及本阶段范围通过；全历史/全来源模块验收不提升为PASSED |
| D8出口 | PASSED（上述适用范围），G1～G5完成；不是D9全投资平台验收，也不改变D1～D7原结论 |

持续限制：ISSUE-001/002历史成员/行情/行业板块、ISSUE-005完整绩效/归因公共能力及真实基准口径覆盖、ISSUE-011/013生产IAM/部署/多租户、ISSUE-017极限规模和ISSUE-018图完整性均保持OPEN；本轮不承诺生产启用、live/全市场、全历史、跨平台或全平台权限验收。不新增/修改正式需求、概要、ROADMAP、AGENTS/Skills或迁移/生产配置。

已更新本任务、P-05/06/07、H-08、S-07模块知识、两份相关契约、STATUS、ISSUES和CURRENT。Git基线仍master@4b37781d6162784e630445f59125a212a4332adf；本轮23份已跟踪文件未提交，暂存区为空、无新增未跟踪成果。保护范围：research server两份既有集成测试、Python两份service/两份test、前端路由/ACCOUNT类型与展示/S页面及两份测试、两份契约、五份模块知识和四份管理文档。未stage/commit/push；日志、构建和fixture在/tmp，索引/target/node_modules等缓存不纳入交付。最终diff空白、文档链接及Git/忽略检查通过。

所有本轮测试/构建/索引及其隔离服务均已结束，无本轮活动进程需移交。CURRENT清除活动写入指针，唯一上一任务为本任务；下一窗口先核对Git并保护本轮未提交成果，再等待用户指定后续事项。不生成D9计划，不自动启动任何下一任务或恢复其他PAUSED任务。
