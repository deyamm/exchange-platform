# 项目技术架构上下文

定位：当前工程、执行机制及目标技术架构认知；适用于跨工程定位、复用及集成。核验基线：`master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。最后核验：2026-12-16（Asia/Shanghai）。状态：已完成静态源码/配置/图谱交叉核验；运行证据另见第 10 节。

依据：[工程清单](../bootstrap/REPOSITORY_INVENTORY.md)、[公共能力索引](../knowledge/capabilities/INDEX.md)、M/A 模块知识、当前工程配置、[投资技术设计 V1.0][投技]及[规范索引](../standards/INDEX.md)。本文件说明实际机制和目标差异，规范及约束由 standards 维护。

<a id="current"></a>
## 1. 当前总体技术架构

当前有一个 Vue 应用、三个 Java 可启动服务（网关/采集/分析）及一个 Python 数据服务。Java 的十个 Maven 模块并非十个部署服务。业务域与物理服务不是一一对应关系。

```mermaid
flowchart LR
  UI["Vue 前端"] -->|"HTTP /api；开发期 Vite 代理"| GW["Spring Cloud Gateway"]
  GW -->|"collection 路由"| M["Java data-collection-server"]
  GW -->|"analytics 路由"| A["Java data-analytics-server"]
  A -->|"Dataset 元数据 HTTP"| M
  M -->|"Feign 采集任务/模板"| PY["Python FastAPI data-server"]
  A -->|"Feign 行读取/市场详情/统一分析"| PY
  PY -->|"采集终态 HTTP 回调"| M
  M --> MSQL[("采集配置/执行/资产目录 MySQL")]
  A --> ASQL[("分析配置/主数据/保存结果 MySQL")]
  A --> R[("Redis 临时分析结果")]
  PY --> R
  PY --> SRC[("基础/行情/财务数据 MySQL")]
  PY --> EXT["外部数据源 AkShare / Tushare 等"]
```

图示是已核验调用与存储角色，不承诺数据库各自独立部署。Python 启动连接 Redis，Java 分析缓存也使用 Redis；图示不表示两者缓存键空间相同。数据源端点、数据库实例和凭据运行值未验证，不在此记录。实际代理/路由依据为 [Vite 配置](../../frontend/vite.config.ts)、[网关配置](../../backend/gateway-server/src/main/resources/application.yml)；跨语言依据见第 7 节。

<a id="projects"></a>
## 2. 实际工程组成

| 工程/服务 | 实际目录 | 技术栈及职责 | 主要依赖与详细入口 |
|---|---|---|---|
| 前端 | [frontend](../../frontend/) | Vue/TS/Vite，业务页面、组件、API/类型及交互状态 | Element Plus、Pinia、Vue Router、Axios、ECharts；[package](../../frontend/package.json)/[锁文件](../../frontend/package-lock.json) |
| Java 公共模块 | [backend/common](../../backend/common/) | common-core 的响应/分页/异常/枚举；common-service-starter 的 Web/MyBatis/请求上下文 | Spring Boot/MyBatis-Plus；[CAP-01](../knowledge/capabilities/engineering-and-frontend.md#cap-01) |
| 采集服务及契约 | [backend/data-collection](../../backend/data-collection/) | api / client / server，配置、执行、回调、数据资产目录 | MySQL/Flyway、Python；[M-01](../knowledge/modules/M/M-01.md)、[M-06](../knowledge/modules/M/M-06.md) |
| 分析服务及契约 | [backend/data-analytics](../../backend/data-analytics/) | api / client / server，配置、主数据、计划、分析结果、规则/标签 | 采集元数据、MySQL/Flyway、Redis、Python；[A-10](../knowledge/modules/A/A-10.md) |
| Python 调用客户端 | [backend/data-service-client](../../backend/data-service-client/) | OpenFeign 与 DTO，内部 Java→Python 契约 | [DataServiceClient][feign] |
| API 网关 | [backend/gateway-server](../../backend/gateway-server/) | Spring Cloud Gateway，analytics/collection 前缀路由 | 两个业务 Java 服务；[配置](../../backend/gateway-server/src/main/resources/application.yml) |
| Python 数据服务 | [data-server](../../data-server/) | FastAPI/Pydantic、SQLAlchemy/pandas，采集、数据读取、市场详情、分析求值 | Redis、MySQL、外部数据源；[main.py](../../data-server/main.py)/[environment.yml](../../data-server/environment.yml) |
| 契约资料 | [contracts](../../contracts/) | 三份 OpenAPI YAML 骨架，辅助导航 | 不能替代 Controller/Feign/Pydantic/TS 当前字段核对 |

版本概览统一在 [PROJECT](PROJECT.md#stack)。当前没有与 P/S/B/H 一一对应的实际工程；未来 server 归属、队列、制品及存储选型仍待确认，不将设计组件名变成代码路径。

<a id="frontend"></a>
## 3. 前端技术架构

页面主要位于 `src/views/collectionconfig`、`collectionexecute`、`collectionMonitor`、`appconfig` 和 `appdisplay`；具体入口由模块知识维护。静态与可选动态路由在 [router](../../frontend/src/router/) 组织，页面/菜单以 [route.ts](../../frontend/src/router/route.ts) 和 [themeConfig](../../frontend/src/stores/themeConfig.ts) 交叉核对。页面文件存在不等于静态路由可达，A-01/A-04 和 M-09 已有相关差异记录。

[API 目录](../../frontend/src/api/) 按业务组织请求，[types](../../frontend/src/types/) 维护交换结构；[http.ts](../../frontend/src/utils/http.ts) 解包 Java ApiResponse（code=0），兼容裸内部结果，添加请求追踪标识。鉴权头/登录模板不能证明完整后端鉴权或通用幂等已经实现。

[common 组件](../../frontend/src/components/common/) 提供范围/标的/指标选择、时间表达式和条件编辑、分析工作区/证据/历史控件及 TargetEcharts。Pinia 承担应用配置/布局等状态；业务执行由 [useAnalysisExecution](../../frontend/src/utils/useAnalysisExecution.ts) 管理请求序号和 committed 上下文，使编辑中的草稿不覆盖原执行展示。分析翻页、排序及历史恢复使用原结果，不能以当前草稿元数据重画旧结果。代表页面为 [条件筛选](../../frontend/src/views/appconfig/filtering/filtering.vue)；组件适用条件见 [CAP-02](../knowledge/capabilities/engineering-and-frontend.md#cap-02)。

A-01 场景和 A-04 ViewConfig 尚非全局动态页面引擎；组件也不能替代后端数据、单位和能力校验。编码规则引用 [frontend](../standards/frontend.md) 与 [api](../standards/api.md)。

<a id="java"></a>
## 4. Java 技术架构

[聚合 POM](../../backend/pom.xml) 管理十个模块。collection/analytics 通过 api 定义请求/响应、client 暴露模块调用契约、server 承担 Controller/Service/Mapper 与 Flyway。实际同时存在 Service+Impl、直接 Service、record/Lombok/普通类等写法，不能把规范推荐形态视为全仓库现状。

Controller 处理 HTTP 绑定并返回公共响应，业务 Service 组织配置、范围、执行与状态；MyBatis-Plus/Mapper 持久化，存在动态数据源与受控 DDL 的采集场景。公共 starter 提供异常处理、请求上下文、分页及审计字段机制。部分历史校验/事务/引用保护不完整，`@Transactional` 存在不证明所有调用有效，也不覆盖 MySQL↔Redis↔Python 的分布式事务。

代表入口：

- [ExecutionServiceImpl][execute]：创建采集运行及快照，下发 Python，接收回调、归集摘要/留痕、关联 Dataset。
- [MetricValueQueryServiceImpl][metricquery] / [MetricAnalysisService][javaplan]：解析指标和可信 Dataset，编译统一时间计划、分批调用、核验响应身份和完整性。
- [ScreeningServiceImpl][screening]：范围展开、消费求值、TRUE 命中/排序、缓存/保存；排行和对比使用相同底层分析口径。
- [support 目录](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/)：范围、缓存、快照、参数 Codec 和独立事务提交等。规则/标签通过专用 Writer 复核版本后提交；具体边界见 [A-05](../knowledge/modules/A/A-05.md)、[A-06](../knowledge/modules/A/A-06.md)。

当前 M 模板/类型版本、采集快照和 A 规则版本是各自局部机制；没有通用不可变投资业务版本/代码制品库。规则详见 [java](../standards/java.md)、[database](../standards/database.md)。

<a id="python"></a>
## 5. Python 技术架构

[main.py](../../data-server/main.py) 创建 FastAPI，lifespan 连接并 ping Redis、配置日志、register_all_tasks；完整启动有外部依赖。[路由](../../data-server/app/api/) 以 /api/v1 组织采集及分析入口，统一分析路由实际在 [metric_analysis_api.py][pyroute]，不是按 Java 包名推断的路径。

`app/schemas` 定义 Pydantic 模型，`service/analytics` 提供市场/股票/指数、Dataset reader 及时间分析；`repository` 访问基础、交易、财务数据；`core` 管理配置、连接、provider/Registry；`tasks` 中的采集任务及 pipeline 承担采集、标准化、清洗与写入，`utils` 提供局部计算工具。

- [Registry](../../data-server/app/core/registry.py) 按键登记模板及 handler；启动注册的是当前代码，不是历史实现制品加载。
- [collection_api](../../data-server/app/api/v1/collection/collection_api.py) 使用 FastAPI BackgroundTasks，立即返回 RUNNING；[TaskRunService](../../data-server/app/service/collection/task_run_service.py) 捕获执行异常、构造 FAILED 并调用 Spring 回调。受理不代表持久任务入队或回调可靠送达。
- [MetricAnalysisService][pyanalysis] 校验计划、读取有界历史行并组织证据；[ExpressionEvaluator][evaluator] 为与数据库/启动分离的求值内核，使用 Decimal、有限表达式、显式时间及 TRUE/FALSE/UNKNOWN。
- [indicator/performance 工具](../../data-server/app/utils/) 提供详情技术指标与价格表现，部分使用 float/展示百分数/简化假设，含风险/alpha/beta 占位，非账户绩效内核。

现有采集清洗功能不等于 M-04 清洗规则主档/版本已建成。Python 没有被核验为策略运行器、安全沙箱、持久投资任务平台或统一账务服务。具体边界见 [python](../standards/python.md) 及 [CAP-05～07/12](../knowledge/capabilities/metric-temporal-screening.md)。

<a id="storage"></a>
## 6. 数据及存储架构

| 数据角色 | 当前归属与访问方式 | 限制及详细入口 |
|---|---|---|
| 采集配置、模板/字段版本、运行/快照、摘要、Dataset 目录 | collection Java MyBatis-Plus/Flyway；V1～V31 | 脚本存在不证明运行库已迁移；[M-07](../knowledge/modules/M/M-07.md) |
| 应用配置、主数据来源/发布数据、规则、标签/消息、保存结果 | analytics Java Mapper/Flyway；V1～V6 | app_result 保存 V2 原请求/结果/执行/视图 JSON；非投资任务账本；[A-13](../knowledge/modules/A/A-13.md) |
| 临时分析结果 | Java Redis，保存同次执行元数据、结果行与排序索引 | 默认 TTL 1800 秒、分析页上限 200；无用户维度，不是持久历史；[CAP-08](../knowledge/capabilities/execution-version-result.md#cap-08) |
| 基础/交易/财务业务数据 | Python SQLAlchemy 异步连接与受控查询；采集 pipeline 写入 | [core/db.py](../../data-server/app/core/db.py) 提供分类引擎；物理库内容和数据覆盖未核验 |
| Dataset 标准行 | Java 取采集元数据并可信绑定，经 Feign 调 Python DatasetReadService | 单页≤2000，无 total/跨页一致快照保证；[CAP-04](../knowledge/capabilities/identity-and-dataset.md#cap-04) |
| 统一指标历史输入 | Java 计划中的 bindings/readRange/calendar；Python 独立 history_sql 读链 | 与标准行 reader 共用元数据基础，**不调用 DatasetReadService**；[CAP-05](../knowledge/capabilities/metric-temporal-screening.md#cap-05) |

Dataset 稳定编码对应当前逻辑资产，当前配置约束为一任务配置一 Dataset、一 Dataset 一正式物理表；其类型版本关联、APPEND/UPSERT 和运行快照不形成历史内容版本。主数据当前发布与当前成分接口不能恢复所有历史成员。分析时点过滤已具备部分可见性能力，但不证明财务修订、退市样本、公司行为及原输入都能完整重放。

跨工程的元数据归属与只读消费不等于允许绕过业务 API 直接改另域配置表；规范见 [ARCH-003](../standards/architecture.md#arch-003)、[database](../standards/database.md)。

<a id="interop"></a>
## 7. 跨语言协作：当前机制

| 场景 | 发起方 → 提供方及交换内容 | 完成/失败/落库边界 |
|---|---|---|
| 模板同步 | Java collection → [DataServiceClient][feign] → Python Registry 目录 | 同步当前模板元信息并生成 Java 版本；不固化 handler 代码 |
| 采集执行 | Java [ExecutionServiceImpl][execute] → executeTaskRunByServer → Python /api/v1/collection-task/task-runs/execute | 请求含 runId、版本、参数、映射与 execution_context；返回 RUNNING 后后台处理，Python → [SpringClient](../../data-server/app/client/spring_client.py) 回调，Java 归集状态/摘要/资产 |
| 标准行/最新值 | Java 可信元数据适配 → Feign Dataset 请求 → [DatasetReadService](../../data-server/app/service/analytics/dataset_read_service.py) | 逻辑字段映射成内部受信物理绑定，SQL 值参数化；普通行与统一历史计算分开 |
| 市场与详情 | Java analytics → Feign → Python Market/Stock/Index 服务 | 组织市场/详情响应，保留各自展示口径，非统一表达式全部消费者 |
| 时间分析 | Java [MetricAnalysisService][javaplan] → evaluateMetricAnalysis → [Python 路由][pyroute] /api/v1/data-analytics/metric-analysis/evaluate | schemaVersion=2 计划带 executionId、planHash、bindings、readRange/calendar；Python 返回完整性、数值/三态/证据，Java 校验并筛选排序、缓存/可选保存 |

Java DTO/Map 与 Python Pydantic camelCase 别名、TS 类型共同构成实际交换依据。统一分析数值是规范化十进制字符串，时间为 Asia/Shanghai 本地无偏移时间，schemaVersion 与计算算法版本是不同维度。ValueError → HTTP 422/detail，执行超时 → 504/detail；Java 侧的错误适配须按实际契约核查，不能假定所有 Python API 都用 ApiResponse 或错误已统一。

本次 GitNexus trace 核对了 Java 两条链：MetricValueQueryServiceImpl.evaluate → MetricAnalysisService.evaluate → DataServiceClient.evaluateMetricAnalysis，以及 ExecutionServiceImpl.executeTaskRun → DataServiceClient.executeTaskRunByServer。HTTP 路径、路由前缀、Pydantic 模型、动态注册和回调用源码补证；这不是跨服务运行测试。

采集回调幂等、attempt、可靠恢复和配置冻结有局限；Java 事务不覆盖 Python 物理写入。规则/标签的版本复核属于另一业务提交语义。各契约及改动约束见 [api](../standards/api.md)，不把采集协议推广为通用投资执行协议。

<a id="mechanisms"></a>
## 8. 已有关键机制及公共能力导航

| 机制 / 解决的问题 | 参与工程与执行方式 / 已核验入口 | 适用限制与详细知识 |
|---|---|---|
| 身份/范围解析 | analytics MarketTargetService，发布主数据与当前 BOARD/INDEX/WATCH_GROUP 展开 | 历史范围需扩展；[CAP-03](../knowledge/capabilities/identity-and-dataset.md#cap-03) |
| Dataset 元数据与读取 | collection DatasetServiceImpl → analytics CollectionDatasetMetadataClient/UnifiedDatasetRowReader → Python reader | 当前态、可信绑定、页长限制；[CAP-04](../knowledge/capabilities/identity-and-dataset.md#cap-04) |
| 指标/表达式/时间条件 | Java [计划编译][javaplan] → Python [求值][evaluator]，共享单位/日历/三态 | 已有可见性不保证历史内容留存；[CAP-05/06](../knowledge/capabilities/metric-temporal-screening.md#cap-05) |
| 筛选/排行/对比 | Java 三类业务消费统一求值，Java 排序/Top-N/矩阵 | 策略完整结果适配尚缺；[CAP-07](../knowledge/capabilities/metric-temporal-screening.md#cap-07) |
| 执行上下文与结果 | Java ContextFactory/ResultCache/SnapshotStore/Codec，Vue committed 展示 | Redis 临时结果与 MySQL 原结果分开；[CAP-08](../knowledge/capabilities/execution-version-result.md#cap-08) |
| 采集注册/执行/版本快照 | Java [执行][execute] 与 Python Registry/TaskRunService/pipeline | BackgroundTasks、当前 handler、回调与冻结局限；[CAP-09/10](../knowledge/capabilities/execution-version-result.md#cap-09) |
| 规则/标签来源与依据 | Java 规则评估、专用 Writer 与查询，Vue 证据组件 | 标的来源与任务标签不同；[CAP-11](../knowledge/capabilities/execution-version-result.md#cap-11) |
| 公共协议及前端 | common/starter、http、选择/表达式/工作区组件 | 非完整鉴权/幂等/动态页面平台；[CAP-01/02](../knowledge/capabilities/engineering-and-frontend.md#cap-01) |
| 详情图表与价格表现 | Python indicator/chart/performance_utils、Vue TargetEcharts | 不等于资金流感知绩效；[CAP-12](../knowledge/capabilities/metric-temporal-screening.md#cap-12) |

上述十二项能力的实际接口、测试与消费者由 [capabilities](../knowledge/capabilities/INDEX.md) 维护；尚未抽成独立服务不影响其局部复用，也不表示其具备通用平台保障。

已知设计差异：[A-10 知识 §11](../knowledge/modules/A/A-10.md) 指出 A 概要 §6.5.3 的组内“按顺序合并”与当前 Python 的 AND 优先于 OR 不一致，混合连接会影响命中结果。当前实现口径已核验，目标业务口径待确认；本次不调整设计或计算。

<a id="target"></a>
## 9. 已确认目标架构及主要差异

投资技术设计 §2 的职责仍是 Vue 交互、Java 业务对象/版本/计划/状态提交、Python 算法/历史运行、数据存储及受限自定义代码执行。以下全属目标；StrategyPlanCompiler、StrategyRunner、SDK 等名称是设计概念，当前没有相应实现路径。

| 技术领域 | 当前实现 | 目标要求 / 建设性质 | 依据 |
|---|---|---|---|
| 资产配置/组合构建 | 有身份、范围、指标求值，无投资权重/目标实体 | 直接复用局部选择/计算；新增权重、现金比例、硬约束、目标确认及版本、调仓前复核 | [投技] §10；P-01～05 |
| 策略定义及实现版本 | M 局部版本、快照与内存 handler | 新增不可变业务版本、实现版本/制品、依赖及删除保护；历史代码缺失明确不可执行 | [投技] §3/7 |
| 策略计划与运行 | 已有统一分析计划及有限 DSL | 兼容复用表达式；新增 Java 策略计划、Python Runner/SDK、四阶段与综合策略、实例+版本隔离状态/事件提交 | [投技] §4～6 |
| 可靠任务 | 采集状态/后台执行/回调，非持久通用任务队列 | 新增投资任务 attempt、租约、取消、重启恢复和原子事件提交；具体实现选型待确认 | [投技] §5/12/17.3 |
| 历史数据 | asOf/可见时间/日历和受控读范围；当前 Dataset/成员 | 扩展历史范围、披露修订/公司行为/退市样本、预热、历史输入及依赖留存；覆盖待核验 | [投技] §9 |
| 自定义运行 | 当前 Python 主进程注册采集代码 | 新增受限进程/容器、受控数据接口、无业务凭据和任意外网、资源限制；注册/导入/校验同样隔离 | [投技] §8；[SEC-007](../standards/security.md#sec-007) |
| 回测 | 无已核验投资回测主实现 | 新增一个任务内 Python 历史时钟推进，实例/子策略和回测账本隔离；复用统一策略运行口径 | [投技] §12 |
| 成交/账户/估值 | 行情读取与采集 writer，无账户账本 | 新增日常/回测共享成交核算内核、订单/成交/资金流/持仓事务、公司行为/快照；取价/费用/舍入细则待确认 | [投技] §11/17.3 |
| 绩效/归因 | 详情价格表现及部分占位工具 | 新增组合/回测/账户共享资金流感知绩效、结构/归因；局部公式和图表仅条件复用 | [投技] §13 |
| 持久结果/部署 | 分析单行 JSON、Redis；现有服务结构 | 新增有界任务明细/归档及版本依据；server 归属、制品/队列/物理存储待详细设计 | [投技] §14～17；[ARCH-Q1](../standards/architecture.md#arch-q1) |

目标中的受限执行不等于普通子进程已具安全性，依赖摘要也不能还原缺失代码。原结果回看、原版本重新执行、完整历史复现是三个不同层次；具体条件由 [投资技术设计][投技] §7.6 和 [DEPENDENCIES](DEPENDENCIES.md#prerequisites) 维护。

<a id="verification"></a>
## 10. 验证边界与技术导航

本次只变更文档：核对配置/代表源码、实际 MCP 查询/上下文/trace、索引 freshness 及文档一致性；未启动业务服务、连接数据库、执行迁移或重跑业务构建/测试。已有验证是历史证据：[BASELINE](../bootstrap/BASELINE.md) 对应旧提交，[REUSE_GAP_ANALYSIS §6](../bootstrap/REUSE_GAP_ANALYSIS.md#validation) 与 M/A issues 记录同基线局部通过及尚未通过/未完成项，不能概括成全链路验收。

知识与规则入口：

- 需求和对象： [BUSINESS 模块导航](BUSINESS.md#modules)，模块知识 §4/6/7 对应工程/流程/契约。
- 工程与环境：[工程清单](../bootstrap/REPOSITORY_INVENTORY.md)、[GitNexus 环境](../bootstrap/CODE_INTELLIGENCE.md)；旧日期状态须复核。
- 复用及数据条件：[DEPENDENCIES](DEPENDENCIES.md)、[公共能力](../knowledge/capabilities/INDEX.md)。
- 开发规范：[architecture](../standards/architecture.md)、[frontend](../standards/frontend.md)、[java](../standards/java.md)、[python](../standards/python.md)、[api](../standards/api.md)、[database](../standards/database.md)，验证/安全见 [INDEX](../standards/INDEX.md)。
- 接口设计：[M V1.9](../文档/数据采集与管理/v2_概设/数据采集与管理接口设计_V1.9.md)、[A V1.3](../文档/数据应用与分析/数据应用与分析接口设计说明_V1.3.md)；A 概要 §1.3 仍指旧 V1.2，不能将旧路径当当前接口依据。
- 当前接口源：[DataServiceClient][feign]、[Python schemas](../../data-server/app/schemas/)、[前端类型](../../frontend/src/types/)、两域 api/Controller；[contracts](../../contracts/) 为骨架，差异以源码核验。

[需M]: ../baseline/existing/数据采集与管理需求规格说明V1.5.md
[设M]: ../baseline/existing/数据采集与管理概要设计_V1.10.md
[需A]: ../baseline/existing/数据应用与分析需求规格说明书_V1.1.md
[设A]: ../baseline/existing/数据应用与分析概要设计说明_V1.3.md
[投需]: ../baseline/planned/投资研究与管理需求规格说明书_V1.0.md
[投技]: ../baseline/planned/投资研究与管理技术设计说明书_V1.0.md

[feign]: ../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java
[execute]: ../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java
[metricquery]: ../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java
[javaplan]: ../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java
[screening]: ../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java
[pyroute]: ../../data-server/app/api/v1/metric_analysis_api.py
[pyanalysis]: ../../data-server/app/service/analytics/metric_analysis_service.py
[evaluator]: ../../data-server/app/service/analytics/expression_evaluator.py

