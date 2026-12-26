# TASK-REV-007 D5/G3自定义Runner独立安全审查

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-007 / REVIEW / **DONE；独立结论FAILED / NOT READY，仅完成本次审查工作** |
| 阶段 / 对象 | D5/G3；[TASK-S-05-003](../S/TASK-S-05-003.md#handoff)及S-03/04/05/06、既有H历史首用受影响范围 |
| 本次授权 | 2026-12-26用户明确授权project-start、task-development、task-closeout、必要代码/测试/复用/自检、知识及状态更新、下一建议TASK建档；按REVIEW性质补用task-review与gitnexus-review。生产启用及Git暂存/提交/推送未授权 |
| 原实施等待条件 | TASK-S-05-003继续REVIEW，关联FIX处理ISSUE-027并经必要独立复验后才能判断其明示G3范围是否DONE；本审查DONE不使被审对象通过 |

## 2. 范围、依据与实际基线

沿[ROADMAP D5](../../ROADMAP.md)、[有效计划G3及§7/8](../../plans/TASK-KNW-007.md#groups)、实施任务§2/§5、正式需求§10.2.1.4及概要§6.5/6.6，适用SEC-007/008/009、TEST-009/010与GitNexus规范。纳入四种部分自定义阶段、完整型、综合自定义子版本、固定声明/字节/参数、可信SDK范围/时点、原状态隔离、取消回收及事务fencing、旧2.0.1与显式2.1.0兼容、H实际采用/反馈/下一事件及离线原读。排除G4物理清理、G5整阶段出口、D6/D7产品、live/全历史来源、多租户IAM与新设施。

启动实际为`master@2ad1aabd13f82b6609fac567d31fa7f345728617`，origin/master同提交，工作区和暂存均干净。原交接所述“c10c98b加全部未提交G3”已失时：G3成果已在2ad1aab提交，本次没有提交。远端默认HEAD元数据未解析，默认分支显式回退为master；审查对象为精确两点范围`c10c98bca687bdb31632306f2aa002ca33d447a6..2ad1aabd13f82b6609fac567d31fa7f345728617`，共38文件，非PR/merge-base比较。本次新测试和文档单列为审查增量，不混作原实现。

执行project-start接收唯一写入权，沿用有效计划，独立阅读生产差异及关键未改调用方；Java事务/H链与Python边界分别只读复核，再由主审按源码和实际探针核实。task-development产出可复跑测试，不自动修改被审生产代码；task-closeout维护真实结论及串行修复归属。

<a id="findings"></a>
## 3. 发现：R1 / ISSUE-027（HIGH，阻止G3通过）

**正式事件完整输入超过沿用的192KiB候选上限，合法股票全集/实际持仓不能执行。**

- 引入位置：`data-server/app/service/strategy_custom_runner.py:280–290`，`_invoke`把完整`context.assets`、实际`investmentState`及已声明的四字段主档`sampleRows`一起送给`run_candidate`；`data-server/app/service/strategy_sandbox.py:21,146–148`仍使用G1 `inputBytes=196608`并在启动候选前返回INPUT_LIMIT。
- 契约反例：`app/schemas/strategy_runner.py:45,94`允许10000持仓/资产；[Runner契约](../../../contracts/strategy-runner-v1.md#d5-custom)要求完整存续范围及实际状态。默认完整骨架合法声明`market-assets/CURRENT`，并非额外行情读取需求。实际同一固定自定义实现1000股票返回VALID/0.4权重；2000和10000股票均返回FAILED、`CUSTOM_EXECUTION_INPUT_LIMIT`，configuration/state均null。即使空SDK依赖，10000合法实际持仓（各0.0001、现金0）仍相同失败。
- 可复现证据：新增`tests/test_strategy_custom_runner_review.py`，按§5命令串行实际执行；3个测试方法，控制方法通过，另2个方法共3处失败断言，unittest报告`Ran 3 tests / FAILED (failures=3)`、退出1。未使用expectedFailure/skip、假执行结果或放宽期望。
- 影响与严重度：正式股票全集场景实际不可用，阶段/完整/综合子版本共享此入口，阻止G3契约和D5出口通过；是HIGH功能/容量缺陷，未证明OS逃逸。安全拒绝保持无新状态，但不能替代功能可用。原两股票H链和小范围单测未覆盖真实规模，不能抵消此失败。
- 结构证据：GitNexus定位`StrategyCustomRunner`继承原Runner并由新增测试消费；精确`_invoke/run_candidate` impact未找到目标，未据此宣称无影响。上述调用及字节限制由源码/运行反例确认。
- 建议：评估完整事件输入预算与实际OS资源，兼容扩展既有传输/profile；保留完整上下文和G1候选边界，禁止裁剪全集/实际持仓或盲目提高共用上限。`runtimeSources`固定相关源码，修复须显式处理新构建准入及旧2.0.x/2.1.0不可变字节兼容。归[TASK-FIX-002](../S/TASK-FIX-002.md)，修复及必要独立复验前ISSUE-027保持OPEN，原实施保持REVIEW。

没有将既有SDK Python对象封装当作OS安全边界，也没有把图工具失效或首次flock竞争本身登记为新产品缺陷；本次无第二项已确认发现。

## 4. 实际检查、复用与测试增量

| 维度 / 源码入口 | 独立核对结果及边界 |
| --- | --- |
| 架构/职责/复用 | 复用CAP-01/02工程、CAP-03～09可信身份/数据/精确计算、S-02～04固定闭包、G1 OS/guardian、D4事件及H账；不新增CAP/沙箱/账本或重要设施。Python无P/H/B业务对象的核心可独立运行；S不写H账户资产 |
| 固定声明/字节/授权 | `StrategyVersionServiceImpl.checkRuntime`、Runner/Compiler及Python `_versions`独立复核固定字节/完整声明/生效值；公开上传/草稿/发布仍逐次授权。Java与Python能力默认关闭，新构建使用服务端专用键；新2.1.0显式固定，旧构建无浮动替换。源码/密钥不复制到运行plan |
| 计算及数据 | Compiler仅解释内置指标/综合词汇；Python四阶段风险优先、完整基础输出、综合预算及JavaProtocol精度/硬约束复核经已有用例重跑。SDK限已核验股票主档四字段、精确时点及声明资产；其他依赖/close样例拒绝。完整范围受R1阻断 |
| 状态/事务 | 每path/stage的custom状态及attempt/实例身份核对；`StrategyRuntimeServiceImpl`既有远程计算在事务外，提交复查token/世代/租约/实际修订。Java真实屏障覆盖取消/过期/SQL故障无状态、决策或资产半提交，不以Mock替代 |
| OS/生命周期 | `strategy_sandbox → guardian → Bubblewrap → worker/SDK`复用G1硬边界，源码加载、参数校验和事件均受限；原越界、资源、服务死亡、锁FD用例独立重跑。另新增正式Runner端点真实TCP断开及实际120秒总超时验证，两项都在产品断言后才由夹具清理 |
| H真实链/离线原读 | Java→生产FastAPI/OS→S事件SQL→H独立采用/先卖后买/成交/反馈→下一事件实际持仓重跑通过；失败资产不变及重复采用幂等。Gateway/Chrome在Runner/市场离线后按原ID读取自定义决策/H反馈通过；市场为隔离种子，非live |
| 代码/文档增量 | 新增`strategy_runner_lifecycle_fixture.py`（仅装配生产router）、`test_strategy_runner_lifecycle.py`（2方法）及`test_strategy_custom_runner_review.py`（3方法，含2个规模subTest）。复用已有固定计划/源码和procfs PID开始时间/后代观察工具，无生产源码/制品/配置改动；更新本任务、FIX、实施等待、模块知识和实际限制 |

正式Runner生命周期测试用真实本地HTTP/协调器/guardian/worker，不替换时钟或生产响应。总超时场景由36个不同固定子版本、每次睡眠4秒（低于单次5秒）自然跨越整次120秒；收到504并确认119～125秒及执行后代回收后，下一个合法事件VALID、状态从1开始。真实断开同样先观察worker加载再关TCP，并在2秒内回收、恢复后续事件。

<a id="verification"></a>
## 5. 本次独立验证证据

日期2026-12-26（Asia/Shanghai），基线为§2的2ad1aab加本次新增测试。使用既有Linux/Python3.11.15（`/home/deyam/anaconda3/envs/py311/bin/python`）、Bubblewrap0.4.0/libseccomp、JDK17/Maven3.9.15、Node/Chrome/JUnit。无依赖安装、默认业务库迁移或live/付费来源访问。实际OS/本地服务用受控宿主权限执行，**最终OS套件与Java受限链串行**。

| 层级 / cwd | 实际命令与结果 | 证据及限制 |
| --- | --- | --- |
| Python核心 / data-server | `timeout 120s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_custom_runner.StrategyCustomRunnerTest -v`；10通过、失败/错误/跳过0，5.693秒，退出0 | `/tmp/rev007-python-core-escalated.log`；与后续71重复，不相加 |
| Python既有完整相关集 / data-server | `timeout 180s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_custom_runner tests.test_strategy_sandbox tests.test_strategy_sandbox_lifecycle tests.test_strategy_sandbox_review tests.test_strategy_candidate_protocol tests.test_strategy_implementation tests.test_strategy_runner -v`；**71通过、失败/错误/跳过0，33.800秒，退出0** | `/tmp/rev007-python-host.log`；含真实OS及原Runner兼容，不包括本次新增5方法 |
| 正式Runner生命周期新增 / data-server | `timeout 165s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_runner_lifecycle -v`；**2通过、失败/错误/跳过0，122.762秒，退出0** | `/tmp/rev007-runner-lifecycle-first.log`；真实断开和完整120秒，无加速时钟；之后仅将动态select导入改为等价静态import，未因纯导入形式重复120秒测试 |
| Java/真实集成 / backend | `timeout 720s mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest=StrategyImplementationIntegrationTest,StrategyTemplateIntegrationTest,StrategyRunnerProtocolTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyIdentityServiceTest,StrategyRuntimeQueryServiceTest -Dsurefire.failIfNoSpecifiedTests=false test`；**134通过、失败/错误/跳过0，退出0，总时6分17秒，11:13:55结束** | `/tmp/rev007-java.log`及Surefire；7类数量按执行顺序6/18/43/5/54/2/6。TemplateIntegration54项306.566秒，含真实隔离MySQL/Redis、Java/Python/OS/H及Gateway/Chrome原读；隔离证据目录`/tmp/s02-integration-3644787123158239785` |
| R1规模回归新增 / data-server | `timeout 60s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_custom_runner_review -v`；**3方法：1通过、2方法失败（3处断言），错误/跳过0，1.003秒，退出1** | `/tmp/rev007-python-scale.log`；在Java结束后串行执行，控制1000股票VALID，2000/10000股票及10000持仓均INPUT_LIMIT。为待FIX真实失败回归，不冒充通过 |
| 前端既有逻辑 / 根目录 | `node --test frontend/tests/strategy-history.test.cjs frontend/tests/strategy-identity.test.cjs frontend/tests/strategy-runtime.test.cjs`；3文件通过、失败/跳过0，1.952秒，退出0 | `/tmp/rev007-frontend.log`；文件级数量，非额外3个浏览器场景；前端产品无修改 |

环境中断及探索证据分列：外层受限环境最初完整Python命令180秒超时、核心10项命令120秒超时（退出124），无完整断言汇总，均记NOT_RUN而非通过；日志`/tmp/rev007-python.log`、`/tmp/rev007-python-core.log`，宿主重跑结果见上表。首次临时规模探针的1000控制曾与120秒生命周期误并行而BUSY，不能归因为容量/产品缺陷；该探针其余2000/5000/10000输入失败只作线索，最终以串行回归为准（`/tmp/rev007-universe-probe.log`）。Java日志中的`injected edge failure`为测试主动SQL故障，最终134项全绿。没有删除失败日志或将分次定向结果相加虚增数量。

未覆盖：跨平台/多租户隔离、live或全部历史来源、G4实际清理/G5整阶段出口、D6/D7，修复后的容量/新构建/资源兼容（本次未修复），以及§6不可用的图taint/PDG查询。原实现自检历史仍保留在实施任务，不作本次独立执行证据。

<a id="gitnexus"></a>
## 6. GitNexus、影响分析及自检边界

MCP工具本次未暴露，按仓库规则使用Docker CLI。启动索引为c10c98b，先单写入器`gitnexus-docker analyze --index-only --pdg`刷新至2ad1aab，退出0、36.4秒，51818节点/245760边/746集群/1267流程；`runnerIdentity=current`、无incompleteReasons。§2精确范围的compare模式detect_changes映射38文件/70符号/0流程、low；这不表示真实低风险。

主审已调用`context StrategyCustomRunner`核实继承/测试消费者；`impact evaluate`存在同名误配，`run_candidate/checkRuntime/_invoke`精确目标未找到，API line43 PDG目标未找到。CLI无`explain/pdg_query`且MCP不可用，**自动taint/control/data-dependence检查未完成，未声称覆盖**；源码逐项核对输入→进程、授权、提交及真实OS/SQL/HTTP测试为本次退化依据。初次FTS Method索引build-failed，末次完整重建恢复FTS；vector不可用、跨语言字段漏推断及入口/分支/深度裁剪仍在，空图/空流程不能作安全证明。初次日志为`/tmp/rev007-index-before.json`、`rev007-index-refresh.log`、`rev007-context-custom.txt`、`rev007-changes.txt`、`rev007-impact*.txt`、`rev007-pdg-api.txt`。

新增测试源码固定后，收尾增量`analyze --index-only --pdg`退出1，停在load-graph且无明确错误说明；随后唯一writer执行`gitnexus-docker analyze --force --index-only --pdg`，退出0、37.5秒，恢复62791节点/144397边/749集群/1267流程，未注入AGENTS/Skills。`status --json`在2ad1aab显示up-to-date、runnerIdentity current、incompleteReasons空、graph/FTS available、vector unavailable、contentDrift current（1344覆盖文件）。`detect_changes --scope all`退出0，12跟踪文件/37符号/0流程、low；漏未跟踪成果的边界由完整Git16路径补核，`context StrategyRunnerLifecycleTest`精确找到新增未跟踪测试类及两项测试方法。日志主存`/tmp/rev007-index-final.log`、`rev007-index-rebuild.log`、`rev007-index-status-final.json`、`rev007-detect-final.json`、`rev007-context-new-tests.txt`；之后仅本任务Markdown收尾，不为文档漂移再重建。

静态自检通过并在最终文档补录后复核：`git diff --check`；3新增Python文件AST；13个受影响Markdown中82个新增/变动本地链接及锚点；16成果路径（12跟踪修改、4未跟踪且未忽略）、暂存0。未改生产源码、旧制品、baseline/ROADMAP/plans/AGENTS/Skills。摘要存`/tmp/rev007-static-check.json`。最终交接状态`/tmp/rev007-index-status-handoff.json`为stale，但runnerIdentity current、无incompleteReasons；内容漂移仅本TASK一个Markdown，无代码漂移，按规范不再重建。

## 7. 结论及成果沉淀

**独立审查结论FAILED / NOT READY。** R1为HIGH且可在合法规模稳定复现，G3不得通过；OS边界/正式断开及120秒回收、原事务/H小范围真实链等明示场景通过，不构成完整范围通过。独立验证与G3业务门槛记FAILED，小范围真实依赖集成仍为PARTIAL；整模块实现保持PARTIAL，详见[STATUS](../../STATUS.md)。

本REVIEW任务已完成源码/复用/影响核验、实际测试代码及独立执行、问题归属和知识收尾，故DONE；原实施保持REVIEW，ISSUE-027 OPEN。已同步S-04/05关键限制、S-06/07证据导航、能力目录、Runner/受限检查契约中的已知限制、ISSUES/STATUS/CURRENT及原实施等待条件。未改变正式10000上限、设计或路线；其余已核验的固定实现/版本/运行契约无新规则变化，无需机械重写。没有把本任务完成写成整个S模块或D5完成。

<a id="handoff"></a>
## 8. 串行交接检查点

- 当前无活动开发/写入任务；上一任务本REV-007 DONE/FAILED。下一建议[TASK-FIX-002](../S/TASK-FIX-002.md#handoff)仅PLANNED，未执行修复；授权后先复现R1，再评估容量/资源及新固定构建方案。ISSUE-027修复并独立复验前，TASK-S-05-003保持REVIEW；G4/G5/D6/D7未启动。
- 实际分支/HEAD仍为`master@2ad1aabd13f82b6609fac567d31fa7f345728617`，原G3已提交；本次全部测试/文档未提交、未暂存，无stage/commit/push授权。保护完整工作区和下列未跟踪成果，禁止reset/clean覆盖；/tmp仅辅助日志，持久结论与可复跑命令/测试主存在仓库。
- 未提交保护清单（16路径）：新增`data-server/tests/strategy_runner_lifecycle_fixture.py`、`test_strategy_runner_lifecycle.py`、`test_strategy_custom_runner_review.py`（后2项同tests目录）；新增`docs/development/tasks/S/TASK-FIX-002.md`；修改`docs/development/tasks/integration/TASK-REV-007.md`、`tasks/S/TASK-S-05-003.md`、`CURRENT.md`、`STATUS.md`、`ISSUES.md`（后4项相对docs/development）；修改`docs/contracts/strategy-runner-v1.md`、`strategy-custom-check-v1.md`；修改`docs/knowledge/capabilities/INDEX.md`及`docs/knowledge/modules/S/S-04.md`、`S-05.md`、`S-06.md`、`S-07.md`。
- 本次测试/服务及索引写入均已结束；procfs核对正式Runner夹具、S02/S04隔离证据目录对应服务均无遗留进程。不终止或接管启动前已存在的服务/PID547159。生产能力默认关闭，未连接默认业务库或开启部署；索引和静态结果见§6，不把缓存/target/pyc纳入成果。
