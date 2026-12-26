# TASK-REV-010 D6/G1版本分页竞态修复独立复验

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-010 / REVIEW / **DONE；独立复验PASSED** |
| 阶段 / 对象 | D6/G1；[TASK-FIX-003](../B/TASK-FIX-003.md)修复及B-01 G1等待条件 |
| 建档依据 | 用户要求TASK-FIX-003收尾时提出下一项建议并生成TASK；仅建档，不含本独立复验执行授权 |
| 本次执行授权 | 2026-12-26用户明确授权本任务按AGENTS及现有Skills实施、验证、自检和收尾，并生成下一建议TASK但不启动；沿独立REVIEW范围，仅补必要测试，不扩大业务实现 |
| 实际启动基线 | `master@06093d5eb1f5718f6a86d398df34d2410a45cb3e`，工作区/暂存区干净；FIX-003成果已提交，旧交接“未提交”已失时 |
| 实施任务 / 问题 | [TASK-FIX-003](../B/TASK-FIX-003.md#handoff)、ISSUE-029；原[TASK-B-01-001](../B/TASK-B-01-001.md#handoff)保持REVIEW |
| 建档基线 | `master@6ef8398052f675248f6ebd42dae9289a04e72983`加FIX-003实施/测试/知识/管理工作区；启动时核验实际HEAD与保护成果 |
| 独立性及边界 | 新串行复验窗口须独立核对代码/回归与控件行为；默认不改业务代码、不暂存提交推送、不生产启用、不启动G2～G6 |

## 2. 复验目标及范围

确认慢固定版本详情请求期间，用户通过真实Element Plus版本分页后，所选策略/版本与原snapshot仍保留，详情响应到达后检查/保存恢复可用且请求继续提交原明确版本。继续确认切换版本、策略及卸载后真正过期详情被丢弃，旧分页响应不能覆盖新策略/页的列表与loading状态。

不复审D6其他功能组、不把既有单版本Chrome配置链视为竞态复验，也不因该修复宣告B-01或D6完成。

## 3. 依据及通过条件

依据[D6计划G1](../../plans/TASK-KNW-008.md#groups)、[B配置契约](../../../contracts/backtest-task-v1.md)、[FE-005](../../../standards/frontend.md#fe-005)、[TEST-001/005/007/009/010](../../../standards/testing.md)、[REV-009 R1](TASK-REV-009.md#findings)及[TASK-FIX-003](../B/TASK-FIX-003.md#verification)。

通过条件：独立确认代码按列表/详情分别失效且以策略/版本身份防串扰；真实Chrome/Element Plus有至少21个隔离发布版本可操作分页，并人为延迟原所选版本详情覆盖“翻页→原详情完成”的顺序；selectedVersion原snapshot不丢、检查/保存状态恢复且不自动选页首项/latest；交叉过期场景通过；重新执行B页面Node用例与必要共享S回归。将API桩、浏览器控件和真实Gateway/隔离SQL证据分开记账。若无法构造真实多版本场景，记录具体环境限制并不得关闭ISSUE-029或放行原G1。

## 4. 复验计划

1. project-start核对CURRENT、Git、FIX-003工作区、ISSUE-029及原G1等待条件；保护所有未提交产出。
2. 独立审阅`BacktestTaskPage.vue`与Node回归，重跑`node frontend/tests/backtest-task.test.cjs`，确认原R1断言保留且策略/版本切换、分页次序及loading边界有效。
3. 用现有Chrome/Vite浏览器工具配合隔离后端/网络延迟控制，在至少21个固定发布版本下复现真实控件交错；验证原明确版本保持、按钮解禁和保存请求原版本。控制/延迟夹具必须单列，不能替代真实Gateway配置链既有证据。
4. 对实际变化执行必要前端共享回归/构建或复用可适用既有真实配置集成；不机械重跑与页面本地修复无关的全量Java/Python套件。
5. 独立给出PASSED/CONDITIONAL/FAILED；仅在发现通过条件满足后关闭ISSUE-029，解除TASK-B-01-001的G1等待并按实际授权收尾；否则保留发现和修复检查点。

## 5. 实际审查、复用及产出

2026-12-26（Asia/Shanghai）按project-start→task-development输入/复用核对→task-review独立审查与隔离复验→task-closeout执行。审查FIX范围为`6ef8398..06093d5`，实际业务修复仅BacktestTaskPage的列表/详情世代及策略/版本身份守卫；原修复测试逐项核对，未改生产代码、API、SQL迁移或计算规则。本次实际代码产出为既有Java/Chrome/Node测试的兼容扩展。

- **生命周期**：`loadVersions`只改变列表世代，不改变form.version、requestKey或selectedVersion；列表响应核对策略/世代。`selectVersion`捕获策略/版本/详情世代，`selectStrategy`使详情失效并发起新列表请求；active守卫覆盖卸载。finally只允许最新列表结束loading。实际模板按钮依旧要求详情成功，不通过放宽禁用条件掩盖丢详情。
- **复用选择**：直接复用页面原世代机制、所属API/http、CAP-01/02协议，以及现有StrategyTemplateIntegrationTest临时MySQL/Redis/M/A/research/Python、真实Gateway和Chrome/Vite夹具；扩展既有browser.cjs及Node VM用例，无新框架、公共CAP、store、业务引擎或生产配置。
- **独立实现核对**：按页面状态域核对架构归属、语言/规范、完成条件及简洁性；共享S/后端没有FIX源码变化。原REV-009后端配置/清理独立166项及最终gate单项是历史证据，本轮不重跑整个后端安全/清理套件，也不将其写成本轮新增通过。REV-009的FAILED历史结论保留；本轮仅复核其唯一未解除发现R1及受影响页面。
- **测试加强**：Java用真实身份更新/发布服务生成同一策略21个不同参数/修订的固定发布版本，另建一策略；SQL核对版本总数。Chrome直接操作生产页面的真实Element Plus选择与分页按钮，通过CDP在Response阶段暂扣真实Gateway响应，释放原字节，不替换API/服务/数据库。Node新增旧页成功/失败与新loading交错、卸载后详情及列表失效三项，保留原R1回归。

### 图核验及限制

启动MCP可用，索引bad574d落后2提交且FIX页面源码变化，不能沿旧图断言完整。Docker单writer `analyze --index-only --pdg`首轮退出0，32秒、62905节点/217427边/513簇/1256流程。MCP按名称context未找到，精确UID的loadVersions context找到selectStrategy调用及versionListEpoch；精确UID impact为LOW/1个直接调用/0流程，该调用与模板按钮已逐行核对。Vue文件PDG controls及explain均空，不证明guard完整，实际身份/active/世代通过源码和交错测试补核。

MCP刷新后仍附旧behind标签；compare检测还包含当前工作区，报告11文件/6符号/1204流程/critical，部分Section符号含乱码/NUL；CLI本轮all检测5文件/2符号/1256流程/critical，误将任务Markdown Section连到几乎全部流程。此类图输出不能当精确FIX影响报告；以`git diff 6ef8398 06093d5`、当前Git清单和真实回归为准。没有修改GitNexus基础设施，限制沿ISSUE-018；最终源码同步及状态见收尾检查点。

<a id="verification"></a>
## 6. 独立验证与证据

基线均为`master@06093d5eb1f5718f6a86d398df34d2410a45cb3e`加本任务测试/文档。环境：Node22.22.2、Vue3.3.13、Element Plus2.3.3、Vite4.3.9、既有Chrome、JDK17/Maven离线及py311；隔离MySQL/Redis和M/A/research/Python沿现有fixture，未连接业务库或供应商live。B配置/版本/日历走生产服务及隔离真实SQL；供应商来源/覆盖仍为显式fixture，不外推全历史来源。

定向Java命令C1，cwd `backend`：

```bash
mvn -o -B -ntp -pl invest-research/invest-research-server -am '-Dtest=StrategyTemplateIntegrationTest#b01BrowserCreatesAndReloadsFixedTaskThroughGateway' -Dsurefire.failIfNoSpecifiedTests=false test
```

| 验证层 / 命令或操作 | 实际结果、失败与边界 |
| --- | --- |
| 根目录 `node frontend/tests/backtest-task.test.cjs` | 原6项及新增3项共**9项通过**，失败/错误/跳过0。生产Vue状态＋API桩，证明过期响应、loading、卸载、原版本/金额/key和重复提交；不算真实后端集成。 |
| 根目录 `node --test frontend/tests/strategy-cleanup.test.cjs frontend/tests/strategy-history.test.cjs frontend/tests/strategy-runtime.test.cjs` | **3文件通过**、退出0；文件级计数，不扩成三个业务场景。 |
| 首次C1，沙箱内 | 退出1，1个fixture启动错误，`freePort` SocketException“不允许的操作”；/tmp/rev010-browser-java.log。属于本地socket环境限制，未执行浏览器断言，不当产品失败。获执行批准后重跑。 |
| 获准C1首轮 | 退出1，1个测试失败；/tmp/rev010-browser-real.log、/tmp/s02-integration-2567271083722749206/b01-browser.log。浏览器新加入的精确标签定位表达式多一个右括号，被waitFor当未就绪轮询至超时；未进入竞态，不是FIX回归。修正测试表达式并使21版本具备不同原参数后重跑。 |
| 获准C1最终轮 | **退出0，JUnit 1项通过，失败/错误/跳过0，58.082秒**；其内Chrome Node 1项通过、4.77秒。/tmp/rev010-browser-real2.log；隔离目录/tmp/s02-integration-8457114337881606313的b01-browser.log/result.json。下表四种真实控件交错均执行，SQL确认1个B任务、0个H账户及原计划版本/快照/金额。不能将JUnit与其子浏览器重复计数为两条独立业务链。 |
| 最终Java显式类型编译 | 将新增测试的局部类型按JAVA-012改为显式类型后，cwd backend：`mvn -o -B -ntp -pl invest-research/invest-research-server -am -DskipTests test`退出0；/tmp/rev010-compile-final.log。仅最终测试源码编译，不冒称重跑上述集成。 |
| 前端构建 | cwd frontend：`npm run build -- --outDir /tmp/rev010-frontend-dist`退出0；/tmp/rev010-build.log。既有deep弃用、空lodash chunk等告警保留，非类型全检或生产部署验收。 |
| 格式/自检 | Prettier检查两份CJS、`node --check`及`git diff --check`通过；本地链接、范围和Git核验见收尾。 |

| Chrome真实时序 | 独立断言及证据 |
| --- | --- |
| 明确1.0.20详情响应扣留→下一页（第21版本）→返回第一页→释放详情 | 期间检查/保存禁用；分页不自动选页首项/latest，选择框仍1.0.20；原详情返回后按钮启用，DOM原snapshot与真实固定详情完全相等。随后检查和两次幂等保存请求均提交1.0.20，同requestKey；精确资金9007199254740993.01及SQL原plan一致，仅1任务。原ID整页重载和显式check后原对象不变。 |
| 扣留1.0.19→明确选1.0.18并完成→释放1.0.19 | 选择框和DOM原snapshot保留1.0.18；快照与1.0.20确有差异，不靠相同内容假通过。 |
| 扣留原策略1.0.17→切另一策略并选其1.0.0→释放旧详情 | 选择框及原snapshot保留新策略1.0.0，旧详情不串扰。 |
| 扣留原策略第2页→切另一策略并完成第1页→释放旧页 | 新策略选择为空且版本控件解禁，不出现旧页/下一页；随后明确选择新策略1.0.0读取其原snapshot。旧页不能覆盖新列表。loading未完成时旧响应不得提前解禁的精确顺序另由新增Node用例断言。 |

<a id="verdict"></a>
## 7. 结论及完成层级

**TASK-REV-010 DONE，独立复验PASSED，无新增阻塞发现**。ISSUE-029从RESOLVED转CLOSED；FIX-003及原TASK-B-01-001所等待的G1审查条件已满足，按本任务计划§4第5项和本轮收尾授权更新为DONE，不重新启动其他开发窗口。原REV-009的FAILED及本次夹具/环境失败完整保留，最终结论由本轮实际复验支持。

G1限定配置、版本查看、原读、静态校验及清理引用出口通过；B-01实现仍PARTIAL，模块独立/集成/业务验收均仅PARTIAL。任务控制/多日执行归G3，历史账户适配G2、绩效/原结果G4/G5和D6真实出口G6仍未交付；未验live/完整历史覆盖、生产启用、多租户IAM或整个B/D6。正式需求/设计、ROADMAP、阶段计划和公开契约无变化，模块知识及STATUS/ISSUES/CURRENT只更新已证范围。

<a id="handoff"></a>
## 8. 收尾与下一窗口检查点

- 本窗口唯一任务REV-010已DONE/PASSED；FIX-003和原G1任务随等待条件解除收尾DONE，没有活动IN_PROGRESS任务，不恢复P-01或REV-001。
- 下一建议：[TASK-B-03-001](../B/TASK-B-03-001.md#handoff)，D6/G2尝试专属历史账户生命周期及H历史日终/收益适配；仅PLANNED建档、未启动，须另行授权。编号已检索tasks/plans和该路径Git历史，未复用旧编号。
- HEAD/分支仍为`master@06093d5eb1f5718f6a86d398df34d2410a45cb3e`；FIX生产修复已在该提交。本轮3份既有测试与必要任务/知识/管理Markdown为未提交成果，暂存为空；无stage/commit/push或生产启用授权。以实际Git清单保护，不reset/stash/clean或覆盖。
- 本轮测试/构建和隔离服务已结束；最终进程、索引及文档核验补记于下方，不处理无关服务。详细通过/失败范围见§6，原后端大套件证据仍仅为REV-009历史记录。
- 最终自检：`python3 /tmp/rev010-static-final.py`退出0，11路径（10修改＋1新增），8份Markdown的292处本地链接/锚点有效，新增TASK未被忽略、暂存0，分支/HEAD未变；`git diff --check`及两份CJS格式/语法检查通过。/tmp/rev010-static-final.json保存清单；3份测试外均为必要Markdown，没有生产实现/配置/迁移变动。
- 最终索引：单writer index-only/PDG退出0，41.1秒、63149节点/229183边/514簇/1256流程；/tmp/rev010-index-final.log、rev010-index-status.json。索引提交06093d5、runner=current、incompleteReasons空，测试源码已同步；status=stale仅8份Markdown内容漂移，不为消除标签再重建。末次MCP all检测10个跟踪路径/2符号/947流程/critical，仍将ISSUES的Section映射到大量流程，且不含未跟踪下一TASK；以Git11路径及本轮源码/测试补核，不将该噪声描述为低风险完整图审查。
- 最终进程核验：/tmp/rev010-process-final.json显示本轮隔离目录、Chrome浏览器测试、Surefire及索引writer匹配0；没有仍运行任务服务/测试/浏览器/索引进程。临时日志/构建/数据库目录均为派生证据，不入Git。
