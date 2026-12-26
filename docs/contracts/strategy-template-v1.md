# S-02 固定内置模板局部契约 v1

依据投资需求V1.0 §10.2.1.2及概要V1.0 §6.5；本次D3/G2，证据见[TASK-S-02-001](../development/tasks/S/TASK-S-02-001.md)。沿用[S-04声明/制品协议](strategy-implementation-v1.md)，不替代G3草稿、G4发布或D4运行契约。

## 所属与固定身份

Java research拥有`research_strategy_template`稳定身份和`research_strategy_template_version`不可变快照（V10）。编码、类型、唯一所属阶段及BUILTIN来源为身份属性；名称、说明、参数、能力及实现code/version/digest存版本快照。STAGE只有SELECTION/TIMING/POSITION/EXIT_RISK之一；COMPLETE的stage为null，不复制四阶段配置。Python仍只检查受信声明/参数，不写Java模板表。

服务端目录`strategy_templates/builtin-v1.json`有六种模板身份：四阶段各一个，另有完整型及综合完整型；保留原1.0.0定义，D4/G1各增2.0.0、D4/G5各增2.0.1、D5/G3各增2.1.0、FIX-002各增2.1.1，当前共三十个候选版本。模板固定S-04的明确实现版本及SHA-256；SELECTION消费新增`builtin-selection@1.1.0`，原G1 `1.0.0`字节不改，其余旧实现为各自`1.0.0`；各版本模板固定各自对应执行实现；2.1.1显式使用新事件构建，旧2.1.0保持原字节/摘要和原读、当前重执行明确拒绝，详见[Runner准入](strategy-runner-v1.md#d5-custom)。新择时版本增加固定`market-reference`（STOCK/INDEX和完整编码），有市场条件时运行必须提供。目录仅是登记候选，未登记的候选不在已登记查询中冒充可用版本。

## 产品HTTP

共同根路径`/api/v1/research/strategy-templates`，Java沿用ApiResponse和PageResult（records）。

| 方法/相对路径 | 语义 |
| --- | --- |
| GET `/builtins` | 返回受信候选`[{templateCode,version}]`，不登记或远程检查 |
| POST `/` | 仅接受`{templateCode:string,version:string}`；拒绝额外字段、客户端定义、路径、摘要及实现引用 |
| GET `/` | keyword（名称/编码）、kind、stage、source=BUILTIN\|UPLOAD\|DEVELOPMENT、capability、pageNo/pageSize；页号≥1，页长1～100，关键词≤100字符 |
| GET `/{code}/versions/{version}` | 读取原固定快照，不调用Python，不用当前目录重建 |
| POST `/{code}/versions/{version}/checks` | 显式通过S-04复查SQL原字节及运行依赖，更新观测，不改模板快照 |

编码为小写字母开头的`[a-z][a-z0-9-]{0,63}`，版本必须为三段固定数字，拒绝latest。capability为资产STOCK/INDEX、环境INDEPENDENT_PORTFOLIO/DAILY_ACCOUNT/HISTORICAL_BACKTEST或事件DECISION/EXIT_RISK之一；SQL使用固定JSON路径和绑定值。按templateCode升序、createdAt/id降序稳定分页，不暗中合并历史版本。

返回`StrategyTemplateView`包含身份/名称/说明/类型/阶段/来源、parameters、capabilities、implementationCode/implementationVersion/implementationDigest、availability、diagnostic、createdAt。createdAt为Asia/Shanghai本地微秒时间；DECIMAL边界和实际精确小数始终用十进制文本，0/false/空串/空集合与未填写分别处理。

## 登记、幂等与事务

先要求S-04固定版本已登记，再在事务外显式检查其SQL原字节。必须通过PRESENT/PASSED/SATISFIED，并与目录固定摘要、类型/阶段、完整参数和能力逐项一致；缺实现、缺/损坏字节、响应错配、协议/依赖不兼容和超时均拒绝新增引用。

短事务先锁模板主档，再锁固定实现版本复核摘要，最后插入模板快照。`(template_code,version)`唯一键兜底并发；相同身份同内容幂等，原id/时间/快照保持；同版本不同名称/定义/能力/实现拒绝40901；同身份变类型或阶段也拒绝。新增主档和版本同事务，SQL失败全部回滚。S-04检查观测在本事务外只增保存，失败时保留诊断，不冒称跨服务回滚。

模板登记不会自动登记缺失S-04实现；在策略实现页先登记精确实现版本。BUILTIN由工程维护新增目录版本；自定义由下述统一接入生成，不提供任意模板定义编辑或删除入口；同一实现允许被多个模板身份或版本引用。定义、算法或能力变化须另建模板版本；实现字节变化另建实现版本，不覆盖旧制品。

## 参数与可用性边界

沿用S-04递归定义、缺省、同层依赖、严格类型/范围规则，新增受控校验协议selection-config-v2、timing-config-v1、position-config-v1、exit-risk-config-v1、complete-config-v1、composite-config-v1。历史selection-config-v1继续支持旧声明，不改变旧制品验证预期。每份新制品保存自包含固定参数检查源码及其声明；静态检查只AST解析，产品链不import/exec制品。工程内`strategy_parameters.py`为同语义受控检查入口；未开放任意执行API。

通用阶段保存多条件、范围/排行、仓位/分配及退出/比例/集中度等固定结构；条件保存AND/OR连接，发布固定已确认的先AND再OR语义，依据[确认决定](../decisions/2026-12-24-condition-precedence.md)。综合参数声明固定子策略版本、预算、事件顺序及预算加权合并规则；G2只校验结构、精确预算及基本引用格式，实际子版本存在/无环/环境和发布闭包归G4，不创建子实例或执行合并。

REFERENCEABLE只表示固定字节完整且最近S-04观测通过；UNAVAILABLE仍返回原定义、原引用和诊断。GET不自动复查，新增引用必须显式复查；历史成功不是实时运行保证。缺/损坏字节、实现被移除或最近检查失败时不自动修复或替换成最新版。模板可引用不等于运行就绪；D4/G1受信计算沿[Runner协议](strategy-runner-v1.md)，指定时点覆盖/实际状态单独检查。共享部署IAM、自定义代码隔离和全历史覆盖未据此验收。

错误沿用40001（输入/定义/引用不合法或不可用）、40401（固定候选/版本/实现不存在）、40901（身份/同版本冲突）；检查服务错误记录在S-04诊断。个人受信部署边界沿既有research，无新增全局认证机制。

## D5/G2 三来源兼容接入

[统一接入](strategy-implementation-v1.md#d5-custom)在同一本地事务创建S-04固定实现及S-02模板，不开放客户端自报模板参数/能力/实现摘要。模板code/version/说明是命名元数据，其余全部从通过检查的固定声明生成；来源跟随服务器受控入口`UPLOAD|DEVELOPMENT`，不能把原源码`CANDIDATE`当可信来源。阶段/完整型及唯一stage规则不变，四阶段和完整型均支持。

既有模板service的原登记/页面/列表/固定查询直接兼容三来源。模板source、参数、能力和实现code/version/digest均为不可变快照；同一实现可以从统一接入生成多个模板身份/版本。主档保持来源/类型/阶段；同模板版本异内容拒绝40901，失败不留半条实现/模板。查询不执行源码；可用性仍沿PRESENT/PASSED/SATISFIED的最近观测，不证明相应固定版本在指定时点可运行。

自定义复查与S-03新引用使用专用受限操作授权，原定义读取不要求Python在线。页面显示实际来源及来源筛选、能力/参数/固定引用；具体策略从既有模板选择器引用原版本，不能在线编辑算法或改变参数定义。详细代码、真实集成及独立复核证据主存[TASK-S-04-003](../development/tasks/S/TASK-S-04-003.md)。
