# 指标聚合能力与数据集时间元数据简化方案

> 类型：标准版，共享接口重构，按最终形态实施；本次交付仅为方案。
> 来源：用户在本会话明确的设计要求；源码、说明文档用于核实现状，不作为新增需求。
> Evidence verified at commit 99a4be32c5d6f383140ee8268c017c6bee85993e; GitNexus index refreshed this session (`gitnexus-docker analyze --index-only --pdg`)，工作树内容检查为 current。
> Evidence provenance schema 2; global dirty digest 20d060bad574c9283968dcc587269c62e98138c82c96960e2b0b44a1ddc8bd22; cited-path manifest 58 sorted entries; exact generated plan path excluded。
> 限制：全文检索构建失败；部分 Java 方法和语句块无法解析，图与 PDG 不承担完整性证明。以当前工作树源码为准，不覆盖已有未提交改动。

## 1. 目标与范围

[verified] 用户要求：数值尺度在入库时统一，不保留 `valueScale`；聚合方法只由字段数据类型和粗粒度指标语义决定；财务专属时间元数据只对财务数据集开放；所有数据集复用数据粒度等通用配置；使用结构化控件；直接改最终模型，不设计兼容迁移；遵守语言格式并添加中文注释。

[inferred] 最终分工：Dataset 提供来源时间事实；AppMetric 仅新增一个可编辑的 `semanticType`；服务端解析字段类型并生成只读能力；计算器保留数学、取数和资源校验。累计、同比、季度、收盘等细粒度业务分类不再决定聚合权限。

本次实施范围包含 Java 采集与分析服务、Vue/TypeScript、Python、初始 DDL、测试和说明文档。数据库批量清理、存量转换、兼容别名、双读双写、历史回填均不在方案内。实施不自动操作现有业务数据库。

## 2. 当前行为

- [verified] `DatasetMetadataDefinition.java:13` 已定义 BUSINESS:data_granularity，值为 JSON；`data_time_field` 同样位于 BUSINESS。现有页面已用“单位＋间隔”和字段下拉控件维护它们，JSON 只是后端存储形式。
- [verified] `DatasetDetailPage.vue:264` 过滤 EXTENSION；后台仍允许保存 EXTENSION:custom_properties。`DatasetServiceImpl.java:496` 解析该属性的 temporalCapabilities，但 `metadataValue` 在 `:555` 固定查询 STORAGE，正常扩展属性读不到；`:683` 的 BUSINESS:data_time_field 统计读取也受同一问题影响。
- [verified] `MetricAnalysisService.java:334` 拆分 Dataset 的公共能力、fields 覆盖和 calendar；`:469` 验证只能收窄；`:485` 按细粒度经济语义限制聚合；Python `expression_evaluator.py:402` 重复校验，Vue 编辑器再次过滤。
- [verified] `AppMetric.java:21` 仅绑定 datasetCode/fieldCode、单位等；`DataTypeFieldView.java:9` 已提供 fieldType；指标表单已只读显示绑定字段类型，适合新增一个粗语义下拉框。
- [verified] `expression_evaluator.py:544` 对输入乘 valueScale，`:584` 又对比较常量做尺度换算；删除尺度配置必须同时删除两条路径。`TagIntegrationTest.java:389` 的百分比夹具目前用 20/21/25/30 表示 20%/21%/25%/30%。

## 3. 最终架构与数据归属

```mermaid
flowchart LR
  D[Dataset：分类、粒度、时间字段] --> R[服务端类型与时间解析]
  F[财务专属：公告、可选修订] --> R
  M[AppMetric：来源字段、语义类型、单位] --> R
  C[公共日历注册表] --> R
  R --> V[只读能力接口与结构化编辑器]
  R --> P[受控执行计划]
  P --> E[Python 取数与统一计算]
```

[inferred] 保留 `dataset_metadata` 与现有 `items` 保存接口，不新建一张能力表；不再从 custom_properties 读取分析设置，也不把细粒度字段覆盖挪到另一个 JSON 中。AppMetric.metricCategory 是现有业务展示分类，不能用它判断来源数据集是否为财务类。

[verified] DataTopic/DataType/Dataset 当前相关实体与视图没有稳定的财务类别属性；topic 编码和 label 是可维护业务数据。因此新增 BUSINESS:dataset_category，值 GENERAL/FINANCIAL，作为财务表单和后端校验的共同依据。它不是新增一套主题树。

## 4. GitNexus 与直接影响范围

- [graph] `status --json`：索引提交与 HEAD 一致，`contentDrift.status=current`、`coveredFiles=804`、runner identity current；运行器为 Docker 中 GitNexus 1.6.12。刷新只执行一次 index-only，不修改源码或生成上下文文件。
- [graph] `query 'DatasetServiceImpl MetricAnalysisService effectiveCapabilities assertCapabilities' --repo exchange-platform` 定位到类，但部分路径内容异常；`context DatasetServiceImpl --file ...` 找到该类而未提供有效方法列表。
- [graph] 方法级 impact 两次均 not found；改用 `impact MetricAnalysisService --kind Class --direction upstream --depth 3 --include-tests`，返回 `direct=10, impactedCount=14`。这些是调用/导入节点，不等同于 10 个业务功能。
- [inferred] d=1 全量处理：MetricValueQueryServiceImpl 构造器及文件是同一路径，需切换能力解析；AlertRuleServiceImpl 保存校验需共用新解析器；Screening/Ranking/Comparison 保持 evaluate/dependencies/values 外部入口并回归；TagService 只使用 map 工具，不改标签业务；AlertRuleLifecycleIntegrationTest、AlertRuleTestFixture、TagIntegrationTest 更新新模型夹具。
- [verified] 源码另确认 `AlertMessageServiceImpl.java:130` 是运行时计算调用者；`AnalysisExecutionContextFactory.java:42` 冻结显示元数据，需要附带新类型、语义与时间配置证据。AnalysisResultCache 使用 queryId 保存不可变结果，不因本次简化重构 Redis 分页实现。
- [graph] `impact DatasetServiceImpl --kind Class` 返回 0 且 UNKNOWN，不能解释为没有调用者；`trace` 使用明确构造器 UID 仍 no_path。实际 Controller → Service → DTO/Feign → 分析编译 → Python 的链路由已读源码确认。

## 5. 语句级约束与工具边界

[graph] 对 Java `MetricAnalysisService` 的第 500 行调用 `impact --mode pdg --direction upstream`，得到 `pdg-no-block-at-line`、`affectedStatementCount=0`；返回的 callgraph-bridge 不是语句依赖。此次不提供虚构的 PDG slice，也不继续修复分析器。

以下为源码约束，不标注为 PDG 边：

1. [verified] 元数据保存当前逐 item 验证；新增财务条件后必须先把已存值与请求项合并为“保存后的完整状态”，再做分类、字段与粒度验证，最后事务内写入。不能让 items 顺序改变结果。
2. [verified] 公告时间过滤位于 SQL 的窗口截断之前；修订排序发生于可见记录中，重构必须保留此顺序。
3. [verified] Java 编译器把执行身份和最终 bindings 纳入 planHash；Python核对完整性。新策略及时间映射必须进入最终计划和证据。
4. [verified] 输入和常量分别有尺度换算；两处同步删除。禁止保留一个无效的 `valueScale=1` 字段作为替代。
5. [verified] 原值、显式年度采样、连续 ALL 观察不同；财务原值仍取最新已披露报告，不能因默认粒度为 YEAR 就自动筛掉季度报告。

## 6. 最终设计

### 6.1 Dataset 结构化元数据

以下为拟采用的最终键，均在现有 BUSINESS 分组中维护；“通用”表示所有 Dataset 的维护界面均提供，不表示每个数据集必须有时间序列。

| 元数据键 | 页面名称与控件 | 适用范围 | 规则 |
| --- | --- | --- | --- |
| dataset_category | 数据集类别，下拉：普通/财务 | 全部 | GENERAL/FINANCIAL；新建来源登记时初始化 GENERAL，用户可显式选择财务 |
| data_granularity | 数据粒度，现有“单位＋间隔”控件 | 全部 | 复用已有键；间隔是严格正整数，HALF_YEAR 中文显示半年；特殊粒度不填间隔 |
| data_time_field | 数据时间字段，下拉；财务类显示“报告期字段” | 全部 | 复用已有键，财务期间以此为唯一权威来源，不另加 period_field |
| calendar_code | 交易日历，下拉，可空 | 全部 | 只选择后端注册表的 code/name，不填写表名或列名；财务报告期计算无需日历 |
| financial_available_time_field | 公告时间字段，下拉 | 仅财务 | 财务配置保存时必填，必须是当前版本 DATE/DATETIME/TIMESTAMP 字段 |
| financial_revision_field | 修订排序字段，下拉，可空 | 仅财务 | 选择整数版本或日期时间字段；不增加“是否有修订”开关 |

[inferred] 不新增“第几季度”配置：从记录的报告期日期计算；公告字段的实际值来自源数据。报告期选择 DATE；DATETIME/TIMESTAMP 可作为期间字段时须规范到日期，且报告期值必须为所选周期的合法期间末日。无需用户同时设置 availableDateOnly：DATE 公告按次日零时可见，DATETIME/TIMESTAMP 按上海时区精确时刻可见；修订字段为空时仍按可见公告时间排序，不宣称来源没有修订。

[inferred] 财务粒度仅允许 QUARTER/HALF_YEAR/YEAR、interval=1，与当前报告期引擎一致；普通数据集保留既有粒度选择。设置为财务时要求完整的粒度、报告期和公告字段。选择字段同时检查当前 DataTypeVersion 与 StorageColumnMapping；保存阶段检查逻辑字段，执行阶段再次确认物理映射。

[inferred] 页面类别切换使用编辑态即时显隐；GENERAL→FINANCIAL 显示财务配置，切回 GENERAL 清空编辑态财务值。后端按有效分类拒绝普通数据集传入非空财务属性；财务→普通时事务内删除已保存财务属性；不允许以只隐藏控件代替服务端校验。重复 key 请求拒绝；无关元数据部分更新不意外清空粒度或时间字段。

[inferred] 保留现有 `items.metadataValue` 字符串传输和 data_granularity 的内部 JSON 序列化，用户只操作控件；不要求重做全部元数据 API。新增选择控件配置和字段类型过滤，明确 `fieldCode` 是逻辑字段编码，不接受用户提交物理列。

### 6.2 财务分类和日历的最小实现

[inferred] `dataset_category` 不从 AppMetric.metricCategory、主题中文名、物理 schema 或字段名猜测。这个小型枚举是本期明确的权威分类；不扩展主题树和采集任务业务分类体系。

[inferred] 日历使用拟新增的后端类型化注册表 `DatasetCalendarProperties`，按配置前缀 `collection.dataset.calendars` 集中维护 code/name、可信 dataSourceCode/storageType/schema/table/日期列/开市列/市场列/市场值，以及可选 annualizationPeriods。部署配置可采用 YAML；Dataset 页面只展示下拉，不编辑任何 JSON。注册表解析进入执行 DTO，日历数据源使用与普通来源相同的引擎许可与标识符校验，不能只信 schema 相同。

[inferred] 在现有 DatasetController 增加静态 `GET /api/v1/collection/monitor/datasets/metadata-options`，返回分类及日历 code/name；无注册日历时选项为空，不伪造工作日历，不强制提供某张假定存在的 exchange_calendar 表。新 endpoint 由已有 monitor/queryApi 调用。无需新建日历 CRUD 页面或数据库表。

[inferred] 保留当前一次执行一份公共交易日历的边界，仅在表达式实际需要日历时装入计划。不同日历且需要共同交易轴时仍给出明确错误；多市场分组计算是独立后续任务。普通日线 DATE + 已选择交易日历时沿用 17:30 收盘就绪约定；精确时间来源按实际时间过滤，不把所有普通数据集都视为收盘行情。

### 6.3 AppMetric 只新增粗语义属性

[inferred] 新增可编辑 `semanticType`：NUMBER、PERCENT、PRICE、AMOUNT、QUANTITY；`dataType` 自动从绑定字段类型规范化为 NUMBER/DATE/DATETIME/TEXT/BOOLEAN，不存一份可编辑副本。numeric 字段在表单默认 NUMBER，可选其余语义；非数值字段语义为空并禁用语义控件。切换字段后检查兼容性，服务端执行同样校验。

[inferred] AppMetric.unit 保留为展示及比较单位，不根据其自由文本 `%/元/股` 猜测语义。物理类型 SMALLINT/INT/BIGINT/DECIMAL/NUMERIC/FLOAT/DOUBLE 等映射 NUMBER，DATE/TIMESTAMP 等映射对应日期类型；BIT/BOOLEAN 不作为数值；未知类型不给数值聚合选项。

建议本期采用以下统一方法规则，算术规则不再检查累计、同比、季度或指标编码：

| dataType | semanticType | 方法 | GEO_AVG 模式 |
| --- | --- | --- | --- |
| NUMBER | NUMBER/PRICE/AMOUNT/QUANTITY | NONE/AVG/SUM/MIN/MAX/GEO_AVG/CGR | VALUE |
| NUMBER | PERCENT | NONE/AVG/SUM/MIN/MAX/GEO_AVG | VALUE/GROWTH_FACTOR |
| DATE/DATETIME/TEXT/BOOLEAN | 空 | NONE | 无 |

[assumed] PERCENT 不开放 CGR 是沿用上一轮建议的粗分类方案，本次作为实施默认，不再区分 ROE、同比或涨跌幅；若产品决定全部开放，只调整该类型的一行规则及对应测试，不增加细分类。日期 MIN/MAX 暂不新增，因为现有实现是数值算法。

[inferred] 聚合方法唯一规则表放在 analytics-api 的拟新增 `MetricAggregationPolicy` 中，配置查询、Java 编译和提醒保存共同调用；规则结果以受控方法列表和几何模式列表传给 Python，Python验证所选方法属于已编译列表，保留计算域判断，不再维护第二套经济分类规则。前端不自行隐藏 CGR 或按 growthChain 决定模式。配置解析与执行均按服务端真实指标信息计算，客户端不能通过修改列表扩大权限。

### 6.4 capabilities 成为只读视图

[inferred] 删除维护模型和执行通道中的 `temporalCapabilities` 嵌套配置、fields 覆盖、valueBasis/valueKind/growthChain/valueScale/revisionPolicy。units/bases/methods 不再持久化。后端新增类型化 `DatasetTemporalMetadataView`、`MetricCapabilitiesView` 与 `MetricCapabilityResolver`；名称为拟新增类型，职责分别是来源时间事实、公开能力、统一组装与验证。

能力查询保留现有 `GET /api/v1/analytics/metric-values/{metricCode}/capabilities` 路径，最终返回形态示意如下（JSON 仅用于说明 API，不是人工编辑页面）：

```json
{
  "dataType": "NUMBER",
  "semanticType": "AMOUNT",
  "methods": ["NONE", "AVG", "SUM", "MIN", "MAX", "GEO_AVG", "CGR"],
  "geometricModes": ["VALUE"],
  "periods": [
    {"unit": "QUARTER", "bases": ["REPORT_PERIOD"]},
    {"unit": "HALF_YEAR", "bases": ["REPORT_PERIOD"]},
    {"unit": "YEAR", "bases": ["REPORT_PERIOD"]}
  ],
  "defaultPeriod": {"unit": "QUARTER", "basis": "REPORT_PERIOD"},
  "outputUnit": "元"
}
```

[inferred] periods 将合法的 unit/basis 配对返回，替代两个容易产生非法笛卡尔积的数组。它由源粒度与实际引擎支持生成：财务季度→季/半年/年，半年→半年/年，年度→年；不推导更细频率。普通日线可按现有交易轴/有效日线/周月等采样规则提供周期；月度、年度来源同频直接用已有期间末日，不再错误地把月末源日期当成某个交易日去查。缺少所需日历时不提供相应时间周期，直接调用执行端则返回明确的缺失来源错误。

[inferred] 普通数据粒度 interval≠1、SECOND/MINUTE/HOUR 或 TICK/EVENT/SNAPSHOT/STATIC 不被静默当作完整日线；本期不新增分钟聚合、任意间隔重采样或财年算法，只提供可执行的最新原值。对无时间字段的数据集，维护页面仍可保存其他信息，但用于当前时间分析时报告“尚未配置可执行时间来源”，不伪造日期。

[inferred] methods 表示算法适用范围，periods 表示当前来源支持的时间轴；来源不完整时可以返回方法规则但不允许界面生成缺失窗口的聚合请求。最新原值不受默认采样周期强制过滤。已有 ALL 观察不支持跳过缺失的 TRADE_BAR，属于明确的计算语义，继续保留。

### 6.5 取消业务禁令，保留计算与取数条件

| 现有限制或属性 | 最终处理 |
| --- | --- |
| 累计流量禁止 SUM、季度/半年 CGR | 删除；操作人员自行判断业务意义 |
| RATIO 与 GROWTH_RATE 的细分类禁令 | 删除；只使用统一 PERCENT 粗规则 |
| GEO 增长因子必须声明不重叠 growthChain | 删除；PERCENT 指标由操作人员选择模式 |
| Dataset 方法列表及字段只能收窄 | 删除整套声明与覆盖机制 |
| valueScale 对源值和常量做乘法 | 两处均删除；仅 Decimal 解析、格式化，不做隐式缩放 |
| 参数结构、窗口上限、有限数值、数学输入域 | 保留；当前对数 GEO 要求值或因子为正，CGR 首尾为正且 N 期需 N+1 点 |
| 公告时点、修订选择、缺失期、ALL 三态 | 保留 |
| 日历完整性、采样/观察轴兼容、输出单位兼容 | 保留；不引入隐式对齐或自动换汇 |
| 并发、超时、输入输出点数保护、计划身份校验 | 保留 |

[inferred] 百分比规范形态是比例值，例如 20% 入库为 0.20。API 中原值、聚合值和常量均使用这一规范值；本期输入框明确提示“20% 输入 0.20”，避免另建一条页面缩放逻辑。既有只展示百分号的界面需同步标签说明；若展示为 20%，仅展示格式乘 100，不反写输入或计算协议。金额、数量同样采用已规范源单位，不再有分析层尺度兜底。

[inferred] 数值结果继续用十进制字符串传输。非数值 NONE 必须按 dataType 走原值路径，不再依赖 valueKind=TEXT：DATE/DATETIME 输出规范 ISO 字符串，TEXT 保持文本，BOOLEAN 保持布尔值；Java 仅对 NUMBER 做 BigDecimal 校验。前端非数值条件限定到当前支持的相等、集合、空值操作，不新增日期有序比较；比较器按类型处理，避免把文本“001”当数字1。派生 CGR/GROWTH_FACTOR 输出语义为 PERCENT，原值和普通聚合继承输入类型及单位。

### 6.6 执行 DTO、证据与最终 DDL

[inferred] `MetricDatasetConfigView` 增加不含物理定位的时间元数据；`MetricDatasetExecutionView` 用类型化时间元数据及字段类型映射替代 Map temporalCapabilities，保留 fields 逻辑到物理列映射，避免无关的统一行读取和主数据发布一起重构。类型从当前固定 DataTypeVersion 获取，按 Dataset 批量加载 metadata，禁止按每个指标重复查库。

[inferred] 执行计划 `bindings[].temporal` 只表达 periodColumn、按财务分类解析的 availabilityColumn/availabilityMode、可选 revisionColumn、原始频率与默认时间轴；这些是已解析的后端执行字段。`bindings[].metrics[]` 携带 dataType、semanticType、methods、geometricModes、outputUnit，不再出现用户维护的 capabilities 覆盖 Map。Python Pydantic DTO 明确字段、拒绝未知字段。公共 calendar 由注册表装配，不从数据集扩展 JSON 获取。

[inferred] 分析定义和条件表达式维持现有 schemaVersion=2 及 method/window/samplePeriod 形式，不新增旧形态适配；更改 Java/Python calculationVersion 为同一个新值（建议 `temporal-v3-typed-policy`），将新类型、规则和时间来源纳入 planHash、输入指纹与冻结显示元数据。无需迁移旧缓存或保存结果，也不修改 Redis 缓存策略。

[inferred] 在初始 `V1__application_config_management.sql` 的 app_metric 定义中直接增加 `semantic_type VARCHAR(32)`（数值指标必填的规则由服务验证，非数值可空），同步所有夹具插入与创建语句。元数据键新增不需要改 dataset_metadata 表结构。不开新增 ALTER/backfill 脚本，不执行已有库重建，不顺手清理其他历史列。

### 6.7 修改规范与中文注释

- Java：遵守 Java17 与既有分包，明确导入、4空格缩进、正常换行和括号；不增加一行多个语句、压缩构造器或大段全限定名。对新增/实质修改的类、枚举、DTO字段、公开和关键私有方法写中文 Javadoc；分类合并校验、类型映射、可见时间、日历解析等关键过程解释原因和边界。
- Python：PEP8、4空格、清晰类型提示；新增/实质修改模块、类和方法使用中文 docstring；解释公告过滤先于截断、无尺度运算及数学域错误，不逐行复述代码。
- Vue/TypeScript：沿用 `<script setup lang="ts">`、类型化请求/响应、computed/watch；以现有 Prettier/ESLint 配置为格式权威；组件职责、表单显隐、切换清理、竞态请求和保存合并加中文注释/JSDoc，移除受影响路径的无必要 any。
- SQL：新增列写中文 COMMENT。只格式化本次涉及文件和范围，不全仓格式化；测试保持可读、中文注释说明场景，不把生产实现压缩为难审查的一行。

## 7. 实施顺序

1. **定义最终契约。** 新增 DatasetCategory、规范化数据类型、MetricSemanticType、统一方法策略和类型化时间/能力 DTO；确定新 calculationVersion，补核心策略测试。新类型先独立落地，原业务仍可编译；不增加兼容分支。
2. **打通 Dataset 元数据和结构表单。** 扩展 DatasetMetadataDefinition、DatasetServiceImpl 的保存后整体验证、显式 group/key 读取与批量加载；同步 metadata-options、日历注册表、DatasetDetailPage 和 queryApi/types。`metadataValue` 改为明确分组参数时，更新 STORAGE:table_name、BUSINESS:data_time_field 统计等全部调用；最终不再调用 custom_properties 解析。
3. **打通 AppMetric 语义主档。** 同步实体、保存请求、视图、转换器、服务校验、初始 DDL、表单和 TS 类型；在 SQL 夹具中补语义列。字段类型继续只读派生，数值/非数值切换校验完整。
4. **切换统一能力解析与 Java 执行编译。** 配置接口、提醒保存、执行编译共用 MetricCapabilityResolver/MetricAggregationPolicy；删除 effectiveCapabilities 和旧业务禁令；保留 map/json/dependencies/values 等共享入口。把新接口切换、Python DTO和计算器消费、相关最小夹具更新作为同一个协调变更提交，避免提交一个 Java/Python 不一致的可运行版本。
5. **完成 Python 与编辑器的最终形态。** 删除输入、常量、证据中的 valueScale 与 growthChain 等旧字段；实现规范化原值类型路径；完善财务与普通周期读取；编辑器按 periods/methods/geometricModes 渲染并正确初始化、切换和清空参数。Java NUMBER结果校验与Python结果类型一致。补多端契约和页面行为测试。
6. **统一回归与清理。** 更新所有相关百分比夹具与快照说明，跑 §8 检查，执行 GitNexus detect_changes；只在最终形态稳定后更新计算版本相关断言及文档，不反复刷新相同基线。检查旧字段不再进入新的配置、能力、执行及证据通道。无业务数据库操作、无兼容迁移任务。

每步完成前审查已有工作树改动，不能还原当前 client/ 包迁移等用户工作。第4步涉及接口切换的子步骤须一起提交并验证，不为制造独立提交而增加临时双读协议。

## 8. 测试策略与命令

当前仅制定方案，以下是实施验收项，不表示已经运行或通过。

| 层次／位置 | 必须覆盖的输入 → 行为 → 结果 |
| --- | --- |
| 新增 data-collection 的 DatasetServiceImpl 元数据测试 | 普通数据集只提供通用配置；伪造非空财务项被拒绝；财务项与分类项换序结果相同；财务转普通删除专属项；缺公告字段事务回滚；部分更新不清空既有值；重复key拒绝 |
| 同一测试的字段验证 | DATE报告期、DATE公告、DATETIME公告、整数修订通过；文本公告/失效字段/缺物理映射在相应阶段失败；数据粒度小数间隔拒绝 |
| 新增保存→执行绑定集成测试 | 真正调用保存方法，把 BUSINESS 分类/粒度/时间/财务属性写入测试元数据存储，再调用 getDatasetsForMetricExecution，断言类型化结果；不能直接mock最终DTO绕过读取 |
| 新增指标策略/保存测试；现有 MetricAnalysisServiceTest.java | 粗语义完整方法矩阵；累计利润AMOUNT允许AVG/SUM/季度CGR；同比PERCENT与ROE相同规则；非数值只能NONE；不匹配语义拒绝；配置接口/提醒保存/执行三者规则一致 |
| data-server/tests/test_expression_evaluator.py | 替换已有累计SUM/CGR拒绝测试，改为有效输入得到正确值；保持几何域、CGR正端点/N+1、ALL缺失为UNKNOWN；PERCENT 0.20求和/平均/增长因子准确，无growthChain声明；数值与常量不缩放；文本001/日期/布尔原值不进数值路径 |
| data-server/tests/test_metric_analysis_service.py；MetricReaderMySqlTest.java | 新DTO拒绝旧/未知字段；公告过滤在窗口截断之前；DATE次日可见、DATETIME精确；修订可选且排序稳定；源月度同频不依赖月末交易日；日历来源许可、休市日与覆盖检查 |
| frontend/tests/temporal-metric.test.cjs；新增 dataset/appmetric 表单测试 | 财务分类显隐与字段类型过滤；切分类/换字段清理；数据粒度结构控件保存及回显HALF_YEAR；语义下拉、只读数据类型；按periods显示合法配对；增长因子无需growthChain；20%提示0.20；无能力请求竞态覆盖 |
| AlertRule/Tag/Analysis 回归 | 更新TagIntegrationTest及MySQL夹具中的百分比为比例值；连续三年严格>0.20仍不等价于平均；缺年UNKNOWN不清除状态；筛选、排行、对比、提醒共用结果、分页和证据完整 |

数值验收样例：季度累计利润 `[10,30,60]` 的 SUM=100、AVG=100/3；AMOUNT 连续三季度 `[100,110,121]`、CGR窗口2得到0.10；PERCENT `[0.20,-0.10]` 增长因子几何均值约0.039230484541326376。不得转换为单季利润或自动排除这些计算。

已确认 Maven/Node 命令与依赖结构；默认 python3 为3.8，不适用于本项目。已检查 `/home/deyam/anaconda3/envs/py311/bin/python` 是3.11，能导入所需Pydantic2/SQLAlchemy2/FastAPI/httpx。实施阶段使用：

```bash
mvn -f backend/pom.xml -pl data-collection/data-collection-server,data-analytics/data-analytics-server -am test
node --test frontend/tests/temporal-metric.test.cjs frontend/tests/alert-rule.test.cjs frontend/tests/analysis-pagination.test.cjs
npm --prefix frontend run build
```

Python 测试指定工作目录 `data-server`，执行：

```bash
/home/deyam/anaconda3/envs/py311/bin/python -m unittest discover -s tests -v
```

新增 frontend 测试文件按实际名称加入 node --test；不声称现有 frontend/tests/temporal-metric.test.cjs 覆盖 Dataset 表单。格式检查从 frontend 目录使用本地 Prettier/ESLint，仅指定修改的文件；新增集合测试不写仅匹配源码字符串的断言。

临时 MySQL 集成验收使用已有 MetricReaderMySqlTest 机制，需 mysqld：`mvn -f backend/pom.xml -pl data-analytics/data-analytics-server -am test -Danalytics.alert.mysql.integration=true -Danalytics.python=/home/deyam/anaconda3/envs/py311/bin/python`；不连接项目业务库。Python模块路径应沿用当前测试启动所需的 cwd/PYTHONPATH=data-server 约定。

## 9. 风险与影响控制

- [inferred] 最大功能风险是只删除Java细业务禁令而Python/提醒保存仍拒绝；必须用同一指标、同一表达式贯穿配置、保存、执行三条入口验证。
- [inferred] 尺度规范后旧夹具会产生100倍差异；输入值、常量、显示提示、测试证据一起改，尤其TagIntegrationTest的20%阈值。取消valueScale不代表允许百分比表示混用。
- [inferred] 财务分类是元数据权限边界，不是计算业务禁令；服务端根据保存后完整状态验证，不信前端显隐或请求顺序。类型转换和公告时间决定截至语义，不能回退到报告期代替公告时点。
- [inferred] 财务修订若源表覆盖旧记录而没有历史版本，配置无法恢复历史；本期不构建采集历史仓库，也不宣称可精确回溯被覆盖的数据。
- [inferred] 非数值结果需同步Java校验、Python原值、比较器、界面条件，否则数据类型策略看似支持NONE但运行时仍失败。
- [inferred] 日历保留单一公共交易轴，多市场混用不能被“删除capabilities”掩盖。日历物理定位集中在受控配置中，公开接口不泄露连接配置。
- [inferred] 批量读取Dataset元数据避免新增N+1；本期不改有界查询、并发和缓存策略，不主张未经测量的性能收益。
- [verified] 图d1涉及的10个节点已在§4逐项归类；主数据来源解析仍消费fields映射，因此该映射保持，避免扩大SourceBindingResolver/统一行读取器的改动。

## 10. 预计修改文件

路径采用仓库相对路径；下表已有文件均已定位并阅读，拟新增类型和测试明确标为新增，不表示当前存在。

| 文件／目录 | 责任与关键改动 |
| --- | --- |
| backend/data-collection/data-collection-api/.../enums/DatasetMetadataDefinition.java | 新增结构化键，声明财务适用范围；保留通用粒度/时间字段 |
| backend/data-collection/data-collection-api/.../response/execution/MetricDatasetConfigView.java、MetricDatasetExecutionView.java | 类型化时间元数据、当前字段类型；移除temporalCapabilities Map |
| backend/data-collection/data-collection-api/.../response/execution/（新增 DatasetTemporalMetadataView 等） | 分类、粒度、财务时间逻辑字段与公开日历选项DTO |
| backend/data-collection/data-collection-api/.../enums/（新增 DatasetCategory） | GENERAL/FINANCIAL权威枚举 |
| backend/data-collection/data-collection-server/.../service/impl/DatasetServiceImpl.java | updateMetadata整体校验；metadataValue显式group；批量解析执行信息和统计读取 |
| backend/data-collection/data-collection-server/.../controller/DatasetController.java | metadata-options静态选项接口 |
| backend/data-collection/data-collection-server/.../service/support/（新增 DatasetCalendarProperties） | 后端日历注册、验证和解析；不引入日历CRUD |
| backend/data-analytics/data-analytics-api/.../enums/及response/（新增语义枚举、聚合策略、能力DTO） | 唯一粗类型方法规则与公开能力结构 |
| backend/data-analytics/data-analytics-api/.../request/AppMetricSaveRequest.java、response/AppMetricView.java | semanticType保存和回显 |
| backend/data-analytics/data-analytics-server/.../entity/AppMetric.java、converter/MetricConverter.java、service/impl/AppMetricServiceImpl.java | 语义持久化、转换和字段类型校验 |
| backend/data-analytics/data-analytics-server/.../service/support/MetricAnalysisService.java、（新增 MetricCapabilityResolver） | 统一能力解析、删除fields覆盖和细业务禁令，编译受控计划，数值类型校验 |
| backend/data-analytics/data-analytics-server/.../service/impl/MetricValueQueryServiceImpl.java、AlertRuleServiceImpl.java | 查询与保存均复用解析器；删除旧Map能力路径 |
| backend/data-analytics/data-analytics-server/.../service/support/AnalysisExecutionContextFactory.java | 冻结新类型、语义和来源时间证据 |
| backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V1__application_config_management.sql | 直接修改初始app_metric定义，添加semantic_type |
| frontend/src/config/datasetMetadataDefinitions.ts、views/collectionMonitor/dataset/DatasetDetailPage.vue、api/monitor/queryApi.ts、types/execution/entity.ts | 控件、财务显隐、选项接口与类型化保存 |
| frontend/src/views/appconfig/appmetric/AppMetricFormDialog.vue、types/appmetric/entity.ts、constants.ts | 语义类型下拉、字段切换与请求类型 |
| frontend/src/types/metricAnalysis.ts、components/common/MetricExpressionEditor.vue、MetricConditionEditor.vue | 新能力结构、配对周期、方法/模式、非数值条件与比例值提示 |
| data-server/app/schemas/analytics/metric_analysis.py、service/analytics/metric_analysis_service.py、expression_evaluator.py | 类型化协议、可见/修订取数、唯一策略消费、删除尺度和细业务逻辑 |
| backend/data-analytics/.../src/test/java/.../service/相关夹具与测试 | 策略、提醒、标签、SQL reader与完整执行契约回归 |
| backend/data-collection/data-collection-server/src/test/java/.../（新增元数据与绑定测试） | 保存→读取真实链路、分类和字段约束；不是mock最终DTO |
| frontend/tests/temporal-metric.test.cjs、（新增 dataset-metadata/appmetric-form 测试）；data-server/tests/test_expression_evaluator.py、test_metric_analysis_service.py | 交互、公式、时间语义和无尺度回归 |
| docs/guides/shared-temporal-metric-conditions.md | 删除手写temporalCapabilities JSON教程，改为最终表单与规范尺度说明 |

未列为必须修改的调用方（TagService、筛选、排行、对比、提醒调度、缓存）保持当前接口与行为，按§8回归；只有测试发现旧能力字段的实际耦合时才做最小适配。

## 11. 可复用实施上下文

下方 JSON 是执行上下文与精确证据快照；这是方案文档内部资料，不是产品的 JSON 编辑入口。

```json
{
  "implementation_context": {
    "task_summary": "最终形态简化聚合规则和Dataset时间元数据；无尺度、无细业务禁令、无页面JSON编辑、无迁移。",
    "acceptance_criteria": [
      "方法仅取决于source dataType与AppMetric.semanticType",
      "通用粒度和时间字段复用；仅财务允许公告与修订配置且API验证",
      "输入及常量均无valueScale；百分比0.20表示20%",
      "保存到执行绑定、公式、表单和共享业务回归通过",
      "符合语言格式规范且类/方法/关键流程有中文注释"
    ],
    "evidence_provenance": {
      "schema_version": 2,
      "head_commit": "99a4be32c5d6f383140ee8268c017c6bee85993e",
      "generated_plan_path": "docs/plans/2026-12-04-gitnexus-plan-simplify-metric-temporal-capabilities.md",
      "global_dirty_digest": {
        "algorithm": "sha256",
        "canonicalization": "gitnexus-evidence-provenance-v2 NUL-framed UTF-8 records",
        "value": "20d060bad574c9283968dcc587269c62e98138c82c96960e2b0b44a1ddc8bd22"
      },
      "cited_path_manifest": [
        {
          "path": "AGENTS.md",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:b9f900c0ba068dea73b33d4bfa69d7b8e804f0bb34c683aeb0c153c85bd9272a",
          "index_digest": "sha256:b9f900c0ba068dea73b33d4bfa69d7b8e804f0bb34c683aeb0c153c85bd9272a",
          "worktree_digest": "sha256:b9f900c0ba068dea73b33d4bfa69d7b8e804f0bb34c683aeb0c153c85bd9272a",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/request/AppMetricSaveRequest.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:a191408d5a36bbca51a812265d4216901e3e4412720a6a920a6c1f1ab5fccb16",
          "index_digest": "sha256:a191408d5a36bbca51a812265d4216901e3e4412720a6a920a6c1f1ab5fccb16",
          "worktree_digest": "sha256:a191408d5a36bbca51a812265d4216901e3e4412720a6a920a6c1f1ab5fccb16",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/response/AppMetricView.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:7755a2560da8a88abdcd6db12625d0958bc8caf257667073e68621c3d2e3bb67",
          "index_digest": "sha256:7755a2560da8a88abdcd6db12625d0958bc8caf257667073e68621c3d2e3bb67",
          "worktree_digest": "sha256:7755a2560da8a88abdcd6db12625d0958bc8caf257667073e68621c3d2e3bb67",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/client/CollectionDatasetMetadataClient.java",
          "object_kind": {
            "head": "absent",
            "index": "absent",
            "worktree": "absent",
            "untracked": "regular"
          },
          "state": "untracked",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "absent",
          "index_digest": "absent",
          "worktree_digest": "absent",
          "untracked_digest": "sha256:0f4dee7dacdd582a95da3a37dc3cbb44769dc941ffeb87759c8bd1073984cc4d"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/converter/MetricConverter.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:a6b5d4f6bb0852dc3bb2e40e3765c0b9882e0424e5b4023274c4f7c83d764912",
          "index_digest": "sha256:a6b5d4f6bb0852dc3bb2e40e3765c0b9882e0424e5b4023274c4f7c83d764912",
          "worktree_digest": "sha256:a6b5d4f6bb0852dc3bb2e40e3765c0b9882e0424e5b4023274c4f7c83d764912",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/entity/AppMetric.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:3a0faf2b38d57898fb7f3e1700a90af9e4a3d7b1f901aa300191a842dc4316a9",
          "index_digest": "sha256:3a0faf2b38d57898fb7f3e1700a90af9e4a3d7b1f901aa300191a842dc4316a9",
          "worktree_digest": "sha256:3a0faf2b38d57898fb7f3e1700a90af9e4a3d7b1f901aa300191a842dc4316a9",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:7383ce0683747c52071da47f573b4c34ae2c33799ee5e91faee37c52bc5578cd",
          "index_digest": "sha256:7383ce0683747c52071da47f573b4c34ae2c33799ee5e91faee37c52bc5578cd",
          "worktree_digest": "sha256:7383ce0683747c52071da47f573b4c34ae2c33799ee5e91faee37c52bc5578cd",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertMessageServiceImpl.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:99a909330306cccd03fef1aaefe2e1db04ca1f5c0921e525a4d0a192d9f3fe63",
          "index_digest": "sha256:99a909330306cccd03fef1aaefe2e1db04ca1f5c0921e525a4d0a192d9f3fe63",
          "worktree_digest": "sha256:99a909330306cccd03fef1aaefe2e1db04ca1f5c0921e525a4d0a192d9f3fe63",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertRuleServiceImpl.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:b65492dc07b4381da566ed532b292de672f8356247677f9f153df16ad5460cb1",
          "index_digest": "sha256:b65492dc07b4381da566ed532b292de672f8356247677f9f153df16ad5460cb1",
          "worktree_digest": "sha256:7d054b4e900be48eaa22a819645fe50706c6de011dade714bb2e51c7df4254b2",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AppMetricServiceImpl.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:bb8ef95334a44f540ec79ae30e17f9ab8faf7b31bd709d75dc2de4b3ff14ea63",
          "index_digest": "sha256:bb8ef95334a44f540ec79ae30e17f9ab8faf7b31bd709d75dc2de4b3ff14ea63",
          "worktree_digest": "sha256:d71571d19b566c93cf6c48354408967479d57b84f5878faada66746415e092af",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ComparisonServiceImpl.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:06dade0a2dbde1d5116fdd9454b15ec0b51925184a72fbd315dacdcbf5ff0ae2",
          "index_digest": "sha256:06dade0a2dbde1d5116fdd9454b15ec0b51925184a72fbd315dacdcbf5ff0ae2",
          "worktree_digest": "sha256:06dade0a2dbde1d5116fdd9454b15ec0b51925184a72fbd315dacdcbf5ff0ae2",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:b6a200ff95cd52842a6a5abb66089a241d87a5d99fda03c2dd1db4bdc5b7903b",
          "index_digest": "sha256:b6a200ff95cd52842a6a5abb66089a241d87a5d99fda03c2dd1db4bdc5b7903b",
          "worktree_digest": "sha256:e882220cdb1af38a466172e52bba8b1f196864668b24422059f943f785dd62c3",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/RankingServiceImpl.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:815db11f54a467cba1cc991bebd76ebcb57f9949b10b87de0fc6c1c1689140c6",
          "index_digest": "sha256:815db11f54a467cba1cc991bebd76ebcb57f9949b10b87de0fc6c1c1689140c6",
          "worktree_digest": "sha256:815db11f54a467cba1cc991bebd76ebcb57f9949b10b87de0fc6c1c1689140c6",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:0e5b7ce65960e73f6b14914c1fe677ec9d351b42281efa6bf26355f658dc330a",
          "index_digest": "sha256:0e5b7ce65960e73f6b14914c1fe677ec9d351b42281efa6bf26355f658dc330a",
          "worktree_digest": "sha256:0e5b7ce65960e73f6b14914c1fe677ec9d351b42281efa6bf26355f658dc330a",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisExecutionContextFactory.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:54e8dfbf9b09c80bf10e642100ccc39490983b85cf79cfde8692401f9addc29c",
          "index_digest": "sha256:54e8dfbf9b09c80bf10e642100ccc39490983b85cf79cfde8692401f9addc29c",
          "worktree_digest": "sha256:14d79fcbfc1b11e188ede5d6472d12da813b00d0f61449650daf5b6282b17f4d",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisResultCache.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:b9c8eb0800bf9cad6e67cafebf86527245744e6de7369cb74093fe5000081a67",
          "index_digest": "sha256:b9c8eb0800bf9cad6e67cafebf86527245744e6de7369cb74093fe5000081a67",
          "worktree_digest": "sha256:2cac5ea6329b1f4264c864056c819bf7ba869a705897d947a6e4a42cce65a49a",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:33325b8db5549965e8fc6b1f5751fa4c62bc1f6088d6d59ed6c2071465926da1",
          "index_digest": "sha256:33325b8db5549965e8fc6b1f5751fa4c62bc1f6088d6d59ed6c2071465926da1",
          "worktree_digest": "sha256:504bef931e47ffb9be885f8ff8dfab426cfec8678dc3419748552e14c4945947",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V1__application_config_management.sql",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:022d96bb418304358ff49c61d866a3c344a6f1e580ed044859c7d651929d3aec",
          "index_digest": "sha256:022d96bb418304358ff49c61d866a3c344a6f1e580ed044859c7d651929d3aec",
          "worktree_digest": "sha256:022d96bb418304358ff49c61d866a3c344a6f1e580ed044859c7d651929d3aec",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertRuleMySqlFixture.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:558c99afd71c1688d8ef1afb9402160f3aff91c7239792dc62719bc20e5b9382",
          "index_digest": "sha256:558c99afd71c1688d8ef1afb9402160f3aff91c7239792dc62719bc20e5b9382",
          "worktree_digest": "sha256:558c99afd71c1688d8ef1afb9402160f3aff91c7239792dc62719bc20e5b9382",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:e7f1993c866f95b357d45dae744ecd30771f2d6a0d0a844b6298367d5c3ecbf0",
          "index_digest": "sha256:e7f1993c866f95b357d45dae744ecd30771f2d6a0d0a844b6298367d5c3ecbf0",
          "worktree_digest": "sha256:58b5e8827fdab19f84d03de64e65a49e892ba15c0780640d33877322600bca4e",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricReaderMySqlTest.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:42bba4d5e1d51bd67e27f7bbda47107847695ded043af13b3001fede233c22b7",
          "index_digest": "sha256:42bba4d5e1d51bd67e27f7bbda47107847695ded043af13b3001fede233c22b7",
          "worktree_digest": "sha256:42bba4d5e1d51bd67e27f7bbda47107847695ded043af13b3001fede233c22b7",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TagIntegrationTest.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:e4e997f3725a4b9a574b71075b6d47ac02e83d3285688e09d6220e832956229b",
          "index_digest": "sha256:e4e997f3725a4b9a574b71075b6d47ac02e83d3285688e09d6220e832956229b",
          "worktree_digest": "sha256:4e536448ffb52745075b0ed28b27d063bab3fe8b5c04a7dba49fe0573962fcba",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/enums/DatasetMetadataDefinition.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:fdabbadc53243257b844a9dddd1f007b4eacf41ee54a6f2f27d942a1c6ca765d",
          "index_digest": "sha256:fdabbadc53243257b844a9dddd1f007b4eacf41ee54a6f2f27d942a1c6ca765d",
          "worktree_digest": "sha256:fdabbadc53243257b844a9dddd1f007b4eacf41ee54a6f2f27d942a1c6ca765d",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/request/execution/DatasetMetadataUpdateRequest.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:70fd471383cc987f6f1ff77d6bd0b04c581f9121d8500f2d302d18c63f539a90",
          "index_digest": "sha256:70fd471383cc987f6f1ff77d6bd0b04c581f9121d8500f2d302d18c63f539a90",
          "worktree_digest": "sha256:70fd471383cc987f6f1ff77d6bd0b04c581f9121d8500f2d302d18c63f539a90",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/response/dataType/DataTypeFieldView.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:c4e5204d3af2dd6c1786cd17d2b9c9e7357a2a5c728d401f1019ddb9032f2ed3",
          "index_digest": "sha256:c4e5204d3af2dd6c1786cd17d2b9c9e7357a2a5c728d401f1019ddb9032f2ed3",
          "worktree_digest": "sha256:c4e5204d3af2dd6c1786cd17d2b9c9e7357a2a5c728d401f1019ddb9032f2ed3",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/response/execution/DatasetView.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:712c00207345943ad26e7e2276e9a55cd69dca096b7b70d957b0ca32af00eca1",
          "index_digest": "sha256:712c00207345943ad26e7e2276e9a55cd69dca096b7b70d957b0ca32af00eca1",
          "worktree_digest": "sha256:712c00207345943ad26e7e2276e9a55cd69dca096b7b70d957b0ca32af00eca1",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/response/execution/MetricDatasetConfigView.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:93abc1e1322613e211e8ab2569137bd6e57d01f7070f8112c4333a5f43d4f5dc",
          "index_digest": "sha256:93abc1e1322613e211e8ab2569137bd6e57d01f7070f8112c4333a5f43d4f5dc",
          "worktree_digest": "sha256:93abc1e1322613e211e8ab2569137bd6e57d01f7070f8112c4333a5f43d4f5dc",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/response/execution/MetricDatasetExecutionView.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:5edabf66f017d9987e2860a9b5d1d29fc14b28c599fbdfc376dab5a4d19a67ad",
          "index_digest": "sha256:5edabf66f017d9987e2860a9b5d1d29fc14b28c599fbdfc376dab5a4d19a67ad",
          "worktree_digest": "sha256:5edabf66f017d9987e2860a9b5d1d29fc14b28c599fbdfc376dab5a4d19a67ad",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-server/pom.xml",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:3b2e47ae2670e32b69a22df1609ce022af6ac1889812a4182cfc47beb4fc51df",
          "index_digest": "sha256:3b2e47ae2670e32b69a22df1609ce022af6ac1889812a4182cfc47beb4fc51df",
          "worktree_digest": "sha256:3b2e47ae2670e32b69a22df1609ce022af6ac1889812a4182cfc47beb4fc51df",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/controller/DatasetController.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:af998ff3aee93dc9b4477b6ceb5608c6c387fd7cabd5e4f7f327d2cd81caef62",
          "index_digest": "sha256:af998ff3aee93dc9b4477b6ceb5608c6c387fd7cabd5e4f7f327d2cd81caef62",
          "worktree_digest": "sha256:af998ff3aee93dc9b4477b6ceb5608c6c387fd7cabd5e4f7f327d2cd81caef62",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/entity/dataTopic/DataTopic.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:bff272b5cd69151a2dc071834a722320184da0f84457e743da88499de8e9201b",
          "index_digest": "sha256:bff272b5cd69151a2dc071834a722320184da0f84457e743da88499de8e9201b",
          "worktree_digest": "sha256:bff272b5cd69151a2dc071834a722320184da0f84457e743da88499de8e9201b",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/entity/dataType/DataType.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:12749d786d29643775491cd4cd38403df95cbeee0eab0fcacad645424513e4b5",
          "index_digest": "sha256:12749d786d29643775491cd4cd38403df95cbeee0eab0fcacad645424513e4b5",
          "worktree_digest": "sha256:12749d786d29643775491cd4cd38403df95cbeee0eab0fcacad645424513e4b5",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:32ff47fb10943e7e5fbdacb706ae7bee8e78ffc71bb3f7a9ae80a9bb56ab8285",
          "index_digest": "sha256:32ff47fb10943e7e5fbdacb706ae7bee8e78ffc71bb3f7a9ae80a9bb56ab8285",
          "worktree_digest": "sha256:09a14b9cf144528fa72f3b28e3f93f5c865f298aa562c671d24ca8e99130660d",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-collection/data-collection-server/src/main/resources/db/migration/V26__create_dataset_metadata_table.sql",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:f27811b82f638d12d7bf24fbab3df9a3f7643babaac0331fd587beea3cc2cd2c",
          "index_digest": "sha256:f27811b82f638d12d7bf24fbab3df9a3f7643babaac0331fd587beea3cc2cd2c",
          "worktree_digest": "sha256:f27811b82f638d12d7bf24fbab3df9a3f7643babaac0331fd587beea3cc2cd2c",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/pom.xml",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:e53f6d8ae28dade458d73960d101679a296ed092a7e4c3b9508ab3f6151bc109",
          "index_digest": "sha256:e53f6d8ae28dade458d73960d101679a296ed092a7e4c3b9508ab3f6151bc109",
          "worktree_digest": "sha256:e53f6d8ae28dade458d73960d101679a296ed092a7e4c3b9508ab3f6151bc109",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/schemas/analytics/metric_analysis.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:f6e9abaa9486227d9eeb273fe86b7eb73639bccfd151c2a20a2011e30761248e",
          "index_digest": "sha256:f6e9abaa9486227d9eeb273fe86b7eb73639bccfd151c2a20a2011e30761248e",
          "worktree_digest": "sha256:f6e9abaa9486227d9eeb273fe86b7eb73639bccfd151c2a20a2011e30761248e",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/service/analytics/expression_evaluator.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:4433d69848299c46f5c7104ba3104e6cadfb0db25463e119106c37e90ff32034",
          "index_digest": "sha256:4433d69848299c46f5c7104ba3104e6cadfb0db25463e119106c37e90ff32034",
          "worktree_digest": "sha256:4433d69848299c46f5c7104ba3104e6cadfb0db25463e119106c37e90ff32034",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/service/analytics/metric_analysis_service.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:c355c4dd96240ed8faa6d0e8aec6c5f82ea1f43762e5995c9b16b2236cf3eccb",
          "index_digest": "sha256:c355c4dd96240ed8faa6d0e8aec6c5f82ea1f43762e5995c9b16b2236cf3eccb",
          "worktree_digest": "sha256:c355c4dd96240ed8faa6d0e8aec6c5f82ea1f43762e5995c9b16b2236cf3eccb",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/environment.yml",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:b0b7d7ab110b2bec5b15b54d0c8f6ab63da8c6de714e3c5f4efcc8f3981c359e",
          "index_digest": "sha256:b0b7d7ab110b2bec5b15b54d0c8f6ab63da8c6de714e3c5f4efcc8f3981c359e",
          "worktree_digest": "sha256:b0b7d7ab110b2bec5b15b54d0c8f6ab63da8c6de714e3c5f4efcc8f3981c359e",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/tests/test_expression_evaluator.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:a14223bf038edd40b14f0be8a670ee0ec1933e27e9605e82a3475da0ad1fa11a",
          "index_digest": "sha256:a14223bf038edd40b14f0be8a670ee0ec1933e27e9605e82a3475da0ad1fa11a",
          "worktree_digest": "sha256:a14223bf038edd40b14f0be8a670ee0ec1933e27e9605e82a3475da0ad1fa11a",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/tests/test_metric_analysis_service.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:8148f00a646638dc9ba12bd5c462034fea6aae12a25033eb878f0accb3a55da0",
          "index_digest": "sha256:8148f00a646638dc9ba12bd5c462034fea6aae12a25033eb878f0accb3a55da0",
          "worktree_digest": "sha256:8148f00a646638dc9ba12bd5c462034fea6aae12a25033eb878f0accb3a55da0",
          "untracked_digest": "absent"
        },
        {
          "path": "docs/guides/shared-temporal-metric-conditions.md",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:e109f56710be1339e79bd45bf55f3bbb5d8af57093fe4406bc5858b9dc235f66",
          "index_digest": "sha256:e109f56710be1339e79bd45bf55f3bbb5d8af57093fe4406bc5858b9dc235f66",
          "worktree_digest": "sha256:e109f56710be1339e79bd45bf55f3bbb5d8af57093fe4406bc5858b9dc235f66",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/.eslintrc.js",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:5d36af42c26eab21df3df399ff3fc599fea7f84be911f89c839b7a1e0a6b7726",
          "index_digest": "sha256:5d36af42c26eab21df3df399ff3fc599fea7f84be911f89c839b7a1e0a6b7726",
          "worktree_digest": "sha256:5d36af42c26eab21df3df399ff3fc599fea7f84be911f89c839b7a1e0a6b7726",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/.prettierrc.js",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:c983bac97a5f0b59bc78a3a726e9bc3b1828ae41aeb7f2a37e46dcd867d3b452",
          "index_digest": "sha256:c983bac97a5f0b59bc78a3a726e9bc3b1828ae41aeb7f2a37e46dcd867d3b452",
          "worktree_digest": "sha256:c983bac97a5f0b59bc78a3a726e9bc3b1828ae41aeb7f2a37e46dcd867d3b452",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/package.json",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:99dd2dbab04a519711b8ad738ea5c1a1348a81d9d95018eef2cd4fc4056917df",
          "index_digest": "sha256:99dd2dbab04a519711b8ad738ea5c1a1348a81d9d95018eef2cd4fc4056917df",
          "worktree_digest": "sha256:99dd2dbab04a519711b8ad738ea5c1a1348a81d9d95018eef2cd4fc4056917df",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/api/appmetric/appMetricApi.ts",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:4d0204c7d3f83bba537203b5da543ecc60bf1f8db6b531de05d162a9f59d53b2",
          "index_digest": "sha256:4d0204c7d3f83bba537203b5da543ecc60bf1f8db6b531de05d162a9f59d53b2",
          "worktree_digest": "sha256:4d0204c7d3f83bba537203b5da543ecc60bf1f8db6b531de05d162a9f59d53b2",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/api/monitor/queryApi.ts",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:01f8f57765089637688d1aa699d7c96c8a41c84cecf02f1e790d7ce5eaca5529",
          "index_digest": "sha256:01f8f57765089637688d1aa699d7c96c8a41c84cecf02f1e790d7ce5eaca5529",
          "worktree_digest": "sha256:01f8f57765089637688d1aa699d7c96c8a41c84cecf02f1e790d7ce5eaca5529",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/components/common/MetricConditionEditor.vue",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:165005186bca1c4efbc21c224a30d61a1079c7a214aa314d890a6ae580279b50",
          "index_digest": "sha256:165005186bca1c4efbc21c224a30d61a1079c7a214aa314d890a6ae580279b50",
          "worktree_digest": "sha256:01eb657b0f72631e4acb791818c41891029493484b9220f6ac4148639b348c9a",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/components/common/MetricExpressionEditor.vue",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:9104407ef370202b5fddcd2fa7d557ec9046e5f9a627ebe06af8fe18a240dd0a",
          "index_digest": "sha256:9104407ef370202b5fddcd2fa7d557ec9046e5f9a627ebe06af8fe18a240dd0a",
          "worktree_digest": "sha256:47313869c7dabed1b23ab8cba621131815dd89d4be30978233022e647e29a62a",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/config/datasetMetadataDefinitions.ts",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:93d7e256440c437956488071be6a74c4bbc9e6ad420ccead77cb8b71873bccb6",
          "index_digest": "sha256:93d7e256440c437956488071be6a74c4bbc9e6ad420ccead77cb8b71873bccb6",
          "worktree_digest": "sha256:93d7e256440c437956488071be6a74c4bbc9e6ad420ccead77cb8b71873bccb6",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/types/appmetric/constants.ts",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:7c4c5ea7de613391bb12422a38207fefe17bc973993002e4dc66cc8f0a5b2be3",
          "index_digest": "sha256:7c4c5ea7de613391bb12422a38207fefe17bc973993002e4dc66cc8f0a5b2be3",
          "worktree_digest": "sha256:7c4c5ea7de613391bb12422a38207fefe17bc973993002e4dc66cc8f0a5b2be3",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/types/appmetric/entity.ts",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:1814a021e08772ebf9d946f7aa846f585169796aa40f18ab48ecfa204c665fb6",
          "index_digest": "sha256:1814a021e08772ebf9d946f7aa846f585169796aa40f18ab48ecfa204c665fb6",
          "worktree_digest": "sha256:1814a021e08772ebf9d946f7aa846f585169796aa40f18ab48ecfa204c665fb6",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/types/execution/entity.ts",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:309711fa1ad9efeab33bb9901e64992620c44d3d54e7117c95cda36588e5d1ae",
          "index_digest": "sha256:309711fa1ad9efeab33bb9901e64992620c44d3d54e7117c95cda36588e5d1ae",
          "worktree_digest": "sha256:309711fa1ad9efeab33bb9901e64992620c44d3d54e7117c95cda36588e5d1ae",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/types/metricAnalysis.ts",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "unstaged",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:6ffc4a3a916549d78397cdac561eff596c2e16841302d3006e2d6ccf7aa60670",
          "index_digest": "sha256:6ffc4a3a916549d78397cdac561eff596c2e16841302d3006e2d6ccf7aa60670",
          "worktree_digest": "sha256:82e7b811272af817d9392129c48e0126baf91acc2b9b81e09f3274910dd43b1a",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/views/appconfig/appmetric/AppMetricFormDialog.vue",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:d137a004b96bcddd0a58b253f78c73d1b55dcd5e01965f51930abf7609fdf9fe",
          "index_digest": "sha256:d137a004b96bcddd0a58b253f78c73d1b55dcd5e01965f51930abf7609fdf9fe",
          "worktree_digest": "sha256:d137a004b96bcddd0a58b253f78c73d1b55dcd5e01965f51930abf7609fdf9fe",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/views/collectionMonitor/dataset/DatasetDetailPage.vue",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:47ee9b880308277ce8af3c755b989ed8f649c608d9992c72946b9d366f4a94c9",
          "index_digest": "sha256:47ee9b880308277ce8af3c755b989ed8f649c608d9992c72946b9d366f4a94c9",
          "worktree_digest": "sha256:47ee9b880308277ce8af3c755b989ed8f649c608d9992c72946b9d366f4a94c9",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/tests/alert-rule.test.cjs",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:94abdaa82bdaf3470b84c31ba189f33f3f0626c5ff14af4553ffb391eb6851f2",
          "index_digest": "sha256:94abdaa82bdaf3470b84c31ba189f33f3f0626c5ff14af4553ffb391eb6851f2",
          "worktree_digest": "sha256:94abdaa82bdaf3470b84c31ba189f33f3f0626c5ff14af4553ffb391eb6851f2",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/tests/temporal-metric.test.cjs",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:99d9c3b3302ef23c344b10c7c46017a7f3d237567985ffcb56f58cdc4b233e7d",
          "index_digest": "sha256:99d9c3b3302ef23c344b10c7c46017a7f3d237567985ffcb56f58cdc4b233e7d",
          "worktree_digest": "sha256:99d9c3b3302ef23c344b10c7c46017a7f3d237567985ffcb56f58cdc4b233e7d",
          "untracked_digest": "absent"
        }
      ]
    },
    "primary_symbols": [
      {
        "symbol": "DatasetServiceImpl",
        "file": "backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java",
        "lines": "238-275,435-500,555-643",
        "role": "元数据写入与来源解析"
      },
      {
        "symbol": "MetricAnalysisService",
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java",
        "lines": "316-403,468-532",
        "role": "执行编译与现有业务禁令"
      },
      {
        "symbol": "MetricValueQueryServiceImpl",
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java",
        "lines": "51-78",
        "role": "能力查询与统一入口"
      },
      {
        "symbol": "AppMetricServiceImpl",
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AppMetricServiceImpl.java",
        "lines": "80-117,172-223",
        "role": "指标定义保存校验"
      },
      {
        "symbol": "Evaluator",
        "file": "data-server/app/service/analytics/expression_evaluator.py",
        "lines": "382-430,493-604",
        "role": "算法执行、尺度、原值与比较"
      }
    ],
    "related_symbols": [
      {
        "symbol": "AlertRuleServiceImpl",
        "relationship": "CALLS/source-derived",
        "relevance": "保存校验需要同步"
      },
      {
        "symbol": "ScreeningServiceImpl/RankingServiceImpl/ComparisonServiceImpl",
        "relationship": "IMPORTS/CALLS",
        "relevance": "共享依赖、表达式和结果入口回归"
      },
      {
        "symbol": "TagService",
        "relationship": "IMPORTS",
        "relevance": "仅map工具调用，不重构标签业务"
      },
      {
        "symbol": "AlertMessageServiceImpl",
        "relationship": "CALLS/source-derived",
        "relevance": "运行时提醒计算入口"
      },
      {
        "symbol": "MetricDatasetExecutionView",
        "relationship": "DTO",
        "relevance": "保持fields映射，新增来源时间类型"
      }
    ],
    "execution_path": [
      "Dataset metadata form → updateMetadata有效状态验证 → dataset_metadata",
      "Dataset execution DTO + AppMetric → MetricCapabilityResolver → public capabilities",
      "请求表达式 → Java统一策略验证与计划编译 → Python可见历史读取 → Evaluator → 完整结果身份验证"
    ],
    "pdg_constraints": [],
    "architectural_patterns": [
      {
        "pattern": "枚举白名单元数据+结构化UI",
        "example_location": "backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/enums/DatasetMetadataDefinition.java",
        "usage_guidance": "复用BUSINESS粒度和时间字段，不编辑JSON文本"
      },
      {
        "pattern": "固定Dataset版本字段快照",
        "example_location": "backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/response/execution/MetricDatasetConfigView.java",
        "usage_guidance": "数据类型从当前绑定字段派生，不保存可编辑副本"
      }
    ],
    "files_to_modify": [
      {
        "file": "backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java",
        "symbols": [
          "updateMetadata",
          "metadataValue",
          "toMetricDatasetExecutionView"
        ],
        "intended_change": "结构化元数据整体验证、显式分组读取及执行绑定"
      },
      {
        "file": "backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/enums/DatasetMetadataDefinition.java",
        "symbols": [
          "DatasetMetadataDefinition"
        ],
        "intended_change": "通用及财务专属键"
      },
      {
        "file": "backend/data-collection/data-collection-api/src/main/java/com/exchange/platform/collection/api/response/execution/MetricDatasetExecutionView.java",
        "symbols": [
          "MetricDatasetExecutionView"
        ],
        "intended_change": "类型化来源元数据替换旧能力Map"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/entity/AppMetric.java",
        "symbols": [
          "AppMetric"
        ],
        "intended_change": "持久化semanticType"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AppMetricServiceImpl.java",
        "symbols": [
          "saveOrUpdateMetric",
          "validateMetricRequest"
        ],
        "intended_change": "粗语义保存校验"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java",
        "symbols": [
          "temporalCapabilities"
        ],
        "intended_change": "返回统一派生能力"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java",
        "symbols": [
          "evaluate",
          "effectiveCapabilities",
          "assertCapabilities"
        ],
        "intended_change": "删除覆盖与业务禁令，编译最终计划"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertRuleServiceImpl.java",
        "symbols": [
          "AlertRuleServiceImpl"
        ],
        "intended_change": "提醒保存复用统一规则"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisExecutionContextFactory.java",
        "symbols": [
          "create"
        ],
        "intended_change": "冻结类型与语义证据"
      },
      {
        "file": "frontend/src/views/collectionMonitor/dataset/DatasetDetailPage.vue",
        "symbols": [
          "editableSections",
          "openEdit",
          "save"
        ],
        "intended_change": "结构化财务显隐和控件"
      },
      {
        "file": "frontend/src/views/appconfig/appmetric/AppMetricFormDialog.vue",
        "symbols": [
          "selectedField",
          "rules"
        ],
        "intended_change": "语义下拉及字段切换"
      },
      {
        "file": "frontend/src/types/metricAnalysis.ts",
        "symbols": [
          "TemporalCapabilities"
        ],
        "intended_change": "只读methods/geometricModes/periods"
      },
      {
        "file": "frontend/src/components/common/MetricExpressionEditor.vue",
        "symbols": [
          "methods",
          "units",
          "bases"
        ],
        "intended_change": "按新能力渲染"
      },
      {
        "file": "frontend/src/components/common/MetricConditionEditor.vue",
        "symbols": [
          "observationUnits",
          "constantText"
        ],
        "intended_change": "合法观察轴、类型及比例提示"
      },
      {
        "file": "data-server/app/schemas/analytics/metric_analysis.py",
        "symbols": [
          "AnalysisBinding",
          "AnalysisMetric"
        ],
        "intended_change": "类型化内部协议"
      },
      {
        "file": "data-server/app/service/analytics/metric_analysis_service.py",
        "symbols": [
          "history_sql",
          "MetricAnalysisService"
        ],
        "intended_change": "公告过滤、修订与类型化计划"
      },
      {
        "file": "data-server/app/service/analytics/expression_evaluator.py",
        "symbols": [
          "Evaluator",
          "aggregate"
        ],
        "intended_change": "删除细业务/尺度路径，原值按类型处理"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V1__application_config_management.sql",
        "symbols": [],
        "intended_change": "最终初始DDL增加semantic_type"
      },
      {
        "file": "docs/guides/shared-temporal-metric-conditions.md",
        "symbols": [],
        "intended_change": "更新为结构化表单操作说明"
      }
    ],
    "tests": [
      {
        "file": "backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java",
        "status": "new",
        "scenarios": [
          "分类整体验证、请求换序、财务转普通清理",
          "保存→元数据读取→执行DTO，不能mock最终绑定",
          "字段类型、版本变更、日历选项和无效映射"
        ]
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricAnalysisServiceTest.java",
        "scenarios": [
          "粗类型策略和新计划契约",
          "累计利润SUM/AVG/季度CGR可执行",
          "配置、提醒保存、执行能力一致"
        ]
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/TagIntegrationTest.java",
        "scenarios": [
          "0.20阈值、连续三年、UNKNOWN状态"
        ]
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/MetricReaderMySqlTest.java",
        "scenarios": [
          "SQL可见过滤顺序、新DTO与可选版本"
        ]
      },
      {
        "file": "data-server/tests/test_expression_evaluator.py",
        "scenarios": [
          "替换累计禁令测试",
          "无尺度、无growthChain、数学域和非数值NONE"
        ]
      },
      {
        "file": "data-server/tests/test_metric_analysis_service.py",
        "scenarios": [
          "DATE/DATETIME公告和受控来源",
          "源月度/日历完整性与修订"
        ]
      },
      {
        "file": "frontend/tests/temporal-metric.test.cjs",
        "scenarios": [
          "methods/geometricModes/periods、0.20提示与非数值条件"
        ]
      },
      {
        "file": "frontend/tests/dataset-metadata.test.cjs",
        "status": "new",
        "scenarios": [
          "结构控件、类别显隐、清理、请求序和回显"
        ]
      },
      {
        "file": "frontend/tests/appmetric-form.test.cjs",
        "status": "new",
        "scenarios": [
          "只读字段类型、语义兼容及换字段清理"
        ]
      }
    ],
    "verification_commands": [
      {
        "cwd": ".",
        "command": "mvn -f backend/pom.xml -pl data-collection/data-collection-server,data-analytics/data-analytics-server -am test"
      },
      {
        "cwd": ".",
        "command": "node --test frontend/tests/temporal-metric.test.cjs frontend/tests/alert-rule.test.cjs frontend/tests/analysis-pagination.test.cjs"
      },
      {
        "cwd": ".",
        "command": "npm --prefix frontend run build"
      },
      {
        "cwd": "data-server",
        "command": "/home/deyam/anaconda3/envs/py311/bin/python -m unittest discover -s tests -v"
      },
      {
        "cwd": ".",
        "command": "gitnexus-docker detect_changes --scope all --repo exchange-platform"
      }
    ],
    "risks": [
      "Java、Python和提醒保存策略不一致",
      "移除尺度时测试/阈值100倍偏差",
      "财务元数据请求顺序和类型更新导致误判",
      "日历和历史来源实际部署依赖"
    ],
    "assumptions": [
      "源值已经规范化；用0.20百分比夹具验证计算和常量均不缩放",
      "PERCENT默认不允许CGR；其余数值语义允许现有全部数值方法；仅改粗分类表可调整",
      "执行前快速检查Dataset/DataTopic/DataType是否已有等价权威分类；没有则使用新增dataset_category",
      "真实日历注册项由部署方提供；只验证隔离测试夹具，不假定exchange_calendar存在",
      "默认python3为3.8；使用已验证的py311解释器并指定cwd"
    ],
    "open_questions": [
      "真实交易日历来源的部署值未查询业务数据库，不能在方案中填造；注册表无值时明确无相关周期能力"
    ],
    "avoid": [
      "Do not repeat full repository discovery",
      "不实现兼容别名、旧JSON读取、迁移或回填",
      "不保留valueScale或隐藏的百分比输入缩放",
      "不按累计、同比、季度、指标编码添加算法禁令",
      "不重构主数据/Redis缓存/多市场执行，保留fields物理映射",
      "不覆盖已有工作树改动，不自动连接业务数据库",
      "PDG语句切片不可用，不把callgraph-bridge当作语句边"
    ]
  }
}
```

## 12. 假设、边界与明确延后项

- [assumed] 源值在入库前已完成尺度规范化；实施只验证夹具和分析层不再缩放，不为采集任务增加一轮泛化清洗改造。若真实来源尚未规范，应先完成来源清洗，不能恢复valueScale兜底。
- [assumed] PERCENT的CGR默认关闭，其余数值粗类开放全部现有数值方法；这是最终粗规则的一项产品默认，不是进一步细分指标的理由。
- [assumed] 新增dataset_category是本期最小权威分类。若执行前发现项目已新增等价、稳定且可由后端验证的来源分类，应直接复用，不能同时保留两套分类；检查Dataset/DataTopic/DataType当前实体和DTO即可。
- [assumed] 真实交易日历表、来源编码及市场值由部署方提供，当前源码没有足够证据给出正确部署值。测试使用隔离夹具；不把例子当生产表。没有真实注册项时保留原值并明确缺少时间轴能力。
- [verified] 索引已刷新但FTS、Java方法/PDG解析不完整；实施前若需要图方法级检查可进一步诊断，本方案不修分析器。已有工作树修改较多，实施应先重核证据摘要和相关差异。
- 延后：多市场日历分组计算、任意间隔重采样、分钟/Tick聚合、非自然财年、日期MIN/MAX及有序比较、源历史仓库、日历CRUD、主数据发布重构、全仓格式化与无关TypeScript问题。
- 无需业务代码实施批准的额外前置问题；上述默认值和外部部署依赖已明确，可直接按方案推进后续实现。此文档本身不执行实现或数据库操作。

## 13. 完成标准

1. 普通与财务Dataset均有结构化粒度/时间字段控件；仅财务开放公告、修订设置，且API同样执行适用范围验证。
2. 报告期复用data_time_field，季度由数据日期推导；DATE公告次日可见、DATETIME精确可见、修订字段可选，真实保存→执行绑定测试通过。
3. 聚合方法只由规范化字段类型＋AppMetric.semanticType决定；同粗类不同指标、期间、累计/同比描述得到相同方法集合。
4. 允许累计净利润AVG/SUM/季度CGR，不再读取growthChain或细经济分类；数学域与缺失/可见性/资源保护保留。
5. valueScale在新的配置、DTO、运行计算、常量和证据通道中彻底消失；百分比采用0.20规范值，结果与比较没有二次缩放。
6. 前端按只读能力渲染，公开响应无物理定位；类型化执行信息不再使用temporalCapabilities及fields覆盖；不存在新旧能力双通道。
7. Java/Python协议、计算版本、计划指纹、显示证据一致；原值、采样、ALL观察以及筛选/排行/对比/提醒/标签相关测试通过。
8. 初始DDL和夹具采用最终结构，无迁移/回填/兼容脚本；未操作现有业务数据库；已有工作树改动保留。
9. 修改代码遵守对应语言和仓库格式，对类、方法、DTO字段与关键过程有准确中文注释；完成相关测试、构建和detect_changes，并如实记录未通过项。
