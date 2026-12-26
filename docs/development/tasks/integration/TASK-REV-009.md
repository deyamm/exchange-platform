# TASK-REV-009 D6/G1固定回测配置与清理引用独立审查

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-009 / REVIEW / **DONE**；2026-12-26审查工作完成，结论 **FAILED**，被审查G1未通过 |
| 阶段 / 对象 | D6/G1；[TASK-B-01-001](../B/TASK-B-01-001.md#handoff)固定配置及共享S清理引用 |
| 建档授权 | 2026-12-26用户授权B-01-001收尾时生成下一项建议TASK；仅建档，不自动执行本审查或G2～G6 |
| 本次执行授权 | 2026-12-26用户指定TASK-REV-009，按现有任务计划执行、验证及收尾并生成下一建议任务；本任务保持独立审查边界，不启动G2～G6或自动提交 |
| 独立性 / 修改边界 | 后续获得授权并接收串行交接后，独立核对源码与证据；不能沿用实现者自评代替结论。默认只读审查及必要隔离复验，发现需修复则回原任务；无stage/commit/push或生产启用授权 |

## 2. 目标、范围及依据

确认用户无H/P对象时能够保存固定S版本、原日期/精确资金/可选基准及完整不可变计划；配置有效、当前依赖可用、历史执行就绪区分正确；保存起即保护直接及传递固定制品，清理与新引用不出现竞态或半事务。

依据[原任务§3～10](../B/TASK-B-01-001.md)、[D6计划G1](../../plans/TASK-KNW-008.md#groups)、[B配置契约](../../../contracts/backtest-task-v1.md)、[S清理契约](../../../contracts/strategy-implementation-v1.md#d5-cleanup)，及适用ARCH/API/DB/JAVA/FE/SEC/TEST-009/010/GIT规范。原任务要求关键共享引用经过串行独立审查后才能DONE。

排除回测启动/进度/取消/重试、多日事件推进、尝试历史账户、绩效/分析/原结果和D6整体验收；不验证live/全历史覆盖、多租户IAM或生产启用。配置任务不应通过伪造投资状态执行一次Runner来校验。

## 3. 基线、复用及影响面

建档基线`master@bccec29df58d5827d7a397b0b13601f4a7bb4f96`；本次独立审查实际基线为`master@bad574dd03a3556f62599f9d7e295e67d4811882`，起始工作区及暂存区干净。审查范围为`bccec29..bad574d`的38路径，上一任务全部成果已进入bad574d，旧交接“未提交”不再代表现状。未发现上轮仍运行的测试/服务或索引writer。详细实施证据主存[原任务](../B/TASK-B-01-001.md#verification)，本次重新核验另记§5。

重点源码：BacktestTask Controller/Service/Rules/Mapper、V19及API读模型，BacktestTaskPage/api/types/路由，StrategyRunnerService/Impl、AccountBenchmarkResolver、StrategyArtifactCleanup Mapper/Service/页面。静态规则、真实MySQL/Redis及S/A/M/Python/Chrome验证沿现有fixture；Python生产代码无本任务修改。

复用检查：CAP-01/02、S固定版本/Runner准入、PublishedTradingCalendar/TradingDayWindow/Compiler、H中性基准解析和既有MyBatis/Flyway；应无重复任务平台、执行器、沙箱、行情Repository或H账本。旧Runner事件准入及旧基准today调用保持兼容。

GitNexus先核验MCP、绑定/提交/漂移及单writer；结合必要impact/context与实际接口注入、HTTP、动态路由和SQL补核。原任务图有宽泛误连/截断及未跟踪文件未进入detect_changes差异清单的限制，不能沿critical/空图直接下业务结论。

## 4. 独立审查与复验计划

1. 核对正式功能映射、严格允许字段、固定版本/全部闭包、原参数/事件/规则、十进制资金与历史区间；拒绝latest、覆盖参数、owner/账户/客户端快照、非法日期金额、未知可选基准、旧不兼容构建和不可用版本。
2. 逐字段对账原请求、发布snapshot、冻结日历/摘要及SQL引用；S草稿/新版本/停用、服务离线不改变原GET。列表应为有界摘要；显式check仅返回当前观测，不更新原依据。不配置基准不依赖指数；历史身份不能错误使用今天的有效期。
3. 独立核对日历全部分页、缺日/前交易日链、原非交易日端点/空交易集合及读取上限；来源声明/内容/事件水位/预热不能混同，配置成功不能显示历史执行就绪。
4. 核验远程检查在gate事务外，READ_COMMITTED gate内本地复核/原子写任务及全部摘要引用；相同key同内容幂等、异内容冲突、并发重复及中途SQL失败整体回滚。静态检查早期operation pin与最终gate复核分别审阅，不能用早期拒绝假称覆盖所有最终分支。
5. 独立构造直接/传递/共享摘要和策略停用且无实例场景；旧清理preview因新增B引用失效，清理/创建竞争至多一方成功，清理后不能新增引用。已失败或未来可重试任务不能按状态字样自动释放保护。验证H忙/远程慢时原NOWAIT、不冻结无关清理的回归。
6. 复跑原任务B规则/配置集成、必要S固定发布/历史/清理与实现登记回归；至少核对一条Chrome→Vite→Gateway→research→真实S/A生产查询→隔离SQL→原ID重载。Node异步/API桩与真实依赖分别记账，供应商fixture不外推live。
7. 检查前端重复提交、网络不确定key保留、对象/版本分页切换及卸载迟到响应；原版本只读、复查与原依据分开。检查对象授权/个人受限profile、无客户端可信执行上下文、自定义隔离沿旧边界、日志/凭据及进程回收。
8. 核对契约、模块知识、复用映射、STATUS、CURRENT、ISSUES及Git可追溯性；仅按实际证据更新，不扩大为B-01或D6完成。

## 5. 实际审查、复用及影响核对

本任务是独立REVIEW，按project-start→task-development的输入/复用核对→task-review实际审查和隔离复验→task-closeout执行。没有修改业务实现；必要审查回归只写既有Java/Node测试。按gitnexus-review的专家视角分配只读配置、共享清理、前端审阅，图/测试和仓库写入由主窗口统一负责；所有发现由主窗口复核，不把代理意见当运行证据。

| 维度 | 源码及正式范围核对 |
| --- | --- |
| 配置/契约 | Controller五个接口、Rules严格允许字段、明确固定版本、ISO过去日期和H两位小数金额；plan保存root/全部传递原snapshot、raw/effective/声明/事件/区间/资金/基准/日历/规则。请求无参数覆盖、owner、账户或可信执行事件。B拥有任务/引用，不写S定义/H账本。G3任务控制未交付在原任务/计划中明确分配，非G1遗漏 |
| 原读/当前观测 | Impl.get/list只读SQL，list只选摘要；check不更新原plan/observation。S新版本/停用或Python离线后原ID及同key重试仍读原事实。配置有效、来源声明与内容/预热/逐事件覆盖分开，historicalExecutionReady恒false；本次不产生执行尝试 |
| 时间/数据 | PublishedTradingCalendar读全部200条分页；Compiler.rows校验page/total/数量/唯一/顺序，calendar冻结前后交易边界；B validateCalendar验证自然日连续及前交易日链，原非交易端点不改写、纯休市拒绝。AccountBenchmarkResolver重载按历史区间核对身份，原H单参仍使用北京时间today；未选基准不读指数。没有将声明覆盖当live/全历史完整证明 |
| 事务/清理 | BacktestTaskServiceImpl:69～115先prepare后READ_COMMITTED事务，同gate复查幂等、requireRetained与每个versionId/snapshot；任务和全部引用一起写。StrategyVersionServiceImpl:253和IdentityMapper.lockReference仅本地元数据/原字节SHA2，无HTTP/H锁；gate清除MyBatis旧读缓存。Cleanup按digest查询全部B任务，无S启停/实例/任务状态过滤，10001条溢出拒绝、完整impact含BACKTESTTASKS；原preview重算、墓碑、pin和H NOWAIT保持。新增最终gate测试弥补旧排队用例可能停在早期pin的证据限制 |
| 共享兼容 | Runner collect/admit抽出environment/asOf，旧validate/evaluate仍传同一event环境/逻辑时间；新增inspectConfiguration不构造事件/投资状态、不evaluate，静态固定依赖检查不等同运行。源码及旧S/H真实回归共同核验，不能靠图class关系证明兼容 |
| 复用判断 | 直接复用CAP-01/02、MyBatis/Flyway、S固定版本、A发布日历/Compiler/TradingDayWindow；兼容扩展S静态准入/清理及H中性基准身份。CAP-13/14/19仅参考任务/原结果模式；没有重复M任务平台、A app_result、H账本、行情Repository、沙箱或通用引擎 |
| 页面/安全 | 金额全程文本、未变配置保留requestKey、任务详情/复查和卸载迟到响应有保护，原配置只读；版本列表/详情交叉存在R1。沿已明确个人受限profile，不声称多用户授权/IAM完成；没有增加客户端可信执行上下文或自定义执行入口。生产Python、OS限额及能力不变，本次不重新验收D5全部安全场景 |

图证据：启动MCP可用，索引落后1提交；Docker单writer index-only/PDG刷新到bad574d，24秒、62977节点/203891边/509簇/1256流程，runner schema4/current、incompleteReasons空。CLI随后仅因CURRENT/审查Markdown漂移显示stale，源码与索引相符；MCP仍附旧behind标签，明确为元数据滞后，不据此声称其freshness已完全一致。`detect_changes(scope=compare,base_ref=bccec29...)`识别38文件/84符号/2流程、MEDIUM；BacktestTaskService context定位Controller/Impl，但imports误连StrategyCandidateService。cleanup接口impact为HIGH/1、Runner LOW/1、基准UNKNOWN/0，实际DI消费者用rg/源码补齐。B Impl explain无finding；Rules方法锚点not found、文件级controls空，PDG不能证明guard完整，已逐行核对。过程图有入口/分支预算截断、跨语言及SQL/回调遗漏；后续最终测试差异核验另记下表。最终测试修改后再次单writer刷新48.5秒退出0，62743节点/211191边/513簇/1256流程；CLI仍在bad574d、runner=current、incompleteReasons空，漂移只有Markdown。末次detect_changes(scope=all)为5跟踪文件/8符号/0流程、LOW，漏Node回调及未跟踪FIX文件，由实际Git十路径及源码补核；分析器自身报告1919入口未入选、分支/深度截断及跨语言属性遗漏。图不是通过依据。

<a id="verification"></a>
## 6. 独立测试与验证证据

日期均为2026-12-26（Asia/Shanghai），业务代码基线bad574d；本任务仅增Java最终gate测试和Node回归及管理/知识文档。已有JDK17/Maven离线、Node22/Chrome、Python py311；临时MySQL/Redis及HTTP均沿现有夹具，调度开关关闭，未连接业务库或付费/live源。A/M/S/research查询与持久化走生产代码；供应商来源/覆盖由隔离fixture提供，不能外推完整M采集/A发布或全历史覆盖。

Java共享回归C1，cwd `backend`：

```bash
mvn -o -B -ntp -pl invest-research/invest-research-server -am '-Dtest=BacktestTaskRulesTest,StrategyTemplateIntegrationTest,StrategyImplementationIntegrationTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyRunnerProtocolTest,StrategyRuntimeQueryServiceTest,TradingDayWindowTest,PortfolioApiIntegrationTest#accountIdentityStatusBenchmarkAndHistoricalIsolation+accountBenchmarkAmbiguityAndUnavailableRollBackEdits' -Dsurefire.failIfNoSpecifiedTests=false test
```

| 层级/范围 | 实际命令或操作及cwd | 结果/证据及限制 |
| --- | --- | --- |
| 工程/图 | 根目录Git实际清单/MCP/context/impact/explain/PDG及`gitnexus-docker analyze --index-only --pdg` | 刷新退出0；/tmp/rev009-index.log、rev009-index-status.json。首次sandbox Docker socket拒绝，按审批机制获准后执行，没有用替代方式绕过 |
| 首轮Java环境失败 | backend运行C1（sandbox） | 退出1，67项纯规则通过；集成fixture本地socket不允许，报告72项/5错误，不当产品失败或集成通过。/tmp/rev009-java.log；按机制申请临时服务执行后重跑 |
| Java共享真实复验 | backend，获准运行C1 | **退出0，166项全部通过，失败/错误/跳过0**，11分59秒；StrategyTemplate 79（含B原12项）、实现登记18、H基准2及纯规则67。/tmp/rev009-java-real.log，隔离目录/tmp/s02-integration-4543070068840090483；包括S发布/两构建模式/综合/自定义/历史/清理/pin/H忙NOWAIT回归。该轮编译先于新增Java gate用例，最终新增用例另记，不拼成一次167项全绿。Portfolio旧fixture关库后缓存Spring上下文后台连接警告保留，断言通过，未修改无关调度夹具 |
| 真实页面/配置闭环 | C1内`b01BrowserCreatesAndReloadsFixedTaskThroughGateway`；Chrome→Vite→Gateway→research→真实S/A/M/Python→隔离SQL | 1项通过，退出0；隔离目录b01-browser.log及b01-browser-result.json。选择明确1.0.0、精确9007199254740993.01、检查/重复保存仅一行、query.taskId重载、显式check后原对象不变且无账户。该用例未覆盖R1的多版本翻页竞态，不能抵消其失败 |
| 最终gate专门验证 | 在真实prepare与B最终事务入口之间加仅测试观察闩锁；全部实际S/A/M/Python检查完成后先让真实cleanup提交，再释放B事务 | backend，`mvn -o -B -ntp -pl invest-research/invest-research-server -am '-Dtest=StrategyTemplateIntegrationTest#b01FinalGateRejectsCleanupAfterRemotePreparation' -Dsurefire.failIfNoSpecifiedTests=false test`；**退出0，1项通过、失败/错误/跳过0**，42.797秒。/tmp/rev009-final-gate.log。只装饰事务入口控制时序，实际manager/Mapper/Service/SQL不替换；真实清理成功后B仅在最终requireRetained报ARTIFACT_CLEANED_OR_MISSING，任务/引用均0，补足旧pin测试限制。未将测试装饰器当完整HTTP创建链 |
| 前端生产构建 | frontend，`npm run build -- --outDir /tmp/rev009-frontend-dist` | 退出0；/tmp/rev009-build.log。仅构建，非类型全检；既有Sass/deep等告警保留 |
| 前端格式 | 根，`frontend/node_modules/.bin/prettier --check frontend/tests/backtest-task.test.cjs` | 退出0，格式通过；不等于行为通过 |
| 既有状态/共享回归 | 根，`node frontend/tests/backtest-task.test.cjs`；`node --test frontend/tests/strategy-cleanup.test.cjs frontend/tests/strategy-history.test.cjs frontend/tests/strategy-runtime.test.cjs` | 新增失败例前B四项通过、S三文件通过（文件级数量，非三个业务场景）；后者日志/tmp/rev009-node-regression.log，退出均0 |
| R1独立复现 | 根，`node /tmp/rev009-frontend-version-probe.cjs` | 退出0，生产Vue状态+API桩返回REPRODUCED、formVersion=1.0.0、selectedVersion=null、saveDisabled=true。主窗口核对实际源码及Element Plus emitChange只在modelValue变化时触发；不冒称已在浏览器中重现交叉竞态 |
| 持久失败回归 | 根，`node frontend/tests/backtest-task.test.cjs`，新增第5项 | **退出1，5项中4过1失败、无跳过**；第5项原版本仍在选项且form.version不变，但selectedVersion实际null、预期为原明确snapshot。/tmp/rev009-node-with-regression.log。回归保留失败，未删/skip/改为断言错误状态；已证明能区分原缺陷 |

<a id="findings"></a>
## 7. 发现、责任归属与修复条件

| 发现 / 问题 | 位置与触发、证据 | 严重程度及影响 | 修复/复验条件 |
| --- | --- | --- | --- |
| R1 / ISSUE-029 | `frontend/src/views/backtest/BacktestTaskPage.vue:261/280/284`：列表和详情共用versionEpoch。固定版本详情未返回时翻页，使详情因世代变化丢弃；回原页form.version及原选项不变，selectedVersion仍null；按钮84/90行持续禁用。同值Element Plus不发change。Node第5项158/178行稳定失败，独立探针亦复现 | **MEDIUM（P2），阻止本次G1独立审查通过**。影响合法多版本配置页面的可用性，需换其他版本/策略才恢复；未观察到资金精度、错误版本落库或清理漏保护 | [TASK-FIX-003](../B/TASK-FIX-003.md#handoff)，仅PLANNED。隔离列表/详情世代并捕获真实身份，保持策略/版本切换及卸载失效；现有失败例及交叉/迟到场景通过，至少21隔离版本的真实控件复验后串行独立复核。原实现任务继续REVIEW，不自动启动G2 |

未确认其他业务缺陷，不将空图、历史日志或代理“未发现”当无缺陷保证。新增最终gate测试属于审查证据补足，不是已发现后端缺陷修复。没有需要新业务/架构/重大契约决定的人工问题。

<a id="verdict"></a>
## 8. 完成层级与后续

**本任务DONE，独立审查结论FAILED（NOT READY）**。范围bccec29..bad574d及本窗口新增审查测试，R1仍OPEN；必要源码/复用/共享真实回归及最终gate复验已完成，失败回归、剩余归属及知识/状态/交接已保存。审查工作完成与被审查交付通过分别判定。原TASK-B-01-001保留REVIEW等待FIX及独立复验；B-01实现PARTIAL、独立验证因R1应为FAILED并保留局部通过，真实配置集成仅PARTIAL、完整业务验收NOT_RUN，D6整体未完成。

下一项建议为TASK-FIX-003，已按本轮授权建档、未启动；R1解除后再考虑结束G1及D6/G2 B-03任务，不因本审查完成自动授权任何修复或后续业务。P-01仍PAUSED、REV-001未启动。

<a id="handoff"></a>
## 9. 收尾与下一窗口检查点

- 当前/上一唯一任务：TASK-REV-009 **DONE / FAILED**，本轮仅完成审查、补足回归和交接；原TASK-B-01-001仍REVIEW，G1没有通过、B-01和D6整体未完成。
- 下一建议：[TASK-FIX-003](../B/TASK-FIX-003.md#handoff)，仅PLANNED、未启动；先授权修复ISSUE-029，再串行独立复验R1及必要回归，不启动G2～G6。
- 实际基线`master@bad574dd03a3556f62599f9d7e295e67d4811882`未变；上一任务成果已提交。本轮十路径未暂存/未提交/未推送，无Git写入或生产启用授权。
- 保护两份测试（StrategyTemplateIntegrationTest新增最终gate用例、backtest-task.test.cjs新增第5项失败）及八份Markdown：REV-009、B-01-001、FIX-003（唯一新增/未跟踪文件）、CURRENT、STATUS、ISSUES、B-01知识、S-04知识。新增文件未被忽略；不reset/stash/clean、覆盖或顺手提交；详细清单/tmp/rev009-static-final.json，长期事实以实际Git与上述文件为准。
- 验证：共享Java166项通过（编译在新增测试前）＋最终gate单项通过，真实配置Chrome子项通过，前端构建/S三文件通过；B Node最终5项中4过1失败。不要合计成单次167项，也不能将API桩R1冒充真实浏览器复现。未验live/全历史、G2～G6、完整B/D6/IAM/生产启用。
- 最终自检：`python3 /tmp/rev009-static-final.py`及`git diff --check`退出0；十路径、八份Markdown的303处本地链接/锚点有效、暂存0、无忽略新增。未改业务代码、契约/正式设计/ROADMAP/plans或AGENTS/Skills；状态仅更新实际受影响的B-01/问题及交接。
- 进程：本窗口Java共享与最终gate、前端构建/Node、Chrome/Gateway及两轮单writer索引均已退出；最终针对本轮隔离路径的进程检查/tmp/rev009-process-final.json为0，无仍运行任务进程。无需处理其他窗口服务。
- 索引：最终刷新后业务/测试源码未变，仅管理/知识Markdown漂移，不为消除stale反复重建；图错连/空PDG/未跟踪差异限制见§5，源码/真实验证补核。
