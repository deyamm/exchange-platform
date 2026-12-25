# TASK-REV-005 D5/G1受限检查与隔离边界独立安全审查

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-005 / REVIEW / **PLANNED**，只建档，未启动 |
| 阶段 / 对象 | D5/G1，S-04受限检查、开发资源和最小OS执行边界 |
| 实施任务 | [TASK-S-04-002](../S/TASK-S-04-002.md#handoff)，开发自检后等待独立安全结论 |
| 本次授权 | 用户要求生成下一建议TASK文件；不构成本审查执行、修复、Git提交或G2启动授权 |
| 独立性 | 新独立窗口按task-review自行核对源码及必要真实验证；实施窗口结束写入后再启动，不以实施者自评代替独立审查 |

## 2. 审查对象、依据与基线

只审D5/G1，不把G1通过写成D5出口、S-04整模块或多租户生产安全通过。依据[有效D5计划G1](../../plans/TASK-KNW-007.md#groups)、[实施任务§10](../S/TASK-S-04-002.md)、[受限检查契约](../../../contracts/strategy-custom-check-v1.md)、投资需求§10.2.1.4.4/7及概要§6.6，适用SEC-002～010、TEST-001～010及相关Java/Python/API/数据库/Git规则。

创建基线`master@882e29efabf4c4f841d7228ec208c5a9d11abfd2`加TASK-S-04-002未提交成果；启动时重新核对HEAD/完整Git清单、最终测试证据及索引，保护新增未跟踪文件，不reset/stash/clean或默认提交。详细可恢复清单、进程与实际收尾事实主存在[实施任务](../S/TASK-S-04-002.md#handoff)。GitNexus current/critical/空incoming均不替代源码、HTTP/SQL/OS验证。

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

## 6. 验证证据及已有回归

实施证据主存[任务§12](../S/TASK-S-04-002.md#verification)。启动后自行核对基线/环境/实际计数与未覆盖项；历史自检不是独立结论。

- Python：data-server下既有py311执行`tests.test_strategy_sandbox`；复验关键OS拒绝/终止/回收及SDK/HTTP边界，必要回归`tests.test_strategy_implementation`、`tests.test_strategy_runner`。
- Java：backend下既有Maven离线命令，`StrategyImplementationIntegrationTest`真实Java→Python→Bubblewrap→隔离SQL及响应损坏；`StrategyDeclarationRulesTest/StrategyDraftRulesTest/StrategyRunnerProtocolTest`；必要共享装配回归`StrategyTemplateIntegrationTest`。
- 不可用/被拒/跳过/超时均记NOT_RUN或实际失败，不用Mock替代OS边界，不虚增场景数；独立复验的命令、退出码、数量与证据另记本任务。

## 7. 发现、确认事项与结论

尚未审查，无发现列表或PASSED/CONDITIONAL/FAILED结论；**未执行独立验证**。已有ISSUE-004/013/011/018按其实际范围保留。新发现须写位置、证据、严重度、阻止的具体门槛、修复责任及复验条件；不为一般实现选择重复索取已经取得的授权，重大设施/架构变化提交具体方案确认。

## 8. 完成条件与交接

本审查按task-review完成独立代码/安全/真实检查链核验并形成一个明确结论。若存在阻塞发现则不能通过，原实现任务回修复；通过后可按事实解除G1等待条件并收尾TASK-S-04-002，不能自动启动G2或判D5完成。

当前恢复检查点：PLANNED，无写入所有权，无本任务启动进程；第一步获授权后project-start核对实际Git/实施交接/索引，再按§5安全面独立核验。所有未提交G1成果需保护，Git stage/commit/push另按实际授权。下一组G2仅在G1通过且另获开发授权后建档启动。
