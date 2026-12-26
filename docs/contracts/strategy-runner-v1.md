# S-05 统一计算协议 v1

适用[TASK-S-05-001](../development/tasks/S/TASK-S-05-001.md)的D4/G1受信内置计算及[TASK-S-05-003](../development/tasks/S/TASK-S-05-003.md#implementation)的D5/G3兼容扩展。Java research拥有固定版本准入、计划及响应复核；Python拥有受控读取和算法。计算不写实例、事件、决策或P/H资产表；持久事件及原决策提交沿既有运行协议。个人部署沿既有服务信任边界，摘要不是身份认证，不能向公网开放内部计划接口。

## 入口与固定执行身份

Java内部服务`StrategyRunnerService.evaluate(strategyId, version, event, investmentState, priorState)`读取S-03原发布版本，不接收策略参数覆盖。没有对应Java产品Controller。`DataServiceClient.evaluateStrategy`调用Python内部`POST /api/v1/research/strategy-runner/evaluate`，直接返回`StrategyRunnerResult`，不包外部ApiResponse。DTO与Python严格模型分别位于`data-service-client/.../dto/StrategyRunner{Plan,Result}.java`及`app/schemas/strategy_runner.py`。

四阶段及完整/综合首批六种执行实现/模板为`2.0.0`，D4/G5修复新增六种`2.0.1`，D5/G3新增六种`2.1.0`，FIX-002再显式新增六种`2.1.1`。当前部署分别准入匹配的2.0.1旧构建和2.1.1事件构建，分派规则见末节；`2.0.0`及旧声明版本的字节、默认值和发布引用保持原义，不静默绑定新算法。原版本检查/原运行回看仍成立，重新执行不支持的构建明确拒绝；协议不装载历史任意构建。执行制品在既有`declaration/configurationChecker`之外增加：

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

<a id="d5-custom"></a>
## D5/G3 固定自定义事件执行

同一evaluate入口、DTO及事件提交协议按固定闭包分派：纯旧内置闭包仍调用原`StrategyRunner`；任一声明为`isolated-python-v1`或版本为2.1.0/2.1.1时调用`StrategyCustomRunner`并要求两端专用能力。当前新闭包的所有BUILTIN阶段/父子实现必须显式引用2.1.1；混入2.0.1或旧2.1.0时返回`EXECUTION_BUILD_2_1_1_REQUIRED`，不自动迁移固定引用。纯旧2.0.1闭包仍走原Runner；旧2.1.0可静态检查、登记、按原ID读取定义/快照/结果，但当前部署不再执行其原构建。六个2.1.1制品由`data-server/tools/build_strategy_runner_v2_1_1.py`重复生成，绑定新协调器、worker、SDK、sandbox、guardian和candidate源码身份；原2.0.x/2.1.0制品、旧模板条目和原计算源码不改写。旧2.1.0构建工具不用于本次构建，禁止用新运行源码重建覆盖其原字节。固定构建不匹配时拒绝，不自动升级发布引用。

Java部署须显式设置`strategy.runner.custom-enabled=true`及有效`strategy.check.key`；Python须同时配置`STRATEGY_RUNNER_CUSTOM_ENABLED=true`、既有`STRATEGY_CHECK_ENABLED=true`和相同的`STRATEGY_CHECK_KEY`。新构建调用以服务端配置发送`X-Strategy-Check-Key`，不要求后台事件冒充上传用户。缺省关闭；旧内置调用保留。HTTP计划上限12MiB，原JSON拒绝重复键、非有限数及非整数schemaVersion。开启配置不等于独立安全验收或生产部署授权。

后台`StrategyVersionService.checkRuntime`复查SQL固定实现/模板、原字节摘要、完整声明和A/M依赖；用户显式检查、草稿和发布仍沿G2逐次授权/隔离检查。Python对每个自定义原字节再次核对摘要、完整声明、精确Python依赖及发布生效参数；事件中的加载、`validate_parameters`、首次`initialize`和`on_event`都通过G1 `run_candidate(operation=event)`及原OS边界，主进程不导入上传源码。每个事件重新比较隔离侧返回的完整声明，漂移拒绝。

| 事件输入/状态 | 固定语义 |
| --- | --- |
| context | `sample=false`、Asia/Shanghai逻辑时点、所属阶段事件、环境、原instance/version/event/attempt/path/stage、完整存续资产范围及实际只读investmentState；普通事件到期的风控阶段收到`event=EXIT_RISK` |
| priorState | `nodes[path].custom[stage]`中的JSON对象；首次为null并initialize，其后复用原对象；父子路径/阶段/实例/attempt隔离，失败不提交新状态 |
| SDK数据 | 仅支持固定`dataDependencies=[{code:market-assets,capability:CURRENT}]`或空声明。真实数据来自本次已核验A发布股票全集，字段仅`exchangeCode,currencyCode,listDate,delistDate`；`SDK.read`只接受授权资产、已有字段、精确逻辑时点，最多64次读取 |
| 不支持的依赖 | 未声明数据不可读；其他数据code/capability明确拒绝，无任意SQL、路径、网络或动态依赖安装。G1的两条close样例不进入正式事件，尚无自定义SDK行情/财务通用读取适配 |

阶段组合支持四个阶段分别自定义及混用固定内置；退出先执行、退出证券本事件不得买回，禁止入场不增加持仓。自定义输出按各阶段契约检查，内置阶段的参数词汇和硬约束继续复核；自定义同名参数不产生指标读取、停牌读取或综合子策略权限。完整型仅按基础权重/现金/范围契约复核，不注入阶段约束。综合父实现为固定内置，递归执行自定义子版本并复用原预算合并及状态路径。

wire计划含固定源码供受限计算，planHash仍覆盖原wire；S运行记录保留的plan去掉自定义`artifactBase64`，保留摘要/声明/原参数及原wire摘要，不能据此重算wire摘要。该记录是原证据视图，重放须沿原固定SQL字节重新准入；原源码唯一持久归属仍为S-04制品。结果/诊断有界，授权密钥不入计划或结果。

HTTP断开/整次超时设置取消信号，等待既有guardian回收活动执行单元；正式提交仍复用D4 token/租约/世代/实际状态复核和短事务，取消、过期、迟到、SQL回滚不产生新原决策/状态或H资产。H在本域独立采用及成交，下一事件重读实际状态。真实隔离SQL/HTTP/浏览器及正式Runner真实断开/120秒回收的独立证据见[REV-007](../development/tasks/integration/TASK-REV-007.md#verification)；不推导live或全历史来源、D6/D7、清理保护及整个D5完成。

FIX-002增加正式事件内部profile `bwrap-event-v1`，仅由受信协调器以函数关键字选择；候选请求或源码不能通过payload字段提升限额。一次隔离调用的**完整UTF-8 JSON信封**（声明、参数、context及阶段额外输入、实际持仓、priorState、声明主档）合计最多 **8388608字节（8MiB）**，流式编码累计并在启动前拒绝超限，错误为`CUSTOM_EXECUTION_INPUT_LIMIT`，无新状态/配置。不是单独为各部分分配8MiB，也不裁剪股票全集/实际持仓。外层Runner HTTP仍为12MiB，资产/持仓仍各最多10000；计数合法不豁免聚合字节上限。超出容量须显式失败，不能包装为HOLD/无决策或归一化输入。

G1 `bwrap-check-v1`保持完整内部输入196608字节（192KiB）；两类共享source 131072字节、双输出合计65536字节、CPU 2秒、RLIMIT_AS 268435456字节、墙钟5秒、FD 32、进程1、临时写入0、跨ASGI并发1及既有guardian/watchdog/取消回收。worker在读取解析JSON之前安装相同rlimit/seccomp；扩大事件传输不扩大执行内存/CPU/输出。观测中的environment.profile/limits反映实际所选profile，源码/解释器/OS工具摘要仍保留。

预算验证覆盖10000股票主档与10000实际持仓同时存在、18位权重、128字符数量/成本、最大声明字符串参数及有界非ASCII旧状态；8MiB临界输入在原OS资源内可执行。原REV-007失败及修复前重现保留；本次开发自检/真实链证据主存[TASK-FIX-002](../development/tasks/S/TASK-FIX-002.md#verification)。[TASK-REV-008](../development/tasks/integration/TASK-REV-008.md#verdict)已独立复验容量、固定身份/旧构建、资源/回收及真实H链PASSED并关闭ISSUE-027；原REV-007历史FAILED保留，G4/G5及整个模块/D5不随明示G3范围通过完成。
