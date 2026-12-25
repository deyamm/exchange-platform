# TASK-FIX-001 D5/G1服务死亡回收与严格候选协议修复

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-FIX-001 / FIX / **DONE；REV-006独立复验PASSED，仅本修复范围** |
| 阶段 / 归属 | D5/G1，S-04策略实现与接入管理 |
| 来源 | [TASK-REV-005发现R1/R2](../integration/TASK-REV-005.md#findings)，ISSUE-025/026；原实施任务[TASK-S-04-002](TASK-S-04-002.md#handoff)仍等待修复及独立复验 |
| 建档基线 | `master@77339a859779c4c60a569206958c0529be7922f5`加REV-005未提交测试/文档；启动重核Git及其检查点，不覆盖已有成果 |
| 授权边界 | 2026-12-25用户明确授权本FIX的project-start、task-development、必要测试/复用判断/自检及task-closeout，并创建下一建议TASK但不启动；不含G2、重大设施选型或Git暂存/提交/推送 |

## 2. 目标、依据与边界

修复已被真实验证证伪的G1可靠回收及严格请求解析，使候选执行在服务异常死亡时及时终止、释放资源，任何歧义协议在进入隔离执行器前被拒绝。依据[有效D5计划G1](../../plans/TASK-KNW-007.md#groups)、[受限检查契约](../../../contracts/strategy-custom-check-v1.md)、投资概要§6.6和SEC-007/008、TEST-009/010。

只修G1，不实现上传/开发端登记、S-02新来源、正式Runner、清理或全D5出口。S-04仍独立于P/H/B对象；候选检查不能写可引用版本、模板、业务状态、决策或资产。默认关闭与两端专用权限保持。

## 3. 已知失败与完成要求

| 问题 | 已有证据及修复门槛 |
| --- | --- |
| ISSUE-025 / HIGH | `strategy_sandbox._command/run_candidate`仅依当前Bubblewrap0.4.0 `--die-with-parent`未覆盖启动期服务SIGKILL。REV-005最终2ms轮询、三次定向及50项合并均有回收失败；固定样例父死3秒仍见活动后代。须覆盖进程创建/namespace准备/候选已加载/返回前后窗口，证明进程、FD、源码内存生命周期和并发锁可靠终止/释放，后续合法检查恢复；不能依测试自己清理或放宽原断言解决 |
| ISSUE-026 / MEDIUM | `strategy_candidate_api.check_candidate`原始JSON交Pydantic时丢失重复键，`Literal[1]`接受true/1.0。实际授权HTTP四个子场景预期422实际200且进入执行器。须拒绝顶层及任意嵌套重复键、非整数schemaVersion、未知字段/错误类型/超限，并验证执行器从未被调用；合法Java请求不变 |

## 4. 复用与影响判断

优先兼容修正现有launcher/worker/API/schema，复用已有固定profile、sealed memfd、有界双输出及候选检查协议；复用已有严格JSON duplicate-key helper思路和既有测试工具，不新建CAP或通用调度/容器平台。CAP-01/02和S-04现有观测存储直接复用，BUILTIN声明/validator及D4固定制品源码身份不改。

修复前核对能力目录、S-04知识及实际源码，使用GitNexus impact辅助分析关键执行边界；已知图误连/FTS退化不能替代源码。沿Java候选Client→Python API→编排→launcher→worker/SDK和原静态调用做兼容核验。若可靠方案需新服务、控制权限、镜像/VM或重大部署变化，先形成具体可审阅方案并按实际授权处理；不把本文件当选型批准，也不降级为普通子进程。

## 5. 有效实施计划

1. 重核REV-005测试、进程、Git及索引；先运行已有失败回归，保留原结果。明确启动期死亡窗口中存活者及受控资源，不能从单次20ms采样通过推断消失。
2. 比较现有环境可实现的最小可靠回收机制，明确服务/受信监护/隔离进程的父子与资源所有权、启动握手、异常死亡行为和失败关闭。先给可复验方案，再实现；不在多线程服务中加入不安全的preexec回调或仅Python finally兜底。
3. 在原始HTTP字节层做严格解析及schema token类型检查；支持既有受信请求，非法输入不进入执行器、无候选/版本半记录或敏感回显。
4. 补足启动/已加载死亡、并发锁、FD/内存源码回收、真实客户端断开及后续合法检查。保留REV-005回归的严格断言，测试自己的finally清理只用于避免失败残留。
5. 运行必要Python/Java真实回归，自检后更新知识、问题与检查点；对改动后的安全边界安排独立复验，未经独立通过不解除G1等待条件或开放G2。

## 6. 验证门槛

| 维度 | 入口及独立预期 |
| --- | --- |
| 严格HTTP解析 | `tests.test_strategy_candidate_protocol`四个子场景全部422且执行器未调用；补合法整数1、未知/超限/嵌套值及Java兼容，不用执行器替代证明OS安全 |
| 真实OS与回收 | `tests.test_strategy_sandbox`及新增针对方案的可控窗口测试；服务SIGKILL、取消、超限后无活动后代、FD/并发锁无泄漏，无宿主可执行源码副本，后续合法样例成功。启动竞态需重复验证并保留实际计数，不能只改采样时机 |
| Python既有回归 | 既有py311、data-server下`tests.test_strategy_implementation tests.test_strategy_runner`；固定身份/声明/参数/阶段输出、资源/SDK拒绝及旧BUILTIN通过 |
| Java真实链 | backend下既有离线Maven复用`StrategyImplementationIntegrationTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyRunnerProtocolTest,StrategyTemplateIntegrationTest`；仅临时MySQL/Redis与样例，真实Java→Python→OS→观测/原读，不访问默认业务库/live |
| 验收与独立性 | G1安全修复自检和必要独立复验分别记录。全部问题修复并独立通过后才可关闭ISSUE-025/026，解除TASK-S-04-002等待；整个S-04/D5状态另判 |

## 7. 实际实现、复用与自检

启动基线为`master@120ce820560c4adf0b69db20fbc1647f955f299e`，工作区/暂存为空，REV-005成果已提交。本窗口唯一写入任务为本FIX。GitNexus MCP/CLI可用，启动索引77339a8到HEAD仅测试/Markdown变化，生产源码未变；runner=current、incompleteReasons为空，FTS不可用且query/impact存在错连，真实边界以源码/HTTP/OS核验。

回收方案：保留Bubblewrap、worker、SDK和sealed memfd，以**每次检查的受信短生命周期监护进程**兼容扩展launcher，不新增常驻服务/权限/设施。监护先启用Linux subreaper，再启动bwrap；服务独占存活管道写端，监护读到EOF即终止并wait全部直属/收养后代，覆盖服务在监护启动前后、bwrap namespace准备及候选已加载时死亡。监护持有同一flock直到全部回收，源码FD仅交给bwrap并尽早关闭；正常/取消/异常也走同一回收，独立墙钟兜底。不依赖服务finally或不安全preexec回调，不放宽候选OS限制；监护文件纳入环境身份。用可控启动/加载/返回窗口、重复原回归和真实网络断开验证。

方案比较：仅给服务子进程设置PDEATHSIG/killpg仍不能可靠覆盖bwrap启动期的中间进程、session变化及服务SIGKILL；多线程服务preexec不安全。常驻容器/cgroup管理器会增加部署控制面，当前不必引入。选择已有Linux/procfs上的短生命周期subreaper；先建立父死管道，再启动监护，未执行任何候选前启用收养能力，消除对单个进程安装PDEATHSIG时机的依赖。

根因确认：bwrap的die-with-parent不能保证服务死亡时所有namespace准备进程都已安装死亡约束；服务SIGKILL也无法执行Python finally。Pydantic直接JSON绑定在校验前合并重复键，Literal等值判断将true/1.0当作1。两项均在改生产代码前使用原回归重现。

实际代码：`app/strategy_runtime/guardian.py`实现受信subreaper、EOF监视、独立watchdog与kill/wait后代；`strategy_sandbox.run_candidate`通过CLOEXEC管道、显式pass_fds与同一flock交接，不用preexec、不杀监护提前释放锁，传递后关闭服务源码memfd；monitor文件纳入`environment_identity`。保留`bwrap-check-v1`候选限额和worker/SDK，环境digest自然变化，历史观测不改。`strategy_candidate_api`复用已有`_unique_object/_invalid_constant`，在原UTF-8字节层严格解析再绑定；schema加before-validator检查整数token。非法信封不调用执行器、不回显原文。

复用结论：CAP-01/02、现有声明/参数/精确权重、selector双输出限额、sealed memfd与S-04观测直接复用；launcher/API/schema兼容扩展，无新CAP/依赖/常驻服务/部署控制权限，未修改已固定的D4运行源码与制品。未复用采集Registry/BackgroundTasks作安全调度。Java候选Client实际URI、专用12秒超时和int schemaVersion与Python兼容；无公共响应字段或SQL迁移变化。

自检覆盖职责/安全/版本：候选代码仍仅在真实bwrap内运行，监护不导入候选、无业务凭据；服务写端不传给监护/bwrap，监护启动前死亡的EOF持久可见，锁随监护保持到最后后代死亡。PID仅针对监护尚未reap的直属/收养子进程，避免对复用PID误杀。失败仍只产生观测，无实现/模板/策略/资产/状态半提交。直接Python检查无需P/H/B对象，BUILTIN来源及原validator保持。当前支持现有Linux/procfs/subreaper，未声明其他内核、多租户或监护自身遭外部SIGKILL/主机故障的容灾。

## 8. 验证证据

日期2026-12-25（Asia/Shanghai），基线120ce82加本FIX工作区；现有py311（3.11.15）、Bubblewrap0.4.0/libseccomp、JDK17及Maven离线缓存。真实OS/HTTP和临时服务经宿主执行权限运行，无依赖安装、默认业务库/live数据或生产配置变化；Python OS回归与Java候选链串行，避免并发锁互相干扰。

| 检查 | 命令 / cwd与结果 |
| --- | --- |
| 修复前原样复现 | data-server：`timeout 90s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_sandbox.StrategySandboxTest.test_service_death_reclaims_process_and_memory_source tests.test_strategy_candidate_protocol -v`；3方法/5断言失败、error0/skip0，退出1，3.121秒。服务死亡3秒仍有活动后代，原4个HTTP子场景预期422实际200；原测试断言未修改 |
| 首轮既有合并 | data-server：同解释器`-B -m unittest tests.test_strategy_sandbox tests.test_strategy_candidate_protocol tests.test_strategy_implementation tests.test_strategy_runner -v`；50项通过，failure0/error0/skip0，退出0，15.164秒；`/tmp/fix001-python-first.log` |
| 新回归开发过程 | 首轮生命周期8方法中4失败：pre-guardian夹具以文件运行时错误导入FastAPI模块、ASGI线程后代观测只读主线程，属测试夹具错误；第二轮15/15死亡窗口及断开回收断言通过，后续合法请求测试因HTTPConnection不支持with报1个TypeError。修正夹具导入、遍历全部task children及连接closing；未放宽回收时限/断言。日志`/tmp/fix001-lifecycle-first.log`、`/tmp/fix001-lifecycle-second.log`保留，不计通过证据 |
| Java真实链及兼容 | backend：`mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest=StrategyImplementationIntegrationTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyRunnerProtocolTest,StrategyTemplateIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false test`；**112项通过，failure0/error0/skip0，退出0，BUILD SUCCESS，5分51秒**。实现集成10、声明43、草稿6、Runner协议5、模板集成48；`/tmp/fix001-java.log`。真实Java→Python→OS→SQL观测/原读、五骨架、损坏响应/输出/限额拒绝及旧内置/模板/发布/H协作适用回归，不称完整D5出口 |
| 最终Python合并 | data-server：`timeout 120s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_sandbox tests.test_strategy_sandbox_lifecycle tests.test_strategy_candidate_protocol tests.test_strategy_implementation tests.test_strategy_runner -v`；**56项通过，failure0/error0/skip0，退出0，21.090秒**；`/tmp/fix001-python-final.log`。五死亡窗口共15/15次、真实TCP断开后2秒内回收及同服务下一合法请求、FD/memfd/锁恢复和原实现/Runner回归全部通过 |
| 原服务死亡定向重复 | data-server：`timeout 60s /home/deyam/anaconda3/envs/py311/bin/python -B -`，用unittest.TestSuite重复加载原`tests.test_strategy_sandbox.StrategySandboxTest.test_service_death_reclaims_process_and_memory_source`10次；**10/10通过，failure0/error0/skip0，退出0，2.035秒**，`/tmp/fix001-death-repeated.log`。原测试文件未修改，保持2ms启动观测和父死3秒断言；与五窗口15次分列，不把同一用例重复计成新增业务场景 |

新增`test_strategy_sandbox_lifecycle.py`在每个产品断言后才执行failure containment；`strategy_lifecycle_fixture.py`只为测试暂停监护exec/结果返回，生产代码无测试开关。五窗口×3次包含服务死亡前暂停实际bwrap进程，namespace窗口要求至少两个真实bwrap；已加载窗口观察真实worker nanosleep，不能以仅有监护/启动失败充数。监护exec前服务死亡后先断言第二服务BUSY，随后释放测试barrier，产品回收后合法调用PASSED；真实TCP断开需在2秒内回收（小于5秒墙钟）并在同ASGI服务成功检查。另有连续8轮成功/非法输出后FD总数不增长、服务无candidate memfd和下一合法检查验证。

严格协议HTTP测试只替代执行器以断言非法请求零调用，不当作OS证据；合法Java/OS链另记。已通过样例不代表完整G3/G5、真实历史数据来源、全站IAM或生产多租户安全。

图核验：MCP `list_repos/query/context/impact/api_impact/detect_changes`和CLI状态可用；精确run_candidate context定位`inspect_candidate`消费者，但impact/query有明显跨域错连、API图未识别Java HTTP消费者。最终单writer `gitnexus-docker analyze --index-only --pdg`退出0，索引120ce82、时间2026-12-25T09:41:29.727Z，60,348节点/234,310边/737社区/1262流程，runner=current、incompleteReasons为空；FTS build-failed仍未修复。新增源码/测试已在本次索引内，之后仅Markdown收尾变化，status stale不能当源码未覆盖。`detect_changes(scope:all)`仅10个已跟踪文件/2符号/0流程、LOW，遗漏launcher及未跟踪文件影响；不能据此缩小回归或声称零影响，以实际16路径清单、源码/Java跨语言和真实OS回归补足。没有为FTS扩围、覆盖AGENTS/Skills或提交派生索引。

<a id="handoff"></a>
## 9. 收尾与独立复验检查点

本次开发证据与必要独立复验分开。[TASK-REV-006](../integration/TASK-REV-006.md#verification)于2026-12-25在`befcf22`独立复验PASSED，ISSUE-025/026已验证关闭，本FIX及原TASK-S-04-002明示G1范围转DONE。REV-005历史FAILED保留；默认配置仍关闭，未部署或启用接口。G2～G5和S-04完整模块/D5整阶段未完成。P-01仍PAUSED、REV-001未启动。

完成层级：本FIX代码/开发自检主存§7～8，后续独立安全结论主存REV-006，不相互冒充。本修复完成不提升整模块验收；STATUS继续PARTIAL，不改ROADMAP及正式设计。当前无活动写入任务，唯一下一建议[TASK-S-04-003](TASK-S-04-003.md)为PLANNED，仅建档待授权。

本FIX实施基线为`master@120ce820560c4adf0b69db20fbc1647f955f299e`；REV-006启动重核时FIX的16路径已在`befcf22988775b7c4afe99a2b2a6b9b6c64c2c10`，工作区干净。当前未提交/进程/索引及下一动作唯一见[REV-006检查点](../integration/TASK-REV-006.md#handoff)，不再把下列开发窗口清单当当前未提交事实。

完整保护清单（16路径）：修改`data-server/app/api/v1/strategy_candidate_api.py`、`app/schemas/strategy_candidate.py`、`app/service/strategy_sandbox.py`、`tests/test_strategy_candidate_protocol.py`（后3项相对data-server）；新增`data-server/app/strategy_runtime/guardian.py`、`tests/strategy_lifecycle_fixture.py`、`tests/test_strategy_sandbox_lifecycle.py`（后2项相对data-server）；修改`docs/contracts/strategy-custom-check-v1.md`、`docs/knowledge/capabilities/INDEX.md`、`docs/knowledge/modules/S/S-04.md`、`docs/development/CURRENT.md`、`ISSUES.md`、`STATUS.md`、`tasks/S/TASK-FIX-001.md`、`tasks/S/TASK-S-04-002.md`（后4项相对docs/development）；新增`docs/development/tasks/integration/TASK-REV-006.md`。4个新增文件未被忽略，暂存为空；/tmp日志及索引是派生辅助，不入Git。无生产部署/数据库迁移或下一任务启动。

最终进程核对：本窗口启动的Maven/Python/临时MySQL/Redis/监护及候选均已退出，无本窗口遗留活动服务。匹配到启动于16:45:51～52（早于本FIX测试）的Codex外层sandbox/bwrap和Python链（547137/547153/547155/547159），不是`/usr/bin/bwrap`候选或guardian，未终止、未声明由本窗口清理。源码AST、变更Markdown本地链接/锚点、16路径范围、空暂存及`git diff --check`核验；详细测试结果以上表为准，不把静态检查当独立安全验收。
