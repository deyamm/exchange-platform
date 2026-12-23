# TASK-INT-002 D2独立账户真实集成与阶段验收

## 1. 任务基本信息

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-INT-002 / INTEGRATION / DONE；2026-12-23经TASK-REV-002独立复审PASSED并完成D2适用出口 |
| 域 / 阶段 | H-01～H-07日常自定义账户闭环 / D2功能组G5 |
| 实际起始基线 | master@367d72410d6daf4e6b18ca65ded80f0476ab85c4（TASK-H-007）；工作区干净，H-07已提交，旧交接的未提交描述已失时 |
| 前置 / 授权 | G1～G4本次范围已交付；本轮用户授权D2/G5实施、必要测试、自检和收尾；不含提交/推送、生产写入及D3～D9 |

## 2. 集成目标

依据[ROADMAP D2](../../ROADMAP.md)、[有效D2计划§5/8](../../plans/TASK-KNW-003.md)、投资需求V1.0 §14.8～14.12及概要§6.8/6.9，在同一H账户从建户、入金到成交/权益、日终、收益和原事实重载形成可复查证据，独立判断D2适用出口。各实现任务DONE不代替此次阶段验收。

## 3. 业务闭环及适用场景

日常DAILY/CUSTOM、股票与现金、可选指数基准；公司行为按[H范围决定](../../../decisions/2026-12-22-h-corporate-actions.md)仅分红、送股、转增。未选基准、无P/S/B对象时核心闭环独立成立。受控历史身份只检验现有H底层隔离，不建设历史成交、Runner、回测或B私有账本，不声明真实S/B集成。D3～D9、D1 live审查及完整M/A重建均不在本任务。

## 4. 必须参与模块

H-01账户身份、H-02资金/份额、H-03委托成交、H-04权益、H-05持仓成本、H-06日终及修订、H-07收益及原结果；真实Gateway、research生产服务、M元数据/A已发布身份及日历查询切片、Python HTTP计算/受控Dataset读取、隔离MySQL/Redis及Chrome。沿现有AccountController、DataServiceClient和原表验证，不以测试替代核算器充当集成。

## 5. 可选参与模块

仅配置基准时消费BD-03/09。P/S/B及策略执行不是独立账户前置，不为验收接入；无基准不访问可选指数身份/行情，账户收益可独立保存和重载。

## 6. 参与模块当前状态

当前实现与三维验证只读[STATUS](../../STATUS.md)。前置证据见[TASK-H-01-001](../H/TASK-H-01-001.md)、[G2最终补证](../H/TASK-H-03-003.md)、[TASK-H-06-001](../H/TASK-H-06-001.md)及[TASK-H-07-001](../H/TASK-H-07-001.md)。启动先核验实际源码、迁移、未提交文件和报告，不凭历史通过认定当前全阶段通过。

## 7. 公共能力前置条件

复核CAP-01/02协议与持久化、CAP-03～05身份/受控数据、CAP-08日历、CAP-24展示和H已有统一核算/份额能力。检查[能力目录](../../../knowledge/capabilities/INDEX.md)与原测试，直接复用优先；不建立新通用平台。交易时点、行情/权益来源、份额前估值、对象隔离缺失时按契约拒绝，不制造有效事实。

## 8. 数据及接口契约

以[资金](../../../contracts/h-account-funds.md)、[快照](../../../contracts/h-account-snapshots.md)、[收益](../../../contracts/h-account-returns.md)及实际DTO/Pydantic为准。记录账户/事件/版本/业务日、Decimal金额与18位份额/净值、原快照ID/修订及收益ID。HTTP不接收浏览器指定的物理绑定或历史受信身份。源样本注明标的、日期、事件、价格口径与可见时点；不得将未知收益口径的指数称为正式基准。

## 9. 业务执行顺序

建户/初始资金→明确业务时点的入出金/前估值→预览及指定数量委托/冻结→适用日权益在先、到期成交/先卖后买→持仓/现金/费用核对→闭市日终主明细→收益及可选基准→整页重载按原ID对账SQL。随后显式更正快照，检查后续失效、旧收益STALE及新结果保留；查询不得隐式重算。

## 10. 模块职责及数据归属

H拥有账户、现金/份额事件、订单/成交、权益处理、持仓、原快照/指针及原收益。M/A仅提供数据/绑定，Python仅精确计算/读取；P理论状态和A分析结果不承载H原事实。复用算法不能共享日常/历史、不同账户或不同历史尝试的账务。

## 11. 业务状态及结果传递

核对委托受理、冻结、成交/拒绝/取消及失败诊断与原事件对应；目标数量不等于已成交。日终VALID/INVALIDATED/SUPERSEDED与收益CURRENT/STALE、收益/基准AVAILABLE/UNAVAILABLE分别判断。资金/快照/收益eventId同键原响应、异请求冲突；迟到响应和串户页面不得覆盖新选择。

## 12. 模块独立性保护

无P/S/B、无基准仍能建户、核算、日终及收益。普通HTTP拒绝历史/其他owner、跨账户原结果及伪造上下文。受控历史隔离仅复核已实现基础，不补后续阶段功能。缺必需日历/证券价格/权益证据时失败，不把缺失视为零价、无权益或零收益。

## 13. 正常业务场景

| 场景 | 独立预期及原事实 |
| --- | --- |
| 1000初始、买10股×10、收盘11 | 现金900、市值110、资产1010、份额1000、净值1.01、投资盈亏10；事件/订单/持仓/快照/收益/页面逐层对账 |
| 估值有效后入金101、再出金101 | 入金后资产1111、份额1100、净值仍1.01，出金反向恢复；另覆盖18位非整份额，不能浮点中转 |
| 费用/权益/清仓 | 默认零费和非零费用各自独立预期；分红不增份额，送转调整数量/成本；零持仓仍保留已实现/费用原事实，冻结包含在现金 |
| 基准 | 无配置可独立；已确认口径的隔离样本共同有效日期同起点，账户/基准收益和超额可复算；真实来源未知口径应明确比较不可用 |
| 修订/原读 | 旧快照及收益原值不变，源指针变化使旧分析STALE；显式新请求保存新结果，按原ID重载和SQL可追溯 |

## 14. 边界及失败场景

覆盖09:14/09:15、周末/闭市边界、日历缺日/前交易日链错误；缺价/停牌旧价/截断/重复冲突/权益可见性；超买超卖、零/不足1股数量、并发出金/委托/重复权益；Python不可用/超时/无效输出、同键重试/异参冲突、数据库中途失败。失败不留半笔资金/持仓/快照/收益。收益缺失/失效/非正分母断段、再入金新段不得跨接；基准错误/不足共同日期/未知口径不遮蔽账户有效结果。页面覆盖丢响应重试、账户切换及原结果标签与草稿日期分离。

## 15. 事务、幂等及数据一致性

以账户行锁、本地事务、唯一键和原响应验证，不以注解推定远程原子性。原流水/份额/订单/持仓一致；失败回滚不耗用可重试身份。快照主/明细同水位，修订链只追加，收益保存固定输入/结果；GET不访问行情/Python且不覆盖历史。按并发真实执行结果核对金额、冻结、份额及记录数。

## 16. 真实依赖验证方式

沿用`backend/.../PortfolioApiIntegrationTest.java`、`data-server/tests/portfolio_http_fixture.py`和`frontend/tests/account-gateway.browser.cjs`工具链，在隔离MySQL/Redis及本地真实HTTP/Chrome/Gateway运行；必要时扩充测试，不复制产品逻辑。环境权限按沙箱规则申请，不连接生产写库。来源样本沿G2真实Dataset/provider证据选定资产/日期复核，fixture仅用于确定性日期、异常及口径样例；报告逐项列真实服务、真实来源、种子与替身，不能混写通过。核验GitNexus MCP及单writer索引，用源码/测试补足图噪声和未跟踪漏报。

## 17. 集成验收标准

§13～15适用场景有实际命令/cwd/代码基线/环境、退出码及独立预期/原表/页面证据；共享H/P回归无未归因失败。依据项目task-review执行串行独立审查，重点核验账户事务、精度/净值/权益对账、对象隔离和阶段边界；不能由原开发自检冒充独立通过。若需新窗口，先task-closeout交接唯一写入权，再恢复本任务。按ROADMAP另判D2出口，阻塞未解除不得阶段通过。

生产BD-09缺seriesType/returnBasis时，按D2已定义的“口径不明比较不可用、账户收益独立”验收；可信口径样例只能证明算法，不能声称真实基准正式比较通过。完整M采集/A发布、全市场/live、生产IAM与后续阶段未执行范围明确保留，不擅自豁免D2必需的所选输入证据。

<a id="verification"></a>
## 18. 实际集成结果

2026-12-23执行，起始`master@367d72410d6daf4e6b18ca65ded80f0476ab85c4`，工作区干净；旧任务文件“待授权/未提交H-07”描述经实际Git核对已失时。沿现有G5计划执行，没有重做D2规划或扩建后续阶段。完整审查、依赖/替身和需求映射见[D2报告](../../../acceptance/h-d2-review.md)。

### 实际代码与复用

AccountServiceImpl注入已有AccountOrderMapper，在同一账户锁内补全PENDING委托停用守卫，沿用40901及原接口；无迁移、无新公共能力、无Python/前端生产代码变化。新增3项现有JUnit集成用例：同账户资金/分红送转/清仓/日终/收益/原读；已观测真实来源回放及除权日买入不获权益；待处理卖单停用拒绝/取消后可停用。可选`account.acceptance.output`导出经断言的原ID/结果与浏览器事实，不默认写仓库。

直接复用CAP-01/02工程、CAP-03/05身份、CAP-04受控Dataset、CAP-08日历及CAP-24展示、H原事务/份额/账务/快照/收益和现有Java/Python/Chrome工具链。新场景仅种数据和独立预期，不复制核算器；P理论状态、A app_result、M Registry不承载H事实。此次新增的是H-01守卫和验证证据，未把局部H核算升级为已完成跨S/B的通用平台。

### 本轮验证

| 层次 / cwd | 实际命令/环境 | 结果及边界 |
| --- | --- | --- |
| 原基线H/P完整回归 / backend | `mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest=PortfolioApiIntegrationTest,PortfolioWeightRulesTest,TradingDayWindowTest -Dsurefire.failIfNoSpecifiedTests=false test` | 65项=59集成+6规则，失败0/错误0/跳过0、退出0；11:12:08 +08:00结束；`/tmp/int002-baseline-java.log`。含真实Chrome/Gateway，未覆盖随后发现的卖单停用缺口 |
| 新增全生命周期/来源回放 / backend | 同Maven入口，`-Dtest=PortfolioApiIntegrationTest#accountD2*`（当时2项） | 2项通过，失败0/错误0/跳过0、退出0；`/tmp/int002-new-java.log`；默认供应商替身/真实观测回放与live分开 |
| 修复前复现 / backend | 同入口，`-Dtest=PortfolioApiIntegrationTest#accountD2PendingSellPreventsDisableUntilCancelled` | 1项失败/退出1：期望40901实际0；`/tmp/int002-status-before.log`，缺陷属原H-01实现，非环境归因 |
| 修复后H/P完整回归 / backend | 上述完整共享命令 | 68项=62集成+6规则，失败0/错误0/跳过0、退出0；2026-12-23 11:45:00 +08:00结束；`/tmp/int002-final-java.log`，包含新增3项及真实Chrome/Gateway。随后仅补可选证据导出，定向复跑单列 |
| 最终证据导出/定向复验 / backend | 同Maven入口，`-Dtest=PortfolioApiIntegrationTest#accountD2*+accountBrowserUsesGatewayAndReloadsOriginalLedger -Daccount.acceptance.output=/tmp/int002-evidence` | 4项通过，失败0/错误0/跳过0、退出0；11:48:09 +08:00结束；`/tmp/int002-evidence-java-final.log`。包含在68项场景内，不另算独立场景总数；[原ID及SQL/页面对账摘要](../../../acceptance/h-d2-reconciliation.json) |
| Python计算/契约回归 / data-server | `/home/deyam/anaconda3/envs/py311/bin/python -m unittest -v tests.test_account_returns tests.test_account_cash_flow tests.test_account_calculation tests.test_account_market tests.test_portfolio_valuation` | 36项OK、退出0；`/tmp/int002-python.log`。Python3.11.15；包括实际FastAPI TestClient，非全栈替代 |
| 真实来源只读 / data-server | `python tests/verify_h_sources.py --live --output /tmp/int002-source-sample.json`（同py311解释器） | 退出0；M绑定/生产reader及AccountMarketService/ts_provider实际读取；[脱敏证据](../../../acceptance/h-d2-source-sample.json)。7月16日参考8.89/收盘8.85；12月22日行情当前已补齐10.64；不修改生产库、不触发采集发布 |
| 前端构建 / frontend | `npm run build -- --outDir /tmp/int002-frontend-dist` | 退出0；`/tmp/int002-frontend-build.log`。保留已有deep选择器及包体积提示，不当完整类型/业务验收 |
| 静态 / 根 | `node --check frontend/tests/account-gateway.browser.cjs`、`git diff --check` | 退出0；最终链接/清单核验另见§21 |

真实集成环境沿现有一次性MySQL/Redis、Spring research生产服务、M元数据/A发布身份日历生产查询切片、FastAPI生产路由/SQL读取及Chrome→Vite→正式Gateway；仅监听回环临时端口。日历、身份、发布批次及常规价格/权益为隔离种子/供应商替身；单独live脚本只读选定600000.SH来源，回放不冒充整条实时来源HTTP链。工具：Java17.0.15、Maven3.9.15、Node22.22.2、Python3.11.15。沙箱初轮不能启动socket/隔离环境，Java未通过、Python TestClient未完成；随后获准沙箱外运行并以上述结果为准，不将首轮中断算通过。新增可选证据导出首轮4项中3通过、1错误（Map泛型辅助方法不匹配），已将helper参数修正为Map<?,?>并完整重跑4项通过，生产修复无再次变动；失败日志`/tmp/int002-evidence-java.log`保留归因为测试辅助代码。未安装新依赖或写生产业务库。

独立预期：1000初始买10×10、收盘11→现金900/市值110/资产1010/份额1000/净值1.01；101入/出金份额±100，不造收益。次日每股分红0.5、送转0.1，现金905/11股×10→资产1015；清仓后现金1015/市值0/份额1000，投资盈亏15=已实现10+分红5，区间收益1015/1010−1=`0.004950495049504950`。源表/资金事件/订单/零数量原持仓/快照/收益固定水位对账，原账户/快照/收益ID与已断言结果保留于[脱敏对账证据](../../../acceptance/h-d2-reconciliation.json)。关闭行情及A/Python后GET和同键重试保留原ID/值且provider调用不增加。来源回放：7月16日09:15买10股×8.89不获已有分红，收盘8.85，资产999.60/净值0.9996；次日卖出后盈亏−0.40/分红0，原值一致。

09:14/09:15/休市、非零费、先卖后买、超额/缺价/权益异常、同键并发/回滚、历史及跨户隔离、快照修订/收益STALE/断段/非整份额/可选基准沿共享回归实跑；不以单个全链例替代这些边界。浏览器含丢资金响应重试、账户切换迟到拒绝、委托/取消/日终/收益/修订及原ID重载，所得910→920及原净值/盈亏对SQL。

### 审查及阶段结论

实施窗口交付时：前序提交的独立审查发现停用缺陷，原基线结论FAILED；原窗口修复与测试属于开发自检，当时独立复审NOT_RUN，任务保持REVIEW。后续[TASK-REV-002](TASK-REV-002.md)在独立串行窗口通过复核与68项共享回归，最终D2适用出口PASSED，本任务DONE；本节上表仍为原实施窗口证据，REV-002本轮结果另见其任务及报告末节。H-01～07整模块仍PARTIAL。生产基准未知口径按既定BASIS_UNKNOWN分支验证，不要求擅补来源口径，也不称真实基准正式比较通过。完整M采集/A发布、生产IAM、全市场连续live及D3～D9未执行。

## 19. 发现的问题及责任归属

2026-12-23独立检查前序已提交实现发现：AccountServiceImpl.status仅检查ACTIVE现金预留，未检查PENDING委托；待处理卖单仅冻结股票数量，可能错误停用，违背概要§5.3.4.1.1.5。新增真实HTTP/SQL回归复现后在本任务授权范围修复H-01停用守卫，不改变接口或建设策略占用。修复由本窗口实施，最终独立复审须覆盖该增量，不能把本窗口自检冒充独立通过。

启动前复核[ISSUES](../../ISSUES.md)中ISSUE-005/011/012/016/018。缺陷归所属H模块或数据契约，不以集成私有实现绕开；新发现按已有问题优先合并，明确是否阻止本任务/阶段及解除条件。未发现的问题不预生成缺陷。

## 20. 相关知识更新

只按实际结果更新参与H模块、能力使用方、必要长期流程/契约、任务结果、STATUS对应维度和ISSUES。不重复维护模块状态，不修改正式设计或借验收扩建后续能力。

<a id="handoff"></a>
## 21. 任务收尾及交接

2026-12-23最终状态DONE：[TASK-REV-002](TASK-REV-002.md)接收唯一写入权，独立复核本轮停用修复/新增测试/来源及SQL/Chrome证据，独立复跑68项H/P共享Java、36项Python和前端构建通过，原REVIEW解除，ISSUE-024关闭。D2明示适用出口PASSED，H-01～07完整模块仍PARTIAL；策略/真实历史使用方/P派生/风险归因/多账户功能按后续阶段归属。

原实施窗口的失败复现、自检及环境/helper失败保留于§18，不改写为独立通过；修复后独立结论及未提交源码/测试指纹见[D2报告末节](../../../acceptance/h-d2-review.md)，独立新ID/值追加在[对账摘要independentReview](../../../acceptance/h-d2-reconciliation.json)，原INT-002来源和对账数据保留。模块/能力/流程知识、资金契约、STATUS/CURRENT/ISSUES已按最终结果同步；完整M采集/A发布、全市场live、生产IAM和真实基准口径未验边界仍保留。

### 当前恢复检查点

- 本任务交付及D2出口工作已完成，没有本任务待返工事项。下一建议[TASK-KNW-004](../../plans/TASK-KNW-004.md)仅PLANNED、未启动；TASK-P-01-001继续PAUSED，TASK-REV-001未启动。
- 基线仍为master@367d72410d6daf4e6b18ca65ded80f0476ab85c4加原INT-002与REV-002工作区，全部未暂存/提交/推送；保护AccountServiceImpl、既有JUnit、契约、模块/流程/能力知识、来源/对账/审查证据及开发管理，不reset/clean。
- 原实施窗口最后增量索引失败（退出1，incremental-in-progress），当时15文件/34符号/0流程/low不采纳；随后完整重建成功，原最终15文件/42符号/4流程/medium。REV-002再次遇到增量current但UID异常，已仅完整重建派生图并核验status方法/控制边，最终15文件/45符号/4流程/medium；详情见REV-002交接，图空边/跨语言/截断/MCP关闭限制继续归ISSUE-018。
- 最后仅文档和验收摘要变化，未再次修改生产/测试代码。原窗口及复审窗口所有测试/构建/索引和自建隔离服务均已结束，未停止已有项目进程；CURRENT指向最终交接，不需要聊天恢复。
