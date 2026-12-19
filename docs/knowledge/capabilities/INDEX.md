# 项目级公共能力导航

核验日期：2026-12-16（Asia/Shanghai）  
代码基线：`master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`  
GitNexus：显式绑定 `exchange-platform`（Docker `/workspace`），2026-12-15T10:50:25.698Z 索引；818文件、39,083节点、977执行流程；本次 status 为 `up-to-date`、`contentDrift=current`、`runnerIdentity=current`。

本目录基于 M-01～M-09、A-01～A-15 模块知识、当前源码/测试和 GitNexus 查询，识别现有可复用实现及其边界。公共能力仍由现有业务域或技术层提供，不表示已经抽成独立平台。本次只新增知识文档。

2026-12-19增量：[TASK-P-01-001](../../development/tasks/P/TASK-P-01-001.md)新增研究主档实际使用方，直接复用CAP-01/02/03；实际入口、范围内真实验证及限制已补入对应专项知识。不新增公共能力编号，不提升整项能力或投资模块的完成结论；实时状态仍见STATUS。

2026-12-19 D1-G2增量：[TASK-P-02-001](../../development/tasks/P/TASK-P-02-001.md)直接复用CAP-01/02，兼容扩展CAP-03严格投资当前范围出口；没有新增能力编号或提前实现权重/指标能力。具体边界见身份专项及P-02知识。

2026-12-19 D1-G3增量：[TASK-P-03-001](../../development/tasks/P/TASK-P-03-001.md)在P-03首用新增CAP-13纯权重/硬约束，五模式及完整规则共用无状态入口。只有独立计算与模型协议验证，无HTTP或确认持久化；未建设通用投资平台或其他阶段功能。

## 能力目录

每项专项说明均记录名称/业务语义、实际入口、归属、已有调用方、输入输出/约束、对应测试、后续场景及复用建议。

| 编号/导航 | 能力 | 实际入口摘要 | 当前归属 | 核心复用判定 |
|---|---|---|---|---|
| [CAP-01](engineering-and-frontend.md#cap-01) | 工程基础协议与追踪 | ApiResponse、PageResult、starter、http.ts | Java common / Vue 工具 | 直接复用；不代表完整鉴权/幂等 |
| [CAP-02](engineering-and-frontend.md#cap-02) | 前端选择、表达式与工作区 | selectors/editors、Evidence、Controls、useAnalysisExecution | 前端公共层 / A 业务消费 | 直接复用现有契约；扩展新上下文需兼容 |
| [CAP-03](identity-and-dataset.md#cap-03) | 标的身份与范围 | MarketTargetService、queryPublished、当前成分接口 | analytics 主数据层 / A-02 等 | 当前身份直接复用；历史成员需扩展 |
| [CAP-04](identity-and-dataset.md#cap-04) | Dataset 元数据与标准行 | MetadataClient、DatasetRowReader、DatasetReadService | M-03/M-07、A 适配、Python | 受控绑定/读取直接复用；非历史内容版本 |
| [CAP-05](metric-temporal-screening.md#cap-05) | 单位能力、表达式与求值 | MetricValueQueryService、MetricAnalysisService、Evaluator | A-03/05/06/10～12 支持层 | 直接复用 V2 契约和内核；扩展同步两端版本 |
| [CAP-06](metric-temporal-screening.md#cap-06) | 时间、日历与调度表达 | CalendarWindow、datetime_utils、schedule.ts、Job | A 时间分析 / M-05 | 日历/窗口复用；cron 不能当交易日历 |
| [CAP-07](metric-temporal-screening.md#cap-07) | 筛选、排行与对比 | Screening/Ranking/ComparisonServiceImpl | A-10/A-11/A-12 | 复用计算口径；策略完整结果适配待实现 |
| [CAP-08](execution-version-result.md#cap-08) | 上下文、缓存与分析快照 | ContextFactory、ResultCache、SnapshotStore、Codec | A-10～13/A-15 | 分析页直接复用；不当任务/账户事实 |
| [CAP-09](execution-version-result.md#cap-09) | 采集注册/执行/结果协议 | ExecutionService、Registry、TaskRunService、pipeline | M-01/05/06/07 | 仅参考执行机制；不能直接承担回测/账务 |
| [CAP-10](execution-version-result.md#cap-10) | 字段/模板版本与运行快照 | DataType/Task/Execution/DatasetServiceImpl | M-01/03/05/07 | 参考分层、扩展历史依赖；无统一不可变版本库 |
| [CAP-11](execution-version-result.md#cap-11) | 标签、提醒及计算依据 | TagService、专用 Writer、消息/证据组件 | A-05/06/A-14/A-15 | 当前标的查询/展示复用；任务标签另有语义 |
| [CAP-12](metric-temporal-screening.md#cap-12) | 详情指标/图表/区间表现 | indicator/chart/performance_utils、TargetEcharts | A-08/A-09 展示工具 | 图表局部复用；绩效仅参考、占位不复用 |
| [CAP-13](portfolio-weight-calculation.md#cap-13) | 纯权重与硬约束 | calculate_weights、WeightRequest/WeightResult | Python / P-03首用 | 五方式及范围/仓位/单股/行业/只数/现金直接复用；G4真实HTTP/实际行业/确认链已首接，G7评分/市值来源待接 |

## 复用建议的含义

- **直接复用：** 当前入口及契约满足明确的局部场景；沿现有依赖/API使用，不意味着整项投资业务已具备。
- **兼容扩展：** 保持现有行为及消费者，补齐新场景的数据/版本/状态契约；本次仅指出扩展点。
- **仅参考设计：** 实体、可靠性或计算口径存在本质差异，可吸收分层/交互思路，不能直接当完成实现。
- **不应复用：** 页面临时结果当策略输入、当前范围冒充历史成员、采集 writer 当账务事务、placeholder 当有效绩效等错误用途。

## 后续设计入口

- [投资研究与管理全部30模块复用映射](investment-reuse-map.md)
- [复用缺口、前置条件与本次验证](../../bootstrap/REUSE_GAP_ANALYSIS.md)
- [工程与前端](engineering-and-frontend.md)、[身份与数据](identity-and-dataset.md)、[指标/时间/筛选](metric-temporal-screening.md)、[任务/版本/结果](execution-version-result.md)

## 来源与证据边界

M 知识输入：[03-01 公共候选](../modules/M/03-01-common-capabilities.md)、[03-02 公共候选](../modules/M/03-02-common-capabilities.md)、[03-03 公共候选](../modules/M/03-03-common-capabilities.md)。A 知识输入：[03-04](../modules/A/03-04-common-capabilities.md)、[03-05](../modules/A/03-05-common-capabilities.md)、[03-06](../modules/A/03-06-common-capabilities.md)。规划输入：[需求 V1.0](../../baseline/planned/投资研究与管理需求规格说明书_V1.0.md)、[技术设计 V1.0](../../baseline/planned/投资研究与管理技术设计说明书_V1.0.md)。

源码是当前实现依据，planned 类/路由是未来契约；GitNexus 有 DI lower-bound、跨语言 HTTP 和动态注册边界，不以“无调用边”证明无消费者。没有改公共接口或重构服务，因此本次不需要修改前的 impact，也没有触发索引重建。`docs/` 受既有 `.gitignore` 忽略；这些文档保留在工作区，未改忽略规则、未强制暂存或提交。

2026-12-19 D1-G4增量：[TASK-P-03-002](../../development/tasks/P/TASK-P-03-002.md)直接消费CAP-13纯内核，兼容扩展CAP-03实际SW1归属适配和既有DataServiceClient；不新增能力编号、不把P域版本当通用公共版本库。
