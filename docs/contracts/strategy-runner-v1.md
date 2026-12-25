# S-05 统一计算协议 v1

适用[TASK-S-05-001](../development/tasks/S/TASK-S-05-001.md)的D4/G1受信内置计算。Java research拥有固定版本准入、计划及响应复核；Python拥有受控读取和算法。计算不写实例、事件、决策或P/H资产表；持久事件及原决策提交由G2承接。个人部署沿既有服务信任边界，摘要不是身份认证，不能向公网开放内部计划接口。

## 入口与固定执行身份

Java内部服务`StrategyRunnerService.evaluate(strategyId, version, event, investmentState, priorState)`读取S-03原发布版本，不接收策略参数覆盖。没有对应Java产品Controller。`DataServiceClient.evaluateStrategy`调用Python内部`POST /api/v1/research/strategy-runner/evaluate`，直接返回`StrategyRunnerResult`，不包外部ApiResponse。DTO与Python严格模型分别位于`data-service-client/.../dto/StrategyRunner{Plan,Result}.java`及`app/schemas/strategy_runner.py`。

四阶段及完整/综合首批六种执行实现/模板为`2.0.0`，D4/G5修复新增六种`2.0.1`，当前部署仅准入明确匹配的新构建；`2.0.0`及旧声明版本的字节、默认值和发布引用保持原义，不静默绑定新算法。原版本检查/原运行回看仍成立，重新执行旧构建明确返回不支持；协议不装载历史任意构建。新制品在既有`declaration/configurationChecker`之外增加：

| execution字段 | 固定含义 |
| --- | --- |
| protocolVersion | `strategy-runner-v1` |
| algorithm | `selection/timing/position/exit-risk/complete/composite-v1`之一，须匹配固定实现身份 |
| algorithmSource | `strategy_algorithms.py`完整受信算法源码，随原制品保留 |
| runtimeSources | 计算生命周期、参数、reader/Evaluator等受信运行源码的SHA-256身份 |

运行先复核原字节/声明/精确依赖/原发布生效值，再比较保留源码和运行构建身份；只调用部署工程中固定函数，不import/exec制品文本。部署不再支持该固定构建时明确拒绝；本协议不提供历史任意构建装载器。规则或依赖代码升级须新增实现/模板版本，不能更新已登记版本的字节。S-04静态检查和S-03依赖复查仍不承诺某时点可运行，真实执行准入单独判定。

## 计划、时钟与状态

顶层固定`schemaVersion=1,calculationVersion=strategy-runner-v1,executionId,planHash,event,investmentState,priorState,versions,assets,referenceAssets,calendar,coverage,metricPlans,suspensionRequired`。Java递归排序JSON键、保留数组顺序，以紧凑UTF-8 JSON计算SHA-256；顶层摘要排除自身。Python校验原始wire摘要并拒绝未知字段。内部指标子计划沿CAP-07既有schemaVersion=2及其摘要口径，目标批次的完整集合另行核对。

`versions`是根版本及精确子版本闭包，保存每个原snapshot和各阶段/完整实现的原字节检查请求。拒绝浮动替换、不可达版本、成环和深度超过32，最多513个固定版本，展开状态路径最多10000。

事件必含`instanceId,executionObjectId,environment,versionId,eventId,attemptId,eventType,logicalTime,actualTime,stateRevision`。环境为`INDEPENDENT_PORTFOLIO/DAILY_ACCOUNT/HISTORICAL_BACKTEST`；事件为`DECISION/EXIT_RISK`。时间为Asia/Shanghai无偏移本地ISO时间，实际时间不得早于逻辑时间。逻辑事件必须处于明确开市日，计算不使用机器当前日期。周期固定`TRADING_DAY,interval=1..5000`；首次事件到期，其后按显式日历累计，手动调用同样不能绕过周期。

`investmentState`是环境当前有效只读状态：`executionObjectId,asOf,revision,netValue,cashWeight,holdings`及可选`availableAmount`；每个holding包含`weight,holdingDays`，资金环境还须`quantity,cost`。对象/修订须与事件相符，asOf不得在逻辑时点之后，净值为正、证券加现金为1。理论组合拒绝虚构资金/数量/成本；资金环境缺能力拒绝。当前内核支持股票/CNY，指数只作固定市场参照。旧目标不是实际持仓，根或子缓存不能替代环境状态。

`priorState`为空或`{identity,asOf,revision,nodes}`。identity固定实例、根版本、环境、对象和attemptId；attemptId隔离一次环境运行/历史尝试，不能在同一状态链中更换；每次计算另有executionId。G2事件重试身份须另存，不把事件重试当作可跨历史尝试复用状态的许可。nodes以`root/固定子版本id/...`隔离，包含versionId、各事件最后时点和带asOf的配置。拒绝外来节点、未来时点、缺失日历锚点。未到期子引用只可复用自身未过期有效配置，缺失或过期返回NO_DECISION，不默认现金。

G1返回的新状态只是一份计算产物。它不证明事件占用、租约、取消、幂等或原子提交已成立；调用方不得直接将它当持久运行事实。

## 来源覆盖及完整性

`strategy.runner.coverage-file`指向research部署侧本地JSON证据数组，默认空配置明确拒绝，文件上限256KiB。每项严格包含`source,start,through,watermark,evidenceId,definitionHash,revisionPolicy`，source唯一；覆盖须含逻辑日，水位不早于逻辑时点。它是部署者对已核验区间/修订保留的证据声明，**不是自动采集、数据内容快照或由程序自行证明的全历史保证**。生产部署须先核验实际数据、范围和修订记录，不能直接使用测试证据ID。

| 来源/首批适配 | 身份与就绪要求 | 不支持或缺失行为 |
| --- | --- | --- |
| `MASTERDATA:MARKET_ASSET_STOCK`，BD-02 | A正式publishedRows完整分页，每批200，总量≤10000；hash固定规范化身份/市场/CNY/上市退市日期全集，IMMUTABLE表示该证据快照已核验；按逻辑日筛存续 | 缺页、重行、乱序、总数变化、字段缺失、超限或hash不符拒绝；当前发布表本身不证明全历史退市股票齐全 |
| BD-01交易日历 | 通过A正式发布入口读覆盖起日至逻辑日的完整每日记录，校验is_open/pretrade_date链，≤25000日 | 缺日或前交易日链非法拒绝，不用工作日推算 |
| `MASTERDATA:MARKET_ASSET_INDEX`，BD-03 | 固定市场参照的原始身份/发布方/launchDate/endDate/hash，IMMUTABLE已核验快照；不加入交易股票全集 | 缺失/未来/终止参照拒绝；指数指标须有固定INDEX市场参照 |
| `DATASET:<datasetCode>`，日线标量 | 固定A指标定义/M物理绑定/单位/temporal；definitionHash固定原binding，每批≤200，所有批次共用时钟/日历/执行身份 | 缺批、重复、外来目标、截断、来源变化拒绝；读取全集后才施加策略显式max-candidates，不借A页面Top50 |
| BD-17式财务标量 | 固定ann_date可见列，S计划将availableDateOnly设false，使该日00:00可见；沿A已有年度报告选择，不增加TTM或单季运算 | 缺ann_date映射拒绝；BD-14～16及带report_type的来源在专项过滤适配前拒绝，不混入其他报表类型 |
| `TUSHARE:suspend_d`，BD-12 | 仅到期普通选择且include-suspended=false时读Python生产provider；按股票/指定日分批，完整覆盖证据及合法行身份 | 到接口行上限、外来/重复/非法行或缺证据拒绝；未验证真实在线权限，不把空表任意等同完整来源 |
| BD-05/06成员、BD-18压缩因子、BD-07历史风险名 | 六种首批执行模板无动态成员/复权/风险名参数；成员不是AppMetric标量，压缩因子不能按普通日线向前填充 | 无当前成员回填；未知参数拒绝，DS_STOCK_ADJ_FACTOR明确拒绝，后续模板须专项类型化适配后另增版本 |

日线时点/单位及三态直接复用MetricAnalysisService/Evaluator。择时`lookback-days>1`限日线`TRADE_DAY/CALENDAR`连续观察，编译displayLength并要求每个点VALID且inputComplete；缺一点即UNKNOWN，不跳过缺口。财务首批可用于标量条件/排序，不把“日预热”解释成年报数量。只读取到期节点及本事件需要的阶段依赖，风险专用事件不强制读取选择数据。

`IMMUTABLE`要求证据区间的内容保留且不会被追溯覆盖；`VISIBLE_REVISIONS`还须独立可见时间列及版本列，并经外部核验证实全部修订保留、每次修订时间真实。SQL只读可见修订后由Evaluator选择。检查元数据存在不能证明真实源未覆盖历史；多Dataset/多批不构成分布式快照。计算后Java重新复核固定依赖、coverage及股票全集，发现变化拒绝结果。

## 算法与结果

阶段组合按退出优先，再选择、择时和仓位。选择对完整存续范围做市场/固定范围/条件/确定排序后使用显式候选数；相同评分按编码升序破并列。条件复用TRUE/FALSE/UNKNOWN和先AND再OR；UNKNOWN不默默缩小候选或触发交易；`2.0.1`先判断已到最长持有期的确定退出，该TRUE条件不受可选主动退出条件UNKNOWN阻断。未到最长持有期仍对UNKNOWN明确返回无有效决策，不将缺失必要来源伪装为可用。无入场许可保留实际持仓，显式退出不得在同事件买回。仓位支持EQUAL/SCORE/MARKET_CAP/FIXED；相对分配为仓位×依据/总依据，缺失、负值、零合计拒绝，末目标承接18位截断尾差。阶段最终检查声明的数量、单股比例、仓位、现金等硬约束，冲突不归一化修复。

完整内置算法按明确universe/decision-conditions等权生成目标；不注入阶段约束。综合按固定顺序运行到期子版本、隔离子状态、按预算相乘相加、合并重复证券，再应用父退出/禁止加仓及总体限制。乘积最多36位，小数向下保留18位、余数留现金，不突破子预算。父/子没有独立资金账户。

返回固定`schemaVersion,calculationVersion,executionId,planHash,eventId,versionId,logicalTime,status,configuration,evidence,state,diagnostics`。

| status | 配置/状态语义 |
| --- | --- |
| VALID | 已计算且目标不同于实际持仓；有合法配置与新隔离状态 |
| HOLD | 已计算但目标等于实际持仓时带配置与新状态；根事件未到期时configuration=null且状态不推进 |
| NO_DECISION | 输入UNKNOWN、缺预热/子结果或规则冲突；configuration/state均null，不能清仓或采用 |
| FAILED | 版本/身份/计划/能力/输出不合法；configuration/state均null，带诊断 |

configuration严格为`{weights:{完整股票代码:十进制文本},exposure,cashWeight,allCash}`；非负/有限/至多18位，证券总和≤1，exposure=证券和，cashWeight=1－exposure，allCash仅在exposure=0时为true。空目标须显式全现金，不能将null视为现金。evidence区分calculation、指标表达式值/预热点/inputFingerprint/子计划摘要、来源证据、完整资产数及实际状态修订；NO_DECISION保留已读指标证据。Java独立复核协议身份、数值、根状态和阶段硬约束。

正常计算状态以HTTP200传回；模型/摘要非法422，受控SQL不可用503，计算超时504，不返回连接信息。Python整次上限120s、单指标批次沿reader上限60s；Java部署的Feign读超时应覆盖整次计算与传输，较短超时会安全拒绝而不会生成决策。Java远程服务失败明确未生成决策。原发布版本和原字节查询不依赖Runner可用性。
