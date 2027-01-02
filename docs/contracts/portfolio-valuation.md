# 独立自定义组合日级估值与快照（D1 G4）

首次使用：[TASK-P-04-001](../development/tasks/P/TASK-P-04-001.md)。依赖[主档](portfolio-master.md)、[草稿](portfolio-draft.md)、[冻结配置](portfolio-configuration.md)；公司行为按[授权调整](../decisions/2026-12-22-d1-corporate-actions.md)仅现金分红、送股和转增。P保存理论状态，不创建账户资金、成本、委托或成交。

## 对外资源

前缀`/api/v1/research/portfolios/{id}/valuations`，沿用ApiResponse。

| 方法 / 后缀 | 输入 | 返回及语义 |
| --- | --- | --- |
| GET 空后缀 | pageNo默认1、pageSize默认20、最大100 | PortfolioValuationStateView：latest为最近有效成功快照或null；history为含失效修订的PageResult；lastAttempt独立保存最近执行结果/诊断 |
| GET /{snapshotId} | 快照稳定ID | PortfolioSnapshotView；允许读取失效旧修订，须属于指定组合；不存在40401 |
| POST 空后缀 | throughDate必填；正常补算不传revisesSnapshotId/reason | 从最近成功的下一交易日逐日推进；无成功记录时从首次ACCEPTED生效日开始；最多90个交易日 |
| POST 空后缀（显式修订） | throughDate为待修订日、revisesSnapshotId为该日当前有效快照ID、reason非空且≤500字符 | 只修订一日；新结果就绪后原子使该日及后继失效并追加新修订，后继须再次顺序补算；旧依据保留 |

执行返回`calculatedDays/latestDate/complete/diagnostic`。部分已成功后遇数据异常，已提交日保留、complete=false；失败日不产生半快照。达到90日亦明确未完成，调用方继续顺序补算。首日即失败抛业务错误并保存失败尝试。重复正常请求不重复累乘；并发请求由主档行锁重新选下一日。显式修订重试须重新读当前ID，旧ID返回40904。requestId仅追踪。

throughDate不能在服务器上海日期之后，当日17:30前拒绝；不以客户端时钟判收盘。归档时自动钳制至valuationCutoffDate，截止null则无估值义务，禁止生成更晚记录。缺日历/前序链不能猜工作日跳过。尚无有效配置、非独立自定义场景拒绝40903；输入40001；数据/计算未就绪50301～50303，数据库失败50303。失败尝试不是成功估值；历史查询完全读取P原存储，不调用市场来源或重算。

## 快照与数值

PortfolioSnapshotView含id、tradeDate、revision、configurationId、previousSnapshotId、revisesSnapshotId、valid、invalidatedBy、revisionReason、createdAt及result。result保存schemaVersion=1、calculationVersion=`p-theory-v1`，以及previousNetValue、netValue、dailyReturn、cashValue/cashWeight、equalNetValue/equalReturn/equalObservation、members、evidence。member含身份/原名称、configuredWeight/currentWeight、beginValue/endValue、dailyReturn、previousClose/referencePrice/close和theoreticalUnits。

净值基准为1，资产价值和理论份额均相对该基准，不是人民币账户规模。价格为元或指数点，权重/收益为0～1比例字符串（收益可负），日期YYYY-MM-DD，createdAt/尝试时刻为UTC Instant。Python内部Decimal精度34，输出18位小数ROUND_HALF_EVEN；Java保存NAV/收益为DECIMAL(38,18)，拒绝静默截断及不对账返回。前端用十进制字符串/BigInt展示百分数和百分点偏离，不回写显示舍入。

主档latestNavDate/netValue/returnRate读取最近有效成功快照，其中returnRate为该快照**当日收益率**，无结果则null及原因；初始1.0不是成功快照。配置权重取该快照冻结配置，当前权重及现金取同一已保存结果，偏离=当前比例−该日配置比例；草稿、已生效配置与当前估值分列，注明数据日。

## 计算及来源

1. 对前日持有资产处理当日已实施权益：税前现金分红转现金，送股/转增增加理论份额；净值不因权益转移单独改变。
2. 当日出现新的完整配置时，以前日净值重新分配，保持净值连续；否则自然漂移。首日以1.0为基准，不领取持有前分红。
3. 参考价=`(前交易日未复权收盘−cash_div_tax)/(1+stk_div)`；正常日收益=`当日未复权收盘/参考价−1`。现金收益为0。参考价必须与来源pre_close/previousClose在0.00500001的报价舍入容差内一致。
4. 汇总已量化成分与现金得到日终净值，计算实际当前权重。等权参考使用当日有效配置的全部非现金身份，含零权重，每日等权；无成员时equalReturn=null、equalObservation=false，equalNetValue保持此前基准，成员恢复后延续。股票类别已声明或永久固定时允许全现金空配置，类别未知/指数空配置拒绝。

Java经现有DataCollectionClient读取固定DS_STOCK_DAILY_PRICE/DS_INDEX_DAILY_PRICE启用日线元数据，冻结逻辑字段、物理映射和原计划；日历/成员身份继续经MasterDataClient只读A已发布数据。浏览器不传物理绑定。

Python内部新增`POST /api/v1/research/portfolio-valuation/evaluate`，对应PortfolioValuationPlan/Result及Pydantic camelCase模型，schemaVersion=1，额外字段拒绝。复用DatasetReadService.query_rows：每标的/精确交易日pageNo=1/pageSize=2检测唯一键；需要full_symbol/trade_date/close及pre_close（股票）或previousClose（指数），核对身份/时间映射一致。前日读取前/当日成员并集，当日读取当日成员。前序收盘如已被来源更正，要求先修订前序，不能拼接不一致链。

股票权益经现有ts_provider.dividend(ts_code)读取；保留原字段，要求schema、实施可见时刻、身份及不足2000条的完整响应。相同身份/内容去重，同身份冲突或同日多事件口径不明拒绝。空响应仍须有schema且参考价核对通过；queryComplete只表示本次适配检查通过，不保证外部供应商历史覆盖。行情缺失可用suspend_d解释，不能补0或沿用价格。原证据包含消费行、quotes、events、appliedEvents和来源覆盖元信息；对外不暴露内部物理绑定。

## 存储、调度及边界

V4新增research_portfolio_snapshot及research_portfolio_valuation_attempt。快照输入/结果JSON只追加；唯一(portfolio_id,trade_date,revision)和(portfolio_id,current_slot)保护有效日链。修订仅改变旧记录有效性/失效引用，输入输出及原前序引用不改。与配置、草稿、归档共用主档行锁，每日一笔本地事务，远端均只读；不宣称跨服务原子提交。尝试记录在日事务外单独保存。

PortfolioValuationJob默认每分钟检查已截止的交易日，`portfolio.valuation.retry-ms`可配置检查间隔，`portfolio.valuation.scheduler-enabled=false`关闭；游标每批100组合，归档已完成截止日不再入选。漏跑/失败由相同顺序服务补齐，不增加任务基础设施。

任务内已验证生产M/A查询切片、真实Python HTTP及隔离SQL持久化，外部Tushare使用受控fixture。完整UI→网关、完整采集发布、真实供应商覆盖和独立阶段业务验收留[TASK-INT-001](../development/tasks/integration/TASK-INT-001.md)，未执行前不得声称D1验收通过。无P-05～07分析或S/H/B接口。

## D7/G2 理论运行状态

独立CUSTOM/STRATEGY共用正式采用后的ACCEPTED配置和原估值链；定时游标同样包含策略组合。没有生效配置/完整原链便不产生成功日终结果；暂停继续估值，归档最多补齐冻结截止。

内部`POST /api/v1/research/portfolio-valuation/open`复用同一ValuationPlan/Result及calculate_day，唯一期初状态消费者为P生产环境适配：仅T-1收盘行、T日已可见公司行为，先权益再当日生效配置；不读取/伪造T收盘。evidence.phase=OPEN_REFERENCE，quotes中的close仅显式参考投影，不是行情收盘/当日收益观测，不能持久化为P-04日终快照。公告仅日期时要求imp_ann_date<T，无法证明开盘可见便422；缺先前收盘、原链/来源更正、权益覆盖不全均拒绝。日终evaluate仍phase=CLOSE并核对真实pre_close。

P准备状态保存INITIAL_REFERENCE/CLOSE_SNAPSHOT/OPEN_REFERENCE种类、配置/原链/来源/成分值、理论份额、连续持有期及批次参考收益依据，最终S短事务只核本地记录编号/修订哈希。Runner状态保持既有strict schema，理论不提供availableAmount/quantity/cost。细节见[P-04](../knowledge/modules/P/P-04.md#p-runtime-state)，验证见[TASK-P-03-002](../development/tasks/P/TASK-P-03-002.md#verification)。

## 持续维护

日常截止统一使用investment.daily.cutoff（默认上海17:30），不改变配置09:15生效规则。PortfolioValuationJob每分钟检查已截止交易日，按有效配置及前序快照顺序补齐，缺行情等待重试。查询列表不触发生成，普通页面移除指定日期手动计算；价格修订入口保留，后续日期自动恢复。没有新增交易日且状态完整时不追加一次成功尝试记录。
