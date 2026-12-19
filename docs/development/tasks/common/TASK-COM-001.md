# TASK-COM-001 invest-research 工程骨架初始化

## 1. 任务基本信息

- 编号 / 类型 / 状态：TASK-COM-001 / CAPABILITY（工程基础） / DONE。
- 能力：复用 CAP-01 工程基础协议与追踪；新增投资服务工程骨架，不新增业务能力编号。
- 阶段 / 归属：D0 工程初始化；backend/invest-research，P/S/B/H 业务仍未开始。
- 授权：2026-12-18 用户要求参照 data-analytics 初始化 invest-research 目录、POM、YAML 和必要文件，接入 backend 父工程，并列出同步初始化内容。
- 基线：master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19。
- 前置：上一任务 TASK-KNW-001 已完成，CURRENT 无活动任务；ISSUE-017 的 docs 本地忽略限制继续保留，ISSUE-018 不在本次处理范围。

## 2. 目标、范围与复用

按 data-analytics 的 api/client/server 三模块及分层目录初始化，复用 Java 17 / Spring Boot 2.7.18 / Spring Cloud 2021.0.9 和 common-core/common-service-starter。三个子模块直接继承 backend，不增加中间聚合 POM。

只初始化工程：不实现 P/S/B/H 实体、接口、计算、迁移及业务状态，不复制 analytics 的业务类、迁移或数据源。client 保留 Feign 依赖及包目录，无接口时不注册自动配置。

GitNexus MCP list_repos/query/context 已核验 exchange-platform；起始索引提交与 HEAD 一致，Docker status 为 up-to-date、contentDrift=current、runnerIdentityStatus=current。图谱 query 含无关匹配，以源码及 POM/YAML 为准。未修改既有共享符号或业务接口，无符号重构 impact 需求。

## 3. 实施方案

1. 创建 invest-research-api/client/server POM 与 src/main 分层目录，空目录使用 .gitkeep 保留。
2. 添加必要启动类 InvestResearchApplication、Spring Boot 打包插件及 application.yml；端口 8083，包 com.exchange.platform.research，独立 sys_invest_research 数据源；凭据从环境变量读取。
3. backend/pom.xml 注册三个模块并管理 api/client 版本；网关新增 /api/v1/research/** → localhost:8083 路由。
4. 添加模块 README，明确配置和启动要求；增量更新当前任务、CURRENT、STATUS 及 CAP-01 使用方事实。
5. 验证 Maven 聚合模型、新模块编译及可执行 JAR 打包、配置结构和变更边界，执行 detect_changes 并按需刷新索引。

## 4. 契约及影响边界

- 依赖方向：client → api → common-core；server → api/common-service-starter，不依赖其他业务 server。
- 网关仅追加新前缀，原 analytics/collection 路由保持原样；无业务 Controller 时新前缀没有业务接口。
- 数据库只声明新服务独立配置，不连接或修改现有库，不创建业务迁移；Flyway 延用现有机制，后续真实数据库环境再验证。
- 代码修改仅 backend/pom.xml、backend/invest-research/**、网关路由；文档仅相关工程知识与开发管理文件。起始 AGENTS/.agents 修改和三份计划删除均保护。

## 5. 验证及完成要求

已有 Maven 工具与缓存依赖下完成新模块及所需公共模块 package（跳过业务测试）；确认三个模块聚合、内部依赖版本、启动入口、YAML 可解析及新包名一致。本次配置骨架不新增镜像实现的单元测试；自检覆盖交付即可，不要求独立审查。真实 MySQL/Redis/网关部署及投资业务验收未纳入本次交付，后续业务任务负责。

## 6. 实际结果及交接

已创建三个 POM、21 个 .gitkeep 分层目录占位、InvestResearchApplication、application.yml 和模块 README；backend 父 POM 添加三个 reactor 模块及 api/client 版本管理；网关追加 research 前缀。server 添加 spring-boot-maven-plugin，生成可执行 JAR。未复制 analytics 业务、迁移及其远程客户端依赖，凭据使用环境变量。

2026-12-18 验证（Java 17.0.15 / Maven 3.9.15，源码为起始 HEAD 加本任务未提交修改）：

| cwd / 命令或检查 | 实际结果及边界 |
|---|---|
| backend：`mvn -o -B -ntp validate` | 退出码 0；含父项目共 14 个 reactor 项目全部 SUCCESS；仅模型验证 |
| backend：`mvn -o -B -ntp -pl invest-research/invest-research-server,invest-research/invest-research-client -am -DskipTests package` | 退出码 0；父项目、两个 common、三个 research 共 6 项 SUCCESS；测试明确跳过 |
| Python 3 / PyYAML / ElementTree / ZipFile 一次性检查 | 两份 YAML 解析、三个 POM 父路径/标识、父工程 13 子模块、三个 JAR、Boot manifest/启动 class/配置及 api 运行依赖均通过 |
| `git diff --check` / 保护路径 SHA-256 比对 | 通过；起始 AGENTS/.agents 内容未改变；三份计划删除未恢复 |
| GitNexus MCP `detect_changes(scope=all)` | risk=low、affected_processes 为空；包含起始 AGENTS/计划变更，未跟踪骨架不完整覆盖，另用源码及产物验证 |

首轮 package 因工作目录误用仓库根而无法选择 reactor 项目，未编译；更正为 backend 后上述正式验证通过。未执行真实 MySQL/Redis、网关部署联通、业务单元/集成测试或投资业务验收；不将 skipTests 打包视为业务测试通过。本次无需独立审查，完成条件限工程结构、配置和打包自检。

相关知识增量：PROJECT 工程数量/树、CAP-01 使用方事实、STATUS 工程骨架范围及 CURRENT；无业务契约/计算规则/已有问题状态变化；新增工具环境问题 ISSUE-019。无本次必交剩余工作，P/S/B/H 功能按未来明确授权开展。未暂存/提交/推送；docs/ 受原忽略规则影响，仅本地交付，ISSUE-017 限制未改变。

GitNexus：`gitnexus-docker analyze --index-only --pdg` 退出码 0，图索引更新为 2026-12-18T09:35:41.767Z；39,140 节点、82,864 边。最终 status 为 up-to-date、contentDrift=current、runnerIdentityStatus=current，graph available。FTS 构建因 Property.property_fts 的 Invalid UTF-8 失败；`analyze --index-only --repair-fts` 重试退出码 1，最终 fts=unavailable/build-failed，记录 ISSUE-019，不冒称关键词索引正常。无继续运行的本任务构建、服务或索引进程。

任务状态 DONE，仅代表已授权工程初始化完成；当前无活动任务。下一窗口按新授权工作，保留现有未提交修改及忽略的知识文件。
