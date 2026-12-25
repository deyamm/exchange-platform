# TASK-FIX-001 D5/G1服务死亡回收与严格候选协议修复

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-FIX-001 / FIX / **PLANNED，仅建档，未启动** |
| 阶段 / 归属 | D5/G1，S-04策略实现与接入管理 |
| 来源 | [TASK-REV-005发现R1/R2](../integration/TASK-REV-005.md#findings)，ISSUE-025/026；原实施任务[TASK-S-04-002](TASK-S-04-002.md#handoff)仍等待修复及独立复验 |
| 建档基线 | `master@77339a859779c4c60a569206958c0529be7922f5`加REV-005未提交测试/文档；启动重核Git及其检查点，不覆盖已有成果 |
| 授权边界 | 用户只要求本次审查生成下一建议TASK；本文件不构成FIX执行、G2启动、重大设施选型或Git暂存/提交/推送授权 |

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

## 5. 有效实施计划（待获授权执行）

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

## 7. 实际结果与检查点

尚未实施、未执行本任务测试，无本任务写入所有权或进程。REV-005的失败是本任务输入，不是本任务修复证据。

获授权后的第一步是读取REV-005检查点，核对`master`实际HEAD、未提交测试/文档、暂存/忽略项及当前唯一任务，再按§5复现。上一审查没有stage/commit/push；保护其新增回归与本TASK文件，不reset/stash/clean。G2继续未建档/未启动，P-01仍PAUSED、REV-001未启动。
