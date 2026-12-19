# 开发状态

更新日期：2026-12-19（Asia/Shanghai）；初始全面盘点源码基线 master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19；D1 专项复核基线 e72c560650127848b5f4e1b61075525e363f1340，范围见 §6。状态规则唯一入口为 [INDEX](INDEX.md#states)，本文件是模块/公共能力状态的主要维护位置；任务状态见具体任务文件。

## 1. 证据及更新口径

覆盖 6 域、17 子系统、54 模块（M 9、A 15、P 8、S 8、B 6、H 8）。编号/名称取自三份正式需求 §8.3，并与 [BUSINESS](../context/BUSINESS.md#modules) 对照。M/A模块知识中的“本次测试”属于各文档历史核验；初始盘点只复核记录及代表源码。2026-12-19新增P-01研究主档实现及实际测试，范围见§6及对应任务，不提升其他M/A模块验证结论。

UNVERIFIED 表示已见主体代码，但尚缺全部正式范围的完整性核验；PARTIAL 表示有明确未实现/不符合的正式范围。不能仅因运行未验收就判断代码未实现；反之不能因主体存在就标 IMPLEMENTED。初始盘点无业务任务，最近任务用“—”；后续按实际建档增量关联，PLANNED 不表示已实施。历史 03-01～06 属知识核验批次，不伪装成新任务编号。

UNKNOWN 表示未能确认该维度的历史完整证据；PARTIAL 仅表示已完成部分验证范围，可能伴随失败/未完成项，不能推断全模块通过。FAILED 表示已有相关验证未通过，见具体来源；修复后必须重新核验。历史证据仍受基线、夹具、临时实例限制。未开始的新模块三维验证为 NOT_RUN。阻塞 NONE 仅表示没有阻止当前已授权工作的明确阻塞，不证明未来任务已 READY；条件性门槛见 ISSUES。

## 2. 数据采集与管理 M

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
|---|---|---|---|---|---|---|---|---|
| M-01 | 采集任务管理模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [M-01](../knowledge/modules/M/M-01.md) §3/10/11；版本改写、引用/配置约束、自动匹配缺口；邻接测试不证明同步/确认闭环，ISSUE-012 |
| M-02 | 数据主题管理模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [M-02](../knowledge/modules/M/M-02.md)；树/引用保护、目录任务范围不足，无专用运行证据，ISSUE-012 |
| M-03 | 数据类型管理模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [M-03](../knowledge/modules/M/M-03.md)；类型/引用/发布/绑定约束不足，下游元数据测试不验收管理功能，ISSUE-012 |
| M-04 | 清洗规则管理模块 | PARTIAL | PARTIAL | UNKNOWN | UNKNOWN | NONE | — | [M-04](../knowledge/modules/M/M-04.md)；仅编码存储及基础引擎，历史纯函数探针覆盖执行片段，规则主档/版本/下发未闭环，ISSUE-011 |
| M-05 | 执行调度模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [M-05](../knowledge/modules/M/M-05.md)；参数、启用/归属、抢占/交易日和冻结不足，ISSUE-012 |
| M-06 | 任务执行模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [M-06](../knowledge/modules/M/M-06.md)；有采集流水线，规则下发、持久恢复/回调、跨批失败语义不足，未验真实采集，ISSUE-011/012 |
| M-07 | 状态结果管理模块 | PARTIAL | PARTIAL | UNKNOWN | UNKNOWN | NONE | — | [M-07](../knowledge/modules/M/M-07.md)；元数据局部测试有证据，回调幂等/终态、快照登记、留痕不足，ISSUE-012 |
| M-08 | 查询管理模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [M-08](../knowledge/modules/M/M-08.md)；统一入口/条件/摘要/概况及结构化留痕不全，邻接读取测试不替代查询验收，ISSUE-013 |
| M-09 | 追溯管理模块 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [M-09](../knowledge/modules/M/M-09.md)；路由/URL/展示字段、规则/历史结果链不完整，无追溯专用验证，ISSUE-013 |

## 3. 数据应用与分析 A

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
|---|---|---|---|---|---|---|---|---|
| A-01 | 应用场景管理 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [A-01](../knowledge/modules/A/A-01.md)；静态入口、排序消费、校验及引用保护不足，无专用测试，ISSUE-014 |
| A-02 | 关注标的管理 | PARTIAL | PARTIAL | UNKNOWN | UNKNOWN | NONE | — | [A-02](../knowledge/modules/A/A-02.md)；仅范围适配局部 Mock 证据，多组保存/删除及身份约束缺口，ISSUE-014 |
| A-03 | 应用指标配置 | UNVERIFIED | PARTIAL | UNKNOWN | UNKNOWN | NONE | — | [A-03](../knowledge/modules/A/A-03.md)；来源/单位/引用主体已有，局部计划/元数据验证；CRUD 全范围、来源变化及真实链仍待核验；投资历史版本属新增要求，ISSUE-002/009 |
| A-04 | 视图配置管理 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [A-04](../knowledge/modules/A/A-04.md)；字段契约/入口/场景及默认项约束不足，无真实验证，ISSUE-014 |
| A-05 | 指标规则管理 | UNVERIFIED | PARTIAL | FAILED | UNKNOWN | NONE | — | [A-05](../knowledge/modules/A/A-05.md)；主体与局部测试已有，完整性未认证；生命周期临时库测试及浏览器有失败，不推断全为代码缺陷，ISSUE-009 |
| A-06 | 标的标签管理 | UNVERIFIED | PARTIAL | FAILED | UNKNOWN | NONE | — | [A-06](../knowledge/modules/A/A-06.md)；定义/来源/汇总主体已有，TagIntegration 年度增长单位场景出错，ISSUE-009 |
| A-07 | 市场概览 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [A-07](../knowledge/modules/A/A-07.md)；行业/概念/自选概览、按钮及导航有缺口，无专属验收，ISSUE-015 |
| A-08 | 股票详情 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [A-08](../knowledge/modules/A/A-08.md)；风险占位、关联聚合及财务历史时点限制，无专属运行证据，ISSUE-015 |
| A-09 | 指数详情 | PARTIAL | UNKNOWN | UNKNOWN | UNKNOWN | NONE | — | [A-09](../knowledge/modules/A/A-09.md)；日期参数/total/缓存/估值来源限制，HTTP 超时不算通过，ISSUE-009/015 |
| A-10 | 条件筛选 | PARTIAL | PARTIAL | UNKNOWN | UNKNOWN | NONE | — | [A-10](../knowledge/modules/A/A-10.md)；Java/Python 及前端局部通过；前端套件导入 A-11 旧 copyRule 用例失败不等于筛选断言失败，混合逻辑差异仍待裁决，ISSUE-008/009 |
| A-11 | 指标排行 | UNVERIFIED | FAILED | UNKNOWN | UNKNOWN | NONE | — | [A-11](../knowledge/modules/A/A-11.md)；主体排序已有，完整符合性待核验；copyRule 旧测试失败，共享逻辑有待确认差异，ISSUE-008/009 |
| A-12 | 标的对比 | PARTIAL | FAILED | UNKNOWN | UNKNOWN | NONE | — | [A-12](../knowledge/modules/A/A-12.md)；后端身份、前端精度有限，旧添加契约测试失败，ISSUE-009/015 |
| A-13 | 分析记录与结果回看 | UNVERIFIED | PARTIAL | PARTIAL | UNKNOWN | NONE | — | [A-13](../knowledge/modules/A/A-13.md)；原结果主体已有，完整符合性待核验；临时 MySQL/Redis 局部通过，前端导入 A-11 旧用例失败不等于回看断言失败，ISSUE-009/010 |
| A-14 | 提醒与标签来源查询 | PARTIAL | PARTIAL | FAILED | UNKNOWN | NONE | — | [A-14](../knowledge/modules/A/A-14.md)；查询/依据主体已有，最近提醒迟到响应保护不足，标签年度场景未通过；不将消息中心列为本期欠交，ISSUE-009/015 |
| A-15 | 数据来源与计算依据查询 | PARTIAL | PARTIAL | UNKNOWN | UNKNOWN | NONE | — | [A-15](../knowledge/modules/A/A-15.md)；计算证据局部通过，市场说明/来源关联/缺失原因展示不足，ISSUE-015 |

## 4. 新增投资模块 P/S/B/H

初始按[任务核验记录](tasks/common/TASK-KNW-001.md#3-现状复用及影响分析)检查实际工程，未找到对应实体、业务服务、页面或迁移；当时invest-research仅有工程骨架，通用选择/计算能力及工程目录不计为投资模块部分实现。2026-12-18的D1规划只建立首项任务；2026-12-19先后交付P-01研究主档、P-02当前范围/静态约束及P-03纯权重，当前范围及剩余功能如下表，不能沿用初始“其他投资模块未开始”结论。前置问题通过路线的阶段门槛引用，不把全部规划功能登记成问题或统一标 BLOCKED。

| 模块编号 | 模块名称 | 实现状态 | 独立验证 | 集成验证 | 业务验收 | 阻塞 | 最近任务 | 证据或剩余范围 |
|---|---|---|---|---|---|---|---|---|
| P-01 | 组合主档管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-P-01-001](tasks/P/TASK-P-01-001.md)（DONE） | [P-01知识](../knowledge/modules/P/P-01.md)、[真实证据](../acceptance/TASK-P-01-001.md)；D1研究主档及本任务三维场景通过；G4真实配置版本/确认联验已通过；仍缺G5完整目标历史查看及D7策略/账户关联，未做全模块独立验收 |
| P-02 | 资产配置管理 | PARTIAL | PARTIAL | PARTIAL | PARTIAL | NONE | [TASK-P-02-001](tasks/P/TASK-P-02-001.md)（DONE） | [P-02知识](../knowledge/modules/P/P-02.md)、[真实证据](../acceptance/TASK-P-02-001.md)；D1-G2候选/排除/比例及静态冲突范围通过；仍缺G6指标准入/适用排除，G3最终权重/行业纯校验已由G4实际接入确认链，未验全模块/D1 |
| P-03 | 组合构建 | PARTIAL | PARTIAL | PARTIAL | NOT_RUN | NONE | [TASK-P-03-002](tasks/P/TASK-P-03-002.md)（DONE） | [P-03知识](../knowledge/modules/P/P-03.md)、[G4证据](../acceptance/TASK-P-03-002.md)；G3纯计算及G4三模式真实HTTP/实际行业/手工预览确认/不可变配置目标已交付，Java40/Python67/真实集成28（含3条页面）通过；G7真实评分市值和D7策略仍未建，全模块/全D1验收未完成 |
| P-04 | 组合持仓管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-P-04；[覆盖及前置](ROADMAP.md#coverage) |
| P-05 | 组合调仓管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-P-05；[覆盖及前置](ROADMAP.md#coverage) |
| P-06 | 组合绩效分析 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-P-06；[覆盖及前置](ROADMAP.md#coverage) |
| P-07 | 组合结构分析 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-P-07；[覆盖及前置](ROADMAP.md#coverage) |
| P-08 | 收益归因分析 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-P-08；[覆盖及前置](ROADMAP.md#coverage) |
| S-01 | 策略主档管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-S-01；[覆盖及前置](ROADMAP.md#coverage) |
| S-02 | 策略模板管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-S-02；[覆盖及前置](ROADMAP.md#coverage) |
| S-03 | 策略参数与版本管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-S-03；[覆盖及前置](ROADMAP.md#coverage) |
| S-04 | 策略逻辑配置 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-S-04；[覆盖及前置](ROADMAP.md#coverage) |
| S-05 | 策略实现管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-S-05；[覆盖及前置](ROADMAP.md#coverage) |
| S-06 | 策略执行管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-S-06；[覆盖及前置](ROADMAP.md#coverage) |
| S-07 | 策略决策管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-S-07；[覆盖及前置](ROADMAP.md#coverage) |
| S-08 | 策略运行分析 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-S-08；[覆盖及前置](ROADMAP.md#coverage) |
| B-01 | 回测任务管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-B-01；[覆盖及前置](ROADMAP.md#coverage) |
| B-02 | 历史策略执行 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-B-02；[覆盖及前置](ROADMAP.md#coverage) |
| B-03 | 模拟成交与账户核算 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-B-03；[覆盖及前置](ROADMAP.md#coverage) |
| B-04 | 绩效评价 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-B-04；[覆盖及前置](ROADMAP.md#coverage) |
| B-05 | 交易明细分析 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-B-05；[覆盖及前置](ROADMAP.md#coverage) |
| B-06 | 回测结果管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-B-06；[覆盖及前置](ROADMAP.md#coverage) |
| H-01 | 模拟账户管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-H-01；[覆盖及前置](ROADMAP.md#coverage) |
| H-02 | 资金管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-H-02；[覆盖及前置](ROADMAP.md#coverage) |
| H-03 | 模拟交易管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-H-03；[覆盖及前置](ROADMAP.md#coverage) |
| H-04 | 公司行为管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-H-04；[覆盖及前置](ROADMAP.md#coverage) |
| H-05 | 持仓核算 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-H-05；[覆盖及前置](ROADMAP.md#coverage) |
| H-06 | 持仓快照管理 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-H-06；[覆盖及前置](ROADMAP.md#coverage) |
| H-07 | 账户收益分析 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-H-07；[覆盖及前置](ROADMAP.md#coverage) |
| H-08 | 多账户资产汇总 | NOT_STARTED | NOT_RUN | NOT_RUN | NOT_RUN | NONE | — | FR-H-08；[覆盖及前置](ROADMAP.md#coverage) |

## 5. 公共能力建设及验证状态

本表采用同一实现枚举；已有 CAP 的 PARTIAL 相对于目录中已说明的能力范围/限制，局部可直接复用不代表整项平台完成。未来能力未建编号时以名称管理，不预占编号；本次首建的CAP-13只覆盖实际已交付的纯权重契约。详细职责、入口及接口仍归 [能力目录](../knowledge/capabilities/INDEX.md)。

| 能力编号或名称 | 实现状态 | 验证状态 | 最近任务 | 问题编号 | 证据入口及限制 |
|---|---|---|---|---|---|
| CAP-01 工程基础协议与追踪 | UNVERIFIED | PARTIAL | [TASK-P-02-001](tasks/P/TASK-P-02-001.md) | ISSUE-010 | [工程能力](../knowledge/capabilities/engineering-and-frontend.md#cap-01)；研究主档/资产配置统一响应/校验/装配真实链通过，无完整鉴权/幂等证明 |
| CAP-02 前端选择、表达式与工作区 | PARTIAL | PARTIAL | [TASK-P-02-001](tasks/P/TASK-P-02-001.md) | ISSUE-009 | [前端能力](../knowledge/capabilities/engineering-and-frontend.md#cap-02)；研究主档/资产配置复用选择器、草稿/证据隔离及真实页面、旧指数范围回归通过，其余表达式/工作区局限不变 |
| CAP-03 标的身份与范围 | PARTIAL | PARTIAL | [TASK-P-02-001](tasks/P/TASK-P-02-001.md) | ISSUE-001 | [身份/范围](../knowledge/capabilities/identity-and-dataset.md#cap-03)；新增严格投资当前范围api/client及Python实际行业维度校验，G2真实SQL/HTTP与旧调用方回归通过；生产发布和历史成员仍未补齐 |
| CAP-04 Dataset 元数据与标准行 | PARTIAL | PARTIAL | — | ISSUE-001 | [Dataset](../knowledge/capabilities/identity-and-dataset.md#cap-04)；SQLite/元数据局部证据，非历史内容版本 |
| CAP-05 单位能力、表达式与求值 | PARTIAL | PARTIAL | — | ISSUE-008/001 | [求值](../knowledge/capabilities/metric-temporal-screening.md#cap-05)；Decimal/三态局部通过，混合逻辑待确认、历史输入待补证 |
| CAP-06 时间、日历与调度表达 | PARTIAL | PARTIAL | — | ISSUE-001/012 | [时间](../knowledge/capabilities/metric-temporal-screening.md#cap-06)；日历窗口可复用，cron 非交易日历 |
| CAP-07 筛选、排行与对比 | PARTIAL | PARTIAL | — | — | [业务计算](../knowledge/capabilities/metric-temporal-screening.md#cap-07)；局部服务验证，完整投资输入适配尚缺，按 ROADMAP 首用扩展 |
| CAP-08 上下文、缓存与分析快照 | PARTIAL | PARTIAL | — | ISSUE-003/010 | [结果](../knowledge/capabilities/execution-version-result.md#cap-08)；临时 MySQL/Redis 局部验证，非投资账本 |
| CAP-09 采集注册/执行/结果协议 | PARTIAL | UNKNOWN | — | ISSUE-003/012 | [执行](../knowledge/capabilities/execution-version-result.md#cap-09)；有后台受理/回调，非可靠投资任务服务 |
| CAP-10 字段/模板版本与运行快照 | PARTIAL | PARTIAL | — | ISSUE-002/012 | [版本](../knowledge/capabilities/execution-version-result.md#cap-10)；局部下游契约证据，非不可变代码/依赖库 |
| CAP-11 标签、提醒及计算依据 | PARTIAL | FAILED | — | ISSUE-009 | [依据](../knowledge/capabilities/execution-version-result.md#cap-11)；局部通过与 TagIntegration 错误并存 |
| CAP-12 详情指标/图表/区间表现 | PARTIAL | UNKNOWN | — | ISSUE-005/015 | [详情工具](../knowledge/capabilities/metric-temporal-screening.md#cap-12)；图表可局部用，价格表现/占位不构成绩效 |
| CAP-13 纯权重与硬约束计算 | IMPLEMENTED | PASSED | [TASK-P-03-002](tasks/P/TASK-P-03-002.md) | — | [能力知识](../knowledge/capabilities/portfolio-weight-calculation.md#cap-13)；五模式纯计算保持边界，G4三模式实际Java/Python与严格行业/确认首接通过，见[G4证据](../acceptance/TASK-P-03-002.md)；G7真实评分市值未接，不等于P-03模块完成 |
| 统一成交、核算及估值内核 | NOT_STARTED | NOT_RUN | — | ISSUE-004 | 投资技术设计 §11；H 首用、B 共享，状态隔离 |
| 不可变策略/实现/运行构建 | NOT_STARTED | NOT_RUN | — | ISSUE-002 | 投资技术设计 §3/7；S 发布及运行首用 |
| 统一策略 Runner/SDK 与可靠事件提交 | NOT_STARTED | NOT_RUN | — | ISSUE-003 | 投资技术设计 §4～6/12；S-06 首用 |
| 自定义代码受限执行 | NOT_STARTED | NOT_RUN | — | ISSUE-006 | 投资技术设计 §8；S-05 自定义首用 |
| 共享资金流绩效计算 | NOT_STARTED | NOT_RUN | — | ISSUE-005 | 投资技术设计 §13；B-04 首用，H/P 复用 |
| 投资持久明细与原结果查询 | NOT_STARTED | NOT_RUN | — | ISSUE-003 | 投资技术设计 §14/15；S 事件首用，B 扩展 |

## 6. 基础建设与阶段判断

2026-12-18：[TASK-COM-001](tasks/common/TASK-COM-001.md) 新增 invest-research api/client/server 工程骨架、启动类、独立配置及网关预留路由。骨架范围实现完成；Maven 全量 validate 和新模块依赖闭包 package 通过（跳过测试），不计为业务独立/集成/验收通过。CAP-01 新增使用方，既有完整性/验证状态保持原判定；P/S/B/H 30 模块继续 NOT_STARTED，真实 MySQL/Redis 与服务链路尚未验证。

工程盘点、GitNexus、24 份模块知识、公共能力识别、Standards 和 Context 均有现存文档及历史核验依据，不代表业务验收。Development 初始结果见 [TASK-KNW-001](tasks/common/TASK-KNW-001.md)。2026-12-18 D1 规划时复核：AGENTS、四个项目 Skills 及投资工程骨架已随 e72c560 纳入 Git；AGENTS/Skills 与 INDEX 静态联合核验通过，见 [D1 规划 §1](plans/D1.md#1-输入与现状核验)，ISSUE-018 据此关闭。此为后续证据，不改写历史任务的起始未提交事实。

2026-12-18的[D1规划](plans/D1.md)确立功能组安排并仅为首个任务建档，规划本身未提升业务状态。2026-12-19 [TASK-P-01-001](tasks/P/TASK-P-01-001.md)完成研究主档：JUnit 8项、前端状态6项、真实隔离集成8项（含浏览器1项）通过，构建及必要旧使用方回归通过。ISSUE-003的主档设计/持久化与ISSUE-016的隔离MySQL/Flyway/Redis/analytics/research/gateway链已有本范围证据；不覆盖后续版本/运行、生产数据发布、部署容量或其他D0子项。**D0全阶段及D1全阶段均未判完成**；P-01仍为PARTIAL，其余P/S/B/H未提升，docs共享限制仍在（ISSUE-017）。

2026-12-19 D1-G2：[TASK-P-02-001](tasks/P/TASK-P-02-001.md)交付当前资产配置、严格完整范围及静态规则。Java36项、前端状态11项、Python新旧接口9项、真实隔离集成16项（含两项实际页面）及必要旧回归通过，见[证据](../acceptance/TASK-P-02-001.md)。P-02仍PARTIAL；当时P-03尚未开始，下一建议TASK-P-03-001仅建档。其后G3已授权交付，见下条；D1全阶段仍未完成。

G2交付时GitNexus MCP可调用，Docker index-only/pdg更新到4161b64，graph/FTS available、runner current；精确源码及真实测试补核长连接旧提交/异常符号/流程预算等限制（ISSUE-019）。正式docs已由4161b64跟踪，部分必要测试仍被忽略，ISSUE-017按剩余范围保留OPEN。

2026-12-19 D1-G3：[TASK-P-03-001](tasks/P/TASK-P-03-001.md)完成五种纯权重及完整硬约束，新建CAP-13；最终48项unittest通过（本次28、旧表达式20），无跳过。仅纯计算及Pydantic/JSON契约，未新增HTTP/Java/页面/持久化；P-03为PARTIAL，真实业务集成与完整验收未执行，D1未完成。下一建议[TASK-P-03-002](tasks/P/TASK-P-03-002.md)已建档PLANNED，未启动。工具刷新到实际HEAD 1d0d126但异常关系/detect_changes漏新文件仍需源码补核；见[证据](../acceptance/TASK-P-03-001.md)。

阶段通过条件由 ROADMAP 定义，当前工作由 CURRENT 维护；不另存阶段进度百分比。只有对应阶段范围、能力、必要验证、无阻断问题及知识追溯均满足时才能判断阶段完成。状态更新须引用实际任务/证据；代码变化影响旧结论时先撤回其有效通过结论并注明待重验原因，不沿用旧 PASSED。

2026-12-19 D1-G4：[TASK-P-03-002](tasks/P/TASK-P-03-002.md) DONE，交付三模式手工实际预览、严格SW1行业和不可变版本/目标原子确认。Java40、Python67、原前端状态11、真实隔离集成28项（含3条实际浏览器）通过，eslint/Vite通过；详见[G4证据](../acceptance/TASK-P-03-002.md)。P-03仍PARTIAL，D1未完成，G5/G6/G7/G8及D7剩余边界保持。下一建议TASK-P-04-001只建档PLANNED，未启动；活动任务无。
