# invest-research

投资研究 Spring Boot 工程，沿用 data-analytics 的三模块布局；三个子模块直接继承 backend/pom.xml。已包含P/H/S业务入口，各模块完整性及验证边界见[STATUS](../../docs/development/STATUS.md)。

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

包根为 `com.exchange.platform.research`，入口为 `InvestResearchApplication`；Controller/Service/Mapper/Entity及所属Flyway迁移已随实际功能建设。

在 backend 目录构建：

```bash
mvn -B -ntp -pl invest-research/invest-research-server,invest-research/invest-research-client -am -DskipTests package
java -jar invest-research/invest-research-server/target/invest-research-server-1.0.0-SNAPSHOT.jar
```

使用 Java 17。启动前准备独立 MySQL 库 `sys_invest_research` 和 Redis，并通过环境变量提供当前环境的连接信息；工程初始化不创建数据库或修改其他服务的数据。Flyway复用该数据源，迁移现至V14；不要对已有环境执行clean/repair代替核对版本及checksum。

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

网关默认将 `/api/v1/research/**` 转发到 `http://localhost:8083`；如果改变服务端口，应同步调整网关目标地址。S运行最小控制前缀为`/api/v1/research/strategy-runtime`，契约及必需的受信环境适配见[strategy-runtime-v1](../../docs/contracts/strategy-runtime-v1.md)；当前G2无生产P/H环境适配，缺失明确拒绝。轮询开关`strategy.runtime.scheduler-enabled`默认true，关闭不删除持久工作；租约默认180秒。G1仍须配置`strategy.runner.coverage-file`并经已有Python服务计算，依赖可用不等于完整业务或阶段验收。

S原决策/运行查询前缀为`/api/v1/research/strategy-runtime/queries`，页面`/strategy-runtime`；原ID详情不依赖Runner或当前可执行性，字段及反馈SPI见[strategy-original-query-v1](../../docs/contracts/strategy-original-query-v1.md)。G3没有生产H/P反馈provider，无反馈明确表达；真实历史H适配仍属D4/G4。
