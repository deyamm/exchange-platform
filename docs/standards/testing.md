# 测试及验收规范

## 1. 文档信息

- 规范标识：TEST；版本：1.0；核验日期：2026-12-20（Asia/Shanghai）。
- 核验代码基线：master@cbecc5c00e86cd8b2f4d48905f9731debad49b3a。
- 适用范围：现有 Node、JUnit/Maven、Python unittest 的验证、模块独立测试、集成、回归和业务验收。
- 文档状态：正式规范；仅“已生效”规则约束适用的新开发/本次修改，待确认规则不具强制效力；不要求追溯改造全部历史代码。
- 主要依据见第 5 节；级别、来源、设计文件状态及冲突处理统一见 [INDEX](INDEX.md)。

## 2. 规范目标及职责边界

本文件唯一维护测试级别、证据和完成判定；其他规范说明领域规则并引用这里。仅使用现有构建/测试能力，不要求新增脚本、框架、CI/CD 或测试工具配置。Mock 验证不能冒充真实服务集成。

## 3. 已有工程实践

前端 package.json 有 dev/build/lint-fix，没有 test/lint 标准脚本，Node 用例直接 node --test 执行；部分用例 VM 加载 Vue 脚本，另有现有 browser.cjs。Java 有 JUnit 用例及属性门控的临时 MySQL/Redis fixture，部分测试会调用真实 Python。Python 使用 unittest，纯 evaluator 可独立执行，完整 FastAPI 启动需 Redis/注册。历史测试结果与基线已变，不能移用为本次通过证明。

## 4. 开发规范

<a id="test-001"></a>
### TEST-001：按风险选验证并区分完成状态

- 规则级别：MUST。
- 规则来源：已确认设计约束。
- 生效状态：已生效。
- 规则内容：交付分别报告：代码已实现、单元/模块测试通过、真实依赖集成通过、业务验收完成；每项写已达成/未达成及依据。构建成功、skipTests 打包、发现测试文件或静态图完整都不证明业务可用。按修改范围选择必要现有检查；文档任务校验内容/链接/规则/变更边界，不为可逆小改机械新增镜像实现的测试。
- 范围选择：在有效计划中按变更点关联实际风险、必要用例/验证层级及完成条件，简单修改可用短条目。以行为、契约和实际依赖决定范围；多个域共用展示工具不自动要求整域全链路回归。事务、并发等风险仍须相应真实依赖验证；新增或扩大验证说明其要补足的具体证据。
- 适用范围：所有开发任务和阶段交付。
- 参考依据：本次任务 §5.7；[E1](#test-e1)、[E2](#test-e2)。

<a id="test-002"></a>
### TEST-002：单元与模块独立验证

- 规则级别：MUST。
- 规则来源：新增规范建议。
- 生效状态：已生效。
- 规则内容：对实际变更选择有业务断言的现有用例；新增复杂规则在现有框架补关键场景，避免只断言实现文本或 mock 被调用。模块在不接可选依赖时验证核心输入/输出，必要依赖缺失应有明确拒绝场景；不可伪造核心账本或计算已正确。每例隔离数据/时钟/状态，保证失败可定位到模块。
- 适用范围：有行为变更的模块；纯文档无需新增业务用例。
- 参考依据：[E3](#test-e3)、[E4](#test-e4)、[ARCH-002](architecture.md#arch-002)。

<a id="test-003"></a>
### TEST-003：接口和跨语言契约验证

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：校验实际路径、DTO/Pydantic 别名、必填/额外字段、响应解包、分页/枚举、时间/数值字符串及错误分支；Java↔Python 对同一已知计划/数据断言结果和证据。直接 Python 函数测试不证明 HTTP 路由，Java mock client 不证明真实 Python 返回，HTTP TestClient 也不证明网关/实际部署连通。
- 适用范围：前后端、内部调用和计划变更。
- 参考依据：[E4](#test-e4)、[E5](#test-e5)、[E6](#test-e6)；主契约见 [API-007](api.md#api-007)、[API-011](api.md#api-011)。

<a id="test-004"></a>
### TEST-004：子系统和跨业务域集成

- 规则级别：MUST。
- 规则来源：新增规范建议。
- 生效状态：已生效。
- 规则内容：使用隔离的真实依赖验证所属业务链：如 M 定义/执行/回调、M Dataset→A 发布/分析、规则→消息→标签；新 P/S/B/H 接入时核对独立组合配置/调仓记录、策略投资决策、账户调仓方案、成交及账本事实的各自归属。逐步区分模块联调、子系统及跨域验收；不能用单个 Service mock 测试替代整个流程。只在依赖和权限已具备时执行，缺项如实记录。
- 适用范围：跨模块及跨域集成。
- 参考依据：[E7](#test-e7)、[E8](#test-e8)、[E9](#test-e9) §5.2、§6～7、§13。

<a id="test-005"></a>
### TEST-005：状态、版本、事务与幂等场景

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：覆盖创建/运行/终态、重复请求与回调、失败重试、过期结果、版本/绑定变化、停用和租约丢失等相关边界；需要事务的多表变更验证异常中途回滚及并发冲突。快照回看断言不再取数，缓存过期断言不自动重算。内存 fixture 可证明局部业务分支，MySQL 唯一键/事务与 Redis TTL/原子性需要对应真实集成证据。
- 适用范围：执行、提醒、标签和快照变更。
- 参考依据：[E3](#test-e3)、[E7](#test-e7)、[E8](#test-e8)；[JAVA-005](java.md#java-005)、[JAVA-006](java.md#java-006)。

<a id="test-006"></a>
### TEST-006：时间、精度及计算正确性

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：使用已知输入/独立预期验证金额或表达式精度、缺失/非法域、TRUE/FALSE/UNKNOWN、窗口端点、自然/交易/报告周期、公告可见、修订和截止时间。相同输入/日历/版本结果稳定；详情 float 与表达式 Decimal 测试不能互相替代。规划投资另测资金流、默认零费与全量成交、价格缺失、公司行为、历史成员/预热、清仓与无有效决策、回测账户隔离；具体算例来自需求 §12/14 和概要 §6/13。
- 适用范围：计算和未来策略/账户实现。
- 参考依据：[E4](#test-e4)、[E5](#test-e5)、[E9](#test-e9) §5～7、§9、§11～13；[E10](#test-e10) §12、§14。

<a id="test-007"></a>
### TEST-007：测试数据、环境与 Mock 边界

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：使用临时本地 fixture/专用隔离数据，禁止默认连接项目配置中的真实业务库或外部付费数据源。明确解释器、目录、已有依赖版本、启用属性、数据库/Redis 实例及数据规模；Mock 固定输入输出与时钟，只证明其覆盖的边界。不要为跑一项测试安装新依赖、悄改生产配置或扩大权限；环境缺失先记录并按当前授权处理。
- 启动检查：长耗时或多服务测试启动前，只检查实际依赖的端口/地址、隔离库与凭据覆盖、已有工具和断言是否匹配已确认行为。优先使用夹具支持的临时端口；固定端口占用时调整本任务夹具，不停止用户服务。检查单个用例内部重复启动服务/浏览器的成本，在隔离与等价覆盖成立时合并同批执行；不为缩短耗时默认重构夹具或削减必要场景。
- 适用范围：测试环境与集成 fixture。
- 参考依据：[E7](#test-e7)、[E8](#test-e8)、[E11](#test-e11)；凭据规则 [SEC-001](security.md#sec-001)。

<a id="test-008"></a>
### TEST-008：回归范围结合静态影响与真实调用

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：代码修改后用 detect_changes 和源码/动态契约判断回归范围；公共接口/服务重构前补 impact。依赖调用、版本/结果消费者、可选依赖及跨语言链都纳入必要回归，空图结果不等于没有影响。全部必要检查通过后结束常规测试；仅在新修改、失败或未决风险出现时再扩大/重复。
- 执行与复验：最终验证前固定相关源码、测试断言及配置；运行期间若发生修改，按影响标明哪些结果需复验，不把混合源码下的结果作为最终通过证据。无关文档变化不使业务结果失效。失败后选择能覆盖失败原因及修复影响的最小可执行范围；其他已通过且未受影响的检查继续有效。若现有测试不可拆分，说明原因后执行其最小可运行单元，不临时以大规模测试重构替代交付。必要检查通过后进入收尾，收尾阶段沿用同一条件。
- 适用范围：代码变更、共享能力和集成。
- 参考依据：[E12](#test-e12)、[ARCH-010](architecture.md#arch-010)。

<a id="test-009"></a>
### TEST-009：保存可重查的验证证据

- 规则级别：MUST。
- 规则来源：新增规范建议。
- 生效状态：已生效。
- 规则内容：记录基线/工作区范围、命令与 cwd、解释器/环境、执行日期、退出码、断言/文件数量、跳过/未完成项和结论边界。工具只显示文件级 1 pass 时不虚增业务场景数；被忽略测试说明本地存在及 Git 交接限制。只保留必要且脱敏的日志/摘要，历史报告不冒充本次执行。
- 适用范围：测试报告、交接和验收。
- 参考依据：[E1](#test-e1)、[E2](#test-e2)、[GIT-009](git.md#git-009)。

<a id="test-010"></a>
### TEST-010：失败、未执行与验收门槛

- 规则级别：MUST。
- 规则来源：已确认设计约束。
- 生效状态：已生效。
- 规则内容：失败标明断言失败/环境或工具故障/既有基线问题；超时或人工中断记未完成，skip 记跳过，缺依赖记未执行，均不写通过。交付列明未覆盖项与影响；只有必要模块测试、适用真实集成和业务验收场景分别有证据，才可标对应阶段完成。业务实现不满足验收时不得标已验收。
- 定位与重试：先保留与失败相关的异常、页面/请求状态或夹具日志，再提出可验证原因并修正或定向复验；同一失败重复出现且没有新证据时，停止原样重跑，转向定位或记录阻塞及下一步。单次重跑通过不能证明原因已修复，应同时保留初次失败与复验边界；不以放宽超时、断言或重试至通过掩盖未解决的问题。耗时预期用于安排和沟通，不替代必要验证门槛。
- 适用范围：完成判断及遗留风险。
- 参考依据：本次任务 §5.7；[E10](#test-e10) §14.14；[E1](#test-e1)。

## 5. 典型参考实现与依据

<a id="test-e1"></a>
- E1：[前期工程核验](../bootstrap/BASELINE.md) — 2026-12-15、旧提交的构建与失败/中断记录；不是本次结果。
<a id="test-e2"></a>
- E2：[能力验证记录](../bootstrap/REUSE_GAP_ANALYSIS.md) — 已知测试基线及局部证据；按其日期和提交解释。
<a id="test-e3"></a>
- E3：[分析分页单元测试](../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultPaginationTest.java) — 分页、排序、过期与快照。
<a id="test-e4"></a>
- E4：[表达式 unittest](../../data-server/tests/test_expression_evaluator.py) — 纯计算、三态、历史与精度。
<a id="test-e5"></a>
- E5：[Java↔Python 日历测试](../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisCalendarTest.java) — 以 analytics.python 指定真实解释器；测试进程需可找到 data-server。
<a id="test-e6"></a>
- E6：[Python 分析 API 测试](../../data-server/tests/test_metric_analysis_api.py) — HTTP 层契约，不能证明服务部署。
<a id="test-e7"></a>
- E7：[Redis 集成测试](../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AnalysisResultCacheIntegrationTest.java) — analytics.redis.integration=true；临时真实 Redis。
<a id="test-e8"></a>
- E8：[MySQL fixture](../../backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertRuleMySqlFixture.java) — 临时真实 MySQL；调用方集成测试由 analytics.alert.mysql.integration=true 门控。
<a id="test-e9"></a>
- E9：[投资研究与管理概要设计 V1.0](../baseline/planned/投资研究与管理概要设计说明_V1.0.md) — §5～7、§9、§11～13 的目标机制与验收范围；实现仍需独立验证。
<a id="test-e10"></a>
- E10：[投资需求](../baseline/planned/投资研究与管理需求规格说明书_V1.0.md) — §14 的业务样本和验收，未验收内容不标完成。
<a id="test-e11"></a>
- E11：[标签 Node 测试](../../frontend/tests/tag.test.cjs) — VM/Vue 响应式逻辑测试，不是真实浏览器全链。
<a id="test-e12"></a>
- E12：[仓库 GitNexus 约束](../../AGENTS.md) — 修改后 detect_changes 与真实测试要求。

### 现有命令入口（按任务选择，不是本次全部执行）

| 入口及目录 | 命令与边界 |
|---|---|
| 仓库根：前端逻辑 | `node --test frontend/tests/alert-rule.test.cjs frontend/tests/tag.test.cjs`；VM/逻辑断言，不声称真实后端集成。 |
| frontend：生产构建 | `npm run build -- --outDir /tmp/exchange-standards-frontend-dist`；Vite 构建不等于完整 TypeScript 类型检查或业务验收。 |
| data-server：纯计算 | 使用已有 Python 3.11：`python -B -m unittest discover -s tests -p test_expression_evaluator.py -v`。默认 python3 不一定是 3.11，执行前核对。 |
| data-server：现有全量 | `python -B -m unittest discover -s tests -v`；先检查环境与依赖，可能存在未完成基线，不能按纯计算通过推断。 |
| backend：Java 构建 | `mvn -o -B -ntp -DskipTests package`；只验证缓存依赖下编译/打包，明确跳过测试。 |
| backend：现有单元 | `mvn -o -B -ntp -pl data-analytics/data-analytics-server -am -Dtest=AnalysisResultPaginationTest -Dsurefire.failIfNoSpecifiedTests=false test`；前提为本机缓存依赖和工具可用。 |
| Java 真实 Python | 对已有测试设置 `-Danalytics.python=<已有Python3.11绝对路径>`；保持仓库 data-server 布局，不能把该参数误写成 fixture 数据。 |
| 真实依赖集成 | 对现有对应 JUnit 用例启用 `-Danalytics.redis.integration=true` 或 `-Danalytics.alert.mysql.integration=true`；先核验临时实例条件，默认跳过不代表通过。 |

现有 `frontend/tests/alert-rule.browser.cjs`、`target-scope-index.browser.cjs` 可按其源码入口和已安装依赖运行，不因文件后缀推断测试工具或需要新安装浏览器。当前任务实际执行结果汇总在 [INDEX 核验记录](INDEX.md#validation)。

## 6. 当前实现边界

- 根忽略规则排除部分前端/Java 测试；既有知识中部分测试名是当时本地文件，不保证当前 clone 或当前 rg 输出可见。
- 旧分析前端用例存在 copyRule/旧页面路径等失配记录；Java/Python 旧全量运行有超时/中断。它们不是本次失败，也不能删去后声称全绿。
- 当前没有统一 package test/lint 命令、独立全栈端到端验收入口或已确认性能阈值；不引入新配置来填表。

## 7. 待确认事项

<a id="test-q1"></a>
- **TEST-Q1**：全量/真实依赖复跑环境、超时和哪些测试需纳入共享版本尚待确认。影响长期可复现验证；建议先修订现有失配用例与环境说明，但本次仅记录，不修改代码和配置。
<a id="test-q2"></a>
- **TEST-Q2**：投资数据规模、性能目标及安全验收环境未定。影响任务限额和交付判定；建议按设计代表性样本实测后确定，不预设未经测量的固定响应时长。

## 8. 规范维护要求

规则的级别、来源或生效状态变化按 [INDEX 的维护约定](INDEX.md#maintenance) 留存依据与影响。只维护本文件责任范围；跨文件规则引用其主维护位置。修改共享契约前核对调用方及历史数据，不以本规范授权无关重构或生产数据操作。

