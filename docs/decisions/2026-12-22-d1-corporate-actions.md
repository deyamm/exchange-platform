# D1 公司行为范围调整

日期：2026-12-22；适用任务：[TASK-P-04-001](../development/tasks/P/TASK-P-04-001.md)及D1后续验收。

用户在确认ISSUE-019后明确授权：“不再考虑拆股，只对分红、送股、转股进行处理”。本上下文的“转股”按原送转语义解释为转增股本。

本次D1公司行为只处理现金分红、送股和转增，取消独立拆股的实现、来源及验收要求。Tushare `dividend` 的 `cash_div_tax`（每股税前现金）和 `stk_div`（每股送转合计）为现有适用来源；`stk_bo_rate` / `stk_co_rate`只作原依据保留，不能与`stk_div`重复相加。指数只使用自身点位，不处理成分股权益。

ISSUE-019按此次明确范围调整关闭，不能据此声称dividend已覆盖独立拆股，也不能将fixture证明扩大成真实供应商覆盖通过。缺失、冲突、截断、参考价不符仍须拒绝成功估值。今后若发现或重新要求独立拆股，须重新确认适用范围、来源和契约；H/B的其他数据要求仍按各任务核验。

正式V1.0需求/概要原文保留。本决定覆盖其中本次D1相关拆股要求；[ROADMAP](../development/ROADMAP.md)、[D1计划](../development/plans/TASK-KNW-002.md)、任务及[估值契约](../contracts/portfolio-valuation.md)同步引用。
