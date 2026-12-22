# 当前活动任务及窗口交接

## 1. 当前工作状态

| 字段 | 当前内容 |
| --- | --- |
| 当前阶段 | D1 / ROADMAP阶段1；G4已交付，D1阶段及P-01～04完整模块未验收 |
| 当前活动任务 | 无；[TASK-P-04-001](tasks/P/TASK-P-04-001.md) / MODULE / DONE（仅G4授权范围） |
| 上一任务 / 类型 / 状态 | [TASK-P-03-001](tasks/P/TASK-P-03-001.md) / MODULE / DONE（仅D1 G3） |
| 暂停任务 | [TASK-P-01-001](tasks/P/TASK-P-01-001.md) / PAUSED；按已有用户安排维持，不自动恢复 |
| 下一项建议任务 | [TASK-INT-001](tasks/integration/TASK-INT-001.md) / INTEGRATION / PLANNED，仅已生成，不授权、不启动 |

## 2. 最新交付及剩余

G4已交付独立股票/指数组合理论日级净值、自然漂移、含零权重历史成员等权、原快照/诊断/显式修订及后继重算、分红/送股/转增处理、P-01摘要/P-02当前权重现金偏离、G3归档截止。依赖复用、代码入口和实际范围见[P-04知识](../knowledge/modules/P/P-04.md)与[估值契约](../contracts/portfolio-valuation.md)。用户明确取消独立拆股，依据见[决定](../decisions/2026-12-22-d1-corporate-actions.md)；ISSUE-019据范围处理关闭，不代表真实分红送转供应商覆盖已验证。

任务内Java27项、Python19项、Chrome3项和前端构建通过；测试含真实P→M/A查询切片→Python HTTP→隔离持久化，但Tushare使用fixture，浏览器API为桩，M→A完整采集发布及UI→网关全链未验。TASK-INT-001须再执行完整隔离闭环、独立task-review及D1适用业务验收。P-01 G1保持PAUSED，ISSUE-012基础CRUD/全栈缺口未消除；P-03阶段7策略控制/反馈及P-05～07仍在后续阶段。

## 3. 代码基线及保护成果

- HEAD及本次起始提交：`master@c8ddf37b46d136043392ef783bd628088e0aa1b8`；起始工作区干净。当前所有G4改动和任务/知识/契约/管理文件均未暂存、未提交、未推送；启动后请用实际`git status --short`和diff复核。
- 保护范围包括research Java/API/客户端/迁移/测试、data-server API/schema/service/测试、frontend组合API/types/页面/浏览器测试、单行`.gitignore`精确白名单及本次文档；清单以实际Git状态为准。不要reset/stash/clean或覆盖已有成果。
- TASK-P-01-001状态仍PAUSED；本任务未修改其检查点或自动恢复。任务G5文件是PLANNED建议，不是当前活动开发任务。

## 4. 下一步

等待TASK-INT-001明确授权。启动后先重新核对Git/环境/隔离路由、P-01暂停检查点、可用Gateway及数据范围；不连接真实业务库/无副作用权限之外的数据源。任务需覆盖UI→Gateway→P/M/A/Python原快照查询、D1适用业务验收和独立task-review；fixture/live source证据分开，缺权限时如实报告。ISSUE-019关闭理由和H/B隔离边界不得改写。

## 5. 验证、索引及进程

实际命令、数量、日志和边界见[TASK-P-04-001§12](tasks/P/TASK-P-04-001.md#verification)。GitNexus最终detect_changes、索引HEAD/contentDrift及工具精度限制记录见任务§14；ISSUE-018仍OPEN，因为缓存/跨语言图误连不得代替源码/测试。G4和失败fixture专属MySQL/Redis、Python及浏览器构建测试进程均已结束；本次失败初始化创建的三个隔离目录已清理，无本任务服务需要保留。
