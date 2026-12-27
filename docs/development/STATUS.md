# 模块及公共能力状态基线

初始核验：2026-12-20（Asia/Shanghai），`master@49fd66c1ad0c0d2b4f88ff4fbc6f62dc64879d90`。D1相关事实增量核验：2026-12-21，`master@35574dc80dc78953f1faffa9119eeb07f28782cf`，见[TASK-KNW-002](plans/TASK-KNW-002.md)；仅静态核验，未重跑业务测试。状态模型见 [INDEX](INDEX.md#state-model)，规划归属见 [ROADMAP](ROADMAP.md#coverage)。本文件唯一维护当前建设与验证状态，不复制任务实施方案。

## 1. 证据口径

初始核验为文档/源码静态核验；P域G1/G2/G3有后续实际运行证据，见对应任务。M/A 状态继承模块 §3/10/11 与同目录 issues 中有范围、命令和基线的历史记录；这些记录不升级为当前 HEAD 运行通过。PARTIAL 表示有确定实现缺口；UNVERIFIED 表示代码存在但未逐项确认正式范围完整性，不表示没有代码。NOT_RUN 也包含已启动但超时、没有完整断言结论的验证，原因在证据列；UNKNOWN 表示无可确认的历史专属验证证据。

FAILED 保留已知失败/错误，包含旧夹具失配，须结合问题归因；不等于判定生产实现错误。局部相邻测试不提升整模块状态。已有M/A业务验收为UNKNOWN；新增业务按任务实际验收子范围记NOT_RUN/PARTIAL/PASSED，D1隔离样本不能外推完整模块或live来源。集成未执行不能写 N/A。

| 证据入口 | 可继承的范围及限制 |
| --- | --- |
| [M 配置记录](../knowledge/modules/M/03-01-issues.md) | Java 元数据3项、SQLite读取7项、构建/局部清洗探针；不是配置 CRUD 或清洗管理验收 |
| [M 执行记录](../knowledge/modules/M/03-02-issues.md)、[M 查询记录](../knowledge/modules/M/03-03-issues.md) | Dataset元数据/受控读取邻接测试；真实采集、回调、事务、追溯未验 |
| [A 配置记录](../knowledge/modules/A/03-04-issues.md) | 规则/范围/计算局部通过；临时 MySQL 18项中16通过2错误，浏览器早期超时 |
| [A 分析记录](../knowledge/modules/A/03-05-issues.md) | Java30项、Python36项局部通过；Node旧契约失败、HTTP/服务超时 |
| [A 查询记录](../knowledge/modules/A/03-06-issues.md) | MySQL快照1项、Redis4项隔离组件通过；完整HTTP/页面/授权链未验 |
| [research目录](../../backend/invest-research/)、[D1源码增量核验](plans/TASK-KNW-002.md) §4～5 | 2026-12-21重查：只有启动骨架，无业务Controller/Service/Mapper/Entity/迁移；旧3个Portfolio DTO及P-01知识文件已删除。前端/Python未检出组合业务入口；target/class/pyc及旧报告不能作为实现证据 |
| [G2实际验证](tasks/P/TASK-P-02-001.md#verification) | 后续master@51fa0f9加G2工作区：Java规则/真实P→A查询与数据库11项、草稿Chrome综合交互1项、共享组件回归1项及前端构建通过；P/A为隔离schema，浏览器API为桩；不声明全栈或D1验收 |

| [G3实际验证](tasks/P/TASK-P-03-001.md#verification) | 2026-12-22，master@0c1be57加G3工作区；Java规则6项/真实P→A查询切片及隔离MySQL/Redis集成12项、Chrome配置/草稿/共享导航3项与构建通过；API桩与真实依赖分开，不声明G4/G5或业务验收 |
| [G4实际验证](tasks/P/TASK-P-04-001.md#verification) | 2026-12-22，master@c8ddf37加G4工作区；Java27项（P/A/M查询切片→Python HTTP→隔离持久化及规则/日历）、Python19项（估值11/受控读取8）、Chrome3项/前端构建通过。外部权益源为fixture、迁移V29隔离schema跳过、浏览器API桩；完整UI→网关/采集发布、task-review和D1验收未做 |

| [G2 H账户验证](tasks/H/TASK-H-03-003.md) | 001～003完成G2任务范围；003重跑Java50项、Python21项，包含H/P页面，页面小数股修复后H浏览器定向1项及前端构建通过。600000.SH真实M元数据/本地Dataset→H市场适配及ts_provider样本证明参考价8.89、估值8.85，12-22本地缺价时正确拒绝；原实现已复核。仅对选定范围成立，未验全市场或完整采集发布；H模块及D2整体未验收 |

| [G3 H日终验证](tasks/H/TASK-H-06-001.md#verification) | 2026-12-23，106e7b1加任务工作区；最终8项快照/事务用例及Chrome1项复验通过，其余49项H/P共享用例通过，Python21项及前端构建/静态通过。原完整58项运行的1项浏览器夹具失败及修复证据详见任务，不虚报单次58项全绿。真实隔离H/M/A/Python/SQL及页面原值已验；供应商为fixture，未重跑live，不代表H模块/D2整体验收 |

| [D2/G5集成与修复](tasks/integration/TASK-INT-002.md) | 2026-12-23，master@367d724加任务工作区；本轮真实来源读取、同账户权益/清仓/日终/收益及来源回放已执行，完整结果见任务§18。发现H-01待处理卖单绕过停用守卫，已补锁内检查及真实HTTP回归。[TASK-REV-002](tasks/integration/TASK-REV-002.md)独立复跑Java68项、Python36项和前端构建通过；本任务及INT-002为DONE，D2适用出口PASSED，H整模块仍PARTIAL；[审查报告](../acceptance/h-d2-review.md)保留原基线失败、自检及最终独立证据 |

## 2. 全部业务模块（53项，17个子系统）

最近任务一列只写可取得的实际任务文件。M/A 历史记录用知识入口追溯，不虚构已删除的任务。阻塞 NONE 仅表示尚无已选定下一步的明确阻塞，不表示依赖缺口不存在；问题及具体门槛见 ISSUES。

### M 域

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| M-01 | 采集任务管理模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | 配置/映射已有；同版本可变、发布校验及规则闭环待补；ISSUE-007/008；[模块§3/10/11](../knowledge/modules/M/M-01.md) |
| M-02 | 数据主题管理模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | 目录 CRUD 已有；引用删除和层级约束不足；[模块§3/10/11](../knowledge/modules/M/M-02.md) |
| M-03 | 数据类型管理模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | 字段/版本已有；引用保护及发布完整性不足；[模块§3/10/11](../knowledge/modules/M/M-03.md) |
| M-04 | 清洗规则管理模块 | PARTIAL | PARTIAL | UNKNOWN | UNKNOWN | NONE | — | 仅外置三类清洗基础/配置字段；规则管理与版本执行未接通；ISSUE-008；[模块§3/10/11](../knowledge/modules/M/M-04.md) |
| M-05 | 执行调度模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | 手动/cron/快照已有；幂等调度、交易日和冻结参数不足；[模块§3/10/11](../knowledge/modules/M/M-05.md) |
| M-06 | 任务执行模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | 采集流水线已有；规则、可靠投递及分批事务边界未闭合；[模块§3/10/11](../knowledge/modules/M/M-06.md) |
| M-07 | 状态结果管理模块 | PARTIAL | PARTIAL | PARTIAL | UNKNOWN | NONE | [TASK-S-03-002](tasks/S/TASK-S-03-002.md#verification) | 受控指标绑定兼容增加definitionIdentity，真实M查询切片→A→S冻结/变更复查通过；Dataset元数据3项回归通过。仅此消费链已集成，回调防重、登记一致性及完整采集未验；[模块§3/10/11](../knowledge/modules/M/M-07.md) |
| M-08 | 查询管理模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | 目录/三类留痕已有；统一查询、过滤和运行概况不足；[模块§3/10/11](../knowledge/modules/M/M-08.md) |
| M-09 | 追溯管理模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | 快照聚合已有；追溯 URL/字段、历史内容不完整；ISSUE-009；[模块§3/10/11](../knowledge/modules/M/M-09.md) |

### A 域

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| A-01 | 应用场景管理 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | 场景 CRUD 已有；静态页面入口及关联约束缺口；ISSUE-009；[模块§3/10/11](../knowledge/modules/A/A-01.md) |
| A-02 | 关注标的管理 | PARTIAL | PARTIAL | UNKNOWN | UNKNOWN | NONE | — | 范围适配局部测试；多组保存、删除一致性尚有缺口；[模块§3/10/11](../knowledge/modules/A/A-02.md) |
| A-03 | 应用指标配置 | UNVERIFIED | PARTIAL | PARTIAL | UNKNOWN | NONE | [TASK-S-03-002](tasks/S/TASK-S-03-002.md#verification) | 新增只读受信指标解析，复用来源/单位/时间能力，真实M→A→S冻结/失效切片通过；主档仍为当前定义，无A版本仓库。正式范围完整性及其余CRUD链未逐项确认；[模块§3/10/11](../knowledge/modules/A/A-03.md) |
| A-04 | 视图配置管理 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | CRUD 已有；字段契约不一致且未发现展示消费；ISSUE-009；[模块§3/10/11](../knowledge/modules/A/A-04.md) |
| A-05 | 指标规则管理 | UNVERIFIED | PARTIAL | FAILED | UNKNOWN | NONE | — | 规则主体代码存在，未逐项确认全部设计覆盖；历史 MySQL 两类场景错误；ISSUE-006；[模块§3/10/11](../knowledge/modules/A/A-05.md) |
| A-06 | 标的标签管理 | UNVERIFIED | PARTIAL | FAILED | UNKNOWN | NONE | — | 标签主体代码存在，完整性未核验；历史单位场景错误；ISSUE-006/011；[模块§3/10/11](../knowledge/modules/A/A-06.md) |
| A-07 | 市场概览 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | 行业/概念、自选概览及导航有占位/缺失；ISSUE-017；[模块§3/10/11](../knowledge/modules/A/A-07.md) |
| A-08 | 股票详情 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | 详情已有；风险等占位，财务未按历史披露截止取数；[模块§3/10/11](../knowledge/modules/A/A-08.md) |
| A-09 | 指数详情 | PARTIAL | NOT_RUN | UNKNOWN | UNKNOWN | NONE | — | 详情已有；日期契约/分页/历史成员不足；HTTP 测试超时无结论；[模块§3/10/11](../knowledge/modules/A/A-09.md) |
| A-10 | 条件筛选 | UNVERIFIED | FAILED | UNKNOWN | UNKNOWN | NONE | — | 筛选代码存在，完整性待核；共享 Node 脚本旧 copyRule 失败；条件语义待确认；[模块§3/10/11](../knowledge/modules/A/A-10.md) |
| A-11 | 指标排行 | UNVERIFIED | FAILED | UNKNOWN | UNKNOWN | NONE | — | 排行代码存在，完整性待核；同一 copyRule 夹具失败，不等于排序生产缺陷；[模块§3/10/11](../knowledge/modules/A/A-11.md) |
| A-12 | 标的对比 | UNVERIFIED | FAILED | UNKNOWN | UNKNOWN | NONE | — | 对比代码存在，完整性待核；旧 addTarget 夹具失败，精度/真实矩阵待验；[模块§3/10/11](../knowledge/modules/A/A-12.md) |
| A-13 | 分析记录与结果回看 | UNVERIFIED | FAILED | PARTIAL | UNKNOWN | NONE | — | 核心保存/最近记录/回看已有，未逐项确认全部范围；局部真实MySQL/Redis通过，导入旧Node用例失败；容量/旧格式是复用限制；[模块§3/10/11](../knowledge/modules/A/A-13.md) |
| A-14 | 提醒与标签来源查询 | UNVERIFIED | PARTIAL | FAILED | UNKNOWN | NONE | — | 最近来源/消息已有，正式范围完整性未逐项确认；Tag历史集成错误；不将完整消息中心作为新增要求；[模块§3/10/11](../knowledge/modules/A/A-14.md) |
| A-15 | 数据来源与计算依据查询 | PARTIAL | PARTIAL | UNKNOWN | UNKNOWN | NONE | — | 同次依据局部已测；来源链/缺失解释及市场入口不足；ISSUE-017；[模块§3/10/11](../knowledge/modules/A/A-15.md) |

### P 域

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| P-01 | 组合基础管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-INT-001](tasks/integration/TASK-INT-001.md)（D1隔离适用任务DONE） | 28项Java与14次真实浏览器/Gateway/P/M/A/Python原快照SQL对账通过，基础页CRUD/复制/归档已核对主档事实；原G1任务仍PAUSED，完整M/A发布及live来源未验；阶段7策略/账户视图未建；[知识](../knowledge/modules/P/P-01.md) |
| P-02 | 组合配置管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-INT-001](tasks/integration/TASK-INT-001.md)（D1隔离适用任务DONE） | 草稿/配置/原快照显示已有，14次真实浏览器全链含漂移、零权重等权、全现金/恢复及截止净值；局部用例验证真实HTTP客户端的ApiResponse诊断及竞态。完整模块/live验收不外推；[知识](../knowledge/modules/P/P-02.md) |
| P-03 | 组合发布与调仓 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-INT-001](tasks/integration/TASK-INT-001.md)（D1隔离适用任务DONE） | 09:15/日历、配置历史/并发事务、17:59/18:00、归档截止及14次浏览器同链原快照已验；M/A是生产查询切片，完整采集发布未验。阶段7策略采用/反馈未建；[知识](../knowledge/modules/P/P-03.md) |
| P-04 | 组合净值与快照 | IMPLEMENTED | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-INT-001](tasks/integration/TASK-INT-001.md)（D1隔离适用任务DONE） | 28项Java、19项Python、14次真实浏览器/Gateway/P/M/A/Python→SQL→重载原读覆盖D1数值/修订/失败/截止，独立复审通过；完整模块/live来源不外推。ISSUE-019仅按取消拆股关闭；[知识](../knowledge/modules/P/P-04.md) |
| P-05 | 组合结构分析 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | 当前仓库静态核验未发现该模块业务实现；全部正式功能待建；[现状核验](tasks/common/TASK-KNW-001.md#evidence) |
| P-06 | 组合表现分析 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | 当前仓库静态核验未发现该模块业务实现；全部正式功能待建；[现状核验](tasks/common/TASK-KNW-001.md#evidence) |
| P-07 | 组合贡献分析 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | 当前仓库静态核验未发现该模块业务实现；全部正式功能待建；[现状核验](tasks/common/TASK-KNW-001.md#evidence) |

### S 域

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| S-01 | 投资策略管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-S-05-002](tasks/S/TASK-S-05-002.md#verification)（D4/G2增量）；D3出口仍见REV-003 | 原身份/草稿及D3版本消费保持；G2补启停世代、停用再启用的迟到拒绝及显式实例停止联验，原D3相关回归通过。后续完整运行环境及模块范围另计；[知识](../knowledge/modules/S/S-01.md) |
| S-02 | 策略模板管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification)；G3固定构建兼容沿REV-008 | 三来源固定模板及UPLOAD/DEVELOPMENT真实H闭环通过；清理后模板定义仍可原读，新引用拒绝，不自动替换固定构建。原24条/25旧制品保护沿原证据，完整模块及后续使用方另验；[知识](../knowledge/modules/S/S-02.md) |
| S-03 | 策略配置与版本管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification)；原G3兼容见REV-008 | UPLOAD直接及DEVELOPMENT综合固定child发布→H→清理闭环通过；固定引用、传递/可恢复保护、并发及草稿缺失child拒绝无半身份有证据。旧快照不升级，仅BUILTIN解释综合/指标词汇；整模块未完成；[知识](../knowledge/modules/S/S-03.md) |
| S-04 | 策略实现与接入管理 | IMPLEMENTED | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification)、[G4](tasks/S/TASK-S-04-004.md#handoff)；G1～G3沿原证据 | 正式七项功能已有实现；G4清理/引用/pin及G5三来源→Runner→H→真删→Gateway/Chrome原读在个人Linux/profile通过，ISSUE-028关闭。三维验证限本阶段明示范围；D6/G1已接B固定引用；G5严格排除不可重跑且有原成功分析的B身份后真实清理/原读和S/H守卫回归通过，见[TASK-B-06-001](tasks/B/TASK-B-06-001.md#verification)。P首用、生产/跨平台/多租户及完整来源未验；[知识](../knowledge/modules/S/S-04.md) |
| S-05 | 策略运行管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification)；D4/D5独立沿REV-004/008、INT-003 | G3历史实例由B显式驱动，通用S轮询排除历史；统一Runner/worker lease/pin/原固定构建不变。阶段/完整/综合、UPLOAD/DEVELOPMENT、四自定义阶段及实际H状态、迟到取消/中断通过，原独立S/runtime回归通过。SDK仍限原范围；D7/P及完整模块另验。[知识](../knowledge/modules/S/S-05.md) |
| S-06 | 投资决策管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification)；D4/D5独立沿REV-004/008、INT-003 | G3保留原S输出/决策并由B采用前检查必要历史输入；缺失时B失败且不采用，完整输入的合法NO_DECISION保持实际持仓。原H NO_DECISION/显式现金语义回归通过，B回执关联原run/decision/采用；D7及完整模块另验。[知识](../knowledge/modules/S/S-06.md) |
| S-07 | 策略运行分析 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification)；原清理/离线证据沿INT-003 | G3 B回执关联原S事件/run/决策及H采用/快照/收益，停来源/Runner后原ID和SQL事实保持；计算/B执行/采用状态分别解释。原S查询及H浏览器离线原读回归通过；差异/表现D7/D8及完整模块另验。[知识](../knowledge/modules/S/S-07.md) |

### B 域

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| B-01 | 回测任务管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE（G1 ISSUE-029已关闭） | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification)（G3 DONE）；G1独立出口沿REV-010 | G1固定配置/引用保持，G3新增持久开始/进度/取消/显式从头重试及逐事件必要输入校验；并发、失效租约/初始化、确认成交保留、Gateway/Chrome原读和配置21版本旧响应场景通过。仅任务范围完成，完整模块及G6验收仍未完成。[知识](../knowledge/modules/B/B-01.md) |
| B-02 | 历史策略执行 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification)（G3 DONE） | 历史交易日时钟、统一S Runner/真实H反馈、预热/披露完整性、固定综合/两自定义来源与四阶段、取消/中断/新尝试、持久原回执已实现；14项G3真实场景及55项共享场景分轮通过，页面真Scheduler闭环通过。数据仅所选隔离样本，完整模块独立/阶段验收、全来源和最大规模仍未完成。[知识](../knowledge/modules/B/B-02.md) |
| B-03 | 历史账户运行管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification)；G2沿[TASK-B-03-001](tasks/B/TASK-B-03-001.md#verification) | G2唯一历史账户/固定S实例/原INITIAL收益保持；G3接生产多日调度、本地初始化/预留的活attempt及租约守卫、部分初始化终结，真实权益/成交/快照/收益和新尝试隔离通过。G2五项及长区间必要回归通过；全来源/最大规模及G6完整验收仍未完成。[知识](../knowledge/modules/B/B-03.md) |
| B-04 | 回测绩效分析 | IMPLEMENTED | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-04-001](tasks/B/TASK-B-04-001.md#verification)（G4 DONE） | 绩效/口径/曲线/指标校验四项已有代码映射；原INITIAL及正式252年化/样本风险、适用基准、不可用原因和不可变原结果已实现。Java69项、Python50项、Node20场景/构建及真实Gateway/Chrome形成后停Python原ID重载通过；所选隔离样本，完整模块独立/阶段验收、live/最大规模仍未完成。[知识](../knowledge/modules/B/B-04.md) |
| B-05 | 回测交易与持仓分析 | IMPLEMENTED | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-04-001](tasks/B/TASK-B-04-001.md#verification)（G4 DONE） | 交易查询/统计/持仓/盈亏四项已有代码映射；原H委托/成交/资金/持仓有界原读，实际卖出样本、平均成本/费用及已实现/未实现核对通过真实B/S/H/Python/SQL和规则算例；无第二套资产账。验证限所选样本，完整模块及G6验收、极限规模另验。[知识](../knowledge/modules/B/B-05.md) |
| B-06 | 回测结果管理 | IMPLEMENTED | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-06-001](tasks/B/TASK-B-06-001.md#verification)（G5 DONE） | 五项正式功能已有代码映射：原task/attempt回看、独立自动/用户标签及筛选/事务维护、原成功分析矩阵和口径差异。25个不同Java用例（24＋浏览器修正复验1）、Node4文件/25注册场景及构建通过；真实自定义制品清理、停Python/行情后Gateway/Chrome按原身份重载详情/标签/矩阵一致。限所选隔离样本及自检，完整模块三维验证/独立D6出口仍后续。[知识](../knowledge/modules/B/B-06.md) |

### H 域

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| H-01 | 账户管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-03-001](tasks/B/TASK-B-03-001.md#verification)；D4独立证据沿REV-004 | 日常账户及D4历史绑定范围保持；G2兼容固定B原基准初始化、唯一尝试原读/原资金核对，真实原计划继承/冲突拒绝及终结隔离通过。日常策略/带仓更换、P派生D7及完整模块另验。[知识](../knowledge/modules/H/H-01.md) |
| H-02 | 资金管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-004](tasks/integration/TASK-REV-004.md#verification) | D2原资金/预留/份额/成交/权益现金保持；D4历史真实成交/回款及SQL整体回滚、日常回归经独立真实核验。完整B收益链D6及多用户安全后续，整模块未完成。[知识](../knowledge/modules/H/H-02.md) |
| H-03 | 模拟交易管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-04-001](tasks/B/TASK-B-04-001.md#verification)；G3沿TASK-B-02-001、D4独立沿REV-004 | 原预览/成交/到期窗口及历史守卫保持；G4兼容新增H所属终结账户有界原读适配，实际买卖/资金过账/成本统计首次消费及H日常39项回归通过，不执行当前估值或到期同步。日常策略D7及完整模块验收后续。[知识](../knowledge/modules/H/H-03.md) |
| H-04 | 公司行为管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification)；[TASK-REV-004](tasks/integration/TASK-REV-004.md#verification) | D2分红/送股/转增及原账保持，独立拆股按决定排除；D4历史权益先于数量方案且仅一次经独立SQL/HTTP核验。供应商事实为显式fixture，不提升全历史来源；D6/G3所选权益/调仓真实链通过，完整阶段及来源仍后续。[知识](../knowledge/modules/H/H-04.md) |
| H-09 | 账户投资执行管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification)；G2沿TASK-B-03-001，独立沿REV-004/INT-003 | 原S→H锁序/09:15权益先于成交/原反馈保持，拆出本地reserve供B活attempt短事务保护；部分初始化/取消/迟到准入及终结通过，原historicalH和忙H/g5回归通过。G3整链仅所选隔离来源；日常/P/换策略D7及完整模块仍未完成。[知识](../knowledge/modules/H/H-09.md) |
| H-05 | 持仓核算 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification)；[TASK-B-03-001](tasks/B/TASK-B-03-001.md#verification)；D4独立证据沿REV-004 | 原移动平均成本/数量核算不变；历史实际持有时长兼容分段日历，真实成交50股跨378自然日、270交易日连续及倒退拒绝通过。G3实际多日调度已验证；来源、D7日常策略及完整模块后续。[知识](../knowledge/modules/H/H-05.md) |
| H-06 | 资产与持仓快照管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification)；[TASK-B-03-001](tasks/B/TASK-B-03-001.md#verification)；D2独立证据沿REV-002 | G2新增受信历史形成/序列，原绑定/时钟/修订守卫、主明细事务及缺价拒绝、逻辑收盘和401自然日样本通过；日常快照兼容回归通过。G3所选整链通过；P适配D7及完整来源/模块仍未验收。[知识](../knowledge/modules/H/H-06.md) |
| H-07 | 账户收益分析 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-B-04-001](tasks/B/TASK-B-04-001.md#verification)；G2/G3沿TASK-B-03-001/TASK-B-02-001，D2独立沿REV-002 | 原INITIAL/份额/收益算法未改；G4真实B原绩效首次消费通过，含首日/公司行为及H日常39项、Python共享回归；原快照失效拒绝形成、依赖离线按保存结果回看。生产基准未知口径不可比较，G2长区间证据保持；D7引用及高级分析、完整模块验收仍后续。[知识](../knowledge/modules/H/H-07.md) |
| H-08 | 多账户资产汇总 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | 当前仓库静态核验未发现该模块业务实现；全部正式功能待建；[现状核验](tasks/common/TASK-KNW-001.md#evidence) |

P/S/B/H 共29模块的原始 NOT_STARTED 判定依据见TASK-KNW-001；后续仅按实际D1任务增量更新P-01/02及建议P-03任务，不声称重验全部模块。旧target/class和历史4161b64不作为当前实现证据；当前P域成果以本表任务、源码和对应运行结果为准，策略/账户视图仍未建设。

## 3. 已有公共能力（24项）

能力编号及职责沿用 [能力目录](../knowledge/capabilities/INDEX.md)。实现状态按该条目声明的完整职责判断；“已有片段可用”与“目标投资扩展缺失”分别说明。验证列为对应范围的历史证据摘要，不表示新投资调用方已验证。最近实际消费任务见表，问题状态仅由 ISSUES 维护。

| 能力编号 | 能力名称 | 实现状态 | 验证状态 | 最近任务 | 问题编号 | 证据入口及边界 |
| --- | --- | --- | --- | --- | --- | --- |
| CAP-01 | HTTP、错误与分页 | UNVERIFIED | PARTIAL | — | ISSUE-012 | [能力条目](../knowledge/capabilities/engineering-and-frontend.md#cap-01)；基础协议已用，非全端契约验收 |
| CAP-02 | 持久化接入与业务编号 | UNVERIFIED | UNKNOWN | — | ISSUE-012 | [能力条目](../knowledge/capabilities/engineering-and-frontend.md#cap-02)；装配/编号存在，非账务幂等 |
| CAP-03 | 标的查询与范围 | IMPLEMENTED | PARTIAL | — | ISSUE-001 | [能力条目](../knowledge/capabilities/identity-and-dataset.md#cap-03)；当前身份范围已实现；历史成员/环境能力另扩 |
| CAP-04 | 元数据绑定与标准行读取 | IMPLEMENTED | PARTIAL | [TASK-S-03-002](tasks/S/TASK-S-03-002.md#verification) | ISSUE-001 | [能力条目](../knowledge/capabilities/identity-and-dataset.md#cap-04)；受控绑定兼容增加definitionIdentity，真实M→A→S冻结/来源变更复查通过；不是内容版本或全历史覆盖 |
| CAP-05 | 发布、标准化与查询 | UNVERIFIED | PARTIAL | [TASK-P-03-001](tasks/P/TASK-P-03-001.md) | ISSUE-001 | [能力条目](../knowledge/capabilities/identity-and-dataset.md#cap-05)；G2/G3已验真实Feign→A生产查询切片/SQL股票、指数及跨页日历；完整采集发布及真实来源覆盖未验 |
| CAP-06 | 来源、类型、单位与计算能力 | IMPLEMENTED | PARTIAL | [TASK-S-03-002](tasks/S/TASK-S-03-002.md#verification) | ISSUE-006 | [能力条目](../knowledge/capabilities/metrics-and-temporal.md#cap-06)；A新增只读策略指标解析，S真实冻结定义/单位/时间/来源并复查；既有求值算法不变，不提供历史内容 |
| CAP-07 | 可信计划和求值 | IMPLEMENTED | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification) | [TASK-S-05-001](tasks/S/TASK-S-05-001.md#verification) | ISSUE-001/006 | [能力条目](../knowledge/capabilities/metrics-and-temporal.md#cap-07)；S按原发布编译可信全目标计划，实际Java→Python→SQL/Evaluator首用及34项共享回归通过；不是全历史内容快照或A全模块验收；G3以原指标evidence检查必要历史输入，缺失明确失败，完整输入false信号与范围外缺行已区分。 |
| CAP-08 | 时间轴与交易日历 | IMPLEMENTED | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification) | [TASK-REV-004](tasks/integration/TASK-REV-004.md#verification) | ISSUE-002 | [能力条目](../knowledge/capabilities/metrics-and-temporal.md#cap-08)；A日历/P严格下一09:15规则由H历史实际复用，精确窗口/休市/权益先行/成交经独立核验；G3完整历史编排所选时点/日历样本通过；全历史覆盖未验 |
| CAP-09 | 分析业务编排 | IMPLEMENTED | FAILED | — | ISSUE-006 | [能力条目](../knowledge/capabilities/metrics-and-temporal.md#cap-09)；当前交互分析已建，Node旧契约失败，策略完整输出另扩 |
| CAP-10 | 模板/handler注册 | PARTIAL | UNKNOWN | — | ISSUE-007 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-10)；当前registry可用，同版本可变，不是策略插件 |
| CAP-11 | 转换与清洗 | PARTIAL | PARTIAL | — | ISSUE-008 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-11)；三类基础清洗有探针，管理规则闭环缺失 |
| CAP-12 | 物理写入及建表 | PARTIAL | UNKNOWN | — | ISSUE-007 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-12)；APPEND/UPSERT局部，OVERWRITE/整体事务不足 |
| CAP-13 | 运行及回调 | PARTIAL | UNKNOWN | — | ISSUE-007 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-13)；后台受理/一次回调，可靠性和终态闸门不足 |
| CAP-14 | 调度及动态参数 | PARTIAL | UNKNOWN | — | ISSUE-007 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-14)；cron/当前主数据，不是历史时钟与事件冻结 |
| CAP-15 | 监控聚合 | PARTIAL | UNKNOWN | — | ISSUE-009 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-15)；筛选/诊断完整性不足 |
| CAP-16 | 定义版本 | PARTIAL | PARTIAL | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification) | ISSUE-003 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-16)；固定实现/模板/策略及传递闭包已有证据，G4/G5清理/可恢复引用保护和墓碑原读通过；不改变M版本语义，不是统一版本服务，B/P首次引用接入仍须验证 |
| CAP-17 | 执行上下文 | IMPLEMENTED | PARTIAL | — | ISSUE-001 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-17)；同次上下文已建，不冻结所有输入内容 |
| CAP-18 | 临时缓存 | IMPLEMENTED | PARTIAL | — | ISSUE-011 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-18)；隔离Redis TTL等局部验证，不含全链授权 |
| CAP-19 | 持久快照 | IMPLEMENTED | PARTIAL | — | ISSUE-017 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-19)；V2原分析结果已建，MySQL局部已验；非账户快照 |
| CAP-20 | 评估提交及来源 | IMPLEMENTED | FAILED | — | ISSUE-006 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-20)；提醒/标签局部已建，历史MySQL错误，非全局锁 |
| CAP-21 | 标的组件 | IMPLEMENTED | PARTIAL | [TASK-S-03-001](tasks/S/TASK-S-03-001.md#verification) | ISSUE-006 | [能力条目](../knowledge/capabilities/engineering-and-frontend.md#cap-21)；P-02已有浏览器回归沿用；S递归表单直接复用TargetSearchBox，真实A/M搜索选项全链未验，不提升原能力验证结论 |
| CAP-22 | 指标编辑器 | IMPLEMENTED | PARTIAL | [TASK-S-03-001](tasks/S/TASK-S-03-001.md#verification) | ISSUE-006 | [能力条目](../knowledge/capabilities/engineering-and-frontend.md#cap-22)；S直接复用MetricSelector，S条件使用固定定义递归表单；未验真实A/M选项全链，非通用模板/发布平台 |
| CAP-23 | 执行与证据 | IMPLEMENTED | FAILED | — | ISSUE-006 | [能力条目](../knowledge/capabilities/engineering-and-frontend.md#cap-23)；同次展示已有，导入旧用例失败 |
| CAP-24 | 图表与行情表现 | IMPLEMENTED | UNKNOWN | — | ISSUE-005 | [能力条目](../knowledge/capabilities/engineering-and-frontend.md#cap-24)；展示算法存在，正式投资绩效另建 |

新增目标能力尚无正式编号，用名称纳管，不把 GAP/ISSUE 编号当 CAP 编号。实际首次立项时检索目录，只有确认新增并同步知识后才分配新 CAP 编号。

| 目标能力名称 | 实现状态 | 验证状态 | 最近任务 | 问题编号 | 证据 / 首次使用规划 |
| --- | --- | --- | --- | --- | --- |
| 投资环境资产能力 | NOT_STARTED | NOT_RUN | — | ISSUE-002 | 概要§4.4；阶段1 P-01/02，兼容扩展CAP-03 |
| 交易日生效窗口、参考价及权益数据适配 | PARTIAL | PARTIAL | [TASK-H-03-003](tasks/H/TASK-H-03-003.md) | ISSUE-002 | P/H复用日历和中性日线绑定；H生产适配已用真实单股指定日期核验，已证现金分红参考价、有效报价及缺价拒绝；D4历史H首用见TASK-H-09-001，D6/G2分段日历及选定长区间通过TASK-B-03-001验证，不推导全市场、完整M/A发布或最大区间完成 |
| 十进制权重、理论估值及公司行为计算 | PARTIAL | PARTIAL | [TASK-P-04-001](tasks/P/TASK-P-04-001.md) | ISSUE-005 | P-02精确规则、P-04 Decimal理论净值/分红送转/漂移/等权及修订已实现并通过任务内独立/真实服务切片验证；非H通用账户内核，未来H首次消费再核边界 |
| 模拟成交及统一账户核算 | PARTIAL | PARTIAL | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification) | ISSUE-005 | D2资金/成交/权益/持仓/原日终/收益保持；D4历史策略沿原核算首用并通过G5独立真实协作，D6/G3完整编排所选真实链通过，全历史来源及完整公共能力仍待后续 |
| 账户净值、现金流调整及收益计算 | PARTIAL | PARTIAL | [TASK-B-04-001](tasks/B/TASK-B-04-001.md#verification) | ISSUE-005 | D2原份额/现金流/日终/异常断段及18位尾数证据保持；D6/G2原INITIAL/首日/长区间、G3实际多日编排已首用，G4复用原H计算形成正式B绩效并通过真实SQL/Chrome离线回看及共享回归。跨消费者/完整公共能力和G6阶段独立验收仍后续 |
| 不可变版本及代码制品引用 | PARTIAL | PARTIAL | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification) | ISSUE-003 | 固定实现字节/模板/策略/传递闭包及G4/G5互斥、共享摘要、pin、墓碑原读通过；B/G1持久引用已接同一gate及清理协议、自检证据见[TASK-B-01-001](tasks/B/TASK-B-01-001.md#verification)，独立配置/清理证据沿REV-009、页面R1由[REV-010](tasks/integration/TASK-REV-010.md#verdict)解除，G1限定出口通过；P首次引用及完整公共制品平台仍未完成 |
| 历史时点成员与内容可见性扩展 | PARTIAL | PARTIAL | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification) | ISSUE-001 | G1按存续/固定覆盖/时钟、ann_date当天零点及预热/未来记录拒绝完成首用；动态历史成员/全区间修订证据与压缩复权适配未开放；G3必要预热补齐/未来披露拒绝及实际H时点链已通过，来源声明不能代替内容完整性。 |
| 统一策略Runner、事件证据和实例隔离 | PARTIAL | PARTIAL | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification) | ISSUE-003 | G5真实自定义→H→清理→离线原读及忙H无半claim通过；G3容量/固定构建证据保持。D5明示范围PASSED；D6/G1静态配置首用见[TASK-B-01-001](tasks/B/TASK-B-01-001.md#verification)，G3历史B执行及真实自定义首用通过；D7/P/日常及完整公共能力仍待验证；REV-007历史FAILED保留 |
| 受限代码隔离运行 | PARTIAL | PARTIAL | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification)；G1/G3沿REV-006/008 | ISSUE-004 | 本轮独立86项OS/容量/协议/兼容及2项断连/自然120秒回收通过，G4/G5清理/真实链审查通过；D5个人Linux/profile出口PASSED，默认关闭。生产/跨平台/多租户未验，不登记通用CAP，原失败保留 |
| 可选基准区间收益与比较 | PARTIAL | PARTIAL | [TASK-H-07-001](tasks/H/TASK-H-07-001.md#verification) | ISSUE-005 | G4固定BD-09受控读取及共同日期/同起点/超额、未配置/缺行/未知口径等降级已实现；确认口径隔离样本通过，生产口径字段缺失保持BASIS_UNKNOWN，D6/G2仅补B原基准身份继承及不可用降级，未宣称真实生产基准正式比较或P复用通过 |
| 正式投资风险指标与归因扩展 | PARTIAL | PARTIAL | [TASK-B-04-001](tasks/B/TASK-B-04-001.md#verification) | ISSUE-005 | D6/G4 B-04首次复用H纯计算新增正式252年化/样本波动/回撤及显式配置Sharpe，原规则/样本/不可用原因固化，独立算例及真实B/H/Python/SQL/页面通过；P/H/S后续消费适配、D8归因及高级指标尚未建设，完整能力未验收 |

上述目标是共享计算/契约建设范围，不改变 S 版本、P 理论事实、H 账务和 B 结果归属；不预建独立服务。

## 4. 基础体系状态

| 成果 | 当前状态及证据 |
| --- | --- |
| 工程/知识/公共能力/Standards/Context | 入口及历史证据见 [PROJECT](../context/PROJECT.md#start)；高频失时导航已由[TASK-KNW-005](tasks/common/TASK-KNW-005.md)增量修正；业务验证范围以上表为准 |
| research工程准备 | D1 G1～G4已落地P主档/草稿/配置/理论估值，D2/G1新增H资金API/事务、V5迁移及页面；任务内运行证据见各任务；TASK-INT-001已通过真实UI→Gateway→隔离P/M/A/Python→原快照SQL回看及独立复审；live及完整采集发布未验 |
| Development | 本次交付及实际验证见 [TASK-KNW-001](tasks/common/TASK-KNW-001.md) |
| AGENTS / 项目Skills | [TASK-KNW-005](tasks/common/TASK-KNW-005.md)完成全仓结构审计、G2只读流程模拟及文档优化复核；真实业务执行效果未验证，ISSUE-015保留剩余边界 |
| D0出口 / D1任务规划 | D0完整出口仍待相关导航/详细契约处理；D1的TASK-INT-001及其隔离适用真实集成场景已完成并通过独立复审。来源live/完整M发布边界见TASK-REV-001建议文件；均不外推整模块/阶段或后续功能 |
| D2规划及G1～G5 | [TASK-KNW-003](plans/TASK-KNW-003.md)继续有效；G1～G4各授权任务范围已交付。G5集成及停用守卫修复由[TASK-REV-002](tasks/integration/TASK-REV-002.md)独立复审PASSED，[TASK-INT-002](tasks/integration/TASK-INT-002.md)为DONE；D2阶段明示范围已交付、必要独立/真实集成/业务验收出口PASSED。H各模块完整范围仍PARTIAL，不含后续策略、真实历史使用方、P派生及高级分析 |
| D3规划及G1～G5 | [TASK-KNW-004](plans/TASK-KNW-004.md)计划继续有效；G1～G4各任务范围已交付；[TASK-REV-003](tasks/integration/TASK-REV-003.md)独立复核D3正式适用覆盖、真实隔离Java/Python/MySQL与Gateway/Chrome闭环并通过，发现的阶段validator错配已在双端修复/回归。D3明示范围出口通过；S-04完整范围、S-02 D5来源、D4/D5不随之完成。|
| D4规划及G1～G5 | [TASK-KNW-006](plans/TASK-KNW-006.md#groups)有效；G1～G4各授权任务范围已交付，G4真实H历史采用/成交/反馈见[TASK-H-09-001](tasks/H/TASK-H-09-001.md#verification)；G5 [TASK-REV-004](tasks/integration/TASK-REV-004.md#verification)已DONE，185项Java/73项Python及真实Gateway/Chrome H原读通过，D4明示适用出口PASSED。S/H整模块、live/全历史来源、D5～D7/IAM仍不随之完成。 |
| D5规划及G1～G5 | [TASK-KNW-007](plans/TASK-KNW-007.md#groups)范围保持；G1/G2及REV-008的G3适用独立结论保留，REV-007历史FAILED保留。G4 [TASK-S-04-004](tasks/S/TASK-S-04-004.md#handoff)及G5 [TASK-INT-003](tasks/integration/TASK-INT-003.md#handoff) DONE，ISSUE-028 CLOSED；三来源固定发布→受限Runner→H反馈/下一实际状态→真实清理→离线原读通过，独立审查及86+2项OS/生命周期复验通过。D5所分配功能、个人Linux/profile真实集成/安全/业务出口PASSED；S-04实现IMPLEMENTED但三维验证PARTIAL，其余S/H完整模块、生产/跨平台/多租户、live/全历史及D6～D8另验。默认关闭、未生产启用；D6计划及配置首用另见下行。 |

| D6规划及G1～G5 | [TASK-KNW-008](plans/TASK-KNW-008.md#groups)有效；G1配置限定独立出口沿REV-010，G2/G3/G4原任务DONE及各自证据保持。G5 [TASK-B-06-001](tasks/B/TASK-B-06-001.md#verification) DONE，原结果/独立标签/原成功矩阵及清理离线原读已交付；25个不同Java用例（分轮）、Node4文件/25注册场景、构建及真实Chrome验证通过。B-04/05/06实现IMPLEMENTED，三维验证仍PARTIAL；其他B模块保留既有PARTIAL。下一建议[TASK-REV-011](tasks/integration/TASK-REV-011.md#handoff)仅PLANNED、未启动，G6独立审查/完整业务出口仍必要，D6整体未验收/未生产启用。收尾GitNexus容量失败标记不完整，见ISSUE-018，不能视为有效完整图。 |

不另维护阶段百分比。阶段是否完成按 ROADMAP 门槛及本表证据推导；当前唯一任务及下一步只读 CURRENT。发现验证失效时保留历史任务证据，将对应当前维度调整为 NOT_RUN（明确待复验）或已知 FAILED；不得删除既有失败以获取通过状态。
