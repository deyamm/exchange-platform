# S-03 固定发布与历史局部契约 v1

本契约承接[原草稿](strategy-draft-v1.md)、[固定模板](strategy-template-v1.md)及[受信实现](strategy-implementation-v1.md)，D3受信内置协议保持兼容；D5/G2自定义来源扩展见末节。S拥有策略版本和子版本引用；A拥有指标定义/单位/时间能力，M拥有Dataset/物理绑定。发布本身不产生运行、投资决策、成交或账本事实；D4/G1计算消费沿[Runner协议](strategy-runner-v1.md)。

## 发布与存储

`POST /api/v1/research/strategies/{id}/versions`严格接收`{version,expectedRevision}`。版本为明确三段数字；不接受latest、客户端快照、SQL或物理绑定。仅发布启用策略的已保存修订，未保存页面编辑不参与发布。未选择模板的null槽位明确拒绝；轻量创建默认停用，须显式启用后发布。

V12的`research_strategy_version`保存唯一`(strategy_id,version)`和不可变`snapshot_json`；`research_strategy_dependency`保存可查询的直接/传递子版本边。没有业务更新或删除版本接口。发布不覆盖草稿、不增加其修订；不同版本号可从同一已保存修订发布，同版本重试返回40901而不覆盖。

快照分开保存：`identity`为当时身份元数据，`raw`为原填写状态，`effective`为按固定声明递归解析的实际值；`templates`、`implementations`分别固定完整模板定义及实现声明/真实制品摘要；`metrics`保存A/M受信描述；`conditionGroups`为条件结构，`closure`为固定子版本闭包；另存资产/环境能力、事件周期及条件语义版本。

Java复用严格递归规则，Python受信服务使用SQL保留制品的原声明及固定validator协议复核默认/缺省和跨参数约束，两端结果必须相同。参数检查不exec制品中的源码，不读取行情；现有validator协议的语义变化必须另定版本。原值与默认值不互相覆盖，十进制全程使用文本/BigDecimal/Decimal，未知项、非法类型/结构/范围/枚举、必填或参数依赖缺失均拒绝。

## 可信依赖与一致性边界

A的`POST /api/v1/analytics/strategy-metrics/resolve`通过`StrategyMetricClient`接收有界逻辑编码列表；`StrategyMetricServiceImpl`复用`MetricCapabilityResolver`及`CollectionDatasetMetadataClient`读取真实M绑定，不跨域调用A-server内部实现。指标必须启用、数值类型、与来源资产一致且具备有效单位及时间映射。只读冻结定义，不执行指标求值。

M的`MetricDatasetExecutionView.definitionIdentity`为兼容新增字段，含类型定义编码/版本、映射编码、来源状态及不含凭据的端点/库身份摘要；现有物理字段、类型和时间事实一并冻结。密码、令牌和连接凭据不进入版本。来源停用拒绝新发布；指标/单位/字段/时轴/绑定/端点变化使旧依赖显式复查失效，不自动采用新配置。

发布先执行远程静态检查、双端完整参数检查和指标解析。提交事务锁定策略身份并复核revision/状态，按固定顺序锁定模板/实现/原字节摘要，复读A/M解析结果并与候选冻结视图比较，然后插入版本及全部依赖边；唯一冲突40901，多表失败整体回滚。

这是**本地原子提交＋远程只读乐观复核**，不是跨库分布式事务；固定当次观察到的完整描述，不保证A/M此后不变化、不提供全历史数据内容快照。依赖原义变化由显式复查报告。历史成员、披露覆盖、水位、预热及指定时点是否可读均不得从当前元数据推定；本版标记`historicalCoverage=UNVERIFIED`。

## 条件与综合策略

用户于2026-12-24确认混合条件先AND、再OR，适用[语义决定](../decisions/2026-12-24-condition-precedence.md)。版本固定`conditionSemantics=AND_BEFORE_OR_V1`；S参数connector连接前一项，编译时转成A上一条件的nextOperator。常量按A标准输出单位解释，比例`0.01`表示1%，不按展示倍率重复缩放；三态语义沿既有Evaluator。本组只冻结条件，不执行策略或重新求值历史。

综合模板保留原子引用顺序、精确预算和合并规则；子策略必须是已发布固定版本。检查存在、自引用、传递环、重复固定引用、预算合计大于0且不超过1，以及共同资产/环境能力。上限为32层、512个传递版本；身份级回指也拒绝，不通过旧版本绕过自引用。子模板/制品和原指标依赖须仍完整。股票投资引用指数指标不因此成为指数可交易能力；实例状态隔离和预算执行归D4。

## 历史API与页面

同一`/{id}/versions`根路径：

| 方法 / 路径 | 行为 |
| --- | --- |
| GET 根路径 | pageNo/pageSize分页，最多100条，读取原版本 |
| GET `/{version}` | 原快照详情，无A/M/Python调用；来源或制品失效仍可读 |
| GET `/compare?left=…&right=…` | 两份原快照的JSON指针差异，含原填写/生效值及定义依赖 |
| POST `/{version}/check?environment=…&asOf=…` | 显式复查原依赖、可选环境/本地ISO时点，返回当前观测，不修改版本 |
| POST `/{version}/draft` | `{expectedRevision}`，用服务端读取的历史raw恢复同身份草稿（含旧历史构建模式），沿G3修订/准入保护 |
| POST `/{version}/copies` | `{code,name}`，从历史身份描述/raw创建默认停用的新身份；不复制历史集合、运行或账户事实 |

停用不改历史。失效固定模板不能新建草稿/复制引用，但不影响原版本查看和比较。`dependenciesComplete`只表示此次原依赖复查通过，`environmentCompatible`只表示声明兼容；本依赖检查未证明执行就绪，仍返回`runnable=false`；Runner按固定执行制品、事件、指定时点覆盖及实际状态单独准入，不能把发布成功当可执行。

`StrategyPage`接入`StrategyHistory`：发布显式确认已保存对象/版本/修订，历史、比较及可用性观测与编辑草稿分开；历史建草稿须确认替换当前编辑。列表/动作各自有请求世代保护，迟到结果不能跨策略/分页覆盖；失败保留上次原版本。任务证据见[TASK-S-03-002](../development/tasks/S/TASK-S-03-002.md#verification)。

<a id="d5-custom"></a>
## D5/G2 自定义模板、实际参数及发布

S-03新增引用自定义固定模板时，先显式检查SQL原源码/登记样例，再按原参数声明执行通用递归规则。完整填写的草稿和发布的实际values都复用G1隔离检查：检查源码原摘要、声明及双端默认/缺省/精确值，再在同一OS边界运行用户业务校验及有界契约试验。必填未补齐的草稿保留缺口，不把缺口当完整通过；发布须完整且本次受限检查成功。远程执行在SQL短事务外，失败不写新策略/版本；所有自定义新引用、复查、复制/还原/发布需本次`X-Strategy-Check-Key`，密钥不进入原草稿/发布快照或浏览器持久存储。

发布直接冻结检查返回的固定CANDIDATE声明，可信登记来源保存在独立模板快照；原Python文件保持不变，不尝试把源码当JSON束解析，也不在Java或Python主进程导入。模板参数、实现摘要、原填写和生效值、新旧版本不变性、共同能力和事件规则继续成立。自定义参数名不自动进入内置解释器：`metric-code/basis-metric`、条件结构、`children`和`asset-type`只有BUILTIN相应契约才解释；自定义不能借同名参数发起A/M依赖解析或获得综合子版本权限。

GET原草稿、固定模板/实现、版本历史和比较不执行源码，Python不可用时仍可查询；显式复查报告不可用，不替换原依赖。D5/G3已实现固定自定义事件及综合受限递归分派，具体构建准入、后台checkRuntime、受限SDK实际支持字段及默认关闭门槛见[Runner](strategy-runner-v1.md#d5-custom)。发布成功仍不证明指定时点可运行；清理及历史保留归G4。

每次自定义实际参数检查还须与登记时原实现声明全文一致（包括环境、事件、资产类型、输入/输出及依赖），不能只比较参数定义；第二次加载声明漂移时拒绝保存/发布。
