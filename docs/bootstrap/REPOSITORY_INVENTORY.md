# 仓库工程清单

核验日期：2026-12-15（Asia/Shanghai）  
核验提交：`0160f543b69e3c8d4940ad18b44d63f47e25b98a`  
用途：记录实际仓库结构、构建/测试入口、迁移和可见的文档基线；不作为功能验收证明。

本文工程统计与环境结果属于上述历史提交。当前工程与有效导航见 [ARCHITECTURE](../context/ARCHITECTURE.md) 和 [PROJECT](../context/PROJECT.md)；投资设计引用已于 2026-12-20 同步。

## Git 仓库与工作区

- 仓库目录：`/home/deyam/Stock/exchange-platform`。
- 分支：`master`；`HEAD` 与 `origin/master` 同步，无待提交改动；只有一个 worktree。
- 本地还存在名为 `origin` 的分支，指向 `9507f24`；它与远端跟踪分支 `origin/master` 不是同一个引用。仓库非浅克隆，当前 HEAD 可达 57 个提交。没有执行 fetch，本次同步结论只比较本地已知引用，未核实远端服务器最新状态。
- 最近提交：

| 提交 | 日期 | 摘要 |
|---|---|---|
| `0160f54` | 2026-12-15 | 调整docs目录 |
| `72c2890` | 2026-12-13 | 筛选股票范围支持按指数选择并多选 |
| `23dd589` | 2026-12-12 | 补充板块成分股解析 |
| `2990147` | 2026-12-11 | 成分股采集支持指定行业体系 |
| `984f760` | 2026-12-10 | 调整 Python 指标取数范围以提升效率 |
| `e81cf05` | 2026-12-10 | 调整结果区域布局 |

核验时普通 `git status` 无已跟踪修改、未跟踪文件或分支偏离。根 `.gitignore` 中 `docs/` 为全局忽略项。因此工作区还存在普通状态不显示的资料：`docs/baseline/existing/`、`docs/baseline/planned/` 及多份 `docs/文档/` Markdown；`frontend/tests/filtering.test.cjs` 和 `frontend/tests/market-target.test.cjs` 也被忽略。本次以 SHA-256 对可访问的本地文档和测试样本做前后核对，未发现改动。

HEAD 的“调整docs目录”实际在 Git 中删除了 14 份原路径文档；新整理的 baseline 和中文目录没有相应纳入提交。当前 `git ls-files docs` 只包含 `docs/.gitkeep` 及三份既有计划文件：`2026-11-24-gitnexus-plan-published-master-data-detail.md`、`2026-12-02-gitnexus-plan-shared-temporal-metric-conditions.md`、`2026-12-04-gitnexus-plan-simplify-metric-temporal-capabilities.md`。后续仅克隆当前提交不会得到全部本地设计输入。

## 顶层布局

```text
contracts/                 OpenAPI/YAML 契约
backend/                   Java Maven 多模块工程
  common/                  公共模型与服务启动配置
  data-analytics/          应用分析 API、客户端、服务
  data-collection/         数据采集 API、客户端、服务
  data-service-client/     Java 到 FastAPI 的 Feign 客户端/DTO
  gateway-server/          Spring Cloud Gateway
data-server/               FastAPI、数据查询与采集任务
frontend/                  Vue 3 + TypeScript + Vite Web 前端
docs/                      设计、分析、计划、实施和指南（当前被忽略）
AGENTS.md                  GitNexus 与工程开发约定
README.md                  平台早期概述
```

`git ls-files` 统计受版本控制文件：backend 462、frontend 322、data-server 94、contracts 4、docs 4，另有根目录三个文件。数量含配置与测试，不代表各服务功能完成度，也不包含本地忽略文件。

## 工程与构建配置

| 工程 | 配置与版本 | 入口/职责 |
|---|---|---|
| 前端 | `frontend/package.json`、`package-lock.json`、`vite.config.ts`、`tsconfig.json`；Vue 3.3.13、Vite 4.3.9、TypeScript 5、Element Plus。 | `src/main.ts` 启动，`src/router/route.ts` 定义页面路由；`npm run dev` 启动开发服务、`npm run build` 生产构建。仅定义 `lint-fix`，未发现标准 `lint` 或 package 中的 test 脚本。 |
| Java | `backend/pom.xml` 聚合 10 个模块；Spring Boot 2.7.18、Java 17、Spring Cloud 2021.0.9。构建器为 Maven。 | `gateway-server` 路由至分析和采集服务；`data-analytics-server` 端口 8081、`data-collection-server` 端口 8082；采集服务与 analytics 服务的部分流程调用本地 `data-server`。配置默认值仅说明开发地址。 |
| Python | `data-server/environment.yml` 声明 Conda `py311` 环境及 FastAPI、SQLAlchemy、Pydantic、AkShare、Tushare 等依赖。 | `main.py` 创建 FastAPI 应用和 lifespan；`app/api` 注册 `/api/v1` 路由；`app/tasks` 注册数据采集任务；`repository`、`service`、`core` 分别承担数据访问、业务和配置/连接。未发现独立 requirements 或 pyproject 文件。 |

前端 `package.json` 要求 Node >=16、npm >=7；当前已安装 Vue 3.3.13、Vite 4.3.9、TypeScript 5.0.4、Element Plus 2.3.3。Python 的环境文件是含大量系统/交互环境包及本机 `prefix` 的 Conda 导出，不是已验证可在干净机器复现的锁文件。实际 Python 环境与文件存在差异：SQLAlchemy 声明 2.0.49、实际 2.0.50；pandas 声明 3.0.2、实际 2.2.3；AkShare 声明 1.18.55、实际 1.18.64。代码使用 Redis、aiomysql，当前分别已安装 8.0.1、0.3.2，但环境文件没有显式声明这两项。默认 `python3` 是 3.8.10；本次测试显式使用已有 Conda Python 3.11.15，没有创建新环境。

## 服务代码边界

### Java 模块

`backend/pom.xml` 声明的模块顺序为：

1. `common/common-core`：公共异常、结果、分页、枚举和工具。
2. `common/common-service-starter`：Web 异常处理、CORS、MyBatis Plus、请求上下文等通用配置。
3. `data-analytics/data-analytics-api`、`data-analytics-client`、`data-analytics-server`：应用分析请求/响应契约、Feign 客户端与分析服务。
4. `data-collection/data-collection-api`、`data-collection-client`、`data-collection-server`：采集配置、任务、数据集和执行服务。
5. `data-service-client`：`DataServiceClient` 与跨 Java/Python 接口 DTO。
6. `gateway-server`：对外 API 网关与路由。

各服务静态配置位于对应 `src/main/resources/application.yml`，服务有 MySQL/Flyway 配置，analytics 另外配置 Redis。运行环境实际注入值、配置覆盖和数据库连通性本次未核实。

### Python 服务

- `app/api/v1/analytics/`：分析、行情、市场、证券/指数和数据集相关 API。
- `app/api/v1/collection/`：采集任务执行/回调 API。
- `app/service/analytics/`：指标分析、条件求值、市场/指数及 Dataset 读取服务。
- `app/repository/`：基础、交易、财务数据访问。
- `app/tasks/`：基础数据、交易数据、财务数据及清洗/标准化/写入管线。
- `app/core/`：设置、数据库引擎、Redis 和提供者注册。

`main.py` 的应用 lifespan 会连接 Redis、登记任务；不检查真实部署是否成功连接。

### 前端主要页面

`src/views` 可见数据源、采集任务配置、采集执行/调度、运行监控、数据集与证券主数据页面；应用配置下有场景、视图、关注标的、指标、筛选、排行/对比、提醒规则和标签页面；应用展示下有市场概览、指数浏览、股票与指数详情。路由定义和 API 客户端说明前端入口与服务契约，不能独立证明后端端到端可用。

## 数据库迁移

- 采集服务：`backend/data-collection/data-collection-server/src/main/resources/db/migration/` 有 Flyway V1–V31，覆盖数据主题/类型、任务模板/版本/配置、映射、任务运行/快照、结果摘要、Dataset、日志/异常/问题记录、调度和数据源等。
- 分析服务：`backend/data-analytics/data-analytics-server/src/main/resources/db/migration/` 有 Flyway V1–V6，覆盖应用场景/关注/指标/视图配置、应用结果、规则消息、主数据来源与证券主数据、标签来源等。
- 两个服务配置 Flyway `enabled` 和 `classpath:db/migration`。迁移脚本可见性不代表数据库已迁移，亦不证明历史 schema 与这些脚本一致。本次没有连接数据库、执行迁移或读取迁移版本表。
- 未盘点所有外部行情数据库的物理 schema，也未把业务设计的表清单视作已存在数据库对象。

## 测试目录与执行现状

| 测试类型 | 位置 | 观测 |
|---|---|---|
| Java JUnit | `backend/**/src/test/java`，共 20 个 Java 测试/fixture 文件，集中在 analytics，另含 collection 测试。 | Maven 默认发现 JUnit 用例；MySQL 集成由 `analytics.alert.mysql.integration` 属性控制，Redis 集成由 `analytics.redis.integration` 控制，调用 Python 的测试支持 `analytics.python` 属性。实际结果统一见[基线测试记录](BASELINE.md#构建与测试执行记录)。 |
| Python unittest | `data-server/tests` 有 7 个测试模块；`test.py` 另为独立脚本，未执行。 | 可用 `python -m unittest discover -s tests -v`；部分模块包含 TestClient、异步数据库替身或 SQLite 内存夹具。实际结果见[基线测试记录](BASELINE.md#构建与测试执行记录)。 |
| Node.js | `frontend/tests` 有 8 个受版本控制文件：6 个 `.test.cjs`、2 个 `.browser.cjs`；另有 2 个被忽略的本地测试。 | 由 `node --test` 手动运行，没有 package test 脚本。浏览器测试使用 Vite/Chrome 与模拟接口，不等同于真实后端联调。实际结果见[基线测试记录](BASELINE.md#构建与测试执行记录)。 |

本次没有安装依赖。浏览器测试脚本另外需要 Chrome；集成测试需要临时 MySQL/Redis。测试可能访问的其他服务或真实数据库均未启动。

本次未执行浏览器测试、未执行两份被忽略的前端测试、未启用 Java MySQL/Redis 条件集成测试，未运行 `lint-fix`（该命令会改写源码），也没有独立 TypeScript 类型检查脚本的执行结果。构建成功仅限于本次前端 Vite 构建和 Java 跳过测试的离线 package，不代表上述检查通过。

## 配置、安全与可核验边界

- `.gitignore` 忽略环境文件、数据库/构建产物、日志、凭据及整个 `docs/`。工作区发现前端 `.env*`、Java YAML、Python Settings 中存在配置定义；此清单只记录文件角色，不记录 URL 凭据、密码、token 或实际环境值。
- Python Settings 定义 `TUSHARE_TOKEN` 等设置项，但本次没有读取其运行值或验证行情供应商连通性。
- `contracts/` 有 system、data 和 business service OpenAPI YAML，可作为接口契约参考；其与所有运行服务的完整一致性未做契约测试。
- 未核验容器编排、CI/CD、生产部署定义、运行数据库状态、Redis 数据、第三方数据源可用性、登录鉴权部署策略、真实采集结果及生产资源约束。

## 设计文档与代码对应关系

有效输入位于 `docs/baseline/existing/` 和 `docs/baseline/planned/`，正式文档已纳入 Git。历史副本比较属于上述核验提交；当前按 [PROJECT](../context/PROJECT.md#evidence) 导航使用有效版本。

当前投资基线文件实际名称为“投资研究与管理”；2026-12-20 的需求规格和概要设计 V1.0 是本项目 P/S/B/H 的正式输入。接口及物理数据结构按对应正式契约或后续详细设计维护。

| 文档 | 文档自述状态/日期 | 与代码的可确认关系 |
|---|---|---|
| `docs/baseline/existing/数据采集与管理概要设计_V1.10.md` | V1.10-review，修订稿，2026-11-06 | 描述采集管理、执行和查询追溯架构。可在 Java 采集模块、Python `tasks/`、采集数据库迁移中找到对应部分结构。需求、未完成功能和验收条款仍需逐条追踪；本次 Maven 构建也未完整通过。 |
| `docs/baseline/existing/数据应用与分析概要设计说明_V1.3.md` | V1.3-draft，草案，2026-12-12；声明核对基线为提交 `23dd589` | 存在 analytics API/server、Python 分析服务、应用页面、迁移和对应测试。当前提交已晚于它两个提交；文档第 2.4 节列出配置消费、关注概览、分组关系、测试契约等待完善事项。 |
| `docs/baseline/existing/数据采集与管理需求规格说明V1.5.md` | V1.5-review，修订稿，2026-06-01 | 是业务需求基线，不是当前实现或验收结果。与同名采集需求文件在 `docs/文档/数据采集与管理/v1_需求/` 内容相同。 |
| `docs/baseline/existing/数据应用与分析需求规格说明书_V1.1.md` | V1.1-draft，草案，2026-12-12 | 与同名分析需求文件在 `docs/文档/数据应用与分析/` 内容相同。描述模块范围与验收口径，不能替代实际测试。 |
| [投资需求 V1.0](../baseline/planned/投资研究与管理需求规格说明书_V1.0.md) | 需求基线，2026-12-20 | 定义 P/S/B/H 四域、11 个子系统、29 个业务模块及验收语义；当前投资工程事实须另外核对代码和测试。 |
| [投资概要设计 V1.0](../baseline/planned/投资研究与管理概要设计说明_V1.0.md) | 设计基线，2026-12-20 | 定义目标模块、对象、流程及技术机制；不表示目标机制已实现。详细接口和物理数据结构不在本文展开。 |

当前知识入口为 [Context](../context/PROJECT.md)、[模块知识](../knowledge/modules/) 和 [公共能力](../knowledge/capabilities/INDEX.md)，开发约束见 [规范索引](../standards/INDEX.md)。详细知识在所属目录维护，工程清单不复制完整需求和设计。

采集概要设计正文信息的编制日期为 2026-11-06，V1.10 修订行日期为 2026-11-09；该文档没有声明与 Git 提交一一绑定，不能仅按日期推断其对应代码版本。其“范围内待完善”也明确保留清洗规则维护和查询追溯完善事项。根 README 是较早的进度概述，前端 README 主要来自模板；backend 和 data-server README 信息很少，不能作为当前部署手册。

## 工程约定与 GitNexus

- 根 `AGENTS.md` 规定在探索前检查 GitNexus 并绑定仓库，探索时用 `query`/`context`，公共接口或共享服务重构前用 `impact`，跨模块路径用 `trace`，修改后用 `detect_changes` 和实际测试；不得把图谱当运行正确性证明。
- 仓库内仅发现根级 `AGENTS.md`；没有发现根 `.agents/skills` 或 `.codex/skills` 本地 skill 文档。此环境可用的 GitNexus 技能位于用户级 agent skills，不是仓库工程规范。
- GitNexus 仓库名 `exchange-platform`，索引提交 `23dd589`，索引落后当前 HEAD 两个提交。查询与上下文可辅助定位，但索引未刷新且 FTS 构建不可用，因此基线判断以当前源码为准。本次未重建索引。
