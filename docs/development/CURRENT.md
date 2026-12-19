# 当前任务与窗口交接

更新日期：2026-12-19（Asia/Shanghai）。唯一当前指针；管理规则见[INDEX](INDEX.md)。

## 1. 当前状态

| 字段 | 内容 |
|---|---|
| 阶段位置 | D1-G1研究组合主档已交付；D0/D1均未判全阶段完成 |
| 当前活动开发 / 执行任务 | 无；本次授权范围已收尾，等待下一项授权 |
| 上一完成任务 | [TASK-P-01-001研究组合主档管理](tasks/P/TASK-P-01-001.md) / MODULE / DONE |
| 有效阶段规划 | [D1功能组及集成安排](plans/D1.md)；保留原规划基线，当前事实以本文件、STATUS及任务为准 |
| 模块结论 | P-01整体PARTIAL；本任务通过不等于模块完成。P-02及其他投资模块尚未开始 |

## 2. 实际交付与验证

已执行project-start、task-development及task-closeout。实现研究组合主档查询/创建/编辑/启停、稳定唯一编码、revision并发保护、可选发布指数基准校验、MySQL/Flyway持久化及前端`/portfolio`页面。直接复用CAP-01/02/03，未新增公共能力任务或修改共享组件。实现入口及使用限制见[P-01知识](../knowledge/modules/P/P-01.md)，字段/API语义见[主档契约](../contracts/portfolio-master.md)。

本任务必要验证通过：JUnit 8项、前端状态6项、真实隔离集成8项（含浏览器1项），均无跳过；后端依赖闭包package及最终前端build、旧提醒逻辑/指数范围浏览器回归通过。真实链为自有临时MySQL/Flyway/Redis + analytics/research/gateway +实际页面，覆盖发布基准、唯一约束、并发、停用后重启及清缓存读回。详细命令、早期准备/测试适配失败及最终通过证据见[验收记录](../acceptance/TASK-P-01-001.md)。

本次为范围内自检和业务场景自验，没有独立task-review；全D1串行独立验收仍待后续。主数据植入隔离发布消费态，不证明生产采集发布闭环/市场覆盖；浏览器未覆盖完整登录/layout菜单点击。P-01还需在P-03/P-04接入真实配置/目标历史，并在D7接入策略/账户及专属关系，不能将本次任务完成写成全模块验收通过。

## 3. 剩余条件及建议

本任务范围无剩余阻塞。ISSUE-003主档设计/持久化子范围及ISSUE-016本任务隔离服务链已有通过证据；后续版本/运行、Python环境、其他数据源/生产部署与容量仍按首次使用核验，广义问题保持OPEN。权限边界ISSUE-010、文档共享ISSUE-017及GitNexus FTS故障ISSUE-019仍存在。

下一项建议：**D1-G2，P-02候选范围与静态约束**。基于稳定portfolio id，维护股票/现金、市场/手工/指数/行业/关注候选和排除、来源/成员去重、比例区间/集中度/数量/现金及明显结构冲突检查。先核验analytics的受控范围读取API/client、有效发布身份及真实数据来源；不跨库或直接依赖analytics-server，不提前建设指标复杂条件、评分/权重分配、目标版本、实际持仓/交易。指标和评分等仍保留D1后续功能组，不因先做静态配置而取消。

仅建议，未创建或启动下一正式任务。收到对应授权后先project-start核对本文件、任务与实际工作区，再按D1规划为即将实施的功能组建档；不重做仍有效规划，不自动提交本次成果。

## 4. Git及保护

分支master；HEAD `e72c560650127848b5f4e1b61075525e363f1340`，本次起始工作区/暂存区干净。未暂存、提交或推送；所有新实现仍为未提交工作区成果，下一窗口必须保护。

普通git状态中有17个业务文件：research-server POM、前端route.ts修改，research-api/server的Portfolio请求/响应/实体/Mapper/转换/服务/Controller/局部Advice、V1迁移及前端API/types/两个页面新增。完整路径以`git status --short --untracked-files=all`和任务证据为准，不只看普通diff的两个修改文件。

被既有规则忽略、必须一并保护的本地交付：

- 四个测试：`PortfolioServiceTest.java`、backend research-server测试目录中的`test_portfolio_integration.py`、`frontend/tests/portfolio.test.cjs`和`portfolio.browser.cjs`；完整路径见验收记录。
- 本任务文件、STATUS/CURRENT/ISSUES；新增P-01模块知识、主档契约和验收证据；增量更新CAP-01/02/03知识及PROJECT/BUSINESS导航。
- 上一窗口的D1规划、其他docs/历史测试继续保留，不覆盖。

未改ROADMAP/AGENTS/Skills/忽略规则、M/A业务及Python业务源码。docs与上述测试没有纳入Git，跨克隆恢复限制仍在；普通status不显示它们不代表已提交。

## 5. 工具与进程

本窗口无可调用GitNexus MCP，Docker wrapper可用。已串行执行detect_changes并用实际源码补核新增文件；index-only/pdg刷新及status核验结束：索引e72c560 / 2026-12-19T03:11:01.082Z，up-to-date、contentDrift=current（838文件）、runner current。graph available；FTS仍unavailable/build-failed，旧异常字段/跨语言和流程预算限制见ISSUE-019，不以图谱替代测试。

本任务测试、构建和索引进程已结束，隔离MySQL/Redis/Java/Chrome/Vite均已清理；未触碰既有服务。最终集成临时证据目录`/tmp/portfolio-integration-4tphrffr`，MySQL数据已清除，长期摘要及复现命令保存在验收记录。
