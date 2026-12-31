# 持续问题、风险与待确认事项

本文件只维护跨任务持续事项；状态与严重程度见 [INDEX](INDEX.md#issue-model)。初始核验：2026-12-20，`master@49fd66c`。旧问题编号仅在其来源文件内唯一，下表分配全局 ISSUE 编号并保留映射，不重编号或覆盖旧记录。历史测试错误不直接定性为生产缺陷。

## 1. 问题登记

| 问题编号 | 类型 | 严重程度 | 问题描述 | 影响范围 / 阻塞条件 | 状态 | 关联任务 | 依据及处理条件 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| ISSUE-001 | DATA_GAP | HIGH | 历史成员、数据内容版本及披露/修订覆盖不足；当前范围不能回填历史 | S-03/05、B、历史P/H；阻止无可信输入的对应历史执行，不阻止已证范围D6出口 | OPEN | [TASK-REV-011 §6.2](tasks/integration/TASK-REV-011.md#verification)；首用沿TASK-S-05-001 | G6新增600000.SH 2026-12-15～18已观测行情的真实B整链回放及人为缺行明确失败；日历/身份/coverage仍是人工控制。财务/动态成员/全部修订和其他来源/区间继续补证，部署声明不自证内容完整；不整体关闭，不把回放称live D7/G2 [P单股观测重放](tasks/P/TASK-P-03-002.md#verification)补600000.SH 12-15/16理论净值及17日人为缺价失败，日历/身份/coverage仍人工控制；仅扩已证子范围，无新增live来源。 |
| ISSUE-002 | CAPABILITY_GAP | HIGH | P生效窗口及H/B参考价、权益和历史时钟已首用；完整环境能力及全来源内容仍有缺口 | P-01～04、H、S/B；按来源/资产及使用方式补证，不阻止D6已证范围 | OPEN | [TASK-REV-011](tasks/integration/TASK-REV-011.md#verification)；原P/H证据沿对应任务 | P-03严格下一09:15及H历史权益/成交/快照在D6真实编排复用；单股观测参考价回放与人工日历/权益控制分列。完整身份类别、真实历史存续/成员及全市场参考价/事件覆盖不随阶段出口完成，继续沿GAP-02/05及来源条目补证 D7/G2 [P生产状态首用](tasks/P/TASK-P-03-002.md#verification)已验实际提交09:14/09:15、休市/迟到不倒签、前收盘及此前可见权益的期初参考、缺快照/来源拒绝；理论参考不冒充日终或H实际资产，日常及全来源能力未验。 |
| ISSUE-003 | CAPABILITY_GAP | HIGH | D3固定依赖、D4 H历史反馈、D5受限自定义/清理及D6完整B消费已通过适用出口；P固定引用与生产运行已首用，日常及完整出口仍后续 | S、B、P/H策略模式；D7首次接入及完整公共能力边界 | OPEN | [TASK-REV-011](tasks/integration/TASK-REV-011.md#verification)；D5沿[TASK-INT-003](tasks/integration/TASK-INT-003.md#verification) | B固定原引用/传递闭包、统一Runner/实际H反馈、原成功分析后严格清理及离线原读经G6独立核验；配置/失败/取消可重试引用继续保护，旧构建不静默升级。D7/G1 [P首个固定引用](tasks/P/TASK-P-01-002.md#verification)已验无实例/停用后根及传递保护、清理竞态/回滚和归档原读；日常首次消费、共享部署及全历史来源/完整公共制品能力仍未验收，不整体关闭 D7/G2 [P运行/原反馈首用](tasks/P/TASK-P-03-002.md#verification)已验生产适配、两模式/三来源、终身唯一/暂停保护/精确归档后清理和原读、S/H/B共享回归；日常G3、G6独立出口及完整公共能力仍未验收。 |
| ISSUE-004 | SECURITY | HIGH | D5个人Linux/profile的自定义检查/正式运行、G4清理保护及G5独立安全出口PASSED；完整部署边界仍待验证 | S-04/05、自定义策略P/H/B；多租户、跨平台及生产启用门槛 | OPEN | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification)；原G1/G3独立证据沿REV-006/008 | 本轮独立86项OS/容量/协议/兼容及2项真实断连/自然120秒回收通过，G4/G5清理和H链独立复验通过；ISSUE-025～028已关闭，候选192KiB/事件8MiB及既有OS限额、双端授权、默认关闭保持。SDK计数仅API契约；不等于完整隔离部署、跨平台、多租户或全站IAM通过 |
| ISSUE-005 | CAPABILITY_GAP | HIGH | P/H核算、B风险、D8理论/实际归因及S原件消费已首用，完整来源和公共能力仍有缺口 | P-02/04～07、H、B、S；D8明示隔离范围无当前阻塞，完整来源/公共能力仍后续 | OPEN | [TASK-REV-013](tasks/integration/TASK-REV-013.md#verification)；实现沿P-05/06、H-08及S-07任务 | G5独立审查/真实集成及D8适用出口PASSED，修复高NAV舍入误拒绝、ACCOUNT不一致状态消费和类别/UNKNOWN贡献汇总；S保持所属原件编排、无重复账本/绩效内核。历史分类、真实基准/行情口径全覆盖及完整公共能力继续补证，不整体关闭 |
| ISSUE-006 | TEST_GAP | HIGH | 既有测试存在失败、错误及超时，不能认定 M/A 全量通过 | A-05/06/10～14及共享能力复用；阻止对应范围通过结论，不阻塞本次文档 | OPEN | 未立项 | [A 配置 I-10/11](../knowledge/modules/A/03-04-issues.md)、[A 分析 I-12/13/16](../knowledge/modules/A/03-05-issues.md)、[工程历史记录](../bootstrap/BASELINE.md)；区分夹具失配、环境故障及真实缺陷后复跑 |
| ISSUE-007 | TECH_DEBT | HIGH | M 同版本可变、当前 handler/映射、回调无可靠投递/终态防重；不具历史重放和全链路事务保证 | M-01/05～09；不得把采集任务直接当投资运行平台 | OPEN | 未立项 | [M 配置 Q-01～13](../knowledge/modules/M/03-01-issues.md)、[M 执行 E-02～12](../knowledge/modules/M/03-02-issues.md)；复用受影响链路前核验，独立修复与回归后关闭 |
| ISSUE-008 | CAPABILITY_GAP | MEDIUM | M-04 规则管理未接通，ruleCodesJson 不自动形成执行规则 | M-01/04/06；仅使用清洗规则的场景受阻，不是全部投资模块前置 | OPEN | 未立项 | [M-04](../knowledge/modules/M/M-04.md)、M 执行 E-06；规则定义/版本/绑定/执行闭环验收 |
| ISSUE-009 | DEFECT | MEDIUM | 既有页面与服务契约存在静态缺口：视图字段、追溯 URL/字段、监控筛选等 | A-01/04、M-08/09；阻止相关页面闭环验收 | OPEN | 未立项 | [A 配置 I-02～04](../knowledge/modules/A/03-04-issues.md)、[M 查询 E-02～09](../knowledge/modules/M/03-03-issues.md)；隔离 HTTP/页面复现、修复与回归 |
| ISSUE-010 | DECISION | HIGH | A混合条件正式语义已确认先AND再OR，并同步A概要对应条文 | A-10/11、S复用条件语义；旧配置/制品和持久结果不迁移、不重算 | CLOSED | [TASK-S-03-002](tasks/S/TASK-S-03-002.md#verification) | [确认决定](../decisions/2026-12-24-condition-precedence.md)、[A分析I-11](../knowledge/modules/A/03-05-issues.md)；用户确认、设计/契约同步及Java/Python反例回归均完成 |
| ISSUE-011 | SECURITY | HIGH | 现有缓存/历史结果与部分来源无用户维度，模板鉴权入口不能证明全平台对象授权 | A-06/13及新 S/B/H 结果；共享使用与部署开放前核验 | OPEN | 未立项 | [A 查询 I-03](../knowledge/modules/A/03-06-issues.md)、[安全规范](../standards/security.md) SEC-Q1；H G1仅服务器配置个人owner+日常/历史守卫，客户端伪造归属拒绝已验，不构成多用户可信主体或全平台IAM；开放共享部署前仍须明确对象授权及隔离验证 |
| ISSUE-012 | ENVIRONMENT | MEDIUM | D1浏览器→Gateway→P/M/A/Python→持久快照/页面原读已补证；完整M采集/A发布与供应商live覆盖仍未验 | D1隔离用例具备真实链证据，原G1任务仍PAUSED；剩余环境覆盖不得外推全模块/生产使用 | IN_PROGRESS | [TASK-P-01-001](tasks/P/TASK-P-01-001.md)、[TASK-INT-001](tasks/integration/TASK-INT-001.md#verification) | 2026-12-22：28项Java（含P集成22）、19项Python、14次真实Chrome经生产Gateway到同一隔离P/M/A查询切片/Python，页面整页重载后按原ID/日期/18位净值对账SQL；主档基础CRUD/复制/归档有页面和DB证据。外部权益仍为fixture、M/A发布批次为隔离种子，不冒报完整采集发布/live；TASK-INT-001独立复审PASSED且任务DONE，原G1不自动恢复或关闭 |
| ISSUE-013 | DECISION | MEDIUM | D5已复用Bubblewrap/libseccomp/Python、sealed memfd、guardian及research持久化完成明示范围；全局部署/存储和多租户决定仍保留 | 当前个人Linux/profile适用出口通过，生产启用/跨平台/全局部署仍须另获授权和验证，默认关闭 | OPEN | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification)、[TASK-REV-008](tasks/integration/TASK-REV-008.md#verdict) | 未引入新服务/镜像/对象存储/控制权限；固定profile、双端授权和真实资源/回收证据见任务及[契约](../contracts/strategy-custom-check-v1.md)。G2/G3及G4/G5明示功能完成不代替全局部署或多租户安全决定 |
| ISSUE-014 | DECISION | MEDIUM | M/A 设计分别为 review/draft，完整性验收与修订权威源需明确 | 阻止未确认M/A剩余功能编码及最终验收；不阻止授权后的静态核验，不否定已有能力 | OPEN | [TASK-KNW-012](tasks/common/TASK-KNW-012.md#handoff)（D9/G1 PLANNED） | [ARCH-Q2](../standards/architecture.md#arch-q2)、[PROJECT 输入](../context/PROJECT.md#evidence)；G1提交具体功能/来源差异和建议验收材料，须明确确认有效设计来源及变更依据。D9规划不等于范围批准，本次不关闭 |
| ISSUE-015 | TECH_DEBT | LOW | 高频Context失时导航已按实际P/H/S入口修正；真实开发后的加载效率/长期维护效果尚待验证 | 不阻止明确授权范围；静态审计不能代替真实业务流程验收 | OPEN | [TASK-KNW-005](tasks/common/TASK-KNW-005.md) | 2026-12-23已完成结构/引用检查及G2前后只读模拟；保留其他旧模块/标准历史边界，不声称全仓现状均重验。下一次获授权真实开发按更新流程验证后再判关闭 |
| ISSUE-016 | DECISION | MEDIUM | D6 G1～G6已分别获用户授权并完成，原D6后续组授权门槛已解除 | 关闭仅限D6授权事项；不包含D7规划、后续任务或生产启用 | CLOSED | [TASK-REV-011交接](tasks/integration/TASK-REV-011.md#handoff)、[D6计划](plans/TASK-KNW-008.md) | 2026-12-27 TASK-REV-011获明确开发/测试/收尾授权并DONE，D6明示范围出口PASSED；旧G2～G6待授权表述被实际授权/成果取代。当前无活动任务，下一业务/规划仍须新授权；P-01仍PAUSED、REV-001未启动，无stage/commit/push/生产启用授权 |
| ISSUE-017 | TECH_DEBT | MEDIUM | 结果留存/规模、A 详情占位和来源诊断仍有缺口 | A-07～09/13～15、未来 S/B/H 查询 | OPEN | 未立项 | [A 分析 I-01～10/14](../knowledge/modules/A/03-05-issues.md)、[A 查询 I-01～09](../knowledge/modules/A/03-06-issues.md)、GAP-09；按调用场景补证，任务修复与结果规模验证 |
| ISSUE-018 | ENVIRONMENT | LOW | GitNexus索引仍有异常UID/错连、超大文件和动态/跨语言漏边 | 图仅辅助定位，current及空边不能证明语义完整；源码/正式契约/真实测试补核 | OPEN | [TASK-REV-013图证据](tasks/integration/TASK-REV-013.md#graph)；历史沿S-07/H-08/REV-012 | G5单writer index-only/PDG成功，同HEAD4b37781、schema4/runner=current、incompleteReasons=[]；74,867节点/253,802边/1,338流程，graph/FTS可用、vector不可用。D8比较99文件/203符号/1322流程与修复all 21文件/9符号/1049流程均critical且有错连/漏边；最终account_analysis控制边total0不能证明守卫，超512KiB集成测试以源码/实跑补核。生产修复已入图，管理/模块知识及浏览器断言10项漂移不为消除stale重建，不因刷新关闭 |
| ISSUE-019 | DATA_GAP | HIGH | 原独立拆股来源缺口已按用户取消该范围正式关闭，未声称来源具备拆股覆盖 | D1/G4及后续验收只处理分红、送股、转增；真实供应商覆盖仍需G5核验 | CLOSED | [TASK-KNW-002](plans/TASK-KNW-002.md)发现；[TASK-P-04-001](tasks/P/TASK-P-04-001.md)实施 | 2026-12-22用户明确“不再考虑拆股，只对分红、送股、转股进行处理”，依据见[范围决定](../decisions/2026-12-22-d1-corporate-actions.md)。G4分红/送转、去重/冲突/参考价拒绝及真实Python HTTP验证通过，外部源为fixture；此次关闭依据为授权调整，非拆股来源已补齐 |
| ISSUE-020 | DATA_GAP | HIGH | H-04正式基线原包含独立拆股，BD-11及P适配没有独立拆股倍数来源 | 影响D2/G2权益范围完整交付及D2适用验收；D1决定不自动适用于H | CLOSED | [TASK-H-03-001](tasks/H/TASK-H-03-001.md) | 2026-12-22用户确认H-04本次只处理分红、送股、转增并排除独立拆股；依据见[H公司行为范围决定](../decisions/2026-12-22-h-corporate-actions.md)。此关闭为正式范围调整，不声称独立拆股来源已补齐；其余来源覆盖仍按G2/G5任务验证 |
| ISSUE-021 | DEFECT | MEDIUM | 委托预览与提交曾未绑定服务端报价/生效日；已增加指纹及过期拒绝 | H-03委托确认；本次G2缺陷已修复并验证 | CLOSED | [TASK-H-03-001](tasks/H/TASK-H-03-001.md)、[TASK-H-03-003](tasks/H/TASK-H-03-003.md) | 2026-12-22：003直接复核同步后锁内version/指纹重算、同event原响应和前端带回指纹；50项Java回归包含行情/生效日变化拒绝，Chrome真实提交及重载再次通过。未把任务内验证扩大为部署安全验收 |
| ISSUE-022 | DATA_GAP | HIGH | H实际日线及权益输入此前缺少可复现的真实来源核验 | D2/G2选定来源验证缺口已补齐；不是全市场采集完整性验收 | CLOSED | [TASK-H-03-003](tasks/H/TASK-H-03-003.md) | 2026-12-22：600000.SH指定7月/12月窗口经本机M元数据、生产DatasetReadService和AccountMarketService及既有ts_provider实读；分红参考价8.89、收盘估值8.85通过，12-22缺价且无停牌证据时明确拒绝。真实历史转增字段、78行响应和局限保留于脱敏样本；截断/重复冲突/未知公告由确定性测试验证。纠正此前把全标的水位、其他标的或公告时分精度无条件设为本任务门槛的表述；没有声称全市场或完整采集发布已验证 |
| ISSUE-023 | TEST_GAP | MEDIUM | H页面此前未覆盖到期成交后订单、持仓及资金原事实重载 | G2页面闭环缺口已由真实页面及隔离数据库解决 | CLOSED | [TASK-H-03-002](tasks/H/TASK-H-03-002.md)、[TASK-H-03-003](tasks/H/TASK-H-03-003.md) | 2026-12-22：002补Chrome→Vite→Gateway→H→Python/隔离MySQL成交重载；003完整50项回归含该页面方法，并在页面小数股修复后再次定向通过，新增0.5股卖出/零数量拒绝/取消释放冻结。API、SQL及页面原事实一致；页面行情仍为隔离种子，真实来源样本另见003 |
| ISSUE-024 | DEFECT | HIGH | PENDING卖单无现金预留时可绕过账户停用守卫 | H-01/D2出口缺陷已修复并独立验证 | CLOSED | [TASK-INT-002](tasks/integration/TASK-INT-002.md)、[TASK-REV-002](tasks/integration/TASK-REV-002.md) | 2026-12-23：原失败期望40901实际0；锁内补本户PENDING检查。REV-002独立复跑68项H/P真实共享回归，含拒绝时账户版本/冻结不变、取消后停用成功，结果通过；D2适用出口解除 |
| ISSUE-025 | SECURITY | HIGH | G1服务死亡回收修复经REV-006独立验证通过 | S-04候选检查；解除本问题对G1放行/G2立项的阻塞，其他阶段门槛保留 | CLOSED | [TASK-FIX-001](tasks/S/TASK-FIX-001.md#handoff)、[TASK-REV-006](tasks/integration/TASK-REV-006.md#verification) | 2026-12-25原2ms/3秒回归20/20，五死亡窗口15/15及subreaper后spawn前窗口5/5、真实断开、FD/锁所有权和独立watchdog通过；断言均先于测试清理。最终Python60项/Java112项通过；REV-005历史失败保留 |
| ISSUE-026 | DEFECT | MEDIUM | Python原始UTF-8严格JSON及schemaVersion整数token修复经REV-006独立通过 | S-04直接Python检查；解除本问题的G1严格协议等待条件 | CLOSED | [TASK-FIX-001](tasks/S/TASK-FIX-001.md#handoff)、[TASK-REV-006](tasks/integration/TASK-REV-006.md#verification) | 2026-12-25原4失败子场景及嵌套/转义重复键、类型/非有限数/超限/深度/脱敏拒绝通过，非法信封执行器零调用；恰好192KiB/合法整数兼容，Java真实链通过。HTTP执行器替代与OS证据分列 |
| ISSUE-027 | DEFECT | HIGH | G3完整事件共用候选192KiB导致合法规模失败；FIX-002独立8MiB UTF-8预算及2.1.1固定构建已由REV-008独立复验 | S-05正式自定义阶段/完整/综合；G3容量阻塞解除，非已证实OS逃逸 | CLOSED | [TASK-REV-008](tasks/integration/TASK-REV-008.md#verdict)、[TASK-FIX-002](tasks/S/TASK-FIX-002.md#verification)、[原R1](tasks/integration/TASK-REV-007.md#findings) | 2026-12-26最终Python86项、正式大输入断开/自然120秒2项、额外100个pre-bwrap窗口、Java135项及前端3文件通过；25旧制品/24旧模板不变，候选/OS限额保留。首轮间歇失败、已修正测试分类缺陷及历史归因限制主存REV-008，未删除失败。FIX/原G3明示范围DONE；后续G4/G5及D5适用出口见TASK-INT-003，不扩为整个模块完成 |
| ISSUE-028 | TEST_GAP | HIGH | S制品gate内等待H远程事务行锁的放大链已用NOWAIT业务拒绝收敛并独立复验 | 原G4/D5-G5阻塞解除；未来环境适配仍遵守gate内不得等待远程所属行 | CLOSED | [TASK-INT-003](tasks/integration/TASK-INT-003.md#verification)、[TASK-S-04-004](tasks/S/TASK-S-04-004.md#handoff) | 2026-12-26独立30方法中G4七/G5五通过；真实慢advance/adopt期间bind、invalidate、runtime停止及claim均3秒内40901 HISTORICAL_STATE_BUSY，无半修订/实例、claim仍PENDING/零run，无关digest清理先于H释放完成。账户/绑定独立锁竞争通过；独立源码审查未确认阻塞缺陷。整个短事务回滚，H资产事务/锁序保持；详细初败及最终证据主存INT-003 |
| ISSUE-029 | DEFECT | MEDIUM | B-01列表与详情共享请求世代导致慢详情翻页丢失，已由FIX-003修复并经REV-010独立通过 | 解除本问题对G1的阻塞，完整B-01/D6剩余范围保留 | CLOSED | [TASK-REV-009](tasks/integration/TASK-REV-009.md#findings)、[TASK-FIX-003](tasks/B/TASK-FIX-003.md#verification)、[TASK-REV-010](tasks/integration/TASK-REV-010.md#verification) | 2026-12-26真实21版本Chrome/Element Plus→Gateway→隔离SQL，详情延迟/翻页/返回及三种交叉过期场景通过，原快照、按钮恢复、明确1.0.20提交/精确金额/原ID重载一致；Node9项、共享S三文件及构建通过。REV-009历史FAILED保留，最终R1复验PASSED；原G1和FIX已DONE，非整个B/D6完成 |
| ISSUE-030 | DEFECT | HIGH | P合法全仓原快照权重舍入合计微大于1，后续Runner准备误拒绝 | 原持续理论闭环阻塞已解除；原估值/权重不改 | CLOSED | [TASK-REV-012 R1及复验](tasks/integration/TASK-REV-012.md#verification) | P适配从原endValue/netValue以DOWN18投影、现金取精确余数并核价值合计；原HALF_EVEN快照保留。五成员NAV1.2、原权重和1.000000000000000001经次日收盘/开盘真实Runner通过，P lens独立复核无剩余阻塞。 |
| ISSUE-031 | DEFECT | MEDIUM | H“查看 S 原运行”跳转未注册路径 | 原日常H→S入口失效已解除 | CLOSED | [TASK-REV-012 R2及复验](tasks/integration/TASK-REV-012.md#verification) | 路径修正为/strategy-runtime并保留原instanceId；生产dynamicRoutes解析回归、前端lens独立复跑及完整main/App/router/菜单→Gateway实际点击/整页重载通过。 |
| ISSUE-032 | TEST_GAP | MEDIUM | S实现接入自动跳转断言与既有页面行为不一致 | 完整strategy-identity.test.cjs已知失败；不阻塞OPT-003已验证的列表/草稿/发布范围 | OPEN | [TASK-OPT-003验证](tasks/optimization/TASK-OPT-003.md#verification)；修复任务未立项 | HEAD原测试复现expected uploaded/actual initial；StrategyImplementationPage.admitted中的openDetail原已注释。本次未修改该生产逻辑，未将整文件报绿；后续明确接入后是否自动跳转的预期，再同步实现/测试并关闭。 |

## 2. 重要事项处理边界

<a id="history"></a>
## 历史背景及证据（按需读取）

以下为既有任务历史快照，不覆盖上表当前问题状态；后续结果更新上表对应行并链接任务，不继续追加重复工具流水。

ISSUE-024（DEFECT/HIGH，H-01，2026-12-23独立验证关闭）：INT-002发现原停用仅核验现金预留，PENDING卖单可绕过；修复前真实HTTP期望40901、实际0，退出1。AccountServiceImpl同账户锁内补本户PENDING检查，不改HTTP/表结构。REV-002接收串行交接，独立核查修复/调用方并复跑68项H/P共享回归通过，拒绝前后账户View不变、取消后停用成功，对账一致；原自检与最终独立证据分列于[D2报告](../acceptance/h-d2-review.md)，不删除原失败历史。

ISSUE-001：背景是 CAP-03 当前关注组/指数成员与 CAP-04/05 当前发布不能提供任意历史切片，CAP-07 的局部披露可见性也不冻结全部来源。影响阶段3的数据能力声明、阶段4历史适配和阶段6可信回测。当前文档任务不受阻；后续建议以明确的数据源、成员区间、预热长度和修订样本形成覆盖表及失败用例。需要确认可取得的真实历史数据范围；只有对应来源/区间及缺失拒绝验证通过才能解除相应阻塞，不允许用“平台已有数据”全局关闭。

ISSUE-002/005：按首次使用方拆分建设，不要求预先完成通用平台。阶段1需资产类别、权重、生效、参考价、公司行为与理论净值；阶段2需账户事务、成交核算及现金流调整收益与可选基准比较；阶段6补完整回测风险绩效；阶段8补归因/高级分析。建议复用来源和纯计算，分别保留 P 理论状态与 H 资产事实。需确认的是落地契约/来源覆盖，而非已经明确的09:15、股票交易及现金规则；关闭条件为各调用场景独立及真实集成证据齐备。

ISSUE-004/013：当前 Registry、BackgroundTasks 或静态 Python 检查不构成安全沙箱。阶段3只登记受信内置实现和固定制品依赖；任何上传/开发端自定义执行，包括检查中的试运行，都必须有真实隔离边界。建议阶段5完成受限实现接入及专项验收，再开放完整自定义回测。资源和存储选型由后续详细设计确认；关闭需直接/传递引用保护、越界访问拒绝、超限回收及失败不入账证据。

ISSUE-010：用户于2026-12-24确认混合条件先AND再OR；反例 `A OR B AND C` 在 A=TRUE、B=C=FALSE 时为TRUE。已同步A概要§6.5.3、S发布契约与[决定](../decisions/2026-12-24-condition-precedence.md)，Java/Python反例和混合组合回归通过，证据见关联任务；不改既有算法、不迁移旧配置或重算持久结果。

ISSUE-014：上述专项确认不等于M/A全部review/draft设计已获完整修订授权；其他功能的有效设计来源及最终验收依据仍待确认。

ISSUE-015/016（2026-12-21增量）：TASK-KNW-002已核验AGENTS及4项目Skills与INDEX的启动/授权/单任务/交接静态衔接，并修正CURRENT/STATUS已失时的工作区、DTO及知识入口事实。PROJECT/BUSINESS/DEPENDENCIES/能力复用映射等处仍有旧P-01知识链接及Development为空描述，本次不扩展修改其他知识；后续按授权对齐，并在真实开发/审查/交接中验证后再判断ISSUE-015关闭。用户已明确选D1作本次规划，不再把“只能先重建AGENTS/Skills”作为当前动作；首个业务实现及后续阶段仍须各自授权，不能以静态衔接通过宣称D0整体验收。

ISSUE-012/013的D1门槛：现有Java17/Maven3/Node可执行、research POM/迁移目录/网关路由可复用；未连接数据库、启动服务或验证迁移。系统python3实际3.8.10，不等同设计3.11，P-04前须选定已有适用环境。P-01授权后首步明确局部API/状态操作表/物理模型及隔离fixture；普通设计细节在任务内确定，重大架构/契约变化仍需确认，不提前引入新基础设施。环境真正阻止下一动作时才标相应任务BLOCKED，不因尚未执行业务验收全局阻塞。

ISSUE-019关闭说明：独立拆股仍不能等同送转比例，用户已明确取消本次D1要求；原V1.0及来源限制保留，适用关系见范围决定。算法验证与真实来源覆盖仍分开；缺失/冲突/截断/参考价不符不能作为无事件或零收益通过。G4任务完成不代表D1业务验收，G5继续核验已授权公司行为及真实数据范围；H/B依各自任务确认，不在本次建设。

2026-12-22 D2规划增量：用户本轮明确跳过TASK-REV-001并开展D2规划，该审查保持未启动，ISSUE-012的live及完整M采集/A发布覆盖不变。H自定义账户没有P/S/B对象硬依赖，首个账户/纯现金功能可以待授权启动；后续H消费日历、行情、权益时仍须按实际来源/资产/日期补证。ISSUE-020是H仍有效的正式范围与来源缺口，不推翻D1的ISSUE-019关闭依据，也不擅自换源或默认取消H拆股。G1的现金流前估值/份额最小事实首次建设，G2证券接入必须同步补真实估值路径，G4复用原事实算收益，避免外部资金流造成虚假收益。

2026-12-22 H G1增量：TASK-H-01-001已交付账户/纯现金任务范围，资金原子事务、幂等/并发/回滚、受控历史初始化隔离、真实份额HTTP和页面原账重载有证据。ISSUE-005/011/013仅处理上述子范围，不整体关闭；后续证券/收益、IAM及全局部署仍保留。ISSUE-018：Docker单writer刷新后H定义/context/PDG可查，AccountService impact LOW/4个直接依赖；detect_changes仅覆盖已跟踪差异，未跟踪H新增文件用实际清单补核，最终08:56:56Z索引同HEAD且CLI current；detect_changes为13文件10符号960流程/critical，误把测试专用account_failure_fixture重复连接到Publish/Get等生产链。新方法名impact还误连Python采集task，文件/类型/精确UID查询却not found；实际rg只有DataServiceClient声明及H服务调用，生产router不导入tests夹具，源码/39项回归和最终浏览器补核。图的DI/跨语言/旧staleness及增量符号映射限制未取消，不把critical噪声静默记为low。G2建议TASK已生成未启动；ISSUE-020需在授权G2开始前由H适用正式决定解决。

2026-12-22 H G2范围增量：用户确认 H-04 仅处理分红、送股、转增并排除独立拆股，正式范围依据见[决定](../decisions/2026-12-22-h-corporate-actions.md)，ISSUE-020关闭。BD-11可供适配的事件字段与披露时点仍须逐场景验证，关闭不等同真实供应商覆盖通过。

2026-12-22 H G2实现增量：首轮审查发现的账户版本同步顺序、失败诊断/及时重试和非零费用账务闭环已修正，零现金持仓估值/缺价拒绝有用例。随后补预览指纹及账户级同步诊断，Java/P隔离回归50项通过、Python21项和前端构建通过。后续TASK-H-03-003已复核原实现、补真实Dataset/provider选定样本及缺失拒绝，并重跑页面。ISSUE-021/022/023当前均CLOSED，依据见上表；本轮G2范围完成，fixture与真实来源证据分列，不外推全市场、完整M/A采集发布或D2阶段验收。

## 3. 维护约定

新增跨任务问题前检索本表和来源条目；同源问题合并到既有编号，局部细节保留任务文件。问题状态只在本文件维护，STATUS 仅记录阻塞及编号。严重程度不自动使所有关联模块 BLOCKED：只有明确选定的下一步被阻止时，才在 STATUS / 任务中设置阻塞并给出解除条件。

RESOLVED 记录实际措施及待验证项；验证通过或正式接受范围调整后才 CLOSED，并补日期、证据和责任任务。DEFERRED 必须记录接受依据、风险承担范围、恢复触发点；重现问题恢复 OPEN，不复用编号。已失效的旧“docs 全部被忽略”记录保留在历史证据，不作为当前问题重复登记；本次新增文档的跟踪情况见 CURRENT。

2026-12-23 H-06图证据增量（ISSUE-018）：当前窗口未暴露专用GitNexus MCP工具，使用固定/workspace的Docker CLI，单writer已将索引刷新至106e7b1并纳入新增快照源码。服务类impact的UNKNOWN/0调用已用Controller、资金/证券Service、定时Job及前端真实引用补核。最终detect_changes报告17文件42符号、1085流程/critical，getAccountSnapshots误连多处无关get/发布流程，且Git diff型检测未覆盖所有未跟踪新增文件；通过实际新文件清单、源码、契约和真实H/P回归补核。保留图下界/跨语言及截断限制，不以工具结论替代业务验证。

2026-12-23 H-07图证据增量（ISSUE-018）：MCP本轮可用，启动完成list_repos/query/context及接口影响核验；Docker单writer已将源码索引刷新到实际HEAD e89cc6e，53606节点/333383边/1107流程。CLI detect_changes报告16个已跟踪变更文件、20符号、1097流程/critical，将calculateAccountReturns误连Publish/Get/RestoreNode等无关流程；未跟踪新源码按Git清单、实际路由/调用及真实回归补核。索引还明确提示跨语言字段不推断和入口/分支预算截断；不将critical噪声重写为低风险，不以图缺边证明无调用。最终内容漂移及验证证据见[TASK-H-07-001](tasks/H/TASK-H-07-001.md#handoff)。

2026-12-23 D2/G5索引（ISSUE-018）：MCP可用但旧staleness缓存仍可能报behind；末次增量失败退出1，标记incremental-in-progress，0流程/low结果不可信。仅重建派生索引成功，status同HEAD 367d724、runner/contentDrift=current、无incompleteReasons；完整图最终detect_changes为15文件/42符号/4流程/medium。此前文档/DI误连critical与不完整图低估均保留事实，以H真实调用及68项共享回归补核；收尾只变Markdown，不将工具恢复当业务验收。详见TASK-INT-002§21。

2026-12-23 REV-002索引增量（ISSUE-018）：MCP启动可用，增量刷新退出0且CLI current仍出现方法UID空字节/精确方法not found，随后MCP transport closed，不采信异常图。单writer完整重建派生索引成功后status方法可定位，impact有AccountController.status直接依赖但为lower-bound；CLI锚定215～235行CDG返回7条守卫控制边，接口5个直接依赖以源码补核。最终detect_changes为15文件/45符号/4流程/medium；收尾仅文档漂移。status=current不能替代实际符号完整性核验；既有截断/跨语言/DI限制继续OPEN，详见REV-002交接。

2026-12-23 D3规划核验（ISSUE-018）：本窗口专用MCP工具及资源未暴露；Docker CLI启动索引367d724/stale，单writer index-only/PDG增量刷新退出0，索引到893347b（04:54:59.172Z），runner/contentDrift=current、无incompleteReasons。query仍有邻接采集定义及不符的自动名称，精确Java MetricAnalysisService UID context仍附无关status流程，实际归属用源码补核，不将current当图语义完整保证。仅规划文档变化，未修工具或关闭问题。

2026-12-23 D3/G1实现增量（ISSUE-003/013/018）：TASK-S-04-001已建设research所属版本/独立字节/检查表、受信JSON制品束、双端严格声明核对及原字节保留；不引入通用制品平台或对象存储，不关闭模板/策略传递引用、Runner和D5清理缺口。S最终Java50、Python11及真实Chrome/HTTP/SQL链通过开发自验，P/H共享回归见任务§12；未执行独立task-review或D3整阶段验收。MCP本窗口未暴露，Docker最终index-only/PDG刷新退出0至54833fd（07:16:30.469Z，51,916节点/113,757边/1,122流程），runner=current且无incompleteReasons，源码/测试已纳入，之后仅收尾Markdown漂移。detect_changes请求未获执行批准，记NOT_RUN且不重试，不冒充通过；工具语义/跨语言/DI及入口/分支预算截断限制继续OPEN，以源码/实际清单/真实测试补核。
