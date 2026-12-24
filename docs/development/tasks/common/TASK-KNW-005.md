# TASK-KNW-005 AI工程协作体系与上下文效率专项审计

## 1. 授权、结果与边界

| 字段 | 事实 |
| --- | --- |
| 类型 / 状态 | KNOWLEDGE / DONE，仅本次协作文件优化及静态验证；不代表业务完成 |
| 日期 / 基线 | 2026-12-23（Asia/Shanghai），`master@9457bd2e60e64abfcaec304956bda059ba6c7b22`，起始工作区干净 |
| 用户授权 | 全仓协作体系审计、模拟project-start→task-development→task-closeout并直接优化AGENTS、Skills、docs及AI协作文件 |
| 用例 | TASK-S-02-001，D3/G2；本次只读模拟，绝不启动/实现该业务任务 |
| 禁止范围 | 不修改业务源码、业务配置、数据库/迁移或业务测试；不启动业务服务、迁移或业务测试；不提交/推送 |
| 验证层级 | 文件范围/引用、Skill格式、只读度量脚本及场景推演；真实业务实施效果待后续授权任务观察 |

本体系已有明确的六域边界、目标/实现/验证分离、24项公共能力和串行任务模型，基础有效。主要缺陷是**高频入口与实现失步、读取粒度没有落实到章节、当前摘要累积历史流水**，而非缺少更多文档。优化保留原需求/设计、工程规则、决定、历史证据及有效计划，采用原文件内分层和明确路由，未新建一套管理层级。

本报告是一次专项成果，非后续每任务必建报告。度量与显式读取集见 [审计数据](../../../acceptance/ai-collaboration-audit.json)，可复用工具为 [.agents/scripts/context_audit.py](../../../../.agents/scripts/context_audit.py)。问题位置均用**优化前9457bd2的行号**，优化后以章节定位。

## 2. 全仓盘点、职责及关系

### 2.1 实际结构与覆盖

优化前 `AGENTS + docs + .agents` 共131文件、1,066,055 Unicode字符；此数是实际文件统计，不是Token。根README另检查；所有本地Markdown引用做文件存在性扫描。结构/引用审计覆盖全体，内容审计聚焦所有类型的入口/主责规则及M/A/P/H/S代表性知识、历史任务与源码交叉核验，**没有逐条重新验收全部历史业务实现**。代码只读抽样不能证明全仓文档语义全部正确。

| 类别 | 实际文件/资源与职责 | 读取、维护与权威来源 |
| --- | --- | --- |
| 指令 | 只有根AGENTS.md；无子目录AGENTS，未发现同级覆盖链冲突 | 会话已注入则复用；作用全仓，维护授权/串行/全局不变量及入口，不容纳模块手册 |
| 项目Skills | `.agents/skills/{project-start,task-development,task-review,task-closeout}/SKILL.md`，共4个，无配套脚本/模板/UI资源 | 触发才加载正文，各管启动/实施/独立审查/收尾；标准与业务知识用引用 |
| 外部Skills | 会话还提供全局GitNexus及skill-creator等，仓库不拥有这些文件 | 本次使用探索与Skill编辑指导；Docker操作差异在本仓standards/gitnexus中补充，不复制外部Skill全文 |
| 项目上下文 | context/4文件，50,940字符：PROJECT入口、BUSINESS六域及53模块、ARCHITECTURE工程分工、DEPENDENCIES条件依赖 | 稳定整体认知，事实/架构改变才增量维护；不是实时任务/验证清单 |
| 正式输入 | baseline/6文件，196,093字符：M/A existing及投资planned | 目标行为/验收源；M review、A draft与投资基线区别保留；只读相关章节 |
| 决定 | decisions/2份，1,130字符，D1及H公司行为范围调整 | 已确认且仅对明确适用域覆盖相关原目标；本次不修改决定或基线 |
| 工程历史 | bootstrap/4份，33,379字符 | 历史结构、环境和差距核验；按日期/提交理解，不默认运行每项旧命令 |
| 开发管理 | development/29文件，235,269字符：INDEX/ROADMAP/STATUS/CURRENT/ISSUES；plans/3份KNW-002～004；tasks/17份（P4、H6、S2、common1、integration4）；templates/4份 | ROADMAP管阶段目标；plans管跨任务分组及依赖；task管范围/有效计划/详细证据；CURRENT管唯一指针；STATUS管模块/能力摘要；ISSUES管问题状态 |
| 长期知识 | knowledge/56文件，380,590字符：capabilities/7（含24 CAP、复用映射及BD指引）；modules/48（M15、A21、P4、H7、S1）；workflows/1 | modules保存实现入口/不变量/限制；capabilities保存复用协议/使用方；workflows保存跨模块协作；domains暂无文件，无需预建 |
| 工程标准 | standards/11文件，71,820字符：INDEX、9类技术/Git规则及GitNexus | 级别/生效状态由INDEX解释，规则正文唯一在主责文件；任务按技术面和风险加载 |
| 契约 | docs/contracts/8份，25,024字符；根contracts有3份OpenAPI及声明样例；实际DTO/路由/Pydantic | 具体交换语义与兼容性；YAML完整同步性未核验；不从导航虚构接口 |
| 验收/证据 | acceptance/4份，43,399字符，H阶段报告及样本 | 必要运行证据/脱敏样本，按其基线/范围成立；本次新增静态审计度量不表示业务验收 |
| 历史输入 | docs/tmp.md，1,809行/22,684字符，包含多段早期任务说明 | 原无清晰权威标识；新增历史参考声明，原文保留，禁止初始化加载 |
| 其他AI文件 | `.github/modernize`下本地runtime/hook脚本，`git ls-files .github`为空；未发现仓库引用将其接入项目4 Skills，无仓库`.codex`文件 | 本地工具残留不等于项目流程，未执行/修改；会话级指令/沙箱仍由环境管理 |
| README | 早期M/A工作描述，含“当前工作在这部分” | 加入当前入口及历史说明，保留原文；不维护另一份业务进度 |

### 2.2 加载、依赖、归属及状态写入图

```mermaid
flowchart TD
  U[用户授权与环境指令] --> G[AGENTS 全仓约束]
  G --> PS[project-start]
  PS --> E[PROJECT start + Development startup]
  E --> C[CURRENT 唯一指针]
  C --> T[任务 范围 计划 检查点]
  T --> R[ROADMAP 阶段 + plans 功能组]
  T --> B[baseline + 适用 decisions]
  T --> K[模块知识 + 相关CAP + 契约]
  T --> ST[适用标准完整规则条目]
  PS --> D[task-development]
  D --> SRC[源码 契约 图定位与必要影响分析]
  D --> V[实际验证证据]
  D --> RV[按授权 task-review]
  RV --> CL[task-closeout]
  D --> CL
  CL --> T
  CL --> C
  CL --> SS[STATUS 相关摘要]
  CL --> IS[ISSUES 当前问题行]
  CL --> K
```

箭头是按条件选择，不是递归必读。模拟时SRC只读、V仅为验证方案，CL不得写业务结果。引用图在PROJECT↔BUSINESS/ARCHITECTURE/DEPENDENCIES、INDEX↔Standards和能力目录↔专项之间存在双向导航，但未发现强制无限递归；缺少“何时停止加载”的操作定义才是成本风险。

动态事实的权威链：实际Git/代码/本次运行证据 → 任务详细结果 → STATUS/ISSUES摘要 → CURRENT短指针；不从较晚文字日期推定更高权威。模块“已实现”和业务“已验收”不可相互替代。目标由baseline及适用已确认决定给出，源码仅证明当前实现，未解决目标冲突仍需确认。

## 3. 优化前工作流的真实只读推演

在修改前读取并保存原AGENTS、4 Skills及docs快照于本机`/tmp/ai-collab-audit-before`；持久化复现使用Git基线9457bd2，不依赖该临时目录。先核验Git、任务及现状，再按原Skill进行分析和模拟收尾，业务步骤始终跳过。下面记录实际读过的知识类别和判断；§6是统一读取预算，**不是声称工具输出中每个字符都被模型加载或每个引用都实际逐字阅读**。部分合并输出曾截断，后续用定向读取补关键证据；这也说明不能把一次大cat当作完整理解证明。

### 3.1 project-start

| 实际加载/检查 | 理由及有效知识 | 无效、重复或缺口 |
| --- | --- | --- |
| AGENTS、project-start、PROJECT、Development INDEX、CURRENT、S-02任务 | 单写入窗口；当前无活动任务；用户授权仅审计/模拟；G2范围与非范围明确 | PROJECT/INDEX整读带入低频版本/旧建设叙述、全部状态模型；任务已指定，不需要全部53模块或D1/D2规划 |
| Git分支/HEAD/status及54833fd→HEAD路径差异 | master@9457bd2，起始干净；G1代码已经提交在本地HEAD | CURRENT/S-02任务仍称G1工作区未提交；以实际Git纠正认知，未改业务任务历史快照 |
| ROADMAP D3、KNW-004、STATUS S-02/S-04及相关ISSUES | D3分G1～G5，G2只做模板；S-02 PLANNED/未实现、S-04 G1局部交付；ISSUE-010不阻G2独立部分但约束G4 | KNW-004含规划时“未发现S”历史段落，不能覆盖G1现状；无需为G2重建阶段计划 |
| GitNexus MCP暴露检查、Docker status/query/context | 本会话无专用MCP，资源/模板列表也为空；CLI能绑定exchange-platform并定位S-04 | 沙箱首次Docker权限失败，按环境要求提升后只读成功；索引54833fd、HEAD9457bd2，stale，不能当当前完整图 |

结果：可识别权限/任务边界和必要架构；缺少对模拟的原生分支，但用户明确禁令高于真实开发动作，故不转READY/IN_PROGRESS。PROJECT称research骨架、Development/contracts/decisions/acceptance不存在或为空，与实际入口冲突，需要额外查代码消歧。

### 3.2 task-development

实际分析入口包括：投资需求§8.6～8.9、FR-S-02/§14.4，投资概要§6.5.1/3/4/5/6、§6.6/7.2.2；G2任务、D3阶段及KNW-004；S-04模块/契约；能力目录、S复用映射、CAP-01/02/06～08/16/19/21/22相关正文与BD策略边界；标准INDEX及相关条款；下列源码/测试入口的只读核对。没有运行任何业务测试。

**定位及可复用事实**：research `StrategyImplementationController → StrategyImplementationServiceImpl → StrategyImplementationMapper`；V9分开实现身份、原字节、固定版本和检查记录；`DataServiceClient`是跨语言入口；Python `strategy_implementation_api → app/service/strategy_implementation.py`静态检查；Vue `views/strategy`及`router/route.ts`已有G1入口。Java/Python/前端/SQL仍各守职责，不因模板需求改写P/H状态。源码与S-04知识吻合，当前S-02目录业务没有实现证据，不能从图空结果证明绝对不存在。

**图限制的实证**：query找到精确服务类；context却附M `TaskTemplateVersion`、前端`ComparisonResult/FinanceIndicatorRow`属性及A `SaveOrUpdateAlertRule`流程。这些与实际注入不相符，未当作真实影响面。只读模拟不编辑公共符号，impact不适用；后续真实修改共享接口/服务前仍须必要影响分析。本次不为只读模拟重建索引，也未执行detect_changes；未修图问题。

**方案推演（非业务实施）**：沿用原G2计划，细化S模板身份/固定版本/内容身份、声明兼容与可用性、幂等并发及事务局部契约；研究服务拥有模板事实，固定code/version/digest复用S-04。新增通用阶段/完整及综合定义只能按真实首用兼容扩展受信声明/validator和新制品版本，不能覆盖`builtin-selection@1.0.0`。具体URI、表名、类名未定稿，避免在审计中伪造正式设计。

| 必须守住的G2范围/不变量 | 未来真实验证预期（本次均未执行） |
| --- | --- |
| 仅阶段/完整两类；阶段唯一；四阶段各一通用模板、完整与综合最小定义 | 无S-01/03、P/H/B/Runner对象可查询固定定义；完整型不伪造四阶段 |
| 固定参数编码/类型/必填/默认/缺省/递归/依赖；用户不改定义 | 未知键、非法默认、精确小数边界、0/false/空串/空集合与缺失、结构/依赖冲突各自拒绝或保留 |
| 同内容幂等、同版本异内容拒绝；多个模板可复用固定实现 | 唯一/并发/SQL回滚；模板/实现升级、重启后旧定义与原字节不变 |
| S-04真实检查及内容可用性是必要前置；历史原读与可引用分开 | 缺制品、损坏、依赖缺失、Python超时/响应错配拒绝新增错误可用模板；旧元数据可读 |
| 静态声明不等于Runner/沙箱/历史运行 | 不宣称上传、执行/合并算法、P/H/B适配、G3动态表单或G4发布闭包已完成 |
| 真实首用与回归门槛保留 | Chrome→Gateway→research→真实Python→隔离MySQL联验G1；按实际共享修改回归G1及P/H适用入口，桩不当此链通过 |

文档不足造成的额外工作主要是纠正“骨架/空目录”和工作区历史，**不是G2业务设计本身缺失**。G2计划已包含复用、负例、集成和完成门槛。没有证据表明必须大量逆向业务实现；本次只读选择约145行Java、85行Python、V9、路由和测试名来核对入口/归属，不能据此预测未来实现的全部代码阅读量。

通用规范（事务、兼容、精度、分层、真实测试证据）与任务专属（G2内置来源、固定引用、不可运行、具体集成门槛）分别归Standards和任务/计划。原Skill将任务模板列为所有开发输入，恢复时读114行空模板没有新增业务知识；原通用GitNexus流程对文档编辑后的detect_changes也缺裁剪条件。

### 3.3 task-closeout

本次先按旧closeout检查真实开发后哪些更新才应发生，再收尾实际文档成果。以下不是已执行业务更新：

| 信息 | 真实G2完成后才写入的位置 | 本次处理 |
| --- | --- | --- |
| 实际代码、方案差异、命令/环境/数量/失败、剩余范围 | S-02任务详细结果及必要验收附件 | 不写，独立/真实集成/业务验收均NOT_RUN |
| 模板长期入口、不变量、固定引用与限制 | S-02模块知识；确有扩展才更新S-04/CAP/契约 | 不创建S-02知识或模板契约，不伪造实现 |
| 模块实现与三维验证 | STATUS S-02/S-04/CAP相应行 | 业务行原样保留，不因模拟提升 |
| 跨任务新问题/解除条件 | ISSUES现有行 | 只更新本次已授权协作导航问题，ISSUE-015继续OPEN |
| 唯一指针、下一动作、待保护成果 | CURRENT短摘要→详细检查点 | 记录本次真实文档交接，下一建议仍G2待授权 |
| 高频知识及规则 | Context/Standards | 仅就地修正已证伪导航/现状，并优化加载/归属说明 |

原closeout已强调增量，但没有明确如何合并旧摘要、确认失效及消除重复。实际CURRENT复制了807字符的验证/Git/工具细节，STATUS尾又追加756字符阶段流水，ISSUES同问题反复记录图刷新历史。新规则把长期知识、任务证据与当前摘要分开，不删除任务中的原失败/验证历史。

## 4. 问题清单（位置为优化前基线）

严重度反映本次协作风险，HIGH不表示所有业务阻塞。以下每项分别列证据、原因/影响及实施风险和验证；“系统”表示跨文件规则，“局部”表示具体错链/陈述。

| 编号 / 性质 / 严重度 | 位置及问题证据 | 根因、影响、建议与预期收益 | 本次处理、风险及验证 |
| --- | --- | --- | --- |
| AI-01 系统 HIGH | PROJECT:18/60/91～96称research骨架、多目录为空/不存在；ARCHITECTURE:29/39/49否认业务层/迁移/组合页面；实际V1～V9、P/H/S服务及契约已在HEAD | 导航保留旧快照但以当前口吻出现，closeout未校验直接导航；会误判能力不存在、重复建设/查代码 | 修正这些断言与图，增量日期明确；风险是误称全篇重验，保留旧总核验日期与本次限定。用实际路径/服务/SQL/路由核对，不升级运行结论 |
| AI-02 系统 HIGH | CURRENT:11写master@54833fd且G1未提交；实际HEAD9457bd2、status干净；S-02:10/62及KNW-004保留建档快照 | 动态指针复制任务历史且无Git校验覆盖；可能错误保护/恢复、重复索要授权 | CURRENT据Git修正并链接历史证据；Skill规定实际Git核对。任务/plan历史不重写；风险是误把旧计划当当前状态，用恢复场景核对 |
| AI-03 系统 MEDIUM | AGENTS:36、project-start:9～15、Development:110规定首先读完整PROJECT/INDEX；两文件17,392字符 | 已有“按需”没有段落边界；版本/历史/全状态模型挤占高频上下文 | 同文件增加start/startup短节，6文件初始化预算降67.28%；风险漏约束，管理动作路由回原§4～9，AGENTS保留全部核心不变量，复核G2边界 |
| AI-04 系统 MEDIUM | 启动/开发/收尾均列相关Context/规范；项目索引双向链接；task-development:15还要求“对应模板” | 缺阶段间复用和停止读取条件，恢复易重读、重规划；不是已证实无限递归 | Skills明确同窗口未变复用、按问题深化、有效计划不重建、模板只建档/缺字段读取；风险跳过压缩后动态检查，恢复仍核Git/授权/状态 |
| AI-05 系统 HIGH | 四Skills无模拟/知识模式执行分支；development:39实施、closeout:41～47更新任务/STATUS/ISSUES/CURRENT | 通用真实开发流程遇审计易伪造IN_PROGRESS/完成或启动业务环境；用户禁令本可覆盖但执行不一致 | 增加模拟实施/测试跳过及写入禁区；真实业务门槛不变。风险标签替代证据，核验S-02/业务状态行与基线完全一致 |
| AI-06 系统 MEDIUM | CURRENT:9～13与S-04任务§12/14重复；STATUS:182～186追加阶段流水；ISSUES:46～76重复图工具历史 | 虽写“只增量”但缺合并/淘汰方法；每任务增加多处O(n)历史且相互矛盾 | CURRENT缩至短指针，STATUS尾重复转为已有任务引用，ISSUES历史分区保留；任务证据不删。收益是新窗口不读流水；风险误删独有失败，以原任务逐项核对后去重 |
| AI-07 系统 MEDIUM | PROJECT/INDEX称decisions不存在；Standards INDEX§6只写基线优先，而实际D1/H已有明确范围决定 | 只认基线未路由后续适用决定，易恢复已取消要求；不能靠代码决定目标 | 导航真实决定，标准补“明确域/范围的已确认决定”；不重写正式设计。风险外推D1到H，强调各域独立决定，核对两份原决定 |
| AI-08 系统 MEDIUM | gitnexus:5～13“Mandatory workflow/After editing detect_changes”；外部Skill要求宿主node命令且stale即刷新 | 部署/任务类型条件不充分，文档编辑可能引入无价值图运行和副作用；刷新也不保证语义正确 | 本仓补Docker替换、只读/文档适用性、stale先比相关源码、单writer及源码退化；保留代码变更必要impact/detect_changes。风险借退化跳过影响，用任务类型矩阵检查 |
| AI-09 局部 MEDIUM，未修工具 | CLI status旧索引54833fd；S-04 context误连TaskTemplateVersion、ComparisonResult及AlertRule流程；MCP未暴露 | 图数据/索引语义限制，不能把图当事实或反复重建视为消除误连 | 实证记录，源码补核；保留ISSUE-018 OPEN，不擅修外部工具。收益避免伪影响/重复重建，风险未来源码变化需再核；实际query/context与源码对照 |
| AI-10 系统 MEDIUM | BUSINESS:134～161投资行全指需求，已有P1～4/H1～7/S4知识；H“尚无知识”、workflows空目录 | 新建模块知识未同步唯一模块导航；需扫目录或回读正式设计再找实现 | 已有12条模块行直达知识，设计链接仍由知识/域表可达，未实现模块仍指设计；风险将知识等同完成，状态仍唯一STATUS，逐条路径核验 |
| AI-11 系统 MEDIUM | AGENTS/四Skills/Development各自复述授权/流程/状态；规范各有级别/来源/证据附录；旧标准INDEX:68列文件名 | 重复导航可有用，但加载粒度模糊；不是所有重复都应删除，9类正文有关键规则 | AGENTS只留全局约束和路由，Skills保留决策/产出；标准按完整规则/相关节加载，规则正文不删。G2预算两侧均保留9类§4，防以漏规范换收益；风险短读失去生效状态，显式要求INDEX§3 |
| AI-12 系统 MEDIUM | TASK-KNW-004:§1/4写首任务PLANNED、无S知识；复用映射H段落仍是G2工作区；模块历史也有旧未完成语句 | 计划/候选分析的历史发现混入当前入口；本次无法全仓逐段重验 | 明确plans只管分组/门槛、候选表/工具节是历史证据、STATUS管现状；未批改所有旧业务知识。收益减少历史覆盖现状；风险剩余陈述仍误读，保留待后续按使用修正，不宣称已全消除 |
| AI-13 局部 LOW | A概要existing:62～64链接3份本地不存在的接口/数据库/修订说明 | 历史输入不完整，缺少目标文档可阻相关A变更的契约定位，但不阻G2读取 | 扫描发现并保留原基线，未造空文档或猜内容；后续涉及时核对实际DTO/路由并确认有效设计来源。收益显式限制；风险不能证明旧设计细节完整，链接验证持续列出3项 |
| AI-14 系统 LOW | docs/tmp.md:1～1809混有多轮旧任务输入；README称“当前工作”A；本地.github/modernize hooks未被项目流程引用 | 无权威/历史标识易被自动全文搜索误当现行指令，旧请求可能诱发扩围 | tmp/README加入口和历史说明，原文保留；hooks不执行不改。收益减少指令污染；风险误归档仍有效内容，未移除正文，真正有效规则仍查主入口 |
| AI-15 系统 MEDIUM | 各入口没有一致的读取计量口径；无法取得真实模型Token/独立A/B耗时 | 将字符、模型上下文、工具输出/费用混为一谈易虚报优化收益 | 增只读盘点脚本和显式前后清单，分实际/预算/估算/推测；风险指标被当硬配额或省略规则，明确不作为验收替代，复现并测试Unicode/错误输入/只读性 |
| AI-16 系统 MEDIUM | closeout§2只说“实际变化更新Context”，但入口否认已有目录长期未修；没有失效触发和维护责任 | 模型各自解释“变化”导致新模块文档不断增加、导航却失步 | Development§8指定事实/契约变更任务同步主存及直接导航，按入口/行为/契约/证据失效触发；同问题更新行不追加流水。风险每次全仓扫描，限定直接受影响位置，无新归档层级 |

原AGENTS 107行/2,207字符，本身并非巨大知识百科；4个原Skill合计3,520字符也不大。本次3个主流程Skill合计由2,812增至约3,004字符，新增模式/路由的价值高于盲目缩字；未把全部业务知识塞进Skill，也未新建碎片Skill。

## 5. 优化后的协作机制及理由

- **入口轻、规则不丢**：AGENTS保留单任务/授权/归属/兼容/时间版本/状态隔离/质量门槛；PROJECT#start仅给身份和工程定位；Development#startup只路由管理问题。原文件的详细知识与状态模型保留，在对应动作时读。
- **Skill只编排阶段**：start核授权与基线；development复用有效计划并按类型/风险实施验证；review自行核对证据、保留独立性；closeout校验结果、合并摘要、沉淀和交接。模拟明确跳过业务副作用；不改变原业务完成条件。
- **知识按事实归属**：baseline/适用decisions决定目标，standards决定通用规则，contracts/实际模型决定交换语义，modules/capabilities/workflows保存长期入口与不变量，tasks保存任务选择和详细证据。状态只更新主表行，导航指向主存。
- **上下文复用有边界**：同窗口未变化内容跨阶段复用；恢复时核实际Git/授权/动态状态，不能将压缩摘要冒充新证据；无法回答具体问题才扩读。没有新增强制“上下文包”、每窗口日志或硬Token配额。
- **失效可操作**：入口/契约/行为/证据适用性发生变化时，责任任务就地修主存及直接导航；原始历史失败/决定保留出处。没有事实增量就不重写全部知识；没有必要长期协作知识就不建新文件。
- **状态交接不扩张**：CURRENT保留唯一指针、短风险及实际基线；task保留完整恢复条件；STATUS/ISSUES保留当前行和证据链接。需要独有历史才分区保存，禁止每次增加第二份进度/工具历史。

未选择拆分出新的总知识索引、层层router或每模块多份规范：当前目录已经能覆盖这些职责，继续拆分会增加跳转成本。新增仅一个本次任务报告、一份可复现度量JSON及一个只读工具；其他在既有文件中增量修改。

## 6. 度量方法、结果和限制

### 6.1 统一口径

**实际数据**：Git基线/文件数量、Unicode字符/UTF-8字节/行、本地链接存在性、代码入口、真实工具返回及检查退出码。盘点基线131文件的统计可直接复现；读取量来自显式章节清单。

**预算测量**：为同一G2场景，列出before/after各阶段文件/章节/选定代码范围，计算这些输入的字符总量。before采用原入口整读、已存在计划、模板及相关设计/规范；after采用新摘要、有效计划相关组及相同业务规则/代码。它们是基于实际文件的**可重放读取预算**，不是原流程唯一强制读取量，也不是独立模型实际Token或实测效率A/B。正文选项在JSON中完整保留，批量执行select不会自动让模型理解每个字符。

**Token估算**统一 `ceil(Unicode字符数/2)`（中英混合文档仅作比较，真实分词可能差异较大）；不计系统/用户长指令、工具协议、思考、自动压缩、外部Skill正文和失败重试。没有真实Token计数/计费/耗时对照，不能据此声称费用或总执行时间降低同等比例。

### 6.2 固定场景的前后读取预算

| 阶段 | 原文件数/选段数 | 原字符 / 估算Token | 新文件数/选段数 | 新字符 / 估算Token | 说明 |
| --- | --- | --- | --- | --- | --- |
| project-start | 6 / 6 | 25,342 / 12,671 | 6 / 6 | 8,292 / 4,146 | 减少67.28%，文件不减少；业务任务全文3,893字符两侧保留 |
| task-development | 35 / 53 | 116,172 / 58,086 | 34 / 58 | 96,112 / 48,056 | 减少17.27%；相同正式规则、9类标准§4正文、相关能力和代码范围保留 |
| task-closeout | 2 / 3 | 2,526 / 1,263 | 2 / 3 | 2,865 / 1,433 | 增加13.42%，换取合并/失效/模拟边界规则 |
| 合计 | 42个不同路径 | 144,040 / 72,020 | 41个不同路径 | 107,269 / 约53,635 | 非去重预算减少25.53%，选段增多说明应批量读取 |

before收尾重读了初始化已加载的Development§8/9，共1,560字符；若原流程也聪明地复用这些内容，before去重142,480，对比新预算减少24.71%。**这比把所有潜在重读都当必然更保守**。两侧章内存在概念性重复（例如版本不变量同时出现在设计、契约、模块），无法仅靠字符串识别其必要性，未将它们虚报成可全部删除。

3个主Skill指令约增192字符，不是主要收益来源；全仓体积可能因本次审计证据增加，不能用总字数减少当成功标准。新脚本的结果自含读取清单，避免再存重复manifest。future任务默认不读本报告或审计JSON，除非复查本体系。

**无关上下文保守观察**：原PROJECT§3版本表1,041字符（只占初始化4.11%），对G2启动时判断范围没有必要，实施/环境检查时仍有价值。无法客观给全篇逐句打“无用”标签，未把全部启动节外内容都称无关，也未把67.28%当无关知识占比。原CURRENT详细验证/工具807字符、STATUS尾756字符可被已有任务证据替代；这说明重复载荷存在，不表示每个窗口必读它们。

**代码搜索和推理成本**：实际额外核对Git差异、V9及Controller/Service/Mapper、Python/路由以消除“骨架”和未提交说法；有代表性范围但无独立时间归因。新路由可减少同类消歧，收益是推测，未报伪造的分钟数或检索次数降幅。

**连续任务趋势**：若每任务在m个高频摘要追加l字符，n任务后额外输入近似m×l×n；全仓任务证据仍应随n线性增长。新机制使默认启动只读取固定入口/当前任务和相关行，历史不自动进入上下文；这是设计预期，尚无长期运行样本，当前任务若本身复杂仍可能增长，不承诺常数Token。

### 6.3 优化后G2复演

按新start/startup读取后，能直接回答：当前执行知识审计；G2仍PLANNED；G1已在HEAD；S-02拥有模板事实，S-04拥有实现/字节；Java提交、Python受信检查、前端只读定义；G2不包含Runner、S-01/03、上传或P/H/B状态。沿用G2任务§8/9和KNW-004 G2/门槛，不生成第二份计划。需要验证版本与声明时直达S-04知识/契约，再读正式相关章节；不会沿Context导航回读全部模块。

收尾推演仍把业务独立/真实集成/验收标为未执行，只记录本次文档成果；S-02任务文件和所有业务状态行与基线对比无变化。此为同一执行者的静态场景复核，非独立task-review、非真实开发试验。

## 7. 实际修改清单

| 文件 | 实际变化 |
| --- | --- |
| AGENTS.md | 入口链接/逐层读取，保留全局业务/质量约束，澄清流程触发与模拟收尾 |
| README.md | 当前入口与早期进展历史标识，原描述保留 |
| .agents/skills/project-start/SKILL.md | 授权模式、Git基线、按章节路由与恢复规则 |
| .agents/skills/task-development/SKILL.md | 有效计划复用、按风险/类型分析验证、模板条件与只读模拟 |
| .agents/skills/task-closeout/SKILL.md | 证据主存、合并/去重/失效与短交接、模拟写入禁区 |
| .agents/skills/task-review/SKILL.md | 按范围加载及模拟边界，保持独立审查和原门槛 |
| .agents/scripts/context_audit.py（新增） | 只读全仓分类、Markdown路径检查、显式选段读取预算与可选JSON输出 |
| docs/context/PROJECT.md | 内联启动摘要，修正真实目录/研究服务导航，低频细节保留 |
| docs/context/ARCHITECTURE.md | research/前端/迁移现状及图，目标建设分类与当前状态分开 |
| docs/context/BUSINESS.md | 已有12个投资模块知识直链，P/H及流程失时陈述修正 |
| docs/context/DEPENDENCIES.md | 目标关系不再冒称全部未实现，动态状态回归STATUS |
| docs/development/INDEX.md | 内联启动路由、真实目录与知识维护责任/失效/去重规则 |
| docs/development/CURRENT.md | 本次专项短交接、真实HEAD，下一建议G2仍待授权 |
| docs/development/STATUS.md | 只改协作体系条目并消除尾部重复；业务模块/能力表行不改 |
| docs/development/ISSUES.md | ISSUE-015本次修正/剩余边界；原历史证据分区保留，不关闭 |
| docs/development/templates/MODULE_TASK.md | 已有计划/知识模拟的条件化提示，不改变业务交付字段语义 |
| docs/development/tasks/common/TASK-KNW-005.md（本文件新增） | 全仓审计、问题/证据、模拟、设计、度量及真实文档交接 |
| docs/knowledge/capabilities/INDEX.md | 历史工具证据及旧候选表的非当前状态边界 |
| docs/standards/INDEX.md | 按完整规则条目加载，保留生效状态；适用已确认决定的目标权威 |
| docs/standards/gitnexus.md | Docker专属差异及按任务/漂移类型裁剪，保留代码变更影响要求 |
| docs/tmp.md | 历史输入标识及现行入口，保留原文 |
| docs/acceptance/ai-collaboration-audit.json（新增） | 静态度量/读取清单/链接检查及复现基线，不是业务验收证据 |

未修改：TASK-S-02-001及其他原业务任务、ROADMAP、plans、正式baseline、已有业务contracts/decisions、业务源码/配置/迁移/测试。

## 8. 文档/工具验证（真实执行）

执行目录均为仓库根；日期2026-12-23，解释器为本机Python 3.8.10（仅文档工具，不代表业务Python环境）。

| 核验 | 实际操作及结果 |
| --- | --- |
| 4 Skills格式 | 逐个执行系统skill-creator的`quick_validate.py .agents/skills/<name>`，4个均输出`Skill is valid!`，退出0 |
| 度量工具/保护断言 | `python3 -B /tmp/verify-ai-collaboration.py`（本次临时验证，不新增业务测试）：21项断言通过、退出0；覆盖章节/子节/行范围/状态行、缺失/重复/越界拒绝、Unicode Git路径、保存清单重放、默认只读及以下业务保护 |
| 业务保护 | `git diff HEAD -- backend frontend data-server contracts docs/baseline docs/contracts docs/decisions docs/development/plans docs/development/ROADMAP.md`为空；S-02业务任务不变，STATUS全部业务模块/CAP行逐行与HEAD相同；53模块导航均保留 |
| 文件范围 | `git status --short --untracked-files=all`共22条，19个修改/3个新增，全部在AGENTS、README、.agents或docs；没有暂存/提交/推送 |
| 路径/路由 | 全仓Markdown本地文件路径检查仅剩3个既有A基线缺失引用（AI-13），无新增缺失；新增start/startup/maintenance/handoff显式锚点存在。检查不等于所有历史Markdown锚点/远端URL或语义都正确 |
| 空白/格式 | `git diff --check`退出0，无空白错误；未运行业务构建、迁移或测试 |

度量最初暴露Git对中文路径的引号输出、以及“代码行范围”被统计行数覆盖的问题，已分别用NUL分隔的Git路径和独立`line_count`字段修复，并完成上述断言复验；未隐藏工具自身验证失败。本次工具验证不计入业务测试数量。

持久化数据可直接复现，无需原临时快照/manifest：

```bash
python3 .agents/scripts/context_audit.py --baseline 9457bd2e60e64abfcaec304956bda059ba6c7b22 --manifest docs/acceptance/ai-collaboration-audit.json --output /tmp/ai-collaboration-replay.json
```

输出到`/tmp`时inventory会计入仓库内已有证据JSON；直接写回原证据文件时排除输出自身以免循环计数，`read_sets`预算不受影响。脚本默认仅stdout；只有显式`--output`才写指定结果，不修改任务/状态。已保存读取集具有固定基线/行范围，未来代码移动后需按当前任务调整，不将它变成永久G2上下文要求。

未执行的业务独立测试、真实集成及业务验收全部NOT_RUN。本次不把旧G1 Java/Python/Chrome通过记录复制为本次结果。

<a id="handoff"></a>
## 9. 交接与未验证事项

本次文档专项已完成，当前无活动业务开发任务。下一建议仍是TASK-S-02-001的D3/G2，必须有明确业务开发授权再实施；原计划有效，不自动启动G3/G4或恢复P任务。恢复时先核实际HEAD/工作区，不能继承旧任务“G1未提交”的历史说明。

本次起始master@9457bd2且工作区干净，以上22条协作路径为本次成果；未暂存、未提交、未推送。`.agents`在沙箱只读，写项目Skill/工具曾按环境规则申请提升；没有绕过文件权限。没有业务服务/测试/迁移/索引writer由本次启动并遗留；只读Docker CLI调用已结束。

GitNexus本次：专用MCP工具未暴露，资源/模板列表空；Docker status可读，索引54833fd（2026-12-23T07:16:30.469Z）、HEAD9457bd2，stale、runner=current、无incompleteReasons，graph/FTS available、vector unavailable。query能定位S-04、context误连已记录，不重建、不把旧图当完整当前影响。本次只有协作文件变化，无需detect_changes或业务回归；ISSUE-018仍OPEN。

尚未验证：优化后真实业务任务执行效率、独立模型A/B Token/时间、长期多任务膨胀趋势；历史3个baseline文件引用仍缺失；全仓旧模块/候选/规范现状未逐条重验。ISSUE-015因此继续OPEN，避免用一次模拟称完整流程业务验收。后续按实际使用触发修正，不预建新的管理任务。
