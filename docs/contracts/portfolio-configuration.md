# 独立自定义组合配置（D1 G3）

首次使用TASK-P-03-001。组合主档、可变草稿、不可变完整配置和估值快照分别归属P-01、P-02、P-03、P-04。复用[主档](portfolio-master.md)身份/version及[草稿](portfolio-draft.md)精确百分数。资源前缀 `/api/v1/research/portfolios/{id}/configurations`；统一ApiResponse，客户端不能提供提交时间或指定生效日。

## HTTP与读模型

| 方法/后缀 | 输入 | 结果与副作用 |
| --- | --- | --- |
| GET 空后缀 | pageNo≥1，pageSize 1～100（默认1/20） | PortfolioConfigurationStateView；主档锁内读取一致版本、生效/待生效项及有界历史页，不取最新主数据/行情，不修改状态 |
| POST 空后缀 | version≥1 | 冻结已保存的完整草稿；首次发布/完整调仓共用入口，成功主档version加1，返回第1页 |
| POST /{configurationId}/cancel | version≥1 | 只撤销所属组合的尚未生效ACCEPTED项，主档version加1；不复活旧记录，返回第1页 |

StateView含version、asOf（UTC Instant）、fixedAssetType、initialNetValue、firstEffectiveDate、archivedAt、valuationCutoffDate、effective、pending、history、historyTotal/pageNo/pageSize。effective是服务端asOf时刻的原配置；归档后为null。pending为所有未到冻结切换点的有效项；history按生效日、sourceVersion倒序分页，页面提供完整成员展开。firstEffectiveDate为未撤销/未替换配置中最早生效日；只有仍存在有效配置时initialNetValue为精确字符串 `1.0`，它是G4初始计算基准，绝非成功净值快照。

每条ConfigurationView含id、sourceVersion（提交冻结前的组合通用修订号，不是独立草稿版本）、assetType、submittedAt/effectiveDate/effectiveAt、status、endedAt/replacedBy、validFrom/validUntilExclusive、完整有序members、cashWeightPercent、canCancel。members沿用草稿Member字段，零权重身份亦冻结；名称为提交时由A解析的原名称，权重返回百分数字符串。股票现金为100%减标的合计，指数为null；不存现金标的或估值当前权重。

## 时间、状态及并发

- 生产Clock只读取服务器时刻，以毫秒UTC固化；业务日期与切换点固定Asia/Shanghai。定义C(T)=交易日T的09:15，取严格大于提交时刻的首个C(T)。09:14当日、09:15及之后下一交易日，休市顺延，迟到不能回填。
- 锁内重新校验主档来源/类型/生命周期、version、最多500成员、类别/重复/精度/合计及生效日存续身份。类别已声明或永久固定为STOCK时允许空成员全现金完整配置；未知类别/INDEX空配置拒绝。经MasterDataClient只读已发布MARKET_TRADE_CAL，按有界370自然日集合分页，每页≤200；检查总量稳定、分页完整、唯一日期、字段、实际消费区间的自然日连续及pretrade_date链。缺日/越界/不可用50301，禁止按星期推算。发布前身份/日历读取跨过切换点时重新计算并复核，最多3次，仍不稳定明确拒绝。
- 同主档所有写操作共用MySQL行锁及version/CAS。TASK-OPT-001按用户明确调整手工提交规则：锁内检查存在未来ACCEPTED项即返回40903“存在未生效配置”，等待其生效或撤销，不覆盖待生效项。没有基于草稿内容/保存次数的提交限制；无待生效项时允许相同内容再次提交。新完整配置及成员、固定类别、主档版本一起提交。策略自动采用仍按服务端确认顺序同窗替换旧ACCEPTED、写REPLACED及endedAt/replacedBy并释放active_slot，复用freeze未改变。唯一(portfolio_id,active_slot)为同日占用最终保护。
- 物理状态ACCEPTED/REPLACED/CANCELLED，后两者不再恢复。ACCEPTED由冻结effectiveAt与asOf派生PENDING/EFFECTIVE/HISTORICAL；09:15无需定时器写状态。已生效不可撤销/覆盖；后续调仓只建立未来配置，原内容不改。撤销最后一个仍有效的首次发布项恢复主档DRAFT，但永久类别锁和全部发布历史保留，删除仍拒绝。
- active_slot为effective_date，仅ACCEPTED持有；即使日期已过也不释放旧占位，不允许重写已生效日。原成员/权重/提交时间/生效时间没有更新或删除业务入口；状态变化有时间和替换引用。
- UI中发布/调仓位于草稿弹窗，配置抽屉展示生效/待生效和可展开历史并保留撤销。历史来源版本解释为组合修订号；有效期分生效日期、失效日期（当日起不再生效），有效区间无上限显示“持续有效”，REPLACED显示“已失效”，REPLACED/CANCELLED不显示生效区间。
- 不自动重放写操作：相同version重试成功后的请求返回40902；超时后先GET主档与原历史核对，再由用户决定是否提交新版本。requestId仅追踪。前端失败保留草稿，未保存编辑时禁发；配置操作成功只对干净草稿刷新版本，脏副本不被覆盖。

错误沿主档：40001规则或身份、40401组合/配置不存在、40902陈旧版本、40903归档/已生效/已结束拒绝、50301已发布依赖或覆盖不可用；Bean Validation沿公共4001/4002。数据库异常整组回滚，不能将异常解释为发布成功。

## 主档生命周期与归档

首次发布将实际STOCK或INDEX固化在research_portfolio.fixed_asset_type；declared assetTypes可以保留原空集合，但以后不能改动其类别限定，清空或全部撤销不解除fixedAssetType。已发布仍允许编辑基础信息和草稿；保存草稿不影响有效配置。主档状态扩展PUBLISHED，所有历史发布过的组合（含撤销回DRAFT）均不可删除；复制只建新DRAFT和当前草稿，不复制发布历史或类别锁。

归档与配置操作共用事务：冻结archivedAt，取消全部尚未切换的ACCEPTED项；若存在已经生效的配置，valuationCutoffDate为归档北京时间当日及之前最后交易日，归档日休市则为此前交易日。首次切换前归档则截止为null，无估值义务。从未发布主档归档不依赖日历。归档后拒绝新增/撤销配置及草稿修改，原记录可读。G3不计算截止日净值，归档截止补算与停止新增日终记录由G4接通，G5联验。

## G4只读消费边界

V3表research_portfolio_configuration及_member只保存P的原配置，不是账户账本。G4按ACCEPTED的effective_date/sourceVersion顺序消费，PENDING只计划未来，不提前改变历史成员；validFrom/validUntilExclusive是日期半开区间，后一个有效配置或归档截止+1自然日封闭上限。REPLACED/CANCELLED的validFrom为null；撤销不截断原有效配置。配置ID是估值必须保留的依据引用；零权重成员仍属于该区间的成员集合，不从当前草稿回填过去。

G4已按公司行为→当日配置→完整日收益顺序推进、复核当日数据/成员就绪，维持旧净值连续；首次以1.0进入计算，不处理首次持有前的权益。初始配置均撤销时不初始化；归档有截止时仅补齐截至该日的顺序任务。实际快照、修订链、当前权重/现金/偏离及截止日估值见[估值契约](portfolio-valuation.md)，G4任务内真实依赖验证与G5阶段验收分开。以上为D1自定义契约边界；D7策略专属运行/采用及反馈见下节，账户/回测事实不归P。

<a id="d7-g2策略采用及运行控制"></a>
## D7 G2策略采用及运行控制

STRATEGY仍拒绝手工草稿提交/撤销，GET配置沿上文只读协议。`PortfolioStrategyService.adopt`仅内部接收S原decisionId，后台每5秒有界20条消费（`portfolio.strategy.consumer-enabled=false`可关、`portfolio.strategy.poll-ms`改周期）；没有上传配置/状态/指定生效日的产品API。VALID原成功event/run/current attempt、五项Scope、固定版本/制品、实例修订及P原状态一致才冻结配置；缺数据/陈旧/停用/停止保留原拒绝，SQL失败整次回滚可重试。每decision最多一个原采用；采用不覆盖S原决策。HOLD为NO_ACTION，不造配置；NO_DECISION拒绝；FAILED没有原decision。VALID显式全现金允许清仓。

S权重保留18位比例（V24成员列DECIMAL(19,18)），CUSTOM草稿精度保持12位百分数/14位比例。实际校验完成后的服务端submittedAt决定严格下一09:15；锁外身份准备日期与最终窗口不一致时409重试，不回填逻辑时间。同窗替换、有效/历史与原成员沿原配置协议。

P向Runner提供实际理论状态时，先核原净值大于0、原现金及成分价值非负且价值合计精确等于净值，再按原`endValue/netValue`以18位DOWN投影成分比例，现金比例取1减成分比例合计。此约定与H状态适配一致；舍入余数只属于Runner比例投影，不代表额外现金或收益。原日终及开盘参考的`currentWeight`仍按估值契约保留，不能将分别HALF_EVEN舍入后的原权重直接相加并据微小超额拒绝合法状态；适配不改写原配置、估值或依据。修复及边界证据见[TASK-REV-012 R1](../development/tasks/integration/TASK-REV-012.md#verification)。

前缀`/api/v1/research/portfolios/{id}/strategy-runtime`：

| 方法/后缀 | 精确输入 | 输出/语义 |
| --- | --- | --- |
| GET 空 | 无 | 原StrategyInstanceView或null，不准备状态 |
| POST 空 | arrangement，仅原版本事件名与HH:mm:ss | 创建STOPPED终身唯一实例；P服务端固定scope/版本 |
| POST /status | expectedRevision≥0、running:boolean | 同原实例启停；停止原子撤销尚未生效项 |
| GET /adoptions | pageNo≥1、pageSize 1～100 | 原P adoption分页：id/portfolioId/instanceId/decisionId/versionId/attemptId/adoptionStatus/reason/configurationId/stateId/submittedAt及动态配置状态/原引用 |
| GET /states/{stateId} | 精确P所属原ID | logicalTime及original.state/evidence，无远程副作用 |

运行实例不可更换或删除。恢复沿S precise schedule_not_before，禁止补跑暂停区间；已有原事件保持身份/终态。暂停仍可对原有效配置估值。归档沿既有主档API，锁外日历后gate→S实例→P行NOWAIT，原子停止/取消待生效/截止/归档；归档后不能新采用或超过截止估值，允许补齐已冻结截止的原结果。原P时间列UTC，logicalTime为上海本地；采用JSON submittedAt为UTC LocalDateTime，effectiveAt展示上海09:15。
