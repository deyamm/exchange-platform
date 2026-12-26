# TASK-INT-003 D5真实集成与安全出口

## 基本信息

| 字段 | 内容 |
| --- | --- |
| 编号/类型/状态 | TASK-INT-003 / INTEGRATION / DONE；唯一写入任务 |
| 阶段 | D5/G5；S-02/03/04/05/06/07与既有H历史适配 |
| 前置 | TASK-S-04-004完成且ISSUE-028关闭；G1/G2/G3既有证据按原范围复用 |
| 权限 | 2026-12-26用户授权project-start、D5既有计划下task-development、实际代码/必要测试/复用判断/自检及task-closeout；仅测试新建隔离制品可清理，无Git stage/commit/push或生产启用授权；不生成后续阶段计划 |

## 本次启动与实施计划

启动时实际基线`master@4b93286f71d3150b692d6fdb61f32620571f4c99`，工作区/暂存干净。G4成果已提交；当时CURRENT和G4检查点中的ec81dec/未提交描述是历史事实，不能照搬。启动时G4/ISSUE-028仍未通过，本任务先验证和修复这一直接集成前置，不另启业务任务；独立安全出口不能以实现者自检替代。

1. 复跑既有G4，用真实MySQL并发覆盖bind/invalidate/运行控制、清理先提交及慢H远程行锁；在既有S门锁协议内让忙H行立即拒绝并回滚，不改变H资产规则或引入新设施。
2. 沿StrategyTemplateIntegrationTest生产服务链补G5 UPLOAD/DEVELOPMENT→固定模板/策略（含综合）→正式Runner→H成交/反馈/下一实际状态→清理→重启/停Python后Gateway/Chrome原ID读取；复用既有拒绝/安全/兼容场景。
3. 串行运行Java真实集成、Python真实OS安全/生命周期及前端必要测试；自检事务、pin、清理不可逆与原读。独立审查若未执行则保留REVIEW出口，不虚称D5完成。
4. 增量更新任务、相关模块知识/契约、STATUS/ISSUES/CURRENT及Git/索引检查点；不建下一阶段计划。

## 集成目标与边界

依据ROADMAP D5、TASK-KNW-007 G5、投资需求V1.0 §12.9/12.10/14及概要§5.3.2.1.4.6/6.6/12，验证UPLOAD和DEVELOPMENT自定义实现经隔离检查、固定模板/策略版本、正式Runner及真实H历史采用/成交/反馈，再经G4隔离制品清理后仍能按原S/H身份读历史。逐项判断D5适用出口。只删除本任务新建的隔离制品；BUILTIN部署副本需拒绝删除。D6完整回测、D7/P/日常H、D8绩效、生产/live来源及全站IAM不在范围。

必须使用S-02固定模板、S-03版本及传递闭包、S-04原字节/清理、S-05生产Runner、S-06原决策、S-07原读、H既有历史适配和真实Gateway/research/FastAPI/隔离MySQL/Redis/Chrome。P与B不作为前置。复用CAP-01/02/17/19/23，不建新平台。

## 真实闭环

隔离环境中自定义登记→受限检查→固定模板/策略发布（含综合子版本）→正式Runner事件→同一H历史实例采用、成交/反馈、下一事件读实际状态→按原ID查看运行/决策/反馈→解除可解除关系并停止可恢复实例→清理预览与明确确认→下载/复查/执行拒绝→停Python/行情后Gateway/Chrome原ID历史重载。另覆盖BUILTIN清理拒绝、摘要共享引用、H失效前后、活动直接/传递引用、pending事件/租约/待采用/pin。

S拥有可执行字节和墓碑；S-02模板、S-03快照/依赖、S-05事件/租约、S-06决策、H账户/成交/反馈仍由原模块持有。清理不删定义/结果、不自动换版本或恢复字节。运行VALID不等于H采用/成交；墓碑后新执行与恢复明确拒绝，原读仍成立。未知引用或远程退出状态必须拒绝。

## 并发和验收

TASK-S-04-004与ISSUE-028须先解除。使用真实隔离SQL事务证明引用先提交则清理拒绝、清理先提交则引用创建/恢复/激活/claim拒绝；覆盖发布、启停、恢复、H bind/invalidate/runtime控制与慢H远程事务竞态。操作pin仅在远程结束/回收确认后释放；清理字节、墓碑、审计同事务回滚/提交，重复确认幂等。超时、迟到结果和SQL故障不得产生半提交或源码泄漏。

沿用StrategyTemplateIntegrationTest真实MySQL/Flyway、Redis、生产Controller/Service/Mapper、Gateway、FastAPI、OS Runner和Chrome。允许隔离HTTP等待/故障钩子，但业务需走生产层。核对原始SQL事实、接口响应和浏览器重载；禁止清理已有本机业务制品。独立安全审查无未关闭出口阻塞。按TEST-009记基线、依赖、命令/cwd、环境、退出码、数量/跳过、样本及未覆盖。实现、独立验证、集成验证、业务验收分列；夹具/API桩不能替代真实闭环。

## 实际实现与复用判断

ISSUE-028根因是S全域制品gate持有者等待H远程事务所持实例/账户/绑定行，导致无关S引用或清理排队。兼容扩展既有Mapper，保留gate与S→H锁序，gate内使用`FOR UPDATE NOWAIT`；`StrategyArtifactLocks.available`仅将MySQL 3572转为40901 `HISTORICAL_STATE_BUSY`，异常使整个短事务回滚，其他SQL异常保留原因。覆盖Runtime实例锁、环境提交锁、H bind保留及invalidate终结。H advance/adopt保留原锁和资产事务，不在远程工作中取gate；没有新增迁移、CAP、全局锁设施或H计算规则。

复用已有S-04字节/墓碑/pin、S-02固定模板、S-03发布/传递闭包、S-05事件/租约/Runner和H真实采用/核算/原反馈；CAP-01/02提供协议及持久化，CAP-17/19/23提供既有证据/原读交互。新增只限小型锁冲突转换及既有真实集成套件增强；CAP-10/13/14仅参考，不建通用制品服务、沙箱平台或另一套账本。BUILTIN部署副本继续拒绝清理；未知远程退出保留pin。清理事务仍原子清字节/写墓碑/留审计，实际删除仅作用于本测试新建隔离数据。

`StrategyTemplateIntegrationTest`复用生产层增加UPLOAD及DEVELOPMENT综合两条闭环，第一次真实采用/09:15成交后改变隔离行情，下一事件必须读到正的实际持仓；第二待采用由失效取消。真实删除后拒绝恢复/新建实例/重新绑定，停Python并删测试行情/指标后仍通过Gateway/Chrome按原ID读S运行/原决策/H反馈，SQL核对无新增计算事实。SQL锁持有分别覆盖账户及绑定；真实慢advance停于行情HTTP，真实慢adopt停于日历HTTP，期间bind、停止、claim、invalidate应在3秒内业务拒绝且无半实例/修订/事件run，无关摘要确认必须在H释放前完成。

完整回归还发现`strategy-implementation.browser.cjs`仍断言旧版“尚未接入运行框架”；按G4已有产品提示改成“按固定发布版本及运行准入判断”，没有改产品文案或放宽业务断言。

完整首轮另有3项测试预期失时：新增下一事件合法推进instance revision后，两个旧原读用例仍与第一次决策时的当前instance投影整体比较；现分别严格比较不可变原决策全部字段、以及断网前后当前instance投影，清理场景仍要求STOPPED。旧综合自引用用例预期先创建缺失子版本草稿再发布拒绝，但G4已在草稿准入拒绝缺失/清理子闭包；现断言40901且无半身份，后续基于已有版本的传递环发布拒绝仍保留。均未修改产品行为，失败日志保留。

## 正式功能及出口映射

| ROADMAP / 需求 | 实现、复用及验收入口 | 边界 |
| --- | --- | --- |
| S-04登记、上传（§10.2.1.4.1～2） | BUILTIN的ImplementationService、UPLOAD/DEVELOPMENT的AdmissionService及统一Candidate/CustomChecks；G2固定模板/发布，G5两来源真实H闭环 | 单文件、可信路由赋来源；不直接创建具体策略，不接任意路径/依赖安装 |
| S-04查询、检查、版本（§10.2.1.4.3～5） | 原定义/来源/固定声明查询；隔离检查/复查；不可变字节/摘要；ImplementationIntegrationTest同版幂等/异内容拒绝、无半登记/旧原读 | 检查通过不等于收益、全历史数据就绪或执行承诺；旧固定构建不静默升级 |
| S-04文件及开发骨架（§10.2.1.4.6～7，§12.9） | 原文件查看/下载、G4预览/确认/墓碑/共享摘要及独立S无H清理；G1五份阶段/完整骨架及授权；G4七例和G5真实删除/并发 | 活动直接/传递、可恢复实例/绑定、pending/lease/pin阻删；BUILTIN部署副本拒删。未来B/P引用首次接入必须参与同一互斥，不以扫描0条声称覆盖 |
| S-02三来源及S-03可用性 | 原固定模板/参数/版本/来源筛选与唯一所属阶段；UPLOAD直接及DEVELOPMENT综合固定child publication，原内置/部分阶段兼容 | 沿原发布，不复制模板或发布框架；原版本及旧摘要保持 |
| S-05受限运行（§14.4/14.5适用） | G1/G3独立安全证据+本轮真实OS复验；正式事件/原子提交/H采用/成交/反馈/下一实际持仓；失败/取消/迟到/租约/SQL回滚既有回归 | S决策不直接改资产；SDK仅声明的已收敛主档四字段，64次计数为API契约，真正边界是可信输入及OS；D6/B、D7/P/日常另验 |
| S-07保留（§12.10） | 真删字节后停Python/行情、Gateway/Chrome原ID重载原run/decision/H反馈；元数据/依赖/审计保留，无重算/回填 | 差异/表现D7/D8未建设；不扩大为完整模块通过 |
| 安全/资源/部署（概要§6.6） | 专用双端能力授权、默认关闭；Bubblewrap/seccomp/rlimit/guardian及候选192KiB/事件8MiB profile，真实越界/资源/服务死亡/取消/120秒回收 | 只适用本机Linux明示profile/版本；生产启用、跨平台、多租户/IAM及live/全历史来源未验 |

<a id="verification"></a>
## 实际验证证据

日期2026-12-26（Asia/Shanghai），基线为上述HEAD加本TASK工作区。Java使用既有JDK17/Maven离线仓库、真实隔离MySQL/Flyway、Redis、Python3.11/FastAPI、research、Gateway和Chrome；测试自行创建`/tmp`数据及进程。M/A HTTP使用生产服务路由和本任务隔离种子，仅等待/故障/来源可用性由测试钩子控制，不当作live/全历史供应商验收。Java受限链与Python OS套件串行。表中方法数不另加内部浏览器子用例，也不把重复复跑相加成独立场景。

| 验证层级 | 实际命令及cwd | 结果与证据 |
| --- | --- | --- |
| 前置G4实现者复验 | cwd `backend`；`mvn -o -B -ntp -pl invest-research/invest-research-server -am '-Dtest=StrategyTemplateIntegrationTest#g4*' -Dsurefire.failIfNoSpecifiedTests=false test` | 退出0，7方法，失败/错误/跳过0，BUILD SUCCESS，1分31秒；`/tmp/int003-g4-before.log`。不追认G4旧8项未通过记录 |
| G5首轮及修正 | 同Maven参数，选择`StrategyTemplateIntegrationTest#g5*` | 首轮4方法2失败1错误：隔离行情未变化没有产生待采用、第二实例先触发固定绑定拒绝而未到目标锁、独立摘要样本版本与源码声明不同。先修正隔离样本与触发点，保留`/tmp/int003-g5-locks.log`、`int003-g5.log`失败日志 |
| G5四例实现者最终复跑 | cwd `backend`；同上`#g5*` | 退出0，4方法，失败/错误/跳过0，BUILD SUCCESS，1分46秒；`/tmp/int003-g5-final.log`，隔离目录`/tmp/s02-integration-5453374342252675453`。此轮未含后来新增的慢adopt及claim增强，不冒充五例结果 |
| 完整Java兼容首轮 | cwd `backend`；`timeout 900s mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest=StrategyImplementationIntegrationTest,StrategyTemplateIntegrationTest,StrategyRunnerProtocolTest,StrategyDeclarationRulesTest,StrategyDraftRulesTest,StrategyIdentityServiceTest,StrategyRuntimeQueryServiceTest -Dsurefire.failIfNoSpecifiedTests=false test` | 退出1，146方法4失败/0错误/0跳过，9分27秒；七类18/66/6/43/6/2/5。失败为上述文案、两项当前instance比较及self草稿预期，其他142方法通过，不能称此轮全通过。日志`/tmp/int003-java.log`；隔离目录`/tmp/s04-integration-7109280218846399268`、`/tmp/s02-integration-8017878189389969721`。新增第五G5及claim增强在此轮编译之后，不算本轮覆盖 |
| 独立Java G4/G5及实现管理 | cwd `backend`；同Maven参数、`timeout 540s`、`'-Dtest=StrategyTemplateIntegrationTest#g4*+g5*,StrategyImplementationIntegrationTest'` | `/root/cleanup_review`实际执行，退出0、30方法（18+7+5）、失败/错误/跳过0，BUILD SUCCESS，3分41秒；`/tmp/int003-independent-java.log`。证据目录`/tmp/s04-integration-9597236404875770113`、`/tmp/s02-integration-11460802272140928517`。含真实慢advance/adopt及claim增强，不只读开发日志 |
| 独立Java失败项定向复验 | cwd `backend`；同Maven参数、选择`StrategyTemplateIntegrationTest#historicalHBrowserReadsOriginalFeedbackWithRunnerAndMarketOffline+g3CustomBrowserOriginalFeedbackWithRunnerOffline+compositeClosureConcurrencyAndRollback` | 独立退出1、3方法1失败/0错误/0跳过，1分19秒；两个原读修正通过。self手写请求遗漏必填styleTags，被基本请求校验提前40001；独立审查确认不能把预期改为40001冒充固定闭包拒绝。已补完整请求（复制已验证draft、只改child，styleTags空列表），保留40901及零半身份断言。`/tmp/int003-independent-java-extra.log`；不追改成全通过 |
| 实现者最终受影响回归 | cwd `backend`；`timeout 300s mvn -o -B -ntp -pl invest-research/invest-research-server -am '-Dtest=StrategyTemplateIntegrationTest#compositeClosureConcurrencyAndRollback+g4ActualDeletionRetainsOriginalHFeedbackAndChromePages+g5UploadToHFeedbackCleanupAndOfflineOriginals+g5DevelopmentCompositeToHFeedbackCleanupAndOfflineOriginals' -Dsurefire.failIfNoSpecifiedTests=false test` | 退出0、4方法，失败/错误/跳过0，BUILD SUCCESS，1分42秒；`/tmp/int003-java-final.log`。最后self请求修正及共享原读helper的三条真删路径实际通过；不冒称此轮是独立执行 |
| 前端逻辑 | cwd仓库根；`node --test frontend/tests/strategy-cleanup.test.cjs frontend/tests/strategy-history.test.cjs frontend/tests/strategy-identity.test.cjs frontend/tests/strategy-runtime.test.cjs` | 退出0，4文件通过，失败/跳过0，2072ms；`/tmp/int003-frontend.log` |
| 前端构建 | cwd `frontend`；`npm run build -- --outDir /tmp/int003-frontend-dist` | 退出0，构建通过；`/tmp/int003-build.log`。沿用既有CDN/分包提示，产物仅/tmp |
| 独立清理/锁/功能审查 | `/root/cleanup_review`只读本地Java差异、未跟踪helper、引用/pin/H/Runtime/Python退出源码和需求§10.2.1.4/12.9/12.10、G4/G5；独立运行见上述两行 | 未确认阻塞实现缺陷；两次独立`git diff --check`退出0。真实慢advance/adopt和claim已独立通过，原coverage note解除；支持关闭ISSUE-028/G4，原读/self修正源码合理。确认S-04七项有实现，建议IMPLEMENTED而三维验证保留PARTIAL；D5适用出口需合并本轮最后4项及独立OS结果。报告`/tmp/int003-cleanup-review.md`，其临时进度/失败记录仍保留 |
| 独立Python OS/容量/协议/兼容 | cwd `data-server`；`timeout 180s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_event_capacity tests.test_strategy_custom_runner_review tests.test_strategy_custom_runner tests.test_strategy_sandbox tests.test_strategy_sandbox_lifecycle tests.test_strategy_sandbox_review tests.test_strategy_candidate_protocol tests.test_strategy_implementation tests.test_strategy_runner tests.test_strategy_capacity_review tests.test_strategy_process_observation -v` | `/root/sandbox_review`独立执行，86方法43.436秒，0失败/错误/跳过、OK；`/tmp/int003-python.log`。8MiB少一/等界分别wall=656/577ms、采样树峰值RSS=55095296/50335744字节、输出各1240字节；采样不是硬峰值保证。含文件/网络/凭据/进程拒绝、CPU/地址空间/双输出/时限、守护回收、服务死亡窗口、FD/flock及10000完整主档/实际持仓、UTF-8边界，不裁剪数据 |
| 独立正式Runner生命周期 | cwd `data-server`；`timeout 165s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest tests.test_strategy_runner_lifecycle -v` | `/root/sandbox_review`独立执行，退出0，2方法、123.564秒，失败/错误/跳过0、OK；真实断连回收后下一合法事件恢复，以及36个独立固定慢子版本自然跨过120秒、HTTP 504/固定错误、119～125秒时限、后代回收和下一事件恢复均通过。`/tmp/int003-lifecycle.log` |

上述Java最终有效结果由完整首轮、独立定向复验和实现者最后4项合并判定：七类147个不同方法（18/67/6/43/6/2/5）均有本轮最终有效通过证据，不能把重复运行累计为更多场景，也不能称首轮全量已通过。完整首轮之后生产代码未再修改，后续仅测试请求/原读预期修正及慢adopt/claim覆盖增强；未再次一次性全量运行147方法。实现者最终4项与独立Python结果已补齐，TASK-INT-003所授权实现、必要测试、自检及D5明示适用业务出口完成；没有宣称全S/H模块、生产部署、跨平台、多租户/IAM、live/全历史数据或D6～D8完成。

本轮Python3.11.15/FastAPI0.136.0/Pydantic2.13.2、本机Linux/Bubblewrap/libseccomp环境；两端专用能力和默认关闭保持。候选`bwrap-check-v1`输入196608字节，事件`bwrap-event-v1`8388608字节；共享源码131072、双输出65536、CPU2秒、地址空间268435456、墙钟5秒、FD32、进程1、临时写0、同uid并发1；guardian独立6秒watchdog。SDK计数可由候选在进程内改写，不把64次API约束称不可绕过安全配额；真实边界是预收敛输入和OS。独立审查未确认本次新增隔离缺陷；剩余生产/跨平台/IAM限制不因这些实测关闭。

独立Python两组均退出0、严格串行，真实宿主OS执行；最终报告`/tmp/int003-sandbox-review.md`明确本机profile安全出口PASSED且无未关闭范围内阻塞。环境为Linux 5.12.0-051200-generic、Bubblewrap 0.4.0；候选/事件runtimeDigest均为`e61363330a15b23edd110d6f84fcace56dc800781b8dc39575be822f4f74388d`，SDK 1.0.0，环境观测保存在`/tmp/int003-sandbox-environment.json`。本轮未修改Python生产或测试源码。

| 结论层级 | D5明示范围最终结论 | 依据与限制 |
| --- | --- | --- |
| 实现及自检 | 完成 | ISSUE-028修复、复用判断、正式功能映射、147个不同Java方法的本轮最终通过证据及前端验证；不把首轮失败写成通过 |
| 独立验证 | PASSED | 清理/锁/引用源码及独立Java30+2方法通过；最新self请求只经实现者最终复跑通过，独立审查认可源码修正。独立Python86+2通过；不将实现者最后4项冒充独立执行 |
| 真实集成 | PASSED | 生产服务/真实隔离SQL、Redis、FastAPI、OS Runner、Gateway/Chrome，UPLOAD和DEVELOPMENT综合真实H采用/成交/反馈/下一实际持仓、清理及离线原ID读取；BUILTIN及旧构建兼容按原范围复验 |
| 业务验收 | PASSED（个人Linux/profile适用范围） | 按ROADMAP D5及有效计划G1～G5目标、功能映射和安全出口逐项归并；不代替生产部署、全模块或D6～D8验收 |

<a id="graph"></a>
## 图、自检及收尾检查点

GitNexus MCP已暴露，Docker单writer曾成功完整刷新；最后一次测试夹具修正后的增量刷新退出1并留下`incremental-in-progress`，保留于`/tmp/int003-index-closeout.log`。随后按工具恢复流程正常执行`analyze --index-only --pdg`退出0（40.8秒，63542节点/145016边/504 clusters/1243流程）；最终status索引/current均为HEAD `4b93286`、runner current、`incompleteReasons=[]`，唯一contentDrift是本任务Markdown。最终detect报告22文件/73符号/13流程/high；变更符号清单头部可定位新增NOWAIT mapper、bind/invalidate、runtime lock及适配，仍存在误连/漏边，未跟踪helper须以Git清单补核。之前68493节点及19文件critical中间结果不作为最终状态。MCP长驻staleness缓存仍可能报behind；impact UNKNOWN/0、跨语言/DI/SQL/HTTP边不足，taint/PDG无可用控制结论，不能证明安全。索引失败及恢复/最终结果见`/tmp/int003-index-closeout.log`、`int003-index-recovery.log`、`int003-index-status-recovery.json`、`int003-changes-closeout.json`；最终文档变化仍只造成Markdown漂移，不为文档重建。

最终自检：独立源码审查未确认阻塞缺陷；独立Java G4/G5及实现管理30方法通过，最终修正后实现者4项通过；最终有效Java证据覆盖147个不同方法。独立Python安全/容量/协议/兼容86项与正式Runner生命周期2项均通过，前端4个逻辑测试文件及构建通过。ISSUE-028关闭、G4明示范围完成；ROADMAP D5分配功能及本机Linux/profile真实集成、安全和清理出口判PASSED。S-04实现状态为IMPLEMENTED，其独立/集成/业务验收仍PARTIAL；S-05/07、H-09及D6/B、D7/P/日常、D8表现、生产启用、跨平台、多租户/IAM、live/全历史来源仍按各自范围保留。没有后续阶段计划、stage/commit/push或生产制品启用授权。

最终静态/Git核验：`python3 /tmp/int003-static-check.py`退出0，25个改动文件（24已跟踪、1未跟踪），HEAD及master未变、暂存0；清单包含新增`StrategyArtifactLocks.java`且未被忽略；修改Markdown的407个本地链接/锚点核验无错，`git diff --check`退出0。最终知识补充后再次核验结果保存在`/tmp/int003-static-final.json`。宿主只读`python3 /tmp/int003-process-check.py`退出0，10个隔离目录标识下`active=[]`；独立Python的worker/guardian残留扫描同样为空，无本任务待回收测试进程。只核对本任务身份，未停止既有GitNexus服务。最后一次只读索引status仍同HEAD、runner current、无incompleteReasons，CURRENT/ISSUES/STATUS/任务的Markdown漂移与收尾一致；其后仅补CAP-16知识和本段，无代码变化。

<a id="handoff"></a>
## 交接

本任务DONE且没有当前活动开发任务。实际基线仍为`master@4b93286f71d3150b692d6fdb61f32620571f4c99`；本文件、源码/测试、契约、知识、ISSUES及STATUS的全部工作区修改均未暂存、未提交，须保护并按下一次明确授权处理。测试/隔离子进程已核查收尽；GitNexus索引已从失败增量恢复到current，后续仅Markdown漂移。D5适用出口证据和残余范围见[验证与图检查](#verification)及[GitNexus限制](#graph)。不创建后续阶段计划，不隐含启动D6/D7或生产工作；任何后续工作均等待新的用户授权。
