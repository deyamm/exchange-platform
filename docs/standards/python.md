# Python 开发规范

## 1. 文档信息

- 规范标识：PY；版本：1.1；规则更新日期：2026-12-19（Asia/Shanghai）。
- 核验代码基线：master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19。
- 适用范围：data-server/ 的 FastAPI 路由、数据采集、受控读取、分析计算及规划策略运行。
- 文档状态：正式规范；仅“已生效”规则约束适用的新开发/本次修改，待确认规则不具强制效力；不要求追溯改造全部历史代码。
- 主要依据见第 5 节；级别、来源、设计文件状态及冲突处理统一见 [INDEX](INDEX.md)。

## 2. 规范目标及职责边界

本文件维护 Python 内部实现和计算口径；交换结构引用 api，存储对象引用 database，跨层职责引用 architecture，动态代码隔离引用 security。策略/回测部分仅是未来适用的已确认设计约束。

## 3. 已有工程实践

当前以 Python 3.11 环境、FastAPI/Pydantic v2、SQLAlchemy 异步访问、pandas 及数据源库为基础；api/schemas/service/repository/core/tasks/utils 分工。统一时间表达式内核与数据库和应用启动分离，使用 Decimal、有限 DSL、三态和明确的可见边界。详情指标/表现工具仍有 float 和展示百分数，不能视为账户绩效内核。

## 4. 开发规范

<a id="py-001"></a>
### PY-001：目录、命名与类型组织

- 规则级别：SHOULD。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：路由放 app/api，输入输出模型放 schemas，业务/读取编排放 service，持久查询放 repository 或既有受控 reader，连接/注册放 core，采集实现放 tasks，局部计算工具放 utils。模块/函数/变量 snake_case、类 PascalCase、常量 UPPER_SNAKE_CASE；新增公共函数注明关键输入输出类型与 null 语义，不为本任务新增框架或全局类型检查配置。
- 适用范围：Python 新增和修改代码。
- 参考依据：[E1](#py-e1)、[E2](#py-e2)。

<a id="py-002"></a>
### PY-002：路由与业务服务分离

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：FastAPI 路由负责模型绑定、依赖和按接口约定映射错误；计算与 SQL 不散在路由。跨语言模型使用既有 Pydantic 别名/版本约束，统一分析模型拒绝额外字段；不得假定所有旧模型已经 extra=forbid。路由异常遵循 [API-008](api.md#api-008)。
- 适用范围：API 和内部模型。
- 参考依据：[E2](#py-e2)、[E3](#py-e3)。

<a id="py-003"></a>
### PY-003：计算核心与副作用分开

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：复用 expression_evaluator 的纯计算边界：显式输入数据、时间、参数，返回值/状态/依据，不在核心函数连接数据库或读取当前时间。数据读入、回调和持久写由业务服务/采集流水线完成。相同输入、版本和日历应输出一致结果；排序、摘要和并列规则明确，不依赖数据库偶然行序。
- 适用范围：指标内核及可复用算法。
- 参考依据：[E4](#py-e4)、[E5](#py-e5)。

<a id="py-004"></a>
### PY-004：逻辑时间、交易日与可见性

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：沿用 [API-005](api.md#api-005) 的上海时间交换；计算使用显式 effectiveAsOfTime/日历，区分日历周期、报告期和有效交易日线。公告日期按 visible_time 的次日零点可见；披露/修订可见边界不能用 reportPeriod 替代。无未来日历、缺预热或缺历史成员时返回限制/失败，不用今天或当前成员兜底历史计算；实时入口的当前时间默认不得侵入历史核心。
- 适用范围：统一时间计算和历史适配。
- 参考依据：[E4](#py-e4)、[E5](#py-e5)、[E9](#py-e9) §9/12。

<a id="py-005"></a>
### PY-005：数值精度、单位与缺失

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：时间表达式使用 Decimal(str(value))，34 位精度、18 位小数、ROUND_HALF_EVEN，输出 normalized 字符串；拒绝布尔值充数、非有限数和非法运算域。按可信能力元数据处理输入尺度，明确 NUMBER/PERCENT/PRICE 等单位；MISSING/无效计算与 TRUE/FALSE/UNKNOWN 分开，数据不足不作零或假。此规则只约束统一表达式及其扩展，不将 18 位小数强加到账本或详情 float 工具。
- 适用范围：统一分析计算。
- 参考依据：[E4](#py-e4) 的 number/normalized/aggregate/Evaluator；交换与存储分别引用 [API-006](api.md#api-006)、[DB-003](database.md#db-003)。

<a id="py-006"></a>
### PY-006：数据读取的可信绑定与有界执行

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：复用 DatasetReadService/MetricAnalysisService 的可信单表绑定和 SQL 值参数化；schema/table/column 校验引用 [SEC-004](security.md#sec-004)。使用 Java 已编译 readRange 和有限 fallback，只扩展允许的起点，不扩大可见截止；普通行读取页长上限 2000，不能以窗口不足无限回扫。请求完整策略输入时设计专门受控适配，不拼接页面分页冒充全量结果。
- 适用范围：Dataset、指标历史及新调用适配。
- 参考依据：[E5](#py-e5)、[E6](#py-e6)、[E3](#py-e3)。

<a id="py-007"></a>
### PY-007：公共计算复用与有限扩展

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：指标、聚合、条件和三态优先复用 ExpressionEvaluator/MetricAnalysisService；扩展前核对能力声明、单位和现有消费方，同步算法版本与验证样本。详情 indicator/performance 工具只在匹配其排序、样本、百分数及年化假设时复用；占位风险/alpha/beta 和无现金流价格收益不得作为已完成账户绩效。
- 适用范围：新指标、筛选与绩效复用。
- 参考依据：[E4](#py-e4)、[E5](#py-e5)、[E10](#py-e10)。

<a id="py-008"></a>
### PY-008：采集注册与执行上下文

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：新增采集任务按现有 register_all_tasks、Registry 模板/handler 和 BaseCollectTask 流水线接入，执行读取请求中的 frozen execution_context，保持 run_id/dataset_code 及统计。内存 handler 注册不是不可变历史代码制品；BackgroundTasks 受理不是持久任务队列，不能直接用它承诺断电恢复、取消或投资任务隔离。
- 适用范围：采集任务注册、执行和复用判断。
- 参考依据：[E7](#py-e7)、[E8](#py-e8)。

<a id="py-009"></a>
### PY-009：异常与计算失败有明确语义

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：输入不合法、数据不足、计算域无效、超时、系统失败分别处理；已有 TaskRunService 把后台异常转为 FAILED 并回调，不等于回调已可靠送达。纯求值保留状态与诊断，服务执行失败不包装成空成功；取消/失败的部分结果不得用于交易或成功验收。日志包含运行标识及版本，敏感内容和大证据体遵循 [SEC-006](security.md#sec-006)。
- 适用范围：采集、计算和未来任务执行。
- 参考依据：[E3](#py-e3)、[E4](#py-e4)、[E8](#py-e8)。

<a id="py-010"></a>
### PY-010：规划策略运行与状态分离

- 规则级别：MUST。
- 规则来源：已确认设计约束。
- 生效状态：已生效。
- 规则内容：配置策略由通用 Python 类解释结构化配置，自定义实现接管标准四阶段或使用综合策略，不建设独立阶段注册/任意流程编排。Java 编译计划，Python 构造上下文；按 runInstanceId+策略版本隔离跨事件状态，scratch 不跨事件，状态更新与决策按事件提交，未成交不能变成实际持仓。决策状态引用 [API-010](api.md#api-010)。
- 适用范围：后续策略/回测运行框架。
- 参考依据：[E9](#py-e9) §3～5。

<a id="py-011"></a>
### PY-011：规划实现注册与安全加载

- 规则级别：MUST。
- 规则来源：已确认设计约束。
- 生效状态：已生效。
- 规则内容：Python 工程注册与单文件上传进入同一受控检查和不可变制品登记流程；正式执行从指定版本制品加载，不从开发模块取最新。历史版本不存在时明确拒绝，不自动升级；加载/参数自定义校验/契约测试也受 [SEC-007](security.md#sec-007) 隔离约束。当前 Registry 不提供此能力。
- 适用范围：未来自定义策略。
- 参考依据：[E9](#py-e9) §7/8。

<a id="py-012"></a>
### PY-012：计算注释与证据保留

- 规则级别：SHOULD。
- 规则来源：新增规范建议。
- 生效状态：已生效。
- 规则内容：复杂公式说明单位、输入顺序、样本条件、时间可见性、无效域和舍入依据；记录可核验的计算版本、实际数据时间及输入摘要，不能只写算法名称。对可变外部来源说明复现限制；结果回看使用保存的依据，不在展示时重新计算。
- 适用范围：公共计算与历史结果。
- 参考依据：[E4](#py-e4)、[E5](#py-e5)、[TEST-006](testing.md#test-006)。

<a id="py-013"></a>
### PY-013：可读格式、文档字符串及有限拆分

- 规则级别：MUST。
- 规则来源：已确认设计约束（2026-12-19用户明确要求）。
- 生效状态：已生效。
- 规则内容：Python遵循PEP 8，使用4空格缩进和LF换行；顶层类/函数、类内方法及逻辑段落用适当空行分隔。长参数、容器和复杂表达式使用括号按语义换行，不将条件、循环、异常处理和多个独立语句压成一行；不为满足行宽改变SQL、配置、消息等字符串的实际内容。类和函数/方法使用简洁docstring说明职责和关键语义，并为资源拥有与清理、跨服务调用、并发、时间/数值等关键过程补充原因及边界注释。可使用本地已有格式工具，不为单次整理引入格式框架；格式和注释调整不改变控制流、副作用及业务契约，也不拆出无实际职责或复用价值的类和包装函数。按照中文开发人员的表达习惯直接撰写中文注释，而不是先组织英文再翻译成中文。
- 适用范围：新增及本次修改的Python业务、工具和测试代码。
- 参考依据：本次明确整理要求；现有职责、纯计算及证据语义见 PY-001/002/003/012。

## 5. 典型参考实现与依据

<a id="py-e1"></a>
- E1：[Conda 环境清单](../../data-server/environment.yml) — 现有环境来源，未证明干净机器可复现；不摘录本机 prefix。
<a id="py-e2"></a>
- E2：[FastAPI 启动](../../data-server/main.py) — lifespan 连接 Redis 和注册采集任务，完整启动有外部依赖。
<a id="py-e3"></a>
- E3：[分析模型](../../data-server/app/schemas/analytics/metric_analysis.py) — camelCase、extra=forbid、读取范围与能力。
<a id="py-e4"></a>
- E4：[纯表达式内核](../../data-server/app/service/analytics/expression_evaluator.py) — Decimal、可见时间、窗口/三态与稳定摘要。
<a id="py-e5"></a>
- E5：[分析服务](../../data-server/app/service/analytics/metric_analysis_service.py) — history_sql、读取范围、输入与结果依据组织。
<a id="py-e6"></a>
- E6：[Dataset reader](../../data-server/app/service/analytics/dataset_read_service.py) — 值查询/标准行、标识符和参数化 SQL。
<a id="py-e7"></a>
- E7：[采集 Registry](../../data-server/app/core/registry.py) — 内存模板与 handler 字典；不是代码版本服务。
<a id="py-e8"></a>
- E8：[后台执行](../../data-server/app/service/collection/task_run_service.py) — 异常→FAILED 和 Java 结果回调；相关 pipeline 在 app/tasks/pipeline。
<a id="py-e9"></a>
- E9：[投资技术设计](../baseline/planned/投资研究与管理技术设计说明书_V1.0.md) — 策略/历史执行/隔离为目标约束。
<a id="py-e10"></a>
- E10：[展示计算复用边界](../knowledge/capabilities/metric-temporal-screening.md) — CAP-12；源码 app/utils/performance_utils.py 与 indicator_utils.py。

参考入口用于理解对应场景，不代表整个文件的每种历史写法都被推荐。

## 6. 历史差异及例外

- 旧 repository/详情工具中存在 float、datetime 默认和混合返回，不能据此改变统一表达式 Decimal/历史时点口径。
- Python Registry 可覆盖同名 handler，缺持久代码制品、运行构建保留和可靠任务租约；策略框架、安全沙箱和账户内核尚未实现。
- environment.yml 为已有 Conda 导出，与运行包版本/缺少依赖声明存在差异；未发现独立 requirements.txt/pyproject.toml，不虚构 pytest/ruff/mypy 流程。
- 当前范围常读最新成员，Dataset 多为当前态；已有 availableTime 过滤不等于所有来源已可完整历史复现。

## 7. 待确认事项

<a id="py-q1"></a>
- **PY-Q1**：不可变运行构建、SDK/公共计算版本保留和依赖解析方式未定。影响旧版本加载与复现；建议与制品方案一起确认，按缺失显式失败处理。
<a id="py-q2"></a>
- **PY-Q2**：详情价格表现与未来账户绩效的共享口径、数据覆盖及精度边界需确认；建议只复用契合的局部公式/图表，账户/回测共享新内核的具体参数按设计 §13/17.3 落实。

## 8. 规范维护要求

规则的级别、来源或生效状态变化按 [INDEX 的维护约定](INDEX.md#maintenance) 留存依据与影响。只维护本文件责任范围；跨文件规则引用其主维护位置。修改共享契约前核对调用方及历史数据，不以本规范授权无关重构或生产数据操作。


2026-12-19增量：按用户明确要求新增PY-013，约束本次及后续授权修改的可读格式、必要注释与有限拆分；不授权批量改写历史文件或调整业务行为。
