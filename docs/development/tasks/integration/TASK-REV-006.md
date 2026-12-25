# TASK-REV-006 D5/G1回收与严格协议修复独立安全复验

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-006 / REVIEW / **DONE；独立结论PASSED，仅D5/G1明示范围** |
| 阶段 / 对象 | D5/G1，S-04候选检查安全修复；不是D5整阶段出口 |
| 实施及问题 | [TASK-FIX-001](../S/TASK-FIX-001.md)、[TASK-S-04-002](../S/TASK-S-04-002.md)经本次独立通过转DONE；ISSUE-025/026已验证关闭 |
| 来源 / 授权 | 2026-12-25用户明确授权本任务project-start、按当前任务完成必要代码/测试/复用自检与task-closeout、生成下一建议TASK；按REVIEW边界执行独立复验，不启动G2或Git stage/commit/push |
| 独立性 | 后续授权窗口串行接收FIX工作区，独立核验源码与真实OS/HTTP/Java链；开发者自检不能替代结论 |

## 2. 范围、依据与基线

依据[D5计划G1](../../plans/TASK-KNW-007.md#groups)、[REV-005失败证据](TASK-REV-005.md#findings)、[受限检查契约](../../../contracts/strategy-custom-check-v1.md)、投资概要§6.6、需求§10.2.1.4.4/7及SEC-007/008、TEST-009/010。按project-start → task-review → task-closeout执行。

实际启动基线`master@befcf22988775b7c4afe99a2b2a6b9b6c64c2c10`，工作区及暂存为空；FIX的16路径成果已提交，审查精确范围为`120ce820560c4adf0b69db20fbc1647f955f299e..befcf22988775b7c4afe99a2b2a6b9b6c64c2c10`，无需merge-base推断。旧FIX交接的未提交说明是历史事实，不当作当前状态。核心文件为`strategy_sandbox.py`、`strategy_runtime/guardian.py`、`strategy_candidate_api.py`、`schemas/strategy_candidate.py`及对应测试。保护全部FIX成果，不reset/stash/clean；代码变化后重新界定审查范围。

只验证G1修复及必要旧功能回归；不启动上传/开发端正式登记、模板生成、正式Runner、清理或G2～G5。S-04候选观测仍不能形成可引用版本、运行状态、决策或资产。

## 3. 复用、职责及关键审查点

- 复核保留Bubblewrap/libseccomp/worker/SDK/sealed memfd，新增每次调用的受信监护没有成为普通子进程降级或新常驻平台；CAP-01/02与原声明/参数/权重规则直接复用，无新CAP。
- 独立确认subreaper先于任何bwrap创建，服务写端唯一且无子孙继承；父死在监护启动前后均能检测；监护清理直属/收养后代时无PID复用误杀，全部回收前保留锁，源码FD/内存副本及时释放。
- 核对正常退出、返回窗口、异常、墙钟、取消、真实网络断开及服务SIGKILL；不得依赖测试finally杀残留才通过，不能只靠宽采样偶然通过。候选OS权限、限额和默认关闭/双端专用授权保持；环境digest包含监护且不重写历史。
- Python原始UTF-8 JSON层拒绝顶层/任意嵌套/转义同名重复键、非整数schemaVersion、错误信封、未知字段与超限；非法信封不调用执行器，响应无候选源码/异常/密钥。严格HTTP解析的执行器替代测试不作为OS安全证据。
- Java候选Client→Python→监护→OS→观测原读真实兼容，旧BUILTIN/模板/发布/Runner正常。候选检查不创建业务版本/模板/P/H/B对象，远程调用不持有长事务，S-04无需P/H/B可独立检查。

## 4. 必要验证与证据

| 场景 | 入口及独立预期 |
| --- | --- |
| 原失败回归 | `tests.test_strategy_sandbox.StrategySandboxTest.test_service_death_reclaims_process_and_memory_source`重复运行、保留实际次数；原2ms/3秒严格断言不放宽 |
| 生命周期/真实断开 | `tests.test_strategy_sandbox_lifecycle`，补独立设计的阶段/竞态探针，核对测试没有漏看ASGI线程创建的后代；监护exec前、bwrap启动/namespace、候选已加载、返回窗口，锁及FD/源码生命周期和下一合法调用成立 |
| 严格协议 | `tests.test_strategy_candidate_protocol`；原4个子场景及新增嵌套/类型/超限/合法整数兼容；执行器未调用与真实OS证据分列 |
| Python回归 | 既有py311，data-server下`-B -m unittest tests.test_strategy_sandbox tests.test_strategy_sandbox_lifecycle tests.test_strategy_candidate_protocol tests.test_strategy_implementation tests.test_strategy_runner -v`；单并发，避免和Java真实候选链抢锁 |
| Java真实链 | backend下既有离线Maven，`StrategyImplementationIntegrationTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyRunnerProtocolTest,StrategyTemplateIntegrationTest`；只用harness临时MySQL/Redis和受信样例，不访问默认业务库/live |
| 静态/知识 | GitNexus MCP/index/必要impact/detect_changes加源码核验跨语言/SQL，契约/知识/STATUS/ISSUES/CURRENT与实际结果一致，核对未跟踪/忽略成果与进程 |

所有命令、cwd、环境、退出码/数量、跳过和失败归因主存本任务。FIX自检仅作输入，不预填独立PASSED；本次实际结果在下节记录。

## 5. 结论门槛与交接

只选择PASSED / CONDITIONAL / FAILED之一；缺必要真实安全证据不能通过，阻塞发现不能用CONDITIONAL接受。两问题修复经独立通过才可CLOSED，才可分别判断FIX与原G1任务DONE。S-04模块仍需G2/G4等正式功能，D5仍需G2～G5，不能随G1复验升级整模块/阶段。

未通过则保留具体发现、责任、恢复条件及原任务REVIEW；必要时返回原FIX返工，不能自动启动无关任务。通过后仅建议/建档下一项G2并等待用户授权。独立审查任务DONE表示审查工作交付，结论另列。

已按project-start核对FIX检查点及实际Git；复用task-development的有效计划/复用判断/验证要求，并按task-review与gitnexus-review执行独立审查。P-01/REV-001不恢复。

## 6. 实际审查、代码成果与复用结论

独立读取精确16路径diff及生产调用链后，未发现此次FIX引入的阻塞缺陷。未修改生产代码或正式业务范围。本次实际代码成果是独立回归：新增`tests/test_strategy_sandbox_review.py`，兼容扩展既有`strategy_lifecycle_fixture.py`测试barrier，以及`test_strategy_candidate_protocol.py`的字节边界/脱敏断言；生产代码无测试开关。

- **进程与资源所有权**：源码确认subreaper设置先于bwrap创建，监护为单线程；kill仅针对尚未reap的直属/收养子进程，锁保留到kill/wait完成。真实procfs FD探针在候选加载后验证服务是唯一存活管道写端，监护/bwrap/worker无写端，只有服务/监护持宿主锁，服务/监护已释放candidate memfd。服务死亡后无活动后代，再次合法调用通过。
- **独立设计的竞态及兜底**：在监护实际`supervise`启用subreaper并完成首次EOF检查后、真实bwrap Popen前设置测试barrier，杀服务后验证第二服务BUSY，再释放barrier，5/5次产品自行回收。监护/watchdog探针让服务保持写端而停止交换，不依赖EOF或服务finally，真实监护6秒兜底在7秒断言内回收；服务仍存活，恢复交换后返回失败，后续合法调用通过。原五死亡窗口及真实TCP断开测试保持全部线程后代观测，产品断言早于测试finally清理。
- **协议**：原始UTF-8解码及object_pairs_hook先于Pydantic与执行器，拒绝任意嵌套/转义同名重复键、NaN/Infinity及非整数版本。新增真实HTTP解析断言包括恰好196608字节可解析、196609字节413、转义顶层同名键/1200层嵌套/未知敏感字段422且执行器零调用、无内容或密钥回显。此组仅替代执行器，不能充当OS安全证据。
- **Java及业务边界**：`StrategyCandidateInspection`整数1/camelCase与严格解析兼容；专用Client URI/授权及1秒连接/12秒读取超时不变。Service远程检查无长事务，Mapper仅写V17候选观测，成功样例不产生实现/模板/策略/运行或资产对象；原观测读取无需Python。guardian改变当次environment摘要，旧观测/BUILTIN/已固定D4制品保持原身份。
- **复用判断与自检**：直接复用CAP-01/02、现有声明/参数/精确权重、Bubblewrap/libseccomp/worker/SDK/sealed memfd及既有测试harness；launcher/API/schema是FIX的兼容扩展，无新CAP/重要设施/常驻服务。新增测试复用已有进程身份及failure containment helper，保留原2ms/3秒断言、已有安全探针与实际首用链，不镜像实现文本、不用测试清理替代回收。按职责、语言规范、版本/事务、安全、完成门槛及最小变更自检通过。

<a id="verification"></a>
## 7. 独立验证证据

日期2026-12-25（Asia/Shanghai）；基线`befcf22988775b7c4afe99a2b2a6b9b6c64c2c10`，生产源码未修改，加上述3路径测试增量。Python3.11.15（既有py311）、Bubblewrap0.4.0/libseccomp、JDK17.0.15及Maven离线缓存；OS/HTTP/临时服务经宿主执行权限运行。无依赖安装、生产配置/数据库迁移、默认业务库/live访问。Python真实OS与Java候选链串行，不竞争宿主flock。

| 场景 / cwd | 本次命令及实际结果 | 证据与边界 |
| --- | --- | --- |
| 外层沙箱首轮Python / data-server | `timeout 120s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_sandbox tests.test_strategy_sandbox_lifecycle tests.test_strategy_candidate_protocol tests.test_strategy_implementation tests.test_strategy_runner -v`；OS项多处失败，HTTP harness停滞，退出124，无完整汇总 | `/tmp/rev006-python-initial.log`；外层namespace/socket约束，未计通过，宿主同范围另验 |
| 外层沙箱首轮Java / backend | 下行相同Maven命令；56项记录，failure0/error2/skip0，退出1、BUILD FAILURE；54项规则通过，两集成setup的freePort抛SocketException“不允许的操作” | `/tmp/rev006-java.log`；明确环境错误，不作为产品安全失败或真实集成通过 |
| 宿主首次Python / data-server | 既有py311执行首行相同五模块命令；56项通过，failure0/error0/skip0，退出0，21.174秒 | `/tmp/rev006-python-host.log`；本次独立重跑，非FIX自检继承 |
| Java真实链 / backend | `mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest=StrategyImplementationIntegrationTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyRunnerProtocolTest,StrategyTemplateIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false test`；**112项通过，failure0/error0/skip0，退出0，BUILD SUCCESS，5分10秒** | `/tmp/rev006-java-host.log`；实现集成10、声明43、草稿6、Runner协议5、模板集成48。临时MySQL/Redis、真实Java→Python→guardian→OS→SQL观测/原读及旧模板/发布/H适用协作；日志中注入SQL异常为通过的回滚场景 |
| 新协议测试 / data-server | `timeout 30s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_candidate_protocol -v`；6项通过，failure0/error0/skip0，退出0，0.231秒 | `/tmp/rev006-protocol.log`；真实HTTP auth/body/schema，执行器替代分列 |
| 新OS独立探针 / data-server | `timeout 45s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_sandbox_review -v`；3项通过，failure0/error0/skip0，退出0，7.368秒 | `/tmp/rev006-review-probes.log`；FD实际所有权、subreaper后首次spawn前死亡5/5次、服务停止交换watchdog；全部先断言再清理 |
| 原失败用例重复 / data-server | `timeout 45s /home/deyam/anaconda3/envs/py311/bin/python -B -c 'import unittest; name="tests.test_strategy_sandbox.StrategySandboxTest.test_service_death_reclaims_process_and_memory_source"; suite=unittest.TestSuite(unittest.defaultTestLoader.loadTestsFromName(name) for _ in range(20)); result=unittest.TextTestRunner(verbosity=2).run(suite); raise SystemExit(not result.wasSuccessful())'`；**20/20通过，failure0/error0/skip0，退出0，3.886秒** | `/tmp/rev006-death-repeated.log`；原测试文件未变，保持2ms启动轮询及父死3秒断言，不把重复计成20种新业务场景 |
| 最终Python合并 / data-server | `timeout 120s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_sandbox tests.test_strategy_sandbox_lifecycle tests.test_strategy_sandbox_review tests.test_strategy_candidate_protocol tests.test_strategy_implementation tests.test_strategy_runner -v`；**60项通过，failure0/error0/skip0，退出0，28.023秒** | `/tmp/rev006-python-final.log`；原五死亡窗口15/15、pre-bwrap新增5/5、真实TCP断开2秒内回收/同服务恢复、FD/源码/锁、完整安全探针及旧实现/Runner；最终工作区权威合并结果，不与定向重复数相加虚增覆盖 |

本任务仅G1独立安全复验及适用真实候选链/旧功能回归PASSED。未运行G2上传/注册/发布自定义闭环、G3正式Runner/真实SDK来源、G4清理、G5完整D5出口或生产部署/多租户/其他内核验收；未修改前端，未重跑与本次无变化的浏览器/前端构建。限额是现有profile，不宣称cgroup或精确系统峰值；监护自身被外部SIGKILL/主机故障仍不在本边界。

## 8. 图核验、发现与结论

GitNexus MCP与Docker CLI可用。启动索引120ce82落后HEAD一个包含生产修复的提交，因此单writer执行`gitnexus-docker analyze --index-only --pdg`，退出0。新增测试后最终同命令刷新退出0，索引HEAD=`befcf22`，时间`2026-12-25T09:59:56.321Z`，60,486节点/241,467边/740社区/1262流程；CLI runner schema4/current、incompleteReasons为空，代码/测试已覆盖，后续仅文档收尾漂移，不再重建。

MCP精确UID `Function:data-server/app/service/strategy_sandbox.py:run_candidate`的context定位到`inspect_candidate`，源码确认describe/trial两次受限调用。CLI精确UID depth1 impact定位`inspect_candidate`及测试fixture main，另有匿名边；图CRITICAL/185流程/20模块包含明显M/A错连，不能当真实跨域范围或忽略关键执行边界。MCP仍返回旧commit/行号的缓存视图，未声称其已完全对齐；用CLI最新状态和生产diff/全文检索/实际链补核。API/guardian的explain均无taint finding，API controls返回解析/拒绝/执行的控制边，guardian controls为空；这些空结果不证明安全，逐行核验真实条件及FD行为。FTS build-failed仍存在，未扩围修复ISSUE-018。

`detect_changes`精确compare（120ce82..HEAD）只映射16文件/3类符号/0流程、LOW，遗漏关键函数；最终CLI `detect_changes --scope all`退出0，仅4已跟踪路径/1类符号/0流程、LOW，未跟踪测试和任务须按Git清单补核。不据此缩小范围或宣称完整graph-backed安全审查。工具参数初次不匹配已按实际schema改为target/mode查询，未把工具错误当结果。日志主存`/tmp/rev006-index-final.log`、`rev006-index-status-final.json`、`rev006-impact-cli.json`和`rev006-detect-final.json`，不入Git。收尾CLI状态再次核验退出0，HEAD一致、runner=current、incompleteReasons=[]，仅9个Markdown变更漂移（`/tmp/rev006-index-closeout.json`）；新增测试及夹具已索引，不为文档stale再重建。

**独立结论：PASSED。** 未发现本次修复引入的新阻塞问题，ISSUE-025/026的原失败已在当前源码上独立通过，允许CLOSED；REV-005历史FAILED及当时证据保持不变。FIX与原G1任务本次明示范围可DONE。S-04正式完整范围、G2～G5和D5出口仍未完成，STATUS三个模块级验证维度继续PARTIAL。

<a id="handoff"></a>
## 9. task-closeout与下一窗口检查点

本任务DONE，独立结论PASSED；更新FIX/G1当前完成判断、S-04知识/能力复用门槛、受限检查契约的已验证状态及STATUS/ISSUES/CURRENT。未变更ROADMAP/有效D5计划、正式设计、Context或Standards。仅关闭ISSUE-025/026，完整安全/部署缺口ISSUE-004/013等保留适用剩余范围。

唯一下一建议：[TASK-S-04-003](../S/TASK-S-04-003.md)，D5/G2统一接入及S-02三来源模板，**PLANNED，仅建档，未启动**；继续前必须获得用户授权并重核实际Git/本检查点。没有自动启用候选接口、开放上传、启动G2或恢复P-01/REV-001。

- 基线：`master@befcf22988775b7c4afe99a2b2a6b9b6c64c2c10`，启动干净。FIX旧16路径成果已在HEAD；本窗口未stage/commit/push，不reset/stash/clean。
- 本次未提交保护清单（13路径）：`data-server/tests/`下`strategy_lifecycle_fixture.py`、`test_strategy_candidate_protocol.py`及新增`test_strategy_sandbox_review.py`；`docs/contracts/strategy-custom-check-v1.md`、`docs/knowledge/modules/S/S-04.md`、`docs/knowledge/capabilities/INDEX.md`；`docs/development/`下`CURRENT.md`、`STATUS.md`、`ISSUES.md`、`tasks/integration/TASK-REV-006.md`、`tasks/S/TASK-FIX-001.md`、`tasks/S/TASK-S-04-002.md`及新增`tasks/S/TASK-S-04-003.md`。新增2路径不被忽略，暂存为空。
- 验证：本任务§7是当前证据主存；最终核对13路径（11修改/2新增）、新增未被忽略、空暂存、生产源码无diff；3个测试Python文件AST、362个Markdown本地链接/锚点及`git diff --check`全部通过。/tmp日志及构建/索引是派生辅助，不作为已提交成果。
- 进程：本窗口Python/Maven/临时MySQL/Redis/ASGI/guardian/候选及索引writer均已结束，无需下一窗口接管本任务运行进程。宿主只读核对唯一匹配Python为FIX已记录的PID547159（PPID547155，2026-12-25 16:45:51启动，早于本任务17:49启动），属既有外部链，未终止、未计作本窗口清理成果。
- 完成层级：仅REV-006、FIX及G1明示任务完成；S-04仍PARTIAL，G2/G3/G4/G5未启动，D5整阶段未验收。CURRENT无活动写入任务，仅保存本检查点及下一建议。
