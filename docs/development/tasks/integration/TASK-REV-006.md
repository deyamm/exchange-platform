# TASK-REV-006 D5/G1回收与严格协议修复独立安全复验

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-006 / REVIEW / **PLANNED，仅建档，未启动** |
| 阶段 / 对象 | D5/G1，S-04候选检查安全修复；不是D5整阶段出口 |
| 实施及问题 | [TASK-FIX-001](../S/TASK-FIX-001.md)、[TASK-S-04-002](../S/TASK-S-04-002.md)均待独立通过；ISSUE-025/026为本次复验目标 |
| 来源 / 授权 | 2026-12-25用户授权FIX收尾生成下一建议TASK；本文件不授权执行复验、G2或Git stage/commit/push |
| 独立性 | 后续授权窗口串行接收FIX工作区，独立核验源码与真实OS/HTTP/Java链；开发者自检不能替代结论 |

## 2. 范围、依据与基线

依据[D5计划G1](../../plans/TASK-KNW-007.md#groups)、[REV-005失败证据](TASK-REV-005.md#findings)、[受限检查契约](../../../contracts/strategy-custom-check-v1.md)、投资概要§6.6、需求§10.2.1.4.4/7及SEC-007/008、TEST-009/010。按project-start → task-review → task-closeout执行。

审查`master@120ce820560c4adf0b69db20fbc1647f955f299e`上FIX未提交的生产/测试/契约变化；启动必须重新核对实际Git、索引及FIX检查点，不能把未提交成果当已提交。核心文件为`strategy_sandbox.py`、`strategy_runtime/guardian.py`、`strategy_candidate_api.py`、`schemas/strategy_candidate.py`及对应测试。保护全部FIX成果，不reset/stash/clean；代码变化后重新界定审查范围。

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

所有命令、cwd、环境、退出码/数量、跳过和失败归因主存本任务。当前**未执行**任何审查或测试，无本任务结论/进程；FIX自检仅作输入，不预填独立PASSED。

## 5. 结论门槛与交接

只选择PASSED / CONDITIONAL / FAILED之一；缺必要真实安全证据不能通过，阻塞发现不能用CONDITIONAL接受。两问题修复经独立通过才可CLOSED，才可分别判断FIX与原G1任务DONE。S-04模块仍需G2/G4等正式功能，D5仍需G2～G5，不能随G1复验升级整模块/阶段。

未通过则保留具体发现、责任、恢复条件及原任务REVIEW；必要时返回原FIX返工，不能自动启动无关任务。通过后仅建议/建档下一项G2并等待用户授权。独立审查任务DONE表示审查工作交付，结论另列。

启动第一步：核对FIX最终检查点、Git清单与运行进程，读取task-review和必要GitNexus专用Skill，再独立设计并执行上述复验。当前无本任务写入权；P-01/REV-001不恢复。
