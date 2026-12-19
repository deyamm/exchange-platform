# 项目代码开发规范索引

## 1. 文档信息与建设目标

- 规范体系：exchange-platform standards v1.0；核验日期：2026-12-16（Asia/Shanghai）。
- 源码基线：master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19。
- 状态：正式规范体系；已生效规则适用于对应后续开发/修改，待确认规则仅为候选，不自动授权历史重构、配置修改或业务开发。
- 本次范围：只新增本目录 9 份规范及本索引；不建设 context/development、项目 AGENTS 或自定义 Skills，不安装依赖、修改业务接口/数据结构或建设检查脚本/CI。

目标是把真实工程中的成熟实践、已有设计约束及后续开发建议组织成按任务可读取的规则，保持业务模块边界和公共能力口径，支持单工作区多窗口串行开发与可追溯交接。规范说明开发要求，不是全部现有代码符合要求或运行能力已验收的证明。

## 2. 文件导航及规则归属

| 文件 / 标识 | 唯一主要维护职责 | 适用范围 |
|---|---|---|
| [architecture.md](architecture.md) / ARCH | 架构、业务归属、模块独立性、依赖、跨域协作及公共能力复用 | M/A 与规划 P/S/B/H；独立模块不等于独立部署 |
| [api.md](api.md) / API | 服务间交换结构、标识、分页、时间、单位、错误和版本兼容 | Vue↔Java、模块 client、Java↔Python |
| [database.md](database.md) / DB | 数据库对象、精度、唯一性、审计、快照和迁移 | MySQL/Flyway/持久化事实 |
| [frontend.md](frontend.md) / FE | 页面/组件/Composable、类型、请求生命周期、状态和图表 | Vue/TypeScript/Vite/Element Plus |
| [java.md](java.md) / JAVA | Java 分层、映射/校验、事务、并发、状态/版本与服务适配实现 | Maven/Spring Boot/MyBatis-Plus |
| [python.md](python.md) / PY | Python 分层、受控读取、计算确定性、时间/精度、注册与状态 | FastAPI/Pydantic/SQLAlchemy/采集与分析 |
| [testing.md](testing.md) / TEST | 测试级别、模块/集成/回归、证据与验收判定 | 既有 Node/JUnit/unittest 与构建方式 |
| [security.md](security.md) / SEC | 凭据、访问边界、SQL/文件/日志、动态代码隔离与高风险操作 | 开发和运行；安全能力现状与目标分开 |
| [git.md](git.md) / GIT | 工作区保护、单窗口写入、提交/交接、索引和忽略项管理 | 单工作区、多窗口串行模式 |
| [INDEX.md](INDEX.md) | 级别/来源/生效规则、加载导航、冲突和维护、未决事项 | 规范入口与本次交付核验 |

同一规则只在主责文件维护。模块数据归属看 ARCH-003，数据库只补访问/事务约束；交换响应/错误看 API，Java 和前端只写适配；数据库字段精度看 DB-003，交换表示看 API-006，表达式计算精度看 PY-005；测试通过和验收只由 TEST 判定；敏感配置与隔离由 SEC 维护，Git 只定义跟踪和操作边界。

## 3. 规则级别、来源及生效状态

| 级别 | 含义 |
|---|---|
| MUST | 必须遵守 |
| SHOULD | 原则上遵守；合理例外需记录具体原因、影响和验证依据 |
| MAY | 根据场景选择；不表示自动批准新增基础设施 |
| MUST NOT | 明确禁止 |

级别和生效状态为独立维度：已生效的 MUST/MUST NOT 才构成对应强制约束；待确认的 MUST/SHOULD 也不得当作已批准规则。已生效不代表相关目标能力已经实现：例如 SEC-007 是未来自定义策略的隔离前提，当前服务没有被验收为安全沙箱。

| 分类 | 解释与采用方式 |
|---|---|
| 现有成熟实践 | 本次核对实际代码/配置并结合公共能力知识选择沿用；指该规则的依据，并不声称所有历史代码都满足 |
| 已确认设计约束 | 来自本任务明确要求、仓库既有约束，或状态为需求/技术设计基线的规划文件；未来约束仅约束对应后续实现 |
| 新增规范建议 | 本次归纳的新要求；局部、可逆、不改变架构/契约/数据/安全策略的建议可按本任务授权生效；重大变化仍待确认 |
| 历史实现差异 | 放在各文件第 6 节；既有不一致或缺陷不是另一套可任选标准，本次不修复 |
| 待确认事项 | 各文件第 7 节；信息/详细设计不足或需人工决策，索引仅导航，不重复维护全文 |

既有生产契约的兼容性不会因新增规范文字失效。遇到旧实现不满足已生效规则，只处理本任务直接涉及且已授权的部分，列出其余差异；不得以文档为由批量改库、改接口、移动代码或重构。

## 4. 输入依据、有效版本与核验边界

| 输入 | 状态与用途 |
|---|---|
| [M 概要设计 V1.10](../baseline/existing/数据采集与管理概要设计_V1.10.md) | 实际标记 V1.10-review/修订稿；提供职责与对象背景，未实现/未确认章节不直接升级为已确认强制规则 |
| [A 概要设计 V1.3](../baseline/existing/数据应用与分析概要设计说明_V1.3.md) | 实际标记 V1.3-draft/草案待评审，声明核对基线早于当前 HEAD；现状必须由当前源码补证 |
| [M 需求 V1.5](../baseline/existing/数据采集与管理需求规格说明V1.5.md)、[A 需求 V1.1](../baseline/existing/数据应用与分析需求规格说明书_V1.1.md) | 既有业务输入；结合有效实现/设计状态使用，不等同于全部功能完成 |
| [投资需求 V1.0](../baseline/planned/投资研究与管理需求规格说明书_V1.0.md) | 状态为需求基线；P/S/B/H 四域、11 子系统、30 模块及验收语义为后续目标 |
| [投资技术设计 V1.0](../baseline/planned/投资研究与管理技术设计说明书_V1.0.md) | 状态为技术设计基线；Java 计划/Python 运行/版本/隔离等为后续约束，§17.3 仍保留选型、精度与数据覆盖开放事项 |
| [工程基线](../bootstrap/BASELINE.md)、[清单](../bootstrap/REPOSITORY_INVENTORY.md)、[认知环境](../bootstrap/CODE_INTELLIGENCE.md) | 用于定位、历史验证和工具管理；其中日期/提交不同的状态不覆盖本次事实 |
| [公共能力索引](../knowledge/capabilities/INDEX.md)、[复用差距分析](../bootstrap/REUSE_GAP_ANALYSIS.md) | 12 类公共能力、复用方式和缺口；仍需对具体调用契约核验 |
| [M 知识目录](../knowledge/modules/M/)、[A 知识目录](../knowledge/modules/A/) | 模块实现入口、历史差异和验证记录，不能把候选公共能力视为已完成服务 |
| 实际源码/配置/迁移/测试、[现有 AGENTS](../../AGENTS.md)、Git 历史 | 主要现状证据；各规范第 5 节列实际入口，未读取或未运行的能力不作已验收结论 |

本任务采用仓库实际文件名“投资研究与管理”，不虚构名为“资产组合与策略研究”的另一套输入。baseline 文件按本次输入引用；与 docs/文档 的副本长期维护源仍待确认。规范没有复制真实凭据、内部端点值或本机敏感配置。

## 5. 不同任务按需加载

每个窗口先核对用户任务、仓库约束、当前基线与本索引；随后按下表读取涉及的规则及直接引用，不要求无条件读完全部九份规范。

| 任务 | 首要读取 | 触发后补充 |
|---|---|---|
| 新业务模块/跨域方案 | architecture、testing、git | 涉及的技术栈；接口加 api，持久化加 database，权限/执行代码加 security |
| 前端列表/表单/详情 | frontend、api、testing、git | 改模块归属看 architecture；账号/文件/敏感展示看 security |
| 分析工作区/条件编辑 | frontend、api、testing | 计算变更加 python；计划变更加 java；保存变更加 database |
| Java CRUD/业务控制 | java、api、testing、git | 数据结构加 database；共享服务加 architecture；权限加 security |
| Python 数据读取/计算 | python、api、testing | SQL/输入安全加 security；数据归属/字段加 architecture/database |
| 接口或跨语言计划变化 | api、java/python、testing | 受影响前端、数据存储、版本安全边界 |
| 表/迁移/历史数据变化 | database、architecture、testing、git | Java/Python 数据访问与 security；真实库操作另按授权 |
| 策略/回测/账户模块 | architecture、api、testing 及规划对应章节 | python/java/database/security；需要 UI 时再读 frontend；未决事项不得自行当作默认选型 |
| 测试补齐或验收 | testing 及被测领域规则 | 真实依赖/安全边界、接口和数据归属；不能只看测试名称 |
| 规范/知识文档或串行交接 | 本索引、git、相关主责规范 | 引用实际证据；不因此重建源码索引或运行无关全量业务测试 |

重要主题可直接定位：[模块独立性](architecture.md#arch-002)、[数据归属](architecture.md#arch-003)、[公共能力复用](architecture.md#arch-005)、[计划契约](api.md#api-007)、[原结果回看](api.md#api-009)、[前端草稿隔离](frontend.md#fe-006)、[本地事务](java.md#java-005)、[历史时间](python.md#py-004)、[计算精度](python.md#py-005)、[四级完成状态](testing.md#test-001)、[策略隔离](security.md#sec-007)、[已有改动保护](git.md#git-003)。

## 6. 引用和冲突处理

1. 规则以文件路径+稳定编号引用，锚点显式写入；不在消费者文件复制另一份同义强制规则。
2. 先遵守当前任务的明确授权边界及既有仓库约束；未决设计不能推翻当前契约。已确认设计的新业务语义用于对应新增能力，不能把规划类/字段写成当前实现。
3. 同主题在多个规范出现时，以第 2 节主要维护位置为准，其他文件只补本层实现。若两条已生效规则实质冲突，核对来源/适用范围，先记录冲突和具体方案，不凭“更新日期”自行改变公共语义。
4. 实际代码是现状证据，历史差异不是目标规范的自动豁免。M/A draft/review 文档与代码不一致时，分别记录设计/实现/待确认，不把任一方无条件描述为已确认目标。
5. 不涉及重大决策的错链、错误路径、重复表述直接修正；重大架构、契约、数据结构或安全策略先记录待确认，继续其他独立工作。

<a id="maintenance"></a>
## 7. 规范变更与维护

- 修改规则时保留既有编号；新增顺延，移除/迁移需保留去向，不复用旧编号给无关语义。维护本目录索引和跨文件引用。
- 变更说明至少包含原因、核验提交、实际代码/配置/设计依据、调用方/历史数据影响、验证和状态。规则缺少证据时标待确认，不虚构依据。
- 重大新增建议先保持待确认，确认记录须写明决定来源、范围和兼容安排后才改为已生效；单纯文档生成不视为选型或生产变更授权。
- 规则维护与相关代码/契约/知识在获授权的同一逻辑变更中交付；Git 忽略导致本地成果未跟踪时明确披露，不自动修改忽略配置或提交。
- 本次未建设未来上下文/AGENTS/Skills 内容；后续可按第 5 节从规范按需引用，不再生成另一份独立规则源。

## 8. 待确认事项导航

以下为导航；原因、影响及建议方案由目标条目维护。这里不构成要求暂停当前规范交付的审批清单。

| 主题 | 主维护条目 |
|---|---|
| 投资部署归属、队列/制品/持久化详细选型 | [ARCH-Q1](architecture.md#arch-q1)、[ARCH-011](architecture.md#arch-011) |
| M/A 草案状态及设计副本权威源 | [ARCH-Q2](architecture.md#arch-q2) |
| 公共错误码、Python 错误适配 | [API-Q1](api.md#api-q1)、[API-012](api.md#api-012) |
| 全平台带偏移时间迁移及旧数据时区 | [API-Q2](api.md#api-q2) |
| 投资账务精度/舍入、表设计/并发/归档 | [DB-Q1](database.md#db-q1)、[DB-Q2](database.md#db-q2)、[DB-011](database.md#db-011) |
| 前端旧类型与命名局部/专项治理 | [FE-Q1](frontend.md#fe-q1) |
| 账户提交、事件冲突与执行租约实现 | [JAVA-Q1](java.md#java-q1)、[JAVA-011](java.md#java-011) |
| 不可变运行构建/SDK/依赖保留 | [PY-Q1](python.md#py-q1) |
| 账户/回测公共绩效参数和数据覆盖 | [PY-Q2](python.md#py-q2) |
| 共享测试范围、全量环境/超时、性能样本 | [TEST-Q1](testing.md#test-q1)、[TEST-Q2](testing.md#test-q2) |
| 服务/对象授权、内部身份与生产网络边界 | [SEC-Q1](security.md#sec-q1)、[SEC-011](security.md#sec-011) |
| OS 隔离产品、资源限额与安全验收环境 | [SEC-Q2](security.md#sec-q2) |
| standards/知识/测试的 Git 白名单与提交安排 | [GIT-Q1](git.md#git-q1)、[GIT-011](git.md#git-011) |

<a id="validation"></a>
## 9. 本次核验与交付记录

### 9.1 静态证据与工具

- 已绑定 GitNexus 仓库 exchange-platform（Docker /workspace 对应当前仓库）；MCP list_repos、repo context 与 Docker status 均已读取。索引提交与当前 HEAD 相同，indexedAt=2026-12-15T10:50:25.698Z，status=up-to-date，contentDrift=current、runnerIdentityStatus=current；未重建索引。
- MCP query 定位采集/分析/公共能力，context 核对 AnalysisExecutionContextFactory 与 ExecutionServiceImpl；源码进一步核对 Java 分层、快照、MyBatis、Feign，Python 模型/读取/求值/注册，Vue 请求/状态/路由/图表，以及 Flyway、Git/配置。
- query 返回过异常路径/字段，trace 的 Class.method 名称未消歧，MCP 的 UID 参数未暴露；未信任异常字段。随后使用 gitnexus-docker trace 的 positional 参数和 --from-uid/--to-uid 成功获得 ExecutionServiceImpl.executeTaskRun → DataServiceClient.executeTaskRunByServer 一跳 CALLS（静态 confidence 0.85），再用源码核验。
- 跨语言 HTTP、Registry 字符串、Spring DI/AOP、动态路由和真实数据库状态不由图谱保证；本次没有连接真实业务库或验收外部服务。旧知识报告中的已知图谱/测试限制仍须按当前源码核对。

### 9.2 本次实际执行

| 检查 | 命令/目录与结果 | 结论边界 |
|---|---|---|
| 前端既有逻辑测试 | 根目录：node --test frontend/tests/alert-rule.test.cjs frontend/tests/tag.test.cjs；退出 0，TAP 文件级 2 pass、0 fail、0 skip | 仅该两文件；不虚增业务断言计数，不是浏览器/真实后端集成 |
| Python 既有纯计算测试 | data-server：已有 /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest discover -s tests -p test_expression_evaluator.py -v；退出 0，20 tests/OK | 纯表达式计算；未测试真实库/HTTP/完整策略运行 |
| 文档审查 | 10 个目标文件、规则元数据、显式锚点、跨文件规则/证据路径与历史/规划状态检查 | 验证文档可用性，不证明全部业务实现符合规范 |
| 未执行项 | 未重跑 Java 构建/全量测试、前端构建/浏览器、Python 全量、真实 MySQL/Redis/跨服务集成、投资业务验收 | 本次没有业务代码变更；历史报告不作为本次通过证据 |

文档一致性检查已通过：10 个目标文件、101 条规则（95 条已生效、6 条待确认）均具备级别、来源、状态、内容、范围和依据；文件/显式锚点链接无缺失，规则编号无重复。已复核主数据自然键与管理表自增 id 的差异，未设全库统一主键方案。

MCP detect_changes(scope=all) 返回 changed_files=3、changed_count=0、affected_count=0；3 个 Git 可见文件是起始已删除计划，非本次新增代码变化。docs/ 被忽略，新规范已经单独校验，不能以图谱没有符号影响替代文档检查。

### 9.3 一致性审查覆盖

| 审查项 | 主核对内容 |
|---|---|
| 完整性与粒度 | 9 份主责规范+本索引，覆盖任务规定主题；不逐类/方法机械建立规则 |
| 工程与证据 | 技术版本、目录、典型符号/配置和当前文件存在性；实际旧文件名差异已纠正 |
| 职责与冲突 | 全局归属/契约/存储/计算/验收/安全各有主维护文件，其他层引用；不同分页/精度范围明确 |
| 现状与目标 | M/A 现状与 P/S/B/H 设计目标分开；没有把当前态 Dataset、float 展示或 Registry 当成历史投资内核 |
| 生效边界 | 常规建议与重大待确认分开，规则级别和生效状态分别记录；不追溯批量改历史代码 |
| 模块与复用 | 明确业务独立验证、必要/可选依赖、数据归属、禁止绕过写入/重复实现及过度抽象 |
| 导航与引用 | 按任务加载，稳定规则编号、显式锚点、文件链接及待确认事项导航 |
| 变更保护 | 只新增规范，起始三份计划删除保留，不修改业务/数据库/接口/配置/AGENTS/Skills |

### 9.4 Git 和本地成果

- 新增文件仅为本目录十份 Markdown；根 .gitignore 的 docs/ 规则使其保持本地忽略，普通 Git status 不会显示它们，未暂存、未提交、未推送。
- 任务开始三份 docs/plans 的已跟踪删除保持原状，具体路径见 [git.md](git.md) 第 5 节；不能把它们归入本次变更，也未自动恢复。
- 未修改已有认知管理内容或重建索引；后续共享策略见 GIT-Q1。本地文件可读取不等于后续 clone 可取得。
- 对任务开始记录的 994 个既有源码/配置/文档/契约文件进行 SHA-256 比对，内容均未变化；HEAD、暂存区及普通 Git 状态与起始一致。未生成额外仓库检查脚本或构建产物；本次验证使用临时证据和即时只读命令。

