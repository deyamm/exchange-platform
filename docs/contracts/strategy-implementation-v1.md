# S-04 内置实现及制品契约 v1

适用 TASK-S-04-001 / D3 G1、TASK-S-02-001 / G2及TASK-S-05-001 / D4 G1兼容扩展。Java research拥有元数据、版本、制品原字节和检查记录；Python检查只静态解析，不写业务表、不导入或执行制品文本，受信运行单独沿[Runner协议](strategy-runner-v1.md)。个人受信部署边界沿现有research，不扩展为共享部署IAM。

## 身份与保留

稳定`implementationCode`为小写字母开头的1～64位`[a-z0-9-]`编码，`version`为明确的三段非负整数（各1～4位）。来源仅`BUILTIN`，服务端受信目录选择，客户端不得传路径、入口、声明、摘要或信任标记。`builtin-selection@1.0.0`提供标的选择配置声明及实际参数检查代码；尚无投资运行算法，不可标可执行。

Python部署目录`app/strategy_builtins`随工程管理，每个版本有独立文件；显式目录映射避免拼接客户端路径。Java登记时复核返回身份、SHA-256与原字节、静态声明和检查结果，同一事务写`research_strategy_implementation`稳定身份、`research_strategy_artifact`独立字节和`research_strategy_implementation_version`原定义。SHA-256只作内容身份/完整性校验。相同版本相同字节幂等返回，同版本异字节冲突；升级只增加版本，类型/阶段归属不得改变。制品表无产品修改/清理/下载入口。服务升级或Python目录移除不删除SQL原字节；查询原定义不需要Python在线，不自动换最新版。

## 声明

UTF-8单文件JSON制品束，最多128KiB；顶层为`declaration`固定声明与`configurationChecker`真实Python配置检查源码；D4兼容可选`execution`，保存固定算法全文和运行源码身份，形状/准入见[Runner协议](strategy-runner-v1.md)。两侧从同一JSON原字节读取并比较声明，拒绝重复JSON键；源码仅AST语法检查，绝不导入或调用其中函数。固定字段：`schemaVersion=1`、`implementationCode`、`version`、`name`、`source=BUILTIN`、`kind=STAGE|COMPLETE`、`stage`、`protocolVersion`、`parameters`、`environments`、`events`、`assetTypes`、`dataDependencies`、`runtimeDependencies`、`inputContract`、`outputContract`、`validator`。未知字段拒绝。

阶段型`stage`唯一，枚举`SELECTION/TIMING/POSITION/EXIT_RISK`；完整型必须null，不伪造四阶段。环境`INDEPENDENT_PORTFOLIO/DAILY_ACCOUNT/HISTORICAL_BACKTEST`；事件`DECISION/EXIT_RISK`；资产复用`STOCK/INDEX`枚举语义（指数声明不代表可交易）。当前配置协议`strategy-declaration-v1`。输入/输出为受控逻辑契约名，运行接线另属D4。G2受控`validator`为selection-config-v2、timing-config-v1、position-config-v1、exit-risk-config-v1、complete-config-v1或composite-config-v1，须按阶段/完整实现身份匹配；历史selection-config-v1仅兼容阶段型SELECTION声明及原制品，不接受任意模块/函数入口。G2固定模板消费见[模板契约](strategy-template-v1.md)。

参数采用递归固定结构：`code,name,type,required,missingPolicy`必填，`description,defaultValue,options,min,max,minLength,maxLength,items,fields,dependsOn`按类型可选。类型`STRING/INTEGER/DECIMAL/BOOLEAN/ENUM/LIST/OBJECT`；DECIMAL及其边界为有限规范十进制字符串，INTEGER为JSON整数（安全整数范围）；不接受bool充当整数。`DEFAULT`必须有同类型且满足约束的默认值；`REJECT/OMIT`不得带默认值，必填不得OMIT。null、0、false、空串/空集合与缺失有区别。枚举为非空且无重复的字符串选项；列表须items，OBJECT须fields且拒绝未知键；结构深度≤8、每层参数≤64。依赖为同层已声明参数编码、禁止自身/重复/循环依赖；被依赖参数存在才允许填写，默认值亦须满足。min/max仅数值，minLength/maxLength仅字符串/列表且有序，其他类型带不适用字段拒绝。

运行依赖为`{name,version}`的精确版本列表，受控名称目前仅`python`、`pydantic`；数据依赖为`{code,required,capability}`，当前逻辑代码`market-assets/metric-series/historical-members`，能力`CURRENT/POINT_IN_TIME`。未知依赖拒绝。数据依赖只作声明，不证明历史水位或数据覆盖；实时环境探测归D4，不以本组检查宣称历史可运行。

## HTTP

外部前缀`/api/v1/research/strategy-implementations`，复用ApiResponse，code=0成功；错误40001输入、40401未知固定版本、40901同版本冲突、50201检查服务/协议响应异常。所有时间为Asia/Shanghai无偏移本地时间。

| 方法 / 路径 | 输入与行为 |
| --- | --- |
| GET `/builtins` | 只读部署目录可选身份/版本，不自动登记 |
| POST 根路径 | 唯一字段`implementationCode,version`；从受信目录检查并登记；失败诊断保存检查记录，不产生半条版本 |
| GET 根路径 | `keyword,kind,stage,source,pageNo=1,pageSize=20`；页长1～100，按编码升序/版本创建时间降序/id降序，records为固定版本摘要；未知筛选拒绝 |
| GET `/{code}/versions/{version}` | 原定义、固定摘要、登记检查、最近检查、制品本地完整性；无Python调用，无隐式补齐/重算 |
| POST `/{code}/versions/{version}/checks` | 无body；从SQL原字节核对并经Python检查声明/精确运行依赖；保存新检查记录，不改固定定义或原检查；Python离线仍可原读 |

内部DataServiceClient前缀`/api/v1/research/strategy-implementations`：GET `/builtins`、POST `/inspect`。请求`schemaVersion=1,implementationCode,version`，可选`artifactBase64,expectedDigest`必须同时提供，仅Java原字节复核使用；缺失时仅显式受信目录查找。响应固定`schemaVersion,checkerVersion,implementationCode,version,digest,artifactBase64,declaration,declarationStatus,artifactStatus,dependencyStatus,diagnostics`。Java重新核对身份/内容/定义/协议，不能信任Python给定PASSED。外部不暴露Base64字节或物理路径。

状态分开：登记事实`REGISTERED`；声明`PASSED/FAILED/NOT_CHECKED`；制品`PRESENT/MISSING/DIGEST_MISMATCH`；运行依赖`SATISFIED/MISSING/INCOMPATIBLE/NOT_CHECKED`；运行能力恒`NOT_INTEGRATED`。检查失败也可保留有效固定定义，但不能作为可引用检查通过版本；初次登记需声明PASSED、制品PRESENT、依赖SATISFIED。诊断为`{code,path,message}`，标识具体声明字段；缺制品/内容不符不丢历史元数据。服务失败与响应错配诊断不含主机路径、凭据或原异常。检查记录只新增，查询展示最近记录，不把旧检查当实时运行保证。

S-02消费固定code/version/digest并复查可用性，S-03固定传递闭包；D4/G1新增六种2.0.0实现及模板，静态检查仍不承诺可运行，执行按事件/覆盖/实际状态另行准入。旧声明字节不自动配算法；D5额外来源/清理仍后置。

最近检查限定相同原摘要或明确服务失败（无摘要），其他候选字节的失败仍保留审计记录，不冒充原版本最近的成功检查。
