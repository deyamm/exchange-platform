# 接口及跨语言契约规范

## 1. 文档信息

- 规范标识：API；版本：1.0；核验日期：2026-12-20（Asia/Shanghai）。
- 核验代码基线：master@cbecc5c00e86cd8b2f4d48905f9731debad49b3a。
- 适用范围：Vue↔Java、Java 模块之间及 Java↔Python 的 HTTP/JSON 交换契约。
- 文档状态：正式规范；仅“已生效”规则约束适用的新开发/本次修改，待确认规则不具强制效力；不要求追溯改造全部历史代码。
- 主要依据见第 5 节；级别、来源、设计文件状态及冲突处理统一见 [INDEX](INDEX.md)。

## 2. 规范目标及职责边界

本文件唯一维护交换层标识、响应、分页、时间、单位、状态与兼容规则；模块归属引用 [ARCH-003](architecture.md#arch-003)，数据库类型和算法精度由 database/python 维护。这里只给契约原则，不复制全部业务 API 字段。

## 3. 已有工程实践

Java 对外使用 ApiResponse(code/message/data/requestId/timestamp) 和 PageResult(pageNo/pageSize/total/records)；部分分析结果为 pageNo/pageSize/total/rows 专用结构。Axios 已解包成功 data，兼容无 code 裸响应。Python 内部 API 仍有裸 list/map 和 FastAPI detail 错误，不能统一假定 Java 包装。当前统一分析 V2 由 Java 编译内部计划，Pydantic 用 camelCase 别名和 extra=forbid。

## 4. 开发规范

<a id="api-001"></a>
### API-001：路径与请求归属

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：沿用 /api/v1/collection、/api/v1/analytics 等实际所属前缀及现有动作路径；新接口就近遵循模块风格，不能仅为 REST 风格重命名旧接口。查询条件/分页放既有 query 位置，结构化复杂计算配置使用 body；前端只提交逻辑标识，不传任意 SQL、物理列或 Python 入口。
- 适用范围：新 API 与兼容修改。
- 参考依据：[E1](#api-e1)、[E4](#api-e4)、[ARCH-006](architecture.md#arch-006)。

<a id="api-002"></a>
### API-002：Java 外部响应与客户端解包

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：Java 外部接口复用 ApiResponse，成功 code=0；业务错误当前可为 HTTP 200 + 非零 code，参数绑定校验 HTTP 400，未捕获错误 HTTP 500。前端 API 方法以拦截器解包后的业务类型为返回值，不重复读取 data.data。裸内部响应按明确契约适配，不为了统一外观修改 Python 所有路由。
- 适用范围：Java 公共 Web 接口和前端调用。
- 参考依据：[E2](#api-e2)、[E3](#api-e3)。

<a id="api-003"></a>
### API-003：有界分页与稳定排序

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：pageNo 从 1 开始，声明 pageSize 上限、total 和集合字段；普通 PageResult 用 records，分析分页按专用 rows。分析缓存页长≤200；Dataset 受控行读取上限 2000，不能推广为全系统同一上限。排序仅接受服务端允许字段和 ASC/DESC，定义并列键及空值位置；翻页/排序复用同次结果，过期显式失败，不能隐式重算。
- 适用范围：分页列表、筛选/排行与内部行读取。
- 参考依据：[E1](#api-e1)、[E5](#api-e5)；[PY-006](python.md#py-006)。

<a id="api-004"></a>
### API-004：业务标识及对象引用

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：市场标的传 targetType + 完整 targetCode，稳定业务 code 与数据库 id 分开；不从显示名称或数组位置推断身份。queryId 是临时分析结果引用，resultId 是持久快照引用，requestId 只作追踪；不互换。引用版本时明确对象编码与具体版本，不只传当前名称。
- 适用范围：标的、版本、任务与结果引用。
- 参考依据：[E1](#api-e1)、[E5](#api-e5)、[E6](#api-e6)。

<a id="api-005"></a>
### API-005：时间与历史时点交换

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：现有统一时间分析按 Asia/Shanghai 本地无偏移日期时间交换，日期为日期语义；不得直接混入 Z/偏移值。asOf/effectiveAsOfTime 是可见边界，executedAt 是执行时间，数据时间/报告期/公告可见时间各自保留。现有省略 asOf 的实时入口可用上海当前时间；历史任务必须显式给逻辑时钟，不能走实时兜底。仅公告日期按现有内核次日零点可见，不自行改成当天可见。
- 适用范围：统一时间分析；历史调用按投资概要中的状态及时点设计扩展。
- 参考依据：[E7](#api-e7)、[E8](#api-e8) §4.3、§5～7、§9；[PY-004](python.md#py-004)。

<a id="api-006"></a>
### API-006：数值与空值交换

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：统一表达式数值使用规范化十进制字符串及能力元数据中的 inputScale/outputUnit/displayScale；PERCENT 归一比例与展示百分数必须显式转换且只转换一次，不因 unit 文本再猜尺度。其他详情接口存在 float/百分数，调用适配必须说明。缺失用 null/缺失状态和原因，不以 0、空串或 FALSE 代替；JSON 不输出 NaN/Infinity。金额、权重、数量的新契约逐字段声明单位和表示方式，不默认全接口相同。
- 适用范围：数值、阈值、比例和缺失值跨端传递。
- 参考依据：[E7](#api-e7)、[E9](#api-e9)；计算精度 [PY-005](python.md#py-005)，存储精度 [DB-003](database.md#db-003)。

<a id="api-007"></a>
### API-007：跨语言计划的可信与版本校验

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：Java 以 Dataset/fieldCode 解析内部物理绑定、时间能力与范围，Python 校验模型及契约版本并执行。同步维护 DataServiceClient DTO、Pydantic 别名、返回证据/摘要和 Java 验证逻辑；有限字段不接受静默忽略。当前 schemaVersion=2 与 temporal-v4-report-series 的计算版本不是同一个版本维度，不能混用。
- 适用范围：统一指标分析与内部读数契约。
- 参考依据：[E4](#api-e4)、[E7](#api-e7)、[E9](#api-e9)。

<a id="api-008"></a>
### API-008：错误、受理与终态分离

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：调用方按 HTTP 状态及已约定的业务错误结构判断；内部分析 ValueError→422/detail、超时→504/detail，Java 需适配。异步采集返回受理/运行状态不表示 SUCCESS，最终结果通过回调归集；缺失/UNKNOWN 是有依据的业务结论，不能用空成功吞掉执行异常。不得把校验 4001 当成已确认的登录过期语义。
- 适用范围：跨服务异常与异步执行。
- 参考依据：[E2](#api-e2)、[E4](#api-e4)、[E10](#api-e10)。

<a id="api-009"></a>
### API-009：重复请求与同次结果契约

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：每个有副作用接口说明业务幂等身份、重复成功/冲突/失败后的行为；沿用已有 run request_id、消息 evaluation_key、结果快照摘要等各自语义，不宣称 X-Request-Id 提供通用幂等。分页/回看只读原结果及当次元数据；保存引用本次已执行结果，不能夹带新草稿替代。
- 适用范围：写入、回调、保存和回看。
- 参考依据：[E5](#api-e5)、[E6](#api-e6)；事务实现 [JAVA-005](java.md#java-005)，数据库唯一约束 [DB-004](database.md#db-004)。

<a id="api-010"></a>
### API-010：规划策略计划及决策契约

- 规则级别：MUST。
- 规则来源：已确认设计约束。
- 生效状态：已生效。
- 规则内容：策略执行固定发布版本、实现及依赖，回测只接环境参数，不覆盖策略参数。投资决策区分有效配置、保持配置、无有效决策、失败；清仓应表达为有效配置中的全现金配置，失败、未知、保持不得转换为清仓。运行实例、事件和回测尝试身份分开，过期结果不得覆盖新状态。以上为概要设计 §9.5 的业务语义，具体接口字段及枚举按正式契约维护，当前没有对应运行 API。
- 适用范围：后续策略/回测接口。
- 参考依据：[E8](#api-e8) §4～7、§9、§12。

<a id="api-011"></a>
### API-011：兼容性与契约证据同步

- 规则级别：MUST。
- 规则来源：新增规范建议。
- 生效状态：已生效。
- 规则内容：修改接口时列出前端调用、Java client/DTO、Python 模型、网关和契约测试受影响项，同任务同步必要文档及验证。新增必填、枚举改变、单位/时间/错误语义改变按不兼容变更评审；不能仅凭路径未变认定兼容。已有 contracts/*.yaml 多处为骨架，不以其存在证明字段已覆盖。
- 适用范围：任何接口变化。
- 参考依据：[E11](#api-e11)、[TEST-003](testing.md#test-003)、[ARCH-010](architecture.md#arch-010)。

<a id="api-012"></a>
### API-012：全平台时间与错误码迁移

- 规则级别：SHOULD。
- 规则来源：新增规范建议。
- 生效状态：待确认。
- 规则内容：是否逐步统一所有响应时间为显式偏移格式、划分业务错误码区间及统一 Python 错误包装，需分别评估旧客户端、数据库时间和内部计算兼容，当前不迁移。
- 适用范围：未来公共契约治理。
- 参考依据：API-Q1、API-Q2；[E2](#api-e2)、[E7](#api-e7)。

## 5. 典型参考实现与依据

<a id="api-e1"></a>
- E1：[筛选 Controller](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/ScreeningController.java) — 路径、@Valid、分页、保存/回看入口。
<a id="api-e2"></a>
- E2：[公共异常处理](../../backend/common/common-service-starter/src/main/java/com/exchange/platform/common/server/advice/GlobalExceptionHandler.java) — HTTP/业务错误；相邻 common-core/result/ApiResponse.java 和 page/PageResult.java 为公共响应。
<a id="api-e3"></a>
- E3：[Axios 拦截器](../../frontend/src/utils/http.ts) — 请求追踪、裸响应兼容及成功解包。
<a id="api-e4"></a>
- E4：[Java→Python client](../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java) — 内部路径、DTO；executeTaskRunByServer 是当前采集入口。
<a id="api-e5"></a>
- E5：[分析缓存](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisResultCache.java) — 有界页长、结果类型隔离、TTL、排序索引。
<a id="api-e6"></a>
- E6：[分析快照](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java) — 幂等结果标识、V2 请求/结果/依据及回看。
<a id="api-e7"></a>
- E7：[Python 表达式](../../data-server/app/service/analytics/expression_evaluator.py) — normalized/visible_time/三态、计算版本。
<a id="api-e8"></a>
- E8：[投资研究与管理概要设计 V1.0](../baseline/planned/投资研究与管理概要设计说明_V1.0.md) — 目标执行计划、投资决策、历史时点及模块协作；不表示对应接口已实现。
<a id="api-e9"></a>
- E9：[内部分析模型](../../data-server/app/schemas/analytics/metric_analysis.py) — InternalModel、AnalysisBinding、MetricCapabilities、额外字段拒绝。
<a id="api-e10"></a>
- E10：[内部分析路由](../../data-server/app/api/v1/metric_analysis_api.py) — 422 与 504；采集回调另见 app/service/collection/task_run_service.py。
<a id="api-e11"></a>
- E11：[OpenAPI 骨架](../../contracts/data-service.openapi.yaml) — 当前 paths 为空；不能当作完整契约。

参考入口用于理解对应场景，不代表整个文件的每种历史写法都被推荐。

## 6. 当前实现边界

- ApiResponse.timestamp 使用 LocalDateTime.now()，不是已验证全服务统一时区的实现；API-005 只规定已核验的统一时间分析及明确采用此协议的接口。
- 普通分页 records 与分析 rows 并存；Python 裸响应与 Java 包装并存，应保留契约适配。
- 部分旧 Feign 方法返回 Object/Map，前端存在 Promise<T> | any；不把类型缺口当推荐写法。
- 错误码复用和前端非 200 分支存在历史不一致，不能据此宣称鉴权完备。

## 7. 待确认事项

<a id="api-q1"></a>
- **API-Q1**：公共错误码命名/数值区间与 Python 错误适配尚未统一。影响调用方分支及兼容；建议保留现有协议，为新增业务先定义局部错误清单，统一迁移另审。
<a id="api-q2"></a>
- **API-Q2**：是否全平台迁移带偏移时间、旧 LocalDateTime 的来源时区如何证明待定。影响历史输入与时间比较；建议先固化现有分析 Asia/Shanghai 语义，不直接改旧字段。

## 8. 规范维护要求

规则的级别、来源或生效状态变化按 [INDEX 的维护约定](INDEX.md#maintenance) 留存依据与影响。只维护本文件责任范围；跨文件规则引用其主维护位置。修改共享契约前核对调用方及历史数据，不以本规范授权无关重构或生产数据操作。

