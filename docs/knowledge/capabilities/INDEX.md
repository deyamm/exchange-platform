# 项目公共能力目录

核验日期：2026-12-20（Asia/Shanghai）；源码基线：`master@6b64c1b243bb2c648234b6b3c5e00f64ec2a0aae`。

本目录汇总 M、A 已有实现的跨模块复用价值，不改变代码归属，也不表示这些实现已经抽取为公共服务。公共技术层可直接依赖；业务域内的能力应通过所属服务/API 或只读适配使用，不跨域写表。P/S/B/H 是本次复用分析的目标业务，不据规划文档宣称功能已实现。

另收录 [P/S/B/H 业务数据读取指引](PSBH_DATA_REQUIREMENTS.md)（来源映射更新于 2026-12-21）：维护用户已选的主数据、Dataset、Tushare 来源及实际字段，属于开发输入，不表示新增数据服务已实现。

## 1. 如何选择复用方式

开发 P/S/B/H 涉及业务取数时，先读[数据指引的按任务导航](PSBH_DATA_REQUIREMENTS.md#navigation)、[统一读取规则](PSBH_DATA_REQUIREMENTS.md#read-rules)和[策略数据执行边界](PSBH_DATA_REQUIREMENTS.md#strategy-boundary)，再加载对应 BD 条目；从模块反查见[29 模块数据映射](PSBH_DATA_REQUIREMENTS.md#modules)。字段、单位与来源以该指引核对，已有能力的实现边界仍查下表专项。

| 建议 | 含义 |
| --- | --- |
| 直接复用 | 调用现有入口，保持其输入输出、业务语义及限制；不等于已完成新业务集成验收 |
| 兼容扩展 | 主体语义可保留，但新场景有明确缺口；后续单独立项补齐契约、调用方验证及测试 |
| 仅参考设计 | 可借鉴实现模式，现有对象、状态或计算口径不适合作为新业务能力直接调用 |
| 不应复用 | 会混淆事实归属、历史时点、资金状态或结果完整性；明确禁止的用法见各条目 |

同一实现可以在不同场景适用不同建议。表内“已有调用方”只列实际定位到的代表性消费者，不承诺静态图覆盖全部动态调用；“后续场景”均为候选。专项说明逐项记录入口、归属、调用方、输入输出、约束、测试与建议。

## 2. 能力导航

| 类别 | 编号、能力及专项入口 | 主要提供层/模块 | 面向新增业务的判断 |
| --- | --- | --- | --- |
| 工程基础 | [CAP-01 HTTP、错误与分页](engineering-and-frontend.md#cap-01)、[CAP-02 持久化接入与业务编号](engineering-and-frontend.md#cap-02) | common-core/common-service-starter、前端工具、client | 直接复用基础协议；请求编号不是事务幂等 |
| 标的身份 | [CAP-03 标的查询与范围](identity-and-dataset.md#cap-03) | A/support/MarketTargetService | 当前查询直接复用；历史成员及可交易能力需扩展 |
| Dataset 数据访问 | [CAP-04 元数据绑定与标准行读取](identity-and-dataset.md#cap-04) | M-07、A/masterdata、Python | 当前态受控读取可复用；不承诺数据内容版本 |
| 主数据发布 | [CAP-05 发布、标准化与查询](identity-and-dataset.md#cap-05) | A 主数据技术能力 | 直接复用发布查询；历史版本选择需扩展 |
| 投资业务数据来源 | [P/S/B/H 数据指引及 BD-01～20](PSBH_DATA_REQUIREMENTS.md#catalog) | 已选主数据、Dataset；Python ts_provider | 固定来源、保留标准/原始字段；按条目核对覆盖与时间限制，不新增 CAP 编号 |
| 指标配置 | [CAP-06 来源、类型、单位与计算能力](metrics-and-temporal.md#cap-06) | A-03、analytics-api/support | 复用已有语义，按能力拒绝不支持的计算 |
| 指标计算与时间表达式 | [CAP-07 可信计划和求值](metrics-and-temporal.md#cap-07)、[CAP-08 时间轴与交易日历](metrics-and-temporal.md#cap-08) | A 统一分析、Python Evaluator、已发布日历 | 直接复用计算/日历；P-03及H历史已首用，D6完整B编排已消费并经[REV-011](../../development/tasks/integration/TASK-REV-011.md#verification)明示范围独立核验，来源/日历内容限制保持 |
| 筛选、排行与对比 | [CAP-09 分析业务编排](metrics-and-temporal.md#cap-09) | A-10/11/12 | 交互分析可复用；策略不能以页面页或默认 TopN 代替完整输入 |
| 采集流水线 | [CAP-10 模板/handler 注册](execution-and-lifecycle.md#cap-10)、[CAP-11 转换与清洗](execution-and-lifecycle.md#cap-11)、[CAP-12 物理写入及建表](execution-and-lifecycle.md#cap-12) | M-01/03/06、Python pipeline | 新采集任务可用；不作为策略插件、规则仓库或账本 |
| 任务执行与追溯 | [CAP-13 运行及回调](execution-and-lifecycle.md#cap-13)、[CAP-14 调度及动态参数](execution-and-lifecycle.md#cap-14)、[CAP-15 监控聚合](execution-and-lifecycle.md#cap-15) | M-05～09 | 采集内按现有约束复用；投资运行仅参考并补建状态机制 |
| 版本与结果管理 | [CAP-16 定义版本](execution-and-lifecycle.md#cap-16)、[CAP-17 执行上下文](execution-and-lifecycle.md#cap-17)、[CAP-18 临时缓存](execution-and-lifecycle.md#cap-18)、[CAP-19 持久快照](execution-and-lifecycle.md#cap-19) | M 定义、A-10～13 | 分清版本号、执行证据、缓存和原结果；不存在统一不可变版本服务 |
| 规则、标签与提交复核 | [CAP-20 评估提交及来源](execution-and-lifecycle.md#cap-20) | A-05/06/14 | 现有提醒/标的标签直接复用；账户提交、回测结果标签仅参考 |
| 前端交互与展示 | [CAP-21 标的组件](engineering-and-frontend.md#cap-21)、[CAP-22 指标编辑器](engineering-and-frontend.md#cap-22)、[CAP-23 执行与证据](engineering-and-frontend.md#cap-23)、[CAP-24 图表与行情表现](engineering-and-frontend.md#cap-24) | frontend/common/utils，A-07～15/Python utils | 复用组件与交互协议；行情展示算法不能直接作投资绩效内核 |

新增业务逐模块入口：[投资复用映射](investment-reuse-map.md)（P 7、S 7、B 6、H 9，共 29 个模块）；实施前置缺口及验证条件：[REUSE_GAP_ANALYSIS](../../bootstrap/REUSE_GAP_ANALYSIS.md)。这些建议不构成开发排期或架构改造授权。

## 3. 证据与核验边界

本节工具状态/统计是2026-12-20历史证据，首次复用只读相关能力行和专项；当前MCP/索引按具体任务核验，不为复用自动重跑历史查询。能力协议/边界在专项维护，动态实现/验证状态见STATUS，旧模块候选表只作溯源，不作为第二份当前CAP目录。

输入知识覆盖 [M-01～04 候选](../modules/M/03-01-common-capabilities.md)、[M-05～07 候选](../modules/M/03-02-common-capabilities.md)、[M-08～09 候选](../modules/M/03-03-common-capabilities.md)、[A-01～06 候选](../modules/A/03-04-common-capabilities.md)、[A-07～12 候选](../modules/A/03-05-common-capabilities.md)、[A-13～15 候选](../modules/A/03-06-common-capabilities.md)及其模块正文、问题记录。旧知识是定位线索；当前源码、路由、测试文件优先用于确认实现存在与边界。

投资复用分析以[需求规格 V1.0](../../baseline/planned/投资研究与管理需求规格说明书_V1.0.md)和[概要设计 V1.0](../../baseline/planned/投资研究与管理概要设计说明_V1.0.md)为准。两份文件定义的投资业务模块和目标机制不代表当前已实现；具体能力仍需核对源码、数据覆盖及运行验证。项目级导航见 [Context PROJECT](../../context/PROJECT.md)，目标业务模块入口见 [Context BUSINESS](../../context/BUSINESS.md)。

GitNexus 绑定 `exchange-platform`（容器路径 `/workspace`），初始索引落后一个提交，已串行执行 `gitnexus-docker analyze --index-only --pdg`。源码核验所用索引提交与上述 HEAD 一致，时间 `2026-12-20T09:13:30.743Z`（北京时间 17:13:30），核验时 status 为 `up-to-date`、contentDrift 为 `current`，graph/FTS available，vector unavailable。MCP `list_repos`、context 资源、query、符号 context 及采集执行流程资源可用。此处时间是源码分析证据快照；新增本目录文档也会触发内容漂移，不能据此认定业务源码有变化。

本次 query 检索了 MarketTargetService、MetricAnalysisService、DatasetRowReader、ExecutionServiceImpl；context 核对了 executeTaskRun、统一分析 evaluate 与 AnalysisSnapshotStore。采集流程资源及1跳 trace 对应 Java 执行服务到 DataServiceClient.executeTaskRunByServer；实际 Feign、FastAPI 和 Registry 用源码补齐。部分 query 定义名称/行号异常，重载符号与流程资源须消歧；统一分析 context 明确 lower-bound，索引生成仍有入口/分支预算截断。调用方按源码中的接收者、注入、import 和路由核验，不能用图上的空调用或自动社区名称断言业务归属。

测试项是当前仓库可定位的验证入口，条目明确专用、邻接或缺失。本次不重跑业务测试、不连接生产数据库/第三方源、不触发采集/调度；旧模块记录的通过、失败与超时不升级为本次通过。此次交付的验证是文档链接、能力字段、29 模块映射、源码入口及静态调用证据核对，未进行运行集成或业务验收。

## 4. 未提升为通用能力的业务对象

| 对象 | 保留边界的理由 |
| --- | --- |
| [M-02 数据主题](../modules/M/M-02.md) | 是采集业务目录及编码前缀归集，删除/历史引用保护不完整；不能直接作为全项目安全目录或版本服务 |
| [A-01 应用场景](../modules/A/A-01.md) | 现有消费者是视图配置的场景选择，未形成动态页面/路由注册能力；CRUD 仅作同类设计参考 |
| [A-02 关注关系](../modules/A/A-02.md) | 可作为当前 WATCH_GROUP 范围（CAP-03），不能替代组合成员、已发布证券或实际持仓；保存是期望组集合替换 |
| [A-04 视图配置](../modules/A/A-04.md) | 未发现展示页消费，前后端字段契约有错位；不作为已建动态视图平台，分析 viewState 另归 CAP-19 |

## 5. 维护方式

新增实现前先按能力语义检索本目录，再读所属专项和源码；能力变化只更新对应条目，保留稳定编号。新场景不得省略资产类型、历史时点、来源绑定、结果完整性、状态归属及测试边界。只有真实实现和调用出现后才将缺口转为已有能力，不以设计章节或字段命名代替交付。

正式设计、规范和知识已纳入 Git。新增文件按 [Git 规范](../../standards/git.md#git-011) 核对跟踪及忽略状态；Git diff/detect_changes 对未跟踪文档的空结果不能替代文件核验。

2026-12-22实际消费增量：[P-04](../modules/P/P-04.md)已直接复用CAP-04的M元数据/受控Dataset读取、CAP-05/08已发布身份及日历、既有ts_provider分红送转与停牌解释；DataServiceClient仅新增独立估值方法。理论Decimal价值链及修订快照归P，不登记为已集成H/B的通用账户能力；CAP-19仅参考原结果模式。任务内真实HTTP/隔离SQL与外部源fixture边界见[TASK-P-04-001](../../development/tasks/P/TASK-P-04-001.md#verification)，不覆盖本目录原核验的全域限制。

2026-12-22 H首次使用增量：[H-01](../modules/H/H-01.md)/[H-02](../modules/H/H-02.md)直接复用CAP-01/02、MasterDataClient已发布身份/日历查询、DataCollectionClient受控Dataset读取与DataServiceClient；G2兼容扩展H事务并首次消费市场参考价/权益适配，新增H-03/04/05局部实现。入口、版本/资金流估值及限制见[H资金契约](../../contracts/h-account-funds.md)、[H-03](../modules/H/H-03.md)、[H-04](../modules/H/H-04.md)、[H-05](../modules/H/H-05.md)。没有将P理论状态或app_result复用为H账本；BD-11外部来源覆盖及完整浏览器业务验收仍需单独标注，不能用fixture升级通用能力状态。

2026-12-23 H日终消费增量：[H-06](../modules/H/H-06.md)直接复用CAP-01/02、CAP-04/05/08和H已有账户锁/资金核对/权益成交同步/市场适配；AccountMarketData.evidence兼容保留当次inputPlan，既有H写入在同一事务标记受影响快照失效。新增日终主/明细及修订事实仍归H，CAP-19/P快照仅参考组织模式，不登记为已集成P/S/B的通用查询或绩效能力。[快照契约](../../contracts/h-account-snapshots.md)定义原读、缺失、时点及顺序复核边界；验证见[TASK-H-06-001](../../development/tasks/H/TASK-H-06-001.md#verification)。

2026-12-23 H收益消费增量：[H-07](../modules/H/H-07.md)直接复用CAP-01/02、CAP-04/05/08的既有工程/受控读取/日历、H原份额和每日快照，CAP-24只复用ECharts展示。新增h-returns-v1精确纯计算及H原结果，D6/G2经[B-03](../modules/B/B-03.md)受信服务首次消费原H快照/份额并兼容INITIAL收益及分段长区间，证据见[TASK-B-03-001](../../development/tasks/B/TASK-B-03-001.md#verification)。D6/G4由[B-04](../modules/B/B-04.md)/[B-05](../modules/B/B-05.md)复用H纯计算及有界原事实读取，首次新增正式风险/卖出统计和B原分析保存，协议及后续消费者限制见[B分析契约](../../contracts/backtest-analysis-v1.md)；未提升为完整B/P/S通用绩效平台。DataServiceClient及H-06历史方法沿兼容增量，不新增CAP编号。基准BD-09现无seriesType/returnBasis时明确不可用，已确认隔离样本不升级真实来源结论；入口/限制及验证见[收益契约](../../contracts/h-account-returns.md)和[TASK-H-07-001](../../development/tasks/H/TASK-H-07-001.md)。

2026-12-23 D2/G5复用核验：[账户长期流程](../workflows/h-daily-account.md)串联现有CAP-01/02、03～05、08和24及H原账/快照/收益；不新增CAP或通用计算平台。此次生产增量仅H-01停用时在账户锁内读取本户PENDING委托，避免卖单无现金预留绕过检查；[实际验证及独立复审关联证据](../../development/tasks/integration/TASK-INT-002.md#verification)不提升各CAP为全域完成，真实来源/回放/隔离种子分开。

D4/G4历史首用：[H-09](../modules/H/H-09.md)直接复用CAP-01/02、04/05/08及H原账、权益/成交；兼容扩展显式HistoricalContext和DataServiceClient纯数量计算，不新增通用账户平台/CAP编号。S生产历史适配与原反馈消费不复制H账本，完整来源覆盖/D6/D7不因首用提升；证据主存[TASK-H-09-001](../../development/tasks/H/TASK-H-09-001.md)。

D5受限调用首用：[S-04](../modules/S/S-04.md)复用CAP-01/02工程和原声明/参数/精确权重规则，兼容新增独立`StrategyCandidateClient`检查超时及V17候选观测。最小OS执行器服务S-04检查和S-05事件，尚不登记为通用沙箱CAP；[TASK-FIX-001](../../development/tasks/S/TASK-FIX-001.md)增加受信subreaper/存活管道和严格JSON解析，[REV-006](../../development/tasks/integration/TASK-REV-006.md#verification)独立PASSED并关闭ISSUE-025/026，REV-005历史FAILED保留。[G2](../../development/tasks/S/TASK-S-04-003.md#verification)复用同一受限调用完成接入、固定模板及草稿/发布实际参数检查；[G3](../../development/tasks/S/TASK-S-05-003.md#verification)兼容event/priorState，复用固定字节、可信股票主档、原Runner/租约/事务及H历史采用反馈。[REV-007](../../development/tasks/integration/TASK-REV-007.md#findings)独立结论FAILED：完整主档/实际持仓超过共用192KiB候选输入上限，[FIX-002](../../development/tasks/S/TASK-FIX-002.md#verification)兼容扩展同一执行器的正式事件8MiB profile与显式2.1.1构建，候选192KiB及其他OS约束保留，旧字节不改。[REV-008](../../development/tasks/integration/TASK-REV-008.md#verdict)已独立复验容量、资源/回收、固定标识兼容及真实H链PASSED并关闭ISSUE-027；REV-007原历史FAILED保留。G3明示范围通过不等于G4/G5或完整能力通过。CAP-01/02及既有数据/前端/证据能力直接复用，无新CAP或重复沙箱。部署默认关闭，容量及固定构建兼容边界见[Runner契约](../../contracts/strategy-runner-v1.md#d5-custom)；SDK不提供行情/财务通用读取，不能以样例宣称CAP-04/07全历史来源或全站IAM已验收。

D6/G3首次历史编排消费：[B-02](../modules/B/B-02.md)直接复用CAP-01/02及03～08、统一S Runtime/Runner/原反馈、H账务/日终/INITIAL收益；增加B采用前的必要历史指标/预热完整性检查及H本地reserve防迟到。新增B持久控制/回执属于B自身，无新公共CAP、任务平台、资产账或第二Runner。M调度/A app_result仅参考模式，未改作B事实；验证与来源/规模限制见[TASK-B-02-001](../../development/tasks/B/TASK-B-02-001.md#verification)。

D7/G2首次P生产环境消费：复用S固定Runner/事件/原反馈与P已有日历/配置/估值；P原状态/采用/终身绑定归P，未新增CAP或平台。期初参考为既有Decimal内核的受信投影，不是日终原净值；复用判断及实际证据见[TASK-P-03-002](../../development/tasks/P/TASK-P-03-002.md#verification)和[复用映射](investment-reuse-map.md)，日常G3增量见下文，全来源及完整公共能力仍未验收。

D7/G3 H日常生产消费：直接复用S Runtime/Runner/原反馈、CAP-01/02/03～09和H原资金/交易/权益/日终/收益，兼容新增H所属binding/不可变状态及原execution日常预览确认。实际状态投影由HistoricalAccountState.snapshot共享，数量仍用既有h-rebalance-v1；不新增CAP、另一Runner/账本或公共平台。协议见[H日常执行](../../contracts/h-daily-execution-v1.md)，复用及真实验证见[TASK-H-09-002](../../development/tasks/H/TASK-H-09-002.md#verification)；P派生、聚合及完整来源/安全仍后续。
