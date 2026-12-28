# P-05独立组合结构分析V1

归属：P-05；首次使用方为独立组合详情。依据需求FR-P-05与概要§5.3.1.3.1/6.4.4；实现及验证证据见[TASK-P-05-001](../development/tasks/P/TASK-P-05-001.md)。查询不提交配置、估值、行情、账户或新的分析快照。

## 外部查询与边界

`GET /api/v1/research/portfolios/{id}/structure`

| 条件 | 语义 |
| --- | --- |
| asOfDate | 必填ISO日期，上海业务日且不晚于今日；过去日期取该日结束时已生效配置，今日取服务器实际时刻；生效列按P-03原UTC约定比较 |
| fromDate / toDate | 必填观察区间，起日≤止日≤基准日；最多366自然日，含两端 |
| weightBasis | TOTAL（默认）或SECURITIES；影响证券配置/当前/偏离及集中度的分母 |
| topN | 默认5，1～500；前N个证券不足时取全部 |

仅支持INDEPENDENT（CUSTOM/STRATEGY），不要求绑定S或存在H/B对象。ACCOUNT身份直接拒绝，账户分析走[账户分析V1](account-analysis-v1.md)的新入口。主档不存在40401；条件非法/账户来源40001；基准时点无已生效原配置40903；依赖/事实/计算协议失败50303。复用ApiResponse，业务错误沿现有Java适配，不改变旧路径。

## 同次响应

`schemaVersion=1`、`calculationVersion=p-structure-v1`；portfolioId/source、asOfDate/fromDate/toDate、configurationId/effectiveDate、snapshotId/snapshotRevision、weightBasis标注实际读取依据。无同日当前有效快照时snapshotId/revision为null；保留原配置，当前权重、偏离与集中度不可用，不用最近日替代同日。

| 字段 | 口径 |
| --- | --- |
| rules | 非现金数量分母、配置和当前权重分母、比率精度、相关性口径和板块可交叉标识 |
| members | 冻结完整成员身份/原名称（含零权重），资产类别/市场/行业/板块，配置/当前权重与偏离、分类证据 |
| cash | 独立列出配置/当前比例，始终以总资产为分母，`includedInSecurityCount=false` |
| distributions | assetType/market/industry为互斥分类，board多归属；各桶数量/数量占比、配置/当前权重、coverage |
| concentration | 当前原精确成分价值降序、编码升序的rankedMembers，topN及topWeight，当前行业集中明细；证券价值为零时不可用 |
| correlation | P-04正常日收益口径，expectedDates、missingSnapshotDates、原快照ID/修订/日期/配置引用及pairs；不重取行情、不反算价格收益 |
| correlation.pairs | 每对非现金成员的left/right、commonDates/sampleCount、excludedDates、coverage、coefficient；样本少于2或任一方零方差不可用 |
| diagnostics | 同次口径/缺覆盖说明，不将当前分类充当历史依据 |

所有权重/占比/偏离为十进制小数比率文本，18位小数、HALF_EVEN；偏离是当前比例减配置比例。`Metric={status:AVAILABLE,value:十进制文本,reason:null}`或`{status:UNAVAILABLE,value:null,reason:原因}`。合法零仍可用；相关系数为[-1,1]十进制文本。中间计算Decimal精度60，不经double；展示百分数只在前端转换。当前权重从原endValue/原netValue（或证券价值和）计算，避免对原P-04已舍入权重强求精确合计1。

## 分类和时间覆盖

资产类别直接取冻结原配置；市场仅从冻结完整编码的.SH/.SZ/.BJ后缀确定交易所SSE/SZSE/BSE，不按名称或当前主数据猜测。原P事实未保存行业/板块的历史版本，当前适配对其返回UNKNOWN桶及覆盖原因；不表示该证券没有行业/板块。内部计划支持`basisDate=asOfDate`及非空evidence的分类，多板块先按标的去重再聚合，各桶合计可以超过100%。后续有正式历史来源时才扩展Java适配，不从当前CAP-03/05回填。

原配置和快照读取在同一REPEATABLE_READ只读事务中完成，按原有效修订读取；显式修订后的失效后继不参与分析。观察成员固定为基准日配置中的成员，每对标的只用其在区间各原快照中同时存在的日收益；缺快照或成员的预期交易日全部列为excludedDates，不静默缩样本。相关性至多50成员，超限返回明确不可用，结构仍完整。无可信发布日历时只让相关性不可用，不以工作日猜测，也不遮蔽原结构。旧修订原件仍由P-04原ID接口查看，P-05不自行创造持久分析身份。

## 内部协议和兼容性

`DataServiceClient.evaluatePortfolioStructure(PortfolioStructurePlan)` → `POST /api/v1/research/portfolio-structure/evaluate`。新增独立方法，不修改任何旧方法。Java提供原配置成员、同日原快照、最多366条区间有效原快照、预期交易日及有日期依据的分类；Python模型拒绝额外字段并复核日期/身份/分母/数值，纯计算无数据库写入。Java复核响应版本、所属身份/日期/原ID/修订、成员、样本数及十进制/不可用协议。页面只发逻辑条件，不可提供计划、物理绑定或行情；编辑条件与已查询结果隔离，迟到/离开响应丢弃，失败保留明确标注的上次结果。

## D8/G3账户来源入口

ACCOUNT实际来源使用[账户分析V1](account-analysis-v1.md)，原结构/理论表现接口及ACCOUNT拒绝守卫保持。P原件表的ACCOUNT行引用H returnId，独立行仍引用P原终点快照；V27只扩展身份列，不改旧原件。
