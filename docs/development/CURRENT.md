# 当前任务与窗口交接

更新日期：2026-12-19（Asia/Shanghai）。唯一当前指针；管理规则见[INDEX](INDEX.md)。

## 1. 当前状态

| 字段 | 内容 |
|---|---|
| 阶段位置 | D1-G1研究主档、G2当前范围/静态约束、G3纯权重和G4手工预览确认已交付；D0/D1均未判全阶段完成 |
| 当前活动开发 / 执行任务 | 无；本次授权任务已收尾 |
| 上一完成任务 | [TASK-P-03-002：D1-G4手工预览与确认版本](tasks/P/TASK-P-03-002.md) / MODULE / DONE |
| 有效阶段规划 | [D1功能组及集成安排](plans/D1.md)；沿用有效计划，未改ROADMAP或阶段归属 |
| 模块结论 | P-01/02/03整体均PARTIAL；P-04尚未开始。G4完成不等于P-03全模块或D1完成 |
| 下一建议 | [TASK-P-04-001：D1-G5当前及历史理论目标查看](tasks/P/TASK-P-04-001.md) / PLANNED；仅建档，未启动 |

## 2. 实际交付与验证

已执行project-start、task-development及task-closeout。Java research接入真实Python三模式手工预览，可信完整范围/约束由既有配置和analytics编译，实际SW1由Python复用BasicDataRepo真实三级成员和父级链解析；严格完整身份、最新非未来日期、唯一已发布SW树，不采用展示兜底或浏览器行业。CAP-13纯内核保持无副作用，不复制算法。

新增Flyway V3的服务端预览、不可变资产/构建配置版本、目标快照及主档当前引用/目标generation。预览不更新当前目标；确认只引用previewId，同一READ_COMMITTED事务以主档行锁复核启用、有效期及三种基线，原子新增两类版本、目标并推进引用。同预览幂等回原回执；旧预览不能覆盖新目标；首次响应与数据库统一微秒；加锁读取清MyBatis缓存，实际行业SQL阻塞期间配置修改会拒绝旧预览。页面完整展示理论权重/现金/检查/观察依据，编辑/过期/非SUCCESS禁用确认。

最终Java40、Python67、原前端状态11、真实隔离集成28项通过，均无skip；真实集成包含原G1/G2及3条实际Vue/http.ts浏览器流程、真实FastAPI/来源SQL/Java/网关/MySQL/Flyway/Redis、并发/过期/输入世代、最终指针故障回滚、不可变与重启清缓存、精度失败和全现金。eslint/Vite构建及git diff --check通过。首轮时间精度失败已修复并完整复验，没有放宽断言。

详细入口/规则见[P-03知识](../knowledge/modules/P/P-03.md)、[构建契约](../contracts/portfolio-build.md)，命令/初次失败/最终证据/忽略测试统一见[本次证据](../acceptance/TASK-P-03-002.md)。开发自检和本次范围真实集成通过，没有独立task-review或完整模块/阶段业务验收。

## 3. 剩余范围及下一步

本任务无剩余阻塞。P-02仍缺G6指标准入/适用排除；P-03仍缺G7真实评分/市值和D7策略；P-04完整当前/历史目标查询留G5；全D1独立验收留G8。没有S/H关联、实际持仓、偏离、交易、费用或收益增量。

下一项TASK-P-04-001已生成PLANNED文件，**不自动启动**。新授权后先project-start复核实际HEAD和本次本地/被忽略测试成果，直接复用G4不可变快照/配置及当前引用，在research建设有界只读当前/历史/详情和页面；回看不调用当前数据或Python重算。

ISSUE-003仅G4版本/事务子范围已落实，可靠任务/账户/归档仍OPEN；ISSUE-016其余数据/部署容量、ISSUE-010个人部署授权边界、ISSUE-017测试共享和ISSUE-019图谱限制保留。不把正常未开发功能登记为新缺陷。

## 4. Git与必须保护的成果

分支master，HEAD `07de04c49b56e011fda55a44d4bbf3b7edf025c7`。启动工作区及暂存区干净，G3已提交；本次没有暂存/提交/推送/修改忽略规则。所有业务源代码、迁移、Python独立测试和文档增量未提交，普通status可见；不能只凭git diff --stat遗漏未跟踪新实现。

必须另外保护被现有规则忽略的本次5个测试成果：

* `backend/invest-research/invest-research-server/src/test/java/com/exchange/platform/research/service/PortfolioWeightAdapterTest.java`（新增）
* `backend/invest-research/invest-research-server/src/test/python/test_portfolio_build_integration.py`（新增）
* `backend/invest-research/invest-research-server/src/test/python/test_portfolio_integration.py`（修改）
* `backend/invest-research/invest-research-server/src/test/python/investment_scope_server.py`（修改）
* `frontend/tests/portfolio-build.browser.cjs`（新增）

其继承的旧G1/G2 Java/集成/状态/浏览器测试也未跟踪，保留原G2证据清单；跨克隆不能假定可得。没有用户提交/共享授权，不强制暂存或扩大白名单。

## 5. 工具与进程

GitNexus绑定exchange-platform，MCP及Docker wrapper可用。单写入器index-only/pdg已刷新当前HEAD和新业务代码，graph/FTS available、runner current、业务源内容检查current。query/context存在异常关系历史，流程预算仍截断。detect_changes本次仅列21个已跟踪文件/54符号、0流程/low，漏新增实现；源码/import/路由/实际测试补核，不将其风险分级视作完整结论。未修复工具，ISSUE-019仍OPEN。最后一次仅6份收尾文档的增量刷新退出1，无错误原因/成功标记；先前业务代码刷新成功，末轮失败不记通过，下一窗口需复核索引可用性及文档漂移。

自有MySQL/Redis/Java/FastAPI/浏览器/Vite均由驱动清理并等待结束，未连接真实业务库，临时MySQL数据已删除；只保留自有测试日志/配置/固定制品用于诊断。没有本任务业务或测试进程遗留；不依赖/tmp日志恢复，持久证据已写入仓库。

末轮失败后只读status为stale，graph仍available、索引HEAD为07de04c，contentDrift为not-checked；不宣称最终全索引current。
