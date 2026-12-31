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

| [投资页面优化](tasks/optimization/TASK-OPT-001.md#verification) | 2026-12-29，master@6010739加未提交工作区；本任务DONE。P/S/B/H统一数字展示、P页面弹窗/抽屉/分析布局及中文术语；草稿同内容保存无写入，手工提交存在待生效项拒绝，生效/撤销后允许相同内容再提交，策略同窗替换保持。自检Node44项、Chrome桩4项、Java定向15项及构建通过；真实网关表现/结构2方法通过，估值初轮归档加载超时后单独复验通过（14次浏览器/SQL核对）。无独立审查或整域验收，模块状态不升级；详见任务失败记录与验证边界 |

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
| P-01 | 组合基础管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-012](tasks/integration/TASK-REV-012.md#verification)（D7/G6 DONE）；实现沿G1/G4 | 独立固定策略身份及每个本人DAILY账户稳定ACCOUNT只读派生，筛选/分页/归属及全部写拒绝已独立复验；完整应用离线原身份重载通过。D7明示出口PASSED，旧TASK-P-01-001仍PAUSED，完整模块另计；[知识](../knowledge/modules/P/P-01.md) |
| P-02 | 组合配置管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-012](tasks/integration/TASK-REV-012.md#verification)（D7/G6 DONE）；实现沿G2/G4 | 原自定义草稿与策略只读配置保持；ACCOUNT仅展示H实际数量/成本及同修订原日终权重，无依据不造目标/偏离。写拒绝、来源切换/分页及D1股票/指数真实页面回归通过；完整模块另计；[知识](../knowledge/modules/P/P-02.md) |
| P-03 | 组合发布与调仓 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-012](tasks/integration/TASK-REV-012.md#verification)（D7/G6 DONE）；实现沿G2 | 无H/B持续理论闭环、严格下一09:15/休市迟到、采用幂等/同窗替换、暂停恢复/归档及异常/全现金已独立复验。R1修复原权重舍入超1导致Runner拒绝，原价值DOWN18投影且原快照不变，五成员收盘/开盘回归通过；D7明示出口PASSED，完整模块另计；[知识](../knowledge/modules/P/P-03.md) |
| P-04 | 组合净值与快照 | IMPLEMENTED | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-012](tasks/integration/TASK-REV-012.md#verification)（D7/G6 DONE）；原D1/G2/G4实现保持 | 理论CUSTOM/STRATEGY原估值链及ACCOUNT只引H原NAV保持；Runner比例从原成分价值DOWN18投影，原HALF_EVEN权重不改。真实五成员/来源缺失/修订、D1股票指数Chrome及ACCOUNT离线原读通过；全来源/live与完整模块验证不外推；[知识](../knowledge/modules/P/P-04.md) |
| P-05 | 组合结构分析 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-013](tasks/integration/TASK-REV-013.md#verification)（D8/G5 DONE）；实现沿G1/G3 | 原分布/集中/共同日相关性及ACCOUNT实际结构已独立复验；R2修复不一致H原点仍给结构/行情分母，合法零资产保持。真实HTTP/Gateway/Chrome、原事实不变通过；D8明示出口PASSED，历史行业/板块全覆盖及完整模块另验；[知识](../knowledge/modules/P/P-05.md) |
| P-06 | 组合表现分析 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-013](tasks/integration/TASK-REV-013.md#verification)（D8/G5 DONE）；实现沿G2/G3 | 原加权/等权、H实际/成分行情、基准/历史及不可变报告已独立复验；R1修复高NAV舍入误拒绝，真实HTTP原等权5333.333333333333333333通过。幂等/并发/失败、STALE和离线原ID通过；D8明示出口PASSED，真实来源/基准口径全覆盖另验；[知识](../knowledge/modules/P/P-06.md) |
| P-07 | 组合贡献分析 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-013](tasks/integration/TASK-REV-013.md#verification)（D8/G5 DONE）；实现沿G2/G3 | 理论价值链接及实际成交/权益净现金与投资盈亏核对已独立复验，外部流/退出/费用/分红送转不重计；R3补ACCOUNT类别/UNKNOWN行业汇总，旧原件不补算。真实含费清仓及完整原账不变通过；D8明示出口PASSED，历史分类/来源全覆盖另验；[知识](../knowledge/modules/P/P-07.md) |

### S 域

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| S-01 | 投资策略管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-S-05-002](tasks/S/TASK-S-05-002.md#verification)（D4/G2增量）；D3出口仍见REV-003 | 原身份/草稿及D3版本消费保持；G2补启停世代、停用再启用的迟到拒绝及显式实例停止联验，原D3相关回归通过。OPT-003补轻量创建/复制默认停用、模式锁定及五项检索，规则/隔离HTTP/网关Chrome定向通过，见[优化证据](tasks/optimization/TASK-OPT-003.md#verification)。后续完整运行环境及模块范围另计；[知识](../knowledge/modules/S/S-01.md) |
| S-02 | 策略模板管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification)；G3固定构建兼容沿REV-008 | 三来源固定模板及UPLOAD/DEVELOPMENT真实H闭环通过；清理后模板定义仍可原读，新引用拒绝，不自动替换固定构建。原24条/25旧制品保护沿原证据，完整模块及后续使用方另验；[知识](../knowledge/modules/S/S-02.md) |
| S-03 | 策略配置与版本管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification)；原G3兼容见REV-008 | UPLOAD直接及DEVELOPMENT综合固定child发布→H→清理闭环通过；固定引用、传递/可恢复保护、并发及草稿缺失child拒绝无半身份有证据。D7/G1补gate内ACTIVE/保留复核及P原版本消费，见[TASK-P-01-002](tasks/P/TASK-P-01-002.md#verification)；OPT-003补null待选草稿、四阶段Tab、递归参数默认展示及Drawer；内置/自定义发布、恢复及两条网关Chrome定向通过，见[优化证据](tasks/optimization/TASK-OPT-003.md#verification)。旧快照不升级，整模块未完成；[知识](../knowledge/modules/S/S-03.md) |
| S-04 | 策略实现与接入管理 | IMPLEMENTED | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | 正式七项功能实现及D5个人Linux/profile出口证据保持；D7/G3补有效/暂停/未准入日常绑定与待执行方案的固定/传递保护，精确结束scope才释放，实际真清理及离线原读通过。P/H历史/B/pin/租约回归保持；生产/跨平台/多租户及全来源另验。[知识](../knowledge/modules/S/S-04.md) |
| S-05 | 策略运行管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-012](tasks/integration/TASK-REV-012.md#verification)（D7/G6 DONE）；实现沿G2/G3 | P/DAILY_ACCOUNT生产适配复用统一Runner/事件/lease及lifecycle；下一真实漂移/持仓、两模式三来源、忙行/迟到/SQL回滚及选定历史H/B回归通过。SDK/固定构建/profile未改，D5/D6结论保持；D7明示出口PASSED，完整模块另计。[知识](../knowledge/modules/S/S-05.md) |
| S-06 | 投资决策管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-012](tasks/integration/TASK-REV-012.md#verification)（D7/G6 DONE）；实现沿G5 | 五项Scope及精确attempt原件/表现、计算/采用/生效/成交分列和UNKNOWN/STALE边界已独立复验；R2修复H→S原实例导航，生产路由单测与完整应用点击/重载通过。清理/离线GET前后26表原事实不变；D7明示出口PASSED，完整模块/D8另计。[知识](../knowledge/modules/S/S-06.md) |
| S-07 | 策略运行分析 | IMPLEMENTED | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-013](tasks/integration/TASK-REV-013.md#verification)（D8/G5 DONE）；实现沿G4及既有运行查询 | 六项正式功能映射、P/H/B原区间分析/贡献和精确attempt已独立复验；R4修复翻页失败清空及生产query重挂，完整应用Chrome保留成功范围/日期草稿。停用/换绑定/实际代码清理后离线原读、27表完整行不变通过；D8明示出口PASSED，完整来源及整模块验证仍PARTIAL。[知识](../knowledge/modules/S/S-07.md) |

### B 域

以下PASSED指D6正式功能在个人Linux受限profile及G6明示来源/配置范围内的验证；真实行情回放、人工日历/覆盖控制和未测生产/全来源/极限规模分列于[任务§6.2](tasks/integration/TASK-REV-011.md#verification)。S/H整模块不随B阶段出口提升。

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| B-01 | 回测任务管理 | IMPLEMENTED | PASSED | PASSED | PASSED | NONE（明示范围） | [TASK-REV-011](tasks/integration/TASK-REV-011.md#verification)（D6/G6 DONE） | 固定配置/版本/环境、任务控制及校验五项正式功能映射完整；原计划/闭包与清理gate、并发/回滚、费用部署兼容和原读通过；完整应用旧尝试URL及草稿回归通过。[知识](../knowledge/modules/B/B-01.md) 来源/profile及未测边界见G6 §6.2。 |
| B-02 | 历史策略执行 | IMPLEMENTED | PASSED | PASSED | PASSED | NONE（明示范围） | [TASK-REV-011](tasks/integration/TASK-REV-011.md#verification)（D6/G6 DONE） | 历史推进/执行/预热/综合/时点五项正式功能映射完整；统一S Runner、真实H反馈、取消/中断/新尝试及迟到守卫通过；观测单股行情正常/缺行回放通过，人工披露/长区间等证据分列。[知识](../knowledge/modules/B/B-02.md) 来源/profile及未测边界见G6 §6.2。 |
| B-03 | 历史账户运行管理 | IMPLEMENTED | PASSED | PASSED | PASSED | NONE（明示范围） | [TASK-REV-011](tasks/integration/TASK-REV-011.md#verification)（D6/G6 DONE） | 初始化/投资执行/日级处理/隔离/反馈五项正式功能映射完整；唯一H账户/固定S实例、INITIAL首日收益、权益及新尝试隔离通过；费用不兼容在H/S写入前拒绝，H日常39项兼容回归通过。[知识](../knowledge/modules/B/B-03.md) 来源/profile及未测边界见G6 §6.2。 |
| B-04 | 回测绩效分析 | IMPLEMENTED | PASSED | PASSED | PASSED | NONE（明示范围） | [TASK-REV-011](tasks/integration/TASK-REV-011.md#verification)（D6/G6 DONE） | 指标/口径/曲线/校验四项正式功能已独立核查；INITIAL至首日、252年化/样本风险、可信基准共同区间及不可用原因通过精确算例和真实SQL/Chrome原读核验；生产未知基准保持不可用。[知识](../knowledge/modules/B/B-04.md) 来源/profile及未测边界见G6 §6.2。 |
| B-05 | 回测交易与持仓分析 | IMPLEMENTED | PASSED | PASSED | PASSED | NONE（明示范围） | [TASK-REV-011](tasks/integration/TASK-REV-011.md#verification)（D6/G6 DONE） | 交易查询/统计/持仓/盈亏四项正式功能已独立核查；原H有界事实、实际卖出/未平仓、成本/费用/资金/盈亏核对及离线原读通过；无B资产副账。[知识](../knowledge/modules/B/B-05.md) 来源/profile及未测边界见G6 §6.2。 |
| B-06 | 回测结果管理 | IMPLEMENTED | PASSED | PASSED | PASSED | NONE（明示范围） | [TASK-REV-011](tasks/integration/TASK-REV-011.md#verification)（D6/G6 DONE） | 回看/标签管理/比较/标签维护/对比说明五项正式功能已独立核查；事务/幂等/并发及严格身份通过；实际清理自定义原制品、停Python/市场后完整应用Gateway/Chrome按原ID读取详情/标签/曲线/矩阵不变，比较不丢草稿。[知识](../knowledge/modules/B/B-06.md) 来源/profile及未测边界见G6 §6.2。 G5新增S原件消费/清理离线回归见[TASK-S-06-002](tasks/S/TASK-S-06-002.md#verification)，不提升原整模块验证边界。 |

### H 域

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| H-01 | 账户管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-012](tasks/integration/TASK-REV-012.md#verification)（D7/G6 DONE）；实现沿G3/G4 | 唯一日常策略绑定、管理方式及带仓更换、失败/并发守卫已独立复验；ACCOUNT稳定派生不建P主档，不放宽个人/DAILY隔离。D2自定义生命周期/停用守卫与完整应用原身份回看通过；D7明示出口PASSED，IAM/完整模块另计；[知识](../knowledge/modules/H/H-01.md) P0/P1账户工作台、模式入口与布局自检见[OPT-002](tasks/optimization/TASK-OPT-002.md#verification)（HTTP桩，不提升真实集成/验收等级）。 |
| H-02 | 资金管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | 日常STRATEGY复用原资金/预留/份额账，出入金、取消释放占用及SQL回滚通过；外部现金流不伪增收益，原自定义四路重复委托回归已修复并复验。D2/D6证据保持，多用户安全与完整能力另验。[知识](../knowledge/modules/H/H-02.md) |
| H-03 | 模拟交易管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | 日常策略采用受信方案入口，手工preview/submit/cancel服务端拒绝；复用先卖后买/实际委托成交和预留。H09并发确认/SQL整次回滚、原自定义并发同event及陈旧版本复验通过；原读无同步。D6结论保持，完整模块另验。[知识](../knowledge/modules/H/H-03.md) |
| H-04 | 公司行为管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | 日常STRATEGY沿原公司行为同步，权益先于数量方案，AUTO实测50→55股、现金500→550且只一次入账；D2/D6结论保持，独立拆股按决定排除。该权益为fixture，全来源及完整模块另验。[知识](../knowledge/modules/H/H-04.md) |
| H-09 | 账户投资执行管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-012](tasks/integration/TASK-REV-012.md#verification)（D7/G6 DONE）；实现沿G3/G5 | 日常真实状态→Runner→H采用→权益后方案→MANUAL/AUTO实际成交/原反馈/下一状态、带仓更换及18项h09已独立复验。R2修复正式S原运行导航，完整应用Gateway/Chrome实际点击与离线重载通过。D4/D6历史结论保持，D7明示出口PASSED，完整模块另计。[知识](../knowledge/modules/H/H-09.md) 策略工作区及CUSTOM设置/历史入口自检见[OPT-002](tasks/optimization/TASK-OPT-002.md#verification)（HTTP桩，不提升真实集成/验收等级）。 |
| H-05 | 持仓核算 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | 日常策略复用原移动平均成本/实际数量及取得日持有期投影，下一事件读取实际成交后资产；权益与更换保留原资产历史，真实链及原H回归通过。D6长区间独立证据保持；来源/完整模块另验。[知识](../knowledge/modules/H/H-05.md) |
| H-06 | 资产与持仓快照管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-P-01-003](tasks/P/TASK-P-01-003.md#verification)（D7/G4 DONE）；原日终沿TASK-H-09-002 | P只读复用原H日终ID/日期/金额；当前权重须同accountVersion且VALID，失效/缺失明确未知。page/get非锁定归属读、写路径仍原锁序；真实并发提交前后完整修订、权益/成本对账和断源原件回看通过。D6独立结论保持，全来源/完整模块另验；[知识](../knowledge/modules/H/H-06.md) 快照抽屉/更正确认及原收益关联刷新自检见[OPT-002](tasks/optimization/TASK-OPT-002.md#verification)（HTTP桩，不提升真实集成/验收等级）。 |
| H-07 | 账户收益分析 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-P-01-003](tasks/P/TASK-P-01-003.md#verification)（D7/G4 DONE）；原收益沿TASK-H-09-002 | P仅读已有H原收益匹配点，保留returnId/日期/有效性，不在GET重新按资产/份额计算。原读改非锁定个人/DAILY校验，原写锁及算法保持；纯现金入金后NAV=1/收益0、失效/断源及H回归通过。D6原证据保持，生产基准未知、D8和完整模块另验；[知识](../knowledge/modules/H/H-07.md) 原收益结果优先/分组/历史抽屉自检见[OPT-002](tasks/optimization/TASK-OPT-002.md#verification)（HTTP桩，不提升真实集成/验收等级）。 |
| H-08 | 多账户资产汇总 | IMPLEMENTED | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-REV-013](tasks/integration/TASK-REV-013.md#verification)（D8/G5 DONE）；实现沿G3 | 五项正式功能及CUSTOM/STRATEGY真实双账户去重、原同日资产/分布/收益比较和币种/水位/缺失诊断已独立复验；B历史/独立P/ACCOUNT重复入口不入总额。H原账→P分析/Gateway/Chrome及无写通过；D8明示出口PASSED，完整来源及整模块验收仍PARTIAL；[知识](../knowledge/modules/H/H-08.md) |

P/S/B/H 共29模块的原始NOT_STARTED判定依据见TASK-KNW-001；后续仅按各实际任务范围更新，旧target/class和历史提交不作当前实现证明。独立策略P运行已由D7/G2接入，账户派生G4及D7/G6已交付，完整模块仍按对应行和有效计划判断。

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
| CAP-08 | 时间轴与交易日历 | IMPLEMENTED | PARTIAL | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | ISSUE-002 | [能力条目](../knowledge/capabilities/metrics-and-temporal.md#cap-08)；D7日常H复用已发布日历/严格下一09:15，跨窗口/迟到/休市/缺日历拒绝通过；D4历史独立证据保持。观测行情与fixture日历分列，全历史覆盖未验 |
| CAP-09 | 分析业务编排 | IMPLEMENTED | FAILED | — | ISSUE-006 | [能力条目](../knowledge/capabilities/metrics-and-temporal.md#cap-09)；当前交互分析已建，Node旧契约失败，策略完整输出另扩 |
| CAP-10 | 模板/handler注册 | PARTIAL | UNKNOWN | — | ISSUE-007 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-10)；当前registry可用，同版本可变，不是策略插件 |
| CAP-11 | 转换与清洗 | PARTIAL | PARTIAL | — | ISSUE-008 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-11)；三类基础清洗有探针，管理规则闭环缺失 |
| CAP-12 | 物理写入及建表 | PARTIAL | UNKNOWN | — | ISSUE-007 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-12)；APPEND/UPSERT局部，OVERWRITE/整体事务不足 |
| CAP-13 | 运行及回调 | PARTIAL | UNKNOWN | — | ISSUE-007 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-13)；后台受理/一次回调，可靠性和终态闸门不足 |
| CAP-14 | 调度及动态参数 | PARTIAL | UNKNOWN | — | ISSUE-007 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-14)；cron/当前主数据，不是历史时钟与事件冻结 |
| CAP-15 | 监控聚合 | PARTIAL | UNKNOWN | — | ISSUE-009 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-15)；筛选/诊断完整性不足 |
| CAP-16 | 定义版本 | PARTIAL | PARTIAL | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | ISSUE-003 | [能力条目](../knowledge/capabilities/execution-and-lifecycle.md#cap-16)；日常H新增受同gate保护的持久绑定首引用/更换和可恢复实例、待执行方案保护，实际清理与原读通过；D5/D6及P固定引用证据保持。未改变M版本语义或建设统一版本服务 |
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
| 投资环境资产能力 | PARTIAL | PARTIAL | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | ISSUE-002 | 生产日常H的受信金额/实际数量/成本/持有期与不可变原状态已首用，P理论/历史B边界保持；缺行情/日历/权益拒绝及双账户隔离通过。STOCK/INDEX能力边界及全来源/完整环境仍按原契约判断 |
| 交易日生效窗口、参考价及权益数据适配 | PARTIAL | PARTIAL | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | ISSUE-002 | 日常H复用严格下一09:15、已发布日历及可见参考价；跨窗口重试保存新原状态、迟到采用/休市/缺来源与权益先于方案通过，确认次日过期。观测行情回放与fixture日历/权益分列，全来源另验 |
| 十进制权重、理论估值及公司行为计算 | PARTIAL | PARTIAL | [TASK-P-03-002](tasks/P/TASK-P-03-002.md#verification) | ISSUE-005 | P理论估值兼容STRATEGY/18位配置，复用Decimal纯计算和原快照链；期初参考、实际漂移/批次/持有期、显式清仓和23项Python通过。CUSTOM精度/归档兼容复验；仍非通用H账本或完整公共能力验收 |
| 模拟成交及统一账户核算 | PARTIAL | PARTIAL | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | ISSUE-005 | D7日常策略复用D2/H原委托/资金/持仓/公司行为，不新增账本；先卖后买、并发确认、SQL第二笔失败整次回滚及带仓更换通过。原自定义并发委托回归已修复复验，D4/D6独立历史证据保持；完整公共能力另验 |
| 账户净值、现金流调整及收益计算 | PARTIAL | PARTIAL | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | ISSUE-005 | D7日常STRATEGY直接消费原资金份额/日终/收益，外部流与收益隔离、原值离线回看通过；D6 INITIAL/长区间/B分析独立结论保持。P派生G4已交付并经D7/G6复验，D8及完整能力另计 |
| 不可变版本及代码制品引用 | PARTIAL | PARTIAL | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | ISSUE-003 | D7日常有效/暂停/未准入binding及待执行方案持续保护固定根和传递制品，带仓更换结束原scope后才释放；实际真清理/原读及P/H历史/B/lease/pin共享回归通过。完整公共平台另验 |
| 历史时点成员与内容可见性扩展 | PARTIAL | PARTIAL | [TASK-B-02-001](tasks/B/TASK-B-02-001.md#verification) | ISSUE-001 | G1按存续/固定覆盖/时钟、ann_date当天零点及预热/未来记录拒绝完成首用；动态历史成员/全区间修订证据与压缩复权适配未开放；G3必要预热补齐/未来披露拒绝及实际H时点链已通过，来源声明不能代替内容完整性。 |
| 统一策略Runner、事件证据和实例隔离 | PARTIAL | PARTIAL | [TASK-H-09-002](tasks/H/TASK-H-09-002.md#verification)（D7/G3 DONE） | ISSUE-003 | D7日常H接生产适配、实际状态→原决策→H执行反馈→下一状态；两模式/三来源、迟到/忙行及选定P/H/B共享链通过。SDK/固定构建/profile未改，D5/D6独立结论保持；D7/G6已由REV-012独立复验，完整能力另计 |
| 受限代码隔离运行 | PARTIAL | PARTIAL | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification)；G1/G3沿REV-006/008 | ISSUE-004 | 本轮独立86项OS/容量/协议/兼容及2项断连/自然120秒回收通过，G4/G5清理/真实链审查通过；D5个人Linux/profile出口PASSED，默认关闭。生产/跨平台/多租户未验，不登记通用CAP，原失败保留 |
| 可选基准区间收益与比较 | PARTIAL | PARTIAL | [TASK-P-06-001](tasks/P/TASK-P-06-001.md#verification)（D8/G2增量） | ISSUE-005 | P首次直接复用H BD-09受控reader/共同日归一，原分析固化当次身份/价格证据；缺口径/缺行情降级，H/B共享回归通过。已确认口径只属隔离样本，生产字段缺失仍BASIS_UNKNOWN，全来源另验 |
| 正式投资风险指标与归因扩展 | PARTIAL | PARTIAL | [TASK-REV-013](tasks/integration/TASK-REV-013.md#verification)（D8/G5 DONE）；计算沿P-06/H-08 | ISSUE-005 | B/P风险共用、P理论贡献、H实际归因及S原件消费已独立复验；修复高NAV校验、ACCOUNT重核守卫及类别/UNKNOWN汇总，实际差额保留。真实HTTP、费用/外部流、离线原读及共享回归通过；D8明示出口PASSED，真实来源/公共能力全覆盖仍后续 |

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
| D6规划及G1～G6 | [TASK-KNW-008](plans/TASK-KNW-008.md#groups)明示范围已交付；G1～G5原任务DONE，G6 [TASK-REV-011](tasks/integration/TASK-REV-011.md#verification)（D6/G6 DONE） 独立审查及个人Linux受限profile真实隔离集成/业务出口PASSED。B六模块全部正式功能映射完整并IMPLEMENTED，三维验证PASSED限G6 §6.2来源/配置范围；最终Java88项、修复定向5项、Python50项、Node4文件/31注册场景及完整应用Chrome/构建通过，分轮用例不相加。单股观测行情正常/缺行回放与人工控制分列；S/H整模块、全来源、极限压力、生产/IAM另验；D7/D8阶段独立结论见后续行。GitNexus全量重建恢复，MCP/图限制仍见ISSUE-018。 |

| D7规划及G1～G6 | [TASK-KNW-009](plans/TASK-KNW-009.md#groups)明示范围已交付；G1～G5原任务DONE，G6 [TASK-REV-012](tasks/integration/TASK-REV-012.md#verification)独立审查、真实集成及D7适用业务出口PASSED。R1舍入权重阻断Runner、R2 H→S路由已修复并独立复核关闭；基线Java68项、修复后25项及重载加固/D1/D2回归4项分轮通过，另Python15项、Node6文件及构建通过，重叠轮次不累加。完整应用离线H/P/ACCOUNT/S/B原ID重载与26表GET无写有证，历史失败/来源fixture及观测回放边界主存任务。P/S/H整模块仍PARTIAL（P-04实现保持IMPLEMENTED），全来源/live、生产/IAM另验；后续阶段独立结论见下行。 |
| D8规划及G1～G5 | [TASK-KNW-010](plans/TASK-KNW-010.md#3-建议功能组与顺序)明示范围已交付，G1～G4各任务DONE；G5 [TASK-REV-013](tasks/integration/TASK-REV-013.md#verification) DONE，独立审查、真实集成和适用业务出口PASSED。四项MEDIUM发现修复并复核；Java修复轮39项中38通过/1个新增浏览器夹具失败，最终定向2项通过，另Python70项、Node4文件及构建通过，分轮重叠不累加。完整应用P/H/B原件及真实清理后离线原读、27表完整行无写有证；历史分类/基准/全来源、生产及D9另验。P-05/06/07实现仍PARTIAL，H-08/S-07保持IMPLEMENTED，模块三维验证仍PARTIAL。D9规划与待启动范围见下行。 |
| D9规划 / 待启动G1 | [TASK-KNW-011](plans/TASK-KNW-011.md#groups)规划DONE，仅文档交付；五组覆盖53模块/17子系统。首个[TASK-KNW-012](tasks/common/TASK-KNW-012.md#handoff)为PLANNED，等待前置核验授权；ISSUE-014仍OPEN，M/A权威范围未确认，不直接启动业务编码。当前无业务实现/验证状态变化，D9集成/审查/验收未执行；各组不预建全部任务，必要缺口才串行闭合。 |

不另维护阶段百分比。阶段是否完成按 ROADMAP 门槛及本表证据推导；当前唯一任务及下一步只读 CURRENT。发现验证失效时保留历史任务证据，将对应当前维度调整为 NOT_RUN（明确待复验）或已知 FAILED；不得删除既有失败以获取通过状态。
