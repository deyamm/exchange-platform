# B原绩效及交易持仓分析契约

D6/G4首次消费者为B-04/05，来源[TASK-B-04-001](../development/tasks/B/TASK-B-04-001.md)。H唯一拥有账务事实；B保存不可变计算输入、规则、原输出及失败诊断，不产生资产账本。个人部署及既有owner/task/attempt守卫保持，不构成多用户IAM证明。

## 公开接口与原身份

前缀`/api/v1/research/backtest-tasks/{taskId}/attempts/{attemptId}/analysis`，沿ApiResponse：

| 方法 / 后缀 | 行为 |
| --- | --- |
| POST 空后缀，body严格`{}` | 显式形成正式分析；同成功attempt幂等返回唯一原结果，浏览器不能提供规则、利率、持仓或日期 |
| GET 空后缀 | 已保存成功优先，否则最新FAILED诊断，无记录为NOT_FORMED；绝不隐式计算 |
| GET `/{id}` | 按原计算ID读取所属task/attempt结果 |
| GET `/{id}/facts` | kind=`orders/fills/ledger/positions/assets`，pageNo≥1，pageSize 1～100；可按assetCode、ISO tradeDate、side=BUY/SELL筛选；返回PageResult.records/total |

响应含id、taskId、attemptId、accountId、returnId、calculationVersion、inputDigest、status、createdAt（+08:00，毫秒）和diagnostic。成功result含metrics、points、benchmark、statistics、rules；大集合fills/positions从facts有界读取。原输入和完整输出保存在SQL，不向浏览器开放物理绑定或重算参数。B attempt、S worker attempt、分析id互不替代。

## 准入、事务及资源

仅完整SUCCEEDED、completedDays=totalDays且已有唯一H账户、S实例和H原收益可形成。锁内核原B计划全部交易日、原INITIAL初始资金及CURRENT的H原收益；终结H账户通过所属HistoricalAccountFactsService固定原委托/资金。失败或取消的执行只保留G3诊断，不生成正式成功绩效。

短事务捕获原输入→锁外真实Python纯计算→短事务重核原身份、终态及原事实→追加成功。远端调用不持H资产事务、B控制锁或全域制品gate。唯一success_attempt_key兜底同尝试并发；相同原输入返回已有结果，冲突不覆盖。计算/契约/SQL失败单独追加FAILED诊断，不占成功键；显式重试可形成新计算身份。SQL本身不可写时无法保证诊断成功写入，不宣称跨故障介质原子保存。

输入8MiB、结果16MiB；原委托及资金各20000条，H继承每日2000持仓/原日期25000及100000明细上限；超限拒绝、不裁剪成成功。原读及分页只消费B SQL原事实，不调用行情、日历、Runner、Python或当前H估值。筛选按固化集合顺序稳定切片；数量/金额/规则/源ID与生成时一致。

## 内部计算及数值

POST `/api/v1/research/backtest-analysis/evaluate`，schemaVersion=1、calculationVersion=`b-analysis-v1`。内部模型见`data-server/app/schemas/backtest_analysis.py`：固定身份、rules、returnsInput/returnsResult、orders和ledger；Java使用JsonNode严格核对身份、版本、规则、原样本、逐笔成交与盈亏总额，Python模型拒绝额外字段。此端点为可信服务协议，不能据路径宣称已有服务身份认证。

直接复用H `calculate_returns`重核原INITIAL、全部原份额/资金链和日终，以及`evaluate_trade`重核每笔H移动平均成本及净费用；无行情读取或账本写入。Decimal局部精度60、HALF_EVEN；CNY金额2位，净值/小数收益/权重18位，数值用文本。页面仅图表坐标转Number，原金额与指标文本不转换。

- 原INITIAL净值1到首日日终也算一个日收益样本；累计/全区间收益包含首日。曲线保留INITIAL、全部日终净值、区间收益和每日回撤。
- 年化为末净值的`252/有效日收益样本数`次方减1；波动率为日收益样本标准差乘sqrt(252)；年化及风险汇总至少两个有效日收益样本，缺口/失效/非正净值拒绝形成正式成功。日回撤为1减净值/截至该日最高净值，峰值含原INITIAL。
- 每个指标给AVAILABLE+精确value或UNAVAILABLE+null+原因，不以零替代不可用。零收益/零波动本身可用；零超额收益标准差的Sharpe不可用；超出十进制契约的年化不可用。
- 无风险日收益仅消费部署显式`investment.performance.risk-free-config-id`和`investment.performance.risk-free-daily`，连同规则固化。缺失保持BD-20不可用，不默认0，不新增采集源或用户利率配置页面。
- 可选基准直接消费H当次固定身份、可信口径和共同日期同起点的原比较，保留原日期、seriesType/returnBasis和不可用原因；主INITIAL区间与基准共同子区间分别标示，未知口径不填0，不取最新价格补旧结果。

## 交易与持仓

成交额/次数仅实际FILLED；原计算保存价格、数量、费用、账前平均成本、成交金额/净现金/已实现及账后数量。按原H资金relatedId核对实际结算/回款，原H fallback reservation `-F`保留支持。原委托与成交分别查询，未成交不是成交样本。

每笔实际卖出已售数量为已实现样本，未售剩余数量不纳入胜率；胜率=盈利卖出笔数/卖出样本数，平局计分母；盈亏比=盈利样本平均盈利/亏损样本平均绝对亏损，缺盈利或亏损样本时不可用。期末累计已实现/费用与原持仓核对；未实现由H原市值/剩余成本复用，分红和构成核对差额单列，不重复扣费。

持仓按原日期/快照/标的展示数量、原价格、市值、平均成本、权重及已实现/未实现；原资金含业务时点/分类/现金/冻结变化，原日终含全部资产、份额及收益。没有D8贡献归因、Alpha/Beta、优化、标签或多结果比较；G5结果管理及G6阶段独立审查另验。
