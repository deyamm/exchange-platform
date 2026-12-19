# 公共能力复用与缺口分析

核验日期：2026-12-16（Asia/Shanghai）  
范围：任务04；基线 `exchange-platform/master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。本次只新增知识文档，未抽取公共代码、重构业务服务或实现规划功能。

## 1. 结论与使用入口

现有 M、A 能力足以提供工程协议、业务标的身份、Dataset 受控元数据/读数、指标时间表达式与三态求值、分析页面及同次结果证据。可以沿现有契约局部复用；目前尚不能组合成已具备历史回测、策略运行或账户账务保障的平台。

[公共能力导航](../knowledge/capabilities/INDEX.md)收录12项能力，每项给出实际入口、归属、调用方、输入输出/约束、测试、后续场景和复用建议。[30模块复用映射](../knowledge/capabilities/investment-reuse-map.md)覆盖 P-01～P-08、S-01～S-08、B-01～B-06、H-01～H-08，保持 planned 的业务编号与职责。

最关键的复用判断是：当前范围不是历史成员服务；现有时间分析有可见性/修订处理，但不保证跨 Dataset 不可变快照；当前注册表不加载历史代码；Redis queryId/分析单行 JSON 不承担投资运行、回测账本或账户事实。

## 2. 输入与证据

- 已有知识：[M-01～04候选](../knowledge/modules/M/03-01-common-capabilities.md)、[M-05～07候选](../knowledge/modules/M/03-02-common-capabilities.md)、[M-08～09候选](../knowledge/modules/M/03-03-common-capabilities.md)以及对应模块/问题文档；[A-01～06候选](../knowledge/modules/A/03-04-common-capabilities.md)、[A-07～12候选](../knowledge/modules/A/03-05-common-capabilities.md)、[A-13～15候选](../knowledge/modules/A/03-06-common-capabilities.md)。本次对关键调用方、契约和测试作源码交叉核对，未改这些输入。
- 规划需求：[需求 V1.0](../baseline/planned/投资研究与管理需求规格说明书_V1.0.md) §4、各域模块及验收；[技术设计 V1.0](../baseline/planned/投资研究与管理技术设计说明书_V1.0.md) §2.4既有复用、§4计划、§5运行、§9历史数据、§10～13组合/账户/回测/绩效、§14～18存储/验证/模块编号。
- 实现依据：专项说明链接到当前 Java/Vue/Python 源码、DTO、Mapper/迁移和测试。planning 中 Strategy、Runner、SDK、Backtest、SimFill 等对象属于设计骨架；本次工程检索未找到相应投资业务主实现。采集 writeStrategy、MyBatis FieldStrategy 等同名片段不能算投资策略实现。
- GitNexus：HTTP MCP 绑定唯一仓库 `exchange-platform`（Docker路径 `/workspace`），索引2026-12-15T10:50:25.698Z，与 HEAD 一致；Docker wrapper status 返回 `up-to-date`、`contentDrift=current`、`runnerIdentity=current`、`incompleteReasons=[]`。没有运行索引写入器。

query 定位标的、Dataset、时间指标、筛选排行、任务/快照及详情计算；context 核对重要类/方法及消费者；trace 确认 `ExecutionServiceImpl.executeTaskRun → DataServiceClient.executeTaskRunByServer` 和 `MetricValueQueryServiceImpl.evaluate → MetricAnalysisService.evaluate → DataServiceClient.evaluateMetricAnalysis`。跨 HTTP、依赖注入、动态 handler 与实际字段通过源码补核。部分 query 返回弱相关/异常路径，context 的接口方法存在 lower-bound；不以图谱缺边或“exact”标签代替运行验证。

## 3. 可复用资产与规划差异

| 现有能力 | 当前事实 | 对规划的复用结论 |
|---|---|---|
| CAP-01/02 工程与前端 | 公共响应/starter、选择器、V2表达式及证据/执行交互已被 M/A 使用 | 局部直接复用；仍需各新模块的状态、参数和结果契约 |
| CAP-03 标的 | type+完整code；已发布主数据+当前范围；WATCH_GROUP直接读关注行 | 当前身份复用，历史成员/有效日期/状态必须补齐 |
| CAP-04 数据访问 | 配置/执行视图分开；受控物理绑定；标准行读取；当前Dataset元数据 | 复用可信数据入口；内容版本、历史字段与稳定分页仍有限制 |
| CAP-05/06 指标与时间 | V2表达式、Decimal、三态、日历、财报可见修订、时间边界及证据 | 作为策略计算基础；需要逻辑时钟和固定依赖，不能许诺历史数据齐备 |
| CAP-07 筛选排行 | Java组织全量求值、筛选、多键排序/Top-N、对比矩阵；页面输出分页结果 | 底层口径可复用；planned Python公共选择/排行SDK及完整业务适配尚未实现 |
| CAP-08 结果 | Redis临时结果、V2分析快照、原结果回看、Decimal存储codec | 复用证据与回看思想；新任务的持久明细/事件/账本需独立设计 |
| CAP-09 任务 | 采集TaskRun/快照、内存Registry、BackgroundTasks、一次回调 | 模板/DTO可参考扩展；可靠运行服务不能直接复用 |
| CAP-10 版本 | 模板字段哈希、类型发布版本、运行配置快照、Dataset当前态 | 可参考稳定身份/版本/运行分层；无策略不可变版本/制品库 |
| CAP-11 来源 | 标的标签有效视图、规则/手工来源、最近提醒及同次证据 | 查询和展示适合复用；回测任务标签与账户审计有不同对象语义 |
| CAP-12 详情工具 | 技术图表、float价格表现、默认年化口径和风险占位 | 图表可局部复用；不构成资金流绩效、相关性或收益归因服务 |

## 4. 差距与实施前置条件

P0表示进入相应运行/账务链前必须解决；P1表示该模块交付前必须明确并验证。优先级是本次分析建议，不修改 planned 的实施顺序，也不授权本次开发。

| 缺口 | 优先级/影响模块 | 当前证据与不足 | 后续最小工作及验收条件 |
|---|---|---|---|
| GAP-01 历史标的范围与身份 | P0：S-04/S-06、B-02、P-03 | [CAP-03](../knowledge/capabilities/identity-and-dataset.md#cap-03)：成分仅当前快照，WATCH_GROUP不重验发布/状态，asOf不恢复成员 | 定义成员有效期/发布版本/退市和名称语义；按决策时点解析并冻结实际代码。验收成分变更前后、退市、同码异类型、关注关系失效和缺历史数据 |
| GAP-02 历史可见数据与依赖快照 | P0：B-02、S-03/S-06、H-04/H-06 | [CAP-04/05](../knowledge/capabilities/identity-and-dataset.md#cap-04)：已有披露/修订可见性和readRange，但Dataset/映射仍当前态，各Dataset/批次独立读取 | 补齐并验证历史行情/复权、公司行为、财务披露/修订、字段版本和数据边界；固化实际依赖/日历/指纹。验收迟到披露、同报告期修订、缺预热、无历史成员、运行期间数据变更；缺失明确阻止/标记影响，不填零 |
| GAP-03 不可变业务版本与制品 | P0：P-01～03、S-02/S-03/S-05、B-01 | [CAP-10](../knowledge/capabilities/execution-version-result.md#cap-10)：模板字段哈希不加载历史Python代码，配置/动态展开快照不完整 | Strategy/Version/ImplementationVersion/Artifact分层；保存摘要、依赖和框架计算构建；禁止同版本覆盖，保留历史引用，删除代码后仍可回看但不可再执行。验收覆盖拒绝、模板变更不改旧版、引用保护、依赖缺失和制品删除 |
| GAP-04 统一运行器与业务SDK | P0：S-04～S-07、B-02 | [CAP-05/07/09](../knowledge/capabilities/metric-temporal-screening.md#cap-05)：统一指标链可用，未见StrategyRunner/四阶段/CompositeStrategy/受控历史SDK | 按设计实现类加载、阶段结果和状态检查、只读受控数据入口、逻辑时钟、独立实例和子策略聚合；复用现有DSL，不另造条件语言。验收普通/自定义/综合同契约、UNKNOWN短路、循环引用、各实例状态隔离和约束复核 |
| GAP-05 可靠任务与事件提交 | P0：S-06、B-01/B-02、H-06 | [CAP-09](../knowledge/capabilities/execution-version-result.md#cap-09)：BackgroundTasks非持久队列，调度抢占/执行/回调幂等不完整 | 明确持久任务、尝试、租约、事件序号、状态转换、取消请求/终态及重试边界；产品选型另由详细设计落实。验收重启恢复、重复触发、超时/租约丢失、乱序/重复回调、失败重试和取消后迟到结果不得覆盖 |
| GAP-06 完整筛选/排行业务适配 | P0：S-04、P-03、B-02 | [CAP-07](../knowledge/capabilities/metric-temporal-screening.md#cap-07)：当前服务耦合页面缓存/快照，暂无策略完整选择结果API | 增加受控完整计算结果+证据适配，保持三态、多键顺序、空值与Top-N规则；不读取页面分页作为策略集合。验收>200目标、多批共用时点、全量命中、并列排序、UNKNOWN及证据完整性 |
| GAP-07 组合目标/约束与版本 | P0：P-01～05、S-07 | [CAP-07/10](../knowledge/capabilities/metric-temporal-screening.md#cap-07)：当前分析无目标权重/现金比例/组合版本 | 新建组合配置/不可变目标、权重计算与硬性约束，目标与实际持仓分开；调仓按目标/实际并集计算并提交前复核版本。验收比例和、超范围、估值缺失/无持仓区别、过期目标和策略已给权重不重复分配 |
| GAP-08 模拟成交与事务账本 | P0：B-03、H-01～H-06、P-04/P-05 | [CAP-09/12](../knowledge/capabilities/execution-version-result.md#cap-09)：采集writer按批写数据，价格指标不提供订单/成交/核算 | 日常与回测共用成交/费用/成本/估值内核，账户隔离；成交唯一键、资金流水、冻结/释放和持仓版本同一业务提交。验收T+1、停牌/涨跌停、后续可执行取价、部分成交、重复回调、并发资金占用和公司行为；回测不写日常账户 |
| GAP-09 统一绩效与归因 | P0：P-06～08、B-04/B-05、H-07/H-08 | [CAP-12](../knowledge/capabilities/metric-temporal-screening.md#cap-12)：行情float表现/简化Sharpe与placeholder不能覆盖资金流/基准/账务 | 按技术设计§13实现共享绩效内核，记录资产/资金流、基准、采样、样本数、费用及计算版本；补相关性/归因。验收入金不产生收益、现金流分段TWR、顺序/缺失/零分母、费用贡献和总盈亏核对；不要复用placeholder |
| GAP-10 持久结果与原结果比较 | P1：S-08、B-04～06、P-06～08、H-06～08 | [CAP-08](../knowledge/capabilities/execution-version-result.md#cap-08)：分析单行JSON/最近10条，无任务明细存储，缓存不永久 | 新增按任务/实例/时点/标的有界明细查询及存储；原参数/实际依赖/结果配对，比较标记区间/基准/费用/采样差异。验收缓存过期后原结果仍可查、回看不重算、明细隔离/归档、失败不留伪成功结果 |
| GAP-11 所有权、来源与展示契约 | P1：所有新增模块 | [CAP-02/08/11](../knowledge/capabilities/execution-version-result.md#cap-11)：缓存/快照查询无用户维度，标的标签非任务标签，前端选项/筛选有局部范围 | 明确新对象归属和访问条件，不新增需求未要求的独立角色体系；结果身份与展示分开、任务标签另定义。验收跨实例/账户不串数据、旧请求不覆盖新结果、历史原证据、完整选择器和失效选项处理 |
| GAP-12 回归与容量边界 | P1：进入联调/交付前 | 前期测试有旧页面契约失败、部分HTTP超时、条件集成开关与未覆盖链路，见§6 | 修复/更新测试基线须独立授权任务；新增计划按真实跨语言/隔离存储/代表性历史区间和规模验收。记录端到端超时、输出点上限、任务并发和大结果查询，不能用静态图谱替代 |

## 5. 复用落地顺序与职责

1. 先确认 CAP-03/04/05/06 对计划中股票/现金、指数基准、日线、披露和预热数据的覆盖，明确 GAP-01/02 的缺失处理。数据可见性与历史成员是回测正确性的前置条件。
2. 按 planned §17.2 建立组合/账户/成交核算基础，同时落实策略版本/依赖与执行计划；公共表达式沿现有模型。代码制品、运行实例、任务结果和账户事实分别所有，不塞进采集TaskRun或app_result。
3. 新运行器/可靠任务机制围绕 GAP-03～08 设计；Java管业务校验、版本/计划和业务持久事务，Python管受控数据及共享计算/运行内核。避免在Java新增重复指标计算，也不把数据库连接交给策略。
4. 历史回测与日常模拟采用相同版本和计算内核，实例/账本隔离。再落实共享绩效/归因、持久结果/比较及前端工作区；结果是原执行事实，不是对当前源数据的重算视图。

这些工作均为后续模块实施条件，本次只识别并记录。没有新增队列/制品存储产品选型，也没有扩大到实盘、参数优化、在线编辑器或独立风险业务域。

<a id="validation"></a>
## 6. 测试与本次验证

专项说明中的“对应测试”表示当前测试入口与覆盖范围，不自动表示通过。前期模块验证保留为历史证据，本次新运行如下。

| 本次检查 | 实际结果 | 覆盖边界 |
|---|---|---|
| Python expression_evaluator + converged_analysis + DatasetReadTest | 43项通过，退出0（20+16+7） | Decimal/三态/披露修订/财务转换/行情采样/SQLite行读取；无业务库/HTTP/任务回调 |
| Node temporal-metric.test.cjs | 退出0，TAP文件级1 pass | 脚本内表达式/共享证据场景，非浏览器端到端；不将内部场景与文件数混算 |
| Node dataset-metric-metadata.test.cjs | 退出0，TAP文件级1 pass | 元数据表单/指标字段脚本，非真实API/数据库 |
| GitNexus detect_changes(scope=all) | changed_files=3、changed_count=0、affected_count=0、risk_level=low | 三项为任务前已有的计划文档删除；无changed_symbols/affected_processes。新知识文档被docs忽略，另做文档审阅 |

日志位于 `/tmp/task04-capability-verification/`：`python-capabilities.log`、`node-temporal.log`、`node-dataset-metadata.log`、`checks.json`。复现：

```sh
# data-server 目录；使用现有Python环境，不安装依赖
PYTHONPATH=.:tests /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest test_expression_evaluator test_converged_analysis test_dataset_read_service.DatasetReadTest -v
# 仓库根目录
node --test frontend/tests/temporal-metric.test.cjs
node --test frontend/tests/dataset-metric-metadata.test.cjs
```

[03-05历史记录](../knowledge/modules/A/03-05-issues.md)的Java分析/范围/计划测试通过；Node分页/执行旧copyRule及对比旧契约失败，部分Python HTTP/service超时未完成。[03-06历史记录](../knowledge/modules/A/03-06-issues.md)的隔离MySQL快照和Redis缓存分别1/4项通过；TagIntegration年度增长场景因单位/语义不匹配有1错误，不能宣称集成全过。M 域记录明确未完成创建→执行→回调→登记专属闭环验收。这些未用本次数值测试抹平，也未在本次修复。

本次未跑全量Java/Python、真实跨服务HTTP、浏览器、正式数据库/Flyway/Redis、第三方数据源或负载测试。未修改业务代码，因此未重复构建，也未增写镜像实现的测试。Docker status 首次受沙箱socket限制，按环境审批重试成功；HTTP MCP始终可用，未把失败当作索引有效的证据。

## 7. 交付与工作区边界

交付共7份文件：能力INDEX、4份专项说明、1份30模块映射及本分析。文档检查包括能力字段覆盖、全部模块唯一覆盖、本地链接及显式锚点目标、当前测试文件存在性；最终检查记录写入临时验证目录。

当前 `.gitignore` 的 `docs/` 规则忽略这些成果，普通 `git status` 不显示新文档；本次保留现有规则，未强制暂存/提交。任务前已有三份 `docs/plans/` 文档删除原样保留。GitNexus无符号变更不能证明忽略文档已纳入Git，也不能证明运行正确性。
