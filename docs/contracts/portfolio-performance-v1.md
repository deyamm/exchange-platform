# P独立组合表现与贡献 V1

正式口径来自投资概要§6.4.4/6.9。早期实现记录见[TASK-P-06-001](../development/tasks/P/TASK-P-06-001.md#verification)，本次规则与验证以当前契约及[日终改造验证记录](../acceptance/daily-valuation-development.md)为准。仅INDEPENDENT股票/指数组合；ACCOUNT拒绝，不生成H对象、成交或金额盈亏。

## 外部接口

前缀`/api/v1/research/portfolios/{id}/performance`，沿既有ApiResponse解包约定。

| 接口 | 输入及行为 |
| --- | --- |
| GET 空后缀 | 必需`fromDate/toDate`，可选`endSnapshotId`。只读P账务事实及可选BD-09，返回当次分析，不保存、估值或改配置。默认读当前有效修订；指定末端ID则沿该记录的previousSnapshotId读取旧链。末端日期须等于toDate，跨组合记录编号拒绝 |
| POST 空后缀 | JSON同上述日期/末端，加`eventId`（1～64位允许字母数字及`_.:-`）；另可提交expectedResult核对页面结果。服务计算并保存不可变的分析结果，返回`id/portfolioId/eventId/fromDate/toDate/endSnapshotId/createdAt/result`；同组合+eventId且条件相同重试返回记录，其他条件40901。失败不留下成功记录 |
| GET `/results` | `pageNo`从1起，`pageSize`默认20/最大100；PageResult.records只含记录摘要。按createdAt/id倒序，不加载全部JSON |
| GET `/results/{reportId}` | 校验记录所属组合后原样读取。没有行情/日历/Python调用，不因当前数据、修订或参数变化重算 |

区间最多3660自然日、3660快照、每日500成员、总成分100000行、内部输入/结果各8MiB；超限拒绝，不裁剪事实。所有日期为上海业务日期，不允许未来止日。记录审计时间明确UTC偏移。40001表示输入/范围/来源标识非法，40401对象不存在/不属本组合，40903错误来源，50303账务事实/计算/交换契约不可用。未知写入字段拒绝。未发布或缺快照可以返回带UNAVAILABLE的诊断，不产生正式净值点。

## 账务事实与数值

Java读取同一REPEATABLE_READ视图中的P-03配置及P-04字段/JSON。逐行核对组合、日期、修订、配置成员/名称/权重及净值；配置、行情和当前主档不能替换过去快照。响应`schemaVersion=1 / calculationVersion=p-performance-v1 / source=INDEPENDENT`，Java核对身份、日期/样本/引用与快照数值及指标协议。Python拒绝多余字段，严格Decimal文本，精度60/HALF_EVEN；比例18位，非金额单位。合法0为AVAILABLE，未知指标为`{status:UNAVAILABLE,value:null,reason:非空}`。

`points`保留全部加权/等权净值、每日收益、配置ID、快照ID/修订、前序ID/日期、linked及当次current标记；后者是保存时状态，不宣称今天仍有效。已保存分析的GET保持当次值；需要比较新修订须另行分析。`rules`保留明确起点、前序ID/净值、预期及缺失日期、252日参数和无风险配置身份/日收益。

累计收益用理论初始净值1.0；区间为**首日前收至止日日终**，包含首日正常收益，分母为首日前序净值（无前序时仅使用P实际初始净值1.0）。与H日常账户使用同一包含首日收益的口径。缺日历、缺交易日、错前序或非正分母不得桥接；不完整区间的收益/风险/链接贡献不可用。可读日及部分成分贡献只用于诊断。等权复用快照中的equalNav/equalReturn，零权重观察成员仍参与；全现金日无等权观察，不补零收益，已保存的参考净值可保留。

回撤含区间前收起点；年化/波动/夏普复用B首次建立的纯计算，至少两个有效日收益、完整正净值区间，252日/样本标准差。无风险配置取既有`investment.performance.risk-free-config-id/risk-free-daily`，缺失不默认零。曲线返回全部点，不抽样，前端缩放/表格分页保留峰值和回撤原点；缺口断线。

## 基准

基准身份取本次P主档的可选配置，BD-09绑定及逐日唯一键读取沿DailyPriceData/H只读reader。接受来源明确的PRICE_INDEX/PRICE_RETURN或TOTAL_RETURN_INDEX/TOTAL_RETURN；缺口径BASIS_UNKNOWN，非法/重复/错身份/非正价/依赖错误明确不可用，未配置NOT_CONFIGURED，不损害独立主表现。

复用H的比较计算，补读首日前交易日收盘，组合与基准使用相同区间起点。所选区间或起点缺行情时比较不可用，不缩短比较区间；单个交易日也可比较首日收益。保存结果保留基准来源行evidence、身份、口径、日期和比较起点。GET用于即时查询，只有用户选择保存时才新增报告；历史回看读取reportId。

## 贡献与归属

日贡献=`beginValue * normalDailyReturn / previousNetValue`；区间链接=`sum(beginValue * normalDailyReturn / intervalBaselineNAV)`。beginValue已由P-04处理权益及配置；不重估值、不再加分红或扣费，现金贡献为0。成员合计与区间净值变化核对，日及区间差异单列，说明18位收益/价值舍入的影响，不修改数值抹平差额。退出成员仍在区间贡献中。

成分价值及等权链复核使用18位输入的乘积舍入传播上界：`q=5×10^-19`，`q×(|left|+|right|+1)+q²`；不以固定绝对容差误拒绝高净值下P-04自身合法记录。该边界只用于快照数值一致性核验，实际贡献差额仍原样披露。

资产类别读取各交易日配置；P缺少行业历史资料，行业明确UNKNOWN，不以当前分类填历史，不按交叉概念对账。行业/类别汇总沿同一价值链接口径。

V26仅新增`research_portfolio_performance`：P已保存的分析结果、查询条件/事件身份、结果JSON及审计时间，只追加，不修改旧迁移、不回填旧结果、不写P-03/04或H账。唯一键`portfolio_id,event_id`，记录创建在主档锁内序列化并由数据库唯一键兜底；GET不加写锁。生产迁移执行、真实基准口径/全来源内容、账户来源及D8/G5独立审查另验。

## D8/G3账户来源入口

ACCOUNT使用[账户分析](account-analysis-v1.md)，按日期直接读取H日终事实，无须先保存H收益报告。独立组合的报告引用P终点快照。结构与理论表现接口继续校验组合来源，防止混用。

页面保存时提交expectedResult，仅用于核对。服务端重新读取事实并计算；若结果变化则返回40901并要求重新查询，不保存页面提交的数值。相同eventId成功后的重试直接返回已保存报告。
