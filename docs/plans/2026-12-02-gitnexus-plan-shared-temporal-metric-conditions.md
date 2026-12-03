# 筛选、排行、对比、提醒的通用时间条件设计

> 任务：统一支持时间聚合、连续观察和指标间比较；本轮根据用户标记完成设计调整，不修改业务代码。
> 证据基线：b251dd2c7d584401c02781e1e70d528c92c80e16；2026-12-02（Asia/Shanghai）。本轮源码与原设计引用的内容摘要核对结果见 §11。
> 方案决策：采用单一 V2 模型；Java 编译受控执行计划，现有 Python 服务执行取数、聚合、对齐、比较和观察。用户已确认 CGR 使用端点对数复合增长。
> GitNexus：Docker 1.6.12，runnerIdentityStatus=current，status=up-to-date、contentDrift=current。本轮不重建索引；FTS 仍降级，部分查询附带旧 staleness 提示，按 status 与当前源码校核，图依赖清单仅作为下界。
> Evidence provenance schema 2；提交、全局 dirty digest 和 cited-path manifest 见 §11。仅排除本文档路径。

## 1. 目标与本轮决策

统一覆盖四种业务，保留 Dataset/AppMetric、标的范围、分页、快照和提醒调度的基本架构：

| 用户表达 | 计算含义 |
| --- | --- |
| 近3年平均 ROE > 15% | 3个连续年度年报的 ROE 先 AVG，再比较 |
| 连续3年净利润年增长率 > 20% | 3个连续年度分别比较同比增长率，再 ALL |
| 收盘价 > MA60 | 同一标的同一天 close(t) > 截至 t 最近60根有效日线均值 |
| 连续30天收盘价 > 每天的 MA60 | 最近30个市场交易日，逐日对齐 close(t) 和 MA60(t)，再 ALL |
| 近3年净利润复合增长率 > 20% | 使用跨3个年度间隔的首尾净利润计算 CGR，再比较；不等同于连续3年同比条件 |

[inferred] 原标记已落实为下列设计决策，后文协议、执行顺序、测试及实施上下文按同一决策更新。

| 标记主题 | 调整结论 | 位置 |
| --- | --- | --- |
| 时间单位扩展 | YEAR 统一替代旧报告年标识，增加 WEEK/MONTH/QUARTER/HALF_YEAR；增加 basis 区分财报周期、自然周期和有效日线 | §6.1、§6.2 |
| NONE/GEO_AVG/CGR | 显式 NONE、几何均值及端点对数复合增长；明确窗口点数、定义域、单位和年化 | §6.1、§6.3 |
| 增长率口径 | 逐期同比、几何平均增长和端点复合增长分别定义，不能相互替代 | §6.3 |
| Python 集中计算 | 在现有 data-server 内增加计算编排；单 Dataset SQL 读取保持独立，跨 Dataset 在内存对齐；默认结果摘要，可按需取得完整窗口序列 | §3、§6.5、§6.6 |
| 建设阶段直接 V2 | 不设计双版本适配、旧构造器、历史快照兼容、回填或灰度双写；直接更新开发中的协议和表结构 | §6.7、§7、§10 |

## 2. 当前行为与限制

- [verified] 筛选条件只有 metricCode/operator/value/nextOperator；条件组非递归，组内 AND 优先于 OR。证据：`frontend/src/types/screening.ts:9`、`backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/request/MetricConditionRequest.java:9`。
- [verified] `ScreeningServiceImpl.execute` 收集指标、构建标的×指标单值矩阵，再用 `matchesCondition` 比较常量。证据：`backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java:74`、`:279`。
- [verified] 排行是多个指标单值的有序排序键；对比是指标×标的单值表。证据：`frontend/src/types/ranking.ts:5`、`frontend/src/types/comparison.ts:4`；对应 Java `RankingServiceImpl.java:65`、`ComparisonServiceImpl.java:60`，路径同上 impl 目录。
- [verified] 提醒编辑器位于 `frontend/src/views/appconfig/alertrule/AlertRuleEditorDialog.vue:19`，而非 common 目录；`AlertRulePage.vue:144` 负责调用它。保存虽然接收 condition 对象，服务仍重新规范为 operator/threshold，增加 JSON 字段会被丢弃。证据：`backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertRuleServiceImpl.java:87`。
- [verified] 四种业务共用 `MetricValueQueryServiceImpl.queryMetricValues`，由 Java 校验 AppMetric、解析 Dataset 和物理列、按 Dataset 批量调用 Python。证据：`backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java:59`。
- [verified] Python 最新值 SQL 按标的选 MAX(data_time)，可选 data_time <= asOfTime，然后返回每标的每指标一个值；不返回历史序列。证据：`data-server/app/service/analytics/metric_value_service.py:18`、`:41`。
- [verified] Python 的标准行查询已有 from/to，但分页 LIMIT 是整批结果共用，不能直接视为“每标的最近 N 条”的指标历史接口。证据：`data-server/app/service/analytics/dataset_row_service.py:33`、`:59`。
- [verified] 财务采集字段包含 ann_date、end_date、roe、netprofit_yoy；详情已有动态 MA 算法，但 AppMetric 取值链路只映射实体字段。证据：`data-server/app/tasks/finance_data/finance_indicator_data_task.py:31`、`:132`；`data-server/app/utils/indicator_utils.py:41`；`data-server/app/service/analytics/stock_service.py:173`。

## 3. 三端职责与执行路径

```mermaid
flowchart LR
  U[四类页面 共用表达式与条件编辑] --> J[Java 校验指标 解析依赖 编译执行计划]
  J --> P[Python 编排单Dataset读取]
  P --> E[Python 周期化 聚合 对齐 比较 观察]
  E --> R[数值 条件结论 证据 可选完整序列]
  R --> B[Java 组织筛选 排行 对比 或提醒事务]
  B --> V[页面结果与快照 / 提醒消息]
```

[inferred] Python 是指标数值与条件真值的唯一计算实现。Java 不再另做 AVG/GEO_AVG/CGR、逐点比较或 ALL，也不根据 Python 返回的原始点重新计算真值。Java 仍负责接口校验、可信元数据解析、权限与业务边界、表达式规范化、依赖收集、结果排序/TopN/分页/快照，以及提醒版本、锁和状态提交，不能只做无校验透传。

[inferred] 选择集中到 Python 的依据是复杂算法和跨指标序列复用的维护成本，以及靠近数据读取可避免把全部预热历史反复传到 Java。不是声称 Python 一定比 Java 快。先复用现有 FastAPI、SQLAlchemy 和 Python 指标工具，不新增独立计算服务、消息队列或分布式 DAG 平台；性能以实施后的压测确定。

## 4. GitNexus 发现

- [graph] `query(search_query=ScreeningServiceImpl MetricValueQueryServiceImpl metric_value_service dataset_row_service, repo=exchange-platform)` 定位到共享取数及 Python 最新值路径；源码已核实上述行为。
- [graph] `context(queryMetricValues, file_path=.../MetricValueQueryServiceImpl.java)` 识别到筛选、排行、对比、提醒和公开指标值 Controller 的消费者；接口分派及一个未解析接收者使其只能作为下界。
- [graph] `impact(target=MetricValueQueryService.queryMetricValues, direction=upstream, maxDepth=3)`：“direct: 6”，总 12 个受影响符号，风险 CRITICAL。6 个直接项为 MetricValueController.query、AlertMessageServiceImpl.evaluateBatch、ComparisonServiceImpl.execute、MetricValueQueryServiceImpl.queryMetricValues、RankingServiceImpl.execute、ScreeningServiceImpl.execute。
- [graph] `trace(ScreeningServiceImpl.execute → DataServiceClient.queryDatasetMetricValues)`：“hopCount: 2”，路径为 execute → queryMetricValues → queryDatasetMetricValues。Feign 到 FastAPI 的 HTTP 边界通过双方路由源码核实，不能把图中的 Java 路径声称为完整跨语言调用证明。
- [graph] 已读取 clusters/processes；图未提供运行正确性证明。本轮已重新核对 query/context/impact/trace；status 显示索引与当前提交及内容一致，但部分工具仍附旧 staleness 提示，因此不把调用方清单视为穷尽清单。

## 5. 语句级约束

- [graph][verified] `pdg_query(controls, target=matchesCondition)` 返回 19 条控制边，本轮读取前 15 条；281 行的 IS_NULL 是提前返回，288 行决定数值比较分支。源码 281–289 行确认：普通比较的 missing 不命中，不能改为 0 或由 NE 反转为 true。
- [graph][verified] `pdg_query(flows, target=_build_latest_value_query, variable=params)` 返回 2 条边，涉及截至时间参数和最终 sql/params 返回。源码 53–55 行确认时间上界必须参数绑定；新历史查询也必须在选最新版本和截取 N 周期之前应用可见时间过滤。
- [verified] `AlertEvaluationWriter.commit` 在独立事务中校验规则版本、绑定和指标，依据水位拒绝旧数据，再更新真假状态，只在 false→true 时发消息。证据：`backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AlertEvaluationWriter.java:38`。
- [inferred] 新求值可在事务外完成；提交仍必须检查版本和完整依赖有效性。缺数、取数失败不能伪装为 false 以重置提醒状态。
- [inferred] 上述 Java 比较分支是当前行为证据；目标实现将数值比较、三值逻辑和观察统一移至 Python，Java 不保留并行求值实现。事务校验与状态机继续由 Java 承担。

## 6. 方案设计

### 6.1 单一 V2 模型

以下为拟议类型；示例指标编码需映射实际 AppMetric。后端只接受这一个结构，schemaVersion=2 是校验和计算语义标识，不代表需要支持旧协议分支。

```ts
type WindowUnit = 'TRADE_DAY' | 'WEEK' | 'MONTH' | 'QUARTER' | 'HALF_YEAR' | 'YEAR';
type Window = {
  length: number;
  unit: WindowUnit;
  basis: 'REPORT_PERIOD' | 'CALENDAR' | 'TRADE_BAR';
};
type Aggregation =
  | { method: 'NONE' }
  | { method: 'AVG' | 'SUM' | 'MIN' | 'MAX'; window: Window }
  | { method: 'GEO_AVG'; window: Window; geometricMode: 'VALUE' | 'GROWTH_FACTOR' }
  | { method: 'CGR'; window: Window; rateBasis: 'PER_PERIOD' | 'ANNUALIZED' };
type MetricExpression = {
  id?: string; // 页面可提供稳定条目ID；省略时由Java编译后分配。
  metricCode: string;
  // 省略表示基础指标在当前业务锚点的原始值，不进行周期重采样。
  samplePeriod?: { unit: WindowUnit; basis: 'REPORT_PERIOD' | 'CALENDAR' };
  aggregation: Aggregation;
};
type Condition = {
  id: string;
  left: MetricExpression;
  operator: 'GT' | 'GTE' | 'LT' | 'LTE' | 'EQ' | 'NE'
    | 'IN' | 'NOT_IN' | 'IS_NULL' | 'IS_NOT_NULL';
  right?: { kind: 'CONSTANT'; value: unknown }
        | { kind: 'METRIC'; expression: MetricExpression };
  observation?: { mode: 'ALL'; window: Window };
  nextOperator?: 'AND' | 'OR';
};
type AnalysisDefinition = { schemaVersion: 2; /* 表达式、条件组及业务参数 */ };
```

[inferred] 聚合窗口属于操作数，观察窗口属于比较条件。执行顺序固定：确定观察锚点 → 各锚点求左右表达式 → 同期比较 → 观察汇总 → 条件组逻辑。NONE 不接聚合 window；原始指标仍可通过 samplePeriod 和 observation 按季度、半年、年度观察。观察 ALL 的 unit/basis 定义锚点频率，操作数的 samplePeriod 必须与其兼容；不兼容明确报错。

[inferred] samplePeriod 是“先选哪种周期的值”，aggregation.window 是“在这种周期上取多少点/间隔”。有聚合时可省略 samplePeriod，由 window.unit/basis 确定；同时填写时必须一致。无聚合、无观察的财报默认最新可见报告，不能默认误当最新年报；要求年报原值应显式配置 YEAR/REPORT_PERIOD。

[inferred] 不开放任意递归表达式或脚本；同一指标引用加一层聚合已覆盖当前需求。IS_NULL/IS_NOT_NULL 不传 right；IN/NOT_IN 只接受常量数组；组内保持 AND 优先于 OR。前后端对方法不适用的附加参数采用报错而非静默忽略。

### 6.2 单位、周期与数据口径

仅扩展 unit 枚举不够：YEAR 可以表示年报，也可以表示行情年度；MA60 需要有效日线，连续30天需要交易日历。basis 是为消除这些歧义增加的一个有限维度。

| unit | REPORT_PERIOD | CALENDAR | TRADE_BAR |
| --- | --- | --- | --- |
| TRADE_DAY | 不支持 | 市场交易日锚点，依赖对应交易所真实日历 | 最近 N 根有效日线，用于 MA 等聚合；不允许作为 ALL 的观察轴 |
| WEEK | 不支持 | 周一至周日的完整自然周 | 不支持 |
| MONTH | 不支持 | 完整自然月 | 不支持 |
| QUARTER | 3/31、6/30、9/30、12/31 的连续季度报告期 | 完整自然季度 | 不支持 |
| HALF_YEAR | 6/30、12/31 的连续半年度报告期 | 完整自然半年 | 不支持 |
| YEAR | 12/31 年报的连续年度报告期 | 完整自然年 | 不支持 |

[inferred] 上表按当前 A 股自然财年设计；非自然财年资产应从元数据提供 fiscalCalendar，不能硬套月日。REPORT_PERIOD 的锚点是截至 asOfTime 已披露的最新匹配报告期；CALENDAR 默认只取完整周期，行情周期代表值取该周期最后市场交易日的值，停牌或漏采不以更早日期替代。对于更高频数据，先按指标明确的采样口径生成周期代表点，再计算外层聚合，不把“近3月平均”默默变为每日值的平均。

[verified] `data-server/app/utils/datetime_utils.py:21` 的当前最近交易日逻辑主要按工作日和17:30推断，`:48` 的前一交易日只跳过周末；这不是真实节假日交易日历，不能直接用来证明连续交易日覆盖。新计算路径需要真实日历绑定，不能将法定休市日当漏采；本轮不扩展无关详情功能。

[inferred] 周期化后每个 periodKey 最多一个规范值，重复版本先按可见时间和稳定版本键去重。财务先按公告时间过滤，再选同报告期最新可见版本，再选择所需报告期；排序不能只看公告日而忘记报告期。缺少周期或可见时间元数据则拒绝对应能力。

季度与半年的值口径必须明确：

- [verified] 当前采集有报告期、公告日和 netprofit_yoy，但字段定义没有保证它是单季增速。证据：`data-server/app/tasks/finance_data/finance_indicator_data_task.py:132`、`:573`。
- [inferred] QUARTER/HALF_YEAR 首版表示相应报告期的已报告值（AS_REPORTED），不能把第二季度末累计利润叫作第二季度单季利润，也不能把12月末全年利润叫作下半年利润。界面按指标元数据标注“累计/期末/比率”。
- [inferred] 如果用户需要单季或单半年独立值，应绑定已有单期口径指标，或另做具备可加性约束的专用派生指标：Q2=H1−Q1、H2=全年−H1。不能对 ROE、同比增长率等比率直接做差。本期不把自动财务口径转换塞入通用聚合器。
- [inferred] 为避免四个季度的累计利润重复相加，指标元数据声明允许的 method/unit；累计流量的 REPORT_PERIOD/SUM 默认拒绝。单位匹配之外还要校验经济口径。CGR首版同样拒绝累计流量的QUARTER/HALF_YEAR输入，改用YEAR年报或已有独立单期指标；不能把Q1累计利润与全年累计利润直接当作可比水平值求季度增长。存量/价格等可比水平指标按能力允许，不一刀切拒绝季度CGR。

| 通用规则 | 决策 |
| --- | --- |
| 聚合样本数 | AVG/SUM/MIN/MAX/GEO_AVG 的 length=N 表示 N 个连续周期代表点 |
| CGR 的跨度 | length=N 表示 N 个周期间隔，需 N+1 个连续周期点；例如2022年末至2025年末为3个年度间隔 |
| 观察样本数 | ALL 的 length=M 表示 M 个预期观察锚点，不能跳过缺失后向前补齐 |
| 回看叠加 | 无缺失同频情况下，观察 M 点叠加聚合 N 点需 M+N−1 点；CGR 跨 N 间隔则需 M+N 点 |
| MA60 | window=60/TRADE_DAY/TRADE_BAR，包含当前日线；30个交易日观察至少89根连续日线，停牌导致原始回看可能更多，观察缺日仍不补位 |
| 完整性 | 聚合窗口默认完整；ALL 先检查预期锚点完整性，有缺失为 UNKNOWN；空窗口不是 TRUE |
| 单点缺失 | 普通比较返回 UNKNOWN，NE/NOT_IN 不会将它反转为命中；IS_NULL/IS_NOT_NULL 只检查基础值缺失，不把无效算法定义域或数据源失败当作普通 null |
| 条件组 | 使用三值逻辑：FALSE AND UNKNOWN=FALSE，TRUE AND UNKNOWN=UNKNOWN；TRUE OR UNKNOWN=TRUE，FALSE OR UNKNOWN=UNKNOWN。最终 UNKNOWN 不入筛选，不推动提醒真假状态 |
| 同期对齐 | 按 targetType+targetCode+periodKey 对齐，禁止按数组下标 zip；第一版只支持兼容频率，不自动补做跨频 ASOF |
| 时间边界 | 每批固定 effectiveAsOfTime，Asia/Shanghai；日期型公告在无时分信息时采用保守次日可见规则，并在元数据明示；行情按实际收盘/发布就绪规则取完整数据 |
| 截止与修订 | 同一执行固定数据可见截止；如果源库已覆盖更正历史，不能声称能还原真实历史版本；来源修订能力另在证据中注明 |
| 金额与价格 | 比较双方单位、币种、复权口径一致；比率和百分点转换由 valueScale 明确，显示字符串不能推断数值尺度 |

### 6.3 NONE、GEO_AVG 与 CGR 的统一定义

**NONE**：返回该锚点采样后的原始值，保持指标自身单位；没有聚合历史开销。无观察的 samplePeriod=YEAR/REPORT_PERIOD 表示最新可见年报原值，观察季度原值则在每个季度报告期分别取值。

**GEO_AVG**：显式区分原始正值几何均值和增长因子均值，避免把“增长率的几何均值”算错。

```text
VALUE：G = exp(Σ ln(x_i) / N)，所有 x_i > 0，输出单位与原指标相同。
GROWTH_FACTOR：先把增长率转成比率 r_i；
              G = exp(Σ ln(1+r_i) / N) - 1，所有 r_i > -1，输出单位为比率。
```

[inferred] VALUE 模式的零或负值返回 UNKNOWN/INVALID_GEOMETRIC_DOMAIN；不取绝对值、不额外加1、不丢弃样本。GROWTH_FACTOR 允许例如−10%的增长率，但−100%及以下不适用当前对数模型；常量比较20%规范为比率0.20。连续年度同比可使用该模式作几何平均，但累计季度报告的同比窗口相互重叠，不能称其为真实链式复合收益；此类配置由元数据能力限制，不能从 unit 自动推定增长链。

**CGR**：用户已确认使用端点对数复合增长，算法标识 `ENDPOINT_LOG`，不采用全序列对数回归。对跨 N 个周期间隔的首尾值 x_0、x_N：

```text
L = ln(x_N) - ln(x_0)
g_period = exp(L / N) - 1
g_annual = exp(L × periodsPerYear / N) - 1
```

[inferred] 首尾必须是有限正数、N>0；零/负基数或负期末返回 UNKNOWN/INVALID_GROWTH_DOMAIN，不用绝对值或有符号幂拼凑结果。该算法只使用首尾值，中间点用于连续周期和数据完整性验证，不参与回归，也不由此推断“每一期增长均为正”。如果中间曾亏损而首尾为正，端点 CGR 仍可计算，证据明确展示路径，连续增长条件独立判断。

[inferred] rateBasis 必填：PER_PERIOD 表示所选 unit 的每期增长率；ANNUALIZED 表示年化。WEEK/MONTH/QUARTER/HALF_YEAR/YEAR 对应52/12/4/2/1期每年；TRADE_DAY 的年化交易日数由市场口径配置（例如252，不能全市场硬编码）。自然周按52期年化为约定，证据记录 dayCountConvention；不支持不规则/缺失周期用记录数量冒充时间跨度。

[inferred] 统一对数增长模型是把正值的相邻对数变化相加；若路径各点都为正，Σln(x_i/x_{i−1})=ln(x_N/x_0)，与端点公式一致。实现直接用端点，避免冗余扫描，但仍验证预期周期覆盖。Python 使用 Decimal 的 ln/exp 和固定上下文精度（建议34位、ROUND_HALF_EVEN），结果按统一 outputScale（建议18位）规范化后用于跨端传输和排序；每个表达式内部保留计算精度，不逐步按显示位数舍入；仅在表达式末端按outputScale规范化，比较两侧（含转换后的常量）使用同一规范化规则，返回值与实际参与比较的值一致。页面显示可以另行缩短位数，但不得影响truth。不允许 NaN/Infinity 出现在有效结果中。

| 名称 | 示例 | 不能替代的含义 |
| --- | --- | --- |
| 每年同比均>20% | ALL(年度netprofit_yoy>20%) | 不等于3年平均增速或3年CGR>20% |
| 几何平均增长率 | GEO_AVG(各期链式增长率, GROWTH_FACTOR) | 只有同口径、连续不重叠的环比链才等价于首尾CGR |
| 3年净利润CGR | 100到133.1，跨3年，CGR=10% | 必须使用净利润水平值，不对netprofit_yoy再次计算CGR |
| 半年每期/年化CGR | 100到121跨2个半年，PER_PERIOD=10%，ANNUALIZED=21% | 界面必须显示“每半年”或“年化” |

### 6.4 前端复用与示例

[inferred] 两个小组件足够：`MetricExpressionEditor.vue` 编辑指标、采样周期、聚合方法及其参数；`MetricConditionEditor.vue` 组合左右表达式、比较符和观察窗口，复用现有 MetricSelector。方法与单位选项来自服务端能力白名单；NONE 隐藏聚合窗口，GEO_AVG 显示输入口径，CGR 显示跨度和每期/年化，并提示所需 N+1 点。

```text
[净利润] [年度报告] [复合增长 CGR] [跨3年] [每年]
比较：[大于] [固定值20%]

[净利润同比增长率] [季度报告值·累计同比] [不聚合 NONE]
比较：[大于] [固定值20%]
观察：[连续4个季度报告期全部满足]
```

核心配置示例（均属于 schemaVersion=2 的执行定义）：

```json
{
  "id":"roe-avg-3y",
  "left":{"id":"roe-avg-3y-value","metricCode":"ROE","aggregation":{"method":"AVG","window":{"length":3,"unit":"YEAR","basis":"REPORT_PERIOD"}}},
  "operator":"GT",
  "right":{"kind":"CONSTANT","value":"15"}
}
```

```json
{
  "id":"profit-growth-3y",
  "left":{"metricCode":"NETPROFIT_YOY","samplePeriod":{"unit":"YEAR","basis":"REPORT_PERIOD"},"aggregation":{"method":"NONE"}},
  "operator":"GT",
  "right":{"kind":"CONSTANT","value":"20"},
  "observation":{"mode":"ALL","window":{"length":3,"unit":"YEAR","basis":"REPORT_PERIOD"}}
}
```

```json
{
  "id":"close-above-ma60-30d",
  "left":{"metricCode":"CLOSE","aggregation":{"method":"NONE"}},
  "operator":"GT",
  "right":{"kind":"METRIC","expression":{"metricCode":"CLOSE","aggregation":{"method":"AVG","window":{"length":60,"unit":"TRADE_DAY","basis":"TRADE_BAR"}}}},
  "observation":{"mode":"ALL","window":{"length":30,"unit":"TRADE_DAY","basis":"CALENDAR"}}
}
```

```json
{
  "id":"profit-cgr-3y",
  "left":{"metricCode":"NET_PROFIT","aggregation":{"method":"CGR","window":{"length":3,"unit":"YEAR","basis":"REPORT_PERIOD"},"rateBasis":"PER_PERIOD"}},
  "operator":"GT",
  "right":{"kind":"CONSTANT","value":"0.20"}
}
```

[inferred] 最后一例的 NET_PROFIT 是净利润水平值，跨3个年度间隔取4个连续年报点；算法固定为 ENDPOINT_LOG，不开放回归选项。

[inferred] 前两个例子假设原指标是百分数字段（15表示15%），服务端根据指标 valueScale 把常量转换为规范比率；CGR 和 GEO_AVG/GROWTH_FACTOR 的输出总是比率，20%则传0.20并明确输出单位。不能把来源指标单位直接套在派生增长率上。

| 页面 | 接入方式 | 结果 |
| --- | --- | --- |
| 筛选 | 保留现有分组/nextOperator，条件行换共用编辑器 | 表达式值、命中判断、有效区间与缺失原因 |
| 排行 | 数值表达式作为排序键；可选条件先过滤，再排序和TopN | 明示窗口和输出单位；不隐式把boolean排序 |
| 对比 | 支持数值表达式行和条件判断行，逐标的计算 | 保留全部所选标的；UNKNOWN显示数据不足 |
| 提醒规则 | 编辑弹窗使用相同条件结构，页面显示共用摘要 | 窗口、左右实际值、命中数量和false→true触发 |

[inferred] 全部结果使用 `expressionValues[expressionId]`、`conditionResults[conditionId]` 和元数据；筛选按 expressionId 排序，对比行使用 rowId/rowType。移除基于 metricCode 的表达式去重假设；同一指标的不同窗长/方法/basis/rateBasis 使用不同语义键。前端 ID 定位编辑条目，Java为省略的ID分配唯一ID并返回；同一请求中冲突ID拒绝。Java 内容规范化生成 expressionKey，Python复核语义键与计划一致，不能把任意前端ID当公式身份。

[inferred] MA60 直接展开为 AVG(CLOSE,60/TRADE_DAY/TRADE_BAR)，作为快捷模板，无须新增落库的计算指标。现有 Python MA 工具可验证其滚动窗口含义，但需统一精度/缺失/复权规则，不能为批量计算循环调用整个股票详情接口。

### 6.5 Java：受控计划编译与业务组织

拟将现有 `MetricValueQueryServiceImpl` 的指标和 Dataset 校验复用到 `MetricAnalysisService`，planner 初版作为其内部职责。Java 不新增另一套数值 evaluator。

1. 解析统一 V2 请求，校验有限枚举、长度、samplePeriod、方法参数及条件组结构；不接受SQL、脚本或任意函数调用。
2. 解析全部左右基础指标，校验启用状态、标的类型、单位/币种、经济口径、允许聚合方法和窗口能力；范围标的仍由现有主数据服务解析。
3. 规范化表达式并生成 executionId、planHash、dependencyMetricCodes；将 Dataset 和列映射解析为只供内部使用的 bindings，物理信息不传给前端。
4. 提供保守历史需求和批次限制：N点聚合、N间隔CGR、M点观察，以及财报采样、日线预热和允许扩展的上界；Python按真实日历和可见数据完成具体区间与取数合并。两端共享参数协议，不各自维护算法公式。
5. 按标的分批调用 Python 的统一分析接口。一个批次可包含多个受控 Dataset binding，但底层每次 SQL 仍只查询一个 Dataset；不按条件拆为大量远程请求。
6. 验证返回的 executionId、planHash、target身份、完整性状态和计算版本，拒绝被截断或缺少结果的批次；数值解析为 BigDecimal仅用于存储、显示和业务排序，不重新计算条件真值。
7. 筛选按 Python 结论选中；排行先按过滤结论保留标的，再按已返回数值排序、TopN、分页；对比组织矩阵；提醒把 Python 条件结果交给现有事务写入器。

[inferred] 公开基础指标查询仍可作为产品能力存在，但其值结果也通过同一 Python 内核的 NONE 路径实现；不为保留旧签名/返回结构增加适配层。当前6个直接调用方一次更新到目标契约，测试同步调整。

### 6.6 Python：统一计算及返回契约

[inferred] 在现有 data-server 内拟新增 `MetricAnalysisService` 和纯计算 `expression_evaluator` 模块；schema定义统一计算请求/响应；已有 MetricValueService 的白名单和单Dataset读取逻辑复用成内部 reader。尽量不改 StockService/IndexService 详情接口，避免把本功能扩成全仓重构。

| 子职责 | 关键约束 |
| --- | --- |
| binding校验与reader | 校验受控标识符、字段、支持的数据源/schema；标的/时间/过滤值全部参数绑定；不给Java任意表访问权限 |
| 周期规范化 | 公告可见性、报告版本、完整自然桶和真实交易日历；同周期唯一点 |
| 表达式求值 | NONE/AVG/SUM/MIN/MAX/GEO_AVG/CGR；共享源序列缓存、滚动累计值/对数和，避免每个观察点重复查库 |
| 时间对齐与条件 | periodKey对齐、三值比较、ALL和条件组优先级；全部真值逻辑只在此处实现 |
| 证据和输出 | 实际窗口、期数、命中点、来源时间/版本、outputUnit、缺失原因和输入指纹 |

拟采用内部 `POST /api/v1/data-analytics/metric-analysis/evaluate`；一次按一个标的批次提交完整依赖计划。下例省略完整物理绑定字段和前述条件详情，仅说明边界：

```json
{
  "schemaVersion":2,
  "executionId":"<执行ID>",
  "planHash":"<规范化计划摘要>",
  "targetType":"STOCK",
  "targetCodes":["<标的A>","<标的B>"],
  "effectiveAsOfTime":"2026-12-02T15:00:00",
  "timezone":"Asia/Shanghai",
  "bindings":[{
    "datasetCode":"<受控Dataset>",
    "metrics":[{"metricCode":"ROE","fieldCode":"roe","physicalColumn":"<受控列>"}],
    "temporal":{"periodFieldCode":"end_date","availableTimeFieldCode":"ann_date","valueBasis":"AS_REPORTED"}
  }],
  "expressions":["<完整表达式对象>"],
  "conditionGroups":["<完整条件组对象>"],
  "groupOperator":"AND",
  "detailLevel":"SUMMARY",
  "limits":{"maxInputPoints":100000,"maxResponsePoints":10000}
}
```

[inferred] limits 数字仅用于说明合同字段，实际默认值由压测和内存预算确定；前端不能覆盖服务端上限。effectiveAsOfTime采用当前Java LocalDateTime可解析的上海本地时间，显式timezone；如将来改带offset，双方统一改为OffsetDateTime/aware datetime，不混用。

```json
{
  "schemaVersion":2,
  "executionId":"<执行ID>",
  "planHash":"<规范化计划摘要>",
  "calculationVersion":"temporal-v2-endpoint-log",
  "targets":[{
    "targetType":"STOCK","targetCode":"<标的A>",
    "expressionValues":{"roe-avg-3y-value":{"value":"0.162","outputUnit":"RATIO","status":"VALID"}},
    "conditionResults":{"close-above-ma60-30d":{
      "truth":"TRUE","expectedCount":30,"validCount":30,"matchedCount":30,
      "windowStart":"<首交易日>","windowEnd":"<末交易日>",
      "inputFingerprint":"<完整输入摘要>"
    }},
    "groupTruth":"TRUE",
    "evidence":{"dependencies":["<周期范围、公告截止和来源版本>"],"reasons":[]}
  }],
  "complete":true,
  "truncated":false
}
```

Python返回完整序列的设计结论：

- [inferred] 必须同时返回已计算数值、比较/观察结论和证据，不能只返回完整原始点再让Java做比较，否则计算职责没有迁移成功。Java对页面返回业务结果与证据，不公开物理绑定或无限原始序列。
- [inferred] `detailLevel=SUMMARY` 为常规批量计算，只返回结果、每条件窗口/计数、首尾及失败点等有界证据。`FULL` 显式返回本次计划所用的全部规范输入点（含必要预热）和每个观察锚点的左右值/真值；共享序列用seriesId引用，避免每个条件重复一份。
- [inferred] FULL的“完整”限定为本次有界执行所需序列，不是某标的全部历史；原始缺失周期同样保留状态，不能只返回非空点。达到maxResponsePoints时显式拒绝FULL请求，不悄悄截断后称完整。不得为取得证据再次用最新数据重算而冒充原执行。
- [inferred] 如果产品需要回看全部序列，用户执行时选择FULL并随已有执行缓存保存；SUMMARY快照只承诺保存它已包含的证据。先不引入独立证据存储服务和跨请求游标。
- [inferred] FULL 在每个 target 内增加 `inputSeries[seriesId]={bindingKey, metricCode, points:[{periodKey,value,status,sourceTime,sourceVersion}]}` 和 `observationPoints[conditionId]=[{periodKey,leftValue,rightValue,truth,reason}]`；表达式证据记录所用 seriesId 与窗口索引，足以识别预热输入、端点和缺失锚点。所有十进制值仍为字符串。

[verified] 当前 `data-server/app/core/db.py:66` 按支持的schema选择engine，Python已有多类数据读取能力，但不能从这段代码推断支持任意dataSourceCode。新binding应明确只允许部署中已配置的数据源；Python独立检查，不单凭“Java已检查”就接受任意标识符。

[inferred] 读取仍按Dataset分组，不做跨Dataset SQL JOIN；跨Dataset序列在Python内存按同标的/周期合并。使用每标的/周期的稳定排序，先过滤可见时间再选版本，再截每标的所需周期；不能用整批LIMIT N替代每标的N期。跨engine不存在天然一致快照，证据记录各源版本；未就绪或数据版本不满足计划要求返回UNKNOWN/INCOMPLETE_INPUT，不能伪装成完整TRUE。

[inferred] 金融计算使用Decimal并以十进制字符串传输；禁止Pydantic/JSON路径不经检查地把结果转成float。现有MA是pandas滚动计算，可参考其含义，但需要在统一内核明确定义数值精度和阈值边界，不能直接继承不同路径的浮点误差。

[inferred] 大批量读取和计算均有并发/总点数/内存/超时上限，按标的块处理并复用源序列。Decimal的ln/exp属于CPU工作，FastAPI异步函数不会自动并行计算；应使用有界worker执行、监控事件循环阻塞，压测后再决定线程还是进程池，第一版不承诺增加机器或服务拆分即可解决。

[inferred] Dataset已有data_granularity、data_time_field、custom_properties；优先扩展既有JSON中的temporalCapabilities，包含允许basis/unit/method、periodField、availableTimeField、版本键、valueBasis、valueScale、日历及复权口径；Dataset提供默认能力，AppMetric按字段经济口径收窄允许的方法和输出尺度，不能把同表所有字段视为同一能力。执行DTO传递解析后的能力和受控列映射；不为每一种窗长增加数据库列。HALF_YEAR若进入元数据维护界面，其现有枚举也需补齐。

### 6.7 提醒、快照与直接 V2 范围

[inferred] 按用户明确范围：所有相关请求、响应、编辑器、快照和提醒直接采用V2。移除双协议适配、旧Java构造器兼容、旧快照解码、历史消息回填、双写/灰度方案。后续实施可以直接修改开发期建表定义；若开发库已有旧表，仅给出开发环境重建/重新初始化说明，不在本轮执行清库或修改任何数据库。

[inferred] 不兼容旧业务数据并不意味着移除运行正确性机制：configVersion是规则并发编辑版本，必须保留；calculationVersion用于记录算法口径，planHash/inputFingerprint用于结果身份，也必须保留。

- [verified] 当前规则保存只落常量operator/threshold；消息表有非空threshold/trigger_value，runtime只有单个dataTime。证据：`AlertRuleServiceImpl.java:87`、`AlertEvaluationWriter.java:55`、`backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V3__create_alert_message.sql:20`。
- [inferred] 规则condition_json直接存完整V2；主要metric_code仅保留作为展示/类型来源，不代表全部依赖。全部左右指标按稳定顺序加锁和校验，禁用/删除引用检查从dependencyMetricCodes覆盖全部依赖；现有规模先解析JSON检查，未证实有索引需求前不新建引用平台。
- [inferred] 提醒批量调用同一Python计算接口，事务外读取与求值；`AlertEvaluationWriter.commit`接收结构化最终truth和证据，事务内只验证execution/configVersion/绑定/依赖有效性和水位，再更新状态和写消息，不重做阈值比较。
- [inferred] 消息直接采用V2证据结构：conditionSnapshot、leftValue、rightValue/rightExpression、outputUnit、window、counts；可使用evidence_json承载。删除固定threshold必须非空的假设，不把MA60实际值塞进“固定阈值”兼容字段。UI展示条件摘要与实际左右值。
- [inferred] runtime记录evaluationAnchor、inputFingerprint、configVersion；message使用evaluation_key对规则/绑定/配置版本/观察末端/完整输入作幂等。不需要为旧消息设计回填，但必须替换仅依赖左指标和dataTime的唯一键。
- [inferred] 按原关联行锁串行提交，拒绝更旧观察末端；同末端重评必须证明来源版本更新，不因为hash不同就接受。源不提供单调修订版本时本期不开放已确认末端修订重放。左右两侧未齐备时返回UNKNOWN且不推进完整水位，避免数据异步到达被提前跳过。
- [inferred] 连续N期由历史序列求值，不按调度运行次数累计。TRUE在此前非TRUE且有完整有效判断时触发；持续TRUE不重复；UNKNOWN不重置；确认FALSE后再TRUE可再次触发。
- [verified] 既有快照保存request/result/execution/displayMetadata。证据：`AnalysisExecutionContextFactory.java:25`、`AnalysisSnapshotStore.java:36`，均在analytics-server的service/support目录。
- [inferred] 继续使用既有缓存/快照设施，结构直接V2，保存表达式、Python最终结论、实际窗口和数值尺度、计算版本、输入指纹及所选证据级别。回看读取已保存结果，不重新取数；只实现V2读取，不保留旧格式转换分支。

## 7. 实施顺序

1. 固定V2有限模型及能力矩阵，明确NONE/GEO_AVG/CGR、点数/跨度、年化、季度累计口径、缺失和三值逻辑；前后端一次性更新到目标类型。
2. 补齐目标Dataset的时间能力、真实交易日历绑定、单位尺度和方法白名单；现有元数据维护界面补HALF_YEAR。
3. 在Python内实现有界单Dataset reader、周期规范化和纯计算内核；固定数据验证GEO_AVG/CGR、MA及ALL，避免先做四套业务接入。
4. 实现Python统一evaluate协议，以及Java可信计划编译与批量调用；验证多Dataset对齐、摘要/FULL证据、Decimal和限流。
5. 抽取共用前端编辑器，先接筛选，再接排行表达式与过滤、对比数值/判断行；统一expressionId/conditionId和输出单位。
6. 提醒接Python结果提交，完成全部依赖引用保护、运行状态和消息V2结构；直接更新开发期schema/实体/mapper，不做旧数据回填。
7. 快照/缓存直接使用V2，更新已验证的现有测试，增加纯Python算法与HTTP契约集成测试，完成整条链路的运行与容量检查。
8. 实施完成后执行detect_changes与实际测试；本轮停在设计文件调整，不实施上述步骤，也不假设它们已完成。

## 8. 验证策略

本轮仅修改设计，不运行业务测试。以下为将来实施的验收输入和预期；数学示例可在独立脚本复核，但不算产品测试通过。

| 场景 | 输入 → 预期 |
| --- | --- |
| NONE | 不带window返回锚点原值；携带window拒绝；季度NONE+ALL按季度逐点比较 |
| 聚合/观察区分 | ROE=10,20,20：AVG>15为TRUE，ALL>15为FALSE |
| 采样单位 | 周/月/季度/半年/年均取完整桶代表点；末日停牌不偷取前日；YEAR/REPORT_PERIOD只选年报 |
| 财报口径 | Q2累计利润不能展示为单季利润；累计季度利润SUM拒绝；晚于asOf的更正不参与 |
| 几何均值 | VALUE下1和4得2；0或负值返回定义域错误；GROWTH_FACTOR下+20%、−10%得约3.92304845413264% |
| CGR基本 | 100至133.1跨3年得10%；三年窗口要求4个连续年度点，不能把3条记录当3个间隔 |
| CGR路径 | 首尾100至121跨2期，中间曾下降，CGR仍10%但ALL(各期增长>0)可为FALSE；不自动采用回归 |
| CGR异常 | 首尾0/负值、N=0、非有限数、缺中间期均不返回有效增长率；负期末不取绝对值 |
| 每期/年化 | 半年值100至121跨2期，每半年10%，年化21%；结果元数据和前端标签一致 |
| 增长率区别 | 三年CGR>20%且其中一年同比≤20%，连续三年条件仍FALSE；不对netprofit_yoy计算水平值CGR |
| 回看需求 | M个观察点叠N点AVG取M+N−1，叠N间隔CGR取M+N；MA60连续30日完整时至少89根 |
| 逐日对齐 | 每天高于当天MA而部分低于最终MA的上行序列，应TRUE；打乱返回顺序不改变结果 |
| 日历与missing | 节假日不计入，观察期停牌/漏采为UNKNOWN，不挪观察起点；空ALL不为TRUE |
| 三值条件 | UNKNOWN不被NE/NOT_IN反转；AND优先于OR，三值逻辑表与文档一致 |
| 算法边界 | 相同Decimal字符串、精度和outputScale得到同一比较结果；NaN/Infinity拒绝 |
| Python单一真值 | Java对返回值只组织业务，不重算；planHash/目标身份不匹配结果拒绝 |
| SUMMARY/FULL | 相同计划数值与truth一致；FULL包含全部预热点/观察点；超上限明确失败不假装完整 |
| 多源与分页 | 每标的各取所需周期，不被全局LIMIT吞掉；排行先过滤再TopN；对比不删UNKNOWN标的 |
| 引用与提醒 | right指标禁用/删除被保护；配置版本变化/解绑后的旧任务无效；持续TRUE只一条消息 |
| 未知与修订 | UNKNOWN不重置状态和推进完整水位；同末端同输入幂等；旧来源版本不能晚提交覆盖 |
| 快照 | V2保存并恢复所有参数/结果/所选证据，完全不请求新数据；不要求读取旧格式 |

[verified] 现有可扩展测试：`backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/ScreeningConditionTest.java`、`AlertMessageServiceTest.java`，以及`frontend/tests/analysis-pagination.test.cjs`、`frontend/tests/alert-rule.test.cjs`。更新这些测试验证新协议、Java编排和页面行为；算法真值测试移至Python纯计算模块。拟新增Python单元、SQL读取和HTTP契约测试文件，名称在实施时确定，不伪称已有覆盖。

已核实的现有验证入口（本轮未执行）：

```bash
node --test frontend/tests/analysis-pagination.test.cjs frontend/tests/alert-rule.test.cjs
npm --prefix frontend run build
mvn -f backend/pom.xml -pl data-analytics/data-analytics-server -am test
```

[assumed] 环境依赖、Maven测试基础设施和Python测试运行方式仍需实施时验证；`data-server/test.py`不能直接当作本功能测试套件。Python计算模块应可在不加载数据库配置/连接池的情况下做纯函数测试。

## 9. 风险与影响

- [graph][inferred] 共享取数接口6个直接依赖均按目标结构修改：MetricValueController负责NONE值入口；MetricValueQueryServiceImpl复用校验并接计划编译；Screening/Ranking/ComparisonServiceImpl消费Python数值和truth；AlertMessageServiceImpl消费结果并保持有界事务提交。图未解析调用点在实施时补查，不能凭图认定无其他引用。
- [inferred] 首要正确性风险是把周期名当成财务经济口径：季末值/累计值/单季值、日期与公告可见性必须分开。真实交易日历是必要能力，现有工作日推断不能冒充市场日历。
- [inferred] 统一Python会改变故障与容量边界：CPU计算可能阻塞事件循环、多个worker可能重复缓存、跨库无天然一致快照。用有界批次、计划内共享序列、超时/完整性状态和压测控制，不承诺未经测量的性能收益。
- [inferred] 返回完整预热序列会放大网络和Redis，故SUMMARY默认、FULL显式且有界；Java不能为了减小响应而删除所承诺FULL中的缺失点或必要输入。
- [inferred] 不再承担旧协议兼容风险；仍须避免同metricCode不同窗口覆盖、CGR按错间隔、几何均值错误处理负数和输出单位沿用来源字段等新结构风险。
- [inferred] 不保留历史数据迁移负担；提醒仍需完整依赖锁、configVersion、输入指纹和正确唯一键，否则会误报或重复发信。取消兼容不能删掉这些运行约束。
- [inferred] 不扩展为预计算平台或全历史回测服务；只有实测容量表明必要时才进一步改缓存/并行执行或数据预聚合。

## 10. 预计修改位置

以下仅为未来实施范围，本轮不修改这些文件。

| 已验证位置 / 拟新增位置 | 责任 |
| --- | --- |
| `frontend/src/views/appconfig/filtering/index.vue`、`ranking/index.vue`、`ranking/compare.vue` | 共用编辑器、V2请求、数值/条件结果、唯一ID |
| `frontend/src/views/appconfig/alertrule/AlertRuleEditorDialog.vue`、`AlertRulePage.vue` | V2规则编辑与摘要 |
| `frontend/src/types/screening.ts`、`ranking.ts`、`comparison.ts`；拟新增公共类型和编辑组件 | 有限模型、CGR参数、输出单位；直接修改不加旧模型适配 |
| analytics-api中的指标/筛选/排行/对比/提醒请求与响应 | 一次性V2类型和结果身份 |
| MetricValueQueryServiceImpl及拟新增MetricAnalysisService | 指标校验复用、受控binding、计划编译和结果验证 |
| Screening/Ranking/ComparisonServiceImpl、MetricValueController | 消费统一Python结果，保留业务组织职责 |
| AlertRuleServiceImpl、AlertMessageServiceImpl、AlertEvaluationWriter、AppMetricServiceImpl | 完整条件/依赖、最终truth提交、引用保护及幂等 |
| AnalysisExecutionContextFactory、AnalysisSnapshotStore | 快照直接V2，记录计算版本和证据级别 |
| MetricDatasetExecutionView、DatasetServiceImpl、`frontend/src/config/datasetMetadataDefinitions.ts` | 时间能力传递、HALF_YEAR配置选项 |
| DataServiceClient及拟新增内部执行计划/结果DTO | Python evaluate契约 |
| `data-server/app/api/v1/analytics/analytics_api.py`、metric_value schema/service | 接入统一计算和复用受控reader |
| 拟新增Python分析编排、纯表达式/条件计算与时间能力schema | 唯一聚合、对齐、比较、观察实现 |
| 提醒相关开发期DDL、entity/DTO/mapper | V2消息证据、runtime指纹和新幂等键；不做历史回填 |
| 现有前后端测试及拟新增Python测试 | 协议、算法、SQL边界与运行状态覆盖 |

## 11. 可复用实施上下文

```json
{
  "implementation_context": {
    "task_summary": "根据设计标记调整四页面通用时间条件：扩展周期及NONE/GEO_AVG/CGR；Python统一取数与求值，Java受控编译和组织业务；直接采用V2；本轮仅更新设计。",
    "acceptance_criteria": [
      "3年平均ROE、连续3年同比、单点及连续30日close>每日MA60语义正确",
      "WEEK/MONTH/QUARTER/HALF_YEAR/YEAR配合basis，财报口径与自然桶明确",
      "NONE无聚合窗口；GEO_AVG区分VALUE/GROWTH_FACTOR；CGR采用用户确认的端点对数模型，N间隔需N+1点",
      "Python唯一执行聚合/对齐/比较/观察，Java校验编译及组织排序分页/快照/提醒事务",
      "SUMMARY返回数值与truth，FULL另返回全部有界输入/预热点和观察点，禁止静默截断",
      "单一V2请求/消息/快照，无旧格式兼容、双写、历史迁移或回填",
      "缺失/公告可见性/真实交易日历/尺度/提醒全依赖和幂等可验证"
    ],
    "evidence_provenance": {
      "schema_version": 2,
      "head_commit": "b251dd2c7d584401c02781e1e70d528c92c80e16",
      "generated_plan_path": "docs/plans/2026-12-02-gitnexus-plan-shared-temporal-metric-conditions.md",
      "global_dirty_digest": {
        "algorithm": "sha256",
        "canonicalization": "gitnexus-evidence-provenance-v2 NUL-framed UTF-8 records",
        "value": "0a9c85780067d9afcd0764f307b60891e3cee927ee11eaeb5ec7826d10fd82cd"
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
          "path": "backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/request/AlertRuleSaveRequest.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:838f52f5a384410e580077c6eac98909ddb35abc008f8e92d8d61e919078c46e",
          "index_digest": "sha256:838f52f5a384410e580077c6eac98909ddb35abc008f8e92d8d61e919078c46e",
          "worktree_digest": "sha256:838f52f5a384410e580077c6eac98909ddb35abc008f8e92d8d61e919078c46e",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/request/MetricConditionRequest.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:24c7e694b04dfdde8fb3db52fe2e9591db984bd719bed96ea7b931ae4041452a",
          "index_digest": "sha256:24c7e694b04dfdde8fb3db52fe2e9591db984bd719bed96ea7b931ae4041452a",
          "worktree_digest": "sha256:24c7e694b04dfdde8fb3db52fe2e9591db984bd719bed96ea7b931ae4041452a",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/request/MetricQueryRequest.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:3b942cd7e59ef4fe8ad11b85ba09f6f77027ad718a212d0d4de58b238da9b4d9",
          "index_digest": "sha256:3b942cd7e59ef4fe8ad11b85ba09f6f77027ad718a212d0d4de58b238da9b4d9",
          "worktree_digest": "sha256:3b942cd7e59ef4fe8ad11b85ba09f6f77027ad718a212d0d4de58b238da9b4d9",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/pom.xml",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:35b03a59e8d9f8a4703f646d1af120e5871786a09cc4e76288b3c32b0463d44f",
          "index_digest": "sha256:35b03a59e8d9f8a4703f646d1af120e5871786a09cc4e76288b3c32b0463d44f",
          "worktree_digest": "sha256:35b03a59e8d9f8a4703f646d1af120e5871786a09cc4e76288b3c32b0463d44f",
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
          "head_digest": "sha256:8ad80303e252cbed8753fc71e87620dfaf1bef5a021f7b806ffde0c9314a3e89",
          "index_digest": "sha256:8ad80303e252cbed8753fc71e87620dfaf1bef5a021f7b806ffde0c9314a3e89",
          "worktree_digest": "sha256:8ad80303e252cbed8753fc71e87620dfaf1bef5a021f7b806ffde0c9314a3e89",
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
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:b3168f1b30964447a67c374e57f12d1a9fa33e25020bdcc731540e22ab75ca93",
          "index_digest": "sha256:b3168f1b30964447a67c374e57f12d1a9fa33e25020bdcc731540e22ab75ca93",
          "worktree_digest": "sha256:b3168f1b30964447a67c374e57f12d1a9fa33e25020bdcc731540e22ab75ca93",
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
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:03d64acf19788c7ec2050b8c0eef73d639802f3727e719f059eb5e304413bbb8",
          "index_digest": "sha256:03d64acf19788c7ec2050b8c0eef73d639802f3727e719f059eb5e304413bbb8",
          "worktree_digest": "sha256:03d64acf19788c7ec2050b8c0eef73d639802f3727e719f059eb5e304413bbb8",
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
          "head_digest": "sha256:80e5c67d706a634eeb1a0bf8ec07c6d5d9cfa123d219dd93fbc305b4aa2150a0",
          "index_digest": "sha256:80e5c67d706a634eeb1a0bf8ec07c6d5d9cfa123d219dd93fbc305b4aa2150a0",
          "worktree_digest": "sha256:80e5c67d706a634eeb1a0bf8ec07c6d5d9cfa123d219dd93fbc305b4aa2150a0",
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
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:9de1db9dce5f0da9a706a7ec4ccc6a9db26037dbeb63e1895740239ec08c9bd3",
          "index_digest": "sha256:9de1db9dce5f0da9a706a7ec4ccc6a9db26037dbeb63e1895740239ec08c9bd3",
          "worktree_digest": "sha256:9de1db9dce5f0da9a706a7ec4ccc6a9db26037dbeb63e1895740239ec08c9bd3",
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
          "head_digest": "sha256:3bf6729c346c37c040c10b08f8c110f3560b2100f2b94242f805d449dabacc6c",
          "index_digest": "sha256:3bf6729c346c37c040c10b08f8c110f3560b2100f2b94242f805d449dabacc6c",
          "worktree_digest": "sha256:3bf6729c346c37c040c10b08f8c110f3560b2100f2b94242f805d449dabacc6c",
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
          "head_digest": "sha256:a3754876199e272d348477e75c3f430c3f345329527bfdf9da58b353f835f4b2",
          "index_digest": "sha256:a3754876199e272d348477e75c3f430c3f345329527bfdf9da58b353f835f4b2",
          "worktree_digest": "sha256:a3754876199e272d348477e75c3f430c3f345329527bfdf9da58b353f835f4b2",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AlertEvaluationWriter.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:8f7c11108cb12a2fa2627345dce80f359380f62a8627ce62d1567f84722e84b0",
          "index_digest": "sha256:8f7c11108cb12a2fa2627345dce80f359380f62a8627ce62d1567f84722e84b0",
          "worktree_digest": "sha256:8f7c11108cb12a2fa2627345dce80f359380f62a8627ce62d1567f84722e84b0",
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
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:dac08027408ce7d94505671c6037715d0792dc96adc093ced8c11ce83595d5bc",
          "index_digest": "sha256:dac08027408ce7d94505671c6037715d0792dc96adc093ced8c11ce83595d5bc",
          "worktree_digest": "sha256:dac08027408ce7d94505671c6037715d0792dc96adc093ced8c11ce83595d5bc",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisParameterCodec.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:098f48b4ae9ed919f8dd469d52a092fe4c708777173d2317598938a6ca529abb",
          "index_digest": "sha256:098f48b4ae9ed919f8dd469d52a092fe4c708777173d2317598938a6ca529abb",
          "worktree_digest": "sha256:098f48b4ae9ed919f8dd469d52a092fe4c708777173d2317598938a6ca529abb",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:db0dd65ca98c12fadcd083350f81ed8ce7eb439899ff24ceedd8c71eb3b7b7b1",
          "index_digest": "sha256:db0dd65ca98c12fadcd083350f81ed8ce7eb439899ff24ceedd8c71eb3b7b7b1",
          "worktree_digest": "sha256:db0dd65ca98c12fadcd083350f81ed8ce7eb439899ff24ceedd8c71eb3b7b7b1",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V3__create_alert_message.sql",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:a62c376b04e91162bd2a0b10c54a1c80f8a2daac773d446de55f7fdaa27ade9b",
          "index_digest": "sha256:a62c376b04e91162bd2a0b10c54a1c80f8a2daac773d446de55f7fdaa27ade9b",
          "worktree_digest": "sha256:a62c376b04e91162bd2a0b10c54a1c80f8a2daac773d446de55f7fdaa27ade9b",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V6__decouple_alert_rule_targets.sql",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:a9efbc2fcf09ed66989c062b4b0f7a568471135840471e426c801668a2c1c16a",
          "index_digest": "sha256:a9efbc2fcf09ed66989c062b4b0f7a568471135840471e426c801668a2c1c16a",
          "worktree_digest": "sha256:a9efbc2fcf09ed66989c062b4b0f7a568471135840471e426c801668a2c1c16a",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertMessageServiceTest.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:de16843b05cf0ae605ba91c27ce7ce28794d19c6878900949b517402c3afdf94",
          "index_digest": "sha256:de16843b05cf0ae605ba91c27ce7ce28794d19c6878900949b517402c3afdf94",
          "worktree_digest": "sha256:de16843b05cf0ae605ba91c27ce7ce28794d19c6878900949b517402c3afdf94",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/ScreeningConditionTest.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:4242b6d145a07787cca92d63566937987fcb73e0252eb38783709b259df3f4e9",
          "index_digest": "sha256:4242b6d145a07787cca92d63566937987fcb73e0252eb38783709b259df3f4e9",
          "worktree_digest": "sha256:4242b6d145a07787cca92d63566937987fcb73e0252eb38783709b259df3f4e9",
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
          "head_digest": "sha256:96c7cb867170b0a24d4f417c8141a7711cf1f79d738a7c1ceb47fb6e60ecad41",
          "index_digest": "sha256:96c7cb867170b0a24d4f417c8141a7711cf1f79d738a7c1ceb47fb6e60ecad41",
          "worktree_digest": "sha256:96c7cb867170b0a24d4f417c8141a7711cf1f79d738a7c1ceb47fb6e60ecad41",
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
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:465e308f9aa0ef374699ace3da5ef6e421b69163b9c2903f821c0835caf86efc",
          "index_digest": "sha256:465e308f9aa0ef374699ace3da5ef6e421b69163b9c2903f821c0835caf86efc",
          "worktree_digest": "sha256:465e308f9aa0ef374699ace3da5ef6e421b69163b9c2903f821c0835caf86efc",
          "untracked_digest": "absent"
        },
        {
          "path": "backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:65aeb3a97aeae6d90b2ebc8a762aa3898b6cb92d39ab738530810ead0584eead",
          "index_digest": "sha256:65aeb3a97aeae6d90b2ebc8a762aa3898b6cb92d39ab738530810ead0584eead",
          "worktree_digest": "sha256:65aeb3a97aeae6d90b2ebc8a762aa3898b6cb92d39ab738530810ead0584eead",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/api/v1/analytics/analytics_api.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:c8d3ef9d5da6e496b9778dd61aeb228efc5cb4b9da505a37006207fc60946629",
          "index_digest": "sha256:c8d3ef9d5da6e496b9778dd61aeb228efc5cb4b9da505a37006207fc60946629",
          "worktree_digest": "sha256:c8d3ef9d5da6e496b9778dd61aeb228efc5cb4b9da505a37006207fc60946629",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/core/db.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:873f70ef8a275221677f885e28ec1cb6b2ce46ccda4058f6987715de2d2dc655",
          "index_digest": "sha256:873f70ef8a275221677f885e28ec1cb6b2ce46ccda4058f6987715de2d2dc655",
          "worktree_digest": "sha256:873f70ef8a275221677f885e28ec1cb6b2ce46ccda4058f6987715de2d2dc655",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/schemas/analytics/metric_value.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:eeea666ed0c20816691367f3bb3ca4aef5fae998f26c54758f02089c84027e1c",
          "index_digest": "sha256:eeea666ed0c20816691367f3bb3ca4aef5fae998f26c54758f02089c84027e1c",
          "worktree_digest": "sha256:eeea666ed0c20816691367f3bb3ca4aef5fae998f26c54758f02089c84027e1c",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/service/analytics/dataset_row_service.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:b1c5a7907d124375559e5ec49e2fab86fa0a6f140ac2446a973ab67bcd0f5af7",
          "index_digest": "sha256:b1c5a7907d124375559e5ec49e2fab86fa0a6f140ac2446a973ab67bcd0f5af7",
          "worktree_digest": "sha256:b1c5a7907d124375559e5ec49e2fab86fa0a6f140ac2446a973ab67bcd0f5af7",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/service/analytics/metric_value_service.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:f3effc93bdbc4c094a4c07397ce98938f9dacd22e783724b43b64d614dd1d538",
          "index_digest": "sha256:f3effc93bdbc4c094a4c07397ce98938f9dacd22e783724b43b64d614dd1d538",
          "worktree_digest": "sha256:f3effc93bdbc4c094a4c07397ce98938f9dacd22e783724b43b64d614dd1d538",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/service/analytics/stock_service.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:dfa2f6d909e58c47b0773215d2ca49efc8bab1442db47cdb4e0e8b90bbe519d8",
          "index_digest": "sha256:dfa2f6d909e58c47b0773215d2ca49efc8bab1442db47cdb4e0e8b90bbe519d8",
          "worktree_digest": "sha256:dfa2f6d909e58c47b0773215d2ca49efc8bab1442db47cdb4e0e8b90bbe519d8",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/tasks/finance_data/finance_indicator_data_task.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:d9e79f0f5a37fcd466629466a41669279560cb911fb70a492886a4a81b9e9773",
          "index_digest": "sha256:d9e79f0f5a37fcd466629466a41669279560cb911fb70a492886a4a81b9e9773",
          "worktree_digest": "sha256:d9e79f0f5a37fcd466629466a41669279560cb911fb70a492886a4a81b9e9773",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/utils/datetime_utils.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:ca13a33b2b4df7fd987a4460cb329aef888895f659f4515a74bf7a83862c4a6d",
          "index_digest": "sha256:ca13a33b2b4df7fd987a4460cb329aef888895f659f4515a74bf7a83862c4a6d",
          "worktree_digest": "sha256:ca13a33b2b4df7fd987a4460cb329aef888895f659f4515a74bf7a83862c4a6d",
          "untracked_digest": "absent"
        },
        {
          "path": "data-server/app/utils/indicator_utils.py",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:23c856b8bd7ead5c6a438d15db857f4005182abff26abf6cf31e328c2d14a0c6",
          "index_digest": "sha256:23c856b8bd7ead5c6a438d15db857f4005182abff26abf6cf31e328c2d14a0c6",
          "worktree_digest": "sha256:23c856b8bd7ead5c6a438d15db857f4005182abff26abf6cf31e328c2d14a0c6",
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
          "head_digest": "sha256:5068c332120cc7616fd14ed4f95a7129d445a3d48040a18090a96401aff3a16b",
          "index_digest": "sha256:5068c332120cc7616fd14ed4f95a7129d445a3d48040a18090a96401aff3a16b",
          "worktree_digest": "sha256:5068c332120cc7616fd14ed4f95a7129d445a3d48040a18090a96401aff3a16b",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/types/comparison.ts",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:ffc9400782cfb0fa226cd0659d3299af51adda8036b178b0a8e5e998e090596d",
          "index_digest": "sha256:ffc9400782cfb0fa226cd0659d3299af51adda8036b178b0a8e5e998e090596d",
          "worktree_digest": "sha256:ffc9400782cfb0fa226cd0659d3299af51adda8036b178b0a8e5e998e090596d",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/types/ranking.ts",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:9b35e6df70fc36f8016ffda7d8da93a6b8c1d994f922bfd5661da6a090781571",
          "index_digest": "sha256:9b35e6df70fc36f8016ffda7d8da93a6b8c1d994f922bfd5661da6a090781571",
          "worktree_digest": "sha256:9b35e6df70fc36f8016ffda7d8da93a6b8c1d994f922bfd5661da6a090781571",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/types/screening.ts",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:b9370f6453188541289989c18abf9ea49fd253155a1f33304001b23ef559a0d8",
          "index_digest": "sha256:b9370f6453188541289989c18abf9ea49fd253155a1f33304001b23ef559a0d8",
          "worktree_digest": "sha256:b9370f6453188541289989c18abf9ea49fd253155a1f33304001b23ef559a0d8",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/views/appconfig/alertrule/AlertRuleEditorDialog.vue",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:09580506be8a4007a083b332dfa6866ee50b07e6cae8bf9c6fd5fc96d7d17d5e",
          "index_digest": "sha256:09580506be8a4007a083b332dfa6866ee50b07e6cae8bf9c6fd5fc96d7d17d5e",
          "worktree_digest": "sha256:09580506be8a4007a083b332dfa6866ee50b07e6cae8bf9c6fd5fc96d7d17d5e",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/views/appconfig/alertrule/AlertRulePage.vue",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:3f35888295ab28d23f5471e84fef55f9516f89f79a2f7db1a3b1d074e3177a09",
          "index_digest": "sha256:3f35888295ab28d23f5471e84fef55f9516f89f79a2f7db1a3b1d074e3177a09",
          "worktree_digest": "sha256:3f35888295ab28d23f5471e84fef55f9516f89f79a2f7db1a3b1d074e3177a09",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/views/appconfig/filtering/index.vue",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:5c7de9710155932f2f8da6f89abf5e8168402d1f2436e28e74ad555cdd39469f",
          "index_digest": "sha256:5c7de9710155932f2f8da6f89abf5e8168402d1f2436e28e74ad555cdd39469f",
          "worktree_digest": "sha256:5c7de9710155932f2f8da6f89abf5e8168402d1f2436e28e74ad555cdd39469f",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/views/appconfig/ranking/compare.vue",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:1957d02112062139da26eda134e6d4028af787682e34aaee0b9aec1c082cdef8",
          "index_digest": "sha256:1957d02112062139da26eda134e6d4028af787682e34aaee0b9aec1c082cdef8",
          "worktree_digest": "sha256:1957d02112062139da26eda134e6d4028af787682e34aaee0b9aec1c082cdef8",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/src/views/appconfig/ranking/index.vue",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:837c7fd88e2c80e94dcc30b07624568e63c9e0383f3958424ed3bd81efb766ba",
          "index_digest": "sha256:837c7fd88e2c80e94dcc30b07624568e63c9e0383f3958424ed3bd81efb766ba",
          "worktree_digest": "sha256:837c7fd88e2c80e94dcc30b07624568e63c9e0383f3958424ed3bd81efb766ba",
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
          "head_digest": "sha256:e83dc4ab38b23826d79728734826df0fd7163a63b9f4eb8d8f5741d91a120ab0",
          "index_digest": "sha256:e83dc4ab38b23826d79728734826df0fd7163a63b9f4eb8d8f5741d91a120ab0",
          "worktree_digest": "sha256:e83dc4ab38b23826d79728734826df0fd7163a63b9f4eb8d8f5741d91a120ab0",
          "untracked_digest": "absent"
        },
        {
          "path": "frontend/tests/analysis-pagination.test.cjs",
          "object_kind": {
            "head": "regular",
            "index": "regular",
            "worktree": "regular",
            "untracked": "absent"
          },
          "state": "clean",
          "rename_from": null,
          "rename_to": null,
          "head_digest": "sha256:4408c0bde2ae3343b684da3e5fef6a85dc1a541c71483cb937da88c60a548cab",
          "index_digest": "sha256:4408c0bde2ae3343b684da3e5fef6a85dc1a541c71483cb937da88c60a548cab",
          "worktree_digest": "sha256:4408c0bde2ae3343b684da3e5fef6a85dc1a541c71483cb937da88c60a548cab",
          "untracked_digest": "absent"
        }
      ]
    },
    "primary_symbols": [
      {
        "symbol": "queryMetricValues",
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java",
        "lines": "59-98",
        "role": "复用受控指标和Dataset解析；直接更新执行契约，不增加旧协议适配"
      },
      {
        "symbol": "matchesCondition",
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java",
        "lines": "279-301",
        "role": "当前比较和missing语义证据；目标真值求值移入Python"
      },
      {
        "symbol": "query_dataset_values",
        "file": "data-server/app/service/analytics/metric_value_service.py",
        "lines": "18-39",
        "role": "当前最新单值读取；白名单及单Dataset SQL复用为有界reader"
      },
      {
        "symbol": "commit",
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AlertEvaluationWriter.java",
        "lines": "38-76",
        "role": "接收Python最终truth/证据；保持版本、绑定、水位、状态和幂等事务"
      },
      {
        "symbol": "saveOrUpdateAlertRule",
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertRuleServiceImpl.java",
        "lines": "81-126",
        "role": "直接存完整V2条件，覆盖左右依赖并保留runtime并发版本"
      }
    ],
    "related_symbols": [
      {
        "symbol": "ScreeningServiceImpl.execute",
        "relationship": "CALLS shared metric query",
        "relevance": "筛选适配"
      },
      {
        "symbol": "RankingServiceImpl.execute",
        "relationship": "CALLS shared metric query",
        "relevance": "排行过滤和数值键"
      },
      {
        "symbol": "ComparisonServiceImpl.execute",
        "relationship": "CALLS shared metric query",
        "relevance": "数值与条件行"
      },
      {
        "symbol": "AlertMessageServiceImpl.evaluateBatch",
        "relationship": "CALLS shared metric query",
        "relevance": "按完整依赖合并查询"
      },
      {
        "symbol": "DataServiceClient.queryDatasetMetricValues",
        "relationship": "Feign HTTP boundary",
        "relevance": "更新到统一evaluate契约；无旧接口适配承诺"
      },
      {
        "symbol": "AppMetricServiceImpl.assertMetricNotReferenced",
        "relationship": "reference lifecycle",
        "relevance": "覆盖right依赖"
      },
      {
        "symbol": "AnalysisExecutionContextFactory.create",
        "relationship": "metadata capture",
        "relevance": "冻结表达式口径"
      },
      {
        "symbol": "AnalysisSnapshotStore.save",
        "relationship": "snapshot",
        "relevance": "只保存并读取V2请求、结果及选定证据，不重取数"
      },
      {
        "symbol": "calculate_ma_df",
        "relationship": "equivalent existing calculation",
        "relevance": "确认MA60滚动语义，不直接调用整个详情服务"
      }
    ],
    "execution_path": [
      "四类Vue页面通过公共表达式/条件编辑器提交单一V2模型",
      "Java验证枚举/能力/完整左右依赖并解析受控Dataset绑定",
      "Java规范化ID/表达式键，编译有界计划并按标的批次调用Python",
      "Python单Dataset读取并按真实日历、报告可见性和版本规范化周期序列",
      "Python执行NONE/AVG/SUM/MIN/MAX/GEO_AVG/CGR、对齐、比较、ALL和三值条件组",
      "Python返回最终数值/truth/证据；FULL另包含所用有界输入和逐观察点",
      "Java验证结果身份/完整性，执行筛选、排序TopN分页、对比组织或提醒事务提交",
      "现有缓存/快照直接保存V2；提醒消息保存最终结论与窗口证据"
    ],
    "pdg_constraints": [
      {
        "description": "IS_NULL提前返回，普通missing比较不命中；新UNKNOWN不能被NE反转",
        "affected_statements": [
          "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java:281",
          "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java:288"
        ],
        "implementation_consequence": "Python统一三值求值；普通missing不命中且不能被NE反转；Java不重复求值，无V1分支"
      },
      {
        "description": "asOf过滤使用绑定参数并在选最新版本前生效",
        "affected_statements": [
          "data-server/app/service/analytics/metric_value_service.py:53"
        ],
        "implementation_consequence": "历史查询先可见时间过滤再选版本/截窗口"
      }
    ],
    "architectural_patterns": [
      {
        "pattern": "Java resolves AppMetric and Dataset, Python reads one controlled Dataset",
        "example_location": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java:59",
        "usage_guidance": "复用可信绑定和单Dataset读取；Python内存跨Dataset对齐并完成唯一计算"
      },
      {
        "pattern": "remote fetch outside per-binding alert transaction",
        "example_location": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertMessageServiceImpl.java:80",
        "usage_guidance": "Python取数及求值在事务外；Java事务保留版本/全依赖检查、失败隔离、锁序及幂等"
      }
    ],
    "files_to_modify": [
      {
        "file": "frontend/src/views/appconfig/filtering/index.vue",
        "symbols": [
          "toRequest"
        ],
        "intended_change": "V2条件和ID/结果显示"
      },
      {
        "file": "frontend/src/views/appconfig/ranking/index.vue",
        "symbols": [
          "request"
        ],
        "intended_change": "表达式排序键和可选过滤"
      },
      {
        "file": "frontend/src/views/appconfig/ranking/compare.vue",
        "symbols": [
          "request"
        ],
        "intended_change": "表达式值与条件行"
      },
      {
        "file": "frontend/src/views/appconfig/alertrule/AlertRuleEditorDialog.vue",
        "symbols": [
          "submit"
        ],
        "intended_change": "共用条件编辑器与V2提交"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/MetricValueQueryServiceImpl.java",
        "symbols": [
          "queryMetricValues"
        ],
        "intended_change": "复用受控绑定校验、接统一计划编译；全部消费者直接更新为目标契约"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertRuleServiceImpl.java",
        "symbols": [
          "saveOrUpdateAlertRule"
        ],
        "intended_change": "完整条件存储与依赖校验"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AlertEvaluationWriter.java",
        "symbols": [
          "commit"
        ],
        "intended_change": "统一求值结果提交与消息证据、幂等"
      },
      {
        "file": "data-server/app/service/analytics/metric_value_service.py",
        "symbols": [
          "query_dataset_values"
        ],
        "intended_change": "抽取复用单Dataset reader，支持有界历史和NONE路径；接Python统一求值"
      },
      {
        "file": "frontend/src/views/appconfig/alertrule/AlertRulePage.vue",
        "symbols": [],
        "intended_change": "显示V2条件及窗口摘要"
      },
      {
        "file": "frontend/src/types/screening.ts",
        "symbols": [],
        "intended_change": "统一表达式和条件模型；排行/对比类型同步修改"
      },
      {
        "file": "frontend/src/config/datasetMetadataDefinitions.ts",
        "symbols": [],
        "intended_change": "HALF_YEAR及时间能力维护选项"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ScreeningServiceImpl.java",
        "symbols": [
          "execute",
          "matchesCondition"
        ],
        "intended_change": "消费Python结论，移除Java重复真值求值"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/RankingServiceImpl.java",
        "symbols": [
          "execute"
        ],
        "intended_change": "消费Python过滤及数值，Java排序/TopN/分页"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/ComparisonServiceImpl.java",
        "symbols": [
          "execute"
        ],
        "intended_change": "组织表达式/条件矩阵，保留UNKNOWN标的"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertMessageServiceImpl.java",
        "symbols": [
          "evaluateBatch"
        ],
        "intended_change": "批量完整依赖计划，Python结果交事务提交"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AppMetricServiceImpl.java",
        "symbols": [
          "assertMetricNotReferenced"
        ],
        "intended_change": "保护左右两侧完整依赖"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisExecutionContextFactory.java",
        "symbols": [
          "create"
        ],
        "intended_change": "冻结计算版本、尺度、窗口和证据级别"
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java",
        "symbols": [
          "save"
        ],
        "intended_change": "直接V2快照；无旧格式回放或转换"
      },
      {
        "file": "data-server/app/api/v1/analytics/analytics_api.py",
        "symbols": [],
        "intended_change": "拟接入统一metric-analysis/evaluate路由"
      },
      {
        "file": "拟新增公共前端类型/MetricExpressionEditor.vue/MetricConditionEditor.vue（位置实施时确定）",
        "symbols": [],
        "intended_change": "四页面共享有限模型，CGR点数/年化和GEO_AVG口径提示"
      },
      {
        "file": "拟新增Java MetricAnalysisService/内部执行DTO及Python分析编排/纯计算模块（位置实施时确定）",
        "symbols": [],
        "intended_change": "Java编译受控计划；Python唯一完成取数聚合对齐比较观察；SUMMARY/FULL契约"
      },
      {
        "file": "提醒相关开发期DDL/entity/mapper（具体清单实施时核对）",
        "symbols": [],
        "intended_change": "直接V2条件/证据/runtime和evaluation_key，不做旧数据迁移或回填"
      }
    ],
    "tests": [
      {
        "file": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/ScreeningConditionTest.java",
        "scenarios": [
          "Java消费Python三值结果并保持筛选业务语义",
          "多表达式身份和全依赖编译",
          "错误planHash/缺失目标/截断批次拒绝；不在Java测试中另实现公式"
        ]
      },
      {
        "file": "backend/data-analytics/data-analytics-server/src/test/java/com/exchange/platform/analytics/service/AlertMessageServiceTest.java",
        "scenarios": [
          "Python最终truth驱动false→true",
          "UNKNOWN不重置或推进完整水位",
          "配置版本变化/解绑后旧任务无效",
          "左右全依赖批次及幂等",
          "同末端修订仅接收有序新版本"
        ]
      },
      {
        "file": "frontend/tests/analysis-pagination.test.cjs",
        "scenarios": [
          "同metricCode不同表达式不覆盖",
          "V2快照保存恢复且不重取数",
          "排行先过滤TopN",
          "对比UNKNOWN不删标的"
        ]
      },
      {
        "file": "frontend/tests/alert-rule.test.cjs",
        "scenarios": [
          "V2编辑保存恢复NONE/GEO_AVG/CGR全部参数",
          "右指标/观察/输出单位和年化摘要"
        ]
      },
      {
        "file": "拟新增Python纯计算、SQL读取与HTTP契约测试（路径/入口实施时确定）",
        "scenarios": [
          "100→133.1跨3年CGR=10%，必须4点；半年100→121跨2期每期10%/年化21%",
          "GEO_AVG VALUE(1,4)=2；GROWTH_FACTOR(+20%,-10%)约3.92304845413264%；无效定义域UNKNOWN",
          "真实日历/缺失/完整桶/年度财报筛选及先公告可见过滤后版本去重",
          "N点AVG观察M点需M+N−1；N间隔CGR需M+N；MA60连续30日对齐及89根预热",
          "三值比较、ALL完整性、组内AND优先及Decimal边界",
          "多Dataset/每标的有界读取；SUMMARY/FULL真值一致、预热点完整、上限拒绝",
          "累计季度利润SUM拒绝，不把累计同比当单季同比或净利润水平CGR",
          "累计流量QUARTER/HALF_YEAR的CGR拒绝；改用YEAR或独立单期口径；表达式末端规范值与比较/返回一致"
        ]
      }
    ],
    "verification_commands": [
      "node --test frontend/tests/analysis-pagination.test.cjs frontend/tests/alert-rule.test.cjs",
      "npm --prefix frontend run build",
      "mvn -f backend/pom.xml -pl data-analytics/data-analytics-server -am test"
    ],
    "risks": [
      "图依赖只作下界；FTS降级及工具staleness提示与status不一致已披露",
      "报告期/累计经济口径/公告可见性/复权或尺度混淆",
      "CGR间隔点数、年化或非正端点处理错误；GEO_AVG口径混淆",
      "Python CPU阻塞、源序列内存、FULL网络及Redis容量；跨库无天然一致快照",
      "相同metricCode不同表达式覆盖，或Java重新计算与Python分叉",
      "提醒仅覆盖左依赖或dataTime导致误报、重复提交或错误水位"
    ],
    "assumptions": [
      "财务默认每标的最新已披露匹配周期；固定年度/季度通过endPeriod表达，实施时与产品核对默认值",
      "通过实际Dataset元数据和部署数据核对真实日历、公告时刻、累计口径、修订版本、复权和valueScale；缺能力拒绝配置",
      "WEEK年化52、Decimal34/ROUND_HALF_EVEN/outputScale18为建议默认；实施前固定口径和验收数据并记录calculationVersion",
      "检查来源修订键是否可排序；无有序来源版本时不开放已确认末端修订重放",
      "用容量测试确定FULL点数/批次/并发及线程或进程执行方式，不能宣称已验证性能",
      "核对Python依赖和测试入口，不将data-server/test.py当功能测试；本轮只有独立公式验证和文档检查，无业务测试"
    ],
    "open_questions": [
      "横向比较默认使用每标的最新周期还是固定周期，需产品最终确认",
      "来源是否保留真实历史更正版本和可比较修订键，需实际数据核对",
      "真实交易日历绑定、年化/数值尺度和容量默认值需实施时核实或固定"
    ],
    "avoid": [
      "本轮只更新此设计，不修改业务代码/测试/配置/数据库",
      "不得在主机直接运行gitnexus，不重复全仓探索",
      "不得引入V1/V2双版本适配、旧构造器/旧快照兼容、双写或历史消息回填",
      "不得让Java重新实现聚合/对齐/比较/ALL；Python是唯一数值与truth实现",
      "不得以最终MA60比较全部历史close，或按数组下标对齐",
      "不得将季度/半年累计值视作独立单期，或对增长率指标再次做水平CGR",
      "不得把N个点当N个CGR间隔、对负端点取绝对值，或用记录数替代真实日历跨度",
      "不得把缺失/无效定义域/截断转换成通过，不静默丢掉窗口点",
      "不得只校验左指标依赖、把metricCode或任意前端ID当表达式语义键",
      "不得只返回原始点交Java重算；不得将SUMMARY快照冒充可恢复FULL证据",
      "不得移除configVersion/完整依赖锁/有序修订校验和幂等机制",
      "不得扩展为任意脚本/跨频ASOF/自动单期财务转换/独立计算平台或完整回测"
    ]
  }
}
```

## 12. 假设、开放项与推迟范围

- [inferred] 已确定：使用YEAR/QUARTER/HALF_YEAR报告期、WEEK/MONTH等自然周期；显式NONE/GEO_AVG/CGR；CGR采用用户确认的端点对数法；统一Python计算；直接V2，无旧数据兼容与迁移设计。
- [assumed] 默认财务窗口从每标的最新已披露匹配周期向前取，横向比较如需固定年度/季度，提供显式endPeriod并显示实际区间。具体默认年度选择仍需业务确认，不影响本轮协议。
- [assumed] Dataset的真实日历、公告可见时刻、财务累计口径、正值域、可排序修订版本、复权与单位尺度需实施核实。缺失能力时拒绝相应配置；不能静默推断或把所有负值当缺失。
- [assumed] WEEK按52期年化、Decimal34位/outputScale18位是建议默认，实施时以产品数值口径固定并记录calculationVersion；更改这些默认需要更新验收数据。
- [assumed] 同末端修订重评仅在来源提供可比较版本时开放，否则明确不重放；跨库一致性以已记录的源版本/就绪状态为限，不能宣称完整PIT回测。
- [assumed] FULL证据大小上限、批次并发及线程/进程执行方式需要容量测试；SUMMARY快照不承诺日后补出未保存的FULL证据。
- [inferred] 推迟：自动财务单期值换算、跨频ASOF比较、任意公式嵌套、脚本、独立计算服务、预计算平台、历史提醒补发及完整回测。ANY/至少K次等可沿observation扩展，本期只ALL。
- [graph] FTS不可用和工具staleness提示缓存差异仍已披露；本轮依据索引status、源码摘要和定向源码核实，未验证生产数据完整性或运行性能。

## 13. 完成标准

本轮：原标记全部替换为明确决策；单位、公式、协议、三端边界、提醒/快照、步骤和验收矩阵无相互冲突；实施上下文同步更新；仅原位修改本文档，保存安全写入器生成的原文备份。

未来实施：四类页面均能按统一V2编辑/执行/解释；NONE/GEO_AVG/CGR和新增周期正确；Python是唯一指标与条件求值实现；Java受控编译与业务状态完整；窗口缺失/截断不误报；CGR与连续同比不混淆；引用、提醒幂等和快照可验证；实际测试及detect_changes通过后再发布。
