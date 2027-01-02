# 日终资产与收益改造：开发验证记录

日期：2027-01-02（Asia/Shanghai）。基线：`master@ef90b4733084d0708d5de7046c6a978101be68a7`及本次未提交工作区。此文件记录开发验证，不代表生产部署、独立审查或真实行情业务验收。

## 实现范围

- P独立组合、H日常账户按交易日维护资产与净值，统一包含首日收益。
- 上海时间17:30为默认截止；截止前操作计当日，截止及以后计下一交易日。账务依据和截止时间持久保存，行情延迟及重试不改变归属。
- H日终按固定截止、推进证券并冻结账务、取价并发布结果分段提交；每日唯一键及账户锁去重。缺行情按顺序恢复，现金账户、停用账户及暂停策略继续维护。
- 查询与保存报告分开；账户组合净值及同日汇总直接读取每日维护结果。页面保存时由服务端重算并核对查询结果，变化则要求重新查询。
- 保留列表、详情和Tab组织，删除正常页面的手动生成入口及被替代代码。不迁移已有业务数据，不新增兼容版本。V28只在隔离测试库执行。

## 环境与命令

Python使用现有`/home/deyam/anaconda3/envs/py311/bin/python`；Java使用仓库Maven/JUnit，前端使用现有Node、Vite和Chrome。集成测试在临时MySQL库、Redis实例和随机HTTP端口运行，Java→Python、Gateway→HTTP和浏览器链路真实运行；行情与公司行为采用受控夹具，未调用付费行情源。

`data-server`目录：

```sh
timeout 90 /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest \
  tests.test_account_returns tests.test_account_analysis \
  tests.test_portfolio_performance tests.test_backtest_analysis \
  tests.test_account_cash_flow tests.test_portfolio_valuation
```

65项通过，退出码0；会话日志`/tmp/daily-python3.log`。

`frontend`目录：

```sh
npm run build
node --test tests/account-runtime.test.cjs tests/account-workspace.browser.cjs tests/portfolio-valuation.browser.cjs
```

构建通过，退出码0；前端逻辑及浏览器共6项通过，退出码0。构建不等于全项目TypeScript类型检查。会话日志`/tmp/daily-final-build.log`、`/tmp/daily-final-browser.log`。

概览移除“已保存”误导性文案后，再次构建通过，退出码0（`/tmp/daily-overview-build.log`）；定向运行`node --test tests/account-workspace.browser.cjs`，1项通过，退出码0（`/tmp/daily-overview-browser.log`）。其余前端业务代码未再变化。

`backend`目录，以下各批均使用：

```sh
mvn -o -pl invest-research/invest-research-server -am test \
  '-Dtest=<下表选择器>' -Dsurefire.failIfNoSpecifiedTests=false
```

| 选择器 | 结果与证据 |
| --- | --- |
| `PortfolioApiIntegrationTest#daily*` | 最初6项通过，退出码0，`/tmp/daily-final-integration.log` |
| `PortfolioApiIntegrationTest#accountSnapshots*+accountReturns*+h08*+accountD2*+daily*+p06PerformanceThroughGatewayBrowserAndOriginalReload+calculatesAndReadsPersistedSnapshotThroughGatewayInRealBrowser+accountBrowserUsesGatewayAndReloadsOriginalLedger` | 32项中27项通过、5项失败、0错误，退出码1，`/tmp/daily-final-regression2.log` |
| `PortfolioApiIntegrationTest#accountSnapshotsConcurrentRequestsAndCashFlowsSerialize+accountD2FullLifecycleReconcilesActionsLiquidationSnapshotsAndReturns+p06PerformanceThroughGatewayBrowserAndOriginalReload+h08AnalysisAndSummaryThroughGatewayBrowserAndOriginalReload+accountBrowserUsesGatewayAndReloadsOriginalLedger` | 定向复验5项中4项通过；只剩账户浏览器测试入口刷新后丢失内存路由，退出码1，`/tmp/daily-remaining-five.log` |
| `TradingDayWindowTest,PortfolioApiIntegrationTest#accountBrowserUsesGatewayAndReloadsOriginalLedger+daily*` | 13项中12项通过，0错误；日终6项与时间单测6项通过。账户浏览器已恢复详情路由，随后在沿用列表金额格式的断言失败，退出码1，`/tmp/daily-last-browser.log` |
| `PortfolioApiIntegrationTest#accountBrowserUsesGatewayAndReloadsOriginalLedger`（中间两轮） | 各1项失败、0错误，退出码1：依次定位到持仓数量已格式化为10，以及Element Plus输入属性实际落在input上。按已通过的页面测试核对选择器，补齐资产Tab及更正确认。日志`/tmp/daily-account-browser-final.log`、`/tmp/daily-account-browser-followup.log` |
| `PortfolioApiIntegrationTest#accountBrowserUsesGatewayAndReloadsOriginalLedger`（更正后关闭抽屉） | 更正与保存已成功，脚本在加载未结束、关闭按钮暂时隐藏时点击失败，1项失败、0错误，退出码1，`/tmp/daily-account-flow-verified.log`。改为等待更正完成、关闭按钮恢复 |
| `PortfolioApiIntegrationTest#accountBrowserUsesGatewayAndReloadsOriginalLedger`（最终复验） | 1项通过，0失败、0错误、0跳过，退出码0，`/tmp/daily-account-flow-final.log` |

上述32项相关集成用例已分批通过；其间仅清理快照服务未使用的构造依赖，随后日终6项和最终账户全流程均通过。账户浏览器验证真实委托成交、出入金、丢响应后重载重试、资料编辑、日终维护、查询不写报告、保存报告、价格更正、旧报告数值保留、新报告及刷新持久化。SQL核对：5笔资金事件、1笔已成交委托、10股持仓、现金800元；两版快照总资产910/920元，两份报告投资盈亏10/20元。

日终6项覆盖：截止前及恰好截止归属、查询不保存报告、缺价冻结与晚入金、后续顺序恢复、并发去重、资料修改、零资金重新建段、P无需H报告即可分析、页面结果核对，以及收益服务故障时读取已维护资产。既有回归覆盖费用、分红、退出持仓、份额精度、快照更正、基准、SQL失败、历史运行隔离及来源回放。

## 失败定位与边界

全类初次回归91项有10项断言失败、19项错误，退出码1，`/tmp/daily-full-regression.log`。首次适配后39项中14项失败、0错误，`/tmp/daily-adapted-regression.log`。失败主要来自被移除的手动快照流程、旧分析参数和排除首日的预期；按新规则适配后定向复验。另修复了请求JSON空节点导致普通报告保存被一致性校验拒绝的问题。不能将分批复验描述为某次91项全部通过。

GitNexus MCP在当前会话没有可调用工具；使用Docker CLI降级。已完成index-only/PDG刷新及detect_changes，最终扫描显示67个文件、362个符号、128条流程，标记critical；该结果不替代源码和运行验证，新增未跟踪文件另以Git清单补核。类级impact未解析到调用边，按UNKNOWN处理，另核对Spring注入和源码引用。索引跳过超过512KB的StrategyTemplateIntegrationTest；动态注入、HTTP、SQL及跨语言边界仍以源码和测试补核。最后少量构造器清理、测试和文案变更未重建索引。会话证据`/tmp/daily-final-index.log`、`/tmp/daily-close-changes.txt`。

未执行生产迁移、真实供应商全量行情验收或全项目测试；未提交、推送代码。用户已有两个ZIP删除保持不变。临时日志用于本机会话定位，上述命令和已跟踪测试是复验入口。

最终`git diff --check`与两个Gateway浏览器脚本的`node --check`通过，退出码0。新增Java、迁移和本记录已用`git status --short`核对，未被忽略；未修改项目开发任务状态文件。
