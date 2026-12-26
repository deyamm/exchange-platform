# TASK-FIX-002 D5/G3正式事件输入容量与固定构建兼容修复

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-FIX-002 / FIX / **REVIEW；实现、开发自检与收尾完成，等待必要独立复验** |
| 阶段 / 归属 | D5/G3；S-05策略运行管理，涉及S-04既有受限执行与固定构建准入 |
| 来源 / 前置 | [TASK-REV-007 R1](../integration/TASK-REV-007.md#findings)、[ISSUE-027](../../ISSUES.md)；原[TASK-S-05-003](TASK-S-05-003.md#handoff)保持REVIEW |
| 建档授权 | 2026-12-26用户授权REV-007收尾时生成下一建议TASK；本轮用户已明确授权本FIX实施、必要测试、自检及收尾和下一建议TASK建档；生产启用或Git暂存/提交/推送未授权 |
| 建档基线 | `master@2ad1aabd13f82b6609fac567d31fa7f345728617`加REV-007未提交测试/文档；启动前重新核对Git、CURRENT及唯一写入权，不覆盖审查成果 |

## 2. 目标、依据与边界

完整股票范围和实际持仓均在合法协议上限内时，自定义事件应能按固定声明接收完整上下文及授权数据，在有界OS环境中执行；超出明确容量/资源契约则安全拒绝，不生成新决策或状态。修复REV-007已复现的`CUSTOM_EXECUTION_INPUT_LIMIT`，不能通过截断股票全集、丢弃实际持仓、重归一化或缩小正式10000项上限使测试通过。

沿用[ROADMAP D5](../../ROADMAP.md)、[有效计划G3及§7/8](../../plans/TASK-KNW-007.md#groups)、[原实施任务§2/§5](TASK-S-05-003.md)的正式需求/概要依据。契约主存[Runner](../../../contracts/strategy-runner-v1.md#d5-custom)、[G1受限检查/profile](../../../contracts/strategy-custom-check-v1.md)、[固定实现](../../../contracts/strategy-implementation-v1.md#d5-custom)及[固定版本](../../../contracts/strategy-version-v1.md#d5-custom)；遵守SEC-007/008/009、TEST-009/010和GitNexus规范。

S持有固定版本、实例/事件及原决策；Python只做受信读取和受限计算；H仍独立拥有账户与实际采用。复用日常/历史计算但隔离业务状态。不含G4清理、G5整个阶段出口、D6/D7产品、live/全历史来源、新沙箱/存储平台或共享多租户IAM。

## 3. 原因、入口与复用判断

| 对象 / 入口 | 已有事实与本次选择 |
| --- | --- |
| `strategy_custom_runner.py:_invoke` | 把完整资产代码、已声明主档四字段和实际持仓一起序列化；合法2000/10000股票和10000持仓已在REV-007失败。兼容扩展传输/容量，保留完整输入语义 |
| `strategy_sandbox.py:LIMITS/run_candidate` | G1共用`inputBytes=196608`，原为候选检查profile；直接复用guardian、Bubblewrap、sealed memfd、输出/时间/CPU/内存限制。先评估正式事件所需容量和整体内存代价，再决定最小兼容方案；不能只盲目提高共用常量 |
| 固定构建与制品目录 | 2.1.0固定`runtimeSources`含协调器、sandbox、worker/SDK等源码身份。任何绑定源码变化须显式处理新构建/版本、目录/模板、准入与旧版本行为，不能覆盖已发布2.0.x/2.1.0字节或改写原摘要；重大契约决定按授权边界处理 |
| 既有Runner/D4事务/H链 | 直接复用原事件、attempt/token/租约、取消、状态路径和短事务；失败/超限不提交新状态、决策或H资产，无新账本 |
| CAP-01/02及可信数据能力 | 直接复用工程、HTTP/SQL、身份/覆盖/精确计算；不新增通用CAP。S-05及[能力目录](../../../knowledge/capabilities/INDEX.md)是入口 |
| 现有审查回归 | 复用`tests/test_strategy_custom_runner_review.py`的1000股票控制、2000/10000完整范围、空依赖10000实际持仓；保留原失败证据。复用正式Runner断开/120秒、G1死亡/锁FD及Java真实H链 |

授权启动时先核对GitNexus MCP、实际HEAD/内容漂移；复用REV-007图证据并对拟改符号重新impact。MCP/PDG查询不可用、跨语言/DI/SQL漏边须明确记录，以源码及真实验证补核；空图不能证明无影响。

## 4. 实施与兼容检查点

1. project-start接收唯一写入权，重跑原失败回归，核对完整输入预算：资产主档、代码列表、实际持仓可选字段、声明/参数、先前状态、阶段额外输入及UTF-8字节；不能只测股票计数。保留源码、输入、输出、状态及整体资源界限。
2. 在既有边界内实现最小容量/传输修复，区分G1候选HTTP/profile与正式事件的适用限额。维持默认关闭、两端专用能力、严格JSON、原数据/时间/声明授权和安全拒绝，防止因增大输入削弱内存/时间/回收约束。
3. 源码身份受影响时，显式新增固定构建及必要制品/模板准入，定义旧固定版本可执行或明确拒绝的兼容行为；原版本原读保持，原字节不可覆盖。按实际消费者判断Java/Python/契约改动；无需要不修改前端、数据库或引入新设施。
4. 先使原失败用例通过，再验证容量临界值及超限拒绝、真实资源占用和取消/死亡回收；串行运行OS测试与Java受限链，避免共享flock竞争。
5. task-closeout保存实现/复用/测试/未覆盖范围，更新受影响知识、STATUS、ISSUES和CURRENT；修复后安排必要独立复验。未经独立复验不得关闭ISSUE-027或把原G3任务转DONE，也不自动启动G4/G5。

## 5. 必要测试及完成门槛

| 维度 | 可观察的通过条件 |
| --- | --- |
| 原问题 | 1000控制、2000/10000股票完整范围及空SDK依赖10000实际持仓得到独立预期权重和状态；不是将失败包装成HOLD/NO_DECISION或裁剪输入 |
| 输入语义与边界 | 接近/等于/超过最终字节界限，合法最大状态/参数及实际持仓可选字段组合、非ASCII输入；合法范围完整可见，超限有界失败且无新状态/决策 |
| 资源/生命周期 | 实际OS内存、时间、输出、进程/文件/网络约束保持；真实断开、实际120秒总超时、服务死亡后无活执行后代/锁泄露，下一合法事件恢复 |
| 固定身份/兼容 | 新构建可重复生成且摘要/模板一致；原2.0.x/2.1.0字节不变，无静默升级；旧兼容/明确拒绝及历史原ID原读分别断言 |
| 独立核心与真实集成 | 无P/H/B业务对象的Python核心可运行；Java→Python/OS→事件SQL→H实际采用/反馈→下一事件真实持仓，以及取消/过期/SQL回滚保持原子性；仅隔离种子，不宣称live |
| 回归与审查 | 按影响面运行现有Python/Java及必要页面原读；独立复验确认原问题修复、限额未被削弱，保留失败/超时/跳过和具体环境。通过只适用于本FIX与G3明示范围 |

## 6. 原因与实际实现

2026-12-26启动实际`master@6b8f97e3495a4a431d5119f4b025e4b1055adce1`，工作区/暂存干净，REV-007全部测试/文档已提交；旧CURRENT的2ad1aab加未提交说明已失时。接收本FIX唯一写入权，沿用原有效计划，无切换其他业务。

原因已由源码及宿主原回归复现：完整资产代码、已声明主档及实际持仓合计超过G1共用192KiB。原回归仍3方法/3处失败，配置/状态为null；此安全拒绝不能替代完整范围可用。修复前证据`/tmp/fix002-before.log`，不改写REV-007历史失败。

| 变更 / 实际入口 | 结果、兼容及复用判断 |
| --- | --- |
| `strategy_sandbox.py` | 复用同一执行器/guardian/Bubblewrap/sealed memfd/pipe/锁；受信调用关键字选择`bwrap-event-v1`，完整事件UTF-8信封上限8388608字节，迭代编码累计超限在启动前拒绝。默认`bwrap-check-v1`仍196608字节，候选payload不能提高限额；其余CPU/内存/输出/FD/进程/时间/并发完全沿用，无新CAP/设施 |
| `worker.py` | 把原rlimit/no_new_privs/seccomp安装前移至JSON读取解析之前，较大传输的解析也受原CPU/内存约束；源码加载/声明/参数/初始化/事件仍在同一OS边界 |
| `strategy_custom_runner.py` | 正式事件显式使用新profile，原context/阶段extra/实际状态/声明主档/旧状态完整保留；观测记录实际profile/limits。聚合超限形成FAILED、无新状态/配置；不裁剪/重归一化，不改10000项上限和SDK64次读取 |
| `strategy_implementation.py`、新构建工具与制品 | 显式六种2.1.1固定制品，既有目录追加六个2.1.1模板（30候选）；新`build_strategy_runner_v2_1_1.py`可重复生成并核对摘要/runtimeSources。原25份制品字节和24条模板逐项不变，原2.0.x算法/协调器不改 |
| Java `StrategyRunnerServiceImpl` | 仅兼容识别2.1.1与旧2.1.0走专用能力分派，缺省关闭/密钥检查保留。当前新闭包的BUILTIN须显式2.1.1；旧2.1.0不装载任意历史构建，明确`EXECUTION_BUILD_2_1_1_REQUIRED`，其静态检查/登记/原ID原读保留；纯旧2.0.1沿原Runner。无静默升级、无迁移、无前端产品修改 |
| 既有D4/S/H及CAP | CAP-01/02工程、03～09可信身份/取数/精确计算及既有HTTP/SQL直接复用；原事件/attempt/token/租约/短事务/取消/SQL回滚/原决策/H账不变。S仍不写H资产；Python核心无P/H/B业务对象可运行。CAP-10/13/14只参考模式，不借采集注册/回调作沙箱或策略账本 |

8MiB是一次**合并信封**的额外传输契约，不是任意状态/参数各8MiB，也不放宽外层12MiB HTTP及65536字节双输出。选择以原规模反例、完整10000股票+10000持仓（18位权重、128字符数量/成本）、最大声明字符串参数/非ASCII旧状态、8MiB临界实际OS结果为依据。超过明确聚合预算安全拒绝，不保证任意嵌套JSON、无限数值文本或任意未支持数据来源可运行。

## 7. 回归与自检增量

- 原`test_strategy_custom_runner_review.py`断言保持；仅其共用current夹具显式选新2.1.1，不在产品升级旧版本。
- 新`test_strategy_event_capacity.py`六个测试：事件8MiB少一/等于/多一字节、非ASCII计数和真实资源；候选192KiB边界及payload越权失败；新制品/模板重复生成；完整主档+实际持仓可选字段+1000字符参数+约52KiB非ASCII旧状态及末项SDK读取；聚合超限无状态/配置后恢复；旧2.1.0原字节静态检查/明确拒绝。
- `test_strategy_runner_lifecycle.py`真实断开改为10000股票及10000实际持仓；原自然120秒综合总超时不加速。继承原procfs/PID开始时间观察，产品先断言后代/锁释放及下一事件状态从1开始，再由夹具兜底清理。
- Java既有部分/综合自定义闭包显式选2.1.1；新增`fix002OldCustomBuildRetainsOriginalIdentityAndRefusesExecution`验证真实登记/发布/Java→Python明确拒绝、原固定快照按原ID不变、SQL无决策。候选目录数量随六条新版本变为30。

<a id="verification"></a>
## 8. 本次验证证据

日期2026-12-26（Asia/Shanghai），基线6b8f97e加本FIX工作区。Python3.11.15（`/home/deyam/anaconda3/envs/py311/bin/python`）、既有Bubblewrap/libseccomp、JDK17/Maven3.9.15、Node/Chrome及隔离MySQL/Redis；宿主OS套件与Java受限链**串行**。无依赖安装、默认业务库或live/付费来源操作。全部命令按实际结果补录；开发自检不能冒充独立审查。

| 层级 / cwd | 实际命令及结果 | 证据 / 边界 |
| --- | --- | --- |
| 原问题 / data-server | `timeout 60s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_custom_runner_review -v`；3方法、3处失败，退出1、1.023秒；1000控制通过 | `/tmp/fix002-before.log`，保留修复前失败 |
| 首轮修复 / data-server | `timeout 90s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_custom_runner_review tests.test_strategy_custom_runner -v`；14通过，退出0、7.910秒 | `/tmp/fix002-first.log`；被下方80覆盖，不相加 |
| Python最终相关集 / data-server | `timeout 180s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_event_capacity tests.test_strategy_custom_runner_review tests.test_strategy_custom_runner tests.test_strategy_sandbox tests.test_strategy_sandbox_lifecycle tests.test_strategy_sandbox_review tests.test_strategy_candidate_protocol tests.test_strategy_implementation tests.test_strategy_runner -v`；**80通过，失败/错误/跳过0，退出0、39.906秒** | `/tmp/fix002-python-final.log`；包含原规模、临界/完整持仓、G1真实OS死亡/锁FD及旧Runner；仅隔离种子，非全历史来源 |
| 正式Runner生命周期 / data-server | `timeout 165s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_runner_lifecycle -v`；**2通过，失败/错误/跳过0，退出0、123.884秒** | `/tmp/fix002-runner-lifecycle.log`；完整股票/实际持仓真实TCP断开与实际120秒总超时，回收后同服务合法事件恢复 |
| Java / backend | `timeout 720s mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest=StrategyImplementationIntegrationTest,StrategyTemplateIntegrationTest,StrategyRunnerProtocolTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyIdentityServiceTest,StrategyRuntimeQueryServiceTest -Dsurefire.failIfNoSpecifiedTests=false test`；**135通过，失败/错误/跳过0，退出0，总时6分34秒** | `/tmp/fix002-java.log`及Surefire；7类按执行顺序6/18/43/5/55/2/6，TemplateIntegration55项327.483秒；隔离证据目录`/tmp/s02-integration-5473663573360953826`，含真实MySQL/Redis、Java/Python/OS/H和Gateway/Chrome原读 |
| Java最终编译 / backend | `timeout 120s mvn -o -B -ntp -pl invest-research/invest-research-server -am -DskipTests test-compile`；退出0、3.344秒 | `/tmp/fix002-compile-final.log`；仅新增测试局部类型改为规范要求的等价显式类型后复核编译，不重复计算135项结果 |
| 前端既有逻辑 / 根目录 | `node --test frontend/tests/strategy-history.test.cjs frontend/tests/strategy-identity.test.cjs frontend/tests/strategy-runtime.test.cjs`；**3文件通过，失败/跳过0，退出0、2.160秒** | `/tmp/fix002-frontend.log`；文件级数量，前端产品无修改 |

8MiB少一/等界输入在最终80项中观测进程树RSS分别61038592/44732416字节、墙钟496/518ms、双输出均1240字节；该procfs采样是观测值，不代替RLIMIT_AS硬上限或所有环境性能保证。

环境/夹具失败分列保留：首个受限环境原回归60秒超时退出124，NOT_RUN，随后获宿主权限完成原问题重现。新增容量专项迭代分别出现夹具重复current、超长事件ID、前事件同日未到期、成本/权重小数超18位、参数maxLength超1000等错误/失败；`/tmp/fix002-capacity.log`、`capacity-final.log`、`capacity-final2.log`、`capacity-final3.log`、`capacity-final4.log`（均带fix002前缀）保留。均按正式约束修正夹具，不放宽产品断言/精度/schema或伪造执行；最终完整80项真实通过。静态核验脚本最初用系统旧Python的removeprefix报错，改为兼容切片后完成，不当产品失败或业务验证。

未覆盖：必要独立复验、跨平台/多租户安全、live/全部历史数据、G4实际清理/G5整阶段出口、D6/D7，及未暴露的MCP PDG查询。旧独立结论和本次开发结果分列，不整体关闭ISSUE-004/013或提升整个模块/阶段。

## 9. GitNexus与静态自检

MCP未暴露；Docker CLI `list`绑定唯一exchange-platform（/workspace）。初始索引2ad1aab、runnerIdentity current、无incompleteReasons，落后HEAD一个审查提交；Git核对该段仅审查测试/文档，拟改生产源码未漂移，故可用于改前定位。`run_candidate`精确impact为MEDIUM（22个影响、10直接），`StrategyCustomRunner`为LOW（10个影响、4直接），`inspect_implementation`为LOW（8个影响、4直接）；context核对候选检查消费者。Java实现类impact UNKNOWN/0调用，已沿接口注入到`StrategyRuntimeServiceImpl`的真实runner.evaluate调用补核；跨语言HTTP/固定版本/DI/SQL依赖继续用源码和真实运行，空图不作安全结论。辅助日志`/tmp/fix002-context.txt`、`fix002-impact-inspect.txt`。

源码固定后按gitnexus-cli及仓库Docker规范单writer `analyze --index-only --pdg`刷新退出0、49.5秒（62908节点/144785边/750集群/1267流程）。随后仅为新增Java测试等价显式局部类型修正再增量刷新一次，退出0、46.9秒（62688节点/163456边/753集群/1267流程）；未注入AGENTS/Skills。末次status为6b8f97e、runnerIdentity current、无incompleteReasons、graph/FTS available、vector unavailable；contentDrift仅5个收尾Markdown，无源码漂移，后续仅继续收尾Markdown，不为文档重建。`detect_changes --scope all`退出0，24跟踪文件/18符号/973流程、critical，初次为19/33/720、critical；共享分派/通用命名及图扩展使影响面很广，不能据此证明全站运行影响，亦不能用图替代本次真实回归/必要独立复验。新增9文件由Git和静态清单补核，不能把detect_changes漏未跟踪当无变化。日志`/tmp/fix002-index-final.log`、`fix002-index-types.log`、`fix002-index-status-final.json`、`fix002-detect-final.txt`；MCP explain/pdg_query未暴露，自动taint/control/data-dependence检查未完成，跨语言漏边及入口/分支/深度裁剪限制仍沿ISSUE-018。Docker首次list/部分context与刷新在受限环境无socket权限，已按执行环境请求宿主权限完成/重跑，不假称MCP可用或绕过审批。

静态已核对：25个既有制品与HEAD原字节逐项相同、24条旧模板按原顺序/字段完整不变，只追加6条2.1.1且摘要匹配；新构建在隔离临时目录连续两次生成完全相同。8个变动/新增Python文件AST及`git diff --check`通过、暂存为空；详见`/tmp/fix002-static.json`。变更Markdown本地链接/锚点及范围在最终文档后复核，结果见本节末。

最终静态核验通过：33路径（24跟踪修改、9新增且未忽略）、8个Python AST、16个Markdown中72个新增/变动本地链接及锚点、25旧制品/24旧模板逐项保护、新6模板摘要匹配、改动Java新增行无var、暂存0及`git diff --check`。未修改baseline/ROADMAP/plans/Standards/AGENTS/Skills/前端产品；摘要`/tmp/fix002-static-final.json`。最后宿主procfs核对本次隔离目录、策略测试、正式Runner夹具及guardian无活动匹配进程，未发送信号或接管原服务；`/tmp/fix002-processes.json`。所有本窗口exec会话/测试/服务/索引writer均结束。

<a id="handoff"></a>
## 10. 串行交接检查点

本次代码、必要测试、复用判断、自检及知识/状态收尾已交付；本FIX转**REVIEW**，不标DONE。依本任务§4/§5的必要独立复验门槛，下一建议[TASK-REV-008](../integration/TASK-REV-008.md#handoff)仅**PLANNED、未启动**；原TASK-S-05-003仍REVIEW，ISSUE-027为RESOLVED（已修复、开发验证通过，未独立验证关闭）。必要独立通过才判断FIX/原G3明示范围DONE；整个S-04/05及D5仍未完成，G4/G5/D6/D7没有自动启动。当前无活动开发/写入任务。

恢复第一项：取得REV-008明确授权后核对CURRENT/Git和本检查点，接收唯一写入权，以实际源码/字节和原规模回归开始独立复验；不把本开发结果或REV-007历史失败直接替代新结论。生产能力保持默认关闭，无Git stage/commit/push或生产启用授权。

实际分支/HEAD仍`master@6b8f97e3495a4a431d5119f4b025e4b1055adce1`；起始工作区干净，本次**全部未提交/未暂存**，无远端同步结论。保护33个成果路径（24跟踪修改、9新增且未忽略），不可reset/clean覆盖：

- Java3项：`backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/StrategyRunnerServiceImpl.java`、`src/main/resources/strategy_templates/builtin-v1.json`、`src/test/java/com/exchange/platform/research/StrategyTemplateIntegrationTest.java`（后2项相对同server目录）。
- data-server修改6项：`app/service/strategy_custom_runner.py`、`strategy_implementation.py`、`strategy_sandbox.py`（后2项相对同service目录）、`app/strategy_runtime/worker.py`、`tests/test_strategy_custom_runner.py`、`tests/test_strategy_runner_lifecycle.py`。
- data-server新增8项：`app/strategy_builtins/`中`selection/timing/position/exit_risk/complete/composite`六个`*_v2_1_1.json`、`tests/test_strategy_event_capacity.py`、`tools/build_strategy_runner_v2_1_1.py`。原25个制品不改；测试/工具/制品可由既有Python环境复跑。
- docs16项：`contracts/strategy-custom-check-v1.md`、`strategy-implementation-v1.md`、`strategy-runner-v1.md`、`strategy-template-v1.md`（后3项相对同contracts）；`development/CURRENT.md`、`STATUS.md`、`ISSUES.md`、`tasks/S/TASK-FIX-002.md`、`tasks/S/TASK-S-05-003.md`、新增`tasks/integration/TASK-REV-008.md`（后5项相对同development）；`knowledge/capabilities/INDEX.md`及`knowledge/modules/S/S-02.md`、`S-04.md`、`S-05.md`、`S-06.md`、`S-07.md`（后4项相对同S目录）。详细验证只在本任务，CURRENT短指针、STATUS三维/阻塞、ISSUES状态各守主责。ROADMAP/plans、正式baseline、AGENTS/Skills、前端产品、数据库迁移不变。

本窗口测试/临时服务/索引writer均已结束；只核验本窗口进程，不接管或终止原有服务。最后进程与静态结果见§9；/tmp仅辅助日志/观测，不把索引缓存、target或pyc计作交付。
