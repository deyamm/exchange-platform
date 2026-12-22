# P、S、B、H 业务数据读取指引

更新：2026-12-21（Asia/Shanghai）。依据用户已填写的来源清单、投资需求/概要 V1.0 及当前读取源码整理。BD 编号标识业务数据需求，不是 Dataset 编码。来源覆盖为用户声明，本文未运行真实数据验收。

<a id="navigation"></a>
## 1. 按任务加载

先读本节与[统一读取规则](#read-rules)，再按下表打开相关条目；无需通读全文。

| 开发内容 | 按需读取 |
| --- | --- |
| 股票组合、账户成交、权益与估值 | [日历 BD-01](#bd-01)、[股票 BD-02](#bd-02)、[股票日线 BD-08](#bd-08)、[参考价 BD-10](#bd-10)、[分红 BD-11](#bd-11)、[停复牌 BD-12](#bd-12) |
| 指数组合、指数择时、可选业绩基准 | [指数 BD-03](#bd-03)、[指数日线 BD-09](#bd-09) |
| 行业结构、行业限制、指数选股范围 | [申万字典 BD-04](#bd-04)、[申万归属 BD-05](#bd-05)、[市场指数成分 BD-06](#bd-06) |
| 估值、市值、财务或资金流条件 | [日指标 BD-13](#bd-13)、[财务共用规则](#financial)、[BD-14～17](#bd-14)、[资金流 BD-19](#bd-19) |
| 复权技术信号 | [复权因子 BD-18](#bd-18)；正式估值仍使用未复权价 |
| 从模块反查依赖 | [业务域、子系统与模块映射](#modules) |
| 历史运行、数据缺失或来源冲突 | [历史与失败规则](#limits)；同时读实际依赖的数据项 |
| 当前未提供的能力 | [历史风险状态 BD-07](#bd-07)、[无风险利率 BD-20](#bd-20) |

本文还固化[策略数据执行边界](#strategy-boundary)，用于后续 S/B 开发；不把策略算法或账户账本归入数据来源。

<a id="read-rules"></a>
## 2. 统一读取规则

### 2.1 来源固定，复用已有能力

每项业务数据使用下文指定的唯一来源，不自动回退到其他供应方，不因字段缺失直接改查物理表或直调 Tushare。测试通过同一读取链验证业务行为；必要时可用本地 MySQL 只读查询或供应商对照样本定位差异，核验结果须注明实际路径，不能据此改变业务来源。

| 来源 | 现有入口 | 开发约束 |
| --- | --- | --- |
| MASTERDATA | [MasterDataClient.publishedRows](../../../backend/data-analytics/data-analytics-client/src/main/java/com/exchange/platform/analytics/client/MasterDataClient.java)；同域服务为 MasterDataService.queryPublished；HTTP 为 POST /api/v1/analytics/master-data/search | 使用已发布查询，保留标准字段。支持 equalsFilters、inFilters、关键字、排序和分页，单页最多 200；当前无通用 asOf 或日期范围操作符，长日历可分批日期 IN 或完整分页筛选 |
| DATASET | [DataCollectionClient.queryMetricDatasetExecutions](../../../backend/data-collection/data-collection-client/src/main/java/com/exchange/platform/collection/client/feign/DataCollectionClient.java) 取得 M 执行绑定 → [DataServiceClient.queryDatasetRows](../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java) → [DatasetReadService.query_rows](../../../data-server/app/service/analytics/dataset_read_service.py)；A 域内已有 [DatasetRowReader.read/readAll](../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/masterdata/DatasetRowReader.java) → UnifiedDatasetRowReader 封装 | 由元数据解析 datasetCode、逻辑 fieldCodes 及物理绑定后受控读取；不复制行情/财务 Repository 或硬编码物理库表。跨域复用 client 或所属域已有封装，不直接依赖 A-server 类 |
| TUSHARE | Python [providers.py](../../../data-server/app/core/providers.py) 中的 ts_provider，即 TuShareProviderAsync；调用 await ts_provider.方法(...)，返回 pandas.DataFrame | 复用已有配置和 provider；所需方法缺失时在 TuShareProviderAsync 兼容补充。业务代码不自行创建 pro_api、不直接使用 settings.TU_PRO、不复制 Token；下述四个业务接口及测试对照所用 stock_daily 均已存在 |

Dataset 逻辑查询条件包含 datasetCode、fieldCodes、filters、assetCodes、from、to、orderBy、pageNo、pageSize；发给 Python 的内部请求还须带上从 M 解析出的存储类型、来源编码、库表、标的列、时间列和 physicalColumns，不能只填逻辑条件。filters 当前仅为等值，过滤字段也要进入 fieldCodes 才能生成映射；from/to 对绑定时间列按含边界比较，不能凭字段名假定它就是 trade_date 或 end_date。单页最多 2000，readAll 自动翻页但全量入内存，且不提供内容快照。当前 Python 倒序，orderBy 存在物理字段假设；跨页同日期多行的完整性必须核验，不能将当前分页视为稳定快照。

现有统一指标分析有自己的受控历史读取路径，和标准行 reader 不同；两者的可见性及字段能力不能相互推定。具体入口及限制见 [CAP-04/05](identity-and-dataset.md) 和 [CAP-06～08](metrics-and-temporal.md)，不在本文件重复实现。

### 2.2 Java/Python 字段一致

- 主数据记录原样使用注册字段，如 assetCode、assetName、cal_date；Dataset 记录使用实际逻辑字段，如 full_symbol、trade_date；Tushare 记录保留原始字段，如 ts_code、con_code。删除原清单中仅用于描述需求的另一套业务别名。
- 记录跨 Java/Python 传递时保持键名相同，禁止全局 snake_case/camelCase 转换；Java DTO 用明确的 Jackson 字段映射，Python 模型用明确 alias 或保留原名的 Map。计划/控制协议继续遵循已有契约，不借本次文档改名。
- 连接时显式比较相应字段值：assetCode ↔ full_symbol ↔ ts_code；指数成分股票为 con_code，申万行业指数为 l1_code/l2_code/l3_code ↔ index_code。这些是连接关系，不是要求将原始返回列统一重命名。
- Tushare 请求日期为 YYYYMMDD，例如 20260101；不能照原文示例传入 2026-01-01。现有平台日期请求沿用 DTO 格式；跨语言新增记录契约须固定日期编码，保留字段名。数值使用十进制语义，百分数转换仅发生一次；DataFrame 的 NaN/NaT 转成空值，不能把缺失转为 0。
- 下文 Dataset 字段以用户填写为基准、执行元数据为最终校验依据；采集模板的输出名、物理表列名和 Dataset 逻辑字段不是同一层。发现不一致须定位，不可任意改用某个近似字段。

### 2.3 调用方法与测试核验

#### 2.3.1 已发布主数据

Java 注入 `MasterDataClient`，调用 `publishedRows(PublishedMasterDataQueryRequest)`；同域复用 `MasterDataService.queryPublished`。HTTP 测试使用 A 服务的 `POST /api/v1/analytics/master-data/search`，例如读取指定日期的已发布交易日历：

```json
{
  "typeCode": "MARKET_TRADE_CAL",
  "equalsFilters": {},
  "inFilters": {"cal_date": ["2026-07-15", "2026-07-16"]},
  "orderBy": "cal_date",
  "ascending": true,
  "pageNo": 1,
  "pageSize": 200
}
```

读取响应的 `ApiResponse.data` 中 `PageResult.records/total`，先检查响应成功，再核对分页、日期及记录唯一性。股票、指数主数据分别使用 `MARKET_ASSET_STOCK`、`MARKET_ASSET_INDEX`，可用 `equalsFilters.assetCode` 精确查询。日历完整分页与缺日检查可复用 [PublishedTradingCalendar](../../../backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/support/PublishedTradingCalendar.java)，不以直查 A 的物理表替代已发布结果。

#### 2.3.2 Dataset 元数据与标准行

跨域先调用 `DataCollectionClient.queryMetricDatasetExecutions(new MetricDatasetQueryRequest(List.of(datasetCode)))`，对应 M 服务 `POST /api/v1/collection/monitor/datasets/metric-execution/query`，请求体为 `{"datasetCodes":["DS_STOCK_DAILY_PRICE"]}`。校验响应成功、Dataset 唯一且启用、资产类别一致、所需逻辑字段映射及时间粒度完整后，再构造内部 `DatasetRowsQuery`。

P/H 股票日线已有 [DailyPriceData.stockReads](../../../backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/support/DailyPriceData.java) 完成上述绑定与请求编译，可在注入已有组件的 Java 测试或服务中直接复用：

```java
var reads = dailyPriceData.stockReads(
    "600000.SH", List.of(LocalDate.parse("2026-07-16")));
var rows = dataServiceClient.queryDatasetRows(reads.get(0));
```

该封装固定读取 `DS_STOCK_DAILY_PRICE` 的 `full_symbol/trade_date/close/pre_close`，要求 `trade_date` 为 `DAY/1`；按单标的、单日期等值过滤，`pageNo=1/pageSize=2` 用于发现重复，消费方仍须拒绝多行，缺行按业务规则处理。通用标准行 HTTP 入口为 Python 服务的 `POST /api/v1/data-analytics/dataset-rows/query`，返回 `DatasetRow.fields`；Python 测试也可用 `await DatasetReadService().query_rows(DatasetRowsQuery.model_validate(plan))`，其中 `plan` 必须来自已校验的 M 绑定。真实绑定构造与 reader 调用见下述核验脚本，不能用测试 fixture 的表名代替。

#### 2.3.3 Tushare 接口

`data-server/app/core/config.py` 已有 `TUSHARE_TOKEN` 配置，`ts_provider` 通过既有 `settings.TU_PRO` 使用它；测试直接导入 provider，无需再次提供 Token 或新建连接。Python 示例从 `data-server` 目录运行，使用项目 Python 3.11 环境，并置于 `async` 函数中；独立脚本用 `asyncio.run(main())` 启动，避免误用系统默认解释器。

当前直接业务来源仍仅 BD-05、BD-06、BD-11、BD-12。公开页面字段已沉淀于第 4 节，开发不需要重新访问页面；四接口页面均声明至少 2000 积分，实际积分或接口权限不足时如实报告调用失败。请求达到单次行数上限时须拆分并核验完整性，不能把截断当完整结果；未确认可用的 offset/limit 参数不能擅自传入 provider。

```python
from app.core.providers import ts_provider

# 以下位于 async 函数中，日期使用 YYYYMMDD。
industry = await ts_provider.index_member_all(ts_code="000001.SZ", is_new="Y")
weights = await ts_provider.index_weight(
    index_code="000001.SH", start_date="20260101", end_date="20260331"
)
dividends = await ts_provider.dividend(ts_code="600000.SH", div_proc="实施")
suspensions = await ts_provider.suspend_d(
    ts_code="600000.SH", trade_date="20261222"
)
# 测试供应商对照；BD-08 的业务读取仍走 Dataset。
daily_check = await ts_provider.stock_daily(
    ts_code="600000.SH", start_date="20261215", end_date="20261222"
)
```

`dividend(ts_code=...)` 可读取该股票的历史响应，包含不同实施进度；需要实施事件时显式指定 `div_proc="实施"` 或按业务规则筛选，不能将预案全部作为已实施事件。历史查询不能依赖今日默认值，须按计算时点核对公告与事件日期；`is_new="Y"` 只是当前行业成员示例，不代表历史成员快照。参数、区间和实际来源随运行留存，重复事件须防重。积分/接口权限不足、网络故障、执行环境限制与合法空结果应分别记录，不能把调用失败解释为无成员、无分红或无停牌。

#### 2.3.4 本地 MySQL 只读对账与复现

测试需要定位采集表或核对数据时，复用 [app/core/db.py](../../../data-server/app/core/db.py) 的 `exchange_data_engine`，或按已解析的 schema 调用 `get_engine_by_schema(schema_name)`；行情连接来自既有 `settings.EXCHANGE_DATA_URI`，不另写连接串。M 元数据连接复用 [M 服务配置](../../../backend/data-collection/data-collection-server/src/main/resources/application.yml) 的 `spring.datasource`；不打印配置内容、连接口令或 Token。

先从 M 执行接口确认绑定；服务未启动而需要只读核验时，可参考 [verify_h_sources.py 的 load_binding](../../../data-server/tests/verify_h_sources.py)，从本地 `basic_info` 库的 `dataset`、`dataset_metadata`、`storage_mapping`、`storage_column_mapping`、`data_source_config`、`data_type_version` 读取并校验绑定。该脚本使用只读事务、参数化查询，结束时回滚并关闭连接。

真实核验中，`DS_STOCK_DAILY_PRICE` 绑定为 `type_exchange_data.stock_k_daily`，四个日线逻辑字段与物理列同名；这是已核验样本的定位信息，后续仍以当前元数据为准，不能据此在业务代码硬编码。确认绑定后，可在同一 Python 3.11 环境运行以下单日只读对账示例：

```python
import asyncio
from sqlalchemy import text
from app.core.db import exchange_data_engine

async def read_sample():
    try:
        async with exchange_data_engine.connect() as connection:
            await connection.execute(text("START TRANSACTION READ ONLY"))
            result = await connection.execute(text(
                "SELECT full_symbol, trade_date, close, pre_close "
                "FROM type_exchange_data.stock_k_daily "
                "WHERE full_symbol=:code AND trade_date=:day LIMIT 2"
            ), {"code": "600000.SH", "day": "2026-07-16"})
            return [dict(row) for row in result.mappings()]
    finally:
        await exchange_data_engine.dispose()

rows = asyncio.run(read_sample())
```

连接上下文退出时回滚；不再嵌套 `connection.begin()`。SQL 值使用绑定参数，库表与列标识符须由已校验元数据确定；这里的直接 SQL 只用于测试对账，业务读取仍使用 Dataset。独立异步脚本退出前释放所用引擎，避免连接跨事件循环残留。

已有 [H 来源核验脚本](../../../data-server/tests/verify_h_sources.py) 串联 M 元数据、本地真实 Dataset reader、Tushare 对照及 H 生产计算路径，只读且不触发采集。当前环境可从仓库根目录执行：

```bash
cd data-server
/home/deyam/anaconda3/envs/py311/bin/python tests/verify_h_sources.py \
  --live --output /tmp/h-source-check.json
```

`--live` 会访问实际 MySQL 与 Tushare，不属于离线单元测试；既有脱敏结果见 [H/G2 来源样本](../../acceptance/h-g2-source-sample.json)。核验结论只覆盖所选标的、日期及接口；须分别记录本地缺行、供应商有数与业务拒绝原因，不自动从 Tushare 补价或补库，也不由少量样本推定全市场、全历史完整。

<a id="strategy-boundary"></a>
### 2.4 策略数据执行边界

- Java 解析并冻结来源、Dataset 字段、单位、时间范围和可见性规则，生成可信执行计划；Python 按计划批量读取 Dataset，并在 Python 数据服务中通过 `ts_provider` 读取 Tushare 后完成计算。策略代码不能直连数据库、Tushare 或自行选择物理列。
- S-02/S-03/S-05、B-02 对可复用的价格、估值和财务标量指标优先引用 A-03 `AppMetric` 及统一表达式求值；行业成员、指数权重、分红、停复牌等关系/事件数据走本指引的类型化来源；持仓、现金、成本和持有时间来自 P/H 业务状态，策略特有评分、仓位和事件编排归 S。
- `AppMetric` 当前只能绑定 `datasetCode + fieldCode`，不能直接绑定 Tushare 接口，也不替代策略算法登记。发布策略版本时须冻结指标定义、字段、单位、时间规则、表达式及算法版本，不能只保存可变的 `metricCode`。

<a id="catalog"></a>
## 3. 来源速查

| 编号 | 数据 | 唯一来源/处理 | 主要业务域 |
| --- | --- | --- | --- |
| [BD-01](#bd-01) | 公共交易日历 | MASTERDATA：MARKET_TRADE_CAL | P/S/B/H |
| [BD-02](#bd-02) | 股票身份、存续、市场 | MASTERDATA：MARKET_ASSET_STOCK | P/S/B/H |
| [BD-03](#bd-03) | 指数身份、分类、发布方 | MASTERDATA：MARKET_ASSET_INDEX | P/S/B/H |
| [BD-04](#bd-04) | 申万行业字典 | DATASET：DS_INDUSTRY_LEVEL | P/S/B，H 按需 |
| [BD-05](#bd-05) | 申万行业归属及成员 | TUSHARE：ts_provider.index_member_all | P/S/B，H 按需 |
| [BD-06](#bd-06) | 市场指数成分及权重 | TUSHARE：ts_provider.index_weight；申万成员使用 BD-05 | S/B，P/H 间接 |
| [BD-07](#bd-07) | 历史名称/风险状态 | 暂不提供，不作为统一前置 | S/B 按模板 |
| [BD-08](#bd-08) | 股票未复权日线 | DATASET：DS_STOCK_DAILY_PRICE | P/S/B/H |
| [BD-09](#bd-09) | 指数日线、可选基准 | DATASET：DS_INDEX_DAILY_PRICE | P/S/B/H |
| [BD-10](#bd-10) | 期初参考价 | 根据 BD-08 + BD-11 计算，无独立来源 | P/H/B，S 按需 |
| [BD-11](#bd-11) | 分红送转 | TUSHARE：ts_provider.dividend | P/H/B，S 按需 |
| [BD-12](#bd-12) | 停复牌 | TUSHARE：ts_provider.suspend_d | P/S/B/H |
| [BD-13](#bd-13) | 估值、股本、市值日指标 | DATASET：DS_STOCK_DAILY_INDICATOR | S/B，P/H 间接 |
| [BD-14](#bd-14) | 资产负债表 | DATASET：DS_STOCK_BALANCE_SHEET | S/B |
| [BD-15](#bd-15) | 利润表 | DATASET：DS_STOCK_INCOME | S/B |
| [BD-16](#bd-16) | 现金流量表 | DATASET：DS_STOCK_CASHFLOW | S/B |
| [BD-17](#bd-17) | 财务分析指标 | DATASET：DS_STOCK_FINA_INDICATOR | S/B |
| [BD-18](#bd-18) | 复权因子 | DATASET：DS_STOCK_ADJ_FACTOR | S/B 按模板 |
| [BD-19](#bd-19) | 股票资金流 | DATASET：DS_STOCK_DAILY_MONEYFLOW | S/B 按模板 |
| [BD-20](#bd-20) | 无风险利率 | 当前不使用，不默认 0 | B/P/H 风险调整指标 |

<a id="data"></a>
## 4. 数据条目

<a id="bd-01"></a>
### BD-01 公共交易日历

用于 P-03/04、S-03/05、B-01～04、H-03/04/06/07/09 的生效窗口、历史推进、前序日和日期对齐。

来源 MARKET_TRADE_CAL。字段：cal_date（日历日期，每日一行）、is_open（0 休市、1 开市）、pretrade_date（上一交易日）。用户声明覆盖 1990-12-19～2027-12-31。读取开市或休市可用 is_open 等值筛选；寻找前序/下一交易日需覆盖相应边界，不以自然工作日代替交易日。09:15 是平台业务规则，不是来源字段。

<a id="bd-02"></a>
### BD-02 股票身份、存续及市场归属

用于 P-01/02/03/05、S-03/05/06、B-01/02/03、H-03/05/09 的查名、身份/存续校验及市场维度。

来源 MARKET_ASSET_STOCK，以 assetCode 查询；字段为 assetCode（完整含后缀代码）、assetName、marketType、exchangeCode、currencyCode、listDate、delistDate。delistDate 空值表示尚未退市；本期币种 CNY。覆盖 SSE/SZSE/BSE。

源码注册表中 marketType 对应 **StockMarketType**（MAIN/CYB/KCB/BSE/OTHER），exchangeCode 对应 **ExchangeType**（SSE/SZSE/BSE/OTHER），纠正原填写中的枚举混淆。当前发布表不提供属性版本；是否包含全部历史退市股票仍须按实际区间核验。

<a id="bd-03"></a>
### BD-03 指数身份、分类及发布方

用于 P-01/02/05/06、S-03/05、B-01/02/04、H-01/07 的指数身份、范围、择时参照及可选基准。

来源 MARKET_ASSET_INDEX。字段：assetCode、assetName、publisherCode（PublisherCode）、indexCategory（IndexCategory）、launchDate、endDate。按 assetCode/indexCategory/publisherCode 查询。用户声明覆盖 58 个主要指数及申万一级行业指数；当前不使用其他行业体系或概念分类。指数不进入 H 模拟证券交易。

<a id="bd-04"></a>
### BD-04 申万行业字典

用于 P-05/07、S-03/05、B-02 及选行业维度时的 B-05/H-08。

来源 DS_INDUSTRY_LEVEL，按 index_code 或 industry_code 筛选。字段：index_code（行业指数代码）、industry_name、industry_code（行业分类代码）、level、is_pub（0 未发布指数、1 已发布）、parent_code、src（当前仅 SW）。覆盖申万三个层级，用户声明共 512 条。

行业归属返回的 l1_code/l2_code/l3_code 连接此处 index_code，不能误连 industry_code；父级连接依实际 parent_code 值域核验。is_pub=0 的分类不能假定有日线行情。本项是分类字典，成员及历史归属另读 BD-05；没有分类版本时不得伪称可重建任意历史体系。

<a id="bd-05"></a>
### BD-05 申万行业归属及成员

用于 P-05/07、S-03/05、B-02；B-05/H-08 选行业维度时按需消费。仅提供申万三级归属，不提供其他指数或概念成员。

调用 await ts_provider.index_member_all(...)，至少指定 ts_code 或 l1_code/l2_code/l3_code 之一。返回字段：

| 原始字段 | 含义 |
| --- | --- |
| l1_code、l1_name | 申万一级行业指数代码、名称 |
| l2_code、l2_name | 二级行业指数代码、名称 |
| l3_code、l3_name | 三级行业指数代码、名称 |
| ts_code、name | 成分股票完整代码、名称 |
| in_date、out_date、is_new | 纳入日、剔除日、是否最新（Y/N） |

单次最多 2000 行；查询大分类时可按更细分类/股票拆分并去重。provider 默认 is_new="Y"，历史查询必须明确取得当前及历史记录，例如分别查 Y/N 后合并；不能仅查 Y 或未经验证假定空串返回全部。根据 in_date/out_date 选择当时成员，剔除日端点语义需用样例验证；原始接口无公告/修订可见时间，成员区间不等于完整历史披露证明。返回列保持 ts_code，不再重命名 full_symbol。页面字段与参数说明已核对，doc_id=335。

<a id="bd-06"></a>
### BD-06 市场指数成分及权重

用于 S-03/05、B-01/02 的股票候选范围与按模板使用的指数权重。P/H 消费策略决策；指数组合净值无需展开成分。

调用 await ts_provider.index_weight(index_code=..., start_date=..., end_date=...)。字段为 index_code（指数代码）、con_code（成分股票）、trade_date（月度节点日期）、weight（权重，百分数，进入比例计算时除以 100）。仅用于 publisherCode 为 SSE/SZSE/CSI/CNI/CICC 的市场指数；申万指数成员走 BD-05，后者不提供市场指数权重。

按用户确认的解释：节点 trade_date 收盘后形成，下一交易日开始使用，直到下一节点收盘前；各节点必须形成完整成分集合。查询区间向前、向后各扩一个月并按月拆分；不足以前序节点时继续补前序，不能用第一个未来节点回填。向后读取只用于识别边界，当前事件不得消费未来权重。页面将该接口定义为月度数据，但不提供公告可见时间；不能以月末标签承诺真实公告级历史重放。doc_id=96；原页面无明确单次上限，需验证完整性，不假定无限返回。

<a id="bd-07"></a>
### BD-07 历史名称、板块及风险状态

当前不提供，尽量避免选用依赖此数据的模板，不设为所有策略的固定要求。当前名称不能用于判断历史 ST/风险警示。模板明确依赖而数据不可得时应拒绝该能力，不能放宽条件或换源。

<a id="bd-08"></a>
### BD-08 股票未复权日线

用于 P-04～07、S-03/05、B-01～03、H-03/05/06/07/09；H-02 外部现金流估值按需间接消费。

来源 DS_STOCK_DAILY_PRICE，连接键 full_symbol + trade_date。标准字段：

| 字段 | 含义及单位 |
| --- | --- |
| full_symbol、trade_date | 股票完整代码、交易日 |
| open、high、low、close | 未复权开高低收，元/股 |
| pre_close | 来源昨收字段；是否为除权参考口径必须核验 |
| volume、turnover | 成交量（股）、成交额（元），不得再次按 Tushare 原始单位放大 |
| chg_pct、chg_amt | 涨跌幅（百分数）、涨跌额（元） |

普通日前收盘优先读取上一交易日记录的 close；不能将除权日的 pre_close 不加核验地视为真实前收盘。正式估值不用复权价；完整日收益使用 BD-10 期初参考价到当日 close，分红不重复计收益。

用户声明目前仅含当前上市股票的日线；历史退市股票/区间缺失按设计报错定位，不暗中补源、不缩小候选集合。至少取得正式区间前序收盘及模板预热。日指标从 BD-13 获取，不与本项混成一套字段。

<a id="bd-09"></a>
### BD-09 指数日线及可选基准

用于 P-04～07、S-03/05、B-01/02/04、H-01/07。来源 DS_INDEX_DAILY_PRICE，键 full_symbol + trade_date。

字段：full_symbol、trade_date、close、previousClose、open、high、low、volume、amount、change、pct_chg。previousClose 保留用户填写的 Dataset 逻辑名，执行前核对元数据，不擅自改成采集原始 pre_close。指数 OHLC/previousClose/change 是**点位/点数**，不是人民币价格；volume/amount 的具体口径沿 Dataset 元数据，pct_chg 为百分数。

覆盖指数主数据中的非 INDUSTRY 指数日线及全部申万三级行业指数日线。指数使用自身序列，不再处理成分股公司行为；作为基准时按共同有效日期和相同起点归一化，不设页面默认基准。seriesType/returnBasis 当前未提供，须保留口径未确认状态，不能把价格指数默认为全收益指数；需要已确认基准口径的正式比较不得伪报完成。

<a id="bd-10"></a>
### BD-10 日级期初参考价

用于 P-04、H-03/04/05/09、B-03；无独立 Dataset 或 Tushare 来源，按 BD-08 + BD-11 计算。

普通日取上一交易日未复权 close。除权除息日先处理已有资产权益，再按概要设计使用 (P-d)/(1+b)：P 为真实前收盘、d 为每原股现金分红（本清单用 cash_div_tax）、b 为每原股送转比例（stk_div）。stk_div 已包含 stk_bo_rate + stk_co_rate，不重复相加。

计算结果须关联标的、生效日、前收盘日期、公司行为及原输入；它是派生价格，不伪装为来源列。独立拆股倍数及其他未覆盖事件不能硬套送转公式，具体限制见 BD-11。不使用 T 日 open 或未来 close 模拟期初成交。

<a id="bd-11"></a>
### BD-11 分红送转

用于 P-04、H-04/05/06、B-02/03；S 模板显式需要时消费。来源为 await ts_provider.dividend(...)。按股票查 ts_code，按权益日查 ex_date；ann_date、record_date、imp_ann_date、div_proc 也可用，参数至少一个非空。该方法没有 start_date/end_date，不能传不存在的范围参数；分日或分股票取数后筛选区间。

| 原始字段 | 含义/采用方式 |
| --- | --- |
| ts_code、end_date | 股票完整代码、分红所属年度/报告期；end_date 不是除权日 |
| ann_date、imp_ann_date、div_proc | 公告日、实施公告日、进度；仅 div_proc="实施" 且有有效 ex_date 的记录入权益处理 |
| stk_div | 每股总送转数量，b 使用此值 |
| stk_bo_rate、stk_co_rate | 每股送股、每股转增数量，用于拆分说明和校核 |
| cash_div_tax、cash_div | 每股税前/税后现金，元；按用户指定使用 cash_div_tax，不假定两者必然相等 |
| record_date、ex_date | 股权登记日、除权除息日 |
| pay_date、div_listdate | 派息日、红股上市日；本期统一在 ex_date 09:15 逻辑处理 |

页面说明起始 2000-01-01、单次最多 2000 行、每日 20～21 点更新；此就绪信息不等于历史公告时间。接口无稳定事件 ID，入账需按股票、所属期、权益日及实施记录识别同一事件、保留原记录并处理更正，不能把各公告阶段重复入账。空结果须核验覆盖，不自动视为无权益。

分红转现金、送转调整数量和成本，先于当日配置/交易，净值不因权益转移产生独立收益。dividend 未明确提供独立拆股倍数字段；当前唯一来源不能据此宣称覆盖全部拆股，出现未覆盖事件时报告缺口，不能当无事件。doc_id=103。

**P-04实际消费与范围**（2026-12-22）：用户[授权D1仅分红、送股、转增](../../decisions/2026-12-22-d1-corporate-actions.md)，取消独立拆股要求，ISSUE-019据此关闭。P-04复用BD-08/09受控唯一键读取，按BD-10派生参考价并与来源昨收核对；dividend按股票取完整有界响应，校验schema、实施可见日、重复/冲突，保留消费原行及来源元信息。缺价仅用BD-12解释，不填0/沿用旧价。实现/容差/拒绝条件见[估值契约](../../contracts/portfolio-valuation.md)。任务内外部源为fixture，真实供应商覆盖未验；本条不提升H/B验收状态。

<a id="bd-12"></a>
### BD-12 停复牌事实及缺行情解释

用于 P-04/05/06、S-05、B-02/03、H-05/06/07；不新增停牌模拟交易限制。

调用 await ts_provider.suspend_d(ts_code=..., trade_date=..., start_date=..., end_date=..., suspend_type=...)；ts_code 支持逗号分隔多值，按单日或区间查询，suspend_type 可为 S/R 或留空获取两类。原始字段：ts_code、trade_date、suspend_type（S 停牌、R 复牌）、suspend_timing（日内停牌时段，全天停牌通常为空），纠正原清单将两个字段都写为 suspend_type 的笔误。

页面说明起始 2000-01-03、单次最多 5000 行、每日多次更新且真实入库可能稍晚。R 或日内停牌不自动表示没有当日行情；该接口也不直接提供有效估值价。不得仅凭 S 将缺价强行填为前收盘；按已确认估值规则处理，缺可信估值则日常异常/待计算、回测必要数据缺失即失败。doc_id=214。

<a id="bd-13"></a>
### BD-13 日级估值、股本与市值

用于 S-03/05、B-02 的估值筛选、市值分配和相应排行；等权/固定权重模板不强制依赖。

来源 DS_STOCK_DAILY_INDICATOR，键 full_symbol + trade_date。字段：
- close；turnover_rate、turnover_rate_free、volume_ratio。
- pe、pe_ttm、pb、ps、ps_ttm、pcf（仅在实际元数据存在时使用）。
- dv_ratio、dv_ttm（股息率）；total_share、float_share、free_share（股）。
- total_market_value、float_market_value（元）。

当前采集已将股本“万股”及市值“万元”转为股/元，不再次放大。换手率/股息率为百分数，量比与估值倍数保持原义。采集原始 total_mv/circ_mv 不替代此处 Dataset 标准字段。来源日期、财务分母和可用时点需一致，市值缺失不默认改等权。覆盖限制沿 BD-08 的实际日指标覆盖核验。

<a id="financial"></a>
### BD-14～17 财务共用规则

四项均从指定 Dataset 读取，不因字段说明取自 Tushare 页面就改用在线财务接口。以下只保留首批开发常用字段；字段未被实际模板引用时不读取。

BD-14～16 的共同字段为 full_symbol、ann_date、f_ann_date、end_date、report_type、comp_type、update_flag；按用户指定只取 report_type="1"。页面定义 1 为合并报表（默认最新报表），不是“排除合并报表”；2/6 等其他类型不混用。end_date 为报告期末；`ann_date` 是官方财报发布日期，财报通常在前一晚发布，因此统一以 `ann_date 00:00:00` 作为可见时间；`f_ann_date` 保留作原始/修订字段，不把可见时间推迟到次日。update_flag 是更新标识，不是不可变历史版本号。利润/现金流须区分年初累计与单季，不能把累计值直接当单季。

**财务可见时间统一规则**：Dataset 执行元数据的 `availableTimeColumn` 统一绑定 `ann_date`，以该日期零点作为可见边界。例如 `ann_date=2026-10-24` 的财报从 `2026-10-24 00:00:00` 起可用于策略和回测；不得使用次日零点、`end_date` 或自然日工作日推迟可见时间。`f_ann_date` 仅保留为原始/修订字段；缺 `ann_date` 时不能静默用 `end_date` 回填，实现中的 date-only 通用默认值须遵守本规则。

用户声明覆盖所有历史财报，但这不是所有修订已保留的证明。资产负债表增量采集还存在 update_flag="0" 过滤，原始版本保留需按样例核验；不能自动改为只取最新标识。日期范围读取取决于 Dataset 的绑定时间列，报告区间及披露可见性不能混为一个 from/to 条件。来源页面未明确逐项单位的部分以 Dataset 标准单位校验，不能套用日指标的“万元”。

<a id="bd-14"></a>
### BD-14 资产负债表

用途：S-03/05/06、B-01/02 的资产、杠杆、流动性条件。来源 DS_STOCK_BALANCE_SHEET，按 full_symbol、报告期及可见公告记录筛选。

除共用字段，首批字段：total_assets（总资产）、total_liab（负债合计）、total_hldr_eqy_exc_min_int（归母权益）、total_cur_assets（流动资产）、total_cur_liab（流动负债）、money_cap（货币资金）、inventories（存货）。金额按 Dataset 标准单位处理；total_share 若实际使用，页面定义为股，不能按“万股”转换。字段摘自 balancesheet 输出，doc_id=36。

<a id="bd-15"></a>
### BD-15 利润表

用途：S-03/05/06、B-01/02 的盈利、增长、利润率与 TTM 输入。来源 DS_STOCK_INCOME。

首批字段：revenue（营业收入）、operate_profit（营业利润）、total_profit（利润总额）、n_income（含少数股东损益的净利润）、n_income_attr_p（归母净利润）、basic_eps（基本每股收益，元/股）。收入如需 total_revenue，须明确它是营业总收入，不能与 revenue 同名替换。TTM/同比/单季拆分需足够前序可见报告。字段摘自 income 输出，doc_id=33。

<a id="bd-16"></a>
### BD-16 现金流量表

用途：S-03/05/06、B-01/02 的现金流/盈利质量条件。来源 DS_STOCK_CASHFLOW。

首批字段：n_cashflow_act（经营现金流净额）、n_cashflow_inv_act（投资现金流净额）、n_cash_flows_fnc_act（筹资现金流净额）、c_pay_acq_const_fiolta（购建固定/无形等长期资产支付的现金）、n_incr_cash_cash_equ（现金及等价物净增加额）、c_fr_sale_sg（销售商品/劳务收到现金）。资本支出及自由现金流公式按模板确认，不把投资现金流净额直接当资本开支。字段摘自 cashflow 输出，doc_id=44。

<a id="bd-17"></a>
### BD-17 财务分析指标

用途：S-03/05/06、B-02 的收益率、负债率和增长条件。来源 DS_STOCK_FINA_INDICATOR。

原始 fina_indicator 只通用提供 ts_code、ann_date、end_date，**不通用提供 f_ann_date、report_type**；Dataset 使用 full_symbol，因此不能机械照搬 BD-14 的过滤。首批字段：eps（基本每股收益）、bps（每股净资产）、roe、roe_waa（加权 ROE）、grossprofit_margin（销售毛利率）、debt_to_assets（资产负债率）、netprofit_yoy（归母净利润同比）；增长/比率的百分数倍率从标准单位校验。

营业收入同比需用当前采集标准 revenue_yoy：源码已将原始 or_yoy 重命名为 revenue_yoy，不能向 Dataset 发送 or_yoy 并假定字段存在。gross_margin 是毛利金额，不能当作 grossprofit_margin。f_ann_date/更新可见性若需补充，必须基于真实映射或修订记录，不能虚构同名列；本项保留按 ann_date 判可见的实际能力及其限制。字段摘自 fina_indicator 输出，doc_id=79。

<a id="bd-18"></a>
### BD-18 复权因子

用途：S-03/05、B-02 中模板明确声明的复权行情信号。来源 DS_STOCK_ADJ_FACTOR；字段 full_symbol、trade_date、adjust_factor。

该 Dataset 按 full_symbol + adjust_factor 合并相同因子并更新 trade_date，所以 trade_date 是该因子的**最后有效日**，不是变更开始日。给定 d，选择 trade_date **大于等于 d** 的最早一行；相邻端点 E1/E2 表示第二个因子适用 (E1,E2]，不能使用普通日线“最后一条不晚于 d”逻辑。需读取查询区间结束后的首个覆盖端点；没有端点/覆盖证据时不得外推。

示例：端点 20260612 对应 139.008000，20261221 对应 142.069900，则 20261215 使用 142.069900，20260612 仍用 139.008000。用户声明覆盖全 A 股。

保留用户提供且现有 StockService 使用的口径：前复权 = 原价 × 当日因子 / 锚点因子；后复权 = 原价 × 锚点因子 / 当日因子。历史信号的锚点只能取该逻辑时点允许的因子，不能用今天最新值。端点日期晚于决策日可只是压缩区间定位，不等于允许消费未来因子；需区分内容可见性与压缩端点。该口径及跨界样例需验证后用于策略，不当作通用行业定义；正式估值仍走 BD-08/10/11。

<a id="bd-19"></a>
### BD-19 股票资金流

用途：S-02/03/05、B-02 中明确声明资金流条件的模板。唯一来源 DS_STOCK_DAILY_MONEYFLOW，键 full_symbol + trade_date；不改用在线 moneyflow 接口。原页面字段已摘录：

| Dataset 标准字段 | 含义 |
| --- | --- |
| buy_sm_vol、sell_sm_vol、buy_sm_amount、sell_sm_amount | 小单买/卖量及金额 |
| buy_md_vol、sell_md_vol、buy_md_amount、sell_md_amount | 中单买/卖量及金额 |
| buy_lg_vol、sell_lg_vol、buy_lg_amount、sell_lg_amount | 大单买/卖量及金额 |
| buy_elg_vol、sell_elg_vol、buy_elg_amount、sell_elg_amount | 特大单买/卖量及金额 |
| net_mf_vol、net_mf_amount | 净流入量及净流入额；页面注明北交所不提供这两个字段 |

原始 moneyflow 的量单位为手、金额为万元；**现有采集已分别乘 100、10000，Dataset 按股、元消费**，标准单位还需与执行元数据核对。统计按主动买卖单：小单低于 5 万、中单 5～20 万、大单 20～100 万、特大单不低于 100 万；net_mf_* 不可简单由大小单合计相减替代。

用户声明 Dataset 从 2007 年起；页面对原始接口说明从 2010 年起、单次最多 6000 行。保留 Dataset 已声明区间，2007～2009 年覆盖需真实数据验证，不能以页面说明直接删减平台数据或宣称已通过。doc_id=170。

<a id="bd-20"></a>
### BD-20 无风险利率

当前不使用该输入。夏普等依赖无风险收益的指标标记不可用，不默认利率为 0；累计/年化收益、回撤及满足条件的波动率仍按各自规则计算。后续启用时按正式统一绩效配置确认，本文件不新增外部来源。

<a id="modules"></a>
## 5. 业务域、子系统与模块映射

“间接”表示使用原结果、快照或所属服务提供的事实，不要求各模块重复读取来源。财务/复权/资金流仅按实际模板依赖。

| 业务域 / 子系统 | 模块 | 数据与使用方向 |
| --- | --- | --- |
| P 资产组合 / 组合配置管理 | P-01 组合基础管理 | BD-02/03 身份及可选基准能力；主档属于 P |
| P / 组合配置管理 | P-02 组合配置管理 | BD-02/03 校验成员；配置权重、现金比例属于 P |
| P / 组合运行管理 | P-03 组合发布与调仓 | BD-01 生效窗口，身份按需复核；读取 P 草稿/S 原决策 |
| P / 组合运行管理 | P-04 组合净值与快照 | BD-01/08/10/11/12；指数组合用 BD-09；保存 P 理论快照 |
| P / 组合分析管理 | P-05 组合结构分析 | BD-02～05 分类；BD-08/09 或原收益序列计算相关性，权重来自 P/H |
| P / 组合分析管理 | P-06 组合表现分析 | 原 P/H 净值；选基准时 BD-03/09；账户成分行情表现另读 BD-08/09 |
| P / 组合分析管理 | P-07 组合贡献分析 | 原 P/H 成分、账务及权益依据；BD-04/05 当时分类 |
| S 投资策略 / 策略配置管理 | S-01 投资策略管理 | 无固定行情行读取；策略主档/状态属于 S |
| S / 策略配置管理 | S-02 策略模板管理 | 声明实际所需数据及能力，不在登记时全量取数 |
| S / 策略配置管理 | S-03 策略配置与版本管理 | 身份/范围及所引用字段、单位、时间能力检查；固定依赖属于 S |
| S / 策略配置管理 | S-04 策略实现与接入管理 | 按声明检查数据能力，有界检查仅使用受控样例 |
| S / 策略运行管理 | S-05 策略运行管理 | BD-01/02 及模板声明的范围、行情、财务等；投资状态来自 P/H |
| S / 策略运行管理 | S-06 投资决策管理 | BD-02 身份复核、原输入证据；决策由 S 产生 |
| S / 策略运行管理 | S-07 策略运行分析 | 原运行、决策、环境反馈/绩效引用，不按最新数据重算历史 |
| B 回测 / 回测执行管理 | B-01 回测任务管理 | 检查区间/预热与历史来源覆盖；基准按需用 BD-03/09 |
| B / 回测执行管理 | B-02 历史策略执行 | BD-01 历史时钟及模板声明的全部可见输入；调用统一 S 能力 |
| B / 回测执行管理 | B-03 历史账户运行管理 | 经统一 H 消费 BD-01/08/10/11/12，按尝试隔离账户 |
| B / 回测结果分析管理 | B-04 回测绩效分析 | 原 H 净值、BD-09 可选基准；BD-20 暂缺不伪造夏普 |
| B / 回测结果分析管理 | B-05 回测交易与持仓分析 | H 原成交/持仓/盈亏，分类维度按需 BD-04/05 |
| B / 回测结果分析管理 | B-06 回测结果管理 | 原任务/尝试/结果/标签及来源证据，无新固定外部读取 |
| H 账户与持仓 / 账户管理 | H-01 账户管理 | 可选 BD-03/09 基准；账户及策略关系属于 H/S |
| H / 账户管理 | H-02 资金管理 | 资金流发生前有效估值间接用 BD-08/10/12，资金/份额由 H 核算 |
| H / 模拟交易管理 | H-03 模拟交易管理 | BD-01/02/08/10；资金、合法数量和可卖量取 H/平台规则 |
| H / 模拟交易管理 | H-04 公司行为管理 | BD-11 事件及 BD-08/10 参考价；已有权益数量来自 H |
| H / 模拟交易管理 | H-09 账户投资执行管理 | BD-01/02/08/10，H-04 先处理权益；采用 S 决策后执行 |
| H / 持仓管理 | H-05 持仓核算 | BD-02/08/10/12 及原权益；数量/成本来自 H 账务 |
| H / 持仓管理 | H-06 资产与持仓快照管理 | 原 H 核算结果及价格日期/权益依据，保留历史修订 |
| H / 账户资产分析 | H-07 账户收益分析 | 原 H 资金流调整净值；可选 BD-09，BD-20 暂不使用 |
| H / 账户资产分析 | H-08 多账户资产汇总 | 原日常账户快照，身份/行业按需 BD-02/04/05；排除历史账户及重复组合 |

<a id="limits"></a>
## 6. 历史与失败规则

- 日常未就绪/缺估值标记等待或异常；历史回测必要数据缺失立即失败，记录 BD 编号、历史日期、标的、来源、缺失字段及执行环节。未知、空值、0、无事件分开处理。
- 历史成员区间、公告日期、数据修订及内容水位分别校验；当前发布表、接口默认最新成员、最新更正值均不自动代表过去。预热不生成正式成交/收益。
- 公司行为按除权日 09:15 先作用于已有资产，再生效配置/交易；T 日期初不能用 T 日未来收盘。停牌事实不能代替有效估值依据。
- 基准是 P/H/B 对象的可选评价配置，不属于策略版本。缺失基准口径/价格时相关指标不可用；不因 BD-20 暂缺将风险调整收益补为零。
- 当前只用申万分类，不伪造概念成员；未提供的 BD-07、拆股事件或财务历史修订只限制依赖它们的场景，不扩大所有模块前置。
- P 配置/理论快照、S 版本/决策、H 资金/委托/成交/持仓/净值及 B 任务/结果是各域业务事实，不向主数据、Dataset 或 Tushare 索取或另存成重复账本。
- 历史查询读取原结果；更正采用显式修订并保留原依据，不因本次来源数据更新覆盖原结果。

## 7. 依据与验证边界

需求与规则依据：[Development ROADMAP](../../development/ROADMAP.md)、[ISSUES](../../development/ISSUES.md)、[投资需求 V1.0](../../baseline/planned/投资研究与管理需求规格说明书_V1.0.md)、[投资概要 V1.0](../../baseline/planned/投资研究与管理概要设计说明_V1.0.md)。业务能力入口见 [能力目录](INDEX.md)、[身份/Dataset/主数据](identity-and-dataset.md)、[指标与时间](metrics-and-temporal.md)。

Tushare 页面于 2026-12-21 读取，沉淀 doc_id=36/33/44/79 的精简财务字段、103 分红、170 资金流、335 申万成员、96 指数权重及 214 停复牌；已去除来源 URL，不保存整页字段或要求开发重新访问。页面只证明参数与字段说明，实际 Dataset 以标准元数据为准。

源码依据包含主数据注册表、Dataset reader、统一指标计划/求值、providers.py、财务/日指标/资金流采集。字段说明不等于真实数据验收；财务历史修订覆盖、因子跨界、指数收益口径和行数完整性须在对应消费任务验证。

