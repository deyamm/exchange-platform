# invest-research

投资研究 Spring Boot 工程骨架，沿用 data-analytics 的三模块布局；三个子模块直接继承 backend/pom.xml。

```text
invest-research/
  invest-research-api/       对外 DTO、请求、响应、枚举及协议支持
  invest-research-client/    Feign 客户端与配置目录
  invest-research-server/    启动入口、Controller/Service/Mapper/Entity/Converter
    src/main/resources/
      application.yml
      mapper/
      db/migration/
```

包根为 `com.exchange.platform.research`，入口为 `InvestResearchApplication`。空分层目录用 `.gitkeep` 保留；尚无业务类、Feign 接口、自动配置注册或数据库迁移。

在 backend 目录构建：

```bash
mvn -B -ntp -pl invest-research/invest-research-server,invest-research/invest-research-client -am -DskipTests package
java -jar invest-research/invest-research-server/target/invest-research-server-1.0.0-SNAPSHOT.jar
```

使用 Java 17。启动前准备独立 MySQL 库 `sys_invest_research` 和 Redis，并通过环境变量提供当前环境的连接信息；工程初始化不创建数据库或修改其他服务的数据。Flyway 复用该数据源的连接配置，目前迁移目录为空。

| 环境变量 | 默认值 / 含义 |
|---|---|
| INVEST_RESEARCH_PORT | 8083 |
| INVEST_RESEARCH_DB_URL | 本机 MySQL 的 sys_invest_research，时区 GMT+8 |
| INVEST_RESEARCH_DB_USERNAME | root |
| INVEST_RESEARCH_DB_PASSWORD | 空；按环境设置 |
| INVEST_RESEARCH_REDIS_HOST | 127.0.0.1 |
| INVEST_RESEARCH_REDIS_PORT | 6379 |
| INVEST_RESEARCH_REDIS_PASSWORD | 空；按环境设置 |
| INVEST_RESEARCH_REDIS_DATABASE | 1 |

网关默认将 `/api/v1/research/**` 转发到 `http://localhost:8083`；如果改变服务端口，应同步调整网关目标地址。当前无业务 Controller，新增路由不会提供业务接口。后续业务按所属域逐步实现，工程骨架不代表 P/S/B/H 模块已实现或验收。
