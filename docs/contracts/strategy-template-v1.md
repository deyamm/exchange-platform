# S-02 固定内置模板局部契约 v1

依据投资需求V1.0 §10.2.1.2及概要V1.0 §6.5；本次D3/G2，证据见[TASK-S-02-001](../development/tasks/S/TASK-S-02-001.md)。沿用[S-04声明/制品协议](strategy-implementation-v1.md)，不替代G3草稿、G4发布或D4运行契约。

## 所属与固定身份

Java research拥有`research_strategy_template`稳定身份和`research_strategy_template_version`不可变快照（V10）。编码、类型、唯一所属阶段及BUILTIN来源为身份属性；名称、说明、参数、能力及实现code/version/digest存版本快照。STAGE只有SELECTION/TIMING/POSITION/EXIT_RISK之一；COMPLETE的stage为null，不复制四阶段配置。Python仍只检查受信声明/参数，不写Java模板表。

服务端目录`strategy_templates/builtin-v1.json`有六种模板身份：四阶段各一个，另有完整型及综合完整型；保留原1.0.0定义，D4/G1各增2.0.0执行版本，共十二个候选版本。模板固定S-04的明确实现版本及SHA-256；SELECTION消费新增`builtin-selection@1.1.0`，原G1 `1.0.0`字节不改，其余旧实现为各自`1.0.0`；新模板固定各自2.0.0执行实现。新择时版本增加固定`market-reference`（STOCK/INDEX和完整编码），有市场条件时运行必须提供。目录仅是登记候选，未登记的候选不在已登记查询中冒充可用版本。

## 产品HTTP

共同根路径`/api/v1/research/strategy-templates`，Java沿用ApiResponse和PageResult（records）。

| 方法/相对路径 | 语义 |
| --- | --- |
| GET `/builtins` | 返回受信候选`[{templateCode,version}]`，不登记或远程检查 |
| POST `/` | 仅接受`{templateCode:string,version:string}`；拒绝额外字段、客户端定义、路径、摘要及实现引用 |
| GET `/` | keyword（名称/编码）、kind、stage、source=BUILTIN、capability、pageNo/pageSize；页号≥1，页长1～100，关键词≤100字符 |
| GET `/{code}/versions/{version}` | 读取原固定快照，不调用Python，不用当前目录重建 |
| POST `/{code}/versions/{version}/checks` | 显式通过S-04复查SQL原字节及运行依赖，更新观测，不改模板快照 |

编码为小写字母开头的`[a-z][a-z0-9-]{0,63}`，版本必须为三段固定数字，拒绝latest。capability为资产STOCK/INDEX、环境INDEPENDENT_PORTFOLIO/DAILY_ACCOUNT/HISTORICAL_BACKTEST或事件DECISION/EXIT_RISK之一；SQL使用固定JSON路径和绑定值。按templateCode升序、createdAt/id降序稳定分页，不暗中合并历史版本。

返回`StrategyTemplateView`包含身份/名称/说明/类型/阶段/来源、parameters、capabilities、implementationCode/implementationVersion/implementationDigest、availability、diagnostic、createdAt。createdAt为Asia/Shanghai本地微秒时间；DECIMAL边界和实际精确小数始终用十进制文本，0/false/空串/空集合与未填写分别处理。

## 登记、幂等与事务

先要求S-04固定版本已登记，再在事务外显式检查其SQL原字节。必须通过PRESENT/PASSED/SATISFIED，并与目录固定摘要、类型/阶段、完整参数和能力逐项一致；缺实现、缺/损坏字节、响应错配、协议/依赖不兼容和超时均拒绝新增引用。

短事务先锁模板主档，再锁固定实现版本复核摘要，最后插入模板快照。`(template_code,version)`唯一键兜底并发；相同身份同内容幂等，原id/时间/快照保持；同版本不同名称/定义/能力/实现拒绝40901；同身份变类型或阶段也拒绝。新增主档和版本同事务，SQL失败全部回滚。S-04检查观测在本事务外只增保存，失败时保留诊断，不冒称跨服务回滚。

模板登记不会自动登记缺失S-04实现；在策略实现页先登记精确实现版本。工程维护新增目录版本，不提供用户编辑/上传/删除模板入口；同一实现允许被多个模板身份或版本引用。定义、算法或能力变化须另建模板版本；实现字节变化另建实现版本，不覆盖旧制品。

## 参数与可用性边界

沿用S-04递归定义、缺省、同层依赖、严格类型/范围规则，新增受控校验协议selection-config-v2、timing-config-v1、position-config-v1、exit-risk-config-v1、complete-config-v1、composite-config-v1。历史selection-config-v1继续支持旧声明，不改变旧制品验证预期。每份新制品保存自包含固定参数检查源码及其声明；静态检查只AST解析，产品链不import/exec制品。工程内`strategy_parameters.py`为同语义受控检查入口；未开放任意执行API。

通用阶段保存多条件、范围/排行、仓位/分配及退出/比例/集中度等固定结构；条件保存AND/OR连接，发布固定已确认的先AND再OR语义，依据[确认决定](../decisions/2026-12-24-condition-precedence.md)。综合参数声明固定子策略版本、预算、事件顺序及预算加权合并规则；G2只校验结构、精确预算及基本引用格式，实际子版本存在/无环/环境和发布闭包归G4，不创建子实例或执行合并。

REFERENCEABLE只表示固定字节完整且最近S-04观测通过；UNAVAILABLE仍返回原定义、原引用和诊断。GET不自动复查，新增引用必须显式复查；历史成功不是实时运行保证。缺/损坏字节、实现被移除或最近检查失败时不自动修复或替换成最新版。模板可引用不等于运行就绪；D4/G1受信计算沿[Runner协议](strategy-runner-v1.md)，指定时点覆盖/实际状态单独检查。共享部署IAM、自定义代码隔离和全历史覆盖未据此验收。

错误沿用40001（输入/定义/引用不合法或不可用）、40401（固定候选/版本/实现不存在）、40901（身份/同版本冲突）；检查服务错误记录在S-04诊断。个人受信部署边界沿既有research，无新增全局认证机制。
