# exchange-platform 项目上下文入口

定位：新窗口的项目总体认知与按需知识导航；适用于项目六域及 Vue/Java/Python 工程。核验代码基线：`master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。最后核验：2026-12-16（Asia/Shanghai）。状态：Context 已形成，现状经代表源码/配置及 GitNexus 交叉核验；不构成功能验收或运行环境证明。

## 1. 项目身份及范围

**exchange-platform 是个人辅助交易平台**，服务于市场数据采集、观察分析、投资组合研究、策略研究、历史回测及持续模拟投资。目标是将数据、计算、投资意图与实际模拟资产事实连成可追溯的业务体系；各模块仍保留独立业务场景，不要求所有功能经过同一完整流程。

| 域 | 业务范围 | 认知边界 |
|---|---|---|
| M 数据采集与管理 | 数据配置、采集执行、结果资产、查询追溯 | 有实际业务与数据基础；清洗规则及追溯有缺口 |
| A 数据应用与分析 | 标的/指标、市场详情、条件计算、规则标签、原结果及依据 | 有实际实现和局部验证；不是全模块闭环验收 |
| P 资产组合管理 | 投资约束、构建目标、调仓、组合分析 | 已确认目标设计 |
| S 投资策略管理 | 策略身份、逻辑、实现/版本、运行/决策 | 已确认目标设计 |
| B 回测管理 | 原策略版本历史执行、隔离核算、原结果分析 | 已确认目标设计 |
| H 模拟账户与持仓管理 | 资金、模拟交易/公司行为、持仓、估值/账户分析 | 已确认目标设计 |

正式需求共 **17 子系统、54 模块**（M 9、A 15、P 8、S 8、B 6、H 8）。模块名称、职责、对象及流程统一见 [BUSINESS](BUSINESS.md#modules)，依赖条件见 [DEPENDENCIES](DEPENDENCIES.md)，不在本入口维护模块开发状态。

投资目标本期以股票和现金核算，指数用于范围/择时/基准，历史回测以日线级为基础；全部账户为模拟账户。手工研究组合可无策略和账户，手工模拟交易可无组合和策略。券商实盘、独立风险管理、参数优化、自由策略编排、Notebook/在线策略编辑、多文件策略包等不在本期范围。完整边界见 [BUSINESS](BUSINESS.md#boundaries) 及投资需求 §4。

<a id="evidence"></a>
## 2. 依据、版本及证据读法

| 标识 | 含义 |
|---|---|
| 已核验实现 | 当前源码/配置能定位相应逻辑；不代表接口联通或业务通过 |
| 已验证能力 | 有明确测试/运行证据，结论只覆盖对应提交、场景和环境 |
| 已确认设计 | 状态为需求/技术设计基线的目标要求，不表示已有代码 |
| 待核验 | 有描述或实现基础，但缺实际覆盖、联调/运行或充分源码证据 |
| 待确认 | 设计副本冲突、重大选型/精度/边界需决策，不能自动当成已确定事实 |

依赖文档分别使用“代码已核验/运行已验证/设计已确定/待核验/待确认”，与上述等级对应。本次新证据是配置/源码交叉核对、MCP 实际调用及文档检查；业务测试仅引用已有记录，不将本次文档验证写成业务验证。

| 有效输入 | 版本 / 使用方式 |
|---|---|
| [M 需求 V1.5][需M] / [概要 V1.10][设M] | 概要内标记 V1.10-review、修订稿；需求 §8.3 维护 9 模块划分，未完成设计不升级为现有能力 |
| [A 需求 V1.1][需A] / [概要 V1.3][设A] | 概要为 V1.3-draft、草案待评审，实现声明提交是 23dd589，早于本次基线；当前代码补证 |
| [投资需求 V1.0][投需] / [技术设计 V1.0][投技] | 实际名称为“投资研究与管理”，状态为需求基线/技术设计基线；四域、11 子系统、30 模块为目标 |
| [bootstrap 基线](../bootstrap/BASELINE.md) / [工程清单](../bootstrap/REPOSITORY_INVENTORY.md) | 核验 0160f54，属于历史工程记录，旧工作区/测试计数/版本状态不能覆盖当前 |
| [模块知识](BUSINESS.md#modules) / [公共能力](../knowledge/capabilities/INDEX.md) / [规范](../standards/INDEX.md) | 大部分已按当前 c2b3c62 基线核验；具体场景仍看原证据与限制 |
| GitNexus exchange-platform | 本次索引与 HEAD 一致；见第 5 节，图谱不是运行证据 |

baseline 中六份输入与中文资料副本已比对：五份一致，**M 概要同版本副本不一致**，baseline 仍有“一期概要设计”措辞，中文副本改为“数据采集与管理”等表述。本 Context 按 baseline 路径引用并以需求模块表/实际代码交叉核验；不判定中文副本自动取代基线。长期权威维护源待确认。A 概要 §1.3 仍引用旧 V1.2 接口/数据库分册，实际已有 V1.3，入口见第 6 节；未因此修改上游文档。

<a id="stack"></a>
## 3. 实际技术栈概览

| 部分 | 配置可核验版本与机制 | 来源 |
|---|---|---|
| 前端 | Vue 3.3.13、TypeScript 5.0.4、Vite 4.3.9、Element Plus 2.3.3；Pinia 2.0.34、Vue Router 4.1.6、Axios 1.3.5、ECharts 5.4.2 | [package.json](../../frontend/package.json) 的精确值/范围与 [package-lock](../../frontend/package-lock.json) 的解析版本；Node≥16/npm≥7 是声明下限 |
| Java | Java 17、Spring Boot 2.7.18、Spring Cloud 2021.0.9、MyBatis-Plus 3.5.1、dynamic-datasource 4.5.0；Maven/OpenFeign/Gateway/Flyway | [聚合 POM](../../backend/pom.xml) 与子模块 POM；13 个 Maven 模块、4 个启动服务（含本次新增工程骨架） |
| Python | Conda 清单声明 Python 3.11.15、FastAPI 0.136.0、Pydantic 2.13.2、SQLAlchemy 2.0.49、pandas 3.0.2；使用 AkShare/Tushare、异步 SQLAlchemy 和 Redis | [environment.yml](../../data-server/environment.yml)、[main.py](../../data-server/main.py)、core/service/tasks；清单不是已验证干净安装锁文件 |
| 数据存储 | MySQL 业务与来源数据，Flyway 迁移；Redis 临时分析/服务依赖 | 两 Java server POM/资源及 [Python db](../../data-server/app/core/db.py)；不声明未核验的运行库版本 |
| 协作与验证工具 | HTTP/JSON、Java Feign/模块 client、Python 回调；Node 测试、JUnit/Maven、unittest；Docker HTTP MCP GitNexus | [ARCHITECTURE](ARCHITECTURE.md#interop)、[testing 规范](../standards/testing.md) |

Python 表中的版本是环境文件声明，不能等同当前安装值；前期工程核验已经记录 pandas/SQLAlchemy/AkShare 运行包与清单不同、Redis/aiomysql 声明缺口。详细差异见 [工程清单](../bootstrap/REPOSITORY_INVENTORY.md)，此轮未安装依赖或重验整个运行环境。

## 4. 实际工程与知识布局

```text
frontend/                         Vue 应用
  src/views/                      M/A 页面
  src/components/common/          选择、表达式、工作区、证据、图表
  src/api/  src/types/  src/utils/ API、交换结构、执行状态等公共逻辑
backend/                          Maven 聚合工程
  common/                         common-core / common-service-starter
  data-collection/                 api / client / server
  data-analytics/                  api / client / server
  invest-research/                 api / client / server（工程骨架）
  data-service-client/            Java→Python Feign / DTO
  gateway-server/                 API 网关
data-server/                      FastAPI 数据与计算服务
  main.py  app/api/  app/schemas/  启动、路由与模型
  app/service/  app/repository/    编排/计算、数据访问
  app/core/  app/tasks/  app/utils/ 连接/注册、采集流水线、计算工具
contracts/                        OpenAPI 骨架资料
docs/
  baseline/existing/ planned/      需求/设计输入
  bootstrap/                      历史工程/环境核验
  knowledge/modules/M/ A/ P/      M/A模块知识及专项问题/候选能力，P-01研究主档增量
  knowledge/capabilities/          能力目录、4 类专项及投资复用映射
  standards/                      正式规范索引及各技术规则
  context/                        本项目总体认知（四文件）
  文档/                           原有设计/修订/实施/分析资料
AGENTS.md                         现有全局指令
```

`docs/knowledge/workflows/`尚无独立有效文件，流程按模块及BUSINESS导航。2026-12-18后Development已有正式入口/路线/任务及项目Skills；2026-12-19新增P-01模块知识，S/B/H仍无实现知识。实时任务只按CURRENT，不从目录存在推断完成。

2026-12-18 工程增量：新增 [invest-research](../../backend/invest-research/README.md) 三模块骨架及启动入口；网关预留 `/api/v1/research/**` → 8083，业务功能尚未实现。初始化及构建证据见 [TASK-COM-001](../development/tasks/common/TASK-COM-001.md)。上述 2026-12-16 总体业务核验边界保持有效，新增工程不代表投资模块完成。

2026-12-19实现增量：[P-01研究主档](../knowledge/modules/P/P-01.md)在现有invest-research/MySQL/Flyway中提供主档API和`/portfolio`页面，复用analytics-client验证可选发布指数。仅研究模式，无S/H/配置目标版本；[契约](../contracts/portfolio-master.md)、[隔离真实验证](../acceptance/TASK-P-01-001.md)及最新状态见Development，不外推为全投资域完成。

2026-12-19 D1-G2增量：[P-02当前范围及静态约束](../knowledge/modules/P/P-02.md)提供候选/排除、配置及来源证据；CAP-03新增严格投资范围api/client和Python实际行业层级校验，旧A接口兼容。指标准入、权重及不可变目标仍待后续任务，验证见对应任务证据。

## 5. 运行及开发环境概览

前端开发由 Vite 将 /api 代理至网关，网关按 analytics/collection 路由到两个 Java 服务；Java 内部通过 client/Feign 调采集元数据和 Python，Python 采集完成回调 Java。具体职责/图见 [ARCHITECTURE](ARCHITECTURE.md#current)。

必要环境包括 Node/npm、JDK17/Maven、匹配 Python 环境、MySQL、Redis及所用数据源访问条件。Python 完整启动会连接 Redis，数据库与服务配置有运行覆盖值，此处不摘录凭据。Java 启动类在各 server 的 src/main/java，Python 启动入口为 data-server/main.py（Uvicorn 的 main:app），前端命令在 package scripts。现有 [backend README](../../backend/README.md)、[data-server README](../../data-server/README.md) 只提供早期简述，不构成完整可复现启动教程；环境定位优先看 [工程清单](../bootstrap/REPOSITORY_INVENTORY.md) 和实际配置。

| 开发/验证入口 | 用途与证据边界 |
|---|---|
| frontend：`npm run dev` / `npm run build` | Vite 开发/构建；未配置 npm test 脚本，构建不代替类型/业务验证 |
| frontend/tests：`node --test <相关 .test.cjs>` | 已有脚本测试；browser 脚本另需 Chrome/Vite/模拟接口 |
| backend：Maven package/test（按范围） | JUnit；部分调用 Python，MySQL/Redis 条件集成默认可跳过，需显式隔离环境 |
| data-server/tests：`python -m unittest ...` | 用匹配解释器按范围运行；部分 HTTP/service 曾超时未完成，不能据测试文件存在报通过 |
| [验证记录](../bootstrap/REUSE_GAP_ANALYSIS.md#validation) / [testing](../standards/testing.md) | 前期数值/SQLite 等局部通过、旧测试失配/未完成项及正式验证要求 |

GitNexus 通过 **Docker 内 HTTP MCP** 提供动态定位、上下文、trace/impact/detect_changes；仓库绑定 `exchange-platform`（容器 /workspace）。本次 list/context 与 wrapper status 一致：索引提交 c2b3c62、status=up-to-date、contentDrift=current、runnerIdentity=current；未重建。索引时间 2026-12-15T10:50:25.698Z。它不保存本地 docs 完整知识，也不能完整识别 HTTP/DI/动态注册/数据语义关系；后续新基线须复查，而非沿用本次“新鲜”结论。环境与单写入器说明见 [CODE_INTELLIGENCE](../bootstrap/CODE_INTELLIGENCE.md)，操作指令以现有 [AGENTS](../../AGENTS.md) 为准。

<a id="navigation"></a>
## 6. 知识归属与有效导航

| 主题 | 主要维护位置 / 实际入口 |
|---|---|
| 项目身份、总体范围、加载导航 | 本文件；总体业务 [BUSINESS](BUSINESS.md)，实际技术 [ARCHITECTURE](ARCHITECTURE.md)，依赖 [DEPENDENCIES](DEPENDENCIES.md) |
| 详细需求与目标设计 | 六份 baseline 输入，见第 2 节；具体模块在 [BUSINESS](BUSINESS.md#modules) 定位需求章节及 FR 编号 |
| 工程及初始化 | [BASELINE](../bootstrap/BASELINE.md)、[REPOSITORY_INVENTORY](../bootstrap/REPOSITORY_INVENTORY.md)、[CODE_INTELLIGENCE](../bootstrap/CODE_INTELLIGENCE.md)，保留原日期/提交含义 |
| 业务域/模块实现 | [M 知识](../knowledge/modules/M/)、[A 知识](../knowledge/modules/A/)、[P-01知识](../knowledge/modules/P/P-01.md)；逐模块有效文件由 [BUSINESS](BUSINESS.md#modules) 索引，域级独立文档尚缺 |
| 公共能力及复用 | [能力 INDEX](../knowledge/capabilities/INDEX.md)、[投资 30 模块映射](../knowledge/capabilities/investment-reuse-map.md)、[REUSE_GAP_ANALYSIS](../bootstrap/REUSE_GAP_ANALYSIS.md) |
| 业务流程 | 已有模块 §6 与 [BUSINESS 流程索引](BUSINESS.md#flows)；目标投资需求 §11/技术设计 §5/10～13；独立 workflows 尚无有效文件 |
| 开发规范 | [standards/INDEX](../standards/INDEX.md)，按 frontend/java/python/api/database/architecture/testing/security/git 分责 |
| 当前接口与数据契约 | [两域 API/client/server](../../backend/)、[DataServiceClient](../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java)、[Pydantic schemas](../../data-server/app/schemas/)、[前端 types](../../frontend/src/types/)；图谱辅助，源码为现状证据 |
| 设计接口/数据库分册 | [M 接口 V1.9](../文档/数据采集与管理/v2_概设/数据采集与管理接口设计_V1.9.md)、[M 数据库 V1.9](../文档/数据采集与管理/v2_概设/数据采集与管理数据库设计_V1.9.md)、[A 接口 V1.3](../文档/数据应用与分析/数据应用与分析接口设计说明_V1.3.md)、[A 数据库 V1.3](../文档/数据应用与分析/数据应用与分析数据库设计说明_V1.3.md)；设计分册不证明运行 schema 或所有接口已同步 |
| OpenAPI | [contracts](../../contracts/) 中 biz-service/data-service/system-service 三份骨架，不能代替当前完整契约 |
| 修订/技术决策依据 | 投资技术设计各节、[A 修订说明](../文档/数据应用与分析/数据应用与分析文档修订说明_2026-12-12.md)、[统一时间实施](../文档/功能实施文档/02_截至时间与统一指标取数.md)、[Dataset 职责调整](../文档/功能实施文档/平台统一Dataset读取_初版实施后职责调整_Codex实施说明_超精简版.md)；尚无独立 ADR/技术决策索引，不把任意历史提案当生效决策 |
| 开发路线、当前任务、遗留问题 | [Development](../development/INDEX.md)、[CURRENT](../development/CURRENT.md)、[STATUS](../development/STATUS.md)、[ISSUES](../development/ISSUES.md)；Context不另建动态任务台账 |
| 全局指令与执行流程 | 现有 [AGENTS.md](../../AGENTS.md) 与会话可用 Skills；Context 不承担指令或流程编排，未提前建设新项目 Skills |

<a id="loading"></a>
## 7. 按任务加载知识

此表是知识选择导航，执行流程由 AGENTS/Skills 承担，不要求每个窗口通读全部设计/模块/代码。

| 任务类型 | 首选认知入口 | 按需深入 |
|---|---|---|
| 业务模块开发 | BUSINESS 域/模块、DEPENDENCIES 对应场景 | 需求 FR、对应模块知识或投资复用映射、相关技术设计；standards architecture+对应技术栈 |
| 前端页面/交互 | ARCHITECTURE 前端、CAP-02、模块知识 | frontend/api 规范；相关 API/类型/组件与执行状态 |
| Java 业务开发 | ARCHITECTURE Java/数据、DEPENDENCIES | 模块实现/契约；java/api/database 规范与实际 Service/Mapper |
| Python 计算/数据读取 | ARCHITECTURE Python/跨语言、CAP-04/05/06/12 | python/api/security 规范；schemas、受控 reader/内核及时间/单位边界 |
| 公共能力复用 | DEPENDENCIES §5、能力 INDEX/投资映射 | 能力专项条件、当前调用方、architecture 与对应代码/测试 |
| 接口/数据契约变更 | ARCHITECTURE §7/10、DEPENDENCIES 数据关系 | api/database/java/python/frontend 规范；Feign/Pydantic/TS/路由与正式契约 |
| 子系统集成/路线研究 | BUSINESS 独立场景、DEPENDENCIES 业务边/前置 | 投资设计对应节、能力限制与未决选型；不从全部模块总表推导强制开发顺序 |
| 代码审查 | PROJECT 证据边界、BUSINESS 职责、DEPENDENCIES 受影响场景 | 相关规范、模块知识、实际 diff/GitNexus 动态影响及真实验证证据 |

例如 A-10 可从 BUSINESS 找需求 FR-10/实现知识，再读 CAP-05/07/08 和 ARCHITECTURE 统一分析链；P-03 可找 FR-P-03、技术设计 §10/复用映射，再判断 P-02 必要、S-07 策略模式可选、H 实际账户场景条件。其余模块同样按表定位。

<a id="limits"></a>
## 8. 全局限制、未决事项及维护边界

- **历史数据与版本：待核验。** 当前 Dataset/成分多为当前态；已有 asOf、披露可见性和局部版本不是完整历史复现保证。投资数据覆盖、预热、退市/公司行为及原版本可加载条件见 [DEPENDENCIES 前置能力](DEPENDENCIES.md#prerequisites)。
- **投资目标落地：待确认/待建设。** server 归属、队列/制品、隔离部署、任务/账本存储、事务接口、费用/取价/舍入细则未定；已确认的分层/隔离原则不等于已完成部署方案。未决条目统一见 [standards INDEX §8](../standards/INDEX.md) 与投资技术设计 §17.3。
- **已有功能边界：有明确差距。** M-04 规则主档/版本未成闭环、M 查询追溯/回调冻结有缺口；A 场景/视图消费、部分提醒/标签和测试契约有局限。问题事实归 [M 03-01](../knowledge/modules/M/03-01-issues.md)/[03-02](../knowledge/modules/M/03-02-issues.md)/[03-03](../knowledge/modules/M/03-03-issues.md)、[A 03-04](../knowledge/modules/A/03-04-issues.md)/[03-05](../knowledge/modules/A/03-05-issues.md)/[03-06](../knowledge/modules/A/03-06-issues.md)；本次不修复。
- **设计及知识来源：待确认。** M/A 概要 review/draft 状态及 M 同版本副本差异、baseline 与中文资料的长期维护源需要确认；此处采用实际“投资研究与管理”输入，不虚构同名替代文件。A 旧分册引用以第 6 节导航补充。
- **环境与验收：待核验。** 未验证实际 schema/Flyway、数据源/Redis/HTTP 联通、服务启动、容量及完整端到端；Python 环境声明存在差异，部分历史测试失配/超时不可当通过。公共前端鉴权头及 SQL 绑定不证明完整认证授权。
- **知识交接：待确认。** 根 .gitignore 忽略 docs；Context 及大量基线/知识/规范仅在工作区，普通克隆和 git status 不提供完整交接。GitNexus 也不替代持久文档；后续须明确受控跟踪或备份策略。本次保留忽略规则，未暂存/提交。
- **维护归属：** 项目总体范围、业务架构、实际技术或依赖实际变化才更新对应 Context；详细实现、能力用法、规范、任务状态分别由 knowledge/standards/后续 development 维护。这里不维护每日进度、任务过程、完整调用图或临时测试报告。

[需M]: ../baseline/existing/数据采集与管理需求规格说明V1.5.md
[设M]: ../baseline/existing/数据采集与管理概要设计_V1.10.md
[需A]: ../baseline/existing/数据应用与分析需求规格说明书_V1.1.md
[设A]: ../baseline/existing/数据应用与分析概要设计说明_V1.3.md
[投需]: ../baseline/planned/投资研究与管理需求规格说明书_V1.0.md
[投技]: ../baseline/planned/投资研究与管理技术设计说明书_V1.0.md



2026-12-19 D1-G4增量：[P-03手工预览/确认](../knowledge/modules/P/P-03.md)真实消费Python纯权重和实际SW1行业，research原子持久化不可变配置/目标及当前引用。当前/历史完整目标查看留G5，模块与D1均未完成，验证见[G4证据](../acceptance/TASK-P-03-002.md)。
