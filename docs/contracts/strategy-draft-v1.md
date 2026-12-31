# S-01身份与S-03草稿局部契约 v1

本契约记录 D3/G3 已实现的策略身份和原始草稿边界。固定模板定义由 [S-02契约](strategy-template-v1.md)拥有；发布与历史另见[版本契约](strategy-version-v1.md)；运行另见[Runner契约](strategy-runner-v1.md)。

## 身份和草稿

`research_strategy`保存稳定策略编码、名称、说明、风格/方法标签、ACTIVE/INACTIVE状态及阶段/完整模式；`research_strategy_draft`保存唯一可编辑草稿、修订号、缺失诊断和模板/实现固定引用视图。身份与草稿由research持有，不依赖P/H/B或Runner。

阶段模式草稿为`{mode:"STAGE",stages:{SELECTION:{templateCode,version,values},TIMING:{...},POSITION:{...},EXIT_RISK:{...}},events:{DECISION:{unit:"TRADING_DAY",interval:1},EXIT_RISK:{unit:"TRADING_DAY",interval:1}}}`，四键必须齐全；待选择槽位为显式null，已选择引用必须固定指向匹配阶段的已登记模板版本。完整模式为`{mode:"COMPLETE",template:{templateCode,version,values},events:{...}}`，template可为null表示待选择；已选择时只接受COMPLETE模板，不拆成四阶段。事件只能是模板声明允许项，周期为有界交易日整数，不表达实际执行安排。版本不得使用latest。模板定义只读，values保留用户原填写值；缺失默认不被补写。

## HTTP

根路径`/api/v1/research/strategies`沿用ApiResponse/PageResult及既有JSON序列化：POST创建，GET按keyword/status/mode/styleTag/methodTag分页（每页最多100条），GET`/{id}`读取原草稿，PUT`/{id}`编辑并必须提交`expectedRevision`，POST`/{id}/copies`复制到新编码，POST`/{id}/status`启停。创建（含复制）默认INACTIVE、revision为0；普通编辑不可改变创建时模式，每次成功编辑加1；过期修订在远程复查前拒绝，提交时锁定策略及固定模板/实现/制品引用再次确认。冲突返回40901。复制新身份并保留原始草稿值，不复制运行、发布版本或账户事实。停用不删除草稿。

服务端对已选择引用显式复查固定模板实现并校验模式互斥、四阶段键齐全、固定模板身份/阶段/完整类型及当前REFERENCEABLE状态；已填写字段按S-04声明规则复用标量/枚举/列表/对象、精确十进制和范围校验，并检查适用的阶段跨参数关系。混合条件仅保留AND/OR结构，不求值。缺少模板选择或必填项返回诊断并允许保存；null槽位无引用快照，不发起模板检查，不使用空编码替代。发布仍要求全部模板/参数/周期完整且主档ACTIVE；不推导/写入默认值，0、false、空字符串和空数组保留为显式值。模板字段未知、值类型非法及不可用引用拒绝保存。

个人受信research边界沿用现有配置，不新增全局身份认证。列表已支持分页，pageNo从1开始，pageSize为1～100。G4发布、历史管理、默认值生效冻结、指标可信来源及综合子版本闭包见[版本契约](strategy-version-v1.md)。当前引用可检查不表示特定环境或历史时点可运行。

普通PUT不接受模式变更；历史恢复由VersionService读取原固定raw后调用受信restoreDraft入口，可恢复旧跨模式历史并沿用修订/制品保护。HTTP无绕过开关。页面创建与详情分离，递归参数默认展开但缺省只作提示；0/false/空字符串/空集合不与缺失混同。入口和本次证据见[TASK-OPT-003](../development/tasks/optimization/TASK-OPT-003.md#verification)。
