# S-04 实现及制品契约 v1

适用 TASK-S-04-001 / D3 G1、TASK-S-02-001 / G2及TASK-S-05-001 / D4 G1兼容扩展。Java research拥有元数据、版本、制品原字节和检查记录；BUILTIN检查只静态解析，不写业务表、不导入或执行制品文本；D5/G2自定义源码按下节复用隔离检查，受信运行单独沿[Runner协议](strategy-runner-v1.md)。个人受信部署边界沿现有research，不扩展为共享部署IAM。

## 身份与保留

稳定`implementationCode`为小写字母开头的1～64位`[a-z0-9-]`编码，`version`为明确的三段非负整数（各1～4位）。BUILTIN路径来源固定为`BUILTIN`，服务端受信目录选择，客户端不得传路径、入口、声明、摘要或信任标记。`builtin-selection@1.0.0`提供标的选择配置声明及实际参数检查代码；尚无投资运行算法，不可标可执行。

Python部署目录`app/strategy_builtins`随工程管理，每个版本有独立文件；显式目录映射避免拼接客户端路径。Java登记时复核返回身份、SHA-256与原字节、静态声明和检查结果，同一事务写`research_strategy_implementation`稳定身份、`research_strategy_artifact`独立字节和`research_strategy_implementation_version`原定义。SHA-256只作内容身份/完整性校验。相同版本相同字节幂等返回，同版本异字节冲突；升级只增加版本，类型/阶段归属不得改变。制品内容不可覆盖；D5/G2新增受权原内容读取/下载，D5/G4清理沿下述确认/墓碑协议。服务升级或Python目录移除不删除SQL原字节；查询原定义不需要Python在线，不自动换最新版。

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

内部DataServiceClient前缀`/api/v1/research/strategy-implementations`：GET `/builtins`、POST `/inspect`。请求`schemaVersion=1,implementationCode,version`，可选`artifactBase64,expectedDigest`必须同时提供，仅Java原字节复核使用；缺失时仅显式受信目录查找。响应固定`schemaVersion,checkerVersion,implementationCode,version,digest,artifactBase64,declaration,declarationStatus,artifactStatus,dependencyStatus,diagnostics`。Java重新核对身份/内容/定义/协议，不能信任Python给定PASSED。普通目录/详情响应不暴露Base64字节或物理路径；受权原内容单独由content路径返回。

状态分开：登记事实`REGISTERED`；声明`PASSED/FAILED/NOT_CHECKED`；制品`PRESENT/MISSING/DIGEST_MISMATCH`；运行依赖`SATISFIED/MISSING/INCOMPATIBLE/NOT_CHECKED`；运行能力恒`NOT_INTEGRATED`。检查失败也可保留有效固定定义，但不能作为可引用检查通过版本；初次登记需声明PASSED、制品PRESENT、依赖SATISFIED。诊断为`{code,path,message}`，标识具体声明字段；缺制品/内容不符不丢历史元数据。服务失败与响应错配诊断不含主机路径、凭据或原异常。检查记录只新增，查询展示最近记录，不把旧检查当实时运行保证。

S-02消费固定code/version/digest并复查可用性，S-03固定传递闭包；D4/G1新增六种2.0.0实现及模板，后续2.0.1、D5/G3六种2.1.0及FIX-002六种2.1.1均为显式新固定版本。静态检查仍不承诺可运行，执行按事件/覆盖/实际状态另行准入。旧声明字节不自动配算法；D5/G2额外来源见下节，正式自定义Runner沿[构建及隔离契约](strategy-runner-v1.md#d5-custom)，清理归G4。

最近检查限定相同原摘要或明确服务失败（无摘要），其他候选字节的失败仍保留审计记录，不冒充原版本最近的成功检查。

<a id="d5-custom"></a>
## D5/G2 单文件上传与开发端登记

适用[TASK-S-04-003](../development/tasks/S/TASK-S-04-003.md)。`POST /uploads`及`POST /development-registrations`分别由服务器赋值`UPLOAD`、`DEVELOPMENT`来源；与旧BUILTIN分别解释格式，不修改旧JSON束或摘要。两条路径均先按既有`X-Strategy-Check-Key`授权和默认关闭策略，再读取最多196608字节请求；不新增全局IAM或生产启用。客户端JSON字段恰为：

```json
{
  "implementationCode": "custom-complete",
  "version": "1.0.0",
  "templateCode": "my-complete-template",
  "templateVersion": "1.0.0",
  "description": "固定模板说明",
  "fileName": "complete.py",
  "sourceBase64": "<原文件Base64>",
  "expectedDigest": "<原字节SHA-256>",
  "values": {}
}
```

文本字段严格按类型、身份和界限验证；文件名仅`[a-zA-Z0-9_-]{1,100}\.py`，只是客户端显示身份，不选择服务端路径。拒绝调用者自报source、路径、入口、模块、压缩包、多文件、依赖安装及借用checkId。拒绝`builtin-`实现命名空间、`template-builtin-`及当前内置模板目录稳定编码。JSON拒绝重复键/尾随文档，解析树前限制32层/10000 token；源码原字节1～131072字节，不转码、不重写声明。

受限检查复用[候选契约](strategy-custom-check-v1.md)，每次服务器发checkId，检查原摘要、身份、精确Python依赖、固定环境/SDK/限额、双端声明/参数/输出；失败只有source-free候选观测，没有可引用实现/模板。源码中的`source=CANDIDATE`保持原样，它只表示不受信检查声明，不决定登记来源。检查不证明收益、历史行情覆盖或正式运行就绪。

通过后单一本地事务先锁实现身份，再读取/复核本次检查观测（避免MySQL一致性快照早于锁导致并发误拒），复核摘要与原字节、声明和身份来源；保留实现/字节，再由S-02锁内固化模板。身份/模板版本同内容幂等，异内容/跨来源/改阶段40901；模板固化失败回滚新增实现、字节、主档和版本，事务外候选观测保留。SQL原字节和固定定义独立于Python部署；不新建通用制品服务或物理表。

成功`data={implementation,template}`，不直接创建具体策略。`registrationCheck.artifactFormat=PYTHON_SOURCE_V1`与旧`BUILTIN_BUNDLE_V1`区分；自定义登记检查保存checkId/环境/原摘要及用于后续显式复查的sampleValues，观测不保存运行输出/状态或授权密钥。自定义显式checks按SQL原源码和登记样例参数重新隔离检查，新增引用需本次操作授权。查询实现/模板固定定义不执行源码、不调用Python。

`GET /{code}/versions/{version}/content`验证同一专用授权，仅读SQL完整原字节；按来源下载`.py`或`.json`，`application/octet-stream`和`nosniff`，固定安全文件名。Python停止仍可读取；字节缺失/摘要不符明确拒绝，不自动恢复。前端使用文本转义查看及Blob下载，不渲染源码HTML，不持久化操作密钥。实现和模板列表接受三种source筛选；相应S-03校验/发布规则见[版本契约](strategy-version-v1.md#d5-custom)。

<a id="d5-cleanup"></a>
## D5 清理接口与互斥协议

迁移V18为制品摘要增加不可逆墓碑和清理审计。新增`POST /{code}/versions/{version}/cleanup-previews`及`cleanup-confirmations`：两者每次均要求既有专用`X-Strategy-Check-Key`，默认关闭；确认JSON严格为`{previewId,confirmed:true}`。预览最多有效5分钟，仅返回源代码无关的影响摘要与原身份，不泄露字节；确认必须匹配原实现身份、摘要及完整影响快照，事务内重新判定。重复已确认请求幂等，过期/影响变化/身份变化返回40901。

清理以SHA-256摘要为边界：所有共享实现映射的唯一SQL字节置空并写墓碑，原身份、声明、模板/策略发布快照、依赖、运行/决策/H反馈及审计保留。BUILTIN部署候选仍存在时拒绝；活动直接/传递策略、可恢复实例、有效H绑定、未决事件/租约、待采用或远程操作pin均拒绝。不可逆H失效后允许历史闭包原读，但实例不能恢复。墓碑之后不能登记/下载/复查/执行或从已缓存观测回填。

S本地引用写入先取得同一制品gate，再按既有身份/实例/环境锁序检查。gate内对H可能跨远程调用持有的实例/账户/绑定使用NOWAIT；忙返回40901 `HISTORICAL_STATE_BUSY`并回滚本次短事务，调用方按原固定身份重读修订后重试。H advance/adopt不取gate；清理事务只读取受gate保护的引用事实。远程执行在gate外，先以独立短事务提交摘要pin，明确完成/回收后才释放；未知传输结果保留pin，不能以超时猜测退出。

引用或活跃性无法完整判定时拒绝；影响读取最多10000条，超限不能按截断结果放行。后续新增引用必须参与同一创建/恢复/清理互斥后才能开放，其无对象不算当前已验收。G4实现与历史失败见[TASK-S-04-004](../development/tasks/S/TASK-S-04-004.md#handoff)，锁修复、真实删除/慢H竞态/原读和独立复核的当前证据见[TASK-INT-003](../development/tasks/integration/TASK-INT-003.md#verification)。适用个人受控部署/profile，不构成生产启用、多租户IAM或跨平台验收。

D6/G1兼容新增B固定任务引用：清理impact包含`backtestTasks`，按摘要查询任务直接/传递固定引用，非空以`BACKTESTTASKS`阻止清理。B配置与全部引用在同artifact gate短事务内原子保存，gate内无远程等待；可在以后启动/重试的任务持续保护，不能用S停用或短期pin替代。G5仅排除已有原成功分析、无活动尝试且不可重跑的成功B任务，不删除引用行、不豁免S/H其他守卫；详细条件见[B结果契约](backtest-result-v1.md#比较口径及清理边界)，创建事务仍见[B配置契约](backtest-task-v1.md#b持久引用与s清理)。

D7/G1兼容增加`impact.portfolios`，每项含`id/versionId/status/revision`；摘要扫描沿根/全部传递固定发布依赖，包含归档原记录，最多10000项。任一非ARCHIVED独立STRATEGY主档增加`RECOVERABLE_PORTFOLIO:<id>`阻止原因，S停用、无实例均不解除。创建经同gate内ACTIVE/保留复查和P引用原子提交；未发布删除/不可恢复归档取得gate→P行NOWAIT后释放本引用保护。其他P/S/H/B/pin/租约仍分别守卫，不能据单一归档放行。归档原关联/固定定义在真实清理后仍可原读，不恢复字节；运行期生命周期属G2。见[P主档](portfolio-master.md#d7-g1固定策略关联)及[TASK-P-01-002](../development/tasks/P/TASK-P-01-002.md#verification)。

D7/G2独立P运行归档补充：仅当S实例STOPPED、environment=INDEPENDENT_PORTFOLIO、永久P binding.instanceId以及原P的id/executionObjectId/environmentAttemptId/versionId全部匹配、P=STRATEGY/INDEPENDENT/ARCHIVED时，实例视为不可恢复历史。暂停/未归档始终阻止清理；P/根及传递引用释放不放宽H/B绑定、活跃策略/草稿、事件、运行/租约和pin守卫。真实运行→暂停保护→归档→实际清理→原状态/反馈读取见[TASK-P-03-002](../development/tasks/P/TASK-P-03-002.md#verification)。

D7/G3日常H补充：有效`research_daily_strategy_binding`（含尚未准入或暂停可恢复）及待执行方案继续保护固定根/传递制品；只有原scope精确匹配的已结束binding与STOPPED实例才解除本日常引用，其他守卫保持。绑定/更换及方式切换按gate→S→H，gate内H忙行NOWAIT返回`DAILY_STATE_BUSY`；方案/确认沿S→H且不取gate。真实更换、忙行/迟到、实际清理及离线原读见[H日常契约](h-daily-execution-v1.md)和[TASK-H-09-002](../development/tasks/H/TASK-H-09-002.md#verification)。
