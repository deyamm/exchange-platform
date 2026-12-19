# 问题、风险与待确认事项

初始化：2026-12-18（Asia/Shanghai），源码基线 c2b3c62。这里只维护持续影响开发/验收的事项；正常未开发功能由 ROADMAP 管理。问题状态和流转见 [INDEX](INDEX.md#issues)。当前任务及阻塞摘要只见 CURRENT。

## 1. 编号与证据引用

继承已有 bootstrap 的 GAP-01～12，作为已有差距分析引用；本表对存在不确定性或验收风险的部分建立项目级 ISSUE-001 起的管理条目。Q/E/I 原编号在不同模块知识中重复，因此始终使用“原文件 + 编号”，不将它们改名或擅自关闭。GAP 的完整实现建议仍归原文，本表只维护风险、影响及处理/关闭条件。

关联任务“—”表示尚无授权业务处理任务；TASK-KNW-001 只登记，不代表已开始解决问题。严重程度 HIGH 不表示当前文档任务阻塞。未来进入所列场景时，必要条件不满足就阻塞该范围，并关联具体任务；不得用 NONE 推断具备上线条件。

## 2. 项目问题台账

| 问题编号 | 类型 | 严重程度 | 问题描述 | 影响范围 | 状态 | 关联任务 | 依据及处理/关闭条件 |
|---|---|---|---|---|---|---|---|
| ISSUE-001 | DATA_GAP | HIGH | 历史成员、退市/修订/披露、公司行为及预热数据的实际覆盖未核验，当前 Dataset/成分不等于历史内容版本 | D0 起核验；D2 公司行为/估值、D4 历史消费、D6 有效回测 | OPEN | — | [GAP-01/02](../bootstrap/REUSE_GAP_ANALYSIS.md)；投资技术设计 §9/17.3。建立实际来源/区间/缺口矩阵及可见性样例，验证缺失拒绝和未来数据阻断，满足具体场景才关闭对应范围 |
| ISSUE-002 | DEPENDENCY | HIGH | 原实现、SDK、公共计算及依赖的保留/可加载方案未确定，当前内存注册/配置快照不能还原历史代码 | D3 发布、D4 运行、D5 自定义、D6 重跑 | OPEN | — | [GAP-03](../bootstrap/REUSE_GAP_ANALYSIS.md)、[PY-Q1](../standards/python.md#py-q1)、投资技术设计 §7。确认不可变构建方案，并验证覆盖拒绝、缺件拒绝、引用保护/删除互斥；不以摘要替代可加载制品 |
| ISSUE-003 | DESIGN_GAP | HIGH | 工程、研究主档/当前配置及G4不可变配置/目标原子确认已落实；持久任务/尝试/租约、事件原子提交及明细/归档仍待首用方案 | D3～D6版本/运行/大结果及后续账户事务；不阻塞已验研究主档 | OPEN | TASK-COM-001；[TASK-P-01-001](tasks/P/TASK-P-01-001.md) | [ARCH-Q1](../standards/architecture.md#arch-q1)、[JAVA-Q1](../standards/java.md#java-q1)、[DB-Q2](../standards/database.md#db-q2)、GAP-05/10；2026-12-19主档表/唯一编码/审计/CAS/API/本地事务及真实重启验证通过，见[契约](../contracts/portfolio-master.md)和[证据](../acceptance/TASK-P-01-001.md)。后续版本/运行问题仍OPEN，不提前选中间件或关闭广义缺口；D1-G2当前配置及真实来源读取增量见[TASK-P-02-001](tasks/P/TASK-P-02-001.md)和[证据](../acceptance/TASK-P-02-001.md)，G4版本分层/行锁幂等/原子确认及真实异常回滚增量见[构建契约](../contracts/portfolio-build.md)、[证据](../acceptance/TASK-P-03-002.md)；不关闭整项问题 |
| ISSUE-004 | DECISION | HIGH | 成交取价/滑点/费用、账务精度/舍入、公司行为细则及账户并发提交方式待落实 | D2 H-02～06、D6 B-03、D7 调仓 | OPEN | — | [DB-Q1](../standards/database.md#db-q1)、投资技术设计 §11/17.3、GAP-08。确认带版本的规则并验证 T+1/涨跌停/停牌、冻结释放、部分成交及并发幂等；设计黄金样例 793 元已实现盈亏、6003 元剩余成本、597 元浮盈须可核对 |
| ISSUE-005 | DECISION | HIGH | 共享绩效的采样/年化/无风险收益、外部现金流边界估值及真实输入覆盖待确认 | D6 B-04 首用，D8 P-06～08/H-07～08 | OPEN | — | [PY-Q2](../standards/python.md#py-q2)、GAP-09、投资技术设计 §13。固化计算参数/版本及缺失语义，验证净值样例、入金不计收益、TWR/费用/归因对账；不复用 placeholder |
| ISSUE-006 | SECURITY | HIGH | 自定义代码 OS 隔离产品、资源/网络/文件系统限额及安全验收环境未定 | D5 注册/上传/导入/自定义校验和执行 | OPEN | — | [SEC-Q2](../standards/security.md#sec-q2)、[SEC-007](../standards/security.md#sec-007)、投资技术设计 §8/17.3。确认方案并通过导入越权、资源耗尽、超时、文件/网络/凭据边界测试才可启用；普通子进程不视为安全沙箱 |
| ISSUE-007 | DECISION | MEDIUM | M/A 概要仍为 review/draft，M 同版本副本不一致，长期权威维护源未确认 | 上游正式变更及 M/A 需求差异裁决 | OPEN | — | [PROJECT 输入差异](../context/PROJECT.md#evidence)、[ARCH-Q2](../standards/architecture.md#arch-q2)。确认权威路径、版本/生效状态及副本维护方法；本轮固定 baseline 输入，不自动覆盖任一副本 |
| ISSUE-008 | DECISION | HIGH | 条件组混合逻辑：A 概要顺序合并与实际 AND 优先于 OR 不同 | A-10/11 及 D1/D3/D4 投资条件消费 | OPEN | — | [03-05 I-11](../knowledge/modules/A/03-05-issues.md)、A-10 §11。A=TRUE/B=FALSE/C=FALSE，A OR B AND C 两种规则结果分别 FALSE/TRUE。需确认目标规则、兼容及版本策略并验证；裁决前不声称混合条件业务一致 |
| ISSUE-009 | TEST_GAP | HIGH | 局部通过、既有失败、HTTP/service 超时和真实闭环缺证并存，尚无全量/容量验收基线 | M/A 回归；D0 验证准备、D9 全体验收；相关能力接入任务 | OPEN | — | [复用验证](../bootstrap/REUSE_GAP_ANALYSIS.md#validation)、[03-04](../knowledge/modules/A/03-04-issues.md)、[03-05](../knowledge/modules/A/03-05-issues.md)、[03-06](../knowledge/modules/A/03-06-issues.md)、[TEST-Q1/2](../standards/testing.md#test-q1)。区分 copyRule/addTarget 失配、年度增长单位错误、生命周期观察点错误、浏览器失败和超时；修订/定位后执行必要独立/真实依赖/回归并留下证据，未运行不关闭 |
| ISSUE-010 | SECURITY | HIGH | 现有缓存/快照无用户维度，服务端对象授权/内部身份及实际部署网络边界未验收 | 新账户/运行对象及共享结果；对外/多用户开放前 | OPEN | — | [SEC-Q1](../standards/security.md#sec-q1)、GAP-11、[03-06 I-03/11](../knowledge/modules/A/03-06-issues.md)。明确受信身份、对象访问范围/内部调用边界并验证隔离；不因鉴权头/登录页存在宣称授权完备，不额外引入需求外角色平台 |
| ISSUE-011 | DEFECT | HIGH | 清洗规则主档/版本缺失，ruleCodesJson 未形成 cleaningRules 内容下发 | M-04 及需要清洗保证的 M-01/06 数据生产 | OPEN | — | [03-01 Q-04/Q-12](../knowledge/modules/M/03-01-issues.md)、[03-02 E-06](../knowledge/modules/M/03-02-issues.md)。按确认范围建立规则管理/版本解析并真实验证配置到执行；本轮不修复，不将有规则编码解释为清洗生效 |
| ISSUE-012 | TECH_DEBT | HIGH | M 配置/引用保护、快照冻结、执行并发/回调幂等及留痕不完整 | M-01～03/05～07；后续依赖数据质量及可靠性 | OPEN | — | [03-01 Q-01～11](../knowledge/modules/M/03-01-issues.md)、[03-02 E-01～12](../knowledge/modules/M/03-02-issues.md)。按实际消费风险拆 FIX，确认配置/版本/物理身份与回调终态、重试/并发及留痕证据；不把采集机制升级为投资通用可靠任务 |
| ISSUE-013 | DEFECT | MEDIUM | M 查询筛选/摘要/概况及追溯入口/URL/字段/历史关联未完整实现 | M-08/09 与数据来源追溯验收 | OPEN | — | [03-03 E-01～13](../knowledge/modules/M/03-03-issues.md)。按正式需求核对路由、契约/筛选和历史关联，执行真实查询/追溯；当前来源不可据此承诺完整重放 |
| ISSUE-014 | DEFECT | MEDIUM | A 场景/视图入口与字段契约、默认/引用约束及关注多组关系存在静态差异 | A-01/02/04；复用关注范围时 | OPEN | — | [A-01](../knowledge/modules/A/A-01.md)、[A-02](../knowledge/modules/A/A-02.md)、[A-04](../knowledge/modules/A/A-04.md) §11。界定设计消费范围并核验字段/路由/关系保存，不将尚未设计的动态页面引擎当修复目标 |
| ISSUE-015 | TECH_DEBT | MEDIUM | A 概览/详情局部占位、日期/分页/缓存/迟到响应和来源原因展示不足 | A-07～09/12/14/15；投资不得沿用错误历史/绩效解释 | OPEN | — | [03-05 I-01～10/14](../knowledge/modules/A/03-05-issues.md)、[03-06 I-04～09](../knowledge/modules/A/03-06-issues.md)。按需求拆分、验证实际场景；股票详情最新财务不能作为回测历史可见输入 |
| ISSUE-016 | ENVIRONMENT | HIGH | 研究主档/配置及手工构建确认的隔离schema/Flyway/Redis/真实Python SQL与HTTP链已验证；Python声明差异、其他数据源/部署及容量尚未完整核验 | D0其余环境准备；各阶段真实依赖首用 | OPEN | [TASK-P-01-001](tasks/P/TASK-P-01-001.md) | 2026-12-19使用自有临时MySQL/Redis及analytics/research/gateway完成迁移、并发、重启/清缓存和真实页面，见[证据及复现入口](../acceptance/TASK-P-01-001.md)。未连接真实业务库；发布消费态fixture不证明生产采集发布。其余环境/容量按后续实际依赖核验，不据此判D0全部通过；D1-G2当前配置及真实来源读取增量见[TASK-P-02-001](tasks/P/TASK-P-02-001.md)和[证据](../acceptance/TASK-P-02-001.md)，G4实际行业/计算/确认事务及3条浏览器增量见[G4证据](../acceptance/TASK-P-03-002.md)；不关闭整项问题 |
| ISSUE-017 | DECISION | HIGH | 正式docs及G3已提交；G2/G4部分必要测试仍被忽略，G4新交付未提交，跨克隆验证入口仍不齐 | 必要测试及新成果持久共享 | OPEN | [TASK-P-03-002](tasks/P/TASK-P-03-002.md) | G4复核：新增Java适配测试/真实Python集成/浏览器与修改的2个隔离夹具共5个文件被原规则忽略，继承旧G1/G2测试同样需保护；新业务代码/Python独立测试/文档普通status可见，尚未提交。完整清单见[G4证据](../acceptance/TASK-P-03-002.md)。未改忽略规则或强制暂存；按后续共享授权处理最小白名单/提交并实证恢复后关闭 |
| ISSUE-018 | DECISION | MEDIUM | AGENTS 与四个项目 Skills 的原待核验版本现已随 e72c560 提交；与 Development 的静态联合核验已完成 | D0 管理规则接入核验 | CLOSED | [D1 规划核验](plans/D1.md#1-输入与现状核验) | 2026-12-18 按本次 project-start/D0 核验授权逐份读取五文件并对照 INDEX：授权/单活动任务、能力串行切换、独立审查/真实集成、收尾/Git 保护兼容，未发现需修改规则的冲突；关闭范围仅为管理文件接入，非 D0 全阶段或业务运行验收，未修改 AGENTS/Skills |

| ISSUE-019 | ENVIRONMENT | MEDIUM | Docker图/FTS及MCP可调用，query/context有异常关系历史，detect_changes仍漏未跟踪代码，流程预算截断 | 图谱定位/风险判定可信度；源码/实际测试补核下不阻塞本次手工链 | OPEN | [TASK-P-03-002](tasks/P/TASK-P-03-002.md) | G4绑定exchange-platform，单写入器index-only/pdg更新到07de04c，graph/FTS available、runner current，业务源内容current；本次detect_changes仅21已跟踪文件/54符号、0流程/low，仍漏新增实现。索引报告1246入口/1412调用预算截断；不采信其完整风险覆盖。实际源码/import/路由及Java40/Python67/真实集成28补核，见[G4证据](../acceptance/TASK-P-03-002.md)。末轮仅6份收尾文档增量刷新退出1且无错误原因，上次业务代码索引成功；下一窗口需重新核验。末轮失败后只读status为stale，graph仍available、索引HEAD为07de04c，contentDrift为not-checked；不宣称最终全索引current。未修复工具，不以缺失边证明无影响 |

## 3. 门槛与人工确认

当前无活动执行任务；研究主档及D1-G2当前范围/静态约束无剩余阻塞。ISSUE-003的主档及当前资产配置持久化/服务归属已落实，D1不可变配置/目标确认版本仍需在首次使用时落实；混合条件启用前处理 ISSUE-008；D2 成交记账前处理 ISSUE-004 及对应 ISSUE-001 输入；D3/D4 发布运行前处理 ISSUE-002/003；D5 自定义代码加载前处理 ISSUE-006；D6 历史闭环必须有 ISSUE-001/004/005 的相应证据。ISSUE-009/016 按各阶段实际依赖把关，不能等 D9 才开始处理。

需要人工决定的是权威设计源、尚未落实的重大部署/运行构建/隔离方案、交易精度和绩效细则、混合逻辑兼容及文档共享策略。AGENTS/Skills 本次静态联合核验已有依据，不能继续描述为未核验。建议保持技术设计 §17.2 总顺序，仅按首次使用拆功能组；普通拆任务不重新审批，重要阶段顺序变化按 ROADMAP 记录方案及影响后确认。

关闭流程：OPEN → IN_PROGRESS（关联实际处理任务）→ RESOLVED（已实施措施、仍待验证）→ CLOSED（必要验证及关闭证据齐备）；发现未解决可返回 OPEN/IN_PROGRESS。明确延后须写 DEFERRED 的理由、接受范围、复核触发点及不阻塞依据；阻塞性问题不得仅改 DEFERRED 就解除门槛。问题关闭后保留编号；拆分条目保留父问题及未解除范围，避免局部修复关闭整组历史问题。
