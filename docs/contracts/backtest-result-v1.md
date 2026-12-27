# B-06 原结果、标签及比较契约 v1

适用 D6/G5 [TASK-B-06-001](../development/tasks/B/TASK-B-06-001.md)。B持有结果读模型及用户注解；原计划、执行、H账务及分析身份沿[B任务](backtest-task-v1.md)、[B执行](backtest-execution-v1.md)、[B分析](backtest-analysis-v1.md)。仅个人profile，不构成多租户IAM证明。

## 身份与只读接口

根路径 `/api/v1/research/backtest-results`，沿ApiResponse/requestId及40001/40401/40901应用错误。查询无Runner、Python、市场、当前S主档或H同步依赖；不隐式形成分析或重跑。配置未执行及执行中尝试仍从原任务/执行入口查看。

| 方法 / 路径 | 行为 |
| --- | --- |
| GET 根 | 终结尝试列表，pageNo≥1，pageSize 1～100（默认1/20），created_at/id倒序；taskId、status（SUCCEEDED/FAILED/CANCELLED）、strategyId、versionId、label、automaticLabel精确AND筛选。标签按大小写精确匹配；不加载大闭包、日历和原分析正文 |
| GET `/{taskId}/{attemptId}` | 归属校验后组合原配置、终结尝试、原分析/NOT_FORMED、自动标签、独立annotation及分页事件路径；原H账户/收益和S实例引用保留。失败/取消事实及失败分析不等于成功绩效 |
| PUT `/{taskId}/{attemptId}/labels` | 严格`{revision,labels}`全量替换用户标签，禁止自动标签、配置或指标字段；返回当前annotation |
| POST `/compare` | 只读请求，严格`{results:[{taskId,attemptId,analysisId},...]}`；2～4个不同完整成功尝试，必须引用其已有原成功分析；跨task/attempt/analysis拒绝，无latest回退或新实验 |

配置快照包含固定版本及递归闭包的原填写/生效参数、模板/实现、环境、日历、规则及创建观测；执行逐事件依据沿原events分页，不把静态声明当整段数据通过。原绩效/交易及曲线仍可由原三重身份进入G4查询，标签不改这些记录。

## 自动与用户标签

自动标签只从不可变原配置派生：策略、版本身份、原日期区间、原基准及日级规则。automaticLabel可按展示的完整自动标签原文筛选，策略/版本另有精确筛选键，不从当前草稿、策略名称或A标的标签反推身份。

用户标签以task/attempt归属，V22 `research_backtest_result_annotation`存revision，`research_backtest_result_tag`存关系；与原任务/分析分表。0为未维护初始版本；最多20个不同标签，每个1～64个Unicode码点，NFC、无首尾空白/控制/格式字符，大小写及文字本身不自动改写。不提供A标的标签或通用标签主档副作用。

同一task行锁内校验终态、读取revision、替换全部关系及递增revision；并发旧版本写不同集合40901，同一目标集合重试返回当前集合而不增加版本。SQL中途失败整体回滚，无半集合/半版本。GET在同一事务快照读取revision和集合；页面保留标签草稿，冲突需重读原结果。

## 比较口径及清理边界

矩阵保留用户选择顺序和全部原ID/inputDigest，指标值、状态、null、原因和统计从原分析直接读取；不转浮点、不排序优化、不以0填不可用。逐列展示区间、原版本、原参数/模型、初始资金、固定基准、日级成交规则、绩效版本/规则、日净值点/收益样本数、基准共同日期及可用性差异。同维度相同不代表输入数据摘要相同；不同维度仅供有说明的并列观察，不宣称可无条件排名。

S原清理gate、H不可恢复绑定、事件/租约/pin/启用守卫保持。B的配置/运行中/失败/取消任务继续保护全部摘要；只有任务SUCCEEDED、存在同task的完整成功尝试及原成功分析、无非终态尝试时，B引用退出清理阻止项（引用行不删）。依据既有执行准入，成功任务不能创建新尝试；若未来新增成功后重跑/归档恢复入口，必须先重新设计清理gate协作。S清理制品正文后，原版本摘要/结果仍保留；无原代码不影响G5查询，不能据此重新执行已清理策略。

前端`/backtest-results`按`taskId/attemptId`重载详情，query.results保留最多4个原三重身份并重读矩阵；筛选草稿、列表分页、原详情、标签、事件和已选矩阵各自隔离，切换/卸载拒绝迟到响应。页面进入及刷新只读；新增结果仍须走原任务/显式分析入口。
