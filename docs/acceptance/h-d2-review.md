# D2独立账户审查与集成证据

日期：2026-12-23（Asia/Shanghai）。任务：[TASK-INT-002](../development/tasks/integration/TASK-INT-002.md)及串行独立复审[TASK-REV-002](../development/tasks/integration/TASK-REV-002.md)。生产代码基线：`master@367d72410d6daf4e6b18ca65ded80f0476ab85c4`加INT-002未提交修复。**最终独立复审PASSED，D2明示适用范围出口通过**，H整模块仍PARTIAL。原基线FAILED及实施窗口修复自检保留于下文，最终独立结论见末节；不能将历史失败或自检混写为独立通过。

## INT-002实施窗口的范围与独立性（历史证据）

本窗口接收前序G1～G4窗口已提交成果，按project-start、task-development及task-review重新检查实际实现、正式需求和测试，不继承前序自评为验收结论。审查对象是上述基线的H生产实现；发现缺陷后按本轮授权修复AccountServiceImpl.status，本窗口新增测试、来源证据及修复均单独自检，不称为对自身修改的独立审查。审查与实施不并行写仓库，无其他开发任务启动。

只适用[ROADMAP D2](../development/ROADMAP.md)和[有效D2计划](../development/plans/TASK-KNW-003.md)：DAILY/CUSTOM、股票与现金、个人部署边界；HISTORICAL仅受控初始化及隔离。分红、送股、转增依[H范围决定](../decisions/2026-12-22-h-corporate-actions.md)，独立拆股排除。策略绑定/更换、H-09、B/Runner、P派生视图、风险/归因/H-08不属于本次出口。

## 实现及契约核验

| 对象 | 实际核查及行为 | 运行证据入口 |
| --- | --- | --- |
| H-01/02身份与资金 | AccountServiceImpl按部署owner+DAILY/CUSTOM守卫；历史身份只接受进程内task/attempt/业务时点。AccountMapper.lockById使用FOR UPDATE，创建/事件/预留有数据库唯一键；流水保存原响应，资金和份额同事务提交。未选基准可不调用可选身份查询 | accountCashFlowsAreAtomicIdempotentAndReconciled、concurrentAccountWithdrawalsAndRepeatedEventsAreSafe、accountIdentityStatusBenchmarkAndHistoricalIsolation、accountDatabaseFailuresRollbackEveryFactAndCanRetry |
| H-03交易 | AccountOrderServiceImpl先同步再锁内复核版本/预览指纹；指定数量、正整股买入/可小数卖出，冻结/释放、全量成交、同批先卖后买。定时任务经TransactionTemplate逐账户调用事务，不把自调用注解当事务保证 | accountOrderWindowUsesCutoverEndpointAndPublishedHolidayCalendar、accountSameDaySellFundsLaterBuyAfterCutover、accountOrderRejectsStaleVersionAfterSynchronizingDueOrders、accountTradeSettlementAndPositionsPersistOneAtomicResult |
| H-04/05权益与成本 | applyActions在到期交易前处理昨日已有持仓；sourceKey唯一及原输入冲突检查。Python Decimal处理每股分红、送转数量/平均成本；费用进入成本或已实现，不改资金份额。AccountMarketService使用受控Dataset及provider，缺价、截断、重复/参考价冲突及不可见公告拒绝 | accountCorporateActionsPrecedeSellAndCashFlowUsesTotalAssets、accountNonzeroFeeFlowsThroughCashAndPositionLedger；Python account_calculation/account_market用例；G5全生命周期与来源回放 |
| H-06原快照 | AccountSnapshotServiceImpl在同账户锁内核对资金、同步证券后固定Basis及主/明细/指针/请求；日期闭市、无未来状态、失效前序守卫。correct保留原Basis并追加修订；权益输入变化禁止用价格修订掩盖账务变化。GET仅本域原表 | accountSnapshotsPersistConsistentOriginalsAndReplayWithoutMarket、accountSnapshotsRevisionsInvalidateAndRestoreFollowingDates、accountSnapshotsSqlFailuresRollBackWholeRevisionAndSecurities |
| H-07原收益 | AccountReturnInputs从原快照及资金resultJson.version固定水位，BigDecimal树解析保留18位；Python复核原事件链、份额计划及盈亏构成，缺失/非正分母/新段断开。AccountReturnServiceImpl同账户锁固定输入和原结果，指针或基准变化只标STALE，原值不覆盖 | accountReturnsOriginalSharesCashFlowsAndOriginalReads、accountReturnsIdempotencyConcurrentRequestsAndFailuresAreAtomic、accountReturnsPreservesFractionalOriginalShares、accountReturnsMissingDatesAndNewSegmentsNeverConnect |
| 基准 | 不配置时零可选来源调用；配置后逐日检重和口径校验，只对可信且一致的series_type/return_basis共同有效日期比较。生产BD-09无口径则BASIS_UNKNOWN，账户自身收益继续有效 | accountReturnsBenchmarkUnknownConfirmedMissingAndDuplicateAreSeparated；已确认口径仅隔离fixture，不冒报真实基准正式比较 |
| 前端/Gateway | AccountPage、AccountSecurities、AccountSnapshots及AccountReturns走所属API；只将绘图坐标转Number。账户切换generation/serial拒绝迟到回写；丢响应通过原eventId重试；原结果日期标签不随草稿输入变化 | accountBrowserUsesGatewayAndReloadsOriginalLedger，真实Chrome→Vite→Gateway→research→Python/SQL；含整页重载、冻结取消、收益/修订/STALE及串户拒绝 |

规则依据：[需求V1.0](../baseline/planned/投资研究与管理需求规格说明书_V1.0.md) §12.5～12.8、§14.8～14.12适用部分；[概要V1.0](../baseline/planned/投资研究与管理概要设计说明_V1.0.md) §6.8/6.9；[资金](../contracts/h-account-funds.md)、[快照](../contracts/h-account-snapshots.md)、[收益](../contracts/h-account-returns.md)契约。核对ARCH-001～008、API-002/005～009、JAVA-003～009、DB精度/事务及TEST-001～010；不将旧规范中“research仅骨架”当当前事实。

复用判断：CAP-01/02工程、CAP-03/05身份、CAP-04受控Dataset、CAP-08日历及CAP-24展示直接复用；此次直接复用H已有事务/份额/原账/行情/日终/收益服务和既有集成工具链，不新增计算核算器、公共能力或接口。P理论状态、A app_result、M Registry不承载H账本。生产各域通过既有client读M/A，测试种子写入仅一次性隔离schema。

## 来源与替身边界

[本轮来源样本](h-d2-source-sample.json)由现有verify_h_sources.py显式`--live`读取：M绑定及生产DatasetReadService、AccountMarketService和既有ts_provider未被替换，数据库只SELECT、无采集/发布/账务写入。保留600000.SH选定日期和原字段，不输出连接凭据。7月16日参考价8.89、估值8.85；本轮12月22日实际已补价，10.64可用，不能继承旧缺价判断。

Java集成使用真实Spring research、Gateway、M元数据/A发布查询切片、Python FastAPI/计算/受控SQL、一次性MySQL/Redis及Chrome；日历、主数据发布批次、常规行情和供应商事件为隔离种子/替身。新增来源回放把上述真实读取的7月原行/事件放入隔离库重放，仍标“已观测来源回放”，不称实时供应商→整条HTTP链。完整M采集/A发布、生产IAM、全市场/live连续运行、生产真实基准正式比较未执行。

## 本轮运行结果

环境：Java17.0.15/Maven3.9.15、Node22.22.2、已有py311 Python3.11.15。命令全参数及cwd见[原任务§18](../development/tasks/integration/TASK-INT-002.md#verification)，以下仅摘要本轮实际运行。

| 级别及场景 | 命令入口 | 本轮结果 |
| --- | --- | --- |
| 原基线共享H/P及Chrome | backend：Maven PortfolioApiIntegrationTest,PortfolioWeightRulesTest,TradingDayWindowTest | 65项通过、退出0；11:12:08 +08:00；不证明未覆盖的停用卖单正确 |
| 新增全链/观测来源回放 | 同入口，PortfolioApiIntegrationTest#accountD2*（当时2项） | 2项通过，退出0 |
| 修复前缺陷回归 | 同入口，#accountD2PendingSellPreventsDisableUntilCancelled | 1项失败、退出1，期望40901实际0，证实原缺陷 |
| 修复后共享H/P及Chrome | 完整共享Maven入口 | 68项（62集成+6规则），失败0/错误0/跳过0、退出0；11:45:00 +08:00结束；/tmp/int002-final-java.log及surefire报告；本窗口修复部分属于自检 |
| 最终证据导出与定向复验 | backend：#accountD2*+accountBrowserUsesGatewayAndReloadsOriginalLedger，-Daccount.acceptance.output=/tmp/int002-evidence | 4项通过、退出0，11:48:09 +08:00；这些场景已包含在68项中，不重复相加；[原ID/值对账摘要](h-d2-reconciliation.json) |
| Python计算/契约及P回归 | data-server：py311 -m unittest，account_returns/cash_flow/calculation/market及portfolio_valuation | 36项OK，退出0；/tmp/int002-python.log |
| 真实来源只读 | data-server：py311 tests/verify_h_sources.py --live --output /tmp/int002-source-sample.json | 退出0；样本保留于h-d2-source-sample.json，不写生产业务库 |
| 前端构建 | frontend：npm run build -- --outDir /tmp/int002-frontend-dist | 退出0，保留既有deep选择器和包体积提示；非完整类型检查 |

证据导出首轮4项中3通过、1错误，原因是新增测试helper的Map泛型不匹配；修正为Map<?,?>后完整4项重跑通过。此错误归属测试辅助代码，未隐去，生产修复没有再次变化。

合成权益闭环：1000买10×10、收盘11得资产1010/份额1000/净值1.01；101入/出份额±100。次日每股分红0.5及送转0.1→现金905/11股×10=1015/净值1.015，清仓仍保留已实现10、分红5、投资盈亏15。区间1015/1010−1=`0.004950495049504950`，对账差0。真实观测回放：除权日买10×8.89不获昨日权益，现金911.10，收盘市值88.50/资产999.60；次日清仓已实现−0.40/分红0/净值0.9996，区间收益0。

Chrome→Gateway→H/Python→SQL重载原事实：资产910/份额900/净值1.011111111111111111/盈亏10，更正原快照后920/净值1.022222222222222222/盈亏20；旧收益保留910且STALE，新收益另存。日历/行情仍为种子，来源真实读取另行记录。资金、订单、持仓、原快照/收益各层对账，GET及同键重试不再取市场数据。

## 发现及出口判断

发现H-01停用守卫遗漏（HIGH，阻止D2最终通过）：原AccountServiceImpl.status只核验ACTIVE现金预留，PENDING卖单只冻结股票数量因此绕过；违背概要§5.3.4.1.1.5。新增accountD2PendingSellPreventsDisableUntilCancelled通过真实HTTP复现，修复前期望40901、实际0，1项失败/退出1。修复直接注入已有AccountOrderMapper，在账户锁内检查本户PENDING订单，沿用40901；公共接口、迁移及其他业务规则不变。最后共享回归验证后，仍需独立复审修复及本轮集成证据，原任务保留REVIEW，不把缺陷自修升级为独立通过。

未识别需要扩大阶段或改变正式设计的事项。全局来源/IAM/后续历史使用方限制按ISSUE-005/011/012/018保留，不作为已验收的能力。D2最终出口待独立复审，H整模块保持PARTIAL，不因局部任务或所选数据通过而整体完成。

最终图谱与文件核验：Docker仅重建派生索引恢复成功，status同HEAD、runner/contentDrift=current且无不完整标记，最终detect_changes为15文件/42符号/4流程/medium；索引增量失败和不可信零流程结果如实见原任务§21。Git diff --check、JSON解析及338个本地链接核验通过；15份已跟踪修改/5份新增均未暂存提交，新增未被忽略。测试和自建服务均已结束，独立复审门槛未豁免。

## TASK-REV-002独立复审及最终出口

新窗口按明确授权接收同一工作区，保护15份已跟踪修改和5份新增，核对完整diff、全部新增文件、正式D2范围及现有计划。复审窗口没有修改生产代码或测试；重新核验原修复、独立预期与原始证据，独立运行共享回归。以下结论只覆盖本节指明的工作区版本。

| 被审查文件 | SHA-256（用于固定未提交基线） |
| --- | --- |
| AccountServiceImpl.java | `898ea057cfcb4a3862e6ccbe8529e0784c125641ebc0fc575f56a562ea4ba5cf` |
| PortfolioApiIntegrationTest.java | `73f8ae09cb7e8dcc4755afb4b958416039f1effc9dca5a9802b07e695d5ccb8e` |
| h-d2-source-sample.json | `eb145b75ef66827d96fbf710722931d9759ddd2cffac85cf1b6d4bb4c9d6d601` |

复审发现：**无新增业务缺陷或阻塞项**。AccountServiceImpl.status在:216取得本户行锁、:226筛选本户PENDING、:228抛40901，:230以后才更新状态和version；ACTIVE预留守卫仍在。submit/cancel/synchronize使用相同AccountMapper.lockById与事务，不能在停用校验间插入新委托。AccountOrderMapper无反向Service依赖，ObjectProvider原注入模式保留，未发现手工构造器调用遗漏。检查Controller、OrderService、SnapshotService及共享接口使用方，未改HTTP签名/迁移/资金份额/成交成本或原收益算法。

卖单回归真实HTTP返回40901，账户View（包括version和冻结）不变，可卖数量仍5；取消释放后按最新版本停用成功，对账一致。原FAILED记录保留，ISSUE-024因此经独立复审关闭。直接复用CAP-01/02、03～05、08、24和现有H账本/计算/测试工具链，无新增CAP；H-01/02知识中仍写“G2尚未接入委托守卫/取消成交”的失时描述同步纠正。

| 独立复跑 / cwd | 实际结果 |
| --- | --- |
| 共享Maven / backend | `mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest=PortfolioApiIntegrationTest,PortfolioWeightRulesTest,TradingDayWindowTest -Dsurefire.failIfNoSpecifiedTests=false -Daccount.acceptance.output=/tmp/rev002-evidence test`；68项=62集成+6规则，失败0/错误0/跳过0，退出0，12:08:17+08:00结束；含H/P真实Chrome/Gateway及所有accountD2*，日志`/tmp/rev002-java-final.log` |
| Python / data-server | `/home/deyam/anaconda3/envs/py311/bin/python -m unittest -v tests.test_account_returns tests.test_account_cash_flow tests.test_account_calculation tests.test_account_market tests.test_portfolio_valuation`；36项OK，退出0，日志`/tmp/rev002-python-final.log` |
| 前端 / frontend | `npm run build -- --outDir /tmp/rev002-frontend-dist`；退出0，已有deep选择器及包体积提示；日志`/tmp/rev002-frontend.log`，非完整类型检查 |
| 静态 / 根 | 浏览器脚本`node --check`、`git diff --check`、JSON解析及本次成果本地链接/清单核验通过 |

环境沿Java17.0.15/Maven3.9.15、Node22.22.2和py311 Python3.11.15。Java沙箱首轮socket被禁止而初始化失败（退出1），Python沙箱首轮TestClient挂起后结束（退出143，未完成）；取得环境执行权限后以上复跑通过，未隐藏失败。真实服务和替身边界同前述表；本轮无live访问或生产写入，真实来源只读证据是INT-002已留存样本，其哈希如上；本轮重新执行的是OBSERVED_REPLAY。

从本轮断言后导出独立原ID和精确结果到[对账摘要independentReview](h-d2-reconciliation.json)：生命周期1010→1015、原份额1000、已实现10/分红5、区间`0.004950495049504950`；观测来源回放资产999.60/净值0.9996/已实现−0.40/分红0；Chrome的旧收益910保留且STALE，新收益920另存，原净值/盈亏对SQL。新ID与原INT-002证据分列，不依赖/tmp日志永久存在。

GitNexus：启动MCP context/detect_changes可用，explain本文件0发现不作安全证明。增量刷新退出0且CLI current，但随后方法UID出现空字节、精确方法not found及MCP transport closed；不采信异常结果。完整重建派生图`analyze --index-only --pdg --force`退出0后，status同HEAD、runner=current、无incompleteReasons；50502节点/109977边/1107流程。重建后status的直接消费者为AccountController.status，impact LOW但lower-bound（7处接收者调用遗漏和DI边界）；AccountService接口5个直接依赖均已源码补核。MCP连接关闭后用Docker CLI锚定本文件215～235行CDG查询得到7条控制边，确认PENDING真分支抛错、假分支才更新/返回。最终detect_changes为15个已跟踪文件/45符号/4流程/medium，新增文件另核验，图跨语言/截断限制归ISSUE-018保留。收尾仅文档漂移，不反复重建源码图。

最终范围判断：ROADMAP及有效D2计划的G1～G5适用功能已交付，所选数据来源证据、真实依赖集成、同账户原账/权益/清仓/日终/收益/原读及必要独立审查均有证据，**D2出口PASSED；TASK-REV-002与TASK-INT-002为DONE**。生产BD-09未知口径按既定“比较不可用、账户收益独立”分支通过；不冒报真实基准正式比较。H-01～07整模块仍PARTIAL，后续策略/真实历史使用方/P派生/风险归因/H-08按原阶段归属，完整M采集/A发布、生产IAM和全市场连续live未验证，不关闭对应全局问题。

下一建议[TASK-KNW-004](../development/plans/TASK-KNW-004.md)仅PLANNED：D3策略配置与固定版本任务规划，未启动。本次全部成果未暂存/提交/推送，保留原INT-002生产及测试增量；CURRENT为唯一交接指针。所有本次测试、构建、索引及自建隔离服务已结束，未停止原有项目服务。

最终成果自检（仓库根，2026-12-23）：15份已跟踪修改、6份新增（原5份加KNW-004），暂存0；363个Markdown本地目标存在，2份JSON可解析，新增6份均未被忽略，三个基线文件SHA-256保持不变。surefire XML重新读取为62+3+3项、失败/错误/跳过均0，`git diff --check`退出0。进程核验本次Java/Python/临时MySQL/Redis、浏览器/构建与索引写入均结束；原项目MySQL/Redis/Java/Python及已有Chrome保留。最终索引同HEAD、runner=current、无incompleteReasons，漂移只列收尾docs文件；不因文档漂移重建源码图。
