# exchange-platform 项目上下文入口

定位：项目身份、总体范围、工程概览与按需知识导航；适用新的开发、探索和审查窗口。核验代码基线：`master@cbecc5c00e86cd8b2f4d48905f9731debad49b3a`；最后核验：2026-12-20（Asia/Shanghai）。文档状态：项目级上下文已完成静态核验；实现存在、历史验证与目标设计分别表达，不作为全平台验收证明。

<a id="start"></a>
## 1. 启动摘要（首次只读本节）

exchange-platform 是个人辅助交易平台，六域 M 采集、A 分析、P 组合、S 策略、B 回测、H 模拟账户；不接实盘券商。53模块/17子系统及业务边界唯一见 [BUSINESS](BUSINESS.md#modules)。独立组合支持股票/指数研究，账户交易为股票/现金；投资非范围含实盘、日内实时净值、杠杆做空、多组合分账、在线代码编辑/自由编排及独立优化/风控系统，详见 BUSINESS。

工程入口：`frontend/src` 为 Vue/TypeScript 页面、API及类型；`backend` 为 Java服务/事务/业务事实，M采集、A分析、research承接P/H和S适用范围；`data-server/app` 为 FastAPI受控读取、计算及声明检查；MySQL/Redis、HTTP/JSON协作。research已存在Controller/Service/Mapper、V1～V9迁移及相应页面，不能再按骨架理解，也不能据此称全部投资功能完成。

本入口不维护进度。实现/验证摘要看 [STATUS](../development/STATUS.md) 相关行，当前指针看 [CURRENT](../development/CURRENT.md)，完整证据看任务；最新授权优先于旧任务中“等待授权”文字，授权只在其明确范围生效。目标以正式需求/设计及明确适用决定为准，源码证明现状，历史测试不证明当前通过。

按用户任务/当前任务“依据”直接进入章节；只有缺定位时再读本文件[导航](#navigation)或详细 Context。启动管理只读 [Development 启动路由](../development/INDEX.md#startup)。以下版本/基线为低频参考，不是初始化必读清单；2026-12-23在9457bd2仅增量修正失时导航及research入口，未重验全平台。

<a id="evidence"></a>
## 2. 输入与证据怎么理解

| 标识 | 含义 |
| --- | --- |
| 已核验实现 / 代码已核验 | 当前源码、路由、配置或迁移能够支持该项存在和边界，不保证运行可用 |
| 已验证能力 / 运行已验证 | 有明确测试/运行证据，仅在记录的基线、环境和范围成立；本次没有重跑业务测试 |
| 已确认设计 / 设计已确定 | 正式目标要求，不能当作实现。投资两份 V1.0 属此类 |
| 待核验 | 缺当前实现、数据覆盖或运行证据，不能以空查询断言不存在 |
| 待确认 | 来源冲突、权威性或重大业务/架构选择未定 |

有效输入采用实际文件名：M [需求 V1.5](../baseline/existing/数据采集与管理需求规格说明V1.5.md)、[概要 V1.10](../baseline/existing/数据采集与管理概要设计_V1.10.md)自述 review/修订稿；A [需求 V1.1](../baseline/existing/数据应用与分析需求规格说明书_V1.1.md)、[概要 V1.3](../baseline/existing/数据应用与分析概要设计说明_V1.3.md)自述 draft，后者声明的实现核对提交为 `23dd589`，早于当前基线。它们提供模块划分和设计参考，现状需结合代码。

当前投资目标依据 2026-12-20 编制的[投资研究与管理需求规格说明书 V1.0](../baseline/planned/投资研究与管理需求规格说明书_V1.0.md)（需求基线）及[投资研究与管理概要设计说明 V1.0](../baseline/planned/投资研究与管理概要设计说明_V1.0.md)（设计基线）。业务术语、范围、模块边界及目标技术机制均以这两份文件为准；详细接口与物理数据结构按正式契约或后续设计维护。

工程 bootstrap 多为 2026-12-15 的历史快照；M/A 模块知识多核验至 `c2b3c62`；公共能力于 2026-12-20 核验至 `6b64c1b`，当前 `cbecc5c` 相比后者只提交公共能力文档。本次复核工程配置、跨语言核心机制及 research 实际代码入口，不重新逆向全部模块。当前源码是实现证据，正式设计是目标依据，规范是开发约束，各自不能互相替代。

<a id="stack"></a>
## 3. 技术栈概览

| 工程/设施 | 配置可核验版本及机制 | 依据 |
| --- | --- | --- |
| 前端 | Vue 3.3.13、Vite 4.3.9、TypeScript 5.0.4、Element Plus 2.3.3、ECharts 5.4.2、Pinia 2.0.34、Vue Router 4.1.6、Axios 1.3.5；Node ≥16、npm ≥7 | [package.json](../../frontend/package.json)声明范围/脚本；[package-lock.json](../../frontend/package-lock.json)提供上述锁定版本，不代表当前已安装版本 |
| Java | JDK 17、Spring Boot 2.7.18、Spring Cloud 2021.0.9、MyBatis-Plus 3.5.1、dynamic-datasource 4.5.0；Maven、OpenFeign、Gateway、Flyway | [backend/pom.xml](../../backend/pom.xml)及子模块 POM；13 个聚合模块 |
| Python | environment.yml 声明 Python 3.11.15、FastAPI 0.136.0、Pydantic 2.13.2、SQLAlchemy 2.0.49、Uvicorn 0.44.0；pandas、AkShare/Tushare 等 | [environment.yml](../../data-server/environment.yml)为 Conda 导出，并非已验证可复现锁；本次未盘点实际安装包版本 |
| 数据与交换 | MySQL、Redis；Java MyBatis/JDBC，Python SQLAlchemy；服务间 HTTP/JSON，采集另有 Python→Java 回调 | [当前架构及数据归属](ARCHITECTURE.md#current)；未核验 MySQL/Redis 服务端版本 |
| 验证工具 | Node 内建 test runner、JUnit/Maven、Python unittest；部分条件 MySQL/Redis 集成及浏览器脚本 | [testing](../standards/testing.md)；存在既有失败/超时记录，不是全量通过 |

## 4. 实际工程与运行概览

```text
frontend/src/
  views/  api/  types/           页面、请求及契约
  components/common/  utils/   公共交互、计算证据及请求生命周期
backend/
  common/                      core 与 service-starter
  data-collection/              api / client / server
  data-analytics/               api / client / server
  invest-research/              api / client / server（P/H及受信S业务入口）
  data-service-client/          Java 到 FastAPI
  gateway-server/               HTTP 网关
data-server/
  main.py  environment.yml
  app/{api,schemas,service,repository,core,tasks,utils}/
contracts/                     三份既有 OpenAPI YAML
docs/
  baseline/  bootstrap/  context/  knowledge/  standards/
```

前端调用网关（配置默认 8080），网关按 analytics/collection/research 前缀转发至 Java 默认 8081/8082/8083；M/A 通过 Feign 调 Python（client 默认 8000），Python 采集完成向 Java 回调。M/A 间还存在 Dataset 元数据及条件性的已发布主数据调用。端口为开发配置默认值，不是已验证部署地址。

运行需既有 Node/npm、JDK/Maven、合适 Python 环境、MySQL/Redis 与对应环境配置；Python lifespan 会 ping Redis，业务查询还依赖数据与其他服务。前端已有 `npm run dev` / `npm run build`；Java 由聚合 Maven 构建、各启动类/打包 JAR 运行；Python ASGI 入口为 `data-server/main.py` 的 app，可由既有 Uvicorn 环境加载 `main:app`，仓库未形成完整部署编排/可复现启动手册。research 的实际启动说明见[其 README](../../backend/invest-research/README.md)，不把其启动等同业务接口可用。

测试入口为 `frontend/tests` 的 `node --test`、`backend` 下 Maven/JUnit 及 `data-server/tests` 的 `python -m unittest`；没有 package test 脚本。构建、外部服务开关及历史验证范围见 [testing](../standards/testing.md)、[BASELINE](../bootstrap/BASELINE.md)和模块 issues。这里只导航；本次未安装依赖、运行全量测试、连接业务库或触发采集。

GitNexus 通过 Docker HTTP MCP 提供动态代码定位和影响分析；已绑定仓库 `exchange-platform`（容器 `/workspace`），操作约定见 [gitnexus](../standards/gitnexus.md)，环境背景见 [CODE_INTELLIGENCE](../bootstrap/CODE_INTELLIGENCE.md)。它不保存业务验收结论，也不能完整识别跨语言 HTTP、动态 Registry、菜单、数据及时点依赖。

<a id="navigation"></a>
## 5. 项目知识导航与唯一维护位置

| 知识 | 实际入口 | 主要职责 |
| --- | --- | --- |
| 正式需求/设计输入 | [M/A existing](../baseline/existing/)、[投资 planned](../baseline/planned/)；有效版本见 §2 | 业务目标、设计与验收要求；Context 不复制全文 |
| 工程基线/已有成果 | [BASELINE](../bootstrap/BASELINE.md)、[REPOSITORY_INVENTORY](../bootstrap/REPOSITORY_INVENTORY.md)、[CODE_INTELLIGENCE](../bootstrap/CODE_INTELLIGENCE.md) | 历史工程核验及环境背景，动态事实须重核 |
| 业务架构 | [BUSINESS](BUSINESS.md) | 六域、子系统、53 模块、业务对象和流程导航 |
| 技术架构 | [ARCHITECTURE](ARCHITECTURE.md) | 当前工程、Java/Python 协作、数据存储及目标技术机制 |
| 依赖与集成 | [DEPENDENCIES](DEPENDENCIES.md) | 使用方方向、必需/可选关系、数据及能力前置条件 |
| 模块实现 | [M 模块知识](../knowledge/modules/M/)、[A 模块知识](../knowledge/modules/A/)、[P模块](../knowledge/modules/P/)、[H模块](../knowledge/modules/H/)、[S模块](../knowledge/modules/S/)、[B模块](../knowledge/modules/B/)；单模块从 BUSINESS 表进入 | 模块实现入口、不变量及限制；各P/H/S/B模块从 BUSINESS 表进入，动态状态看 STATUS |
| 公共能力 | [capabilities/INDEX](../knowledge/capabilities/INDEX.md)、[投资复用映射](../knowledge/capabilities/investment-reuse-map.md)、[复用缺口](../bootstrap/REUSE_GAP_ANALYSIS.md) | 24 项 CAP 的接口/使用条件及 29 投资模块的复用判断 |
| 实际业务流程 | [BUSINESS 流程导航](BUSINESS.md#flows)→模块 §6 / 投资概要 §6 | 已有[日常H流程](../knowledge/workflows/h-daily-account.md)；其他流程查模块/设计，domains暂无文件，不预建空文档 |
| 开发规范 | [standards/INDEX](../standards/INDEX.md)→架构、API、数据库、前端、Java、Python、测试、安全、Git | 具体规则及适用状态；投资业务规则以需求和概要设计为准 |
| 接口及数据契约 | [根 contracts](../../contracts/)、[DataServiceClient](../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java)、[Python schemas](../../data-server/app/schemas/)、各 Java api/Controller | [局部契约](../contracts/)维护已交付P/H/S协议；YAML与路由完整同步性仍需按变更核验 |
| 技术决策 | 当前投资概要 §3/4/12、standards 未决条目 | [decisions](../decisions/)维护已确认范围决定；决定需明确适用域，不将D1范围自动推广H |
| 后续开发管理 | [Development](../development/INDEX.md#startup) | 已有路线、阶段plans、任务、当前状态及问题；详细证据不在本入口重复 |
| 验收证据 | 模块 issues 与 bootstrap 内已有记录；[testing](../standards/testing.md)说明级别 | [acceptance](../acceptance/)已有H阶段证据及必要静态审计度量；记录仅在其明示范围成立 |
| 全局指令与任务流程 | [AGENTS.md](../../AGENTS.md)、[项目 Skills 目录](../../.agents/skills/) | 指令及流程各自归属，不由 Context 编排；现有文件不表示本次建设或验收了新流程体系 |

## 6. 按任务加载知识

PROJECT 提供入口，再按任务选择下表相关行，不要求每次读完四份 Context 或全部源文档。此表只是知识导航，执行步骤由任务及适用 Skills 决定。

| 任务 | 首要知识 | 深入入口 |
| --- | --- | --- |
| 业务模块开发 | BUSINESS 同域/模块、对应需求/概要、模块知识、DEPENDENCIES 对应场景 | 能力目录及相关技术栈规范；投资模块无当前知识时以有效设计为目标 |
| 前端 | BUSINESS 职责、ARCHITECTURE §3、CAP-21～24 | frontend/api 规范；views/api/types、路由和 useAnalysisExecution |
| Java 业务 | ARCHITECTURE §4/7、DEPENDENCIES、模块知识 | java/api/database/architecture 规范及对应 api/client/server |
| Python 计算 | ARCHITECTURE §5/7、CAP-04/06～09 | python/api/security 规范、实际 Pydantic 与 evaluator/reader；历史任务另看时点依赖 |
| 公共能力复用 | capabilities INDEX→专项→投资复用映射，DEPENDENCIES §4/5 | 详细限制/测试与源码；共享调用关系通过 GitNexus 当前图补核 |
| 接口/数据契约变更 | DEPENDENCIES 数据表、ARCHITECTURE 跨语言机制、实际契约 | api/database 规范；生产方与使用方 DTO/模型及历史兼容 |
| 子系统集成 | BUSINESS 流程、DEPENDENCIES 集成边界及必要/可选模块 | 相关模块与公共能力、testing 规范、服务配置和适用设计 |
| 代码审查 | BUSINESS 职责、DEPENDENCIES 影响面、相关 ARCHITECTURE 机制 | 对应规范、当前源码/测试、GitNexus 动态影响；历史通过不能替代本次验证 |

<a id="limitations"></a>
## 7. 全局边界与核验说明

| 主题与证据层 | 对认知/后续工作的影响及主入口 |
| --- | --- |
| M/A 设计状态；已核验 | M 概要自述 review/修订稿，A 概要自述 draft；用作业务划分与设计参考，当前实现仍以源码及测试证据为准 |
| 工程事实；已核验 | Java 聚合 POM 有 13 个 Maven 模块；代码和配置路径以当前仓库为准。历史测试只在其记录的基线、环境和范围成立 |
| 已有业务局限；已核验/待运行核验 | M-04 规则闭环、M 查询追溯、A 视图消费及当前态数据限制有缺口；详细证据在模块知识和 issues，不据 M/A 已有代码声称全部完成 |
| 投资关键前置条件；目标/待核验 | 历史成员/水位、09:15 生效、不可变制品、统一 Runner、隔离运行、账务及投资绩效须按设计建设和验证；见 [DEPENDENCIES 前置条件](DEPENDENCIES.md#prerequisites)和[复用差距](../bootstrap/REUSE_GAP_ANALYSIS.md) |
| 详细技术契约；后续设计 | 投资模块的接口、物理表、部署与安全验收细节按各自设计和契约明确；概要设计定义目标机制，不代表这些机制当前已实现 |
| GitNexus；持续核验 | GitNexus 辅助定位符号、流程和代码影响；跨语言调用、动态配置、数据语义及数据库关系仍须结合源码、设计和运行证据核验 |
| 验证边界；历史局部已验证/当前待核验 | [M 元数据/读取记录](../knowledge/modules/M/03-02-issues.md)、[A 分析记录](../knowledge/modules/A/03-05-issues.md)、[A 隔离 MySQL/Redis 记录](../knowledge/modules/A/03-06-issues.md)保留通过、错误及超时；未验收生产配置、真实行情覆盖、整条采集/投资链及自定义沙箱 |

四份 Context 只在总体业务/技术架构、范围或重要依赖实际变化时更新。详细实现归 modules，能力使用归 capabilities，规则归 standards，业务目标归 baseline；后续 development 承接高频状态。Context 不保存每日进度、完整符号图或临时问题修复过程。
