# 通用时间指标条件：运行与验证

实现对应 `docs/plans/2026-12-02-gitnexus-plan-shared-temporal-metric-conditions.md`。四类页面统一使用 schemaVersion=2；Java 编译可信绑定并组织业务，Python 计算数值、对齐、比较和 ALL。未配置时间能力的指标仍能使用 NONE 最新原值。

## Dataset 能力配置

在现有 Dataset 的 `custom_properties.temporalCapabilities` 中声明能力。`periodColumn`、`availableTimeColumn`、`versionColumn` 的配置值为 Dataset **逻辑字段编码**，Java 从当前字段映射解析为受控物理列。前端仅提交 metricCode。日期列应为 DATE，精确公告时刻应为 DATETIME；字符串日期应先在数据集存储层规范化。

以下是日线数据集示例；字段编码、市场编码和来源名称须替换为实际部署值：

```json
{
  "temporalCapabilities": {
    "units": ["TRADE_DAY", "WEEK", "MONTH", "QUARTER", "HALF_YEAR", "YEAR"],
    "bases": ["CALENDAR", "TRADE_BAR"],
    "methods": ["NONE", "AVG", "SUM", "MIN", "MAX", "GEO_AVG", "CGR"],
    "periodColumn": "trade_date",
    "availableTimeColumn": "trade_date",
    "defaultUnit": "TRADE_DAY",
    "defaultBasis": "CALENDAR",
    "dailyClose": true,
    "valueBasis": "STOCK",
    "valueKind": "LEVEL",
    "valueScale": "1",
    "adjustment": "NONE",
    "calendarCode": "SSE",
    "tradingDaysPerYear": 252,
    "calendar": {
      "schemaName": "type_basic_data",
      "tableName": "exchange_calendar",
      "dateColumn": "calendar_date",
      "openColumn": "is_open",
      "marketColumn": "market_code",
      "marketCode": "SSE"
    },
    "fields": {
      "close": {"methods": ["NONE", "AVG", "MIN", "MAX", "CGR"], "outputUnit": "PRICE"}
    }
  }
}
```

calendar 是后端可信配置，列名为物理列；必须提供截至执行日连续的自然日记录，包含休市日（is_open=0）和开市日（is_open=1），不能只存开市日。跨数据集指标须有一致的 calendarCode、复权口径、币种与可比较输出单位。时间能力默认拒绝，字段级 units/bases/methods 只能收窄。

财务数据集改用 `bases:["REPORT_PERIOD"]`，声明 YEAR/QUARTER/HALF_YEAR，并设置报告期和公告字段。只有公告日期时设置 `availableDateOnly:true`，统一从次日零时可见。累计利润使用 `valueBasis:"CUMULATIVE_FLOW"`；禁止 SUM、季度/半年 CGR。ROE 等比率使用 `valueKind:"RATIO"`，同比使用 `GROWTH_RATE`，均不开放水平 CGR。源值若为 15 表示 15%，设置 `valueScale:"0.01"`、`outputUnit:"RATIO"`，固定值输入按源尺度转换；派生 CGR 与增长因子均值的固定比较值直接输入比率（20% 输入 0.20）。

GEO_AVG 的 GROWTH_FACTOR 需声明 `growthChain:{"nonOverlapping":true,"units":["YEAR"],"basis":"REPORT_PERIOD"}`；滚动年度同比不能声明为季度不重叠增长链。财务 NONE 默认取最新已披露原值，显式 YEAR 采样才只取年末报告。固定比较期通过 endPeriod 传入完整周期末日。

Python 按现有固定 schema 解析 engine，另通过部署环境变量核对 Dataset 的 dataSourceCode：

```text
ANALYTICS_SOURCE_TYPE_BASIC_DATA=<已配置来源编码>
ANALYTICS_SOURCE_TYPE_EXCHANGE_DATA=<已配置来源编码>
ANALYTICS_SOURCE_TYPE_FINANCE_DATA=<已配置来源编码>
```

这些编码仅选择已配置的来源，不新增数据库连接。内部接口为 `POST /api/v1/data-analytics/metric-analysis/evaluate`。本功能没有修改已部署数据库，开发期 DDL 直接采用 V2；已有开发库应按项目既有方式重建，不能在有业务数据的库上直接套用修改后的旧迁移文件。

## 固定计算口径与边界

calculationVersion 为 `temporal-v2-endpoint-log`；Decimal 精度34、HALF_EVEN、输出18位小数，数值通过字符串传输。CGR 采用端点对数复合增长，跨 N 期需 N+1 点，首尾须正；半年每年2期、季度4、月12、周52；交易日年化需显式 tradingDaysPerYear。日线统一在上海时间17:30后可使用当日已收盘值；来源若有更晚就绪时间，应使用精确 availableTimeColumn 表达。

Python 按数据集、标的批次有界读取，从16期逐步扩展到每标的20000期，包含可见修订。单请求累计读取不超过100000输入点，FULL 不超过10000响应点，日历最多25000天；并发4、超时60秒。单标的累计计算输入工作量上限1000000；重叠表达式/锚点缓存，超限明确拒绝。上述是保守保护值，容量结论限于合成夹具，不能视为生产 SLA。

FULL 保存本次所需输入和预热、缺失周期及逐观察点；seriesId 按指标与采样口径标识共享序列。SUMMARY 保存结果与摘要，保存后不会再从最新来源补算 FULL。UNKNOWN 不清除提醒真值，也不推进完整水位；未有可信单调来源修订序列前，同末端修订不重放。

## 验证

```bash
node --test frontend/tests/analysis-pagination.test.cjs frontend/tests/alert-rule.test.cjs frontend/tests/temporal-metric.test.cjs
node --test frontend/tests/alert-rule.browser.cjs
npm --prefix frontend run build
mvn -f backend/pom.xml -pl data-analytics/data-analytics-server -am test
mvn -f backend/pom.xml -pl data-collection/data-collection-server -am test
cd data-server
python3 -m unittest discover -s tests -v
```

Python 使用项目 Python3.11 环境中的 Pydantic2、SQLAlchemy2、FastAPI 和 httpx。浏览器测试需要 Node22、本机 Chrome。额外 MySQL/Redis 集成测试使用自建、自动销毁的独立实例：Maven 添加 `-Danalytics.alert.mysql.integration=true -Danalytics.redis.integration=true`，本机须有 mysqld、redis-server；SQL reader 测试还使用 Python 环境（可通过 `-Danalytics.python=/path/to/python` 指定）。测试不连接项目数据库。三端合成测试不代替实际来源元数据和历史可见性的部署核对。

## 本地验收记录

2026-12-03：Python21项、前端组件28项、Chrome交互流程1项、Java分析服务62项（包含临时MySQL/Redis及Python实际SQL）通过；数据采集服务连同依赖编译通过。合成容量夹具：200标的×30观察日×MA60，每标的89根源日线，SUMMARY，启用 tracemalloc 时计算约7.65秒、跟踪峰值约591KB；该测量不含SQL、网络、完整批次结果驻留及多worker内存，不代表生产容量。真实日历、来源版本、公告历史及生产数据规模仍需部署时核对。

现有全仓TypeScript检查存在既有配置和类型错误：`ignoreDeprecations:"6.0"` 超出当前TypeScript版本支持；临时改用命令参数5.0后，i18n、watchtarget及arrayOperation仍报错。本次Vite生产构建、变更组件脚本测试和Chrome流程通过，未修改这些无关模块。
