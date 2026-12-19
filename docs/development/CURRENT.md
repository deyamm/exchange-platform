# 当前任务与窗口交接

更新日期：2026-12-19（Asia/Shanghai）。唯一当前指针；管理规则见[INDEX](INDEX.md)。

## 1. 当前状态

| 字段 | 内容 |
|---|---|
| 阶段位置 | D1-G1研究主档、D1-G2当前候选范围与静态约束已交付；D0/D1均未判全阶段完成 |
| 当前活动开发 / 执行任务 | 无；本次授权任务已收尾 |
| 上一完成任务 | [TASK-P-02-001：D1-G2，P-02候选范围与静态约束](tasks/P/TASK-P-02-001.md) / MODULE / DONE；编号沿用用户指定，功能归属P-02 |
| 有效阶段规划 | [D1功能组及集成安排](plans/D1.md)；原规划日期/基线保留，当前实际状态见本文件、STATUS及任务 |
| 模块结论 | P-01、P-02整体均PARTIAL；P-03等仍NOT_STARTED，不以本任务完成代表模块或阶段完成 |
| 下一建议 | [TASK-P-03-001：D1-G3首用权重与硬约束计算](tasks/P/TASK-P-03-001.md) / PLANNED；只建档，未启动、未授权实施 |

## 2. 实际交付与验证

本次先完成project-start和TASK建档，再执行task-development、必要测试/自检及task-closeout。实现股票/现金资产配置、全市场/交易所/手工/指数/申万一级行业/关注分组候选、多来源联合去重及逐来源实际成员、指定股票排除、目标比例/区间、单股票/行业上限、数量及最低现金静态校验；前端由`/portfolio`主档列表进入资产配置。

research拥有当前配置及保存时范围证据，GET读取原证据不重算；PUT重新解析后以主档行锁/世代复核和独立配置revision/CAS原子保存。停用保留可读，现金独立模式不依赖S/H或发布股票。直接复用CAP-01/02，CAP-03新增严格api/client与Python实际行业层级读取；保持旧A范围/成分接口行为，无analytics-server依赖或跨库访问。入口及规则见[P-02知识](../knowledge/modules/P/P-02.md)、[契约](../contracts/portfolio-asset-allocation.md)。

本任务范围内：独立验证PASSED、真实集成PASSED、业务场景自验PASSED。Java36项、前端状态11项、Python新旧接口9项、隔离真实集成16项（含原主档及本任务两个真实浏览器场景）无跳过通过；前端build、旧指数选择器浏览器1项、提醒逻辑13项通过。完整场景覆盖来源SQL/发布HTTP/跨页/无效引用、静态冲突及失败保留、并发首次保存/编辑、停用与重启/清缓存原证据保留、全现金及页面操作。早期准备/代码/协议失败和最终修复通过分别记录于[验收证据](../acceptance/TASK-P-02-001.md)，不隐藏失败。

没有独立task-review，全D1最终独立验收仍后续串行执行；本次没有权重算法、指标复杂准入、评分/市值输入、不可变配置/目标版本、目标/实际持仓或交易。当前范围证据不冒充历史有效性；生产采集发布闭环、市场覆盖、全登录/layout、多用户权限和容量未由本任务证明。

## 3. 剩余工作与下一项

本任务无剩余阻塞。P-02尚缺D1-G6指标准入及适用排除，最终行业归属及权重数值约束留G3；G4再建不可变配置/目标确认版本，G5再查目标历史。不能因先完成静态配置取消这些D1功能组。

建议下一授权执行TASK-P-03-001：按D1-G3落实Python纯权重及硬约束计算。先复核本次范围/约束契约，明确精度/舍入/容差和未知行业等详细输入；五种分配方式用确定性数据独立验证，真实评分/市值来源适配仍为G7。若首用能力需独立任务，按INDEX先留P-03检查点再串行切换，不提前建设通用计算平台。该任务仅按本次建档授权创建，收到新实施授权前不得启动。

ISSUE-003的当前配置持久化及ISSUE-016的本次实际Python来源SQL/HTTP链已有证据，广义版本/运行/历史数据/部署门槛仍OPEN。ISSUE-017当前是部分必要测试仍被忽略及新成果未提交，旧“正式docs全部未跟踪”已由4161b64纠正；ISSUE-019图/FTS恢复可用但MCP旧提交/异常图及预算限制保留。ISSUE-010等权限/历史输入门槛按首次使用保留。

## 4. Git及必须保护的成果

分支master，HEAD `4161b640d78310be603cba85c782354ea5701a8f`；起始工作区/暂存区干净。上一任务成果已由用户提交，不沿用旧CURRENT的e72c560加未提交描述。本次没有暂存、提交或推送；本次全部变化按`git status --short --untracked-files=all`及验收记录保护。

源码范围：analytics-api/client/server的严格投资范围DTO/入口/Service及Jackson依赖；DataServiceClient只读新增方法；research-api配置DTO/依赖、research-server的Controller/接口及实现/实体/Mapper/Validator/局部Advice/Flyway V2；Python既有路由与IndexService新增严格当前成分出口；前端portfolio页及新配置弹窗/API/types。

文档范围：本任务及下一建议任务、P-02模块知识、资产配置契约与验收；STATUS/CURRENT/相关ISSUES、CAP-01/02/03知识及PROJECT/BUSINESS导航。正式需求、ROADMAP、D1原规划、AGENTS/Skills、忽略规则没有修改。

被既有规则忽略而必须额外保护的7个测试/驱动：新增InvestmentScopeServiceTest、AssetAllocationServiceTest、test_asset_allocation_integration.py、investment_scope_server.py、asset-allocation.test.cjs、asset-allocation.browser.cjs，以及适配修改的test_portfolio_integration.py；完整路径见验收证据。新增data-server/tests/test_investment_constituent_api.py普通status可见。基线已有85份docs跟踪，新docs尚未提交；忽略项跨克隆限制仍存在，不以普通status当全部测试交付清单。

## 5. 工具与进程

GitNexus已绑定exchange-platform，MCP及Docker wrapper均可用。完成最终源码的单写入器index-only/pdg刷新和detect_changes，索引基线4161b64，graph/FTS available、runner current；图谱只辅助定位，MCP长连接暂报旧提交、部分异常符号、动态HTTP/跨语言字段和流程预算限制已由源码及真实测试补核。最终收尾另核对工作区索引内容；不以detect_changes的低风险或0受影响流程证明新增代码无影响。

本任务测试/构建及索引流程结束后交接，自有MySQL/Redis/Python/Java/Chrome/Vite均已逆序清理，无本任务遗留业务进程。最终临时证据目录`/tmp/portfolio-integration-m0s3sopb`，MySQL自有数据目录已移除；长期摘要和复现入口保存在验收文档，不依赖临时目录恢复。
