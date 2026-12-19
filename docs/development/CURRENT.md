# 当前任务与窗口交接

更新日期：2026-12-19（Asia/Shanghai）。唯一当前指针；管理规则见[INDEX](INDEX.md)。

## 1. 当前状态

| 字段 | 内容 |
|---|---|
| 阶段位置 | D1-G1研究主档、G2当前范围/静态约束及G3纯权重已交付；D0/D1均未判全阶段完成 |
| 当前活动开发 / 执行任务 | 无；本次授权任务已收尾 |
| 上一完成任务 | [TASK-P-03-001：D1-G3首用权重与硬约束](tasks/P/TASK-P-03-001.md) / MODULE / DONE |
| 有效阶段规划 | [D1功能组及集成安排](plans/D1.md)；沿用有效计划，未更改ROADMAP或阶段归属 |
| 模块结论 | P-01/02/03整体均PARTIAL；P-04等尚未开始；G3独立通过不等于P-03真实业务集成、全模块或D1完成 |
| 下一建议 | [TASK-P-03-002：D1-G4手工预览与确认版本](tasks/P/TASK-P-03-002.md) / PLANNED；仅建档，未启动、未授权实施 |

## 2. 本次实际交付与验证

已执行project-start、task-development、必要测试/自检及task-closeout。新增Python纯计算入口`app.service.investment.portfolio_weights.calculate_weights`及局部Pydantic输入输出，支持固定绝对、固定相对、等权、评分、市值五方式；统一校验范围/重复身份、总仓位/资金、股票/现金区间、单股票/实际SW1行业、正权重只数和现金。

输入Decimal、精确有理运算、18位确定性余数表示；精确值与输出都检查硬约束，容差为零。绝对模式保留原值，不归一化；负/缺失/全零依据、未知行业、超限及不可表示的正权重显式失败。保留完整输入、精确权重/现金及规则依据，不持有P/S/H状态，不读数据库、缓存、网络或时钟。

复用G2比例/范围/约束语义和既有Pydantic/unittest工具方式，正式记录[CAP-13](../knowledge/capabilities/portfolio-weight-calculation.md#cap-13)。未修改旧业务代码，未新增Java、HTTP路由、页面或数据库。实际入口与边界见[P-03知识](../knowledge/modules/P/P-03.md)、[纯计算契约](../contracts/portfolio-weight-calculation.md)。

最终在`data-server`用Python 3.11.15/Pydantic 2.13.2执行`-m unittest tests.test_portfolio_weights tests.test_expression_evaluator -q`：退出码0，48项通过（新增28、旧表达式20），无skip或超时。黄金算例、全部硬约束、精度/错误/空/零、JSON、并发/确定性及输入不变均覆盖。首次余数用例输入错误已更正并保留说明，见[证据](../acceptance/TASK-P-03-001.md)。

G3独立计算及协议验证PASSED、自检完成；没有独立task-review，也没有真实Java/Python HTTP、主数据行业映射、预览确认事务或完整业务验收。这些按原范围留G4/G7/G8，不能将纯函数测试写为真实集成通过。P-03整体独立验证PARTIAL、真实集成NOT_RUN、完整业务验收NOT_RUN。

## 3. 剩余工作与下一项

本任务无剩余阻塞。P-02仍缺G6指标准入及适用排除；P-03仍缺G4手工预览/确认/不可变资产与构建配置/目标版本，G7真实评分/市值及D7策略接入；P-04当前/历史目标查询留G5；全D1独立验收留G8。

下一项建议TASK-P-03-002已按用户要求生成TASK但不启动。收到新授权后，先project-start复核实际HEAD、本次未提交成果与有效G4计划，核验真实选中成员SW1行业的受控来源，再落实固定绝对/相对/等权的真实Java→Python、页面预览及MySQL原子确认/不可变版本。不得复制算法、伪造行业或提前建设G7/D7功能。

ISSUE-003的不可变版本/确认事务需G4详细落实；ISSUE-016其他环境、ISSUE-010权限及历史输入门槛按首用保留。ISSUE-017仍有旧G2被忽略测试，本次新增Python测试普通status可见但未提交；ISSUE-019实际工具异常补证后仍OPEN。不把尚待开发的正常功能登记成新缺陷。

## 4. Git及必须保护的成果

分支master，HEAD `1d0d1265baf1076ccb6c25e639bfa30b50c231d2`；起始暂存区和工作区干净。G2成果已由92468e1及其后acceptance位置调整提交，不沿用旧CURRENT的4161b64加未提交G2描述。本次没有暂存、提交、推送或修改忽略规则。

必须保护的新增Python文件：

* `data-server/app/schemas/portfolio_weights.py`
* `data-server/app/service/investment/__init__.py`
* `data-server/app/service/investment/portfolio_weights.py`
* `data-server/tests/test_portfolio_weights.py`

新增文档为纯权重契约、P-03模块知识、CAP-13能力知识、G3验证证据及TASK-P-03-002；修改文档为TASK-P-03-001、STATUS/CURRENT/相关ISSUES、能力INDEX、P-02关联说明和BUSINESS导航。全部本次成果普通`git status --short --untracked-files=all`可见；不能仅凭`git diff --stat`遗漏未跟踪新实现。原有G2被忽略测试清单继续按G2证据保护。

## 5. 工具与进程

GitNexus绑定exchange-platform，MCP及Docker wrapper可用；已单写入器刷新到当前HEAD并覆盖新增模型/计算/测试，graph/FTS available、runner current。内容漂移需与当前源码/文档对照，不将旧MCP提交提示当当前源码事实。

query/context有异常关系；新函数context精确定位但incoming混入无关Vue。detect_changes仅识别已跟踪文档，漏新Python文件并报告939无关流程/critical；不采纳该风险分级，实际diff/import/文本调用检索及48项测试补核，ISSUE-019保持OPEN。图谱不能替代运行验证。

本次没有启动业务服务或外部依赖；测试子进程和索引进程完成后交接，不留本任务业务/测试进程。长期验证摘要及复现命令在G3证据，不依赖/tmp临时日志恢复。
