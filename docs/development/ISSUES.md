# 持续问题、风险与待确认事项

本文件只维护跨任务持续事项；状态与严重程度见 [INDEX](INDEX.md#issue-model)。初始核验：2026-12-20，`master@49fd66c`。旧问题编号仅在其来源文件内唯一，下表分配全局 ISSUE 编号并保留映射，不重编号或覆盖旧记录。历史测试错误不直接定性为生产缺陷。

## 1. 问题登记

| 问题编号 | 类型 | 严重程度 | 问题描述 | 影响范围 / 阻塞条件 | 状态 | 关联任务 | 依据及处理条件 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| ISSUE-001 | DATA_GAP | HIGH | 历史成员、数据内容版本及披露/修订覆盖不足；当前范围不能回填历史 | S-03/05、B、历史 P/H；阻止无可信输入的历史执行 | OPEN | 未立项 | [GAP-01](../bootstrap/REUSE_GAP_ANALYSIS.md)、[CAP-03～08](../knowledge/capabilities/INDEX.md)；按来源/区间补证并验证缺失失败 |
| ISSUE-002 | CAPABILITY_GAP | HIGH | 身份查询不包含完整投资环境能力；缺统一生效窗口、参考价与公司行为数据口径验证 | P-01～04、H-03/04/09、S/B；相关任务 READY 前需落实适用部分 | OPEN | 未立项 | GAP-02/05、投资概要 §6.3～6.4/6.8；按首次使用分段补齐，见下文 |
| ISSUE-003 | CAPABILITY_GAP | HIGH | 不可变模板/策略/制品依赖、统一 Runner、可靠事件尚待建设 | S、B、P/H 策略模式 | OPEN | 未立项 | GAP-03/04/06；不是本次缺陷修复，按 ROADMAP 阶段3～5建设并验证 |
| ISSUE-004 | SECURITY | HIGH | 自定义代码缺少已验证的进程、权限、数据及资源隔离边界 | S-04/05、自定义策略的 P/H/B 场景；隔离验收前不得开放执行 | OPEN | 未立项 | [SEC-007](../standards/security.md#sec-007)、概要 §6.6；真实隔离专项验证后按范围关闭 |
| ISSUE-005 | CAPABILITY_GAP | HIGH | 统一成交、账户核算、净值与绩效内核尚缺；行情展示算法不满足投资口径 | P-02/04～07、H、B-03～05、S 仓位 | OPEN | 未立项 | GAP-07/08、[投资复用映射](../knowledge/capabilities/investment-reuse-map.md)；首次使用建设独立计算，H 拥有账务 |
| ISSUE-006 | TEST_GAP | HIGH | 既有测试存在失败、错误及超时，不能认定 M/A 全量通过 | A-05/06/10～14及共享能力复用；阻止对应范围通过结论，不阻塞本次文档 | OPEN | 未立项 | [A 配置 I-10/11](../knowledge/modules/A/03-04-issues.md)、[A 分析 I-12/13/16](../knowledge/modules/A/03-05-issues.md)、[工程历史记录](../bootstrap/BASELINE.md)；区分夹具失配、环境故障及真实缺陷后复跑 |
| ISSUE-007 | TECH_DEBT | HIGH | M 同版本可变、当前 handler/映射、回调无可靠投递/终态防重；不具历史重放和全链路事务保证 | M-01/05～09；不得把采集任务直接当投资运行平台 | OPEN | 未立项 | [M 配置 Q-01～13](../knowledge/modules/M/03-01-issues.md)、[M 执行 E-02～12](../knowledge/modules/M/03-02-issues.md)；复用受影响链路前核验，独立修复与回归后关闭 |
| ISSUE-008 | CAPABILITY_GAP | MEDIUM | M-04 规则管理未接通，ruleCodesJson 不自动形成执行规则 | M-01/04/06；仅使用清洗规则的场景受阻，不是全部投资模块前置 | OPEN | 未立项 | [M-04](../knowledge/modules/M/M-04.md)、M 执行 E-06；规则定义/版本/绑定/执行闭环验收 |
| ISSUE-009 | DEFECT | MEDIUM | 既有页面与服务契约存在静态缺口：视图字段、追溯 URL/字段、监控筛选等 | A-01/04、M-08/09；阻止相关页面闭环验收 | OPEN | 未立项 | [A 配置 I-02～04](../knowledge/modules/A/03-04-issues.md)、[M 查询 E-02～09](../knowledge/modules/M/03-03-issues.md)；隔离 HTTP/页面复现、修复与回归 |
| ISSUE-010 | DECISION | HIGH | A 条件组的设计顺序合并与实际 AND 优先语义不一致 | A-10/11、S 复用条件语义；阻止该语义未经确认进入新发布契约 | OPEN | 未立项 | [A 分析 I-11](../knowledge/modules/A/03-05-issues.md)；记录权威业务解释并补反例验证，不在管理文件改算法 |
| ISSUE-011 | SECURITY | HIGH | 现有缓存/历史结果与部分来源无用户维度，模板鉴权入口不能证明全平台对象授权 | A-06/13及新 S/B/H 结果；共享使用与部署开放前核验 | OPEN | 未立项 | [A 查询 I-03](../knowledge/modules/A/03-06-issues.md)、[安全规范](../standards/security.md) SEC-Q1；明确身份、对象授权及隔离验证 |
| ISSUE-012 | ENVIRONMENT | MEDIUM | 当前真实服务、迁移、数据质量及跨语言 HTTP 验收环境未核验；部分测试被忽略 | 全平台真实集成及交接可复现性 | OPEN | 未立项 | [TEST-Q1/Q2](../standards/testing.md)、[Git 共享策略](../standards/git.md#git-011)；明确隔离 fixture、现有解释器及共享测试范围，不连接真实业务库填表 |
| ISSUE-013 | DECISION | MEDIUM | 投资物理部署、制品存储及持久化详细方案未定 | 首个投资任务详细设计、S-04、账户事务 | OPEN | 未立项 | [ARCH-Q1](../standards/architecture.md#arch-q1)、API/DB/SEC 待确认项；沿既有分层形成具体方案，重要选型确认后生效 |
| ISSUE-014 | DECISION | MEDIUM | M/A 设计分别为 review/draft，完整性验收与修订权威源需明确 | M/A 剩余功能及最终验收；不否定源码可证实的已有能力 | OPEN | 未立项 | [ARCH-Q2](../standards/architecture.md#arch-q2)、[PROJECT 输入](../context/PROJECT.md#evidence)；确认有效设计来源及变更依据 |
| ISSUE-015 | TECH_DEBT | LOW | 旧 Context 仍将 Development 描述为空；AGENTS/Skills 已存在但未按新管理模型验证衔接 | 新窗口导航和基础体系阶段退出 | OPEN | TASK-KNW-001 | [PROJECT §5](../context/PROJECT.md#navigation)、[现有 AGENTS](../../AGENTS.md)、[项目 Skills](../../.agents/skills/)；本次只记录，后续授权任务增量对齐并验证 |
| ISSUE-016 | DECISION | MEDIUM | 独立组合先行、账户随后以及安全扩展先于完整回测为建议排期，正式设计未给出固定开发顺序 | ROADMAP 阶段1～9启动；不影响本次管理体系交付 | OPEN | TASK-KNW-001 | 概要 §5.2/6.6～6.8 与 [ROADMAP](ROADMAP.md)；业务开发前确认优先级，保留 H-07/H-09 等必要前置 |
| ISSUE-017 | TECH_DEBT | MEDIUM | 结果留存/规模、A 详情占位和来源诊断仍有缺口 | A-07～09/13～15、未来 S/B/H 查询 | OPEN | 未立项 | [A 分析 I-01～10/14](../knowledge/modules/A/03-05-issues.md)、[A 查询 I-01～09](../knowledge/modules/A/03-06-issues.md)、GAP-09；按调用场景补证，任务修复与结果规模验证 |
| ISSUE-018 | ENVIRONMENT | LOW | 索引刷新后 MCP 符号查询仍附旧 staleness，流程资源返回 not found | 代码图证据可信范围；不阻塞源码可核验的文档任务 | OPEN | TASK-KNW-001 | wrapper status 与 context 资源已是 HEAD，query/context 仍提示 behind；见实际任务核验记录。后续先复查服务缓存，不将图缺边当无依赖 |

## 2. 重要事项处理边界

ISSUE-001：背景是 CAP-03 当前关注组/指数成员与 CAP-04/05 当前发布不能提供任意历史切片，CAP-07 的局部披露可见性也不冻结全部来源。影响阶段3的数据能力声明、阶段4历史适配和阶段6可信回测。当前文档任务不受阻；后续建议以明确的数据源、成员区间、预热长度和修订样本形成覆盖表及失败用例。需要确认可取得的真实历史数据范围；只有对应来源/区间及缺失拒绝验证通过才能解除相应阻塞，不允许用“平台已有数据”全局关闭。

ISSUE-002/005：按首次使用方拆分建设，不要求预先完成通用平台。阶段1需资产类别、权重、生效、参考价、公司行为与理论净值；阶段2需账户事务、成交核算及现金流调整收益与可选基准比较；阶段6补完整回测风险绩效；阶段8补归因/高级分析。建议复用来源和纯计算，分别保留 P 理论状态与 H 资产事实。需确认的是落地契约/来源覆盖，而非已经明确的09:15、股票交易及现金规则；关闭条件为各调用场景独立及真实集成证据齐备。

ISSUE-004/013：当前 Registry、BackgroundTasks 或静态 Python 检查不构成安全沙箱。阶段3只登记受信内置实现和固定制品依赖；任何上传/开发端自定义执行，包括检查中的试运行，都必须有真实隔离边界。建议阶段5完成受限实现接入及专项验收，再开放完整自定义回测。资源和存储选型由后续详细设计确认；关闭需直接/传递引用保护、越界访问拒绝、超限回收及失败不入账证据。

ISSUE-010/014：反例 `A OR B AND C`，当 A=TRUE、B=C=FALSE 时，顺序左合并为 FALSE，实际优先级计算为 TRUE。当前不能凭 management 文档改变已有 DSL 或正式设计；后续复用任务需确认语义及旧配置兼容安排。关闭需权威确认记录、契约/设计同步及对应反例回归。

ISSUE-015/016：本任务不改其他知识体系，不重写已存在的 AGENTS/Skills。下一建设事项应为核验并对齐它们及失时导航，不应再次从零生成；业务任务仍须授权。开发顺序可以调整，必要依赖和29模块功能覆盖不可丢失。确认事项分别由相应后续任务承接，不能把基础体系未衔接误报为所有业务模块当前 BLOCKED。

## 3. 维护约定

新增跨任务问题前检索本表和来源条目；同源问题合并到既有编号，局部细节保留任务文件。问题状态只在本文件维护，STATUS 仅记录阻塞及编号。严重程度不自动使所有关联模块 BLOCKED：只有明确选定的下一步被阻止时，才在 STATUS / 任务中设置阻塞并给出解除条件。

RESOLVED 记录实际措施及待验证项；验证通过或正式接受范围调整后才 CLOSED，并补日期、证据和责任任务。DEFERRED 必须记录接受依据、风险承担范围、恢复触发点；重现问题恢复 OPEN，不复用编号。已失效的旧“docs 全部被忽略”记录保留在历史证据，不作为当前问题重复登记；本次新增文档的跟踪情况见 CURRENT。
