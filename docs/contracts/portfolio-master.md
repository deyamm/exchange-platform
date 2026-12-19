# 研究组合主档契约（D1）

日期：2026-12-19。实现任务：[TASK-P-01-001](../development/tasks/P/TASK-P-01-001.md)。适用研究主档；资产配置及构建确认各自有独立契约，不包含策略或账户关联。

## 1. 服务与身份

数据归属 invest-research 的 `sys_invest_research.portfolio`，迁移为 `V1__portfolio_master.sql`。网关转发 `/api/v1/research/**`；页面入口 `/portfolio`。

`id` 是数据库生成的稳定主键；`portfolioCode` 是区分大小写的唯一业务编码，创建后不可修改，格式 `[A-Za-z0-9][A-Za-z0-9_-]{0,63}`。改名不改变身份。没有删除接口，停用保留主档。

分类契约识别 `RESEARCH`、`STRATEGY_MODEL`、`SIMULATED_INVESTMENT`，本次仅允许保存 RESEARCH；后两类返回明确的能力未具备错误。创建状态为 `ENABLED`，启停使用独立接口。

## 2. HTTP 接口

基础路径 `/api/v1/research/portfolios`，沿用 CAP-01 `ApiResponse<T>`；成功 `code=0`，业务拒绝为 HTTP 200 + 非零 code，绑定/Bean Validation 错误为 HTTP 400/code 4001。

| 方法 / 相对路径 | 请求 | 成功 data |
|---|---|---|
| GET 空路径 | keyword（编码或名称包含）、category、status、pageNo=1、pageSize=20 | PageResult：pageNo/pageSize/total/records |
| GET /{id} | 稳定主键 | PortfolioView |
| POST 空路径 | PortfolioSaveRequest，不传 revision | 新 PortfolioView |
| PUT /{id} | PortfolioSaveRequest，携带读取时 revision | 更新后的 PortfolioView |
| PUT /{id}/status | `{ "status": "DISABLED", "revision": 0 }` | 更新后的 PortfolioView |

列表按 id 升序，pageNo≥1、pageSize 为1～200；是当前数据分页，不承诺并发新增期间的跨页快照。

PortfolioSaveRequest：必填 `portfolioCode`、`portfolioName`（非空，最多128字符）、`category`；可选 `description`、`investmentObjective`（各最多1000字符）、`benchmarkCode`（最多64字符）。创建不接受 revision；编辑需非负 revision。名称去首尾空格；说明、投资目标和基准空白转 null。PUT 为完整主档替换，省略或清空可选字段会将其清空，客户端应先读取现值。

PortfolioView：`id/portfolioCode/portfolioName/description/category/investmentObjective/benchmark/status/revision/strategyId/accountId/currentConfigVersion/capabilityDescription/createdAt/updatedAt`。benchmark 为空或 `{targetType:"INDEX",targetCode,targetName}`；无关联或版本时三个对应 id/version 字段为 null，不能把 revision 当配置版本。审计时间沿用项目 Asia/Shanghai 本地时间序列化规则。

## 3. 基准及并发语义

设置非空基准时，research 通过既有 `MasterDataClient.publishedRows` 查询 `MARKET_ASSET_INDEX`，按完整 `assetCode` 精确匹配且结果必须唯一。不存在、股票代码或不完整编码不可保存；来源未发布/读取失败不可降级为成功。名称从服务端发布数据取得，前端附加的 benchmarkName 不作为可信输入。保存的是当时的名称快照；以后主数据改名不会自动重写既有主档，重新保存非空基准会重新校验和读取名称。清空基准不依赖 analytics。

主档 `revision` 从0开始；属性编辑和启停都执行 `WHERE id=? AND revision=?` 的数据库 CAS 更新并递增。旧 revision 或并发竞争失败返回44901，客户端刷新后重试；不自动覆盖、不将重复创建转为编辑。唯一编码由数据库约束保证，并发重复创建返回44902。

## 4. 错误与边界

| code | 含义 |
|---|---|
| 4001 | 请求格式/类型、字段校验失败（HTTP 400） |
| 44001 | 无效筛选/分页、基准身份或禁止的编码修改等 |
| 44002 | 当前未开放的组合分类 |
| 44004 | 主档不存在 |
| 44901 | revision 已过期或并发更新冲突 |
| 44902 | 编码重复 |
| 44503 | 基准发布数据不可用或不完整 |

没有多用户归属及权限平台新增，不将 token/请求号视为已完成授权或写幂等。当前配置和目标确认分别见[资产配置](portfolio-asset-allocation.md)及[手工构建](portfolio-build.md)；本契约不定义交易、实际持仓或绩效。后续关联/版本功能进入各自阶段时需兼容本契约，currentConfigVersion由G4显式确认引用不可变资产配置版本，未确认仍null；不能把该增量视作全P-01完成。
