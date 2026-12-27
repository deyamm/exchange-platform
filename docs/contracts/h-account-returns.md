# H账户收益契约（D2/G4）

来源：[TASK-H-07-001](../development/tasks/H/TASK-H-07-001.md)。消费[H资金事实](h-account-funds.md)及[H原快照](h-account-snapshots.md)，不修改G1份额算法、H账本或P理论状态。

## 用户协议与归属

日常个人自定义账户前缀`/api/v1/research/accounts/{id}`：

| 路由 | 请求 / 响应 |
| --- | --- |
| POST `/returns` | eventId、startDate、endDate；返回AccountReturnView，显式保存一次原分析 |
| GET `/returns` | pageNo≥1，1≤pageSize≤100；PageResult.records为原分析摘要，不带JSON正文 |
| GET `/returns/{returnId}` | 本账户原输入inputJson和原结果resultJson；不请求行情/日历/Python，不自动重算 |

响应沿ApiResponse。AccountReturnView含id、起止日、createdAt（+08:00）、benchmarkCode、status/diagnostic及JSON正文。请求拒绝额外归属、价格、份额或绑定字段，普通HTTP拒绝历史及其他owner账号，沿已有单个人部署范围，不宣称多用户IAM完成。D6/G2新增受信calculateHistorical/historical原读，详见[历史账户契约](backtest-account-v1.md)；不新增普通历史HTTP入口。

eventId为账号内独立、区分大小写的收益幂等身份，格式`[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}`。同键同起止日早于远端校验返回原结果（可能已STALE）；异区间40901。第一次执行捕获当时账户基准，后续换基准不改变旧请求身份；需要新分析应使用新eventId。失败不留下成功请求，可同键重试。页面保留丢响应时未决身份，成功才清除。

## 输入和精度

Java使用既有账户行锁，调用H-06.series选每日最新指针及原主/明细；包含INVALIDATED用于诊断，不消费SUPERSEDED。A已发布日历需覆盖全部自然日且起止均为交易日；终点上海15:00后。当前范围至多366自然日、20000资金事件、每日原持仓2000条；超限拒绝，不截断成功。日历缺失是必要依赖失败，缺快照则保存可解释的局部结果。

原事件resultJson.version是既有单调账户版本；按此排序并截取不晚于各原快照accountVersion的事件，数量须等于原ledgerCount。不可按同毫秒时间或带随机尾缀的ID猜顺序。复核现金前后、冻结与份额链；INITIAL/DEPOSIT/WITHDRAW的原计划由既有evaluate_cash_flow复核，证券投资现金/冻结不得改份额。份额唯一来源仍为H-02。保存快照身份、原金额/份额/段/持仓及资金依据；不以当前持仓重建过去。

内部POST `/api/v1/research/account-returns/evaluate`：AccountReturnPlan/Result，schemaVersion=1、calculationVersion=`h-returns-v1`。Python Decimal局部精度60、HALF_EVEN；CNY金额2位，份额/净值/小数收益18位，全部十进制文本。原快照JSON中的数值在Java按BigDecimal解析，不能经过DoubleNode中转。前端只将图表坐标转Number，正式金额/收益显示服务端文本。

## 计算语义

区间为起始日日终至终止日日终。起点当时资产及份额已经含该快照水位内的事件；期间流只取两个水位之间的外部现金流，INITIAL计入累计净投入，不计端点之间的收益。单日查询的日终到日终区间收益为0，当前段累计收益仍可非0。

- 日终净值＝原总资产÷原份额；当前段累计收益＝净值÷该段初值1－1。此累计值仅表达当前原份额段，不作为跨段账户全历史收益。
- 区间收益＝终点净值÷起点净值－1；仅当所选全部交易日有有效净值且属于同一连续段才可用。
- 累计投资盈亏＝总资产－累计净投入（INITIAL+DEPOSIT－WITHDRAW）。期间投资盈亏＝终点资产－起点资产－期间净外部现金流。
- 未实现盈亏＝原市值－原持仓剩余成本（逐持仓数量×原平均成本到分）；已实现/费用读取快照原持仓（包括零数量），分红读取原DIVIDEND资金流。冻结在现金内，不重复扣资产；费用已含成本/已实现，不再次扣减。
- 构成核对差额＝累计投资盈亏－已实现－未实现－分红。原成本/成交舍入差异也单列，不隐藏差额，不通过改变资产或份额消除差额。

每日期间点含snapshotId、segment、block、status/diagnostic及原资产/盈亏/份额、nav、dailyReturn、segmentReturn。MISSING/INVALIDATED/INCONSISTENT/SEGMENT_ENDED不生成净值与日收益；资产或份额非正结束有效段。缺口、失效、段变化均另起绘图block，不能跨断点连接。区间summary明确UNAVAILABLE及原因；终点有效时可独立显示当前段累计收益。

## 可选基准

未设置基准为NOT_CONFIGURED，不调用基准身份/M日线读取。选定后复用既有AccountBenchmarkResolver、DailyPriceData固定`DS_INDEX_DAILY_PRICE`绑定、DatasetReadService，逐日唯一键`full_symbol+trade_date`，pageSize=2检重，正价格/身份/日期核验；无新供应商或采集任务。

只在M字段绑定明确提供`series_type/return_basis`，来源行每个有效样本明确且一致为`PRICE_INDEX/PRICE_RETURN`或`TOTAL_RETURN_INDEX/TOTAL_RETURN`时比较。BD-09当前无这两个字段，保持BASIS_UNKNOWN，不将价格指数默认为全收益。口径未确认、来源缺失/重复/非法/服务不可用均有诊断，账户收益本身继续独立展示。

账户无断点时，在共同有效日期（至少2个）将账户净值与基准价格分别以共同首日归一为1，注明共同日期、样本及seriesType/returnBasis；比较账户收益、基准收益和两者相减的超额收益。比较子区间可能小于账户所选区间，不能将两者标签混用。账户缺口不能由基准桥接。原来源行和当次受控读取计划随结果/输入保存，GET不追踪最新行情。

## 保存及修订

V8新增H所属`research_account_return`，保存唯一(account_id,event_id)、日终起止、原基准、完整input_json/result_json和UTC毫秒created_at；仅追加。形成在同一账户锁及事务内完成输入固定、远端纯计算/校验和本地保存；Python/SQL失败无半份结果，不涉及远端写事务。

CURRENT表示原分析所用每日指针/状态及账户基准尚未改变，**不等于区间收益AVAILABLE或最新行情已验真**。GET比较原区间每日指针/状态（含原来缺失后来新增）及账户基准；变化标STALE并保留旧值/原依据，明确按原区间显式重算。外部源悄然修订没有本域版本通知，不在GET自动探测；先按H-06显式更正原快照，再新建收益分析。基准修订亦须新eventId显式重算，旧结果始终原读。

错误沿H：40001非法身份/日期，40401越界对象，40901事件冲突/未闭市/超规模，50301必要日历/计算契约不可用。局部状态诊断与HTTP失败分别表达。验证证据以任务文件为准，不把供应商fixture、构建或本契约当完整模块/阶段验收。

D6/G2兼容增量：AccountReturnPlan增加可空origin，旧日常原计划和366日限制保持；历史从原INITIAL固定资金/份额/时间基线，首日收益包含在区间内，受信长区间及资源边界见上述契约。失效尝试拒绝新计算，原收益仍按task/attempt/账户原读；G3完整编排及G4正式回测绩效尚未由本适配交付。

D7/G3日常收益读写兼容DAILY/STRATEGY，沿原份额/日终及现金流依据；本金进出不算投资收益，不使用策略目标权重替代H原资产。历史Context和基准未知口径边界保持，见[日常执行契约](h-daily-execution-v1.md)。
