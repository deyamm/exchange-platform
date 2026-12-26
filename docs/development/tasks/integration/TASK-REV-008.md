# TASK-REV-008 D5/G3容量修复与固定构建独立复验

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-008 / REVIEW / **DONE；独立结论PASSED，READY（仅本任务明示G3范围）** |
| 阶段 / 对象 | D5/G3；TASK-FIX-002、TASK-S-05-003及ISSUE-027受影响范围 |
| 建档授权 | 2026-12-26用户授权FIX-002收尾时生成下一建议TASK；仅建档，不授权本独立复验实施、生产启用或Git暂存/提交/推送 |
| 本次实施授权 | 2026-12-26用户明确授权本任务按AGENTS及既有Skills执行、必要代码/测试/复用自检及收尾、下一建议TASK建档；沿REVIEW类型独立核验，不自动扩入G4/G5，生产启用及Git暂存/提交/推送仍未授权 |

## 2. 目标与范围

独立确认合法完整股票/实际持仓容量回归已修复，新增事件profile未削弱候选或OS约束，2.1.1固定构建及旧2.0.x/2.1.0原字节/原读/重执行准入符合契约。范围包括正式部分阶段、完整及综合子版本的既有G3受影响链，Java→Python/OS→SQL→H采用/反馈→下一事件及离线原读。排除G4清理、G5整阶段出口、D6/D7、live/全历史来源、多租户IAM或新设施；不扩大为整个S-04/05/D5验收。

依据[ROADMAP D5](../../ROADMAP.md)、[有效计划G3及§8](../../plans/TASK-KNW-007.md#groups)、[FIX-002实际成果/检查点](../S/TASK-FIX-002.md#handoff)、[REV-007原R1](TASK-REV-007.md#findings)、[Runner/profile及兼容契约](../../../contracts/strategy-runner-v1.md#d5-custom)、[候选契约](../../../contracts/strategy-custom-check-v1.md)，以及SEC-007/008/009、TEST-009/010。正式需求/概要入口沿FIX和有效计划，不重做分组或改变10000项上限。

## 3. 基线、职责与复用核验

建档基线`master@6b8f97e3495a4a431d5119f4b025e4b1055adce1`加FIX工作区；执行前以Git重核实际提交、全部未提交/未跟踪及唯一写入权，保护既有修复/测试/知识。不能沿旧CURRENT认定FIX已提交；实际清单、命令和图边界主存FIX。使用task-review及适用GitNexus专用Skill；MCP不可用按Docker规范退化，核对源码漂移/impact/detect_changes，空图不能说明无调用。

复用CAP-01/02及可信身份/数据/计算、S固定实现/模板/发布、原guardian/worker/SDK和D4租约/事务/H账；核对仅兼容扩展既有边界、无重复沙箱/CAP/账本。Python无P/H/B对象仍可独立运行；S只拥有版本/实例/原决策，H继续拥有资产及实际采用。检查通道专用权限、默认关闭、源码/密钥不进入原运行记录等不变量。

## 4. 独立复验计划及通过门槛

1. 接收串行交接、确认无FIX测试/服务/索引writer遗留；以源码和Git核对修复边界、旧字节/模板不变及新构建可重复性，特别是Java与Python均识别2.1.1并对旧2.1.0明确拒绝、无静默升级。
2. 独立复跑REV-007原规模回归及`tests.test_strategy_event_capacity`：1000控制、2000/10000完整资产、10000实际持仓、两者同时存在且有数量/成本/参数/旧状态；候选真实看到末项/完整数量和独立预期权重/状态。不把HOLD/NO_DECISION/安全拒绝当成功，不裁剪或重归一化。
3. 核对完整信封8MiB UTF-8聚合预算（阶段extra也计入）、候选192KiB/源码/输出/HTTP限额；补独立构造的近界/等界/超限与非ASCII、合法参数/旧状态组合。验证选择profile的权限只能来自受信调用，超限执行前失败、无新状态/配置且后续合法请求恢复。
4. 重跑既有OS权限/文件/网络/凭据/CPU/内存/进程/输出、服务死亡/guardian/FD/flock与正式Runner生命周期；真实大输入断开和自然120秒总超时后无活后代/锁泄露。保留实际峰值/耗时；产品断言先于夹具清理。OS套件与Java受限链串行，禁止锁竞争污染结果。
5. Java既有7类回归及新增旧构建测试真实执行；核对新2.1.1部分/综合发布、H采用/先卖后买/反馈/下一实际状态、取消/租约/SQL回滚及Gateway/Chrome离线原ID原读。仅隔离种子，不能改写为live覆盖或D7产品完成。
6. 审阅源码/契约/复用/状态与知识一致性；记录当前实际命令、cwd、环境、退出码、数量/跳过及未覆盖。发现问题按严重度归属，不能仅复述开发日志当独立结论。

复跑入口和环境沿[FIX验证表](../S/TASK-FIX-002.md#verification)，不机械相加重复用例。以下记录本次实际独立审查；本任务的完成及被审查范围是否通过分别判定。

<a id="handoff"></a>
## 5. 最终串行交接

已按project-start、task-development（沿REVIEW边界）、task-review及task-closeout完成本次授权。实际启动及交接HEAD均为`master@84490cbeef6f479246c4ea55d22c6cd4f7617ec0`；起始工作区/暂存干净，FIX成果已提交，旧未提交说明已就地纠正。本次独立证据见[§8](#verification)，发现/结论见[§10](#verdict)。FIX-002及原TASK-S-05-003的明示G3范围DONE，ISSUE-027经本次复验CLOSED；REV-007历史FAILED不改写。

当前无活动开发任务。下一建议[TASK-S-04-004](../S/TASK-S-04-004.md#handoff)仅PLANNED、未启动，需新的开发授权后核对CURRENT/Git并接收唯一写入权；G4/G5/D6/D7及整个模块/D5未完成，生产能力默认关闭，无Git stage/commit/push授权。本次成果全部未暂存/未提交，保护范围为3个Python测试（修改lifecycle，新增capacity_review/process_observation）和§11所列任务/知识/状态文档；不能reset/clean覆盖。没有遗留本窗口测试、临时服务或索引writer，最终核验见§11。

## 6. 实际审查对象及职责核验

精确比较`6b8f97e3495a4a431d5119f4b025e4b1055adce1..84490cbeef6f479246c4ea55d22c6cd4f7617ec0`（两点范围），33条已提交路径；包含FIX生产源码、测试、六份新增固定制品、目录及契约/知识。起始无staged/unstaged/untracked，未切换分支、创建其他工作区或接管其他业务。独立审查沿任务既有计划开展，未把用户要求的task-development解释为重做已提交修复或启动G4。

仓库根为`/home/deyam/Stock/exchange-platform`，本地未提供origin/HEAD默认分支指针，记录显式回退master；本次目标为精确两点范围，不计算或替换为merge-base。另独立审阅本窗口local unstaged及untracked测试/文档，暂存为空，两类审查对象分别可追溯。

| 审查维度 | 当前源码与实际判断 |
| --- | --- |
| 正式行为及独立性 | 按需求§12.4/12.9/12.10及概要§5.3.2.1.4/6.5/6.6核对；S拥有固定版本/事件/原决策，H拥有资产和实际采用，Python无P/H/B对象仍可运行；未新增账本、存储平台或通用CAP |
| 容量及OS安全 | `strategy_sandbox.py`的受信关键字选择事件profile；一次UTF-8聚合信封包含阶段extra/旧状态/参数/实际持仓及主档，超限在Popen前拒绝。候选192KiB、源码128KiB、双输出64KiB及CPU/内存/FD/进程/墙钟/并发保持原值；worker在解析JSON前安装原限制 |
| 复用及影响 | 直接复用CAP-01/02及03～09适用可信读取/计算、G1同一guardian/worker/SDK和D4事件/租约/token/短事务、H真实账；CAP-10/13/14仅作模式参考。仅兼容扩展既有边界，无第二套执行器。沿真实调用补核candidate检查/参数校验、custom_runner的to_thread调用、Java接口注入及运行提交 |
| 固定身份及兼容 | 主审逐字节对照父提交，25份旧制品不变，24条旧模板原顺序/字段保留，6条新2.1.1摘要匹配。旧2.1.0静态检查/登记/原读可用但重执行明确拒绝；纯旧2.0.1沿原Runner。新构建可重复生成，无静默升级 |
| 状态/时间/精度/事务 | 原逻辑时点、声明字段/64次SDK、精确Decimal文本、实例/路径/阶段状态隔离及取消/过期拒绝保持；计算在事务外，提交前复核token/租约/世代和实际状态，H独立采用。新容量测试预期自行指定，不能靠HOLD/NO_DECISION/裁剪通过 |
| 查询/日志/前端 | 运行plan剔除源码，专用密钥不进入证据；默认关闭。原ID GET不依赖Runner或当前行情。未修改前端产品/数据库/部署；Java套件中的Gateway/Chrome与前端逻辑结果分别记账 |

依gitnexus-review领域分工，两名只读审查agent分别核对Python安全/回收及Java/制品兼容，覆盖架构适配、语言规范、DoD和简单性；未授予仓库写入、OS/Java或索引并行权限。主审自行复核其结论；未发现可确认由FIX差异新增的生产缺陷。兼容lens的临时目录构建测试1通过0.068秒与主套件重叠，不相加。审查不把图或开发日志作为运行通过证据。

## 7. 本次新增验证代码

`data-server/tests/test_strategy_capacity_review.py`新增3个独立方法：1000/2000/10000完整主档与实际持仓同时存在，候选读取末项并返回自行指定的末项0.37权重及seen/last状态；10000资产下部分POSITION得到固定模板允许的完整候选/entryAllowed阶段extra；标准库UTF-8字节oracle核对合并参数/非ASCII旧状态/extra的8MiB少一/等界/超限，超限及源码/候选预算拒绝时Popen零调用。最后一类为启动前守卫验证，真实OS边界另由既有容量和安全套件证明。

`test_strategy_sandbox_lifecycle.py`修正本次确认的测试观察缺陷并增强诊断：本机Linux proc(5)及内核头文件明确定义X/x为dead，原helper只排除Z，能够在S→Z→X转换时把已退出进程误判复活。新增`test_strategy_process_observation.py`三方法，在修正前实际产生3处断言失败；修正仅将Z/X/x统一视为终止态，R/S/D/T/t/I及未知状态仍判活，PID开始时间和原3秒门槛不变。持续R/S/D/T/t到期仍失败，未延长等待、跳过OS或依赖夹具清理。最终断言保存同次读取的状态和耗时，避免失败后复读丢失瞬时信息。安全lens已独立复核此测试修正。

这确认了可触发的夹具分类错误，**不能证明首轮两次未捕获状态的历史失败必然由X引起**；失败日志仍保留。最终helper下86方法、正式Runner真实生命周期2方法及额外100个pre-bwrap窗口均通过；本结论依据最终实际门槛，不追认首轮失败为通过。

<a id="verification"></a>
## 8. 本次实际验证证据

2026-12-26（Asia/Shanghai）；基线84490cb加本任务测试/文档。沿既有Python3.11.15（`/home/deyam/anaconda3/envs/py311/bin/python`）、Bubblewrap/libseccomp、JDK17/Maven3.9.15、Node/Chrome及隔离MySQL/Redis。OS套件与Java受限链串行，无依赖安装、默认业务库操作或live/付费来源访问。下列Python命令cwd=data-server，`PY`仅为本表表示解释器全路径的缩写，不声称shell中定义了该变量。

| 层级 | 实际命令、退出码/结果 | 证据及边界 |
| --- | --- | --- |
| 原规模/容量/OS/旧Runner首次完整相关集 | `timeout 180s PY -B -m unittest tests.test_strategy_event_capacity tests.test_strategy_custom_runner_review tests.test_strategy_custom_runner tests.test_strategy_sandbox tests.test_strategy_sandbox_lifecycle tests.test_strategy_sandbox_review tests.test_strategy_candidate_protocol tests.test_strategy_implementation tests.test_strategy_runner -v`；退出1，80方法40.028秒，失败1/错误0/跳过0 | `/tmp/rev008-python.log`；容量及固定兼容用例通过，失败为pre-bwrap死亡回收attempt=2、PID162575；此事实保留，不记80全通过 |
| 回收原单项复跑 | `timeout 60s PY -B -m unittest tests.test_strategy_sandbox_review.StrategySandboxReviewTest.test_service_death_between_subreaper_and_bwrap_spawn -v`；退出0，1方法0.950秒、5窗口通过 | `/tmp/rev008-death-retry.log`；不能替代首失败归因 |
| 回收重复及诊断 | `/tmp/rev008-repeat-death.py`顺序装载原方法20次，退出1，20方法18.648秒，1次attempt=3失败、PID178467；失败包装器在夹具清理前复读已无活后代。增加内核状态记录后20方法18.867秒与100方法92.705秒分别退出0（100/500窗口） | `/tmp/rev008-death-repeat.log`、`rev008-death-states.log`、`rev008-death-states-100.log`；原断言/门槛未替换，诊断观察可能改变时序，不能从后续通过直接推定无竞态 |
| 正式Runner真实生命周期 | `timeout 165s PY -B -m unittest tests.test_strategy_runner_lifecycle -v`；退出0，2方法124.265秒，失败/错误/跳过0 | `/tmp/rev008-runner-lifecycle.log`；真实10000股票+持仓TCP断开与自然120秒总超时，产品先断言无活后代/锁泄露和下一事件从1恢复，再由夹具兜底 |
| 最终正式Runner生命周期 | 同上命令，最终helper下退出0，2方法123.903秒，失败/错误/跳过0 | `/tmp/rev008-runner-lifecycle-final.log`；断开与自然120秒超时均真实执行，未与其他OS套件或Java链并行 |
| 最终pre-bwrap有界重复 | `timeout 60s PY -B /tmp/rev008-death-final.py`；退出0，20方法18.732秒，失败/错误/跳过0；原方法每次5窗口，共100窗口 | `/tmp/rev008-death-final.log`；未包装/替换原断言或加入追踪钩子，最终helper、原PID身份/3秒门槛及清理顺序；有界实测不保证任何平台/无限次均无竞态 |
| 新增独立容量探针 | `timeout 60s PY -B -m unittest tests.test_strategy_capacity_review -v`；退出0，3方法2.283秒，失败/错误/跳过0 | `/tmp/rev008-capacity-review-final.log`；三种规模属于一个方法的subTest，不虚增方法数 |
| 进程观察纯回归，非OS安全证据 | `PY -B -m unittest tests.test_strategy_process_observation -v`；修正前退出1、3方法3处失败0.018秒，修正后退出0、3方法0.012秒，错误/跳过0 | `/tmp/rev008-observation-before.log`、`rev008-observation-after.log`；稳定证明测试helper的X/x分类问题，不代替真实回收验证 |
| 最终容量/候选/OS/旧Runner相关集 | 同首轮80方法命令另加`tests.test_strategy_capacity_review tests.test_strategy_process_observation`；退出0，86方法44.963秒，失败/错误/跳过0 | `/tmp/rev008-python-final.log`；使用最终helper及新增独立探针，非另86个不同场景。8MiB少一/等界实测wall=649/644ms、采样峰值RSS=49029120/49176576字节、输出各1240字节；采样值不是硬峰值保证 |
| Java独立回归 / cwd=backend | `timeout 720s mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest=StrategyImplementationIntegrationTest,StrategyTemplateIntegrationTest,StrategyRunnerProtocolTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyIdentityServiceTest,StrategyRuntimeQueryServiceTest -Dsurefire.failIfNoSpecifiedTests=false test`；退出0，135方法，失败/错误/跳过0，BUILD SUCCESS，总6分33秒 | `/tmp/rev008-java.log`；七类分别18/55/6/43/6/2/5。真实隔离research/Python/MySQL/Redis、H采用/先卖后买/反馈/下一实际状态、固定部分/综合、旧2.1.0原读及拒绝重执行、取消/租约/SQL回滚、Gateway/Chrome离线原ID。隔离证据目录`/tmp/s04-integration-14217840277303415534`和`/tmp/s02-integration-4409938111686739662`；浏览器结果是135方法内部证据，不额外相加，种子不代表live/全历史 |
| 前端逻辑 / 根目录 | `node --test frontend/tests/strategy-history.test.cjs frontend/tests/strategy-identity.test.cjs frontend/tests/strategy-runtime.test.cjs`；退出0，3文件通过，1.983秒，失败/跳过0 | `/tmp/rev008-frontend.log`；文件级结果，非额外浏览器闭环 |

诊断脚本首次从/tmp执行缺tests导入路径退出1，修正sys.path后才执行实际重复测试；新增阶段探针首次把内置max-candidates设为10000超出模板max=1000，夹具在执行前校验错误，已按固定模板改为250且保留10000资产全集。系统旧python的静态脚本removeprefix错误改用等价前缀切片后通过。上述工具/夹具失败不冒充产品回归，也不删除原日志。

## 9. 图证据与源码补核

MCP可用，list_repos绑定exchange-platform（/workspace）。初始索引6b8f97e，Docker首次status受限socket失败后获宿主权限执行；单writer `gitnexus-docker analyze --index-only --pdg`退出0，36.9秒、61754节点/180808边/753集群/1267流程。Docker随后确认index.commit=84490cb、runner=current、incompleteReasons为空，源码无漂移；MCP进程仍缓存旧staleness、若干错连，未反复重建冒称修复。

主审compare范围detect_changes映射33文件/11符号/0流程、low；context找到StrategyCustomRunner及API/测试/构建消费者，但含无关has_property/方法错连。run_candidate带文件context未找到、无文件CLI则错连大量A/前端消费者；同名impact188/167直接、critical显然不代表真实调用面。Java实现类精确impact UNKNOWN/0，沿StrategyRuntimeServiceImpl的runner.evaluate与commit源码补核。对sandbox/custom_runner的MCP explain均返回0发现；pdg_query controls/run_candidate返回空file及0结果，**控制/数据依赖未获可靠图证据**，不能宣称完整自动安全覆盖。调用参数初次不符schema报错后用target参数重试成功，错误调用不计检查通过。

图的跨语言/DI/SQL漏边、入口/分支/深度预算截断及错连继续沿ISSUE-018；空图、low/critical或fresh均不替代源码/正式契约及OS/SQL/HTTP实测。

最终测试代码固定后，单writer再次`analyze --index-only --pdg`退出0、42.0秒，61910节点/219051边/750集群/1267流程，已纳入新增两个测试。`status --json`退出0，index/current均84490cb、runner=current、incompleteReasons为空；仅本任务Markdown在刷新期间追加证据产生1项文档漂移。`detect_changes --scope all`退出0，3跟踪文件/2符号/1267流程、critical，把本任务Markdown章节错连到Get/Publish，且未列两个未跟踪测试；不能用此风险级别或映射总数替代实际清单。源码`rg`确认helper真实消费者是sandbox_review、runner_lifecycle和本次纯回归，已由最终86方法及2方法真实链覆盖。证据`/tmp/rev008-index-final.log`、`rev008-index-status-final.json`、`rev008-changes-final.json`。之后仅收尾Markdown变化，不为文档stale重建。

<a id="verdict"></a>
## 10. 发现、结论及剩余边界

本次精确FIX范围未发现可确认由差异引入的生产缺陷。独立结论**PASSED / READY**，本REVIEW任务**DONE**；基于§8最终实际执行结果，FIX-002及原TASK-S-05-003的明示G3范围DONE，ISSUE-027 CLOSED。REV-007在原基线的FAILED及本次首次运行失败均保留，不能将后来的通过追写为原基线通过。

| 发现 | 证据及影响 | 处理及是否阻塞 |
| --- | --- | --- |
| R1 / LOW，测试进程终止态分类缺口 | `data-server/tests/test_strategy_sandbox_lifecycle.py:50`、`:75`；原helper只忽略Z，纯S→Z→X探针可使已退出进程在最终读取时被当成活后代；修正前纯测试3处断言失败。真实调用面由源码确认，图映射不可靠 | 本任务仅修正测试helper和同次状态诊断，新增3方法证明X/x排除且R/S/D/T/t到3秒仍失败。最终86方法、正式生命周期2方法及额外100窗口通过；当前已修复，不阻塞。没有修改guardian、worker、执行限额或产品回收逻辑 |
| 历史两次间歇失败的归因限制，非新增生产缺陷结论 | 失败时未捕获同次内核状态；失败包装器在清理前复读已无活后代。已确认的helper问题能解释一种失败形状，但未捕获历史X状态 | 真实失败、重复/诊断和最终结果分别记账；不能断言两次历史失败已被因果证明。当前无可确认仍存活后代的失败证据，最终有限窗口支持本明示环境通过；未来失败可用新增同次状态/耗时诊断判断，不能宣称无限次稳定或跨平台保证 |

复用选择为直接沿既有固定制品、单一OS执行器/SDK、D4租约/短事务和H原账，仅新增独立探针及必要测试观测修正；未新增平台/CAP、生产功能、重要框架或新公共业务契约。两份契约仅更新复验证据指针，不改变预算/准入规则。

未覆盖及后续归属：G4实际受控清理/传递引用保护和清理后原读由下一建议任务处理，G5完整独立安全/真实集成出口另行授权；D6完整B/D7 P与日常H/D8表现不在范围。仅本机Linux及明示版本/profile/隔离种子，未验生产配置启用、跨平台、多租户IAM、live/全部历史来源；自定义SDK仍仅主档四字段，图未提供可靠PDG控制/数据覆盖。ISSUE-004及其他既有完整范围问题保留。所有S模块及公共目标保持PARTIAL，不能把本任务完成写成整个模块或D5完成。

## 11. 收尾成果与保护

任务成果/详细证据主存本文件；已更新原FIX/G3任务当前结论、S-04/05/06/07知识及能力目录、两份契约的证据引用、STATUS相关三维/阻塞、ISSUES相关项和CURRENT短指针。下一建议TASK-S-04-004按有效G4范围建档，包含复用、锁内引用复查、共享摘要/全部可执行副本、真实删除并发与历史原读门槛；仅PLANNED，没有开发、迁移或清理操作。

本次17路径全部未暂存/未提交，14跟踪修改＋3新增；需保护：

- `data-server/tests/`：修改`test_strategy_sandbox_lifecycle.py`，新增`test_strategy_capacity_review.py`、`test_strategy_process_observation.py`。
- `docs/development/`：CURRENT、STATUS、ISSUES，原`tasks/S/TASK-FIX-002.md`、`TASK-S-05-003.md`，本`tasks/integration/TASK-REV-008.md`，新增`tasks/S/TASK-S-04-004.md`。
- `docs/knowledge/`：`capabilities/INDEX.md`、`modules/S/S-04.md`～`S-07.md`；`docs/contracts/`：`strategy-runner-v1.md`、`strategy-custom-check-v1.md`。

不修改正式baseline、ROADMAP/plans、Standards、AGENTS/Skills、生产源码/制品/模板、前端产品或迁移，不暂存/提交/推送。/tmp日志、隔离证据及派生索引不计作仓库业务交付。

最终静态核验退出0：17路径、3个Python AST、14个Markdown中的433个本地链接/锚点全部有效，3个新增文件未忽略，暂存0、HEAD/分支未变，`git diff --check`通过；`/tmp/rev008-static-final.json`。宿主procfs只读匹配本次两处隔离目录、测试/正式Runner夹具及guardian，活进程0，无参数/环境输出、无信号或接管原服务；`/tmp/rev008-process-final.json`。本窗口全部测试/服务/索引writer已结束。

完整draft另交只读critic核对§1～11、17路径diff/状态、原任务及下一G4任务和既有日志，结果CLEAR：未发现证据/结论或收尾状态矛盾，确认helper仍保留活态判定/原门槛、历史归因限制和模块边界。critic未写仓库或重复运行OS/Java/索引，其审阅不另计运行测试。
