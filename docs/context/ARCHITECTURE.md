# 项目技术架构上下文

定位：当前工程、协作机制及目标架构的项目级认知；适用 frontend、backend、data-server 与投资扩展。核验代码基线：`master@cbecc5c00e86cd8b2f4d48905f9731debad49b3a`；最后核验：2026-12-20（Asia/Shanghai）。文档状态：源码/配置静态核验完成；本次未启动业务服务、执行迁移或重跑业务测试。

主要依据：当前 POM/package-lock/environment、代表性源码、[公共能力目录](../knowledge/capabilities/INDEX.md)、[M/A 模块知识](BUSINESS.md#modules)、[投资概要 V1.0](../baseline/planned/投资研究与管理概要设计说明_V1.0.md) §3～7。技术规范主维护位置是 [standards](../standards/INDEX.md)，本文件不另立编码规则。证据口径见 [PROJECT](PROJECT.md#evidence)。

<a id="current"></a>
## 1. 当前总体技术架构

```mermaid
flowchart LR
  FE[Vue 前端] -->|HTTP JSON| GW[Java Gateway]
  GW --> AJ[Java analytics]
  GW --> MJ[Java collection]
  GW --> RJ[Java research P/H/S]
  RJ -->|Feign| PY
  RJ --> DBR[(MySQL 投资业务事实)]
  AJ -->|Feign| PY[FastAPI data-server]
  MJ -->|Feign| PY
  PY -->|采集结果 HTTP 回调| MJ
  AJ -->|Dataset 元数据 client| MJ
  MJ -->|MASTER 动态参数 client| AJ
  AJ --> DB[(MySQL 应用配置与发布数据)]
  MJ --> DBM[(MySQL 采集元数据与运行)]
  AJ --> REDIS[(Redis 临时分析结果)]
  PY --> REDIS
  PY --> DATA[(MySQL 基础 交易 财务数据)]
  PY --> EXT[AkShare Tushare 等数据源]
```

图展示源码已有调用或配置关系，不证明部署在线；MySQL 节点是逻辑归属，不意味着已核验物理独立实例。2026-12-23在9457bd2增量核对：research已有P/H/S Controller/Service/Mapper及V1～V9迁移，P/H/S页面与跨语言入口可定位；详细实现/验证范围见[STATUS](../development/STATUS.md)及模块知识，本次未重跑业务测试。前端鉴权/菜单模板及网关 CORS 配置不证明全平台服务授权或生产身份体系已完成。

## 2. 实际工程组成

| 工程或服务 | 实际目录（相对仓库） | 技术栈及主要职责 | 主要依赖与详细入口 |
| --- | --- | --- | --- |
| 前端 | frontend/ | Vue 3、TypeScript、Element Plus、ECharts；采集/分析页面与交互 | [package.json](../../frontend/package.json)、[锁文件](../../frontend/package-lock.json)、[main.ts](../../frontend/src/main.ts)；依赖网关 API |
| Java 公共层 | backend/common/{common-core,common-service-starter}/ | 公共响应/分页/异常、枚举、Web/MyBatis 自动装配 | [聚合 POM](../../backend/pom.xml)、[CAP-01/02](../knowledge/capabilities/engineering-and-frontend.md)；不拥有具体业务事实 |
| 采集服务 | backend/data-collection/ 下 api、client、server | Java 配置、任务、调度、Dataset 和归集 | [server](../../backend/data-collection/data-collection-server/)、MySQL、Python；动态 MASTER 参数使用 A client |
| 分析服务 | backend/data-analytics/ 下 api、client、server | Java 主数据发布、指标/规则、分析编排和结果 | [server](../../backend/data-analytics/data-analytics-server/)、M Dataset、Python、MySQL、Redis |
| 投资服务 | backend/invest-research/ 下 api、client、server | Java P/H及S受信实现业务事实、事务与版本 | [README](../../backend/invest-research/README.md)、[InvestResearchApplication](../../backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/InvestResearchApplication.java)；实际接口及限制见[模块知识](BUSINESS.md#modules) |
| Python client | backend/data-service-client/ | OpenFeign 接口与结构化 DTO | [DataServiceClient](../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java)；供 Java 调 FastAPI |
| 网关 | backend/gateway-server/ | Spring Cloud Gateway，按业务前缀转发 | [配置](../../backend/gateway-server/src/main/resources/application.yml)；analytics/collection/research 默认 8081/8082/8083 |
| 数据服务 | data-server/ | FastAPI/Pydantic、SQLAlchemy、pandas；采集和受控计算同进程组织 | [main.py](../../data-server/main.py)、[environment.yml](../../data-server/environment.yml)；MySQL、Redis、Java 回调及第三方源 |
| 契约资料 | contracts/ | 现有三份 OpenAPI YAML | [data](../../contracts/data-service.openapi.yaml)、[biz](../../contracts/biz-service.openapi.yaml)、[system](../../contracts/system-service.openapi.yaml)；与实际路由完整同步性未验证 |

当前聚合 POM 包含 **13 个 Maven 模块**。业务模块数与 Maven 模块数不是同一概念。技术版本概览统一见 [PROJECT](PROJECT.md#stack)；MySQL/Redis 服务端版本、实际安装 Python 包和部署覆盖值未在本次核验。

## 3. 前端架构

业务按 `src/views/collectionconfig`、`collectionexecute`、`collectionMonitor`、`appconfig`、`appdisplay` 等目录组织，API 方法在 `src/api`，契约在 `src/types`。菜单位置不改变业务身份：例如 `appconfig/filtering` 是 A-10。已有 `views/portfolio`、`views/account`、`views/strategy` 及对应API/类型，具体路由见 `router/route.ts`；后续投资范围按设计建设。

[router/index.ts](../../frontend/src/router/index.ts) 使用 hash history；[route.ts](../../frontend/src/router/route.ts)、frontEnd/backEnd 路由初始化支持前端/后端菜单模式，部署实际菜单另核验。Pinia 主要管理用户、主题、路由等全局状态；分析草稿、分页和成功结果主要保留在页面及 Composable。页面 loading 并不是后端任务运行终态。

[http.ts](../../frontend/src/utils/http.ts) 统一 Axios 请求、成功 data 解包和错误适配，但部分内部响应形态不同。[useAnalysisExecution](../../frontend/src/utils/useAnalysisExecution.ts) 管理请求身份、草稿复制、成功提交及迟到响应；筛选/排行/对比用同次执行上下文展示结果和依据，历史恢复读已保存快照。竞争保护覆盖范围需按具体页面核验。

[components/common](../../frontend/src/components/common/) 提供标的/范围、指标/条件/表达式、时间、分析工作区/证据及 ECharts 容器。适用输入及局限见 [CAP-21～24](../knowledge/capabilities/engineering-and-frontend.md)，具体编码与状态规则见 [frontend](../standards/frontend.md)。

## 4. Java 架构

各业务工程采用 api（请求/响应）、client（远程消费）、server（Controller、Service、Mapper、Entity、Converter 等）组织；业务包根为 `com.exchange.platform.collection`、`analytics`、`research`。Controller 绑定请求并包装响应，Service 校验引用/状态并编排，MyBatis-Plus/Mapper 访问本域 MySQL。复杂分析计划集中在 support；主数据发布集中在 masterdata。公共 starter 提供部分自动装配，各实体与事务的约束需按实现核验。

代表链为 `ScreeningController → ScreeningServiceImpl → MetricValueQueryServiceImpl → support/MetricAnalysisService → DataServiceClient`。使用方通过 `CollectionDatasetMetadataClient` 向 M 请求可信 Dataset 定义；不会因共享部署而取得跨域写表权限。主数据发布及动态参数存在 A→M 与特定 M→A 的调用关系，依赖条件见 [DEPENDENCIES](DEPENDENCIES.md#existing)。

版本、执行和结果是不同对象：M 模板/类型版本、运行配置快照，A 当前指标/规则配置、执行上下文、Redis 结果和永久结果分别维护。M 同号模板更新等历史限制意味着没有统一不可变版本服务。提醒/标签有业务专用版本、租约及提交复核；不能将其扩写为投资任务平台已存在。

事务使用 Spring `@Transactional`，但注解存在不证明代理生效，远程 Python/DDL/分批写入不加入 Java 本地事务。采集执行当前在事务方法内发起远程请求，远程失败及回调时序需按该链路处理。新业务事务约束见 [java](../standards/java.md)、[database](../standards/database.md)。

## 5. Python 架构

[main.py](../../data-server/main.py) 创建 FastAPI 应用，lifespan 连接并 ping Redis、配置日志、调用 `register_all_tasks`；`app/api/router.py` 和 `v1/router.py` 拼接 `/api/v1`。代码按 api/schemas/service/repository/core/tasks/utils 分工。没有已核验的独立投资 Python 服务或策略运行进程。

采集由 [Registry](../../data-server/app/core/registry.py) 登记当前模板和 handler；[collection_api](../../data-server/app/api/v1/collection/collection_api.py) 使用 BackgroundTasks 受理，[TaskRunService](../../data-server/app/service/collection/task_run_service.py) 执行后向 Java 回调，失败组织 FAILED 结果。`tasks/pipeline` 完成转换、有限清洗、映射和写入。handler 以当前进程登记为准，不加载历史模板版本对应代码；BackgroundTasks 不是持久队列或安全执行沙箱。

读数存在两条实际路径：标准行/最新值走 [DatasetReadService](../../data-server/app/service/analytics/dataset_read_service.py)；统一时间表达式走 [MetricAnalysisService](../../data-server/app/service/analytics/metric_analysis_service.py) 自己的历史 SQL、readRange 及可见修订规范化，**未委托 DatasetReadService**。两者受 schema 白名单、标识符校验和参数绑定限制，不能当任意 SQL 引擎。

[expression_evaluator](../../data-server/app/service/analytics/expression_evaluator.py) 以有限 DSL、Decimal、显式时间/日历和 TRUE/FALSE/UNKNOWN 求值。当前统一分析有工作槽、超时及输入/响应上限，超限失败；这些限额不是性能验收承诺。`utils/performance_utils.py` 等详情展示工具仍有 float/简化口径，不是账户、理论净值或投资绩效内核。详见 [CAP-06～09](../knowledge/capabilities/metrics-and-temporal.md) 和 [python](../standards/python.md)。

## 6. 数据与存储架构

| 数据类别 | 事实归属与当前机制 | 主要边界 |
| --- | --- | --- |
| 采集定义与运行 | collection MySQL，MyBatis-Plus；Flyway V1～V31 | 管理对象、映射、快照、摘要、Dataset/元数据；脚本存在不证明运行库已迁移 |
| 应用配置/主数据/原结果 | analytics MySQL，Flyway V1～V6 | 主数据按发布后查询当前正式表；app_result 保存分析快照，不作为交易账本 |
| 基础、交易、财务资产 | Python 根据 schema 选择 SQLAlchemy engine，repository/受控 reader 访问 | 三类 schema 为 type_basic_data/type_exchange_data/type_finance_data；不是每条路径都经过相同 Dataset 元数据接口 |
| 临时分析结果 | analytics Redis，默认结果 TTL 1800 秒 | queryId 表示同次临时结果；排序分页不重算，过期显式失败 |
| 永久分析结果 | AnalysisSnapshotStore 组织 V2 JSON、执行上下文及原数据 | resultId 与 queryId 分开；缓存失效后仍可回看；当前整体 JSON 读取不等于海量结构化结果仓库 |
| 投资持久化 | research 仅有连接/Flyway 配置，迁移目录无业务脚本 | 策略制品、理论快照、H 账本与 B 结果的物理实现仍需后续详细设计 |

来源：[采集迁移](../../backend/data-collection/data-collection-server/src/main/resources/db/migration/)、[分析迁移](../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/)、[Python db.py](../../data-server/app/core/db.py)、[CAP-04/05](../knowledge/capabilities/identity-and-dataset.md)、[CAP-18/19](../knowledge/capabilities/execution-and-lifecycle.md)。未连接真实库，不记录敏感连接值。

Dataset 的稳定身份、结构版本或映射摘要不等于物理数据内容版本。主数据 upsert、当前关注组/成分、跨页及跨 Dataset 读取没有由此获得共同历史快照。历史报告可见性是已有局部能力，不能推导整个投资历史数据平台已完成。

<a id="cross-language"></a>
## 7. 跨语言协作

| 场景 | 发起、交换、失败及落地方式 | 代表性入口 |
| --- | --- | --- |
| 模板同步 | Java 拉取 Python 当前模板 list，存配置/版本；不固定历史 Python 代码 | DataServiceClient.fetchCurrentTaskTemplates；[M-01](../knowledge/modules/M/M-01.md) |
| 采集执行 | Java 固化运行快照、构造 TaskRunExecuteRequest；Python 立即返回 RUNNING，后台完成后 HTTP 回调；Java 归集状态/摘要及 Dataset | [ExecutionServiceImpl](../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java)、[SpringClient](../../data-server/app/client/spring_client.py)、[M-06/07](../knowledge/modules/M/M-06.md) |
| 标准行/主数据发布 | Java 解析逻辑字段与可信物理绑定，Python 返回标准行；发布器在 A 校验并写受管主数据 | [UnifiedDatasetRowReader](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/masterdata/UnifiedDatasetRowReader.java)、CAP-04/05 |
| 指标、条件及时间分析 | Java 编译来源、时间/单位能力、readRange、执行身份与摘要，每批至多 200 个标的；Python 验证 Pydantic V2 模型、读取计算、返回版本/值/证据；Java 复核身份、完整性及证据，再由所属业务组织结果 | [Java MetricAnalysisService](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java)、[Python 路由](../../data-server/app/api/v1/metric_analysis_api.py)、[请求模型](../../data-server/app/schemas/analytics/metric_analysis.py) |

统一分析协议 `schemaVersion=2` 与计算版本 `temporal-v4-report-series` 是不同维度。数值以十进制字符串保留，时间契约为 Asia/Shanghai 本地日期时间；计划摘要/输入指纹说明一致性，不证明冻结所有数据内容。Python 当前定义/输入错误映射 HTTP 422/detail，超时映射 504/detail；Java 适配并非所有内部接口统一 ApiResponse。

前端执行、Java 可信编排、Python 计算和所属业务保存各有身份边界。采集受理、实际写入、回调收到和资产登记不是一个原子步骤，当前无由此证明的可靠队列、回调必达或跨语言事务。契约维护见 [api](../standards/api.md)、DataServiceClient/Pydantic/实际 Controller；contracts 三份 YAML 仅为资料入口。

<a id="mechanisms"></a>
## 8. 已有关键机制及公共能力分类

本表只给架构级用途；接口、调用方、测试及限制由能力知识唯一维护。编号沿现有 CAP，不生成新编号。

| 技术机制及解决的问题 | 参与工程与已核验执行入口 | 适用限制与知识入口 |
| --- | --- | --- |
| 元数据与受控读取：业务字段定位物理资产 | M DatasetServiceImpl；A CollectionDatasetMetadataClient/UnifiedDatasetRowReader；Python DatasetReadService | 当前绑定/内容版本及多页一致性边界；[CAP-04](../knowledge/capabilities/identity-and-dataset.md#cap-04) |
| 发布与标的范围：标准身份和范围集合 | A MasterDataPublishExecutor、MarketTargetService；Python IndexService | 当前发布/成员；WATCH_GROUP 有独立限制；[CAP-03/05](../knowledge/capabilities/identity-and-dataset.md) |
| 指标能力与时间表达式：统一单位、窗口、可见性和三态 | A AppMetricServiceImpl/MetricAnalysisService；Python Evaluator | 有限表达式、当前定义、历史成员不足；[CAP-06～08](../knowledge/capabilities/metrics-and-temporal.md) |
| 筛选排行对比：共享同次求值后做业务编排 | A Screening/Ranking/ComparisonServiceImpl；前端三类分析页 | 不能以页码或默认 TopN 充当策略完整候选输入；[CAP-09](../knowledge/capabilities/metrics-and-temporal.md#cap-09) |
| 采集注册与流水线：模板、handler、转换/清洗/写入 | Java CollectionTask/ExecutionServiceImpl；Python Registry/BaseCollectTask/pipeline | 清洗规则闭环、分批事务、历史代码及可靠任务不足；[CAP-10～15](../knowledge/capabilities/execution-and-lifecycle.md) |
| 上下文、缓存与快照：当次结果分页及原结果保存 | A AnalysisExecutionContextFactory、AnalysisResultCache、AnalysisSnapshotStore；Vue useAnalysisExecution | 临时身份与永久身份分开，不是通用版本服务；[CAP-16～19](../knowledge/capabilities/execution-and-lifecycle.md) |
| 评估提交及来源：规则/标签迟到结果复核 | A 提醒与 Tag 业务；Vue 来源证据展示 | 属于该业务提交语义，非全局锁或账户账务；[CAP-20](../knowledge/capabilities/execution-and-lifecycle.md#cap-20) |
| 工程协议与公共前端：避免重复交互与包装 | common、starter、http.ts、common 组件和 utils | 不附带全平台授权、投资参数平台或绩效内核；[CAP-01/02、21～24](../knowledge/capabilities/engineering-and-frontend.md) |

## 9. 新增业务目标技术架构

以下表达**已确认目标设计与实现前置条件**，依据投资概要 §4～7、§9、§11～12；建设判断是目标分类，不是当前未实现清单。P/H/S已有局部落地，动态实现/验证只查[STATUS](../development/STATUS.md)及模块知识；research当前部署归属不决定全部投资域永久部署方案。

目标分工：展示层编辑业务配置；应用层拥有主档/不可变版本、可信计划、生效/任务与事务提交；Python 计算层统一指标、策略、权重、估值、成交核算及绩效算法；受限运行环境只读受控数据并返回决策；所属业务保存长期原事实。临时缓存独立于永久版本、制品和账务。

| 目标机制 | 建设判断 | 当前支持与边界 |
| --- | --- | --- |
| 资产能力、组合配置与权重校验 | 兼容扩展 + P 业务新增 + 共享计算新增 | 复用标的身份/输入组件/单位；组合支持股票与指数且类别不混选，股票可交易，指数为指标类，现金是可交易组合的特殊成分 |
| 配置生效、理论净值和快照 | 新增共享规则/计算 + P 实现 | 组合配置记录按交易日窗口生效；处理 09:15、公司行为顺序、理论价值链接与贡献口径 |
| 策略/模板/实现不可变版本 | S 新增 | 借鉴既有快照，不把 M 字段版本等同依赖冻结；须保留传递引用及制品身份 |
| 可信计划与统一 Runner | 现有指标兼容扩展 + S 新增 | 固定已发布版本和依赖；支持阶段组合型与完整实现型，隔离事件/实例状态并保留执行反馈 |
| 历史时点和数据就绪 | M/A 数据能力兼容扩展 | 固定逻辑时钟和历史数据可见性；必要历史成员/内容缺失时失败，不用当前数据替代 |
| 自定义代码 | S 接入新增 + 隔离基础能力新增 | 进程/权限/资源限制需真实验证；当前 Registry、有限 DSL 和 FastAPI 不是不可信代码沙箱 |
| 回测时钟及隔离账户 | B 新增，复用 S/H 统一计算能力 | 每次尝试一个专属历史账户；失败重试从头；日常和历史环境共享算法但不共享账户状态 |
| 日级模拟成交、账务及估值 | H 新增 + 公共计算新增 | 账户投资执行管理 H-09 负责采用、方案、提交和反馈；H 统一拥有成交、资金及持仓事实 |
| 绩效、账户净值及归因 | 公共计算新增 + P/B/H/S 分析实现 | 理论净值与账户现金流调整收益按各自业务对象计算；基准、样本和缺失口径遵循正式设计 |

## 10. 架构导航与证据限制

业务职责与对象见 [BUSINESS](BUSINESS.md)，模块前置条件见 [DEPENDENCIES](DEPENDENCIES.md)，具体复用接口见 [capabilities](../knowledge/capabilities/INDEX.md)，目标流程/状态见投资概要 §6/9。规范按 [architecture](../standards/architecture.md)、[api](../standards/api.md)、[database](../standards/database.md)、[frontend](../standards/frontend.md)、[java](../standards/java.md)、[python](../standards/python.md)、[testing](../standards/testing.md) 按需进入。

GitNexus 辅助定位 MarketTargetService 使用者、统一分析入口及 ExecutionServiceImpl.executeTaskRun→Feign。跨语言 HTTP、Spring 注入、Registry 和数据库语义仍以源码/配置核验；缺失图关系不代表业务依赖不存在，索引新鲜度应在具体任务中复核。

已有“已验证能力”仅在历史记录指定范围成立：如 [M 元数据及 SQLite 读取](../knowledge/modules/M/03-02-issues.md)、[A 计算/范围测试](../knowledge/modules/A/03-05-issues.md)、[A MySQL 快照与 Redis 隔离集成](../knowledge/modules/A/03-06-issues.md)。同批记录仍有 Node 契约失配、Tag 单位场景错误及超时；没有全平台通过结论。本次只验证上下文文档，不把历史结果升级为当前运行验收。
