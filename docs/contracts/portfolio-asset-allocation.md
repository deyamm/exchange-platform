# 研究组合当前资产配置契约

TASK-P-02-001 / D1-G2；2026-12-19。依据投资需求V1.0 §10.1.2及技术设计 §10。此契约只覆盖当前可编辑配置和静态校验，不可变配置/目标版本由独立[G4手工构建契约](portfolio-build.md)定义，当前配置仍可编辑。

## 1. HTTP入口

沿用ApiResponse解包、X-Request-Id及research网关路由。

| 方法 / 路径 | 行为 |
|---|---|
| GET `/api/v1/research/portfolios/{id}/asset-allocation` | 未配置返回data=null；有配置返回保存时配置及完整成员证据，停用后仍可读，不取最新成员 |
| POST 同路径`/validate` | 重新解析当前范围及检查静态规则，不写库、不形成目标 |
| PUT 同路径 | 再次独立解析和校验，配置与证据原子替换；首次revision=0，成功后使用返回顶层revision |
| POST `/api/v1/analytics/investment-scopes/resolve` | analytics所属的投资专用严格当前范围出口，经InvestmentScopeClient只读消费 |
| GET `/api/v1/data-analytics/investment-constituent-codes` | Python所属严格当前成分出口；indexCode必需，行业附publisherCode=SW、level=1，普通指数不传行业字段 |

旧MarketTargetService及`index-constituent-codes`接口保持既有行为。范围选项直接复用A域完整`screening/scope-options?targetType=STOCK`；不使用旧单页关注分组选项回退作为投资输入。

## 2. 配置请求

| 字段 | 语义及限制 |
|---|---|
| revision | 必需非负整数，配置并发号；不是主档revision或不可变版本 |
| assetTypes | 非空、去重的STOCK/CASH集合；本期没有其他可交易类别 |
| scope.sources | 最多50个输入来源；每个kind/values及可选行业维度；来源和值规范化去重 |
| scope.excludedCodes | 必需列表，最多1000个完整股票编码；范围外排除可以预置但仍需有效发布身份 |
| stock / cash | 各自target/min/max；目标须在允许区间内，股票与现金目标合计1 |
| maxSingleWeight / maxIndustryWeight | 单股票/单行业占总资产的权重上限 |
| minHoldings / maxHoldings | 非负整数，最多100000；只计股票，现金不计只数 |
| minCashWeight | 最低现金比例 |

所有比例为0～1，最多8位小数；接受JSON十进制字符串或数值，Java使用BigDecimal，不自动归一化、不静默舍入。新顶层配置及scope拒绝未知字段（scope采用显式构造类，兼容当前Jackson对嵌套record未知字段的处理差异），避免把后续指标准入等内容静默丢弃。示例不是默认投资参数，页面新建时要求明确填写。

来源kind：ALL（values空）、MARKET（SSE/SZSE/BSE/OTHER明确交易所）、MANUAL（股票完整编码）、INDEX（非行业发布指数）、BOARD（已发布SW行业指数及SW/1维度）、WATCH_GROUP（存在且启用的关注分组编码）。非ALL来源values非空、最多1000个；非BOARD拒绝行业维度。INDEX/BOARD/WATCH_GROUP/MARKET多值拆为单引用来源，以便成员精确对应来源；规范化后最多1000个来源。不存在独立资产池生命周期。

## 3. 范围有效性及证据

所有来源取并集后按股票完整身份去重，再应用指定排除。名称来自已发布股票，不信任关注旧名或前端名称。保留每个成员的全部sourceIndexes，指向同次响应sources；排除亦返回可信身份及实际来源，预置范围外排除的sourceIndexes为空。

股票发布数据全部按200条分页读取，检查总量、重复身份及空页，不能读取某一页、Top-N或queryId缓存。全市场/交易所仅纳入已到上市日期且未退市的发布股票；显式成员未上市/已退市则拒绝。交易所字段缺失不猜编码后缀，全市场可保留该股票，但它不进入指定交易所子范围。

指数必须逐一有发布身份，行业同时有SW/INDUSTRY标记；Python进一步读取实际基础身份及申万分类表确认L1，不能仅信Java或浏览器的level。成分使用现有BasicDataRepo的当前完整成分读取。任何来源为空、任一成员无效、关注组不存在/未启用/为空/含非股票成员、排除引用无效、来源服务不可用，均拒绝整个请求，不返回部分有效成功。

响应AssetAllocationView包含portfolioId、顶层revision、configuration（实际提交请求）、resolvedScope和updatedAt。configuration.revision记录该次提交的旧并发号，后续保存必须用顶层revision覆盖。resolvedScope包含resolvedAt、规范化sources、members及excludedMembers；Member为STOCK/完整编码/可信名称/全部来源索引。resolvedAt是本次当前范围读取时间，**不是历史有效日期或市场成分发布版本**。读取已保存配置不依赖主数据/成分服务。编辑草稿不修改已显示证据。

## 4. 静态规则与提交保护

检查类别/区间/合计、现金目标及上限与最低现金、未允许类别的零区间/无范围、持仓数量上下限/实际候选数量、零股票目标与最少数量冲突。股票允许上限非零则排除后候选必须非空。仅现金配置要求股票零区间、零只数和空范围；没有股票发布数据仍可独立保存。

明显容量冲突：`min(maxHoldings,有效候选数) × maxSingleWeight`必须承载股票目标及下限；股票目标大于0时行业上限大于0。所有来源均为BOARD时，实际成员覆盖的去重行业来源数×行业上限必须承载股票目标。其他来源的实际行业归属及最终数值权重校验复用G3纯内核并由G4真实适配确认，静态通过不表示任意选股或权重都可确认。

表`portfolio_asset_allocation`归属research，以portfolio_id为主键且外键引用portfolio；JSON保存配置/原成员，revision及审计时间由数据库维护。只允许启用的研究组合保存。远程只读完成后锁定本地主档行、复核主档revision，再检查配置revision及CAS写入；READ_COMMITTED确保等待并发锁后读取当前已提交配置。首次并发保存同样只有一个成功。配置写入不递增主档revision，不改变主档当前配置版本字段，不涉及分布式写事务。

## 5. 错误及限制

业务错误沿用HTTP200+code非0：44004组合不存在、44021范围无效、44022静态冲突、44023组合不允许维护、44901主档/配置并发变化、44503来源不可用或拒绝、44504快照序列化/读取失败。请求字段/格式问题返回HTTP400。错误不覆盖已保存内容，重新加载后才能处理过期revision。

本配置接口没有指标准入/风险标签条件、评分/市值输入、权重分配、目标/实际持仓或交易；G4确认在独立事务复制本配置和当次范围为不可变版本，不改变当前配置保存/读取语义。当前成分表不提供历史有效性；生产采集发布流程、真实数据覆盖及多用户权限不由本契约宣称完成。
