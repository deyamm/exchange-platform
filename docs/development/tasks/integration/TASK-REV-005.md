# TASK-REV-005 D5/G1受限检查与隔离边界独立安全审查

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-005 / REVIEW / **DONE，审查结论FAILED** |
| 阶段 / 对象 | D5/G1，S-04受限检查、开发资源和最小OS执行边界 |
| 实施任务 | [TASK-S-04-002](../S/TASK-S-04-002.md#handoff)，开发自检后等待独立安全结论 |
| 本次授权 | 2026-12-25用户明确授权本任务project-start、按D5计划执行必要开发/测试/自检及task-closeout、更新知识/状态并生成下一建议任务；按现有REVIEW范围执行G1独立安全核验，不启动G2。未授权Git暂存/提交/推送 |
| 独立性 | 本窗口接收已提交的G1成果，按task-review及gitnexus-review独立核对源码和真实验证；本次只修改复现/清理测试及审查文档，未修改生产实现，不把实施者自评当结论 |

## 2. 审查对象、依据与基线

只审D5/G1，不把G1通过写成D5出口、S-04整模块或多租户生产安全通过。依据[有效D5计划G1](../../plans/TASK-KNW-007.md#groups)、[实施任务§10](../S/TASK-S-04-002.md)、[受限检查契约](../../../contracts/strategy-custom-check-v1.md)、投资需求§10.2.1.4.4/7及概要§6.6，适用SEC-002～010、TEST-001～010及相关Java/Python/API/数据库/Git规则。

创建时基线为882e29e加G1未提交成果；本次实际启动基线为`master@77339a859779c4c60a569206958c0529be7922f5`，G1成果已提交，工作区/暂存区干净，未发现前窗口遗留业务测试/服务进程。审查差异为`882e29e..77339a8`；不reset/stash/clean或默认提交。GitNexus MCP已暴露，初始索引落后一提交，runner current、无incompleteReasons；刷新及图限制在本任务记录。图不替代源码、HTTP/SQL/OS验证。

## 3. 功能、模块职责与复用审查

- 五骨架覆盖四阶段/完整型，固定声明、参数通用规则、隔离业务校验和initialize/on_event/finish；有界SDK、上下文及输出契约一致，不把骨架当S-02模板。
- S-04可在没有P/H/B对象时完成候选检查；候选结果/身份/摘要独立保存，失败无可引用实现/模板，无状态/决策/资产提交。原观测GET无需Python。
- 复用CAP-01/02、既有声明/参数及精确权重校验，兼容旧BUILTIN来源/validator和D4固定摘要，不重复建立通用平台或新CAP。
- 候选Feign客户端仅拥有检查超时策略，不污染旧静态调用、模板/发布、Runner/H协作；默认关闭，不把内网或客户端自称身份当授权。

## 4. 接口、存储与一致性

核对Java/Python真实URI、严格字段/大小/重复键/类型、固定身份/摘要/checkId、两端能力验证与失败缺省。复核Java对环境/限额/声明/参数/输出的独立检查及损坏响应拒绝。

核对V17/Mapper的候选观测不会混入原版本检查、成为可引用版本或包含源码/参数/样例状态/异常/凭据；远程调用不持有长事务，原记录不可重算替换。使用现有harness临时MySQL/Redis及受控样例，不连默认业务库或live来源。

## 5. 独立安全检查重点

| 边界 | 必须自行核验的证据 |
| --- | --- |
| 加载全生命周期 | 导入、声明提取、接口检查、参数自定义校验、初始化/事件/结束均在同一真实OS机制内；主进程不import/exec候选 |
| 文件/凭据/网络 | 固定受信只读挂载、site-packages遮蔽、空环境、无业务工作区/宿主控制socket/网络；测试需捕获目标拒绝后返回合法结果，不能拿启动失败充数 |
| 内核限制 | namespace/caps/no_new_privs/seccomp及hard rlimits真实生效；fork/clone/exec/namespace/网络/写入不能扩权，不可用时拒绝执行 |
| 资源/回收 | CPU/内存/进程/nofile/写入/双输出/墙钟/并发，取消、异常、客户端断开、服务SIGKILL及下一次正常检查；sealed memfd无宿主可执行源码残留，FD/进程/锁无泄漏 |
| SDK/输出 | 只有已授权有限样例，无未来/未知资产字段扩权，无SQL/连接/任意读取；状态实例隔离；外部复核非法资产、NaN/浮点、精确权重与JSON形状 |
| 证据/部署限制 | 环境身份覆盖worker/SDK/launcher/解释器/bwrap/seccomp，限额与实际一致；采样RSS不冒充精确峰值，个人部署不冒充全站IAM/VM隔离/内核漏洞防护 |

若发现当前OS边界、调用授权或回收不可可靠满足门槛，给出具体阻塞及最小修复建议，不降低标准，也不直接授权新容器/VM平台或G2执行。

<a id="verification"></a>
## 6. 本次实际验证

2026-12-25（Asia/Shanghai），基线77339a8加本次测试修改；JDK17、Maven现有离线缓存、既有`/home/deyam/anaconda3/envs/py311/bin/python`（3.11.15）、Bubblewrap0.4.0及libseccomp。没有安装依赖、接默认业务库、live供应商或修改生产配置。Java harness使用临时MySQL/Redis、生产research/Feign/FastAPI/隔离检查及受信制品副本。

| 检查 | 实际命令 / cwd | 结果及边界 |
| --- | --- | --- |
| Python初次宿主独立复跑 | data-server：既有py311 `-B -m unittest tests.test_strategy_sandbox tests.test_strategy_implementation tests.test_strategy_runner -v` | 48项，47项通过、1项服务死亡回收断言失败，error0/skip0，退出1，16.476秒；`/tmp/rev005-python-host.log`。不能沿用实施任务的48项全通过结论 |
| Java真实检查链及兼容回归 | backend：`mvn -o -B -ntp -pl invest-research/invest-research-server -am '-Dtest=StrategyImplementationIntegrationTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyRunnerProtocolTest,StrategyTemplateIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false test` | **112项通过，failure0/error0/skip0，退出0，BUILD SUCCESS，5分50秒**；实现集成10、声明43、草稿6、Runner协议5、模板集成48。`/tmp/rev005-java-host.log`；五类骨架真实Java→Python→Bubblewrap→SQL、观测原读/不登记业务对象、损坏身份/输出/限额拒绝及既有模板/发布/H协作通过；不是全D5出口 |
| 启动期SIGKILL探针 | `/tmp/rev005-death-probe.py`：仅本任务受控sleep样例，观察两个bwrap后代后杀其服务父进程 | 5/5次在父死亡0.5秒后仍见活动bwrap后代；探针清理自己后代。该临时探针只补充定位，持久回归为既有测试的加强版；不推导宿主越权或候选已逃逸 |
| 最终定向启动竞态回归 | data-server：既有py311连续三次执行`tests.test_strategy_sandbox.StrategySandboxTest.test_service_death_reclaims_process_and_memory_source` | **3次均失败，error0/skip0，退出1，9.194秒**；均在3秒回收窗口结束仍见活动后代，`/tmp/rev005-death-repeated.log`。轮询2ms覆盖此前20ms可能遗漏的早期启动窗口。已补finally清理自己的后代并核对procfs启动时间；不靠测试清理掩盖产品断言 |
| HTTP严格协议新增回归 | data-server：既有py311 `-B -m unittest tests.test_strategy_candidate_protocol -v` | 2个测试/4个子场景均未拒绝，预期422、实际200，退出1；`/tmp/rev005-protocol-host.log`。真实HTTP鉴权/解析，**只替代执行器**以证明非法请求到达执行入口，不当作OS或Java真实集成证据 |
| 最终Python合并回归 | data-server：`timeout 90s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_sandbox tests.test_strategy_candidate_protocol tests.test_strategy_implementation tests.test_strategy_runner -v` | **50个测试方法：47项通过、3个方法失败（共5个失败断言），error0/skip0，退出1，15.459秒**；服务死亡1项、HTTP协议2方法/4子场景失败，既有实现/Runner回归通过。`/tmp/rev005-python-final.log`；最终代码的真实结果，不把两个HTTP执行器替代用例算OS证据 |

工作区沙箱内首跑受外层namespace/socket限制：Java临时localhost绑定报SocketException，Python HTTP测试挂起；本窗口核对完整参数后终止自己的挂起测试，再获准使用宿主权限复跑。它们不是通过证据。一次测试清理改进尝试因既有Python未提供`pidfd_open`而报AttributeError，已改回既有procfs并复验；一次20ms启动采样单次通过不能消除已有竞态，最终以2ms、连续三次失败及合并结果为准。

客户端断开的真实网络级专项、不同部署/内核的回收及完整G3/G5仍未验证。通过的OS拒绝/资源/SDK场景及112项Java回归只对该基线和受控样例成立，不能覆盖已失败的服务死亡门槛。

<a id="findings"></a>
## 7. 发现、责任及明确结论

**结论：FAILED，D5/G1未满足独立安全通过条件。** 本次审查工作可DONE，但不能解除TASK-S-04-002的等待条件，也不能进入G2或宣布S-04/D5完成。

| 发现 | 位置及可复现证据 | 严重度 / 具体影响与处理 |
| --- | --- | --- |
| R1 / ISSUE-025：服务死亡的启动期回收竞态 | `data-server/app/service/strategy_sandbox.py:30`的`--die-with-parent`及`:175`进程启动、`:194` finally回收；本任务§6已有测试、5次探针及3次最终定向复验 | **HIGH，阻止G1通过和G2接入**。看到两个bwrap后代的早期启动窗口杀掉服务父进程，3秒后仍有活动后代。服务SIGKILL时自身finally无法执行，当前部署机制没有满足所宣称的全生命周期回收；未证实为宿主权限逃逸。修复必须覆盖启动/已加载/退出各窗口、保持单并发及失败关闭，并证明不靠测试方杀残留进程才恢复。责任S-04，交下一FIX实施，不能把20ms偶然通过或放宽超时作为关闭依据 |
| R2 / ISSUE-026：直接Python检查的严格JSON缺口 | `data-server/app/api/v1/strategy_candidate_api.py:38`直接`model_validate_json`，`app/schemas/strategy_candidate.py:13`的`Literal[1]`；新增`tests/test_strategy_candidate_protocol.py` | **MEDIUM，阻止本任务严格协议通过门槛**。合法授权请求中顶层/嵌套重复键被最后值覆盖，`schemaVersion:true/1.0`均被当作1，4个HTTP子场景预期422实际200且进入执行器。Java入站的duplicate detection不保护直接Python端口。需在任何执行前严格解析原始JSON、拒绝重复键和非整数版本，保留合法Java调用及原BUILTIN兼容；下一FIX复验 |

两项均为未修复发现，不标RESOLVED/CLOSED。本窗口按REVIEW职责保留生产源码，实际代码交付是可重复的失败回归及测试自身清理。用户所要求的task-development分析、复用、测试和自检在本审查范围内执行；不为通用开发措辞扩展G2或临时另建隔离平台。下一任务只建档，不启动修复。全站IAM、部署/存储重大选型及G3/G5仍按ISSUE-011/013/004保留，普通修复建议不构成引入重要设施的批准。

## 8. 需求覆盖、职责、复用及自检

| 领域 | 源码与实际结论 |
| --- | --- |
| G1功能覆盖 | 五类骨架、固定函数签名、通用参数默认/类型/依赖、隔离加载/业务校验/生命周期、SDK样例及外部精确权重复核均有实现和相应通过子用例。全生命周期可靠回收及直接Python严格协议未满足，不能写G1完成 |
| 模块独立性/数据归属 | S-04候选链无需P/H/B对象；Java真实检查后SQL核对无实现版本、原版本检查、P/H主档产生，仅V17候选观测。远程调用不在长事务内；观察ID/摘要独立保存，GET不调Python。没有状态、决策或资产提交入口 |
| 复用 | 先核对能力目录CAP-01/02及S-04知识，再对照Controller/Service/Client/Mapper、Python编排及原声明/参数/权重源码。直接复用既有HTTP/持久化工程、参数与精确权重规则，兼容增加候选信任模式；旧静态调用仍默认BUILTIN/受信validator。CAP-10 Registry和CAP-13/14只参考，不充当沙箱；没有新增通用CAP/服务/框架 |
| 契约/版本/事务 | 独立Feign child context只限定候选超时，现有112项回归通过。固定身份/摘要与限额复核、V17白名单摘要保存及原读存在；G1没有可引用版本/模板，D4已固定算法源码/制品摘要未改。Java/Python实际URI和JSON/SQL用源码、真实调用补核，直接Python严格解析失败另列R2 |
| 安全边界 | 加载前hard rlimits/no_new_privs/seccomp、只读挂载/site-packages遮蔽、无业务环境/凭据、sealed memfd、有界双输出及只读样例输入有实现及适用通过测试。SDK64次读数是API约束，安全边界是预先收敛的数据和OS，不能把Python对象不可变性当安全隔离。R1阻断服务死亡回收；采样RSS不是精确峰值，不宣称VM/多租户/全内核安全 |
| 实际修改 | 仅新增HTTP严格协议回归、加强既有服务死亡测试的早期采样和失败清理；测试断言失败真实保留。业务实现、正式设计、生产配置及迁移不改；未运行G2/G3/G4/G5产品功能 |

<a id="gitnexus"></a>
## 9. GitNexus及审查方法限制

MCP `list_repos`可用；初始索引882e29e落后一提交，单writer Docker `analyze --index-only --pdg`退出0刷新至77339a8（2026-12-25T09:08:30.077Z），59,843节点/192,004边/1262流程，runner current、无incompleteReasons；FTS Method表建索引因WAL重命名失败，keyword search degraded，不能把命令退出0写成所有索引能力正常。

已实际执行`detect_changes(scope:compare,base_ref:882e29e)`（32文件/34符号/1262流程critical）、`context(run_candidate)`、upstream `impact(run_candidate,includeTests:true)`（173个直接项/截断）及锚定launcher文件的`explain`/`pdg_query(controls)`（均0项）。context/impact出现无关M/A/前端及事务关系和异常文件ID，不能把这些当真实依赖；空PDG/taint结果不证明无风险。实际生产调用由源码核对为候选API→编排→launcher/worker/SDK、Java候选链及旧声明规则调用方，原图截断/跨语言/DI/SQL限制沿ISSUE-018。

GitNexus skill建议的领域lens委派消息在本环境不可读，两位子代理均报告未开展审查，不能算独立意见；相应Python/OS及Java/协议/事务领域和架构/语言/完成门槛/简洁性检查由本窗口串行完成。没有借代理报告代替源码或执行证据。

最终单writer `analyze --index-only --pdg`退出0，索引时间2026-12-25T09:26:58.548Z、HEAD仍77339a8，59,909节点/228,988边/732社区/1262流程，runner current、incompleteReasons为空。FTS仍build-failed；新增两个文件（回归及FIX任务）已在索引本轮added计数中，之后仅收尾Markdown漂移，不再重建。末次`detect_changes(scope:all)`为9个跟踪文件/3符号/1262流程critical，甚至把审查Markdown章节映射到业务流程，仍不能证明真实影响；完整Git清单为11路径，含2未跟踪文件，以源码及实际回归补核，不为修FTS扩展任务。

<a id="handoff"></a>
## 10. 收尾与下一步

- 本任务交付独立审查结论FAILED、两项有证据发现、必要回归代码和知识/状态同步；任务DONE只代表审查工作完成。TASK-S-04-002仍REVIEW，待修复及独立复验；S-04实现PARTIAL、G1独立验证/验收FAILED、真实链集成仅适用范围PARTIAL，阻塞ISSUE-025/026。
- 下一建议[TASK-FIX-001](../S/TASK-FIX-001.md)仅PLANNED：修复G1服务死亡回收和严格协议，按失败样本先证明修复，再做独立复验；不启动G2或其他业务。修复完成不自动把全S-04或D5判完成。
- 起始/当前`master@77339a859779c4c60a569206958c0529be7922f5`；起始干净，旧G1成果已提交。未授权/未执行stage、commit或push。本次测试及文档成果留工作区，暂存为空，新增回归与TASK文件未被忽略；保护本次全部未提交路径，不reset/stash/clean。
- 完整保护清单（11路径）：修改`data-server/tests/test_strategy_sandbox.py`；新增`data-server/tests/test_strategy_candidate_protocol.py`、`docs/development/tasks/S/TASK-FIX-001.md`；修改`docs/contracts/strategy-custom-check-v1.md`、`docs/development/CURRENT.md`、`ISSUES.md`、`STATUS.md`、`tasks/S/TASK-S-04-002.md`、`tasks/integration/TASK-REV-005.md`（后五项均相对docs/development）、`docs/knowledge/capabilities/INDEX.md`、`docs/knowledge/modules/S/S-04.md`。无新增忽略业务成果；/tmp日志/定位探针及索引均为派生辅助，不入Git。
- 收尾核验：修改Markdown的本地文件链接、Python语法、REVIEW DONE/FAILED与下一FIX PLANNED/未启动、无活动CURRENT、允许路径及空暂存检查通过，`git diff --check`通过。最终宿主进程核对无本窗口Java/Python/临时MySQL/Redis/Bubblewrap遗留；原有服务保持。没有部署、迁移生产库或启动下一业务任务。
