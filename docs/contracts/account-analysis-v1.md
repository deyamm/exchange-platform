# 日常账户汇总与实际分析 V1

归属：H-08持有日常原事实读取，P-05/06/07持有账户来源分析原件。依据投资需求FR-H-08/FR-P-05～07及概要§6.8/6.9。实际验证见[TASK-H-08-001](../development/tasks/H/TASK-H-08-001.md#verification)，H原收益协议保持[h-account-returns](h-account-returns.md)。

## 日常账户汇总

`GET /api/v1/research/portfolios/accounts/summary?accountIds=<H账户ID逗号列表>&tradeDate=YYYY-MM-DD`

输入最多100项，仅允许服务器owner所属的DAILY原H身份。按ID去重，CUSTOM/STRATEGY共用规则；ACCOUNT派生身份、独立P、其他owner及B历史账户不能进入汇总。身份非法/不存在40401，空选择、超限或非法条件40001。没有集合持久化或第二套资产账。

在同一REPEATABLE_READ只读事务中按指定日读取最新H修订摘要及原ID明细；不取最近其他日，不生成日终或收益、不查行情。要求币种CNY、快照VALID、原账务水位不超过当前水位、主明细金额一致。历史VALID日终可在当前水位变化后使用，原水位和当前水位分别披露，不混当前现金/持仓。金额主明细损坏50301，不能作为完整结果。

响应为`DailyAccountSummaryView`：tradeDate/currency、complete/selectedCount、totalAssets/cash/securitiesValue、accounts、positions、diagnostics。每户保留原snapshotId/revision/accountVersion、valuationDate/currency、当前currentVersion、原金额、资产占比weight及诊断；status为原快照状态，无原件为MISSING。任一缺失、失效或异币账户使complete=false，整体三项总额及全部占比null，保留逐户原值与有效证券部分分布用于诊断，不把部分和当完整总额。合法零资产保留0.00，无正分母时占比null。

证券按原assetCode合并marketValue和覆盖账户数。每户选取终点为所选日的最新已保存H收益，只有CURRENT且原点snapshotId与所选日终一致时展示净值及可用区间收益；同时提供原returnId、起止日和口径诊断。不同收益起点/份额与基准不做平均，不生成合计收益率。

## P账户来源原分析

| 入口 | 行为 |
| --- | --- |
| `POST /api/v1/research/portfolios/{ACCOUNT:id}/account-analysis` | 严格只接受`{returnId,eventId}`；显式消费已有H原收益并保存P分析原件 |
| `GET .../account-analysis/results?pageNo=1&pageSize=20` | 原件摘要分页，页长1～100，按createdAt/id倒序 |
| `GET .../account-analysis/results/{reportId}` | 校验账户归属后读指定P原件，不调用计算/行情/日历 |

输入账户身份/事件/原收益ID非法40001，H原收益不属于该户或P原件不属于该派生身份40401；同eventId不同returnId冲突40901；原事件超限40901；计算不可用或原协议/数值不一致50303且不保存半份结果。未知请求字段返回HTTP400。原件相同键重试直接返回，唯一键竞争后锁定当前原件读取，避免REPEATABLE_READ旧视图漏读。

H的`DailyAccountAnalysisFactsService`负责原收益input/result、原快照明细、成交/权益资金事件的证券归属；P不直查H账。资金事件以原relatedId关联FILLED订单或权益sourceKey，买入补预留`orderId-F`仍关联原订单。核对原现金增量、事件类型/版本及原成交/权益金额。最多20000行，不裁剪后假装完整。原日终当前状态变化只影响来源诊断，不覆盖H已保存收益中的原状态/金额。

`DataServiceClient.evaluateAccountAnalysis` → `POST /api/v1/research/account-analysis/evaluate`使用严格`AccountAnalysisPlan`。Python重核H原纯收益、原snapshotId/日期/版本/金额及基准共同日期/归一结果；不补读市场。最多366日终/20000资金事件，Java输入输出各8MiB上限。输出`schemaVersion=1`、`calculationVersion=account-analysis-v1`、`source=ACCOUNT`，原accountId/returnId、区间、币种、sourceStatus/Diagnostic、points/summary/benchmark、metrics、structure、contributions、componentMarketPerformance和rules。

## 实际计算口径

- 实际收益沿H已保存份额法净值/区间端点，不把最初入金作为日常区间前收；points只增drawdown，不修改原点。风险复用`investment_performance.risk_metrics`（252日、样本标准差、显式无风险配置），可选基准复用原比较校验；缺区间/风险样本/配置分别不可用。
- 结构按终点H原总资产分母，现金单列，证券按实际市值排序并给前5集中度；无P目标权重或偏离。终点必须通过H原收益账务/份额重核；`INCONSISTENT`不能因原快照状态为VALID而提供结构或成分行情分母。合法`SEGMENT_ENDED`零资产仍保留资产结构，比例不可用。市场由原完整代码后缀识别；原行业/板块无历史证据为UNKNOWN，不能用当前分类回填。
- 逐标的实际贡献（元）=`期末市值－期初市值＋期间成交/权益净现金`。事件区间为`期初accountVersion < version <= 期末accountVersion`，退出标的保留。贡献合计与H原`intervalInvestmentPnl`核对，外部净入金沿原summary单列；差额公开，不强行调平。新增可选`contributions.assetTypes/industries`，元素为`{label, contribution}`：日常账户证券归STOCK，CASH贡献为0；缺历史行业统一UNKNOWN，不用当前分类回填。分类从同份标的金额汇总，旧保存原件无此字段时原样返回，页面显示未提供，不在GET补算。
- 原成交净现金已包含费用。费用披露用原终点/起点持仓累计fees差，覆盖零净回款无现金流水的卖出，不再次扣费；分红纳入标的净现金，不能再增加第二份分红收益。现金贡献为0。
- 成分行情按H原估值evidence中的close/pre_close计算日收益，再以该日终市值/总资产加权；明确为成分行情展示，非实际账户收益。缺原证据/正分母不可用。相关性按原证据共同日期Pearson，至少2个样本且非零方差；最多50标的，超限整体相关性不可用，其他结果保留，不静默截断。

金额及比例均为Decimal文本；中间精度60/HALF_EVEN，金额2位、比率18位。Metric沿P/B既有`{status,value,reason}`，合法0与不可用分开；原行情JSON数值用Decimal解析。

## 原件与兼容性

P复用`research_portfolio_performance`保存原结果、原returnId及必要原引用。V27只扩展portfolio_id为80、end_snapshot_id为64字符；ACCOUNT行后者存H returnId，原独立P行仍存P终点快照ID，按来源身份区分。没有改写旧原件/H表或新增账本。原件sourceStatus表示生成当次来源状态，不是GET时重新评估；H后续修订、新行情/日历/策略变化和计算离线不改旧P结果。

旧`/structure`、`/performance`等独立P入口继续拒绝ACCOUNT，独立理论原点及贡献不变。新`AccountAnalysis.vue`挂接账户组合详情，`accountAnalysis=<P原件ID>`可整页回看；汇总页`/account-summary`按原H账户选择。各请求分页/身份/卸载独立失效，失败保留带原ID/日期的成功结果。全局IAM、live来源覆盖、历史行业/板块及D8/G5独立验收不由本契约声明完成。
