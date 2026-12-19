# GitNexus 与 Codex MCP 代码认知环境

核验日期：2026-12-15（Asia/Shanghai）  
核验分支：`master`  
源码与索引提交：`edc8aa5eab8e2c0560999752f873b7992f7d6518`  
输入：[BASELINE.md](BASELINE.md)、[REPOSITORY_INVENTORY.md](REPOSITORY_INVENTORY.md)。

## 1. 结论与本次变更

当前仓库已具备可使用的 Docker GitNexus 索引和 Codex HTTP MCP 集成。已完成当前提交的完整索引重建，并通过当前 Codex 会话实际调用工具及资源验证。图查询、全文检索、符号定位、调用链、影响分析和 PDG 控制依赖可用；向量检索未启用。该结论仅验证代码认知环境，不表示业务功能、运行服务或完整架构已经验收。

基线文档记录的源码提交为 `0160f54`，本次开始核对时实际 HEAD 已是 `edc8aa5`（“修改一些测试上的内容”）。旧索引仍为 `23dd589`，MCP 报落后 3 个提交；本次以实际工作区为准，没有改写两份基线文档。

本次持久化变更：更新被忽略的 `.gitnexus/` 索引，新增本人工维护文档；重启既有 `gitnexus-server` 以加载新索引。Codex MCP 原已配置且工具可调用，沿用该配置，没有重复注册服务、安装新版或改写用户配置。没有修改业务源码、根 AGENTS.md、已有 Skills、基线文档、根 `.gitignore` 或本地排除规则，没有启动业务服务、连接业务数据库或第三方数据源。

## 2. 实际工具与部署

| 项目 | 实际核验值 / 方法 |
| --- | --- |
| GitNexus CLI | `1.6.12`，由 `gitnexus-docker --version`、analyze 与 doctor 输出确认 |
| 容器 Node | `v22.22.2`，Linux x64 |
| LadybugDB | `0.18.3`，doctor 确认原生模块加载成功 |
| ONNX | `1.29.0`；本地 embeddings 后端受支持，但本索引 embeddings 为 0 |
| Codex CLI | `codex-cli 0.163.0` |
| 镜像标签 | `ghcr.io/abhigyanpatwari/gitnexus:latest`；本次未 pull 或升级 |
| 当前 MCP 服务镜像 ID | `sha256:6cce6ebfe86b7a820788efa308833c72fa0299ade3198cd3dddcea05436103bf` |
| 分析器构建摘要 | `sha256:262cf80deec8ff56ec019ac08406b7098bf40ae07756aa02ef8fa42720d3583e`，索引 runnerIdentity |
| 宿主入口 | `/usr/local/bin/gitnexus-docker`，内部运行临时 Docker 容器，不在宿主直接执行 GitNexus Node 程序 |
| 服务 | 已存在的 Docker 容器 `gitnexus-server`；`gitnexus serve --host 0.0.0.0 --port 4747` |
| 宿主监听 | `127.0.0.1:4747` 映射容器 `4747/tcp`；未对外公开监听 |

wrapper 将当前固定仓库挂到 `/workspace`，工作目录也为 `/workspace`，并复用命名卷 `gitnexus-data:/data/gitnexus`。它绑定了本机的指定仓库路径，不能认为在任意目录调用就会分析该目录。MCP 注册名为 `exchange-platform`，注册路径为 `/workspace`；所有本次仓库查询均显式传 `repo: "exchange-platform"`。

服务容器的 `/workspace` 是只读挂载，`/data/gitnexus` 是可写卷；分析 wrapper 的仓库挂载可写。只读服务降低意外改写源码的可能，但不能保证服务在索引发布/WAL 恢复期间总能重新打开数据库。本次实际遇到该问题，处理过程见第 4 节。服务当前 restart policy 为 `no`，没有验证开机自动恢复；重启机器后需检查并启动已有容器。

`latest` 标签不能锁定分析器版本。复现时需核对版本、镜像 ID 和索引 runnerIdentity；未来升级应另行记录版本并重建验证，本次没有将“已安装”当作“最新版”。

## 3. Codex MCP 配置与验证

现有用户级 `~/.codex/config.toml` 的 GitNexus 配置方式如下，仅展示无凭据的本地服务项：

```toml
[mcp_servers.gitnexus]
url = "http://127.0.0.1:4747/api/mcp"
```

连接链路为：Codex → 本机 HTTP MCP `/api/mcp` → Docker GitNexus 服务 → 注册仓库 `/workspace` → `.gitnexus/` 图库。没有在仓库中复制用户完整配置或认证内容，也无需额外创建仓库 `.mcp.json`。新环境应先安装/启动 Docker GitNexus 服务、建立索引并保证服务和分析容器使用相同仓库路径及注册卷，再为 Codex 配置此服务；不能仅写 TOML 就声称工具已接入当前会话。

实际验收通过：

- 当前会话列出了 18 个 GitNexus MCP 工具；实调了 `list_repos`、`query`、`context`、`cypher`、`trace`、`impact`、`pdg_query`、`check`、`detect_changes`。
- `list_repos` 仅返回 `exchange-platform`，重启后提交为 `edc8aa5`，不再返回 behind 告警，统计与磁盘元数据一致。
- 读取了 `gitnexus://repo/exchange-platform/context` 和 `/schema` 资源；`runner_identity_schema_status: current`、`incomplete_reasons: []`。该空数组不覆盖下文单个查询的 lower-bound 和流程截断警告。
- `context(include_content: true)` 能读取 Python 分析 API 的符号内容，与当前源文件相符。
- 更新完成后 MCP 调用成功，无需更改 Codex URL 或重新安装客户端集成。

本次使用 [OpenAI Docs 技能](/home/deyam/.codex/skills/.system/openai-docs/SKILL.md) 辅助核对配置方式。官方页面 `https://developers.openai.com/codex/mcp` 与 `https://developers.openai.com/codex/config-reference` 本次抓取均返回 HTTP 403，未据此确认最新官方参数表；上面的集成结论依据本机既有配置、客户端版本与真实 MCP 调用。没有为获取文档另装文档 MCP。

## 4. 索引重建记录与最终状态

依次执行，没有启动多个索引写入器：

| 操作 | 实际结果 |
| --- | --- |
| `gitnexus-docker analyze --index-only --pdg` | 增量成功，约 18.9 秒；37,963 nodes / 83,371 edges。FTS 缺失 `Property.property_fts`，关键词检索降级 |
| `gitnexus-docker analyze --repair-fts --index-only` | 退出 1，同一 FTS 缺失未修复 |
| `gitnexus-docker analyze --index-only --pdg --force` | 完整重建成功，约 29.2 秒；复用 728 个文件的 parser 缓存，恢复 FTS |
| `docker restart gitnexus-server` | 成功；随后 MCP 重新读取最新图与元数据 |
| `gitnexus-docker status --json` | `status: up-to-date`、`contentDrift.status: current`、`coveredFiles: 817`、runnerIdentity current |
| `gitnexus-docker doctor` | graph 和 FTS available，VECTOR extension unavailable；扩展为 load-only 离线模式 |

刷新期间尝试 MCP 查询曾返回数据库暂不可用，包括只读挂载无法 rename WAL 和文件读取异常；完整重建后查询可恢复，但 freshness 元信息仍停留旧提交，重启服务后恢复一致。不能把这些错误解释成“没有相关代码”。后续更新采用第 7 节的停读、单写、重载流程。

最终索引时间：`2026-12-15T08:13:20.198Z`，即北京时间 16:13:20。最终统计：

| 项目 | 值 |
| --- | --- |
| 文件节点 | 818 |
| 总节点 | 39,086（含代码及分析生成节点，不等于业务符号数） |
| 关系 | 82,838 |
| 自动社区 | 502 |
| 自动流程 | 980 |
| embeddings | 0 |
| graph / FTS | available / available |
| vectorSearch | unavailable |
| 内容保留 | `full`，本地索引含源文本 |
| 单文件上限 | 524,288 bytes（512 KiB） |

`coveredFiles: 817` 是 status 内容漂移检查口径，818 是 File 节点计数，不强行将两者解释为同一指标。以下文件覆盖直接查询 File 节点再与当前 `git ls-files` 及磁盘文件逐项对照；818 条路径均真实存在。

## 5. 前端 / Java / Python 覆盖

图文件清单查询：

```cypher
MATCH (f:File) RETURN f.filePath AS path ORDER BY path
```

按顶层路径：frontend 304、backend 417、data-server 92、contracts 3、根目录 2，共 818。主要扩展名：Java 357、TS 146、Vue 131、Python 90、SQL 37。另含 XML/POM、SCSS、JSON、部分 YAML 和 Markdown 等；File 节点存在不等于该格式有完整语义模型。

| 当前 Git 受控文件集合 | 源码数 | 已索引 | 说明 |
| --- | ---: | ---: | --- |
| Java 生产源码（排除 `src/test`） | 345 | 345 | 含 common、analytics、collection、data-service-client、gateway |
| Java 测试源码 | 20 | 12 | 下列 8 个受控文件仍被现有忽略模式排除 |
| 前端 TS + Vue | 277 | 277 | 含页面、路由、API 客户端和类型 |
| Python `.py` | 90 | 90 | `tests/` 内 6 个，其他路径 84 个；这是路径分类，不表示 84 个全是生产代码 |
| SQL | 37 | 37 | 采集迁移 31、分析迁移 6；不代表读取了数据库 |
| contracts YAML | 3 | 3 | 文件覆盖，不表示已验收契约一致性 |

缺失的 Java 文件均在 `src/test/java/com/exchange/platform/.../service/`：

- analytics：`AnalysisExecutionMySqlTest.java`、`AnalysisStoreFixture.java`、`MetricAnalysisServiceTest.java`、`MetricReaderMySqlTest.java`、`ScreeningConditionTest.java`、`TemporalTestSupport.java`、`TradeCalendarMasterDataTest.java`。
- collection：`DatasetTemporalMetadataTest.java`。

`git check-ignore --no-index -v` 将这些文件都定位到根 `.gitignore:38` 的 `backend/**/test/**/*`。因此 Git 已跟踪不保证 GitNexus 会收录；测试覆盖结论必须直接读取源码。本次未调整忽略策略，也未宣称全部测试被索引。前端索引包含 5 个 `.cjs`，现有忽略规则也会排除部分已跟踪/本地测试。`docs/` 下 File 节点为 0，包括输入文档和本报告；不能依赖 GitNexus 检索本地设计资料。

## 6. 典型代码验证与源码交叉核对

以下均为当前 MCP 调用的实际结果。先用 query 定位，再以 `context` 的 UID 或文件提示消歧；同名方法尤其应使用 UID。直接把 `Class.method` 当作 name 曾返回 not_found，不能据此认定符号缺失。

### 6.1 采集域

| 检查 | 索引结果与源码核对 |
| --- | --- |
| `query("TaskRun")` | 返回 Java `ExecutionConverter.toRunView` 流程及前端 `executionApi.ts` 的 `createTaskRun`、`executeTaskRun` 等定义 |
| `query("task_manager")` | 返回 Python Registry 及 Java DataServiceClient 相关符号；关键词是定位辅助，排名不等于真实架构关联 |
| `query("StockBasicDataTask")` | 命中 `data-server/app/tasks/basic_data/stock_basic_data_task.py` 的类与 `stock_basic_data_handler` |
| Java `context` | `ExecutionServiceImpl.executeTaskRun` 定位为 174–220 行（含注解）；真实方法声明 176 行、Feign 调用 203 行 |
| Java `trace` | Controller → ExecutionServiceImpl、ExecutionServiceImpl → DataServiceClient 均成功，各 1 跳，CALLS confidence 0.85 |
| Java `impact(upstream, depth=2)` | 3 个影响符号：直接 Controller.executeTaskRun / Scheduler.handleScheduler，间接 Scheduler.pollAndExecute；源码 Controller:65、Scheduler:94 确有调用 |
| Python handler `context` | `stock_basic_data_handler` 47–51 行，调用 `BaseCollectTask.execute`，与真实继承及 `await task.execute(request)` 一致 |
| 跨 Java/Python `trace` | DataServiceClient.executeTaskRun → collection_api.execute_task_run 返回 `no_path`，没有将其视作接口不存在 |

跨语言手工核对：Java Feign 的 `/api/v1` + `/collection-task/task-runs/execute`，与 Python APIRouter 的 `/collection-task` + `/task-runs/execute` 及 v1 前缀对应。Python 端使用 `BackgroundTasks.add_task(service.task_run_executor, request)`，不是直接同步调用采集 handler。Registry 以 `handler_name` 字符串查找函数，`stock_basic_data_handler` 通过注册存入字典；图上 incoming 为空不能证明 handler 未使用。

Java 执行服务 context/impact 返回 `epistemic: lower-bound`、`dispatchBoundary: 2`，提示接口分派边界；LOW 是静态工具风险评分，不能据此认定改接口安全。

还发现误连：Java `ExecutionServiceImpl.executeTaskRun` 的 context 将自身列为 incoming/outgoing 调用，但真实源码该段没有递归，自身之外实际调用的是同名 Feign 方法。应按接收者、参数与源行核对同名方法，不能把每条 CALLS 都当精确事实。
<已修改> 将 Feign 调用的 `executeTaskRun` 改为 `executeTaskRunByServer`，并在源码中确认该方法存在。

### 6.2 应用分析域

| 检查 | 索引结果与源码核对 |
| --- | --- |
| `query("MetricAnalysisService")` | 返回 Java MetricValueQueryService / Comparison 等相关定义和流程；实际分析实现位于 `service/support/MetricAnalysisService.java`，不能猜测为 `service/MetricAnalysisServiceImpl` |
| Java `context("evaluate", file_path=...MetricValueQueryServiceImpl.java)` | 定位 70–75 行；源码将请求转交 `analysis.evaluate(...)` |
| Java `trace` | 用 UID 消歧后，MetricValueQueryServiceImpl.evaluate#7 → support/MetricAnalysisService.evaluate#7 成功，1 跳、confidence 0.85；目标还有 #8 重载 |
| Java `impact(upstream, depth=2)` | 总 10 个影响符号（每层 5 个），直接包含提醒 evaluateBatch、对比/排行/筛选 execute、queryMetricValues。对应源码调用位于 AlertMessageServiceImpl:130、ComparisonServiceImpl:69、RankingServiceImpl:75、ScreeningServiceImpl:82 |
| `query("query_dataset_values")` | 命中 DatasetReadService 和 analytics_api 的定义，即使 processes 为空仍能定位代码 |
| Python `context` | DatasetReadService.query_dataset_values 为 19–37 行，真实代码调用校验、SQL 构建、读取及时间转换四个辅助方法，图中对应出边存在 |
| Python `trace` | analytics_api.query_metric_values → DatasetReadService.query_dataset_values 成功，1 跳、confidence 0.85；真实调用在 analytics_api.py:30 |
| Python `impact(upstream, depth=2)` | 1 个已解析调用者 query_metric_values；`receiverTyping: 4`、lower-bound，不能解释为完整调用集合 |
| `pdg_query(mode="controls", limit=3)` | DatasetReadService 文件匹配 69 条控制依赖，返回 3 条且 `truncated: true`；第 138 行条件控制第 139 行 ValueError，与源码一致。没有声称验证全部 PDG 语义 |

Java evaluate 影响报告为 lower-bound，`receiverTyping: 1`、`dispatchBoundary: 9`；原始 risk 为 CRITICAL，riskSharedAxes 为 MEDIUM。这是工具不同评分口径，不是业务故障结论。该次输出还受 maxTokens 截断，引用的总计来自 summary/byDepthCounts，不能把可见列表当完整枚举。

Java `queryDatasetMetricValues` 的 Feign route 与 Python `/data-analytics/metric-values/query` 在源码中可对应，但 HTTP 契约桥、网关重写、JSON 字段和实际网络连通性仍需单独验证。

### 6.3 前端与额外结构检查

前端 `context` 精确定位 `frontend/src/api/execution/executionApi.ts:16–18` 的 `executeTaskRun`。源码第 17 行通过 `http.post` 调用带 runId 的模板 URL；`TaskCreatePage.vue:92` 导入，第 154 行直接调用。然而 context 返回空 incoming/outgoing 且标记 exact。该实例证明 exact 不能替代别名解析和 Vue 源码核查，也不能据“无调用者”删除代码。

`check(cycles=true)` 返回 1 个导入环，枚举 complete：Python `tasks/pipeline/__init__.py` ↔ `base_collector.py`。真实源码确实互相导入；本次仅确认结构事实，没有据此判定运行失败，也未修复业务代码。

行号注意：本版本 raw Cypher 与单仓库 trace 使用 0-based 行号，而 context/query 和 PDG 展示通常为 1-based。例：采集 trace 的 55 / 173 对应编辑器中的注解起点 56 / 174；Python trace 的 27 / 18 对应编辑器 28 / 19。应参考 schema 并对照源码，避免一行偏移。

## 7. 索引更新流程

采用人工触发、单写入器、更新后验证。没有增加后台 watch、自动 git hooks、定时 pull、自动提交或 wiki 生成任务。

1. 在仓库根目录确认 `git rev-parse HEAD`、`git status --short`，用 `gitnexus-docker status --json` 和 MCP `list_repos` 核对注册名、路径、提交及内容漂移。HEAD 相等仍需检查未提交源码变化。
2. 安排索引维护窗口，停止对该库的 MCP 查询。对于当前只读挂载服务，建议先 `docker stop gitnexus-server`，避免刷新中的数据库恢复/缓存问题；确认没有另一个 analyze/watch 在运行。
3. 只执行一个 `gitnexus-docker analyze --index-only --pdg`。`--index-only` 避免自动注入 AGENTS/CLAUDE/Skills，`--pdg` 保留已使用的依赖层。merge、切换分支、重要源码修改或 status stale 后重新执行。
4. 遇 FTS 降级可串行运行 `gitnexus-docker analyze --repair-fts --index-only`；仍失败再使用 `gitnexus-docker analyze --index-only --pdg --force`。force 会重建图和 FTS，但仍可能复用 parser 缓存；更换解析规则且需禁用缓存时才考虑 `--no-parse-cache`。
5. 检查 analyze 退出码、最终 `capabilities`、`status --json` 及必要的 `doctor`。graph 成功但 FTS 失败应记为降级，不能仅看命令成功提示。失败时保留诊断，不直接删除库或手工处理 WAL/恢复文件。
6. 已停止服务则 `docker start gitnexus-server`；若服务一直运行但读到旧元信息或数据库错误，则 `docker restart gitnexus-server`。本次实测了后者；停服再建的流程是针对已观察到问题的后续维护约定。
7. 再读 MCP list/context，确认 commit、时间和统计一致；至少执行一次 query、一个符号 context 和一条已知 trace。若编辑了代码，还须运行 `detect_changes` 和对应真实测试。图谱结果不能代替测试。

不在宿主执行 `npx gitnexus`、`gitnexus` 或 `.gitnexus/run.cjs`。工具资源中的通用 npx 提示不覆盖本仓库 Docker 约定。无 Docker 权限时按环境机制授权；本次沙箱内 socket 被拒绝，授权后的 Docker wrapper 执行成功。

## 8. 生成文件与 Git 管理规则

| 类别 | 位置 / 管理方式 |
| --- | --- |
| 人工维护规范 | 根 `AGENTS.md`、用户 Skills；保持人工所有权，索引时始终使用 index-only |
| 人工报告 | `docs/bootstrap/*.md`；记录版本、操作与限制，不由 GitNexus 自动覆盖 |
| 自动索引与缓存 | `.gitnexus/lbug*`、`gitnexus.json`、`meta.json`、`parse-cache/`、`parsedfile-cache/`、`run.cjs` 等；可再生成，不提交，不手工修改其 JSON 冒充新索引 |
| 本机集成 | `~/.codex/config.toml`、Docker 注册卷及宿主 wrapper；属于环境配置，不把完整文件或本地敏感项复制到仓库 |
| 临时证据 | 本次覆盖路径清单、源文件 hash 检查等置于 `/tmp/task02-*`；临时目录不是长期报告来源 |

现有忽略机制已经生效：

- `.git/info/exclude:7` 忽略 `.gitnexus/`；这是本机规则，不随 clone 传播。
- `.gitnexus/.gitignore` 内容为 `*`，目录内生成内容也被排除。
- 根 `.gitignore:189` 忽略 `docs/`，因此本报告和两份输入基线文档不会出现在普通 `git status` 中。
- 根规则还排除构建产物、环境文件等；不能通过关闭全部 Git 忽略来追求表面覆盖率。

确定的管理策略是：索引整体保持本地忽略，人工报告与索引分离；团队化时应将 `/.gitnexus/` 写入受控根忽略规则，将需要交接的 bootstrap 人工文档显式纳入版本管理，保留其他私有 docs 的排除。本次只输出报告，未改变既有忽略范围或 staging 状态。

若下一步实施共享规则，应使用最小例外而不是开放整个 docs，例如将现有 `docs/` 调整为 `docs/*`，再加 `!docs/bootstrap/`、`docs/bootstrap/*`，只放行 `BASELINE.md`、`REPOSITORY_INVENTORY.md`、`CODE_INTELLIGENCE.md`；实际纳入前需人工检查这些报告内容。本文不声称已经完成 Git 交接。Java 测试索引缺口若需补齐，可评审受控 `.gitnexusignore` 的定向否定规则并重新验证覆盖，避免取消对环境文件、依赖和本地资料的整体忽略。

## 9. 已知限制与验收边界

- **流程是抽样静态图。** 重建日志明确：1,364 个候选入口有 1,164 个未被选入，跳过 1,299 个 callee，18 次 walk 因预算截断。980 条流程及 502 个社区是自动分析产物，不是完整业务架构，也不是设计文档的逐条实现证明。
- **动态调用不完整。** Spring DI/AOP、接口代理、Python registry/Depends/BackgroundTasks、继承覆写和前端运行时路由/组件事件都可能缺边。`@Transactional` 被识别为 possible proxy、activation unknown，不证明事务实际生效。
- **类型推断与同名符号有限。** 重建报告 2,035 个属性访问站点仅在其他语言存在同名字段，分析器拒绝跨语言推断。context 的 lower-bound、receiverTyping、dispatchBoundary 及输出截断都必须保留解释；exact 或零计数也需回查源码。
- **跨语言 HTTP 不是普通 CALLS。** 本次 Java→Python trace 无路径；应结合 Feign 注解、FastAPI 路由前缀、DTO、OpenAPI、前端客户端和网关配置人工串联。没有配置跨仓库 group bridge，没有导入 Spring Actuator 运行快照或 AsyncAPI 文件。
- **配置覆盖不等于运行值。** 部分 YAML/Spring 属性有节点，但环境变量、配置中心、部署覆盖、Secrets、URL 运行注入没有验证。全文 full 保留会将被扫描源码文字保存在本地，索引应按源码资料保护，不共享数据库文件。
- **数据库仅静态文件可见。** 37 个迁移文件和 SQL 构造代码不证明 schema/表/字段在数据库中存在；动态 schema/table/field 映射、真实 Flyway 状态、查询计划和数据内容未验证。索引不代替数据库盘点。
- **搜索不保证召回。** `executeTask` 等不匹配实际符号的关键词可以返回空；应改用实际词如 TaskRun，再用 context/UID、Cypher、`rg` 和源码验证。FTS 已恢复但没有 embeddings/VECTOR，不声称具备已验收的语义检索；中文自然语言召回未专项验收。
- **测试不完整。** 缺失 8 个 Java 测试及部分前端测试；图上没有调用/影响不能代表测试或回归范围为空。本次未重跑业务构建和测试，理由是没有业务代码变更；任务验收使用真实 MCP 冒烟调用、状态诊断和源码/覆盖静态核对，业务测试基线仍见 BASELINE。

## 10. 完成检查

MCP `detect_changes(scope="all")` 实际返回 `No changes detected`，普通 Git 已跟踪文件 diff 为空；这不会覆盖被忽略的新报告和 `.gitnexus/`。AGENTS.md 与两份输入文档的 SHA-256 核对未变，未新增或覆盖 Skills。后续只修改报告文字无需再次重建业务索引，按本文件忽略状态检查和文档校验即可。
