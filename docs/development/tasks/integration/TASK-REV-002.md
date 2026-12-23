# TASK-REV-002 D2修复增量独立复审与阶段出口确认

## 1. 审查任务基本信息

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-002 / REVIEW / DONE；2026-12-23独立复审PASSED，D2适用阶段出口通过 |
| 域 / 阶段 | H-01～H-07的D2适用范围；不包括完整H模块或D3～D9 |
| 实施任务 | [TASK-INT-002](TASK-INT-002.md)；本次独立复审解除其修复等待条件并完成最终出口收尾 |
| 授权 / 独立性 | 2026-12-23用户授权；接收INT-002串行交接，执行project-start、task-development分析/复用/自检、task-review及task-closeout。无提交/推送或生产写入授权 |

## 2. 审查对象及范围

重点复核AccountServiceImpl.status在账户锁内拒绝PENDING卖单停用、取消后允许停用的修复，构造注入兼容性、账户事务/版本及买单/历史身份回归；审核新增D2全生命周期、已观测来源回放、原事实SQL/Chrome证据。检查前序已提交实现独立审查与本轮修复自检的证据区分。只做审查和必要复跑，不启动策略业务。

## 3. 审查依据

[ROADMAP D2](../../ROADMAP.md)、[有效D2计划§5/8](../../plans/TASK-KNW-003.md)、[需求V1.0](../../../baseline/planned/投资研究与管理需求规格说明书_V1.0.md) §14.8～14.12适用范围、[概要V1.0](../../../baseline/planned/投资研究与管理概要设计说明_V1.0.md) §5.3.4.1.1.5及§6.8/6.9、[H公司行为范围决定](../../../decisions/2026-12-22-h-corporate-actions.md)，适用ARCH/API/JAVA/DB/TEST/GIT规范。

## 4. 被审查代码及知识基线

实际起止基线`master@367d72410d6daf4e6b18ca65ded80f0476ab85c4`加TASK-INT-002未提交成果（15个已跟踪修改、5个新增文件），无暂存差异。本次完整保护这些成果，没有修改业务代码或测试；按有效计划审查既有9行生产增量及192行测试增量，不为审查重复建设功能。生产增量限AccountServiceImpl注入已有AccountOrderMapper及停用守卫，接口/迁移无变化。独立复审、被审查源码/测试/来源文件指纹及原ID见[报告末节](../../../acceptance/h-d2-review.md)、[对账摘要independentReview](../../../acceptance/h-d2-reconciliation.json)。

## 5. 业务需求覆盖

核对D2建户/初始资金/出入金/份额、指定数量成交/先权益后交易/先卖后买/冻结释放、平均成本/费用/清仓、日终/修订/收益与可选基准不可用。H-01策略绑定/切换、H-09、P账户派生、B真实历史运行、风险/归因/H-08均按原阶段归属保留。

## 6. 模块职责及独立性

H拥有原账/订单/持仓/快照/收益；M/A只读供数，Python纯计算/受控读取。无P/S/B对象、无基准成立；缺必要证据拒绝。受控历史身份仅检验已有隔离，不能为测试放开历史HTTP或新增B私有账本。

## 7. 架构及代码规范符合性

确认局部修复保持Controller→Service→Mapper及Java/Python边界；AccountOrderMapper无反向业务Service依赖，不引入新循环、基础设施或无关重构。默认不修改业务代码，发现需返工则记录并串行恢复原任务。

## 8. 公共能力复用

复核CAP-01/02、03～05、08、24和既有H原账/份额/日终/收益及集成工具链的直接复用；不重复建设计算器，不将P理论状态/A结果作为H账本，不为后续场景预建通用平台。

## 9. 接口及数据契约

沿[资金](../../../contracts/h-account-funds.md)、[快照](../../../contracts/h-account-snapshots.md)、[收益](../../../contracts/h-account-returns.md)。停用拒绝仍40901，version和流水不变；金额2位、数量/份额/净值18位精确字符串，业务日与审计时间不混用。真实BD-09口径未知时比较不可用，不能以fixture证明真实基准正式比较。

## 10. 状态、版本及事务

检查停用与提交/取消/到期成交共用账户行锁及本地事务，所有PENDING委托均阻止停用，账户外订单不误阻本户；原事件同键重放/异参冲突、失败可重试和快照/收益原读均保留。SQL并发及失败结果以实际执行为准。

## 11. 数据一致性及计算正确性

复查独立算例：1000买10×10、收盘11→资产1010/净值1.01；入/出101份额±100。分红0.5/股+送转0.1后现金905/11股×10=1015，清仓后资产1015、已实现10+分红5、原份额1000；区间1015/1010−1=`0.004950495049504950`。真实来源回放除权日买入不获已有权益，成本88.90、期末资产999.60、盈亏−0.40。不得使用待测算法计算预期。

## 12. 安全及运行隔离

个人owner及日常/历史/跨户/跨attempt守卫有范围限定，非多用户IAM。复跑只用一次性MySQL/Redis/回环HTTP/Chrome，不连接生产写库或触发采集发布。只读live来源需按当前环境授权，不能默认读取额外数据或输出凭据。

## 13. 测试及验证证据

2026-12-23（Asia/Shanghai）在上述基线独立复跑；环境Java17.0.15、Maven3.9.15、Node22.22.2、已有py311 Python3.11.15，未安装依赖。命令均沿既有工具链。

| cwd / 级别 | 实际命令 | 结果与限制 |
| --- | --- | --- |
| backend / H/P真实共享集成、规则及Chrome | `mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest=PortfolioApiIntegrationTest,PortfolioWeightRulesTest,TradingDayWindowTest -Dsurefire.failIfNoSpecifiedTests=false -Daccount.acceptance.output=/tmp/rev002-evidence test` | 68项=62集成+6规则，失败0/错误0/跳过0，退出0；12:08:17+08:00结束，`/tmp/rev002-java-final.log`及surefire XML。包含全部accountD2*、H/P真实Chrome/Gateway、身份/版本/并发/回滚/费用/修订/收益等，无另加重复计数 |
| data-server / 计算、HTTP契约及P回归 | `/home/deyam/anaconda3/envs/py311/bin/python -m unittest -v tests.test_account_returns tests.test_account_cash_flow tests.test_account_calculation tests.test_account_market tests.test_portfolio_valuation` | 36项OK，退出0；`/tmp/rev002-python-final.log`，含FastAPI TestClient，不替代Java全栈 |
| frontend / 构建 | `npm run build -- --outDir /tmp/rev002-frontend-dist` | 退出0，`/tmp/rev002-frontend.log`；已有deep选择器/包体积提示，非完整类型检查 |
| 根 / 静态与成果 | `node --check frontend/tests/account-gateway.browser.cjs`、`git diff --check`及JSON/本地链接/清单核验 | 退出0；最终文件/进程核验见本文件交接及报告 |

Java沙箱首轮退出1：socket被禁止，集成类初始化错误，不能视为业务断言通过；6项规则通过也不掩盖该失败。Python沙箱首轮在TestClient挂起，经确认结束本次进程，退出143、未完成。申请允许回环服务的执行权限后，以上完整复跑通过。两轮均只用一次性MySQL/Redis、回环Spring/M/A查询切片/Python及Chrome，无生产写入。没有本轮live请求；复核INT-002已保留的真实只读样本，并独立执行OBSERVED_REPLAY，不将回放称为新的live核验。

## 14. 已有功能影响及回归

核对原任务最终H/P共享回归、Python计算/契约及前端构建；重点AccountService调用方、AccountController启停和资金/证券/快照协作，GitNexus图误连/空边以源码及实际调用补核。无证据不升级全模块状态。

## 15. 知识成果完整性

核对H-01停用说明、资金契约、H业务流程/受影响模块及STATUS/CURRENT/ISSUES、TASK-INT-002待审状态与实际结果一致；临时日志不作为唯一长期依据。新增成果应未忽略，未提交与既有基线准确。

## 16. 审查发现及严重程度

没有新增业务缺陷或阻塞发现。ISSUE-024修复在AccountServiceImpl.java:216锁定本户，:226按account_id与PENDING筛选，:228拒绝，:230以后才更新状态/版本；原失败回归本轮通过。提交/取消/到期同步共同取得AccountMapper.lockById，Mapper注入不构成反向Service循环；无手工构造器调用遗漏。Controller、OrderService、SnapshotService及接口消费者已检查，真实共享Spring回归验证注入兼容。拒绝时AccountView（含version/冻结）不变、可卖数量仍5；取消释放后按最新版本停用成功并对账一致。

来源/回放/隔离种子已分列；原生命周期与浏览器新ID及金额独立导出。H-01/02原G1知识中仍写“G2尚未接委托守卫/取消成交”的失时说明已按实际实现纠正，不涉及业务修复或正式范围变化。

## 17. 需要修复的事项

本轮无需业务返工；ISSUE-024经独立验证关闭，TASK-INT-002解除REVIEW并完成出口收尾。GitNexus工具限制继续归ISSUE-018，不当业务缺陷或安全证明。

## 18. 需要人工确认的事项

当前没有新增业务设计确认项。生产基准口径、全局IAM及后续业务能力沿ISSUES保留；不能借本任务擅自豁免D2必要验证或扩建D3～D9。

## 19. 审查结论

**PASSED / 本地复审READY**。INT-002停用守卫修复、测试与集成证据通过独立复核；按ROADMAP及有效D2计划逐项检查，D2的日常自定义账户适用功能、统一受控历史身份基础、所选数据证据、必要真实集成和业务验收出口通过，TASK-REV-002与TASK-INT-002均DONE。无阻止D3规划的D2问题。

该结论不表示H-01～07完整模块完成：策略绑定/切换与H-09（D4/D7）、真实S/B历史使用方（D4/D6）、P派生（D7）、风险/归因/H-08（D6/D8）仍待后续。完整M采集/A发布、全市场连续live、生产IAM及生产真实基准正式比较未验证；未知基准口径按D2已有不可用分支验收，不以fixture代替真实基准比较。STATUS保留模块PARTIAL，单列本次阶段PASSED。

## 20. 后续处理建议及交接

建议下一项[TASK-KNW-004 D3策略配置与固定版本任务规划](../../plans/TASK-KNW-004.md)，已创建PLANNED，未启动。先明确D3的受信实现→模板→固定策略发布依赖及首个开发任务，不直接预建Runner或业务代码；其余任务不自动恢复。不暂存/提交/推送。

### 当前恢复检查点

已完成复审、独立共享复跑、复用判断、D2出口核验及知识/STATUS/CURRENT/ISSUES收尾，无本任务剩余业务工作。原INT-002全部成果和本轮文档/证据均未暂存、提交或推送；基线同§4，不reset/clean。新增D3规划文件仅建议，不代表已做D3代码调查或开发。

GitNexus：MCP启动list_repos/context/detect_changes/explain可用；首次增量刷新退出0且status=current，但方法UID出现空字节、精确方法not found，后续MCP transport closed，不采信这批异常查询。单writer `gitnexus-docker analyze --index-only --pdg --force`退出0完整重建；同HEAD、runner=current、无incompleteReasons，50502节点/109977边/1107流程。重建后精确status impact有AccountController.status直接依赖（LOW但lower-bound，7个接收者调用遗漏及DI边界）；AccountService接口5个直接依赖已用源码补核。CLI锚定本文件215～235行CDG返回7条控制边，证明PENDING谓词真分支throw，假分支才更新状态/返回。MCP explain本文件0发现只作辅助，不表示不存在安全问题。完整图detect_changes为15个已跟踪文件/45符号/4流程/medium，未跟踪文档直接核验；原图跨语言、入口/分支截断限制保留。之后仅文档/验收摘要变化，最终漂移不当源码变化。

所有测试、构建、索引写入及自建隔离服务已结束；未停止已有项目进程。最终15份已跟踪修改/6份新增、暂存0；363个本地链接和2份JSON核验通过，新增均未忽略，三个源码/测试/来源文件指纹不变，surefire XML核对68项零失败/错误/跳过。最终CLI status同HEAD、runner=current且无不完整标记，漂移仅docs。完整清单/进程核验结果见[D2报告末节](../../../acceptance/h-d2-review.md)。下一窗口依据CURRENT及建议TASK等待明确授权，不需要历史聊天恢复。
