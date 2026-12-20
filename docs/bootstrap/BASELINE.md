# 工程基线核验

核验日期：2026-12-15（Asia/Shanghai）  
仓库：`exchange-platform`  
核验提交：`0160f543b69e3c8d4940ad18b44d63f47e25b98a`（`master`）

本文保留上述提交的历史工程及测试证据，不作为当前运行状态。当前工程入口见 [ARCHITECTURE](../context/ARCHITECTURE.md)，有效设计与知识入口见 [PROJECT](../context/PROJECT.md)；投资设计引用已于 2026-12-20 同步。

## 核验结论

当前仓库是一个持续开发中的个人辅助交易平台，已包含 Vue 3 前端、Spring Boot/Spring Cloud Java 服务和 FastAPI/Python 数据处理服务。实际代码已经覆盖数据采集配置与执行、数据集管理、证券主数据、市场与标的详情、指标分析、筛选/排行/对比、提醒和标签等部分能力。投资组合、策略研究、回测及模拟投资仍是规划文档描述的后续建设范围；本次源码盘点未发现与该规划相应的组合、策略或回测服务模块。设计文档描述的目标或功能不能据此视为已交付。

## Git 与本地成果

- 当前分支为 `master`，`HEAD` 与 `origin/master` 一致；最近提交为 `0160f54`（2026-12-15，“调整docs目录”）。最近历史见[仓库清单](REPOSITORY_INVENTORY.md#git-仓库与工作区)。
- 核验开始时，`git status --short --branch` 显示 `## master...origin/master`，没有已跟踪文件改动，也没有未跟踪文件。只有一个 Git worktree。
- 这不代表本地没有成果：根 `.gitignore` 忽略整个 `docs/`；`docs/baseline/` 内的六份输入文档及其他本地文档均未纳入版本控制。`frontend/tests/filtering.test.cjs` 与 `market-target.test.cjs` 也存在于工作区，但被忽略。基线核验只读取这些文件，没有覆盖或删除。
- 输入文档的基线副本与 `docs/文档/` 中对应的文档逐字节相同。版本、状态和实现核对声明列在[文档对应关系](REPOSITORY_INVENTORY.md#设计文档与代码对应关系)。
- 本次核验新增的两份 Markdown 仍受 `docs/` 忽略规则影响，因此不会出现在普通 `git status` 中；本次没有改动 `.gitignore` 或提交文件。

## 结构与运行基线

| 部分 | 现状 |
|---|---|
| 前端 | Vue 3、TypeScript、Vite 4、Element Plus；依赖由 `frontend/package.json` 和 `package-lock.json` 管理。页面覆盖采集管理、配置、监控、主数据、市场展示与应用分析。 |
| Java 服务 | Maven 聚合工程，Spring Boot 2.7.18、Java 17、Spring Cloud 2021.0.9；含 common、data-analytics、data-collection、data-service-client 和 gateway 等模块。 |
| Python 服务 | FastAPI 数据服务；包含分析 API、数据集读取、数据采集任务、数据访问和计算服务。`data-server/environment.yml` 是环境定义；未发现独立 `pyproject.toml` 或 `requirements.txt`。 |
| 数据库迁移 | 数据采集服务有 Flyway V1–V31，数据分析服务有 Flyway V1–V6。迁移文件说明的是代码中声明的 schema 变更，不证明任一运行数据库已经执行这些迁移。 |
| 测试 | 存在 Java JUnit、Python unittest 和若干 Node.js 测试；其覆盖与结果见下文。部分集成用例依赖临时本地 MySQL/Redis，部分测试文件被忽略。 |

服务配置文件包含连接端点和凭据字段。本文不复述任何实际值。环境变量名和本地 `.env` 内容也不在清单中展开。当前未连接或检查开发数据库、Redis、第三方数据源或真实业务数据。

## 构建与测试执行记录

执行环境可用 Node.js `v22.22.2`、npm `10.9.7`、Java `17.0.15`、Maven `3.9.15` 和 Conda 环境 Python `3.11.15`。项目源码及本地依赖可用于本次检查；未安装或升级依赖。

| 检查 | 实际结果 | 解释 |
|---|---|---|
| 前端生产构建 | `npm run build -- --outDir /tmp/exchange-task01-blrxwbhm/frontend-dist` 成功。Vite 编译了 2,544 个模块；有 `::v-deep` 弃用警告和一个空 chunk 提示。 | 命令指定的构建产物在临时目录，未改变已存在的 `frontend/dist/`。 |
| 前端 Node 测试 | 对 `analysis-pagination`、`analysis-execution`、`alert-rule`、`tag`、`dataset-metric-metadata`、`temporal-metric` 六个测试文件运行 `node --test`：4 个测试文件通过、2 个失败。 | `analysis-pagination` 夹具引用已不存在的 `frontend/src/views/appconfig/filtering/index.vue`，并有 `copyRule is not defined`；依赖它的 `analysis-execution` 也失败。与当前路由对应的筛选页面实际位于 `filtering/filtering.vue`。这是测试基线失败，不据此认定业务代码失败。 |
| Java 编译与打包（跳过测试） | 同一隔离副本运行 `mvn -o -B -ntp -DskipTests package`，退出码 0，聚合工程及全部 10 个模块成功。 | 验证当前源码可用本机缓存依赖编译、打包；跳过测试不表示测试通过，也未验证所有 JAR 能独立启动。 |
| Java Maven package（含测试） | 在 `/tmp` 的源码副本执行离线 Maven package；首次退出码 1，原因是副本未包含 Java 测试所需的 `data-server/`。补齐该目录并指定已有 Python 3.11 后重试，在 `MetricAnalysisCalendarTest` 处长时间未完成，手动中断，退出码 130。 | 重试日志已完成的 8 个测试类合计 27 项：23 项通过、4 项跳过。包括筛选条件、提醒规则、规则标的、提醒消息等测试；不代表全部 Java 测试通过。第一次的 fixture 错误和旧报告不算作重试结果。MySQL/Redis 集成属性未启用。 |
| Python unittest 全量 | 开始对 `data-server/tests` 执行 `python -B -m unittest discover -s tests -v`，到达 `test_dataset_read_service.DatasetReadHttpTest.test_existing_routes_use_shared_reader_and_preserve_contracts` 后超过观察时间，手动中断；未获得全量完成结果。 | 该测试使用 FastAPI `TestClient`，此次未确认其耗时原因；不能报告为通过或失败。 |
| Python 快速子集 | `test_expression_evaluator.py` 的 20 项测试通过，退出码 0；metric-analysis HTTP API 子集超过 50 秒仍未完成，`timeout --signal=INT 50s` 也未使其退出，随后手动中断，退出码 130。 | 表达式测试通过；HTTP API 子集为未完成，不等同于断言失败。 |
| Python 其他现有测试 | `test_trade_calendar_service.py` 单独运行退出码 1，导入不存在的 `app.service.analytics.trade_calendar_service`，没有执行该模块的业务断言。`test_metric_analysis_service.py` 单独运行停在首个用例并手动中断，退出码 130。 | 存在测试与当前工程结构不同步的问题；服务测试未完成原因未定位。 |

第一次在纯后端临时副本运行 Maven 时，Java 测试向上查找仓库根目录的 `data-server/`，导致测试辅助进程初始化失败。重试副本补入该目录并使用已有 Conda Python，避免在仓库源码目录写入 Maven `target/`；重试在调用 Python 的日历测试阶段未完成，原因未确认。构建、测试输出均保存在临时目录 `/tmp/exchange-task01-blrxwbhm/`。没有尝试启动业务服务或连接外部数据源。

## 文档与实现边界

《数据应用与分析概要设计说明 V1.3》声明的实现核对提交是 `23dd5899652c439f1f1fb5573ace046ae898cf23`，早于当前 `HEAD` 两个提交。后续变更涉及标的范围、前端指数选择和文档目录，故该文档是重要设计参考，但其实现核对声明不自动延伸到当前提交。文档自身也列有待完善事项和测试脚本与页面契约不一致的问题。

当前投资目标依据 [投资研究与管理需求规格说明书 V1.0](../baseline/planned/投资研究与管理需求规格说明书_V1.0.md)（需求基线）及 [投资研究与管理概要设计说明 V1.0](../baseline/planned/投资研究与管理概要设计说明_V1.0.md)（设计基线），两份文件于 2026-12-20 更新。目标设计不等同于已实现或已验收；未实际运行的集成、端到端和生产环境行为仍未核验。

GitNexus 绑定到 `exchange-platform`，索引停留在 `23dd5899652c439f1f1fb5573ace046ae898cf23`，落后当前提交两次；图谱上的查询、上下文只用于辅助定位，本次目录和代码结论均以当前工作区源码、配置和迁移文件交叉核验。没有重建索引。

本次 `trace` 返回未找到路径、搜索截断且目标路径字段异常，不能作为跨 Java/Python 调用关系的有效证据。`detect_changes` 返回 `No changes detected`；一次复查曾因 Docker daemon socket `permission denied` 退出 126，按环境权限机制重试后成功。新文档受忽略规则影响，不能依赖图谱检测其内容。原有 103 个文档/测试文件的 SHA-256 前后核对一致，最终 Git 已跟踪文件无改动。

## 待确认

1. 当前正式文档已纳入 Git，版本管理规则见 [git](../standards/git.md#git-011)；历史忽略记录不作为当前待确认事项。
2. 仍被忽略的本地测试是否纳入共享范围需按任务确定；有效设计入口统一由 PROJECT 导航。
3. Java 与 Python 测试执行入口、超时和外部服务依赖的正式约定；当前部分测试结果需要在受控环境中复跑，并确认已有失败是否为基线问题。
4. V1.3 设计的实现核对声明是否应随 `0160f54` 更新；规划中的投资研究业务如何制定需求与既有实现的分界验收记录。
5. 需在有授权且隔离的环境中核验数据库 schema 当前版本、Flyway 应用状态、服务间连通性、Redis 和第三方数据源访问，以及没有在本地静态代码中体现的运行配置。
