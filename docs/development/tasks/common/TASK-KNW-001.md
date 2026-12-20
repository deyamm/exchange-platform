# TASK-KNW-001 项目级Development管理体系建设

## 1. 任务基本信息

| 字段 | 内容 |
| --- | --- |
| 任务类型 / 名称 | KNOWLEDGE / 项目级Development管理体系建设 |
| 业务域 / 子系统 / 模块 | 项目级管理，涉及六域状态与路线，不交付业务模块 |
| 所属开发阶段 | 阶段0，工程及开发基础体系 |
| 当前任务状态 | DONE |
| 起始代码基线 | master@49fd66c1ad0c0d2b4f88ff4fbc6f62dc64879d90；起始Git工作区干净 |
| 前置任务及问题 | 已有bootstrap、知识、能力目录、Standards及Context；输入冲突/缺口已入ISSUES |
| 授权范围 | 用户要求同窗口串行完成Development建设、整体一致性审查及五种管理模拟；仅docs/development及必要索引维护；无Git提交/推送授权 |

## 2. 目标

建立以持久化文件支持单工作区串行开发的轻量管理体系，交付5个管理文件和4个模板，登记全部正式模块、投资功能阶段及公共能力首次使用；新窗口可据CURRENT与任务文件恢复。

## 3. 需求及设计依据

- 当前用户提供的《项目级开发管理体系（Development）建设》完整任务，尤其§6～18的文件/状态/模板要求及§19的一致性审查和管理模拟。
- [投资需求V1.0](../../../baseline/planned/投资研究与管理需求规格说明书_V1.0.md) §8～12/14、[投资概要V1.0](../../../baseline/planned/投资研究与管理概要设计说明_V1.0.md) §4.4/5.2/6/13.2：29模块143项功能；本任务不改变正式设计。
- [Context PROJECT](../../../context/PROJECT.md)、[BUSINESS](../../../context/BUSINESS.md)、[ARCHITECTURE](../../../context/ARCHITECTURE.md)、[DEPENDENCIES](../../../context/DEPENDENCIES.md)；[Standards INDEX](../../../standards/INDEX.md)及architecture/api/database/security/testing/git/gitnexus适用规则。
- [工程基线](../../../bootstrap/BASELINE.md)、[工程清单](../../../bootstrap/REPOSITORY_INVENTORY.md)、[能力目录](../../../knowledge/capabilities/INDEX.md)、[复用缺口](../../../bootstrap/REUSE_GAP_ANALYSIS.md)、[投资复用映射](../../../knowledge/capabilities/investment-reuse-map.md)、M/A模块§3/10/11及六组issues、[P-01现状](../../../knowledge/modules/P/P-01.md)。

## 4. 职责及边界

管理规则归INDEX，路线归ROADMAP，模块/能力状态归STATUS，唯一活动指针及短交接归CURRENT，持续问题归ISSUES；实际任务计划/结果归本文件。不改业务代码、数据库、接口契约、正式设计、Context、Standards、AGENTS、Skills或既有模块/能力知识。

## 5. 本次范围

全部9项必需交付，加本实际任务文件以承载有效计划及核验结果；仅创建实际使用的tasks/common，不为29模块预建任务、不创建窗口永久日志。发现其他知识失时只登记ISSUE-015，不直接改动。下一基础体系事项不自动启动。

<a id="evidence"></a>
## 6. 现状及复用核验

本次读取当前六份需求/设计中的相关模块、功能/验收及依赖内容，以Context及已有知识优先定位，针对重要依赖回查投资概要§5.2/6及需求§12/14。M/A结论保留历史基线及限定范围，不重复逆向所有模块。完整模块名称由BUSINESS与对应概要表交叉核对，覆盖53模块、17子系统；现有CAP-01～24编号全部继承。

实际代码补核：`rg --files --hidden backend/invest-research frontend/src data-server/app`及相关关键词/路由核对；research全目录仅有启动/配置/POM、占位及PortfolioSaveRequest、PortfolioStatusRequest、PortfolioView三个DTO；未见业务Controller/Service/Mapper/Entity、迁移或前端/Python投资业务入口。因此29个投资模块业务均NOT_STARTED，P-01骨架/DTO准备另说明，不能把历史提交标题当实现完成。

补核源码包括 [Java执行入口](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java) executeTaskRun、[标的范围](../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MarketTargetService.java)、[可信分析](../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java)及Python同名服务；确认采集当前快照/handler、当前WATCH_GROUP及缺省实时asOf等边界。没有进行代码修改，公共接口/共享符号impact不适用。

GitNexus核验：HTTP MCP list_repos绑定唯一exchange-platform（容器/workspace），初始索引cbecc5c落后1个纯文档提交。单写入器执行`gitnexus-docker analyze --index-only --pdg`，退出0；刷新时间2026-12-20T10:52:10.854Z（北京时间18:52:10），索引提交为完整起始HEAD，41,360节点、86,002边、977流程。wrapper status为up-to-date、contentDrift=current、runner=current，graph/FTS available、vector unavailable；MCP context资源也确认HEAD。

MCP query检索MarketTargetService/MetricAnalysisService/ExecutionServiceImpl，返回分析使用方定义；context核对MarketTargetService和指定文件executeTaskRun，后者含Controller/Job调用及DataServiceClient出边，并声明DI调用是lower-bound。实际读取其返回流程ID资源却not found；query/context仍附旧behind提示，与资源/wrapper不一致，已登记ISSUE-018，不虚构流程trace成功或完整图证明。源代码及HEAD与索引旧提交之间纯文档diff用于交叉核验；没有反复重建索引或重启服务。

## 7. 前置依赖及契约

无新增接口契约。正式投资设计为目标依据，实际代码判断当前实现，Standards维护技术规则；M/A设计review/draft权威源待确认见ISSUE-014。AGENTS与4个项目Skills已经存在，因此下一事项为增量衔接核验，不重新从零建设。

## 8. 实施方案

仅新增docs/development文档；已有源代码、测试及配置保持原样。初始工作区无用户未提交修改。本次任务基于MODULE模板的KNOWLEDGE变体，前端/Java/Python/持久化实现项均N/A，理由为纯开发管理文档任务；索引index-only维护不注入AGENTS/Skills。

## 9. 有效实施计划

1. 核对Git、索引、正式设计及已有知识/规范；记录输入缺口。
2. 确定唯一维护职责、任务/模块/验证/问题状态和稳定编号；建立STATUS/ISSUES。
3. 按实际依赖制定阶段与模块/143功能矩阵、能力首次使用规划。
4. 生成4个模板，补齐INDEX/CURRENT及真实任务证据。
5. 串行审查覆盖、名称、依赖、状态、契约/文档边界及链接；直接修正文档问题。
6. 五种管理场景走查，最终检查Git范围、保护起始文件并关闭本任务，不启动业务。

## 10. 验收要求

9个必需文件存在且有实际内容；STATUS覆盖53模块与24既有能力；ROADMAP覆盖29模块143功能，必要S-04→S-02及H-07/H-09→B-03依赖成立；不把可选P/S/H模式当统一前置，不重复公共建设。模板包含任务元数据、有效方案、真实结果与恢复检查点。三维验证/实现/任务/问题独立，不虚构测试或验收。

文档任务只做内容、链接、规则、模拟和范围检查，业务单元/构建/真实服务集成/业务验收N/A（本次未改业务）；这不改变STATUS中的业务验证状态。不为此运行全量业务测试或创建自动化管理脚本。

## 11. 实际实施结果

已生成INDEX/ROADMAP/STATUS/CURRENT/ISSUES、四个模板及本实际任务记录。路线采用阶段0～9；必要S-04基础前置，H-07在账户阶段、H-09历史范围在统一执行阶段，避免回测依赖倒置；其他已定业务规则原样引用正式基线。跨范围待确认事项归ISSUES，不改其他知识。

## 12. 文档验证与管理走查

核验日期2026-12-20（Asia/Shanghai），cwd为仓库根，基线为§1的HEAD及本次10份新增Markdown。使用现有Python3标准库的一次性内联检查（`python3 -`），没有在仓库新增测试或管理脚本；以下三组检查均退出0。临时摘要可被清理，长期结论及核验范围保存在本表。

| 实际检查 | 结果与判定边界 |
| --- | --- |
| 必需交付/结构 | 5管理文件、4模板及1真实任务文件；4模板分别具备连续编号14/20/21/20个章节；10阶段各包含目标、范围、依赖/能力、闭环、交付、验收、非范围、支撑与风险 |
| 全模块/名称/状态 | 从M/A概要§5.1及投资概要§5.1提取正式编号/名称，与STATUS 53行逐项相等：M9/A15/P7/S7/B6/H9；实现/三维验证/阻塞均符合状态取值，模块编号无重复 |
| 投资功能双向覆盖 | ROADMAP 29行的功能列表与投资概要§13.2、投资需求§14验收表分别逐项相等，共143项；各行都有主要阶段与必要前置；跨阶段按来源/模式划分，不重建核心 |
| 必要依赖与独立性 | 源码/概要与路线人工复核，并断言H-07阶段2、H-09历史阶段4早于B-03阶段6；S-04内置基础在阶段3先于模板引用；P自定义不依赖S/H，H自定义不依赖P/S；B没有普通账户/P前置 |
| 能力/问题引用 | CAP-01～24共24项全部纳管；18个全局ISSUE编号无重复，所有实际ISSUE引用可定位；目标能力用名称，已有GAP作为来源，不虚构新CAP |
| 本地链接/格式 | 逐个解析本目录Markdown相对链接及显式/标题锚点，检查目标存在、锚点可达与无行尾空白；初次174个链接均通过，收尾后再次核验 |
| 信息归属/规范/范围人工审查 | INDEX状态模型与Standards不冲突；SOURCE现状与目标、实现与验证分开；CURRENT只指针/短摘要，问题状态仅在ISSUES；未要求尚未创建提交的自身哈希，无模拟业务状态或结果登记 |
| GitNexus影响 | MCP detect_changes(scope=all)返回No changes detected，changed_count=0/affected_count=0；新增未跟踪文档不能靠空结果验证，另以文件清单/内容检查。收尾wrapper status的commit仍为HEAD、runner=current，contentDrift为新增本次10份文档，changed=0/deleted=0；索引status=stale仅指这些新增文档未入索引，未发现源码内容漂移，不宣称索引覆盖本次新文档 |
| 起始成果保护 | 对起始987个Git跟踪文件SHA-256逐一复核，变化0；实际新增10文件全在docs/development；无业务源码、既有知识/配置/契约改动，无新增管理脚本 |

结构/覆盖核验摘要临时位于`/tmp/development-verification.json`；链接核验为内联输出。下面为实际进行的管理规则走查，不是业务测试/模块验收，没有向正式表写入模拟任务、模拟模块状态或虚构通过证据。

| 管理场景 | 实际走查路径与结论 |
| --- | --- |
| 普通模块开发 | 选择真实尚未开发的H-08，能从ROADMAP定位阶段8、从STATUS查现状、从ISSUES/契约查H前置；依赖未满足不能READY。隔离内存场景走完模板立项/唯一CURRENT/交付更新路径，规则可执行 |
| 同模块跨窗口 | 走查检查点含剩余范围、验证、基线及未提交成果保护；暂停后下一窗口能据检查点恢复，保留产出与未执行项，未误标完成 |
| 公共能力缺口切换 | 走查先暂停原任务再激活能力任务，独立/已有调用方回归/首次使用集成后按条件恢复；每步最多一个活动实施任务 |
| 代码完成但未集成 | 走查实现、独立验证、集成和业务验收可以不同；已明确后置集成的有界实现任务可以收尾，本身要求真实集成的任务必须等待，不冒报整体通过 |
| 后续阶段阻塞 | 走查ISSUE登记、受阻范围、任务检查点与切换条件；重大路线提案未确认不生效，RESOLVED仍待验证，验证解除后才恢复，不凭建议关闭 |

五场景在隔离内存中串行推演并结合模板/规则文本核验，5/5完成，命令退出0；临时摘要`/tmp/development-management-walkthrough.json`。没有实际启动业务开发、创建模拟业务任务文件、执行业务单元/构建/服务集成/业务验收，也没有修改业务状态以使模拟成立。本节结论仅限管理体系可表达并支持这五种情形。

## 13. 成果沉淀

本目录是新增管理知识；未重建模块/公共能力目录或其他知识体系。实际核验的实现/验证摘要纳入STATUS，长期原实现/测试细节仍引用旧模块知识。其他知识的失时入口及AGENTS/Skills衔接见ISSUE-015；重大排期确认见ISSUE-016。没有新增正式架构/契约决定。

## 14. 收尾及恢复检查点

本任务交付与必要文档检查、整体自查及五场景管理走查已完成，状态DONE；仅代表Development范围，不代表阶段0全部基础衔接完成或任何业务模块通过验收。STATUS保留真实模块/能力状态，ISSUES未假关闭外部缺口；本任务无阻塞或未说明剩余建设内容。

恢复/后续检查点：当前无活动业务任务，CURRENT转为无活动任务并引用本记录。下一窗口第一项工作是读取INDEX/CURRENT和ISSUE-015/016，核验现有AGENTS及4个项目Skills如何引用新管理规则，按后续明确授权增量衔接；不据路线自行开发业务。重大排期、历史数据范围、详细选型及原条件语义等待相关事项确认，见ISSUES。

Git追溯：起始HEAD及分支见§1；10份成果均新增、未跟踪、未暂存、未提交，未被忽略；下一窗口必须保留docs/development全部内容，不能把未提交写成已同步远端。本次没有提交/推送动作，不要求未来提交在自身记录自身哈希。索引index-only维护已结束，无本任务仍运行的服务/测试/索引写入进程；最终核验以CURRENT及实际Git状态为准。
