# H日终资产与持仓快照契约（D2/G3）

来源：[TASK-H-06-001](../development/tasks/H/TASK-H-06-001.md)。范围是日常自定义账户原快照、核对、查询及显式更正；不包含H-07收益、P派生或B编排。身份、单个人部署和十进制基本约定继承[H资金契约](h-account-funds.md)。

## 入口及请求

所属前缀 `/api/v1/research/accounts/{accountId}`，沿用ApiResponse，前端http解包一次。

| 方法/路径 | 请求 | 结果及约束 |
| --- | --- | --- |
| POST `/snapshots` | `eventId`、`tradeDate`（YYYY-MM-DD） | 形成或返回同一账务状态已有快照；只接受服务端账务/行情输入 |
| GET `/snapshots` | 可选tradeDate；pageNo≥1，1≤pageSize≤100 | PageResult.records为各原修订摘要，日期/修订倒序；摘要不加载原输入或证券明细 |
| GET `/snapshots/{snapshotId}` | 无 | 本账户指定原版、完整输入及逐证券估值依据，不同步证券、不请求行情 |
| POST `/snapshots/{snapshotId}/corrections` | `eventId`、非空`reason`（≤500字） | snapshotId必须为该日最新修订；保留旧版，新版关联previousId及原因 |

eventId为账号内独立幂等身份，格式沿H（≤64字母数字及`_.:-`，首位字母数字），区分大小写；FORM和CORRECT共用快照请求命名空间。重复同键同内容早于行情/日历校验返回原版本，异内容40901；同状态不同键也保存到原版的映射，后续修订不改变旧请求身份。失败事务没有成功请求映射，同键可重试。JSON拒绝归属、价格、数量、余额等额外字段。普通路由只接受服务器owner、DAILY（CUSTOM或STRATEGY）；没有历史HTTP入口。

## 形成、核对与精度

AccountSnapshotServiceImpl先锁research_account，与资金/委托/权益共用同一行锁。已发布日历必须确认目标为开市日且服务器Clock已到上海15:00；在同一事务中调用AccountOrderService.synchronize，完成到期权益/成交，拒绝仍待处理的当日委托，复用AccountService.reconcile核对现金、冻结、流水及活动预留。

仅保存当时已确认状态，不承诺把未保存的过去日终重建出来。当前businessTime、updatedAt或securitiesDate晚于目标日时拒绝首次形成；同步后再次检查，防止跨到后续日的当前持仓冒充历史。快照保留实际formedAt（UTC DATETIME(3)，响应+08:00），原输入保留businessTime（UTC）和securitiesDate。闭市价格可见边界固定目标日15:00，不用后续日价格。

每个正持仓直接复用AccountMarketData→M元数据/受控Dataset→Python AccountMarketService；当日有有效收盘价取close，明确停牌旧价取已按可见权益调整的referencePrice，保存实际sourceDate和SUSPENDED_USING_LAST_CLOSE状态；未知缺价拒绝，主记录/明细均不保存，不用0代替缺失。零数量持仓不请求行情，但原输入保留其已实现/费用事实。原依据包含完整AccountMarketResult，保留当次绑定及来源行。供应商/来源修订不能改变已保存JSON。

金额CNY元，DECIMAL(18,2)，逐行`quantity × price`按HALF_EVEN到分后合计；`totalAssets = cash + ΣmarketValue`，冻结包含在现金中，不能再从总资产扣除。数量、冻结数量、每股成本、价格及原份额沿H的DECIMAL(38,18)；HTTP均为十进制文本。当前完整输入最多2000个持仓记录，超过显式拒绝，不截断成部分成功。未配置基准不调用基准服务，也不依赖P/S/B。

## 持久化及修订

V7新增四张H所属表，V1～V6不修改：

- research_account_snapshot：不可变主事实，唯一(account_id,trade_date,revision)，保存金额、原因、前版、形成时间、账务版本及basis_json。
- research_account_snapshot_position：原逐证券数量/成本/价格/市值、实际来源日期及evidence_json，唯一(snapshot_id,asset_code)。
- research_account_snapshot_head：每户每日唯一最新修订指针及invalidated_by；与原金额分开维护。
- research_account_snapshot_request：唯一(account_id,event_id)的原请求到原结果映射。

basis_json保存accountVersion、cash/frozen/shares/segment、businessTime、securitiesDate、资金/委托/权益事件数量及全部持仓输入（包含数量、冻结、成本、已实现盈亏和费用）。账务仅追加，版本+数量水位和原输入共同用于核对。主/明细、每日指针、后续失效及请求映射在同一事务提交，任何SQL或远端失败整体回滚，包括本次形成内触发的证券同步。

| 状态 | 语义 |
| --- | --- |
| VALID | 最新且无失效标记，可以作为当前有效日终版本 |
| SUPERSEDED | 原事实仍可读取，该日已有新修订；查询不以新金额替换旧版 |
| INVALIDATED | 最新版待复核，金额仍为当时保存值，不得作为有效序列消费；invalidatedBy指出上游修订或STATE账务版本 |

价格更正复用前版basis_json重新取该日估值，禁止以当前账户重建旧日余额/数量；若当日权益事件输入相对前版变化，拒绝仅以快照重估掩盖账务差异。新版保留旧版、reason及新来源依据，后续日期最新指针统一失效，必须按交易日顺序显式复核/更正才能恢复有效；不提前创建H-07收益重算状态。

AccountServiceImpl.touch及AccountOrderServiceImpl.bump在原账务事务内将变动日及后续快照标为`STATE:<accountVersion>`。更正STATE失效版本时，只有当前状态尚未前进到后续日期才可同步并捕获新的已核对输入；保留旧输入及新版来源。已经前进的账务不能自动重建，保留失效并拒绝，避免把后续状态塞回旧日。上游价格修订不会覆盖STATE标记。操作人员应当在当日处理闭市后新增账务并复核；跨日账务重放/纠错不属于当前已有能力。

## 消费及验证边界

后续H-07等应读取VALID原版；存在缺失/失效必须显式说明，不连接为连续有效序列。当前仅提供H本域服务及页面，P只读契约适配归D7，D6/G2历史形成及受信B调用见[历史账户契约](backtest-account-v1.md)，完整B多日编排归G3。历史读取进程内方法historical复用HistoricalContext，先核验task/attempt归属，再核对快照账户；D6/G2新增formHistorical/historicalSeries，仅进程内受信调用；核验active绑定/精确逻辑时钟/账务版本并复用H原资金核对，普通HTTP守卫保持。

局部错误沿H：40001非法请求/非有效交易日，40401账号/原版不在范围，40901事件冲突、过期修订、未闭市、未核对或后续事实，50301必要日历/市场来源不可用。隔离SQL/HTTP/Chrome及真实来源的证据层级分别见任务验证表，不将供应商fixture或既往选定来源验证升级为全市场或生产安全验收。

D7/G3兼容日常STRATEGY形成/更正/原读，复用同一H事实、水位及Python估值，不增加策略净值账。绑定/更换只使后续状态使用新修订，原快照不覆盖；[日常执行协议](h-daily-execution-v1.md)不提供GET估值。账户派生读者仍归D7/G4。
