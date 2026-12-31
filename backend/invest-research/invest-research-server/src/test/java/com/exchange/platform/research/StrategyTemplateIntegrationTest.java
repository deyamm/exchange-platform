package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThat;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.client.RestTemplate;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.exchange.platform.research.api.response.StrategyEventView;
import com.exchange.platform.research.api.response.StrategyInstanceView;
import com.exchange.platform.research.service.AccountService.HistoricalContext;

/** 真MySQL/Flyway→M/A/research→FastAPI→固定制品及Runner；投资状态仅使用隔离夹具。 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class StrategyTemplateIntegrationTest {
    /** 仅扫描生产research层，避免普通启动扫描到其他JUnit嵌套的M/A测试应用。 */
    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    @org.springframework.boot.autoconfigure.EnableAutoConfiguration
    @org.springframework.scheduling.annotation.EnableScheduling
    @org.springframework.context.annotation.ComponentScan(basePackages = {
        "com.exchange.platform.research.controller", "com.exchange.platform.research.service"})
    @org.mybatis.spring.annotation.MapperScan("com.exchange.platform.research.mapper")
    static class ResearchTestApplication {
        /** Production P IDs always use the real adapter; old synthetic S tests keep their explicit fixture. */
        @org.springframework.context.annotation.Bean
        com.exchange.platform.research.service.support.StrategyEnvironmentAdapter independentRuntimeEnvironment(
                javax.sql.DataSource source,
                com.exchange.platform.research.service.support.PortfolioStrategyStateReader state,
                com.exchange.platform.research.mapper.PortfolioStrategyBindingMapper bindings,
                com.exchange.platform.research.mapper.PortfolioMapper portfolios,
                com.exchange.platform.research.mapper.PortfolioConfigurationMapper configurations,
                java.time.Clock clock) {
            RuntimeEnvironmentFixture fixture = new RuntimeEnvironmentFixture(source, "INDEPENDENT_PORTFOLIO");
            com.exchange.platform.research.service.support.PortfolioEnvironmentAdapter production =
                new com.exchange.platform.research.service.support.PortfolioEnvironmentAdapter(state, bindings, portfolios, configurations, clock);
            return new com.exchange.platform.research.service.support.StrategyEnvironmentAdapter() {
                /** Dispatch only the old synthetic objects to the old fixture. */
                private com.exchange.platform.research.service.support.StrategyEnvironmentAdapter owner(
                        com.exchange.platform.research.entity.StrategyInstance i) {
                    return i.getExecutionObjectId().startsWith("PORT") ? production : fixture;
                }
                /** Exact production environment. */
                public String environment() { return "INDEPENDENT_PORTFOLIO"; }
                /** Only time is controlled for deterministic P window tests. */
                public java.time.LocalDateTime logicalTime(com.exchange.platform.research.entity.StrategyInstance i) {
                    return owner(i).logicalTime(i);
                }
                /** P originals and real source preparation. */
                public JsonNode read(com.exchange.platform.research.entity.StrategyInstance i, java.time.LocalDateTime t) {
                    return owner(i).read(i, t);
                }
                /** Production local fence. */
                public JsonNode lock(com.exchange.platform.research.entity.StrategyInstance i, java.time.LocalDateTime t) {
                    return owner(i).lock(i, t);
                }
                /** Production lifetime binding, including unique constraints. */
                public void created(com.exchange.platform.research.entity.StrategyInstance i) { owner(i).created(i); }
                /** Production pause cancellation. */
                public void stopped(com.exchange.platform.research.entity.StrategyInstance i) { owner(i).stopped(i); }
            };
        }

        /** Default wall clock for old tests; P cases explicitly advance an isolated Shanghai clock. */
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        java.time.Clock pStrategyTestClock() {
            return new java.time.Clock() {
                /** Clock interface uses UTC instants. */
                public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
                /** Business services perform the explicit Shanghai conversion. */
                public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
                /** The mutable value is test time only, never investment state. */
                public java.time.Instant instant() {
                    return pStrategyInstant == null ? java.time.Instant.now() : pStrategyInstant;
                }
            };
        }

        /** Verifies funds-environment capability and attempt isolation without creating a fake account product. */
        @org.springframework.context.annotation.Bean
        com.exchange.platform.research.service.support.StrategyEnvironmentAdapter dailyRuntimeEnvironment(javax.sql.DataSource source,
                com.exchange.platform.research.service.support.DailyAccountStateReader state,
                com.exchange.platform.research.mapper.DailyStrategyBindingMapper bindings,
                com.exchange.platform.research.mapper.AccountExecutionMapper executions) {
            RuntimeEnvironmentFixture fixture = new RuntimeEnvironmentFixture(source, "DAILY_ACCOUNT");
            var production = new com.exchange.platform.research.service.support.DailyEnvironmentAdapter(state, bindings, executions);
            return new com.exchange.platform.research.service.support.StrategyEnvironmentAdapter() {
                private com.exchange.platform.research.service.support.StrategyEnvironmentAdapter owner(com.exchange.platform.research.entity.StrategyInstance i) {
                    return i.getExecutionObjectId().startsWith("ACCT") ? production : fixture;
                }
                public String environment() { return "DAILY_ACCOUNT"; }
                public java.time.LocalDateTime logicalTime(com.exchange.platform.research.entity.StrategyInstance i) { return owner(i).logicalTime(i); }
                public JsonNode read(com.exchange.platform.research.entity.StrategyInstance i, java.time.LocalDateTime t) { return owner(i).read(i, t); }
                public JsonNode lock(com.exchange.platform.research.entity.StrategyInstance i, java.time.LocalDateTime t) { return owner(i).lock(i, t); }
                public void created(com.exchange.platform.research.entity.StrategyInstance i) { owner(i).created(i); }
                public void stopped(com.exchange.platform.research.entity.StrategyInstance i) { owner(i).stopped(i); }
            };
        }

        /** Historical clock is a fixture fact, independent from machine date. */
        @org.springframework.context.annotation.Bean
        com.exchange.platform.research.service.support.StrategyEnvironmentAdapter
                historicalRuntimeEnvironment(
                        javax.sql.DataSource source,
                        com.exchange.platform.research.service.support.HistoricalAccountState state) {
            RuntimeEnvironmentFixture fixture =
                    new RuntimeEnvironmentFixture(source, "HISTORICAL_BACKTEST");
            com.exchange.platform.research.service.support.HistoricalEnvironmentAdapter production =
                    new com.exchange.platform.research.service.support.HistoricalEnvironmentAdapter(
                            state);
            return new com.exchange.platform.research.service.support.StrategyEnvironmentAdapter() {
                /** 按真实ACCT身份选择生产H适配，旧合成对象沿既有夹具。 */
                private com.exchange.platform.research.service.support.StrategyEnvironmentAdapter owner(
                        com.exchange.platform.research.entity.StrategyInstance i) {
                    return i.getExecutionObjectId().startsWith("ACCT") ? production : fixture;
                }

                /** 声明历史回测环境。 */
                public String environment() {
                    return "HISTORICAL_BACKTEST";
                }

                /** 读取所属环境的可信时钟。 */
                public java.time.LocalDateTime logicalTime(
                        com.exchange.platform.research.entity.StrategyInstance i) {
                    return owner(i).logicalTime(i);
                }

                /** 读取所属原状态。 */
                public JsonNode read(
                        com.exchange.platform.research.entity.StrategyInstance i,
                        java.time.LocalDateTime t) {
                    return owner(i).read(i, t);
                }

                /** 在S提交中锁定所属原状态。 */
                public JsonNode lock(
                        com.exchange.platform.research.entity.StrategyInstance i,
                        java.time.LocalDateTime t) {
                    return owner(i).lock(i, t);
                }
            };
        }
        /** Keep short inspector fault tests; real multi-batch calculation gets its own bounded HTTP deadline. */
        @org.springframework.context.annotation.Bean
        feign.Client runnerTimeoutClient() {
            feign.Client delegate = new feign.Client.Default(null, null);
            return (request, options) -> {
                if ((g5HoldCalendar ? request.url().endsWith("/master-data/search")
                        : request.url().endsWith("/accounting/rebalance/evaluate")
                            || request.url().endsWith("/accounting/market/evaluate")) && g4RemoteEntered != null) {
                    g4RemoteEntered.countDown();
                    try {
                        if (!g4RemoteRelease.await(20, TimeUnit.SECONDS)) {
                            throw new java.io.IOException("isolated H remote boundary timed out");
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new java.io.IOException(interrupted);
                    }
                }
                return delegate.execute(request,
                request.url().endsWith("/research/strategy-runner/evaluate")
                    ? new feign.Request.Options(1, TimeUnit.SECONDS, 125, TimeUnit.SECONDS, true) : options);
            };
        }
    }
    private static volatile java.util.concurrent.CountDownLatch g4RemoteEntered;
    private static volatile java.util.concurrent.CountDownLatch g4RemoteRelease;
    private static volatile boolean g5HoldCalendar;
    private static volatile java.time.Instant pStrategyInstant;

    private final String g3Key = "isolated-g3-integration-capability-0001";
    private final ObjectMapper json = new ObjectMapper();
    private final RestTemplate http = new RestTemplate();
    private final List<Process> processes = new ArrayList<>();
    private Path directory;
    private byte[] original;
    private int mysqlPort;
    private int pythonPort;
    private ProcessBuilder pythonBuilder;
    private Process pythonProcess;
    private int redisPort;
    private int researchPort;
    private ConfigurableApplicationContext research;
    private JdbcTemplate sql;
    private String digest;
    private ConfigurableApplicationContext collection;
    private ConfigurableApplicationContext analytics;
    private int analyticsPort;

    /** 单写入隔离数据库，不读取任何项目默认库或修改受信工程制品。 */
    @BeforeAll
    void start() throws Exception {
        directory = Files.createTempDirectory("s02-integration-");
        http.getInterceptors().add((request, body, execution) -> {
            request.getHeaders().set("X-Strategy-Check-Key", g3Key);
            return execution.execute(request, body);
        });
        original = Files.readAllBytes(Path.of("../../../data-server/app/strategy_builtins/selection_v1.json"));
        digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(original));
        Path data = Files.createDirectory(directory.resolve("mysql"));
        Process initialize = spawn("mysql-init.log", "mysqld", "--no-defaults", "--initialize-insecure", "--datadir=" + data,
            "--log-error=" + directory.resolve("mysql-init-error.log"));
        assertThat(initialize.waitFor(45, TimeUnit.SECONDS)).isTrue();
        assertThat(initialize.exitValue()).as(Files.readString(directory.resolve("mysql-init.log"))).isZero();
        mysqlPort = freePort();
        spawn("mysql.log", "mysqld", "--no-defaults", "--datadir=" + data, "--port=" + mysqlPort,
            "--bind-address=127.0.0.1", "--mysqlx=0", "--socket=" + directory.resolve("mysql.sock"),
            "--pid-file=" + directory.resolve("mysql.pid"), "--skip-log-bin");
        waitFor(() -> {
            try (java.sql.Connection connection = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + mysqlPort + "/?useSSL=false", "root", "")) {
                return connection.isValid(1);
            }
        });
        try (java.sql.Connection connection = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + mysqlPort + "/?useSSL=false", "root", "");
                java.sql.Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE s02_test CHARACTER SET utf8mb4");
        }
        sql = new JdbcTemplate(new DriverManagerDataSource(jdbcUrl(), "root", ""));
        redisPort = freePort();
        spawn("redis.log", "redis-server", "--bind", "127.0.0.1", "--port", Integer.toString(redisPort),
            "--save", "", "--appendonly", "no", "--dir", directory.toString());
        resetFiles();
        pythonPort = freePort();
        pythonBuilder = new ProcessBuilder("/home/deyam/anaconda3/envs/py311/bin/python", "-m", "uvicorn",
            "tests.strategy_template_http_fixture:app", "--host", "127.0.0.1", "--port", Integer.toString(pythonPort), "--log-level", "warning")
            .directory(Path.of("../../../data-server").toAbsolutePath().normalize().toFile());
        pythonBuilder.environment().put("S02_FIXTURE_DIRECTORY", directory.toString());
        pythonBuilder.environment().put("STRATEGY_CHECK_ENABLED", "true");
        pythonBuilder.environment().put("STRATEGY_CHECK_KEY", g3Key);
        pythonBuilder.environment().put("STRATEGY_RUNNER_CUSTOM_ENABLED", "true");
        for (String key : List.of("BASIC_DATA_URI", "EXCHANGE_DATA_URI", "FINANCE_DATA_URI")) {
            pythonBuilder.environment().put(key, "mysql+aiomysql://root@127.0.0.1:" + mysqlPort + "/type_exchange_data");
        }
        pythonProcess = pythonBuilder.redirectErrorStream(true).redirectOutput(directory.resolve("python.log").toFile()).start();
        processes.add(pythonProcess);
        waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
        startMetadata();
        startResearch();
    }

    /** 完整research装配，配置明确指向临时服务；启动空P/H表不创建业务对象。 */
    private void startResearch() {
        startResearch(false);
    }

    /** Isolated fixtures normally drive workers explicitly; browser scenario enables the production poller. */
    private void startResearch(boolean backtestScheduler) {
        startResearch(backtestScheduler, "0.00");
    }

    /** Vary deployment fees without changing the saved B plan or any daily H semantics. */
    private void startResearch(boolean backtestScheduler, String tradeFee) {
        research =
                new SpringApplicationBuilder(ResearchTestApplication.class)
                        .run(
                                "--server.address=127.0.0.1",
                                "--server.port=0",
                                "--logging.level.root=ERROR",
                                "--debug=false",
                                "--spring.datasource.dynamic.datasource.sys_invest_research.url="
                                        + jdbcUrl(),
                                "--spring.datasource.dynamic.datasource.sys_invest_research.username=root",
                                "--spring.datasource.dynamic.datasource.sys_invest_research.password=",
                                "--spring.flyway.url=" + jdbcUrl(),
                                "--spring.flyway.user=root",
                                "--spring.flyway.password=",
                                "--spring.flyway.locations=filesystem:src/main/resources/db/migration",
                                "--spring.cache.type=none",
                                "--spring.redis.host=127.0.0.1",
                                "--spring.redis.port=" + redisPort,
                                "--task-handler.base-url=http://127.0.0.1:" + pythonPort,
                                "--analytics.base-url=http://127.0.0.1:" + analyticsPort,
                                "--collection-metadata.base-url=http://127.0.0.1:"
                                        + ((ServletWebServerApplicationContext) collection)
                                                .getWebServer()
                                                .getPort(),
                                "--feign.client.config.default.connectTimeout=1000",
                                "--feign.client.config.default.readTimeout=600",
                                "--portfolio.valuation.scheduler-enabled=false",
                                "--portfolio.strategy.adapter-enabled=false",
                                "--account.daily.adapter-enabled=false",
                                "--account.daily.consumer-enabled=false",
                                "--portfolio.strategy.consumer-enabled=false",
                                "--account.order.scheduler-enabled=false",
                                "--account.trade.fee=" + tradeFee,
                                "--strategy.runtime.scheduler-enabled=false",
                                "--backtest.execution.scheduler-enabled=" + backtestScheduler,
                                "--backtest.execution.poll-ms=100",
                                "--strategy.check.enabled=true",
                                "--strategy.check.key=" + g3Key,
                                "--strategy.runner.custom-enabled=true",
                                "--account.history.adapter-enabled=false",
                                "--strategy.runner.coverage-file="
                                        + directory.resolve("runner-coverage.json"));
        researchPort = ((ServletWebServerApplicationContext) research).getWebServer().getPort();
    }


    /** 每例只清理隔离S表和部署副本。 */
    @BeforeEach
    void reset() throws Exception {
        pStrategyInstant = null;
        for (String table :
                List.of(
                        "research_daily_account_state",
                        "research_daily_strategy_binding",
                        "research_portfolio_adoption",
                        "research_portfolio_strategy_state",
                        "research_portfolio_strategy_binding",
                        "research_portfolio_valuation_attempt",
                        "research_portfolio_snapshot",
                        "research_portfolio_configuration_member",
                        "research_portfolio_configuration",
                        "research_portfolio_draft_member",
                        "research_portfolio",
                        "research_backtest_result_tag",
                        "research_backtest_result_annotation",
                        "research_backtest_analysis",
                        "research_backtest_event",
                        "research_backtest_attempt",
                        "research_backtest_artifact_reference",
                        "research_backtest_task",
                        "research_strategy_artifact_operation",
                        "research_strategy_artifact_cleanup",
                        "research_strategy_decision",
                        "research_strategy_run",
                        "research_strategy_event",
                        "research_strategy_instance",
                        "research_strategy_dependency",
                        "research_strategy_version",
                        "research_strategy_draft",
                        "research_strategy",
                        "research_strategy_template_version",
                        "research_strategy_template",
                        "research_strategy_implementation_check",
                        "research_strategy_implementation_version",
                        "research_strategy_artifact",
                        "research_strategy_implementation")) {
            sql.update("DELETE FROM " + table);
        }
        resetFiles();
        for (String table :
                List.of(
                        "research_account_return",
                        "research_account_snapshot_request",
                        "research_account_snapshot_head",
                        "research_account_snapshot_position",
                        "research_account_snapshot",
                        "research_account_execution",
                        "research_historical_binding",
                        "research_account_action",
                        "research_account_order",
                        "research_account_position",
                        "research_account_event",
                        "research_account_reservation",
                        "research_account")) {
            sql.update("DELETE FROM " + table);
        }
        Files.writeString(directory.resolve("h-events.json"), "[]");
        for (String file :
                List.of("runner-entered", "runner-release", "runner-original-result.json", "runner-call-count")) {
            Files.deleteIfExists(directory.resolve(file));
        }
        sql.execute(
                "CREATE TABLE IF NOT EXISTS runtime_environment_fixture (object_id VARCHAR(100)"
                    + " PRIMARY KEY,environment VARCHAR(32),attempt_id VARCHAR(100),version_id"
                    + " VARCHAR(40),logical_time DATETIME(6),state_json JSON,ready BOOLEAN,active"
                    + " BOOLEAN) ENGINE=InnoDB");
        sql.update("DELETE FROM runtime_environment_fixture");
        sql.update("DELETE FROM app_metric");
        seedMetadata();
    }

    /** G3 consumes real registered templates and persists identity/draft without optional investment objects. */
    @Test
    void strategyIdentityDraftCopyAndStatusUseRealTemplatesAndSql() throws Exception {
        registerImplementations();
        registerTemplate("template-complete");
        String strategyRoot = root().replace("strategy-templates", "strategies");
        Map<String, Object> draft = Map.of("mode", "COMPLETE", "template", Map.of(
            "templateCode", "template-complete", "version", "1.0.0", "values", Map.of()));
        Map<String, Object> create = Map.of("code", "sample-strategy", "name", "Sample strategy", "description", "raw draft",
            "styleTags", List.of("value"), "draft", draft);
        JsonNode response = json.readTree(http.postForObject(strategyRoot, create, String.class));
        assertThat(response.path("code").asInt()).as(response.toString()).isZero();
        String id = response.path("data").path("id").asText();
        assertThat(response.path("data").path("draft")).isEqualTo(json.valueToTree(draft));
        assertThat(response.path("data").path("revision").asInt()).isZero();
        assertThat(response.path("data").path("validation").size()).isPositive();
        JsonNode copy = json.readTree(http.postForObject(strategyRoot + "/" + id + "/copies",
            Map.of("code", "sample-copy", "name", "Sample copy"), String.class));
        assertThat(copy.path("code").asInt()).as(copy.toString()).isZero();
        assertThat(copy.path("data").path("id").asText()).isNotEqualTo(id);
        assertThat(copy.path("data").path("draft")).isEqualTo(response.path("data").path("draft"));
        JsonNode stopped = json.readTree(http.postForObject(strategyRoot + "/" + id + "/status", Map.of("active", false), String.class));
        assertThat(stopped.path("data").path("status").asText()).isEqualTo("INACTIVE");
        assertThat(stopped.path("data").path("draft")).isEqualTo(response.path("data").path("draft"));
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy", Integer.class)).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_draft", Integer.class)).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isZero();
        research.close();
        startResearch();
        JsonNode reread = json.readTree(http.getForObject(root().replace("strategy-templates", "strategies") + "/" + id, String.class));
        assertThat(reread.path("data").path("draft")).isEqualTo(response.path("data").path("draft"));
        assertThat(reread.path("data").path("status").asText()).isEqualTo("INACTIVE");
    }

    /** Pending drafts round-trip through real HTTP/SQL; publication and immutable-mode boundaries remain strict. */
    @Test
    void lightweightPendingDraftModeLockAndPublicationGates() throws Exception {
        ObjectNode request = strategyRequest("lightweight");
        ObjectNode draft = json.createObjectNode().put("mode", "STAGE");
        ObjectNode stages = draft.putObject("stages");
        for (String stage : List.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK")) stages.putNull(stage);
        draft.putObject("events");
        request.set("draft", draft);
        JsonNode created = strategyHttp("", HttpMethod.POST, request);
        assertThat(created.path("code").asInt()).as(created.toString()).isZero();
        String id = created.at("/data/id").asText();
        assertThat(created.at("/data/status").asText()).isEqualTo("INACTIVE");
        assertThat(created.at("/data/references")).isEmpty();
        assertThat(created.at("/data/validation")).hasSize(4);
        assertThat(strategyHttp("/" + id, HttpMethod.GET, null).at("/data/draft")).isEqualTo(draft);
        assertThat(strategyHttp("/" + id + "/versions", HttpMethod.POST, Map.of("version", "1.0.0", "expectedRevision", 0)).path("code").asInt()).isEqualTo(40001);
        assertThat(strategyHttp("/" + id + "/status", HttpMethod.POST, Map.of("active", true)).path("code").asInt()).isZero();
        JsonNode missing = strategyHttp("/" + id + "/versions", HttpMethod.POST, Map.of("version", "1.0.0", "expectedRevision", 0));
        assertThat(missing.path("code").asInt()).as(missing.toString()).isEqualTo(40001);
        assertThat(missing.path("message").asText()).contains("模板");
        ObjectNode changed = request.deepCopy().put("expectedRevision", 0);
        changed.set("draft", json.createObjectNode().put("mode", "COMPLETE").putNull("template"));
        assertThat(strategyHttp("/" + id, HttpMethod.PUT, changed).path("code").asInt()).isEqualTo(40901);
        assertThat(strategyHttp("/" + id, HttpMethod.GET, null).at("/data/revision").asInt()).isZero();
        assertThat(strategyHttp("?templateCode=nonexistent", HttpMethod.GET, null).at("/data/total").asInt()).isEqualTo(1);
        JsonNode copy = strategyHttp("/" + id + "/copies", HttpMethod.POST, Map.of("code", "lightweight-copy", "name", "Copy"));
        assertThat(copy.path("code").asInt()).as(copy.toString()).isZero();
        assertThat(copy.at("/data/status").asText()).isEqualTo("INACTIVE");
        assertThat(copy.at("/data/draft")).isEqualTo(draft);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_version", Integer.class)).isZero();
    }

    /** Chrome loads the G3 page through the production Gateway and verifies fixed template choices. */
    @Test
    void browserLoadsStrategyPageAndReadsDraftThroughGateway() throws Exception {
        registerImplementations();
        for (JsonNode definition : catalog()) {
            registerTemplate(definition.path("templateCode").asText());
        }
        int gatewayPort = freePort();
        int frontendPort = freePort();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        assertThat(gatewayJar).exists();
        ProcessBuilder gatewayBuilder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
            "-jar", gatewayJar.toString(), "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
            "--spring.cloud.gateway.globalcors.cors-configurations.[/**].allowedOrigins[0]=http://127.0.0.1:" + frontendPort,
            "--logging.level.root=ERROR");
        gatewayBuilder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + researchPort);
        Process gateway = gatewayBuilder.redirectErrorStream(true).redirectOutput(directory.resolve("s03-gateway.log").toFile()).start();
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class).getStatusCode().is2xxSuccessful());
            Path result = directory.resolve("s03-browser-result.json");
            ProcessBuilder browserBuilder = new ProcessBuilder("node", "--test", "tests/strategy-identity.browser.cjs")
                .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browserBuilder.environment().put("STRATEGY_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browserBuilder.environment().put("STRATEGY_FRONTEND_PORT", Integer.toString(frontendPort));
            browserBuilder.environment().put("STRATEGY_E2E_RESULT_FILE", result.toString());
            Process browser = browserBuilder.redirectErrorStream(true).redirectOutput(directory.resolve("s03-browser.log").toFile()).start();
            processes.add(browser);
            assertThat(browser.waitFor(100, TimeUnit.SECONDS)).as("Chrome在100秒内完成").isTrue();
            assertThat(browser.exitValue()).as(Files.readString(directory.resolve("s03-browser.log"))).isZero();
            JsonNode persisted = json.readTree(Files.readString(result));
            assertThat(persisted.path("complete").path("draft").path("mode").asText()).isEqualTo("COMPLETE");
            assertThat(persisted.path("complete").path("draft").path("template").path("templateCode").asText()).isEqualTo("template-complete");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy", Integer.class)).isEqualTo(3);
        } finally {
            stop(gateway);
        }
    }

    /** Simultaneous edits have one winner and an injected SQL failure rolls back both identity and draft changes. */
    @Test
    void strategyConcurrentRevisionCopyIsolationAndAtomicRollback() throws Exception {
        registerImplementations();
        registerTemplate("template-complete");
        ObjectNode create = strategyRequest("concurrent-strategy");
        JsonNode original = strategyHttp("", HttpMethod.POST, create).path("data");
        String id = original.path("id").asText();
        java.util.concurrent.ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<java.util.concurrent.Callable<JsonNode>> work = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                ObjectNode edit = create.deepCopy();
                edit.put("name", "revision-" + i);
                edit.put("expectedRevision", 0);
                work.add(() -> strategyHttp("/" + id, HttpMethod.PUT, edit));
            }
            List<Integer> codes = new ArrayList<>();
            for (java.util.concurrent.Future<JsonNode> result : pool.invokeAll(work)) {
                codes.add(result.get().path("code").asInt());
            }
            assertThat(codes).containsExactlyInAnyOrder(0, 40901);
        } finally {
            pool.shutdownNow();
        }
        JsonNode revised = strategyHttp("/" + id, HttpMethod.GET, null).path("data");
        assertThat(revised.path("revision").asInt()).isEqualTo(1);
        assertThat(strategyHttp("", HttpMethod.POST, create).path("code").asInt()).isEqualTo(40901);
        JsonNode copy = strategyHttp("/" + id + "/copies", HttpMethod.POST,
            Map.of("code", "isolated-copy", "name", "Independent copy")).path("data");
        ObjectNode edit = create.deepCopy();
        edit.put("expectedRevision", 1);
        edit.put("name", "changed original");
        ((ObjectNode) edit.path("draft").path("template").path("values")).put("target-exposure", "0");
        assertThat(strategyHttp("/" + id, HttpMethod.PUT, edit).path("code").asInt()).isZero();
        assertThat(strategyHttp("/" + copy.path("id").asText(), HttpMethod.GET, null).path("data").path("draft"))
            .isEqualTo(revised.path("draft"));
        assertThat(strategyHttp("/" + id, HttpMethod.GET, null).path("data").path("draft"))
            .isNotEqualTo(revised.path("draft"));
        sql.update("UPDATE research_strategy_draft SET revision=130 WHERE strategy_id=?", id);
        edit.put("expectedRevision", 130);
        assertThat(strategyHttp("/" + id, HttpMethod.PUT, edit).path("data").path("revision").asInt()).isEqualTo(131);
        JsonNode beforeFailure = strategyHttp("/" + id, HttpMethod.GET, null).path("data");
        sql.execute("CREATE TRIGGER s03_update_failure BEFORE UPDATE ON research_strategy_draft FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='s03 injected'");
        try {
            edit.put("name", "must rollback");
            edit.put("expectedRevision", 131);
            assertThat(strategyHttp("/" + id, HttpMethod.PUT, edit).path("code").asInt()).isNotZero();
        } finally {
            sql.execute("DROP TRIGGER s03_update_failure");
        }
        assertThat(strategyHttp("/" + id, HttpMethod.GET, null).path("data")).isEqualTo(beforeFailure);
        sql.execute("CREATE TRIGGER s03_insert_failure BEFORE INSERT ON research_strategy_draft FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='s03 injected'");
        try {
            assertThat(strategyHttp("", HttpMethod.POST, strategyRequest("must-rollback")).path("code").asInt()).isNotZero();
        } finally {
            sql.execute("DROP TRIGGER s03_insert_failure");
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy WHERE code='must-rollback'", Integer.class)).isZero();
    }

    /** Real four-stage references, separate event cadences, filters, precision and external unknown-field errors. */
    @Test
    void strategyFourStagesFiltersEventsAndStrictRequests() throws Exception {
        registerImplementations();
        for (JsonNode definition : catalog()) {
            registerTemplate(definition.path("templateCode").asText());
        }
        ObjectNode create = strategyRequest("four-stages");
        ObjectNode draft = json.createObjectNode().put("mode", "STAGE");
        ObjectNode stages = draft.putObject("stages");
        for (String stage : List.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK")) {
            ObjectNode reference = stages.putObject(stage);
            reference.put("templateCode", "template-" + stage.toLowerCase().replace('_', '-')).put("version", "1.0.0");
            reference.putObject("values");
        }
        ((ObjectNode) stages.path("SELECTION").path("values")).put("include-suspended", false).putArray("universe");
        ((ObjectNode) stages.path("POSITION").path("values")).put("target-exposure", "0");
        ObjectNode events = draft.putObject("events");
        events.putObject("DECISION").put("unit", "TRADING_DAY").put("interval", 20);
        events.putObject("EXIT_RISK").put("unit", "TRADING_DAY").put("interval", 1);
        create.set("draft", draft);
        JsonNode response = strategyHttp("", HttpMethod.POST, create);
        assertThat(response.path("code").asInt()).as(response.toString()).isZero();
        JsonNode saved = response.path("data");
        assertThat(saved.path("draft")).isEqualTo(draft);
        assertThat(saved.path("validation")).isEmpty();
        assertThat(saved.path("references").size()).isEqualTo(4);
        assertThat(strategyHttp("?styleTag=value&methodTag=trend&mode=STAGE&templateCode=template-selection", HttpMethod.GET, null)
            .path("data").path("total").asInt()).isEqualTo(1);
        assertThat(strategyHttp("?status=INACTIVE", HttpMethod.GET, null).path("data").path("total").asInt()).isEqualTo(1);
        ObjectNode invalid = create.deepCopy();
        invalid.put("owner", "client-owner");
        assertThat(strategyHttp("", HttpMethod.POST, invalid).path("code").asInt()).isEqualTo(40001);
        invalid = create.deepCopy();
        ((ObjectNode) invalid.path("draft")).putObject("template");
        assertThat(strategyHttp("", HttpMethod.POST, invalid).path("code").asInt()).isEqualTo(40001);
        invalid = create.deepCopy();
        ((ObjectNode) invalid.path("draft").path("events").path("DECISION")).put("interval", 0);
        assertThat(strategyHttp("", HttpMethod.POST, invalid).path("code").asInt()).isEqualTo(40001);
        invalid = create.deepCopy();
        ((ObjectNode) invalid.path("draft").path("stages").path("POSITION").path("values")).put("target-exposure", "1.000000000000000001");
        assertThat(strategyHttp("", HttpMethod.POST, invalid).path("code").asInt()).isEqualTo(40001);
        String id = saved.path("id").asText();
        assertThat(strategyHttp("/" + id + "/status", HttpMethod.POST, Map.of()).path("code").asInt()).isEqualTo(40001);
        assertThat(strategyHttp("/" + id + "/status", HttpMethod.POST, Map.of("active", "false")).path("code").asInt()).isEqualTo(40001);
    }

    /** Loss of a fixed dependency rejects new references while preserving original readable drafts. */
    @Test
    void strategyUnavailableDependencyRejectsNewReferenceButKeepsOriginal() throws Exception {
        registerImplementations();
        registerTemplate("template-complete");
        JsonNode original = strategyHttp("", HttpMethod.POST, strategyRequest("old-draft")).path("data");
        String id = original.path("id").asText();
        String fixedDigest = original.path("references").path("COMPLETE").path("implementationDigest").asText();
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"timeout\"}");
        assertThat(strategyHttp("", HttpMethod.POST, strategyRequest("new-rejected")).path("code").asInt()).isNotZero();
        JsonNode unavailable = strategyHttp("/" + id, HttpMethod.GET, null).path("data");
        assertThat(unavailable.path("draft")).isEqualTo(original.path("draft"));
        assertThat(unavailable.path("references").path("COMPLETE").path("availability").asText()).isEqualTo("UNAVAILABLE");
        Files.writeString(directory.resolve("control.json"), "{}");
        sql.update("DELETE FROM research_strategy_artifact WHERE digest=?", fixedDigest);
        assertThat(strategyHttp("", HttpMethod.POST, strategyRequest("missing-byte")).path("code").asInt()).isNotZero();
        JsonNode readable = strategyHttp("/" + id, HttpMethod.GET, null).path("data");
        assertThat(readable.path("draft")).isEqualTo(original.path("draft"));
        assertThat(readable.path("references").path("COMPLETE").path("implementationDigest").asText()).isEqualTo(fixedDigest);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy", Integer.class)).isEqualTo(1);
    }

    /** A real complete-template draft input; omission remains raw rather than turning into defaults. */
    private ObjectNode strategyRequest(String code) {
        ObjectNode request = json.createObjectNode().put("code", code).put("name", "Strategy " + code).put("description", "raw draft");
        request.putArray("styleTags").add("value");
        request.putArray("methodTags").add("trend");
        ObjectNode draft = request.putObject("draft").put("mode", "COMPLETE");
        ObjectNode reference = draft.putObject("template").put("templateCode", "template-complete").put("version", "1.0.0");
        reference.putObject("values");
        return request;
    }

    /** Uses actual research HTTP and preserves formal error envelopes for rejection assertions. */
    private JsonNode strategyHttp(String suffix, HttpMethod method, Object body) throws Exception {
        try {
            return json.readTree(http.exchange(root().replace("strategy-templates", "strategies") + suffix,
                method, new HttpEntity<>(body), String.class).getBody());
        } catch (org.springframework.web.client.HttpStatusCodeException failure) {
            return json.readTree(failure.getResponseBodyAsString());
        }
    }

    /** 测试消费实际工程模板目录，不能凭目录存在断言可用。 */
    private JsonNode catalog() throws Exception {
        com.fasterxml.jackson.databind.node.ArrayNode legacy = json.createArrayNode();
        for (JsonNode item : json.readTree(Files.readString(Path.of("src/main/resources/strategy_templates/builtin-v1.json")))) {
            if ("1.0.0".equals(item.path("version").asText())) {
                legacy.add(item);
            }
        }
        return legacy;
    }

    /** 登记成功须明确code=0，避免缺失data掩盖错误。 */
    private JsonNode registerTemplate(String code) throws Exception {
        JsonNode response = post("", Map.of("templateCode", code, "version", "1.0.0"));
        assertThat(response.path("code").asInt()).as(response.toString()).isZero();
        return response.path("data");
    }

    /** 通过真实S-04 HTTP登记生产受信制品。 */
    private void registerImplementations() throws Exception {
        for (JsonNode item : catalog()) {
            String response = http.postForObject(root().replace("strategy-templates", "strategy-implementations"),
                Map.of("implementationCode", item.path("implementationCode").asText(),
                    "version", item.path("implementationVersion").asText()), String.class);
            assertThat(json.readTree(response).path("code").asInt()).as(response).isZero();
        }
    }

    /** 无投资业务对象时验证类型、能力、分页及严格产品输入。 */
    @Test
    void fixedCatalogFiltersAndStrictExternalProtocol() throws Exception {
        assertThat(get("/builtins").path("data").size()).isEqualTo(30);
        assertThat(post("", Map.of("templateCode", "template-timing", "version", "1.0.0")).path("code").asInt()).isEqualTo(40401);
        registerImplementations();
        for (JsonNode definition : catalog()) {
            JsonNode row = registerTemplate(definition.path("templateCode").asText());
            assertThat(row.path("parameters")).isEqualTo(definition.path("parameters"));
            assertThat(row.path("implementationDigest")).isEqualTo(definition.path("implementationDigest"));
            assertThat(row.path("availability").asText()).isEqualTo("REFERENCEABLE");
        }
        assertThat(get("?kind=STAGE").path("data").path("total").asInt()).isEqualTo(4);
        assertThat(get("?kind=COMPLETE").path("data").path("total").asInt()).isEqualTo(2);
        assertThat(get("?stage=TIMING").path("data").path("total").asInt()).isEqualTo(1);
        assertThat(get("?capability=STOCK").path("data").path("total").asInt()).isEqualTo(6);
        assertThat(get("?capability=INDEX").path("data").path("total").asInt()).isZero();
        assertThat(get("?keyword=template-position").path("data").path("total").asInt()).isEqualTo(1);
        assertThat(get("?capability=DROP").path("code").asInt()).isEqualTo(40001);
        assertThat(get("?source=UPLOAD").path("data").path("total").asInt()).isZero();
        assertThat(get("?source=DEVELOPMENT").path("data").path("total").asInt()).isZero();
        assertThat(get("?source=CANDIDATE").path("code").asInt()).isEqualTo(40001);
        assertThat(get("?pageSize=101").path("code").asInt()).isEqualTo(40001);
        assertThat(get("/template-timing/versions/latest").path("code").asInt()).isEqualTo(40001);
        assertThat(post("", Map.of("templateCode", "template-timing", "version", "1.0.0", "parameters", List.of())).path("code").asInt()).isEqualTo(40001);
        assertThat(post("", Map.of("templateCode", "template-timing", "version", 1)).path("code").asInt()).isEqualTo(40001);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isZero();
    }

    /** 并发同内容幂等，故障使主档和版本一起回滚。 */
    @Test
    void concurrentIdempotencyAndSqlFailureRollbackIdentityAndVersion() throws Exception {
        registerImplementations();
        java.util.concurrent.ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<java.util.concurrent.Callable<JsonNode>> work = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                work.add(() -> registerTemplate("template-timing"));
            }
            for (java.util.concurrent.Future<JsonNode> future : pool.invokeAll(work)) {
                assertThat(future.get().path("templateCode").asText()).isEqualTo("template-timing");
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_template_version", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_template", Integer.class)).isEqualTo(1);
        sql.execute("CREATE TRIGGER s02_injected BEFORE INSERT ON research_strategy_template_version FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected'");
        try {
            assertThat(post("", Map.of("templateCode", "template-position", "version", "1.0.0")).path("code").asInt()).isNotZero();
        } finally {
            sql.execute("DROP TRIGGER s02_injected");
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_template WHERE code='template-position'", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_template_version WHERE template_code='template-position'", Integer.class)).isZero();
        registerTemplate("template-position");
    }

    /** 测试受信目录升级，真实S-04/事务/SQL不替代；用户API仍不接收定义。 */
    private com.exchange.platform.research.service.StrategyTemplateService serviceWith(JsonNode definition) {
        com.exchange.platform.research.service.support.StrategyTemplateCatalog trusted =
            org.mockito.Mockito.mock(com.exchange.platform.research.service.support.StrategyTemplateCatalog.class);
        org.mockito.Mockito.when(trusted.require(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString())).thenReturn(definition);
        return new com.exchange.platform.research.service.impl.StrategyTemplateServiceImpl(
            research.getBean(com.exchange.platform.research.mapper.StrategyTemplateMapper.class),
            research.getBean(com.exchange.platform.research.service.StrategyImplementationService.class), trusted,
            research.getBean(ObjectMapper.class), research.getBean(java.time.Clock.class),
            research.getBean(org.springframework.transaction.PlatformTransactionManager.class));
    }

    /** 返回本例目录副本供受信升级测试，不修改生产目录。 */
    private JsonNode definition(String code) throws Exception {
        for (JsonNode item : catalog()) {
            if (code.equals(item.path("templateCode").asText())) {
                return item.deepCopy();
            }
        }
        throw new IllegalArgumentException(code);
    }

    /** 模板与实现身份分开，旧读不随升级或复用而改变。 */
    @Test
    void immutableVersionsReuseAndDefinitionCapabilityRejections() throws Exception {
        registerImplementations();
        JsonNode original = registerTemplate("template-timing");
        com.exchange.platform.research.api.request.StrategyTemplateRegisterRequest request =
            new com.exchange.platform.research.api.request.StrategyTemplateRegisterRequest("template-timing", "1.0.0");
        ObjectNode changed = (ObjectNode) definition("template-timing");
        changed.put("name", "同版本冲突");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> serviceWith(changed).register(request))
            .hasMessageContaining("同模板版本异内容");
        changed.put("version", "2.0.0");
        serviceWith(changed).register(new com.exchange.platform.research.api.request.StrategyTemplateRegisterRequest("template-timing", "2.0.0"));
        assertThat(get("/template-timing/versions/1.0.0").path("data")).isEqualTo(original);
        changed.put("templateCode", "template-timing-alias").put("version", "1.0.0");
        serviceWith(changed).register(new com.exchange.platform.research.api.request.StrategyTemplateRegisterRequest("template-timing-alias", "1.0.0"));
        assertThat(sql.queryForObject("SELECT COUNT(DISTINCT implementation_digest) FROM research_strategy_template_version", Integer.class)).isEqualTo(1);
        for (String mismatch : List.of("stage", "digest", "parameters", "capabilities")) {
            ObjectNode invalid = (ObjectNode) definition("template-position");
            if (mismatch.equals("stage")) {
                invalid.put("stage", "TIMING");
            }
            if (mismatch.equals("digest")) {
                invalid.put("implementationDigest", "0".repeat(64));
            }
            if (mismatch.equals("parameters")) {
                invalid.putArray("parameters");
            }
            if (mismatch.equals("capabilities")) {
                ((ObjectNode) invalid.path("capabilities")).putArray("events").add("EXIT_RISK");
            }
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> serviceWith(invalid).register(
                new com.exchange.platform.research.api.request.StrategyTemplateRegisterRequest("template-position", "1.0.0")))
                .hasMessageContaining("不符");
        }
    }

    /** 原字节和HTTP依赖失效时仍读原定义，拒绝新增引用。 */
    @Test
    void unavailableDependenciesAndHttpFailuresNeverCreateReferences() throws Exception {
        registerImplementations();
        JsonNode original = registerTemplate("template-timing");
        String artifactDigest = original.path("implementationDigest").asText();
        byte[] content = sql.queryForObject("SELECT content FROM research_strategy_artifact WHERE digest=?", byte[].class, artifactDigest);
        for (String fault : List.of("missing", "corrupt", "identity", "digest", "declaration", "status", "checker", "timeout")) {
            if (fault.equals("missing")) {
                sql.update("DELETE FROM research_strategy_artifact WHERE digest=?", artifactDigest);
            } else if (fault.equals("corrupt")) {
                sql.update("UPDATE research_strategy_artifact SET content=? WHERE digest=?", new byte[] {1, 2}, artifactDigest);
            } else {
                Files.writeString(directory.resolve("control.json"), json.writeValueAsString(Map.of("mode", fault)));
            }
            assertThat(post("", Map.of("templateCode", "template-timing", "version", "1.0.0")).path("code").asInt()).isNotZero();
            JsonNode row = get("/template-timing/versions/1.0.0").path("data");
            assertThat(row.path("parameters")).isEqualTo(original.path("parameters"));
            assertThat(row.path("availability").asText()).isEqualTo("UNAVAILABLE");
            sql.update("INSERT INTO research_strategy_artifact(digest,content,created_at) VALUES(?,?,NOW(6)) ON DUPLICATE KEY UPDATE content=VALUES(content)", artifactDigest, content);
            Files.writeString(directory.resolve("control.json"), "{}");
        }
        assertThat(post("/template-timing/versions/1.0.0/checks", null).path("data").path("availability").asText()).isEqualTo("REFERENCEABLE");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_template_version", Integer.class)).isEqualTo(1);
    }

    /** 重启和部署目录移除后从SQL原读原模板及制品。 */
    @Test
    void restartAndDeploymentRemovalPreserveOriginalDefinitionAndBytes() throws Exception {
        registerImplementations();
        JsonNode original = registerTemplate("template-selection");
        Files.delete(directory.resolve("selection_v1_1.json"));
        research.close();
        startResearch();
        assertThat(get("/template-selection/versions/1.0.0").path("data")).isEqualTo(original);
        assertThat(post("/template-selection/versions/1.0.0/checks", null).path("data").path("availability").asText()).isEqualTo("REFERENCEABLE");
        byte[] actual = sql.queryForObject("SELECT content FROM research_strategy_artifact WHERE digest=?", byte[].class, original.path("implementationDigest").asText());
        assertThat(actual).isEqualTo(Files.readAllBytes(Path.of("../../../data-server/app/strategy_builtins/selection_v1_1.json")));
    }
    /** Chrome→Vite→正式Gateway→research→真实Python→MySQL，并整页重载原身份。 */
    @Test
    void browserRegistersAndReloadsOriginalThroughGateway() throws Exception {
        int gatewayPort = freePort();
        int frontendPort = freePort();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(), "-jar", gatewayJar.toString(),
            "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
            "--spring.cloud.gateway.globalcors.cors-configurations.[/**].allowedOrigins[0]=http://127.0.0.1:" + frontendPort,
            "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + researchPort);
        Process gateway = builder.redirectErrorStream(true).redirectOutput(directory.resolve("gateway.log").toFile()).start();
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class).getStatusCode().is2xxSuccessful());
            Path result = directory.resolve("browser-result.json");
            ProcessBuilder browser = new ProcessBuilder("node", "--test", "tests/strategy-template.browser.cjs")
                .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browser.environment().put("STRATEGY_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browser.environment().put("STRATEGY_E2E_RESULT_FILE", result.toString());
            browser.environment().put("STRATEGY_FRONTEND_PORT", Integer.toString(frontendPort));
            Process node = browser.redirectErrorStream(true).redirectOutput(directory.resolve("browser.log").toFile()).start();
            processes.add(node);
            assertThat(node.waitFor(120, TimeUnit.SECONDS)).as("Chrome在120秒内完成").isTrue();
            assertThat(node.exitValue()).as(Files.readString(directory.resolve("browser.log"))).isZero();
            JsonNode browserResult = json.readTree(Files.readString(result));
            String fixedDigest = browserResult.path("implementationDigest").asText();
            assertThat(sql.queryForObject("SELECT implementation_digest FROM research_strategy_template_version WHERE template_code='template-composite'", String.class)).isEqualTo(fixedDigest);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_template_version", Integer.class)).isEqualTo(6);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_template", Integer.class)).isEqualTo(6);
            assertThat(sql.queryForObject("SELECT content FROM research_strategy_artifact WHERE digest=?", byte[].class, fixedDigest))
                .isEqualTo(Files.readAllBytes(Path.of("../../../data-server/app/strategy_builtins/composite_v1.json")));
        } finally {
            stop(gateway);
        }
    }

    /** 永久证据只输出内容身份和数量，不拷贝连接凭据。 */
    @AfterAll
    void close() throws Exception {
        if (analytics != null) { analytics.close(); }
        if (collection != null) { collection.close(); }
        if (research != null) {
            research.close();
        }
        for (int i = processes.size() - 1; i >= 0; i--) {
            stop(processes.get(i));
        }
        if (directory != null) {
            System.out.println("S02 isolated evidence: " + directory);
        }
    }

    /** 每例复制生产制品，故障测试只能操作这些临时副本。 */
    private void resetFiles() throws Exception {
        try (java.util.stream.Stream<Path> files = Files.list(Path.of("../../../data-server/app/strategy_builtins"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                Files.copy(file, directory.resolve(file.getFileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Files.writeString(directory.resolve("control.json"), "{}");
    }

    /** 读取真实HTTP封装。 */
    private JsonNode get(String suffix) throws Exception {
        return json.readTree(http.getForObject(root() + suffix, String.class));
    }

    /** 保留4xx/5xx的正式错误体以断言拒绝，不把异常当通过。 */
    private JsonNode post(String suffix, Object body) throws Exception {
        try {
            return json.readTree(http.exchange(root() + suffix, HttpMethod.POST, new HttpEntity<>(body), String.class).getBody());
        } catch (org.springframework.web.client.HttpStatusCodeException failure) {
            return json.readTree(failure.getResponseBodyAsString());
        }
    }

    /** 一次性research URL随重启更新端口。 */
    private String root() {
        return "http://127.0.0.1:" + researchPort + "/api/v1/research/strategy-templates";
    }

    /** 只指向此实例的隔离schema，全部Flyway迁移由正式工程运行。 */
    private String jdbcUrl() {
        return "jdbc:mysql://127.0.0.1:" + mysqlPort + "/s02_test?useSSL=false&serverTimezone=GMT%2B8";
    }

    /** 获取空闲回环端口。 */
    private int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0, 0, java.net.InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    /** 启动并记录本任务拥有的子进程以便异常收尾。 */
    private Process spawn(String log, String... command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(directory.resolve(log).toFile()).start();
        processes.add(process);
        return process;
    }

    /** 有界等待真实服务就绪，失败保留隔离日志路径。 */
    private void waitFor(Ready ready) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(50).toNanos();
        while (System.nanoTime() < deadline) {
            try {
                if (ready.get()) {
                    return;
                }
            } catch (Exception ignored) {
                // 启动窗口允许连接尚未建立；超时统一失败。
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("隔离服务未就绪，日志:" + directory);
    }

    /** 停止本任务进程及其子进程，不触及已有项目服务。 */
    private void stop(Process process) throws Exception {
        if (!process.isAlive()) {
            return;
        }
        process.descendants().forEach(ProcessHandle::destroy);
        process.destroy();
        if (!process.waitFor(10, TimeUnit.SECONDS)) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly().waitFor();
        }
    }

    /** 可抛异常的真实就绪条件。 */
    private interface Ready {
        /** 返回服务是否已经可接受请求。 */
        boolean get() throws Exception;
    }

    /** Actual M binding service, backed by the same disposable MySQL with production schema. */
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods=false)
    @org.springframework.boot.autoconfigure.EnableAutoConfiguration
    @org.mybatis.spring.annotation.MapperScan(basePackages="com.exchange.platform.collection.mapper")
    @org.springframework.context.annotation.Import({com.exchange.platform.collection.controller.DatasetController.class,
        com.exchange.platform.collection.service.impl.DatasetServiceImpl.class})
    static class CollectionSlice { }

    /** Actual A resolution service and Feign M adapter; no metadata stubs in the publication chain. */
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods=false)
    @org.springframework.boot.autoconfigure.EnableAutoConfiguration
    @org.mybatis.spring.annotation.MapperScan(basePackages="com.exchange.platform.analytics.mapper")
    @org.springframework.context.annotation.Import({com.exchange.platform.analytics.controller.StrategyMetricController.class,
        com.exchange.platform.analytics.service.impl.StrategyMetricServiceImpl.class,
        com.exchange.platform.analytics.client.CollectionDatasetMetadataClient.class,
        com.exchange.platform.analytics.controller.MasterDataController.class,
        com.exchange.platform.analytics.service.impl.MasterDataServiceImpl.class,
        com.exchange.platform.analytics.service.masterdata.MasterDataTypeRegistry.class,
        com.exchange.platform.analytics.utils.masterdata.MasterDataStore.class})
    static class AnalyticsSlice {
        /** Unrelated publisher is outside this read-only M/A/S integration slice. */
        @org.springframework.context.annotation.Bean
        com.exchange.platform.analytics.service.masterdata.MasterDataPublishApplicationService publisher() {
            return org.mockito.Mockito.mock(com.exchange.platform.analytics.service.masterdata.MasterDataPublishApplicationService.class);
        }
        /** Source administration is not invoked by published query or metric resolution. */
        @org.springframework.context.annotation.Bean
        com.exchange.platform.analytics.service.SourceBindingService sourceAdministration() {
            return org.mockito.Mockito.mock(com.exchange.platform.analytics.service.SourceBindingService.class);
        }
    }

    private void startMetadata() {
        org.flywaydb.core.Flyway.configure().dataSource(jdbcUrl(), "root", "")
            .locations("filesystem:src/main/resources/db/migration").load().migrate();
        var scripts = new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator();
        String m = "../../data-collection/data-collection-server/src/main/resources/db/migration/";
        for (String migration : List.of("V4__create_data_type_version_table.sql", "V10__create_task_template_version_table.sql",
                "V15__create_execution_config_snapshot_table.sql", "V12__create_storage_mapping_table.sql",
                "V13__create_storage_column_mapping_table.sql", "V17__create_dataset_table.sql", "V22__create_data_source_table.sql",
                "V25__alter_dataset_for_management.sql", "V26__create_dataset_metadata_table.sql",
                "V27__alter_storage_mapping_add_dataset_fields.sql", "V28__alter_execution_snapshot_add_dataset_code.sql",
                "V31__add_dataset_asset_type.sql")) {
            scripts.addScript(new org.springframework.core.io.FileSystemResource(m + migration));
        }
        scripts.addScript(new org.springframework.core.io.FileSystemResource(
            "../../data-analytics/data-analytics-server/src/main/resources/db/migration/V1__application_config_management.sql"));
        scripts.addScript(new org.springframework.core.io.FileSystemResource(
            "../../data-analytics/data-analytics-server/src/main/resources/db/migration/V4__master_data_sources.sql"));
        scripts.addScript(new org.springframework.core.io.FileSystemResource(
            "../../data-analytics/data-analytics-server/src/main/resources/db/migration/V5__securities_master_data.sql"));
        scripts.execute(new DriverManagerDataSource(jdbcUrl(), "root", ""));
        collection = metadataContext(CollectionSlice.class, "--collection-unused=true");
        int port = ((ServletWebServerApplicationContext) collection).getWebServer().getPort();
        analytics = metadataContext(AnalyticsSlice.class, "--collection-metadata.base-url=http://127.0.0.1:" + port);
        analyticsPort = ((ServletWebServerApplicationContext) analytics).getWebServer().getPort();
    }

    private ConfigurableApplicationContext metadataContext(Class<?> configuration, String extra) {
        return new SpringApplicationBuilder(configuration).run("--server.address=127.0.0.1", "--server.port=0",
            "--spring.config.name=s03-isolated-metadata", "--spring.datasource.dynamic.enabled=false",
            "--spring.datasource.url=" + jdbcUrl(), "--spring.datasource.username=root", "--spring.datasource.password=",
            "--spring.flyway.enabled=false", "--spring.cache.type=none", "--spring.redis.host=127.0.0.1",
            "--spring.redis.port=" + redisPort, "--logging.level.root=ERROR",
            "--mybatis-plus.configuration.default-enum-type-handler=com.baomidou.mybatisplus.core.handlers.MybatisEnumTypeHandler", extra);
    }

    /** Definitions are isolated SQL fixtures; no market reads or external source access occurs. */
    private void seedMetadata() {
        for (String table : List.of("dataset_metadata", "dataset", "storage_column_mapping", "storage_mapping", "data_source_config", "data_type_version")) {
            sql.update("DELETE FROM " + table);
        }
        sql.update("INSERT INTO data_source_config(data_source_code,data_source_name,data_source_type,host,port,username,password,database_name,status,created_at,updated_at) VALUES ('FIXTURE','Isolated','MYSQL','127.0.0.1',?,'root','','s02_test',1,NOW(),NOW())", mysqlPort);
        String fields = "[{\"fieldCode\":\"full_symbol\",\"fieldType\":\"VARCHAR\"},{\"fieldCode\":\"trade_date\",\"fieldType\":\"DATE\"},{\"fieldCode\":\"close\",\"fieldType\":\"DECIMAL\"}]";
        sql.update("INSERT INTO data_type_version(version,data_type_code,field_schema_content,created_at,updated_at) VALUES(1,'STOCK',?,NOW(),NOW())", fields);
        sql.update("INSERT INTO storage_mapping(storage_mapping_code,task_config_code,data_source_code,physical_schema_name,physical_table_name,created_at,updated_at) VALUES('PRICE','PRICE','FIXTURE','s02_test','price_stock',NOW(),NOW())");
        sql.update("INSERT INTO dataset(dataset_code,dataset_name,asset_type,data_type_code,data_type_version_no,storage_mapping_code,dataset_status,created_at,updated_at) VALUES('DS_PRICE','Prices','STOCK','STOCK',1,'PRICE',1,NOW(),NOW())");
        Long datasetId = sql.queryForObject("SELECT id FROM dataset WHERE dataset_code='DS_PRICE'", Long.class);
        for (Map.Entry<String,String> entry : Map.of("data_time_field","trade_date","data_granularity","{\"unit\":\"DAY\",\"interval\":1}","dataset_category","MARKET").entrySet()) {
            sql.update("INSERT INTO dataset_metadata(dataset_id,metadata_group,metadata_key,metadata_name,metadata_value,created_at,updated_at) VALUES(?,'BUSINESS',?,?,?,NOW(),NOW())", datasetId, entry.getKey(), entry.getKey(), entry.getValue());
        }
        for (String field : List.of("full_symbol", "trade_date", "close")) {
            sql.update("INSERT INTO storage_column_mapping(storage_mapping_code,data_type_field_code,physical_column_name,created_at,updated_at) VALUES('PRICE',?,?,NOW(),NOW())", field, field);
        }
        for (String code : List.of("A", "B", "C")) {
            sql.update("INSERT INTO app_metric(metric_code,metric_name,target_type,unit,semantic_type,dataset_code,field_code,status) VALUES(?,?,'STOCK','CNY','PRICE','DS_PRICE','close',1)", code, code);
        }
    }

    private String strategiesRoot() { return root().replace("strategy-templates", "strategies"); }
    private JsonNode strategyPost(String suffix, Object body) throws Exception {
        try { return json.readTree(http.postForObject(strategiesRoot() + suffix, body, String.class)); }
        catch (org.springframework.web.client.HttpStatusCodeException failure) { return json.readTree(failure.getResponseBodyAsString()); }
    }
    private JsonNode strategyGet(String suffix) throws Exception { return json.readTree(http.getForObject(strategiesRoot()+suffix, String.class)); }
    /** Execution-oriented fixtures explicitly activate newly created inactive drafts. */
    private JsonNode createActiveStrategy(Object body) throws Exception {
        JsonNode response = strategyPost("", body);
        if (response.path("code").asInt() == 0) {
            String id = response.path("data").path("id").asText();
            JsonNode activated = strategyPost("/" + id + "/status", Map.of("active", true));
            assertThat(activated.path("code").asInt()).as(activated.toString()).isZero();
            ((ObjectNode) response).set("data", activated.path("data"));
        }
        return response;
    }
    private JsonNode createComplete(String code, String template, Object values) throws Exception {
        JsonNode response = createActiveStrategy( Map.of("code",code,"name",code,"styleTags",List.of(),"draft",Map.of("mode","COMPLETE",
            "template",Map.of("templateCode",template,"version","1.0.0","values",values),
            "events",Map.of("DECISION",Map.of("unit","TRADING_DAY","interval",1),"EXIT_RISK",Map.of("unit","TRADING_DAY","interval",1)))));
        assertThat(response.path("code").asInt()).as(response.toString()).isZero();
        return response.path("data");
    }
    private JsonNode release(String id, String version, long revision) throws Exception {
        return strategyPost("/"+id+"/versions",Map.of("version",version,"expectedRevision",revision));
    }

    /** Full real chain freezes original/default/metric/physical source and keeps history readable after upgrades. */
    @Test
    void publicationFreezesDependenciesHistoryCopiesAndInvalidation() throws Exception {
        registerImplementations(); registerTemplate("template-complete");
        List<Map<String,String>> conditions = List.of(
            Map.of("metric-code","A","operator","GT","threshold","0.000000000000000001"),
            Map.of("metric-code","B","operator","GT","threshold","0","connector","OR"),
            Map.of("metric-code","C","operator","GT","threshold","0","connector","AND"));
        JsonNode created = createComplete("release-core","template-complete",Map.of("universe",List.of("600000.SH"),"decision-conditions",conditions));
        String id = created.path("id").asText();
        JsonNode response = release(id,"1.0.0",0);
        assertThat(response.path("code").asInt()).as(response.toString()).isZero();
        JsonNode original = response.path("data").path("snapshot");
        assertThat(original.at("/raw/template/values").has("target-exposure")).isFalse();
        assertThat(original.at("/effective/template/values/target-exposure").asText()).isEqualTo("1");
        assertThat(original.at("/metrics/A/binding/tableName").asText()).isEqualTo("price_stock");
        assertThat(original.at("/conditionGroups/0/conditions/0/nextOperator").asText()).isEqualTo("OR");
        assertThat(original.at("/conditionGroups/0/conditions/1/nextOperator").asText()).isEqualTo("AND");
        assertThat(original.path("conditionSemantics").asText()).isEqualTo("AND_BEFORE_OR_V1");
        assertThat(release(id,"1.0.0",0).path("code").asInt()).isEqualTo(40901);
        Files.delete(directory.resolve("complete_v1.json"));
        assertThat(strategyPost("/"+id+"/versions/1.0.0/check",Map.of()).at("/data/dependenciesComplete").asBoolean()).isTrue();
        resetFiles();
        JsonNode restored = strategyPost("/"+id+"/versions/1.0.0/draft",Map.of("expectedRevision",0));
        assertThat(restored.path("data").path("revision").asInt()).isEqualTo(1);
        assertThat(strategyPost("/"+id+"/versions/1.0.0/draft",Map.of("expectedRevision",0)).path("code").asInt()).isEqualTo(40901);
        JsonNode copied = strategyPost("/"+id+"/versions/1.0.0/copies",Map.of("code","release-copy","name","Copy"));
        assertThat(copied.path("code").asInt()).isZero();
        assertThat(strategyGet("/"+copied.path("data").path("id").asText()+"/versions").at("/data/total").asInt()).isZero();
        sql.update("UPDATE app_metric SET metric_name='Upgraded' WHERE metric_code='A'");
        sql.update("UPDATE storage_mapping SET physical_table_name='price_changed' WHERE storage_mapping_code='PRICE'");
        assertThat(release(id,"1.1.0",1).path("code").asInt()).isZero();
        assertThat(strategyGet("/"+id+"/versions/compare?left=1.0.0&right=1.1.0").path("data").size()).isPositive();
        assertThat(strategyGet("/"+id+"/versions/1.0.0").at("/data/snapshot")).isEqualTo(original);
        assertThat(strategyPost("/"+id+"/versions/1.0.0/check",Map.of()).at("/data/dependenciesComplete").asBoolean()).isFalse();
        sql.update("DELETE FROM research_strategy_artifact");
        strategyPost("/"+id+"/status",Map.of("active",false));
        research.close(); startResearch();
        assertThat(strategyGet("/"+id+"/versions/1.0.0").at("/data/snapshot")).isEqualTo(original);
        assertThat(strategyPost("/"+id+"/versions/1.1.0/check",Map.of()).at("/data/runnable").asBoolean()).isFalse();
    }

    /** Composite closure persists exact published versions; missing, self, cycles and atomic edge failures reject. */
    @Test
    void compositeClosureConcurrencyAndRollback() throws Exception {
        registerImplementations(); registerTemplate("template-complete"); registerTemplate("template-composite");
        JsonNode child = createComplete("child-fixed","template-complete",Map.of("universe",List.of("600000.SH")));
        String childId = child.path("id").asText();
        assertThat(release(childId,"1.0.0",0).path("code").asInt()).isZero();
        JsonNode parent = createComplete("parent-fixed","template-composite",Map.of("children",List.of(Map.of("strategy-code","child-fixed","version","1.0.0","budget-weight","0.999999999999999999"))));
        String id = parent.path("id").asText();
        sql.execute("CREATE TRIGGER fail_strategy_edge BEFORE INSERT ON research_strategy_dependency FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected edge failure'");
        try { assertThat(release(id,"1.0.0",0).path("code").asInt()).isNotZero(); }
        finally { sql.execute("DROP TRIGGER fail_strategy_edge"); }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_version WHERE strategy_id=?",Integer.class,id)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_dependency",Integer.class)).isZero();
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> release(id,"1.0.0",0));
            var second = pool.submit(() -> release(id,"1.0.0",0));
            assertThat(List.of(first.get().path("code").asInt(),second.get().path("code").asInt())).containsExactlyInAnyOrder(0,40901);
        } finally { pool.shutdownNow(); }
        assertThat(strategyGet("/"+id+"/versions/1.0.0").at("/data/snapshot/closure")).hasSize(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_dependency",Integer.class)).isEqualTo(1);
        JsonNode grand = createComplete("grand-fixed","template-composite",Map.of("children",List.of(Map.of("strategy-code","parent-fixed","version","1.0.0","budget-weight","1"))));
        assertThat(release(grand.path("id").asText(),"1.0.0",0).at("/data/snapshot/closure")).hasSize(2);
        // G4 rejects absent/cleaned fixed children at draft admission, before publication.
        ObjectNode selfDraft = (ObjectNode) grand.path("draft").deepCopy();
        ((ObjectNode) selfDraft.at("/template/values/children/0")).put("strategy-code", "self-fixed");
        JsonNode self = createActiveStrategy( Map.of("code", "self-fixed", "name", "self-fixed",
            "styleTags", List.of(), "draft", selfDraft));
        assertThat(self.path("code").asInt()).as(self.toString()).isEqualTo(40901);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy WHERE code='self-fixed'", Integer.class)).isZero();
        // An older version may not be used to introduce a transitive reference back to the same identity.
        JsonNode current = strategyGet("/"+childId).path("data");
        ObjectNode update = (ObjectNode) current.deepCopy();
        for (String key : List.of("id","revision","status","mode","validation","references","updatedAt")) { update.remove(key); }
        update.put("expectedRevision",0);
        update.set("draft",grand.path("draft"));
        JsonNode changed = json.readTree(http.exchange(strategiesRoot()+"/"+childId,HttpMethod.PUT,new HttpEntity<>(update),String.class).getBody());
        assertThat(changed.path("code").asInt()).as(changed.toString()).isZero();
        assertThat(release(childId,"2.0.0",1).path("code").asInt()).isNotZero();
    }

    /** Both construction modes publish independently; no P/H/B or Runner is needed. */
    @Test
    void stagePublicationRequiredGapsAndStrictInputs() throws Exception {
        registerImplementations();
        for (JsonNode definition : catalog()) { registerTemplate(definition.path("templateCode").asText()); }
        JsonNode empty = createComplete("missing-core","template-complete",Map.of());
        assertThat(release(empty.path("id").asText(),"1.0.0",0).path("code").asInt()).isNotZero();
        Map<String,Object> stages = new java.util.LinkedHashMap<>();
        for (String stage : List.of("SELECTION","TIMING","POSITION","EXIT_RISK")) {
            stages.put(stage,Map.of("templateCode","template-"+stage.toLowerCase().replace('_','-'),"version","1.0.0","values",Map.of()));
        }
        JsonNode created = createActiveStrategy(Map.of("code","stage-release","name","Stage","styleTags",List.of(),"draft",Map.of("mode","STAGE","stages",stages,
            "events",Map.of("DECISION",Map.of("unit","TRADING_DAY","interval",1),"EXIT_RISK",Map.of("unit","TRADING_DAY","interval",2)))));
        String id = created.path("data").path("id").asText();
        assertThat(created.path("code").asInt()).as(created.toString()).isZero();
        JsonNode released = release(id,"1.0.0",0);
        assertThat(released.path("code").asInt()).as(released.toString()).isZero();
        assertThat(released.at("/data/snapshot/effective/stages/SELECTION/values/include-suspended").asBoolean()).isFalse();
        assertThat(strategyPost("/"+id+"/versions",Map.of("version","2.0.0","expectedRevision","0")).path("code").asInt()).isEqualTo(40001);
        assertThat(release(id,"latest",0).path("code").asInt()).isNotZero();
        assertThat(release(id,"2.0.0",130).path("code").asInt()).isEqualTo(40901);
    }


    /** A real edit while Python validates must invalidate the old publish revision before any version insert. */
    @Test
    void publicationRejectsRevisionChangedDuringRemoteValidation() throws Exception {
        registerImplementations(); registerTemplate("template-complete");
        JsonNode created = createComplete("edit-race","template-complete",Map.of("universe",List.of("600000.SH")));
        String id = created.path("id").asText();
        Files.deleteIfExists(directory.resolve("parameter-entered"));
        Files.writeString(directory.resolve("control.json"),"{\"mode\":\"slow-parameters\"}");
        var pool = Executors.newSingleThreadExecutor();
        try {
            var pending = pool.submit(() -> release(id,"1.0.0",0));
            waitFor(() -> Files.exists(directory.resolve("parameter-entered")));
            Map<String,Object> update = Map.of("code","edit-race","name","Edited","styleTags",List.of(),"methodTags",List.of(),
                "description","","draft",created.path("draft"),"expectedRevision",0);
            JsonNode edited = json.readTree(http.exchange(strategiesRoot()+"/"+id,HttpMethod.PUT,new HttpEntity<>(update),String.class).getBody());
            assertThat(edited.path("code").asInt()).as(edited.toString()).isZero();
            assertThat(pending.get().path("code").asInt()).isEqualTo(40901);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_version WHERE strategy_id=?",Integer.class,id)).isZero();
        } finally { pool.shutdownNow(); resetFiles(); }
    }

    /** G1 uses real S publication, M/A metadata, published paging, FastAPI, SQL reader and Evaluator. */
    @Test
    void runnerUsesFixedExecutableVersionsCompleteUniverseAndActualSqlInputs() throws Exception {
        seedRunnerInputs();
        registerExecutableTemplates();
        ObjectNode stages = json.createObjectNode();
        for (String name : List.of("selection", "timing", "position", "exit-risk")) {
            stages.putObject(name.toUpperCase().replace('-', '_')).put("templateCode", "template-" + name)
                .put("version", "2.0.1").putObject("values");
        }
        ObjectNode selection = (ObjectNode) stages.path("SELECTION").path("values");
        selection.put("include-suspended", true).put("max-candidates", 250);
        selection.putObject("ranking").put("metric-code", "A").put("direction", "DESC");
        ((ObjectNode) stages.path("TIMING").path("values")).put("lookback-days", 1);
        ((ObjectNode) stages.path("POSITION").path("values")).put("target-exposure", "0.8");
        ((ObjectNode) stages.path("EXIT_RISK").path("values")).put("max-targets", 250);
        ObjectNode draft = json.createObjectNode().put("mode", "STAGE");
        draft.set("stages", stages);
        draft.set("events", json.valueToTree(Map.of("DECISION", Map.of("unit", "TRADING_DAY", "interval", 1),
            "EXIT_RISK", Map.of("unit", "TRADING_DAY", "interval", 1))));
        JsonNode created = createActiveStrategy( Map.of("code", "runner-stages", "name", "Runner stages", "styleTags", List.of(), "draft", draft));
        assertThat(created.path("code").asInt()).as(created.toString()).isZero();
        String strategyId = created.path("data").path("id").asText();
        JsonNode published = release(strategyId, "1.0.0", 0);
        assertThat(published.path("code").asInt()).as(published.toString()).isZero();
        JsonNode original = published.path("data");
        writeRunnerCoverage(original.path("snapshot").path("metrics").path("A").path("binding"));
        ObjectNode event = runnerEvent(original.path("id").asText());
        ObjectNode state = json.createObjectNode().put("executionObjectId", "fixture-object")
            .put("asOf", "2026-12-24T18:00:00").put("revision", 0).put("netValue", "1").put("cashWeight", "1");
        state.putObject("holdings");
        com.exchange.platform.research.service.StrategyRunnerService runner = research.getBean(
            com.exchange.platform.research.service.StrategyRunnerService.class);
        com.exchange.platform.data.client.dto.StrategyRunnerResult result = runner.evaluate(
            strategyId, "1.0.0", event, state, json.createObjectNode());
        assertThat(result.status()).as(result.toString()).isEqualTo("VALID");
        assertThat(result.configuration().path("weights").size()).isEqualTo(250);
        assertThat(result.configuration().path("cashWeight").asText()).isEqualTo("0.200000000000000000");
        assertThat(result.configuration().path("weights").has("000301.SZ")).isTrue();
        assertThat(result.configuration().path("weights").has("000001.SZ")).isFalse();
        assertThat(result.evidence().path("metrics").size()).isEqualTo(301);
        assertThat(result.evidence().path("calculation").path("SELECTION").path("eligibleCount").asInt()).isEqualTo(301);
        assertThat(runner.evaluate(strategyId, "1.0.0", event, state, result.state()).configuration().isNull()).isTrue();
        assertThat(strategyGet("/" + strategyId + "/versions/1.0.0").path("data").path("snapshot"))
            .isEqualTo(original.path("snapshot"));
        // Missing source points cannot silently reduce the ranking universe.
        sql.update("DELETE FROM type_exchange_data.price_stock WHERE full_symbol='000301.SZ'");
        assertThat(runner.evaluate(strategyId, "1.0.0", event, state, json.createObjectNode()).status()).isEqualTo("NO_DECISION");
        ObjectNode riskEvent = event.deepCopy().put("eventType", "EXIT_RISK");
        ObjectNode held = state.deepCopy().put("cashWeight", "0.4");
        held.with("holdings").putObject("000001.SZ").put("weight", "0.6").put("holdingDays", 1000);
        var exited = runner.evaluate(strategyId, "1.0.0", riskEvent, held, json.createObjectNode());
        assertThat(exited.status()).as(exited.toString()).isEqualTo("VALID");
        assertThat(exited.configuration().path("allCash").asBoolean()).isTrue();
        assertThat(exited.evidence().path("metrics").size()).isZero();
        sql.update("INSERT INTO type_exchange_data.price_stock VALUES('000301.SZ','2026-12-24',301)");
        // The original metadata is still checked, rather than resolving latest units.
        sql.update("UPDATE app_metric SET unit='USD' WHERE metric_code='A'");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runner.evaluate(strategyId, "1.0.0", event, state,
            json.createObjectNode())).isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
        sql.update("UPDATE app_metric SET unit='CNY' WHERE metric_code='A'");
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runner.evaluate(strategyId, "1.0.0", event, state,
            json.createObjectNode())).isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
    }

    /** Isolated source rows include future prices; those must never enter today's ranking. */
    private void seedRunnerInputs() throws Exception {
        sql.execute("CREATE DATABASE IF NOT EXISTS type_exchange_data");
        sql.execute("CREATE TABLE IF NOT EXISTS type_exchange_data.price_stock(full_symbol VARCHAR(32), trade_date DATE, close DECIMAL(22,10))");
        sql.update("DELETE FROM type_exchange_data.price_stock");
        sql.update("DELETE FROM md_market_asset_stock");
        sql.update("DELETE FROM md_market_trade_cal");
        sql.update("DELETE FROM md_sync_batch");
        sql.update("INSERT INTO md_sync_batch(master_data_type,dataset_code,sync_type,status,published_at) VALUES"
            + "('MARKET_ASSET_STOCK','ISOLATED_STOCK','FULL','PUBLISHED',NOW()),"
            + "('MARKET_TRADE_CAL','ISOLATED_CAL','FULL','PUBLISHED',NOW())");
        java.time.LocalDate previous = java.time.LocalDate.of(2026, 11, 30);
        for (java.time.LocalDate day = java.time.LocalDate.of(2026, 12, 1);
                !day.isAfter(java.time.LocalDate.of(2026, 12, 24)); day = day.plusDays(1)) {
            boolean open = day.getDayOfWeek().getValue() <= 5;
            sql.update("INSERT INTO md_market_trade_cal VALUES(?,?,?)", day, open ? 1 : 0, previous);
            if (open) {
                previous = day;
            }
        }
        for (int index = 1; index <= 301; index++) {
            String code = String.format("%06d.SZ", index);
            sql.update("INSERT INTO md_market_asset_stock(asset_code,asset_name,exchange_code,currency_code,list_date) VALUES(?,?,'SZSE','CNY','2000-01-01')", code, code);
            sql.update("INSERT INTO type_exchange_data.price_stock VALUES(?,'2026-12-24',?)", code, index);
        }
        sql.update("INSERT INTO type_exchange_data.price_stock VALUES('000001.SZ','2026-12-25',99999)");
        sql.update("UPDATE storage_mapping SET physical_schema_name='type_exchange_data' WHERE storage_mapping_code='PRICE'");
        sql.update("UPDATE data_source_config SET database_name='type_exchange_data' WHERE data_source_code='FIXTURE'");
    }

    /** Server-side source evidence pins the complete isolated stock snapshot and actual M definition identity. */
    private void writeRunnerCoverage(JsonNode binding) throws Exception {
        com.fasterxml.jackson.databind.node.ArrayNode assets = json.createArrayNode();
        for (int index = 1; index <= 301; index++) {
            assets.addObject().put("assetCode", String.format("%06d.SZ", index)).put("exchangeCode", "SZSE")
                .put("currencyCode", "CNY").put("listDate", "2000-01-01").putNull("delistDate");
        }
        com.fasterxml.jackson.databind.node.ArrayNode coverage = json.createArrayNode();
        for (String source : binding == null ? List.of("MASTERDATA:MARKET_ASSET_STOCK") : List.of("MASTERDATA:MARKET_ASSET_STOCK", "DATASET:DS_PRICE")) {
            coverage.addObject().put("source", source).put("start", "2026-12-01").put("through", "2026-12-24")
                .put("watermark", "2026-12-24T18:00:00").put("evidenceId", "ISOLATED_G1_SEED")
                .put("revisionPolicy", "IMMUTABLE").put("definitionHash",
                    com.exchange.platform.research.service.support.StrategyRunnerProtocol.hash(
                        source.startsWith("MASTERDATA") ? assets : binding));
        }
        Files.writeString(directory.resolve("runner-coverage.json"), coverage.toString());
    }

    /** No public endpoint accepts this read-only fixture state or internal event identity. */
    private ObjectNode runnerEvent(String versionId) {
        return json.createObjectNode().put("instanceId", "fixture-instance").put("executionObjectId", "fixture-object")
            .put("environment", "INDEPENDENT_PORTFOLIO").put("versionId", versionId).put("eventId", "fixture-event")
            .put("attemptId", "fixture-attempt").put("eventType", "DECISION").put("logicalTime", "2026-12-24T18:00:00")
            .put("actualTime", "2026-12-24T18:01:00").put("stateRevision", 0);
    }

    /** Complete and composite modes run through actual publication/retention and the same production HTTP core. */
    @Test
    void runnerCompleteCompositeAndLegacyAdmissionUseActualFixedPublications() throws Exception {
        seedRunnerInputs();
        registerExecutableTemplates();
        writeRunnerCoverage(null);
        JsonNode first = executableComplete("runner-first", "template-complete", Map.of(
            "universe", List.of("000001.SZ"), "target-exposure", "0.5"));
        JsonNode second = executableComplete("runner-second", "template-complete", Map.of(
            "universe", List.of("000001.SZ"), "target-exposure", "1"));
        JsonNode parent = executableComplete("runner-parent", "template-composite", Map.of("children", List.of(
            Map.of("strategy-code", "runner-first", "version", "1.0.0", "budget-weight", "0.6"),
            Map.of("strategy-code", "runner-second", "version", "1.0.0", "budget-weight", "0.4"))));
        ObjectNode state = json.createObjectNode().put("executionObjectId", "fixture-object")
            .put("asOf", "2026-12-24T18:00:00").put("revision", 0).put("netValue", "1").put("cashWeight", "1");
        state.putObject("holdings");
        com.exchange.platform.research.service.StrategyRunnerService runner = research.getBean(
            com.exchange.platform.research.service.StrategyRunnerService.class);
        com.exchange.platform.data.client.dto.StrategyRunnerResult complete = runner.evaluate(first.path("strategyId").asText(),
            "1.0.0", runnerEvent(first.path("id").asText()), state, json.createObjectNode());
        assertThat(complete.status()).as(complete.toString()).isEqualTo("VALID");
        assertThat(new java.math.BigDecimal(complete.configuration().path("cashWeight").asText())).isEqualByComparingTo("0.5");
        assertThat(complete.evidence().path("calculation").has("SELECTION")).isFalse();
        com.exchange.platform.data.client.dto.StrategyRunnerResult merged = runner.evaluate(parent.path("strategyId").asText(),
            "1.0.0", runnerEvent(parent.path("id").asText()), state, json.createObjectNode());
        assertThat(merged.status()).as(merged.toString()).isEqualTo("VALID");
        assertThat(merged.configuration().path("weights").path("000001.SZ").asText()).isEqualTo("0.700000000000000000");
        assertThat(merged.configuration().path("cashWeight").asText()).isEqualTo("0.300000000000000000");
        assertThat(merged.state().path("nodes").size()).isEqualTo(3);
        assertThat(merged.evidence().path("calculation").path("children").size()).isEqualTo(2);
        registerImplementations();
        registerTemplate("template-complete");
        JsonNode legacy = createComplete("runner-legacy", "template-complete", Map.of("universe", List.of("000001.SZ")));
        JsonNode legacyRelease = release(legacy.path("id").asText(), "1.0.0", 0).path("data");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runner.evaluate(legacy.path("id").asText(), "1.0.0",
            runnerEvent(legacyRelease.path("id").asText()), state, json.createObjectNode()))
            .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class).hasMessageContaining("没有固定投资算法");
        assertThat(strategyGet("/" + legacy.path("id").asText() + "/versions/1.0.0").path("data").path("snapshot"))
            .isEqualTo(legacyRelease.path("snapshot"));
    }

    /** Registers explicit new candidates; original declaration artifacts and templates remain available. */
    private void registerExecutableTemplates() throws Exception {
        for (String name : List.of("selection", "timing", "position", "exit-risk", "complete", "composite")) {
            String response = http.postForObject(root().replace("strategy-templates", "strategy-implementations"),
                Map.of("implementationCode", "builtin-" + name, "version", "2.0.1"), String.class);
            assertThat(json.readTree(response).path("code").asInt()).as(response).isZero();
            JsonNode registered = post("", Map.of("templateCode", "template-" + name, "version", "2.0.1"));
            assertThat(registered.path("code").asInt()).as(registered.toString()).isZero();
        }
    }

    /** Creates and publishes a real complete strategy with exact executable template references. */
    private JsonNode executableComplete(String code, String template, Object values) throws Exception {
        JsonNode created = createActiveStrategy( Map.of("code", code, "name", code, "styleTags", List.of(), "draft", Map.of(
            "mode", "COMPLETE", "template", Map.of("templateCode", template, "version", "2.0.1", "values", values),
            "events", Map.of("DECISION", Map.of("unit", "TRADING_DAY", "interval", 1),
                "EXIT_RISK", Map.of("unit", "TRADING_DAY", "interval", 1)))));
        assertThat(created.path("code").asInt()).as(created.toString()).isZero();
        JsonNode published = release(created.path("data").path("id").asText(), "1.0.0", 0);
        assertThat(published.path("code").asInt()).as(published.toString()).isZero();
        return published.path("data");
    }

    /** Missing daily warmup is unknown; a fixed non-tradable index can supply market timing. */
    @Test
    void runnerRequiresWarmupAndUsesFixedIndexReferenceThroughSql() throws Exception {
        seedRunnerInputs();
        registerExecutableTemplates();
        sql.execute("CREATE TABLE IF NOT EXISTS type_exchange_data.price_index(full_symbol VARCHAR(32), trade_date DATE, close DECIMAL(22,10))");
        sql.update("DELETE FROM type_exchange_data.price_index");
        sql.update("INSERT INTO type_exchange_data.price_index VALUES('000300.SH','2026-12-23',2),('000300.SH','2026-12-24',3),('000300.SH','2026-12-25',99999)");
        seedExtraRunnerMetric("DS_INDEX_DAILY_PRICE", "INDEX", "price_index", "MARKET", "I", "close", "POINT", "PRICE");
        sql.update("DELETE FROM md_market_asset_index");
        sql.update("INSERT INTO md_market_asset_index(asset_code,asset_name,publisher_code,launch_date) VALUES('000300.SH','Isolated index','CSI','2000-01-01')");
        sql.update("INSERT INTO md_sync_batch(master_data_type,dataset_code,sync_type,status,published_at) VALUES('MARKET_ASSET_INDEX','ISOLATED_INDEX','FULL','PUBLISHED',NOW())");
        JsonNode released = executableStages("runner-warmup", Map.of(
            "SELECTION", Map.of("include-suspended", true, "universe", List.of("000001.SZ")),
            "TIMING", Map.of("lookback-days", 2,
                "market-reference", Map.of("target-type", "INDEX", "target-code", "000300.SH"),
                "market-conditions", List.of(Map.of("metric-code", "I", "operator", "LT", "threshold", "4")),
                "target-conditions", List.of(Map.of("metric-code", "A", "operator", "GT", "threshold", "0")))));
        writeRunnerCoverage(released.at("/snapshot/metrics/A/binding"));
        appendRunnerCoverage("DATASET:DS_INDEX_DAILY_PRICE", released.at("/snapshot/metrics/I/binding"), "2026-12-01");
        ArrayNode indices = json.createArrayNode();
        indices.addObject().put("assetCode", "000300.SH").put("publisherCode", "CSI").put("launchDate", "2000-01-01").putNull("endDate");
        appendRunnerCoverage("MASTERDATA:MARKET_ASSET_INDEX", indices, "2026-12-01");
        var runner = research.getBean(com.exchange.platform.research.service.StrategyRunnerService.class);
        ObjectNode event = runnerEvent(released.path("id").asText());
        var missing = runner.evaluate(released.path("strategyId").asText(), "1.0.0", event, runnerCashState(), json.createObjectNode());
        assertThat(missing.status()).as(missing.toString()).isEqualTo("NO_DECISION");
        assertThat(missing.configuration().isNull()).isTrue();
        assertThat(missing.evidence().path("metrics").size()).isEqualTo(302);
        sql.update("INSERT INTO type_exchange_data.price_stock SELECT full_symbol,'2026-12-23',close FROM type_exchange_data.price_stock WHERE trade_date='2026-12-24'");
        var ready = runner.evaluate(released.path("strategyId").asText(), "1.0.0", event, runnerCashState(), json.createObjectNode());
        assertThat(ready.status()).as(ready.toString()).isEqualTo("VALID");
        assertThat(ready.configuration().path("weights").size()).isEqualTo(1);
        assertThat(ready.configuration().path("weights").has("000300.SH")).isFalse();
        sql.update("DELETE FROM type_exchange_data.price_index WHERE trade_date='2026-12-23'");
        assertThat(runner.evaluate(released.path("strategyId").asText(), "1.0.0", event, runnerCashState(),
            json.createObjectNode()).status()).isEqualTo("NO_DECISION");
    }

    /** S financial visibility is ann_date 00:00; future announcements cannot replace visible reports. */
    @Test
    void runnerFinancialAnnDateIsVisibleAtMidnightAndFutureRevisionsAreExcluded() throws Exception {
        seedRunnerInputs();
        registerExecutableTemplates();
        sql.execute("CREATE TABLE IF NOT EXISTS type_exchange_data.fina_indicator(full_symbol VARCHAR(32), end_date DATE, ann_date DATE, eps DECIMAL(22,10))");
        sql.update("DELETE FROM type_exchange_data.fina_indicator");
        sql.update("INSERT INTO type_exchange_data.fina_indicator VALUES('000001.SZ','2025-12-31','2026-12-24',2),('000001.SZ','2025-12-31','2026-12-25',99)");
        seedExtraRunnerMetric("DS_STOCK_FINA_INDICATOR", "STOCK", "fina_indicator", "FINANCIAL", "F", "eps", "CNY", "PRICE");
        JsonNode released = executableComplete("runner-financial", "template-complete", Map.of("universe", List.of("000001.SZ"),
            "decision-conditions", List.of(Map.of("metric-code", "F", "operator", "LT", "threshold", "3"))));
        writeRunnerCoverage(null);
        appendRunnerCoverage("DATASET:DS_STOCK_FINA_INDICATOR", released.at("/snapshot/metrics/F/binding"), "2024-01-01");
        ObjectNode event = runnerEvent(released.path("id").asText()).put("logicalTime", "2026-12-24T00:00:00");
        ObjectNode state = runnerCashState().put("asOf", "2026-12-24T00:00:00");
        var runner = research.getBean(com.exchange.platform.research.service.StrategyRunnerService.class);
        var result = runner.evaluate(released.path("strategyId").asText(), "1.0.0", event, state, json.createObjectNode());
        assertThat(result.status()).as(result.toString()).isEqualTo("VALID");
        assertThat(result.configuration().path("weights").has("000001.SZ")).isTrue();
        sql.update("DELETE FROM type_exchange_data.fina_indicator WHERE ann_date='2026-12-24'");
        assertThat(runner.evaluate(released.path("strategyId").asText(), "1.0.0", event, state, json.createObjectNode()).status())
            .isEqualTo("NO_DECISION");
    }

    /** Additional M/A definitions use real versioned field mappings, not a mocked runner/reader. */
    private void seedExtraRunnerMetric(String dataset, String assetType, String table, String category,
            String metric, String field, String unit, String semantic) {
        boolean financial = "FINANCIAL".equals(category);
        List<String> fields = financial ? List.of("full_symbol", "end_date", "ann_date", field) : List.of("full_symbol", "trade_date", field);
        ArrayNode schema = json.createArrayNode();
        for (String name : fields) {
            schema.addObject().put("fieldCode", name).put("fieldType", name.equals("full_symbol") ? "VARCHAR" : name.endsWith("date") ? "DATE" : "DECIMAL");
        }
        sql.update("INSERT INTO data_type_version(version,data_type_code,field_schema_content,created_at,updated_at) VALUES(1,?,?,NOW(),NOW())", dataset, schema.toString());
        sql.update("INSERT INTO storage_mapping(storage_mapping_code,task_config_code,data_source_code,physical_schema_name,physical_table_name,created_at,updated_at) VALUES(?,?,'FIXTURE','type_exchange_data',?,NOW(),NOW())", dataset, dataset, table);
        sql.update("INSERT INTO dataset(dataset_code,dataset_name,asset_type,data_type_code,data_type_version_no,storage_mapping_code,dataset_status,created_at,updated_at) VALUES(?,?,?,?,1,?,1,NOW(),NOW())", dataset, dataset, assetType, dataset, dataset);
        Long id = sql.queryForObject("SELECT id FROM dataset WHERE dataset_code=?", Long.class, dataset);
        Map<String, String> metadata = new java.util.LinkedHashMap<>(Map.of("data_time_field", financial ? "end_date" : "trade_date",
            "data_granularity", financial ? "{\"unit\":\"YEAR\",\"interval\":1}" : "{\"unit\":\"DAY\",\"interval\":1}", "dataset_category", category));
        if (financial) { metadata.put("financial_available_time_field", "ann_date"); }
        metadata.forEach((key, value) -> sql.update("INSERT INTO dataset_metadata(dataset_id,metadata_group,metadata_key,metadata_name,metadata_value,created_at,updated_at) VALUES(?,'BUSINESS',?,?,?,NOW(),NOW())", id, key, key, value));
        for (String name : fields) {
            sql.update("INSERT INTO storage_column_mapping(storage_mapping_code,data_type_field_code,physical_column_name,created_at,updated_at) VALUES(?,?,?,NOW(),NOW())", dataset, name, name);
        }
        sql.update("INSERT INTO app_metric(metric_code,metric_name,target_type,unit,semantic_type,dataset_code,field_code,status) VALUES(?,?,?,?,?,?,?,1)", metric, metric, assetType, unit, semantic, dataset, field);
    }

    /** Every source assertion is explicitly fixture-scoped and pins the frozen binding or identity rows. */
    private void appendRunnerCoverage(String source, JsonNode identity, String start) throws Exception {
        ArrayNode evidence = (ArrayNode) json.readTree(Files.readString(directory.resolve("runner-coverage.json")));
        evidence.addObject().put("source", source).put("start", start).put("through", "2026-12-24")
            .put("watermark", "2026-12-24T18:00:00").put("evidenceId", "ISOLATED_G1_SEED").put("revisionPolicy", "IMMUTABLE")
            .put("definitionHash", com.exchange.platform.research.service.support.StrategyRunnerProtocol.hash(identity));
        Files.writeString(directory.resolve("runner-coverage.json"), evidence.toString());
    }

    /** Each fixture supplies actual all-cash read-only state, independently from previous target output. */
    private ObjectNode runnerCashState() {
        ObjectNode state = json.createObjectNode().put("executionObjectId", "fixture-object").put("asOf", "2026-12-24T18:00:00")
            .put("revision", 0).put("netValue", "1").put("cashWeight", "1");
        state.putObject("holdings");
        return state;
    }

    /** Publishes stage values through the same S-03 contract used by the product. */
    private JsonNode executableStages(String code, Map<String, Object> values) throws Exception {
        ObjectNode stages = json.createObjectNode();
        for (String stage : List.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK")) {
            stages.putObject(stage).put("templateCode", "template-" + stage.toLowerCase().replace('_', '-')).put("version", "2.0.1")
                .set("values", json.valueToTree(values.getOrDefault(stage, Map.of())));
        }
        JsonNode created = createActiveStrategy( Map.of("code", code, "name", code, "styleTags", List.of(), "draft", Map.of(
            "mode", "STAGE", "stages", stages, "events", Map.of("DECISION", Map.of("unit", "TRADING_DAY", "interval", 1),
                "EXIT_RISK", Map.of("unit", "TRADING_DAY", "interval", 1)))));
        assertThat(created.path("code").asInt()).as(created.toString()).isZero();
        JsonNode published = release(created.path("data").path("id").asText(), "1.0.0", 0);
        assertThat(published.path("code").asInt()).as(published.toString()).isZero();
        return published.path("data");
    }


    /** G2 fixture owns real SQL state/revision locks; only input environment facts are synthetic. */
    static class RuntimeEnvironmentFixture implements com.exchange.platform.research.service.support.StrategyEnvironmentAdapter {
        private final JdbcTemplate sql;
        private final String environment;

        /** Each environment has an exclusive trusted adapter. */
        RuntimeEnvironmentFixture(javax.sql.DataSource source, String environment) {
            this.sql = new JdbcTemplate(source);
            this.environment = environment;
        }

        /** Returns the declared mutually exclusive environment. */
        @Override
        public String environment() {
            return environment;
        }

        /** Never uses the machine date to advance a historical clock. */
        @Override
        public java.time.LocalDateTime logicalTime(com.exchange.platform.research.entity.StrategyInstance instance) {
            return sql.queryForObject("SELECT logical_time FROM runtime_environment_fixture WHERE object_id=? AND attempt_id=? AND environment=?",
                java.time.LocalDateTime.class, instance.getExecutionObjectId(), instance.getEnvironmentAttemptId(), environment);
        }

        /** Normal state reads are outside the calculation transaction. */
        @Override
        public JsonNode read(com.exchange.platform.research.entity.StrategyInstance instance, java.time.LocalDateTime time) {
            return state(instance, time, false);
        }

        /** Holds actual MySQL environment/revision locks until the S commit transaction completes. */
        @Override
        public JsonNode lock(com.exchange.platform.research.entity.StrategyInstance instance, java.time.LocalDateTime time) {
            assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return state(instance, time, true);
        }

        /** Rejects object/attempt/version mismatches, stopped objects and unavailable data before returning state. */
        private JsonNode state(com.exchange.platform.research.entity.StrategyInstance instance, java.time.LocalDateTime time, boolean lock) {
            List<Map<String, Object>> rows = sql.queryForList("SELECT * FROM runtime_environment_fixture WHERE object_id=? AND environment=?"
                + (lock ? " FOR UPDATE" : ""), instance.getExecutionObjectId(), environment);
            if (rows.size() != 1 || !instance.getEnvironmentAttemptId().equals(rows.get(0).get("attempt_id"))
                    || !instance.getVersionId().equals(rows.get(0).get("version_id"))
                    || !Boolean.TRUE.equals(rows.get(0).get("ready")) || !Boolean.TRUE.equals(rows.get(0).get("active"))
                    || time.isAfter(java.time.LocalDateTime.parse(rows.get(0).get("logical_time").toString().replace(' ', 'T')))) {
                throw new com.exchange.platform.common.core.exception.BusinessException(40901, "隔离环境绑定、状态或数据未就绪");
            }
            try {
                return new ObjectMapper().readTree(rows.get(0).get("state_json").toString());
            } catch (java.io.IOException failure) {
                throw new IllegalStateException(failure);
            }
        }
    }

    /** Real SQL/HTTP originals remain readable after current definitions, coverage and artifact availability are lost. */
    @Test
    void originalQueriesDoNotReexecuteAndKeepFailedAndSuccessfulAttempts() throws Exception {
        JsonNode published = runtimePublication("original-read");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "original-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        sql.update("UPDATE runtime_environment_fixture SET ready=false WHERE object_id='original-object'");
        runtime().execute(event.id());
        String failedRun = sql.queryForObject("SELECT id FROM research_strategy_run WHERE event_id=?", String.class, event.id());
        JsonNode failed = originalGet("/runs/" + failedRun);
        assertThat(failed.at("/record/status").asText()).isEqualTo("FAILED");
        assertThat(failed.path("planAvailability").asText()).isEqualTo("NOT_RETAINED");
        assertThat(failed.path("result").isNull()).isTrue();
        assertThat(failed.path("diagnostic").isObject()).isTrue();
        assertThat(failed.path("publication")).isEqualTo(published.path("snapshot"));
        sql.update("UPDATE runtime_environment_fixture SET ready=true WHERE object_id='original-object'");
        runtime().retry(event.id());
        runtime().execute(event.id());
        String decisionId = sql.queryForObject("SELECT id FROM research_strategy_decision WHERE event_id=?", String.class, event.id());
        String runId = sql.queryForObject("SELECT run_id FROM research_strategy_decision WHERE id=?", String.class, decisionId);
        JsonNode originalPlan = storedJson("SELECT plan_json FROM research_strategy_run WHERE id=?", runId);
        JsonNode originalResult = storedJson("SELECT result_json FROM research_strategy_decision WHERE id=?", decisionId);
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        sql.update("UPDATE research_strategy_artifact SET content=X''");
        sql.update("UPDATE runtime_environment_fixture SET ready=false,active=false");
        sql.update("DELETE FROM app_metric");
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"timeout\"}");
        stop(pythonProcess);
        try {
            JsonNode saved = originalGet("/decisions/" + decisionId);
            assertThat(saved.path("plan")).isEqualTo(originalPlan);
            assertThat(saved.path("result")).isEqualTo(originalResult);
            assertThat(saved.path("publication")).isEqualTo(published.path("snapshot"));
            assertThat(saved.at("/result/configuration/weights/000001.SZ").isTextual()).isTrue();
            assertThat(new java.math.BigDecimal(saved.at("/result/configuration/exposure").asText())).isEqualByComparingTo("0.5");
            assertThat(originalGet("/runs/" + runId).path("result")).isEqualTo(originalResult);
            assertThat(originalGet("/events/" + event.id()).at("/event/triggerSource").asText()).isEqualTo("MANUAL");
            assertThat(originalGet("/decisions/" + decisionId + "/feedback").path("status").asText()).isEqualTo("AWAITING_FEEDBACK");
            JsonNode attempts = originalGet("/runs?eventId=" + event.id() + "&pageSize=1");
            assertThat(attempts.path("total").asInt()).isEqualTo(2);
            assertThat(attempts.path("records").get(0).path("attemptNo").asInt()).isEqualTo(2);
            assertThat(attempts.path("records").get(0).has("plan")).isFalse();
            assertThat(attempts.path("records").get(0).has("leaseToken")).isFalse();
            assertThat(originalGet("/runs?eventId=" + event.id() + "&status=FAILED").path("total").asInt()).isEqualTo(1);
            assertThat(originalGet("/runs/" + failedRun).path("result").isNull()).isTrue();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_run", Integer.class)).isEqualTo(2);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision", Integer.class)).isEqualTo(1);
        } finally {
            // Restore only this test's isolated service for later G2/D3 cases, retaining the prior log.
            Files.writeString(directory.resolve("control.json"), "{}");
            pythonProcess = pythonBuilder.redirectOutput(ProcessBuilder.Redirect.appendTo(directory.resolve("python.log").toFile())).start();
            processes.add(pythonProcess);
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
        }
    }

    /** Real identities, worker attempts and equal timestamps keep filters/pages/overview independent. */
    @Test
    void originalQuerySqlPaginationAndOverviewAreScopedAndStable() throws Exception {
        JsonNode published = runtimePublication("original-pages");
        com.exchange.platform.research.api.response.StrategyInstanceView first = runtimeInstance(published, "original-first", "HISTORICAL_BACKTEST");
        com.exchange.platform.research.api.response.StrategyInstanceView second = runtimeInstance(published, "original-second", "DAILY_ACCOUNT");
        List<String> eventIds = new ArrayList<>();
        for (com.exchange.platform.research.api.response.StrategyInstanceView instance : List.of(first, second)) {
            for (String type : List.of("DECISION", "EXIT_RISK")) {
                com.exchange.platform.research.api.response.StrategyEventView event = runtime().trigger(instance.id(), type,
                    java.time.LocalDateTime.parse("2026-12-24T18:00:00"), "HISTORICAL_BACKTEST".equals(instance.environment()) ? "HISTORICAL" : "MANUAL");
                runtime().execute(event.id());
                eventIds.add(event.id());
            }
        }
        sql.update("UPDATE research_strategy_event SET created_at='2026-12-24 18:00:00'");
        List<String> paged = new ArrayList<>();
        for (int pageNo = 1; pageNo <= 4; pageNo++) {
            JsonNode page = originalGet("/events?pageSize=1&pageNo=" + pageNo);
            assertThat(page.path("total").asInt()).isEqualTo(4);
            paged.add(page.path("records").get(0).path("id").asText());
        }
        assertThat(paged).doesNotHaveDuplicates().containsExactlyElementsOf(eventIds.stream().sorted(java.util.Comparator.reverseOrder()).toList());
        assertThat(originalGet("/events?instanceId=" + first.id()).path("total").asInt()).isEqualTo(2);
        assertThat(originalGet("/events?instanceId=" + second.id()).path("total").asInt()).isEqualTo(2);
        assertThat(originalGet("/events?from=2026-12-24T18:00:00&until=2026-12-24T18:00:01").path("total").asInt()).isEqualTo(4);
        assertThat(originalGet("/events?until=2026-12-24T18:00:00").path("total").asInt()).isZero();
        assertThat(originalGet("/events?version=9.9.9").path("total").asInt()).isZero();
        assertThat(originalGet("/instances?strategyId=" + first.strategyId() + "&version=1.0.0").path("total").asInt()).isEqualTo(2);
        JsonNode summary = originalGet("/overview?instanceId=" + first.id());
        assertThat(summary.at("/events/SUCCEEDED").asInt()).isEqualTo(2);
        assertThat(summary.at("/runs/SUCCEEDED").asInt()).isEqualTo(2);
        assertThat(summary.path("recentDecisions").size()).isEqualTo(2);
        assertThat(summary.path("recentEvents").get(0).path("environmentAttemptId").asText()).isEqualTo(first.environmentAttemptId());
        for (String kind : List.of("events", "runs", "decisions")) {
            assertThat(originalGet("/" + kind + "?instanceId=" + second.id()).path("total").asInt()).isEqualTo(2);
        }
        for (String suffix : List.of("/events?pageSize=101", "/runs?status=VALID", "/instances?eventId=x", "/overview?status=FAILED", "/events?from=2026-12-24T18:00:00Z")) {
            JsonNode invalid = json.readTree(http.getForObject(root().replace("strategy-templates", "strategy-runtime/queries") + suffix, String.class));
            assertThat(invalid.path("code").asInt()).as(suffix).isNotZero();
        }
        List<Map<String, Object>> plan = sql.queryForList("EXPLAIN SELECT id,event_type,status,logical_time FROM research_strategy_event WHERE instance_id=? ORDER BY created_at DESC,id DESC LIMIT 20", first.id());
        assertThat(plan.get(0).get("key")).isEqualTo("idx_strategy_event_history");
        Files.writeString(directory.resolve("original-query-explain.json"), json.writeValueAsString(plan));
    }

    /** Chrome uses the real query/controller/SQL through the existing Gateway, with fixture environment identities only. */
    @Test
    void originalRuntimeBrowserReadsBothModesCompositeFailuresAndControlsThroughGateway() throws Exception {
        JsonNode complete = runtimePublication("browser-original-complete");
        JsonNode staged = executableStages("browser-original-stage", Map.of("SELECTION", Map.of("universe", List.of("000001.SZ"), "include-suspended", true)));
        JsonNode composite = executableComplete("browser-original-composite", "template-composite", Map.of("children", List.of(
            Map.of("strategy-code", "browser-original-complete", "version", "1.0.0", "budget-weight", "1"))));
        List<String> ids = new ArrayList<>();
        for (JsonNode published : List.of(complete, staged, composite)) {
            com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published,
                "browser-original-" + ids.size(), ids.isEmpty() ? "HISTORICAL_BACKTEST" : "INDEPENDENT_PORTFOLIO");
            com.exchange.platform.research.api.response.StrategyEventView event = runtime().trigger(instance.id(), "DECISION",
                java.time.LocalDateTime.parse("2026-12-24T18:00:00"), ids.isEmpty() ? "HISTORICAL" : "MANUAL");
            runtime().execute(event.id());
            ids.add(sql.queryForObject("SELECT id FROM research_strategy_decision WHERE event_id=?", String.class, event.id()));
        }
        com.exchange.platform.research.api.response.StrategyInstanceView failedInstance = runtimeInstance(complete, "browser-original-failed", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView failedEvent = runtime().manual(failedInstance.id(), "DECISION");
        sql.update("UPDATE runtime_environment_fixture SET ready=false WHERE object_id='browser-original-failed'");
        runtime().execute(failedEvent.id());
        String failedRun = sql.queryForObject("SELECT id FROM research_strategy_run WHERE event_id=?", String.class, failedEvent.id());
        runOriginalBrowser(Map.of(
                "STRATEGY_ORIGINAL_IDS", String.join(",", ids),
                "STRATEGY_FAILED_RUN", failedRun,
                "STRATEGY_FAILED_EVENT", failedEvent.id(),
                "STRATEGY_CONTROL_INSTANCE", failedInstance.id()), "original");
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_instance WHERE id=?",
                String.class, failedInstance.id())).isEqualTo("STOPPED");
    }

    /** 两种真实原读场景共用既有Gateway和Chrome装配，未增加替代查询服务。 */
    private void runOriginalBrowser(Map<String, String> originalIds, String prefix) throws Exception {
        int gatewayPort = freePort();
        int frontendPort = freePort();
        ProcessBuilder gatewayBuilder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(), "-jar",
            Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize().toString(),
            "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
            "--spring.cloud.gateway.globalcors.cors-configurations.[/**].allowedOrigins[0]=http://127.0.0.1:" + frontendPort,
            "--logging.level.root=ERROR");
        gatewayBuilder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + researchPort);
        Process gateway = gatewayBuilder.redirectErrorStream(true).redirectOutput(directory.resolve(prefix + "-gateway.log").toFile()).start();
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class).getStatusCode().is2xxSuccessful());
            ProcessBuilder browserBuilder = new ProcessBuilder("node", "--test", "tests/strategy-runtime.browser.cjs")
                .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browserBuilder.environment().put("STRATEGY_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browserBuilder.environment().put("STRATEGY_FRONTEND_PORT", Integer.toString(frontendPort));
            browserBuilder.environment().putAll(originalIds);
            Process browser = browserBuilder.redirectErrorStream(true).redirectOutput(directory.resolve(prefix + "-browser.log").toFile()).start();
            processes.add(browser);
            assertThat(browser.waitFor(100, TimeUnit.SECONDS)).as("Chrome original query finishes within 100s").isTrue();
            assertThat(browser.exitValue()).as(Files.readString(directory.resolve(prefix + "-browser.log"))).isZero();
        } finally {
            stop(gateway);
        }
    }

    /** Shared HTTP assertion never treats an error envelope as an empty original. */
    private JsonNode originalGet(String suffix) throws Exception {
        JsonNode response = json.readTree(http.getForObject(root().replace("strategy-templates", "strategy-runtime/queries") + suffix, String.class));
        assertThat(response.path("code").asInt()).as(response.toString()).isZero();
        return response.path("data");
    }

    /** Creates the same real G1 publication for durable event tests. */
    private JsonNode runtimePublication(String code) throws Exception {
        seedRunnerInputs();
        registerExecutableTemplates();
        writeRunnerCoverage(null);
        return executableComplete(code, "template-complete", Map.of("universe", List.of("000001.SZ"), "target-exposure", "0.5"));
    }

    /** Environment SQL facts are explicit fixture inputs, never accepted from the product HTTP client. */
    private com.exchange.platform.research.api.response.StrategyInstanceView runtimeInstance(JsonNode published, String object, String environment) {
        return runtimeInstance(published, object, environment, "2026-12-24");
    }

    /** Historical fixture initialization starts at an explicit logical date, independently from server wall time. */
    private com.exchange.platform.research.api.response.StrategyInstanceView runtimeInstance(JsonNode published, String object, String environment, String date) {
        ObjectNode state = runnerCashState().put("executionObjectId", object).put("asOf", date + "T18:00:00");
        if (!"INDEPENDENT_PORTFOLIO".equals(environment)) {
            state.put("availableAmount", "1000");
        }
        sql.update("INSERT INTO runtime_environment_fixture VALUES(?,?,?,?,?,?,true,true)", object, environment,
            "environment-attempt-" + object, published.path("id").asText(), date + " 18:01:00", state.toString());
        com.exchange.platform.research.service.StrategyRuntimeService runtime = runtime();
        com.exchange.platform.research.api.response.StrategyInstanceView stopped = runtime.create(
            new com.exchange.platform.research.api.request.StrategyInstanceCreateRequest(published.path("strategyId").asText(), "1.0.0", environment,
                object, "environment-attempt-" + object, json.valueToTree(Map.of("DECISION", "18:00:00", "EXIT_RISK", "18:00:00"))));
        // Fixture event dates stay explicit across calendar days; production nonhistorical clocks are not weakened.
        sql.update("UPDATE research_strategy_instance SET created_at=? WHERE id=?", date + " 00:00:00", stopped.id());
        return runtime.control(stopped.id(), stopped.revision(), true);
    }

    /** Resolves the production runtime service; no fake worker/Runner/decision store is used. */
    private com.exchange.platform.research.service.StrategyRuntimeService runtime() {
        return research.getBean(com.exchange.platform.research.service.StrategyRuntimeService.class);
    }

    /** Reads original database JSON without any version/data/Runner re-evaluation. */
    private JsonNode storedJson(String query, String id) throws Exception {
        return json.readTree(sql.queryForObject(query, String.class, id));
    }

    /** Two workers and two transport sources produce one original decision and one retained exact plan. */
    @Test
    void runtimeAtomicOriginalDecisionAndConcurrentLogicalIdentity() throws Exception {
        JsonNode published = runtimePublication("runtime-atomic");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "atomic-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        assertThat(runtime().trigger(instance.id(), "DECISION", event.logicalTime(), "SCHEDULED").id()).isEqualTo(event.id());
        java.util.concurrent.ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Future<?> first = workers.submit(() -> runtime().execute(event.id()));
            java.util.concurrent.Future<?> second = workers.submit(() -> runtime().execute(event.id()));
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            workers.shutdownNow();
        }
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_event WHERE id=?", String.class, event.id()))
            .as(sql.queryForList("SELECT diagnostic_json FROM research_strategy_run WHERE event_id=?", event.id()).toString()).isEqualTo("SUCCEEDED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_run WHERE event_id=?", Integer.class, event.id())).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isEqualTo(1);
        JsonNode result = storedJson("SELECT result_json FROM research_strategy_decision WHERE event_id=?", event.id());
        JsonNode plan = storedJson("SELECT plan_json FROM research_strategy_run WHERE event_id=?", event.id());
        assertThat(result.path("status").asText()).as(result.toString()).isEqualTo("VALID");
        assertThat(new java.math.BigDecimal(result.path("configuration").path("weights").path("000001.SZ").asText())).isEqualByComparingTo("0.5");
        assertThat(result.path("planHash")).isEqualTo(plan.path("planHash"));
        assertThat(plan.at("/versions/" + published.path("id").asText() + "/snapshot")).isEqualTo(published.path("snapshot"));
        assertThat(plan.at("/event/attemptId").asText()).isEqualTo(instance.environmentAttemptId());
        assertThat(result.path("state")).isEqualTo(storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id()));
        runtime().execute(event.id());
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isEqualTo(1);
    }

    /** Stop/cancel/activation/environment/token changes all reject a genuine computed but late HTTP result. */
    @Test
    void runtimeLateResultFencesStopCancelActivationStateAndToken() throws Exception {
        JsonNode published = runtimePublication("runtime-late");
        for (String fault : List.of("stop", "cancel", "activation", "environment", "token", "coverage")) {
            com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "late-" + fault, "INDEPENDENT_PORTFOLIO");
            com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
            java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
            holdRunner();
            try {
                java.util.concurrent.Future<?> active = worker.submit(() -> runtime().execute(event.id()));
                waitFor(() -> Files.exists(directory.resolve("runner-entered")));
                if ("stop".equals(fault)) {
                    runtime().control(instance.id(), instance.revision(), false);
                } else if ("cancel".equals(fault)) {
                    runtime().cancel(event.id());
                } else if ("activation".equals(fault)) {
                    com.exchange.platform.research.service.StrategyIdentityService identities = research.getBean(
                        com.exchange.platform.research.service.StrategyIdentityService.class);
                    identities.setActive(instance.strategyId(), false);
                    identities.setActive(instance.strategyId(), true);
                } else if ("environment".equals(fault)) {
                    sql.update("UPDATE runtime_environment_fixture SET state_json=JSON_SET(state_json,'$.revision',1) WHERE object_id=?", instance.executionObjectId());
                } else if ("coverage".equals(fault)) {
                    Files.writeString(directory.resolve("runner-coverage.json"), "[]");
                } else {
                    sql.update("UPDATE research_strategy_run SET lease_token='replaced-token' WHERE event_id=?", event.id());
                }
                Files.writeString(directory.resolve("runner-release"), "release");
                active.get(30, TimeUnit.SECONDS);
                assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).as(fault).isZero();
                assertThat(storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id()).isEmpty()).isTrue();
                assertThat(storedJson("SELECT result_json FROM research_strategy_run WHERE event_id=?", event.id()).path("status").asText()).isEqualTo("VALID");
                assertThat(sql.queryForObject("SELECT status FROM research_strategy_run WHERE event_id=?", String.class, event.id()))
                    .isEqualTo(Set.of("stop", "cancel").contains(fault) ? "CANCELLED" : "FAILED");
            } finally {
                Files.writeString(directory.resolve("runner-release"), "release");
                worker.shutdownNow();
                Files.writeString(directory.resolve("control.json"), "{}");
                writeRunnerCoverage(null);
            }
        }
    }

    /** Lease takeover creates a new attempt; the old holder's valid result is preserved but never adopted. */
    @Test
    void runtimeExpiredLeaseIsReclaimedWithNewAttemptAndStableEnvironmentIdentity() throws Exception {
        JsonNode published = runtimePublication("runtime-lease");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "lease-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
        holdRunner();
        try {
            java.util.concurrent.Future<?> old = worker.submit(() -> runtime().execute(event.id()));
            waitFor(() -> Files.exists(directory.resolve("runner-entered")));
            sql.update("UPDATE research_strategy_run SET lease_until=UTC_TIMESTAMP(6)+INTERVAL 8 HOUR-INTERVAL 1 SECOND WHERE event_id=?", event.id());
            Files.writeString(directory.resolve("control.json"), "{}");
            runtime().execute(event.id());
            Files.writeString(directory.resolve("runner-release"), "release");
            old.get(30, TimeUnit.SECONDS);
            assertThat(sql.queryForList("SELECT status FROM research_strategy_run WHERE event_id=? ORDER BY attempt_no", String.class, event.id()))
                .containsExactly("EXPIRED", "SUCCEEDED");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isEqualTo(1);
            assertThat(sql.queryForList("SELECT JSON_UNQUOTE(JSON_EXTRACT(event_json,'$.attemptId')) FROM research_strategy_run WHERE event_id=?",
                String.class, event.id())).containsOnly(instance.environmentAttemptId());
            JsonNode attempts = originalGet("/runs?eventId=" + event.id() + "&status=EXPIRED");
            assertThat(attempts.path("total").asInt()).isEqualTo(1);
            JsonNode expired = originalGet("/runs/" + attempts.path("records").get(0).path("id").asText());
            assertThat(expired.path("result").path("status").asText()).isEqualTo("VALID");
            assertThat(expired.at("/record/decisionId").isNull()).isTrue();
        } finally {
            Files.writeString(directory.resolve("runner-release"), "release");
            worker.shutdownNow();
            Files.writeString(directory.resolve("control.json"), "{}");
        }
    }

    /** Injects SQL failure after decision insertion: decision, run terminal state and instance state all roll back. */
    @Test
    void runtimeSqlFailureRollsBackAndExplicitRetryPreservesOriginalAttempts() throws Exception {
        JsonNode published = runtimePublication("runtime-rollback");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "rollback-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        sql.execute("CREATE TRIGGER runtime_failure_fixture BEFORE UPDATE ON research_strategy_instance FOR EACH ROW BEGIN "
            + "IF JSON_LENGTH(NEW.state_json)>0 AND JSON_LENGTH(OLD.state_json)=0 THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected S commit failure'; END IF; END");
        try {
            runtime().execute(event.id());
        } finally {
            sql.execute("DROP TRIGGER runtime_failure_fixture");
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
        assertThat(storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id()).isEmpty()).isTrue();
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_run WHERE event_id=?", String.class, event.id())).isEqualTo("FAILED");
        assertThat(storedJson("SELECT result_json FROM research_strategy_run WHERE event_id=?", event.id()).path("status").asText()).isEqualTo("VALID");
        runtime().retry(event.id());
        runtime().execute(event.id());
        assertThat(sql.queryForList("SELECT status FROM research_strategy_run WHERE event_id=? ORDER BY attempt_no", String.class, event.id()))
            .containsExactly("FAILED", "SUCCEEDED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isEqualTo(1);
    }

    /** Pending events survive a real research context restart; no process memory is needed to run them. */
    @Test
    void runtimePendingWorkSurvivesResearchRestartAndOriginalReadSurvivesUnavailableCode() throws Exception {
        JsonNode published = runtimePublication("runtime-restart");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "restart-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        research.close();
        startResearch();
        runtime().execute(event.id());
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_event WHERE id=?", String.class, event.id())).isEqualTo("SUCCEEDED");
        JsonNode original = storedJson("SELECT result_json FROM research_strategy_decision WHERE event_id=?", event.id());
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        research.getBean(com.exchange.platform.research.service.StrategyIdentityService.class).setActive(instance.strategyId(), false);
        assertThat(storedJson("SELECT result_json FROM research_strategy_decision WHERE event_id=?", event.id())).isEqualTo(original);
        assertThat(runtime().instance(instance.id()).versionId()).isEqualTo(published.path("id").asText());
    }

    /** Fixed object occupation is unique; stopping cancels pending work and external state injection is rejected. */
    @Test
    void runtimeControlsUniqueOccupationAndStrictHttpInput() throws Exception {
        JsonNode published = runtimePublication("runtime-controls");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "control-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyInstanceView second = runtime().create(
            new com.exchange.platform.research.api.request.StrategyInstanceCreateRequest(instance.strategyId(), instance.version(), instance.environment(),
                instance.executionObjectId(), instance.environmentAttemptId(), instance.arrangement()));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().control(second.id(), 0, true)).hasMessageContaining("已有有效");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        runtime().control(instance.id(), instance.revision(), false);
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_event WHERE id=?", String.class, event.id())).isEqualTo("CANCELLED");
        runtime().control(second.id(), 0, true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().retry(event.id())).isInstanceOf(
            com.exchange.platform.common.core.exception.BusinessException.class);
        String endpoint = root().replace("strategy-templates", "strategy-runtime") + "/instances/" + second.id() + "/events";
        try {
            String response = http.postForObject(endpoint, Map.of("eventType", "DECISION", "investmentState", Map.of("cashWeight", "1")), String.class);
            assertThat(json.readTree(response).path("code").asInt()).isEqualTo(40001);
        } catch (org.springframework.web.client.HttpStatusCodeException rejected) {
            assertThat(json.readTree(rejected.getResponseBodyAsString()).path("code").asInt()).isEqualTo(40001);
        }
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().create(
            new com.exchange.platform.research.api.request.StrategyInstanceCreateRequest(instance.strategyId(), instance.version(), instance.environment(),
                instance.executionObjectId(), "wrong-environment-attempt", instance.arrangement())))
            .isInstanceOf(RuntimeException.class);
    }

    /** Missing environment readiness is retained as a failed attempt; retry produces a fresh successful run. */
    @Test
    void runtimeDataReadinessFailureNeverCreatesAdoptableHalfResult() throws Exception {
        JsonNode published = runtimePublication("runtime-ready");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "ready-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        sql.update("UPDATE runtime_environment_fixture SET ready=false WHERE object_id='ready-object'");
        runtime().execute(event.id());
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_event WHERE id=?", String.class, event.id())).isEqualTo("FAILED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
        assertThat(storedJson("SELECT diagnostic_json FROM research_strategy_run WHERE event_id=?", event.id()).path("message").asText()).contains("未就绪");
        sql.update("UPDATE runtime_environment_fixture SET ready=true WHERE object_id='ready-object'");
        runtime().retry(event.id());
        runtime().execute(event.id());
        assertThat(sql.queryForObject("SELECT attempt_count FROM research_strategy_event WHERE id=?", Integer.class, event.id())).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_event WHERE id=?", String.class, event.id())).isEqualTo("SUCCEEDED");
    }

    /** Scheduler and manual events converge; both event kinds are durable, with a persisted catch-up cursor. */
    @Test
    void runtimeSchedulerSharesManualIdentityAndSkipsHistoricalClock() throws Exception {
        JsonNode published = runtimePublication("runtime-scheduler");
        com.exchange.platform.research.api.response.StrategyInstanceView live = runtimeInstance(published, "schedule-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyInstanceView historical = runtimeInstance(published, "history-object", "HISTORICAL_BACKTEST");
        com.exchange.platform.research.api.response.StrategyEventView manual = runtime().manual(live.id(), "DECISION");
        runtime().tick();
        runtime().tick();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_event WHERE instance_id=?", Integer.class, live.id())).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_event WHERE instance_id=?", Integer.class, historical.id())).isZero();
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_event WHERE id=?", String.class, manual.id())).isEqualTo("SUCCEEDED");
        assertThat(sql.queryForObject("SELECT schedule_date FROM research_strategy_instance WHERE id=?", java.time.LocalDate.class, live.id()))
            .isEqualTo(java.time.LocalDate.of(2026, 12, 25));
        com.exchange.platform.research.api.response.StrategyEventView historic = runtime().trigger(historical.id(), "DECISION",
            java.time.LocalDateTime.parse("2026-12-24T18:00:00"), "HISTORICAL");
        runtime().execute(historic.id());
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_event WHERE id=?", String.class, historic.id())).isEqualTo("SUCCEEDED");
    }

    /** Transport fixture never alters computation; each held result was produced by the real Python core. */
    @Test
    void runtimeSameDayRestartSkipsStoppedIntervalAndRetainsLaterSchedule() throws Exception {
        JsonNode publication = runtimePublication("runtime-restart");
        String object = "same-day-restart";
        ObjectNode state = runnerCashState().put("executionObjectId", object)
                .put("asOf", "2026-12-24T09:00:00");
        sql.update("INSERT INTO runtime_environment_fixture VALUES(?,?,?,?,?,?,true,true)",
                object, "INDEPENDENT_PORTFOLIO", "restart-attempt", publication.path("id").asText(),
                "2026-12-24 10:00:00", state.toString());
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtime().create(
                new com.exchange.platform.research.api.request.StrategyInstanceCreateRequest(
                        publication.path("strategyId").asText(), "1.0.0", "INDEPENDENT_PORTFOLIO",
                        object, "restart-attempt",
                        json.valueToTree(Map.of("DECISION", "14:00:00", "EXIT_RISK", "18:00:00"))));
        sql.update("UPDATE research_strategy_instance SET created_at='2026-12-24 00:00:00' WHERE id=?", instance.id());
        instance = runtime().control(instance.id(), instance.revision(), true);
        instance = runtime().control(instance.id(), instance.revision(), false);
        sql.update("UPDATE runtime_environment_fixture SET logical_time='2026-12-24 15:00:00' WHERE object_id=?", object);
        instance = runtime().control(instance.id(), instance.revision(), true);
        // Service restart must read the persisted boundary rather than an in-memory flag.
        research.close();
        startResearch();
        runtime().tick();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_event WHERE instance_id=?",
                Integer.class, instance.id())).isZero();
        assertThat(sql.queryForObject("SELECT schedule_not_before FROM research_strategy_instance WHERE id=?",
                java.time.LocalDateTime.class, instance.id()))
                .isEqualTo(java.time.LocalDateTime.parse("2026-12-24T15:00:00"));
        sql.update("UPDATE runtime_environment_fixture SET logical_time='2026-12-24 18:01:00' WHERE object_id=?", object);
        runtime().tick();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_event WHERE instance_id=? AND event_type='DECISION'",
                Integer.class, instance.id())).isZero();
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_event WHERE instance_id=? AND event_type='EXIT_RISK'",
                String.class, instance.id())).isEqualTo("SUCCEEDED");
    }

    /** Transport fixture never alters computation; each held result was produced by the real Python core. */
    private void holdRunner() throws Exception {
        Files.deleteIfExists(directory.resolve("runner-entered"));
        Files.deleteIfExists(directory.resolve("runner-release"));
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"hold-runner-result\"}");
    }

    /** Ordinary/risk cadence are independent; manual HTTP cannot bypass a historical task's clock. */
    @Test
    void runtimeFixedCadenceUsesHistoricalTradingDaysAndSeparatesRisk() throws Exception {
        seedRunnerInputs();
        registerExecutableTemplates();
        writeRunnerCoverage(null);
        JsonNode created = createActiveStrategy( Map.of("code", "runtime-period", "name", "runtime-period", "styleTags", List.of(), "draft", Map.of(
            "mode", "COMPLETE", "template", Map.of("templateCode", "template-complete", "version", "2.0.1", "values",
                Map.of("universe", List.of("000001.SZ"), "target-exposure", "0.5")),
            "events", Map.of("DECISION", Map.of("unit", "TRADING_DAY", "interval", 2),
                "EXIT_RISK", Map.of("unit", "TRADING_DAY", "interval", 1)))));
        JsonNode published = release(created.path("data").path("id").asText(), "1.0.0", 0).path("data");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "period-object", "HISTORICAL_BACKTEST", "2026-12-23");
        com.exchange.platform.research.api.response.StrategyEventView first = runtime().trigger(instance.id(), "DECISION",
            java.time.LocalDateTime.parse("2026-12-23T18:00:00"), "HISTORICAL");
        runtime().execute(first.id());
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_event WHERE id=?", String.class, first.id())).isEqualTo("SUCCEEDED");
        sql.update("UPDATE runtime_environment_fixture SET logical_time='2026-12-24 18:01:00',state_json=JSON_SET(state_json,'$.asOf','2026-12-24T18:00:00','$.revision',1) WHERE object_id='period-object'");
        com.exchange.platform.research.api.response.StrategyEventView next = runtime().trigger(instance.id(), "DECISION",
            java.time.LocalDateTime.parse("2026-12-24T18:00:00"), "HISTORICAL");
        runtime().execute(next.id());
        JsonNode held = storedJson("SELECT result_json FROM research_strategy_decision WHERE event_id=?", next.id());
        assertThat(held.path("status").asText()).isEqualTo("HOLD");
        assertThat(held.path("configuration").isNull()).isTrue();
        assertThat(held.at("/evidence/calculation/eventDue").asBoolean(true)).isFalse();
        String heldId = sql.queryForObject("SELECT id FROM research_strategy_decision WHERE event_id=?", String.class, next.id());
        assertThat(originalGet("/decisions/" + heldId).path("result")).isEqualTo(held);
        com.exchange.platform.research.api.response.StrategyEventView risk = runtime().trigger(instance.id(), "EXIT_RISK",
            java.time.LocalDateTime.parse("2026-12-24T18:00:00"), "HISTORICAL");
        runtime().execute(risk.id());
        assertThat(storedJson("SELECT result_json FROM research_strategy_decision WHERE event_id=?", risk.id()).path("configuration").isObject()).isTrue();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().manual(instance.id(), "DECISION")).hasMessageContaining("受信任务");
        sql.update("INSERT INTO md_market_trade_cal VALUES('2026-12-25',1,'2026-12-24'),('2026-12-26',0,'2026-12-25')");
        sql.update("UPDATE runtime_environment_fixture SET logical_time='2026-12-26 18:01:00' WHERE object_id='period-object'");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().trigger(instance.id(), "DECISION",
            java.time.LocalDateTime.parse("2026-12-26T18:00:00"), "HISTORICAL")).hasMessageContaining("开市日");
    }

    /** NO_DECISION/null is never confused with a valid explicit all-cash configuration. */
    @Test
    void runtimeUnknownAndExplicitCashKeepOriginalSemantics() throws Exception {
        seedRunnerInputs();
        registerExecutableTemplates();
        JsonNode unknown = executableStages("runtime-unknown", Map.of("SELECTION", Map.of("include-suspended", true,
            "ranking", Map.of("metric-code", "A", "direction", "DESC"))));
        writeRunnerCoverage(unknown.at("/snapshot/metrics/A/binding"));
        sql.update("DELETE FROM type_exchange_data.price_stock WHERE full_symbol='000301.SZ'");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(unknown, "unknown-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        runtime().execute(event.id());
        JsonNode original = storedJson("SELECT result_json FROM research_strategy_decision WHERE event_id=?", event.id());
        assertThat(original.path("status").asText()).isEqualTo("NO_DECISION");
        assertThat(original.path("configuration").isNull()).isTrue();
        String unknownId = sql.queryForObject("SELECT id FROM research_strategy_decision WHERE event_id=?", String.class, event.id());
        assertThat(originalGet("/decisions/" + unknownId).path("result")).isEqualTo(original);
        assertThat(storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id()).isEmpty()).isTrue();
        JsonNode cash = executableComplete("runtime-cash", "template-complete", Map.of("universe", List.of("000001.SZ"), "target-exposure", "0"));
        com.exchange.platform.research.api.response.StrategyInstanceView cashInstance = runtimeInstance(cash, "cash-object", "DAILY_ACCOUNT");
        com.exchange.platform.research.api.response.StrategyEventView cashEvent = runtime().manual(cashInstance.id(), "DECISION");
        runtime().execute(cashEvent.id());
        JsonNode cashResult = storedJson("SELECT result_json FROM research_strategy_decision WHERE event_id=?", cashEvent.id());
        assertThat(cashResult.path("status").asText()).isEqualTo("HOLD");
        assertThat(cashResult.at("/configuration/allCash").asBoolean()).isTrue();
        String cashId = sql.queryForObject("SELECT id FROM research_strategy_decision WHERE event_id=?", String.class, cashEvent.id());
        assertThat(originalGet("/decisions/" + cashId).path("result")).isEqualTo(cashResult);
        for (JsonNode weight : cashResult.at("/configuration/weights")) {
            assertThat(new java.math.BigDecimal(weight.asText())).isEqualByComparingTo("0");
        }
        assertThat(cashResult.path("state").path("identity").path("environment").asText()).isEqualTo("DAILY_ACCOUNT");
    }

    /** Independent instances, composite child paths and two historical attempts never share Runner state. */
    @Test
    void runtimeCompositeAndHistoricalAttemptsHaveIndependentPersistedState() throws Exception {
        JsonNode child = runtimePublication("runtime-child");
        JsonNode parent = executableComplete("runtime-parent", "template-composite", Map.of("children", List.of(
            Map.of("strategy-code", "runtime-child", "version", "1.0.0", "budget-weight", "1"))));
        for (String object : List.of("attempt-a", "attempt-b")) {
            com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(parent, object, "HISTORICAL_BACKTEST");
            com.exchange.platform.research.api.response.StrategyEventView event = runtime().trigger(instance.id(), "DECISION",
                java.time.LocalDateTime.parse("2026-12-24T18:00:00"), "HISTORICAL");
            runtime().execute(event.id());
            JsonNode state = storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id());
            assertThat(state.at("/identity/attemptId").asText()).isEqualTo("environment-attempt-" + object);
            assertThat(state.path("nodes").size()).isEqualTo(2);
            assertThat(state.path("nodes").has("root/" + child.path("id").asText())).isTrue();
        }
    }

    /** A real Python FAILED response remains a failed attempt with no decision or advanced Runner state. */
    @Test
    void runtimeFailedRunnerResultIsRetainedWithoutDecision() throws Exception {
        JsonNode published = runtimePublication("runtime-failed-output");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "failed-output-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        sql.update("UPDATE runtime_environment_fixture SET state_json=JSON_SET(state_json,'$.cashWeight','0.8') WHERE object_id='failed-output-object'");
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status()).isEqualTo("FAILED");
        JsonNode result = storedJson("SELECT result_json FROM research_strategy_run WHERE event_id=?", event.id());
        assertThat(result.path("status").asText()).isEqualTo("FAILED");
        assertThat(result.path("configuration").isNull()).isTrue();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
        assertThat(storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id()).isEmpty()).isTrue();
        sql.update("UPDATE runtime_environment_fixture SET state_json=JSON_SET(state_json,'$.cashWeight','1') WHERE object_id='failed-output-object'");
        runtime().retry(event.id());
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status()).isEqualTo("SUCCEEDED");
        assertThat(sql.queryForList("SELECT status FROM research_strategy_run WHERE event_id=? ORDER BY attempt_no", String.class, event.id()))
            .containsExactly("FAILED", "SUCCEEDED");
    }

    /** A lease valid on entry may expire while waiting for the environment lock; the final gate must recheck it. */
    @Test
    void runtimeLeaseExpiringDuringEnvironmentLockWaitCannotCommit() throws Exception {
        JsonNode published = runtimePublication("runtime-blocked-lease");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "blocked-lease-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
        holdRunner();
        try (java.sql.Connection environment = DriverManager.getConnection(jdbcUrl(), "root", "")) {
            java.util.concurrent.Future<?> active = worker.submit(() -> runtime().execute(event.id()));
            waitFor(() -> Files.exists(directory.resolve("runner-entered")));
            environment.setAutoCommit(false);
            try (java.sql.Statement lock = environment.createStatement()) {
                lock.executeQuery("SELECT object_id FROM runtime_environment_fixture WHERE object_id='blocked-lease-object' FOR UPDATE").close();
            }
            sql.update("UPDATE research_strategy_run SET lease_until=UTC_TIMESTAMP(6)+INTERVAL 8 HOUR+INTERVAL 2 SECOND WHERE event_id=?", event.id());
            Files.writeString(directory.resolve("runner-release"), "release");
            waitFor(() -> sql.queryForObject("SELECT COUNT(*) FROM performance_schema.data_lock_waits w JOIN performance_schema.data_locks l "
                + "ON l.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID WHERE l.OBJECT_NAME='runtime_environment_fixture'", Integer.class) > 0);
            waitFor(() -> sql.queryForObject("SELECT lease_until<=UTC_TIMESTAMP(6)+INTERVAL 8 HOUR FROM research_strategy_run WHERE event_id=?", Boolean.class, event.id()));
            environment.commit();
            active.get(30, TimeUnit.SECONDS);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
            assertThat(sql.queryForObject("SELECT status FROM research_strategy_run WHERE event_id=?", String.class, event.id())).isEqualTo("EXPIRED");
            assertThat(storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id()).isEmpty()).isTrue();
        } finally {
            Files.writeString(directory.resolve("runner-release"), "release");
            Files.writeString(directory.resolve("control.json"), "{}");
            worker.shutdownNow();
        }
    }

    /** Oversized evidence is a terminal recorded failure, rather than a failure-recorder loop after lease expiry. */
    @Test
    void runtimeOversizedResponseRecordsFailureAndCanRetryWithoutHalfResult() throws Exception {
        JsonNode published = runtimePublication("runtime-oversized");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = runtimeInstance(published, "oversized-object", "INDEPENDENT_PORTFOLIO");
        com.exchange.platform.research.api.response.StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"oversized-runner-result\"}");
        try {
            runtime().execute(event.id());
        } finally {
            Files.writeString(directory.resolve("control.json"), "{}");
        }
        assertThat(runtime().event(event.id()).status()).isEqualTo("FAILED");
        assertThat(sql.queryForObject("SELECT status FROM research_strategy_run WHERE event_id=?", String.class, event.id())).isEqualTo("FAILED");
        assertThat(storedJson("SELECT diagnostic_json FROM research_strategy_run WHERE event_id=?", event.id()).path("resultOmitted").asBoolean()).isTrue();
        assertThat(sql.queryForObject("SELECT result_json FROM research_strategy_run WHERE event_id=?", String.class, event.id())).isNull();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
        assertThat(storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id()).isEmpty()).isTrue();
        runtime().retry(event.id());
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status()).isEqualTo("SUCCEEDED");
    }

    /** 取得真实H历史执行入口；不替换业务服务。 */
    private com.exchange.platform.research.service.HistoricalInvestmentService history() {
        return research.getBean(
                com.exchange.platform.research.service.HistoricalInvestmentService.class);
    }

    /** 取得真实H账户及资金事务边界。 */
    private com.exchange.platform.research.service.AccountService accounts() {
        return research.getBean(com.exchange.platform.research.service.AccountService.class);
    }

    /** 夹具仅驱动明确上海历史时点。 */
    private com.exchange.platform.research.service.AccountService.HistoricalContext hc(
            String task, String attempt, String time) {
        return new com.exchange.platform.research.service.AccountService.HistoricalContext(
                task, attempt, java.time.OffsetDateTime.parse(time + "+08:00"));
    }

    /** 发布真实固定策略，种入显式隔离价格和日历。 */
    private JsonNode hPublication(String code, String exposure, List<String> universe)
            throws Exception {
        seedRunnerInputs();
        registerExecutableTemplates();
        writeRunnerCoverage(null);
        sql.execute(
                "CREATE TABLE IF NOT EXISTS type_exchange_data.h_price(full_symbol"
                        + " VARCHAR(32),trade_date DATE,close DECIMAL(28,18),pre_close"
                        + " DECIMAL(28,18))");
        sql.update("DELETE FROM type_exchange_data.h_price");
        for (java.time.LocalDate d = java.time.LocalDate.parse("2026-12-01");
                !d.isAfter(java.time.LocalDate.parse("2026-12-24"));
                d = d.plusDays(1)) {
            if (d.getDayOfWeek().getValue() > 5) {
                continue;
            }
            for (String asset : List.of("000001.SZ", "000002.SZ")) {
                sql.update("INSERT INTO type_exchange_data.h_price VALUES(?,?,10,10)", asset, d);
            }
        }
        seedExtraRunnerMetric(
                "DS_STOCK_DAILY_PRICE",
                "STOCK",
                "h_price",
                "MARKET",
                "H_PRICE",
                "close",
                "CNY",
                "PRICE");
        sql.update(
                "UPDATE data_type_version SET"
                    + " field_schema_content=JSON_ARRAY_APPEND(field_schema_content,'$',JSON_OBJECT('fieldCode','pre_close','fieldType','DECIMAL'))"
                    + " WHERE data_type_code='DS_STOCK_DAILY_PRICE'");
        sql.update(
                "INSERT INTO"
                    + " storage_column_mapping(storage_mapping_code,data_type_field_code,physical_column_name,created_at,updated_at)"
                    + " VALUES('DS_STOCK_DAILY_PRICE','pre_close','pre_close',NOW(),NOW())");
        return executableComplete(
                code,
                "template-complete",
                Map.of("universe", universe, "target-exposure", exposure));
    }

    /** 由生产H初始化精确task/attempt的历史账户。 */
    private String hAccount(String task, String attempt, String cash) {
        return accounts()
                .initializeHistorical(
                        hc(task, attempt, "2026-12-23T09:14:00"),
                        new com.exchange.platform.research.api.request.AccountCreateRequest(
                                "create-" + task + "-" + attempt,
                                "H-" + task + "-" + attempt,
                                "history",
                                null,
                                cash,
                                null))
                .id();
    }

    /** 固定发布版本及两个事件安排，交给生产绑定适配。 */
    private com.exchange.platform.research.api.response.StrategyInstanceView hBind(
            JsonNode p, String id, String task, String attempt) {
        return history()
                .bind(
                        hc(task, attempt, "2026-12-23T09:14:00"),
                        id,
                        p.path("strategyId").asText(),
                        "1.0.0",
                        json.valueToTree(Map.of("DECISION", "09:14:00", "EXIT_RISK", "09:14:00")));
    }

    /** 真实Runner及S原子提交成功后取得原决策身份。 */
    private String hDecision(String instance, String time) {
        com.exchange.platform.research.api.response.StrategyEventView event =
                runtime()
                        .trigger(
                                instance,
                                "DECISION",
                                java.time.LocalDateTime.parse(time),
                                "HISTORICAL");
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status())
                .as("actual original S decision " + event.id())
                .isEqualTo("SUCCEEDED");
        return sql.queryForObject(
                "SELECT id FROM research_strategy_decision WHERE event_id=?",
                String.class,
                event.id());
    }

    /**
     * Real H/S/SQL/Python loop and first production feedback; a fixture driver supplies clock only.
     */
    @Test
    void historicalHRealBindingSizingTradesFeedbackAndNextActualState() throws Exception {
        JsonNode p = hPublication("h-real", "0.8", List.of("000001.SZ", "000002.SZ"));
        String id = hAccount("real", "one", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView i =
                hBind(p, id, "real", "one");
        String decision = hDecision(i.id(), "2026-12-23T09:14:00");
        assertThat(originalGet("/decisions/" + decision + "/feedback").path("status").asText())
                .isEqualTo("AWAITING_FEEDBACK");
        com.exchange.platform.research.service.AccountService.HistoricalContext before =
                hc("real", "one", "2026-12-23T09:14:00");
        JsonNode adopted = history().adopt(before, id, decision);
        assertThat(adopted.path("executionStatus").asText()).isEqualTo("PENDING_WINDOW");
        assertThat(history().adopt(before, id, decision)).isEqualTo(adopted);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class))
                .isZero();
        com.exchange.platform.research.service.AccountService.HistoricalContext cut =
                hc("real", "one", "2026-12-23T09:15:00");
        history().advance(cut, id);
        JsonNode first = history().execution(cut, id, adopted.path("id").asText());
        assertThat(first.path("executionStatus").asText()).isEqualTo("COMPLETED");
        String originalOrder = first.at("/result/orders/0/orderId").asText();
        assertThat(
                        history()
                                .originalOrder(cut, id, originalOrder)
                                .at("/result/result/positionAfter")
                                .asText())
                .startsWith("40");
        assertThat(accounts().historical(cut, id).cash()).isEqualTo("200.00");
        assertThat(
                        sql.queryForObject(
                                "SELECT COUNT(*) FROM research_account_order WHERE status='FILLED'",
                                Integer.class))
                .isEqualTo(2);
        assertThat(
                        originalGet("/decisions/" + decision + "/feedback")
                                .at("/records/0/executionStatus")
                                .asText())
                .isEqualTo("COMPLETED");
        // Price drift forces a sale of stock 1 and a purchase of stock 2; proceeds must be posted
        // before the purchase.
        sql.update(
                "UPDATE type_exchange_data.h_price SET close=20 WHERE full_symbol='000001.SZ' AND"
                        + " trade_date='2026-12-23'");
        com.exchange.platform.research.service.AccountService.HistoricalContext next =
                hc("real", "one", "2026-12-24T09:14:00");
        history().advance(next, id);
        String second = hDecision(i.id(), "2026-12-24T09:14:00");
        JsonNode actual =
                storedJson(
                        "SELECT investment_state_json FROM research_strategy_run WHERE id=(SELECT"
                                + " run_id FROM research_strategy_decision WHERE id=?)",
                        second);
        assertThat(actual.at("/holdings/000001.SZ/quantity").asText()).startsWith("40");
        assertThat(actual.at("/holdings/000001.SZ/holdingDays").asInt()).isEqualTo(1);
        JsonNode secondAdopted = history().adopt(next, id, second);
        com.exchange.platform.research.service.AccountService.HistoricalContext nextCut =
                hc("real", "one", "2026-12-24T09:15:00");
        history().advance(nextCut, id);
        JsonNode finalResult = history().execution(nextCut, id, secondAdopted.path("id").asText());
        assertThat(finalResult.at("/plan/sizing/lines/0/side").asText()).isEqualTo("SELL");
        assertThat(finalResult.at("/plan/sizing/lines/1/side").asText()).isEqualTo("BUY");
        assertThat(finalResult.path("executionStatus").asText()).isEqualTo("COMPLETED");
        assertThat(
                        sql.queryForObject(
                                "SELECT cash FROM research_account WHERE id=?",
                                java.math.BigDecimal.class,
                                id))
                .isEqualByComparingTo("280");
        long fills = sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Long.class);
        history().advance(nextCut, id);
        history().adopt(nextCut, id, second);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Long.class))
                .isEqualTo(fills);
        // Original S target remains untouched despite rounding and real H state.
        assertThat(
                        originalGet("/decisions/" + second)
                                .at("/result/configuration/exposure")
                                .asText())
                .isEqualTo("0.800000000000000000");
    }

    /** Exact task/attempt, immutable version, uniqueness, and ordinary HTTP daily exclusions. */
    @Test
    void historicalHIsolationFixedBindingConcurrentAdoptionAndDailyGuards() throws Exception {
        JsonNode p = hPublication("h-isolation", "0.5", List.of("000001.SZ"));
        String id = hAccount("isolation", "one", "1000.00"),
                other = hAccount("isolation", "two", "1000.00");
        java.util.concurrent.ExecutorService workers = Executors.newFixedThreadPool(2);
        List<
                        java.util.concurrent.Future<
                                com.exchange.platform.research.api.response.StrategyInstanceView>>
                futures = new ArrayList<>();
        for (int n = 0; n < 2; n++) {
            futures.add(workers.submit(() -> hBind(p, id, "isolation", "one")));
        }
        int succeeded = 0;
        for (java.util.concurrent.Future<
                        com.exchange.platform.research.api.response.StrategyInstanceView>
                future : futures) {
            try {
                future.get(30, TimeUnit.SECONDS);
                succeeded++;
            } catch (java.util.concurrent.ExecutionException expected) {
            }
        }
        workers.shutdownNow();
        assertThat(succeeded).isGreaterThanOrEqualTo(1);
        assertThat(
                        sql.queryForObject(
                                "SELECT COUNT(*) FROM research_strategy_instance WHERE"
                                        + " execution_object_id=?",
                                Integer.class,
                                id))
                .isEqualTo(1);
        com.exchange.platform.research.api.response.StrategyInstanceView i =
                hBind(p, id, "isolation", "one");
        com.exchange.platform.research.api.response.StrategyInstanceView otherInstance =
                hBind(p, other, "isolation", "two");
        String d = hDecision(i.id(), "2026-12-23T09:14:00");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () ->
                                history()
                                        .adopt(
                                                hc("isolation", "two", "2026-12-23T09:14:00"),
                                                other,
                                                d))
                .hasMessageContaining("不匹配");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> accounts().get(id))
                .isInstanceOf(RuntimeException.class);
        assertThat(accounts().page(1, 100).total()).isZero();
        com.exchange.platform.research.api.response.AccountView daily =
                accounts()
                        .create(
                                new com.exchange.platform.research.api.request.AccountCreateRequest(
                                        "daily", "DAILY", "daily", null, "100.00", null));
        assertThat(accounts().page(1, 100).total()).isEqualTo(1);
        com.exchange.platform.research.service.AccountOrderService orderService =
                research.getBean(com.exchange.platform.research.service.AccountOrderService.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () ->
                                orderService.preview(
                                        id,
                                        new com.exchange.platform.research.api.request
                                                .AccountOrderRequest(
                                                "illegal", "000001.SZ", "BUY", "1", 0L)))
                .isInstanceOf(RuntimeException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () ->
                                accounts()
                                        .cashFlow(
                                                id,
                                                new com.exchange.platform.research.api.request
                                                        .AccountCashFlowRequest(
                                                        "illegal", "DEPOSIT", "1.00", "test")))
                .isInstanceOf(RuntimeException.class);
        JsonNode otherVersion =
                executableComplete(
                        "h-other", "template-complete", Map.of("universe", List.of("000001.SZ")));
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () ->
                                history()
                                        .bind(
                                                hc("isolation", "one", "2026-12-23T09:14:00"),
                                                id,
                                                otherVersion.path("strategyId").asText(),
                                                "1.0.0",
                                                json.valueToTree(
                                                        Map.of(
                                                                "DECISION",
                                                                "09:14:00",
                                                                "EXIT_RISK",
                                                                "09:14:00"))))
                .hasMessageContaining("禁止更换");
        JsonNode adopted = history().adopt(hc("isolation", "one", "2026-12-23T09:14:00"), id, d);
        history().invalidate(hc("isolation", "one", "2026-12-23T09:14:00"), id);
        assertThat(
                        history()
                                .execution(
                                        hc("isolation", "one", "2026-12-23T09:14:00"),
                                        id,
                                        adopted.path("id").asText())
                                .path("executionStatus")
                                .asText())
                .isEqualTo("CANCELLED");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> history().advance(hc("isolation", "one", "2026-12-23T09:15:00"), id))
                .hasMessageContaining("停止");
        assertThat(orderService.processDueOrders()).isZero();
        assertThat(accounts().get(daily.id()).cash()).isEqualTo("100.00");
        assertThat(runtime().instance(otherInstance.id()).status()).isEqualTo("RUNNING");
    }

    /**
     * All writes including actions/orders/ledger roll back on a mid-confirmation SQL fault; retry
     * uses the same plan identity.
     */
    @Test
    void historicalHSqlRollbackMissingPriceAndExpiredWindowRemainRecoverable() throws Exception {
        JsonNode p = hPublication("h-rollback", "0.5", List.of("000001.SZ"));
        String id = hAccount("rollback", "one", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView i =
                hBind(p, id, "rollback", "one");
        String d = hDecision(i.id(), "2026-12-23T09:14:00");
        JsonNode e = history().adopt(hc("rollback", "one", "2026-12-23T09:14:00"), id, d);
        com.exchange.platform.research.service.AccountService.HistoricalContext cut =
                hc("rollback", "one", "2026-12-23T09:15:00");
        sql.execute(
                "CREATE TRIGGER h09_fail BEFORE INSERT ON research_account_position FOR EACH ROW"
                        + " SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='H09 rollback injection'");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> history().advance(cut, id))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            sql.execute("DROP TRIGGER h09_fail");
        }
        assertThat(accounts().historical(cut, id).cash()).isEqualTo("1000.00");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class))
                .isZero();
        assertThat(
                        history()
                                .execution(cut, id, e.path("id").asText())
                                .path("executionStatus")
                                .asText())
                .isEqualTo("PENDING_WINDOW");
        sql.update("DELETE FROM type_exchange_data.h_price WHERE trade_date='2026-12-22'");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> history().advance(cut, id))
                .isInstanceOf(RuntimeException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> history().advance(hc("rollback", "one", "2026-12-23T09:16:00"), id))
                .hasMessageContaining("09:15");
        sql.update("INSERT INTO type_exchange_data.h_price VALUES('000001.SZ','2026-12-22',10,10)");
        history().advance(cut, id);
        assertThat(accounts().historical(cut, id).cash()).isEqualTo("500.00");
        assertThat(
                        sql.queryForObject(
                                "SELECT COUNT(*) FROM research_account_order WHERE status='FILLED'",
                                Integer.class))
                .isEqualTo(1);
    }

    /**
     * Dividends/bonus are real production computations, applied exactly once before original sizing
     * and next S state.
     */
    @Test
    void historicalHCorporateActionsPrecedeSizingAndActualState() throws Exception {
        JsonNode p = hPublication("h-actions", "0.5", List.of("000001.SZ"));
        String id = hAccount("actions", "one", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView i =
                hBind(p, id, "actions", "one");
        String d = hDecision(i.id(), "2026-12-23T09:14:00");
        history().adopt(hc("actions", "one", "2026-12-23T09:14:00"), id, d);
        history().advance(hc("actions", "one", "2026-12-23T09:15:00"), id);
        sql.update(
                "UPDATE type_exchange_data.h_price SET close=20 WHERE full_symbol='000001.SZ' AND"
                        + " trade_date='2026-12-23'");
        Files.writeString(
                directory.resolve("h-events.json"),
                json.writeValueAsString(
                        List.of(
                                Map.of(
                                        "ts_code",
                                        "000001.SZ",
                                        "end_date",
                                        "20251231",
                                        "ex_date",
                                        "20261224",
                                        "div_proc",
                                        "实施",
                                        "cash_div_tax",
                                        "1",
                                        "stk_div",
                                        "0.1",
                                        "stk_bo_rate",
                                        "0.1",
                                        "stk_co_rate",
                                        "0",
                                        "imp_ann_date",
                                        "20261222"))));
        com.exchange.platform.research.service.AccountService.HistoricalContext next =
                hc("actions", "one", "2026-12-24T09:14:00");
        history().advance(next, id);
        String nextDecision = hDecision(i.id(), "2026-12-24T09:14:00");
        JsonNode adopted = history().adopt(next, id, nextDecision);
        com.exchange.platform.research.service.AccountService.HistoricalContext cut =
                hc("actions", "one", "2026-12-24T09:15:00");
        history().advance(cut, id);
        JsonNode result = history().execution(cut, id, adopted.path("id").asText());
        assertThat(result.at("/plan/input/quantities/000001.SZ").asText()).startsWith("55");
        assertThat(result.at("/plan/input/cash").asText()).isEqualTo("550.00");
        assertThat(
                        sql.queryForObject(
                                "SELECT COUNT(*) FROM research_account_action", Integer.class))
                .isEqualTo(1);
        assertThat(
                        sql.queryForObject(
                                "SELECT COUNT(*) FROM research_account_event WHERE"
                                        + " event_type='DIVIDEND'",
                                Integer.class))
                .isEqualTo(1);
        history().advance(cut, id);
        assertThat(
                        sql.queryForObject(
                                "SELECT COUNT(*) FROM research_account_action", Integer.class))
                .isEqualTo(1);
    }

    /**
     * HOLD with/without configuration, unknown data and failed transport never liquidate; explicit
     * cash does.
     */
    @Test
    void historicalHDecisionKindsAndExplicitCashHaveSeparateAdoption() throws Exception {
        hPublication("h-kind-base", "0.5", List.of("000001.SZ"));
        sql.update(
                "INSERT INTO type_exchange_data.price_stock"
                        + " VALUES('000001.SZ','2026-12-22',10),('000001.SZ','2026-12-23',1)");
        JsonNode p =
                executableComplete(
                        "h-kinds",
                        "template-complete",
                        Map.of(
                                "universe",
                                List.of("000001.SZ"),
                                "target-exposure",
                                "0.5",
                                "decision-conditions",
                                List.of(
                                        Map.of(
                                                "metric-code",
                                                "A",
                                                "operator",
                                                "GT",
                                                "threshold",
                                                "5"))));
        writeRunnerCoverage(p.at("/snapshot/metrics/A/binding"));
        String id = hAccount("kinds", "one", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView i =
                hBind(p, id, "kinds", "one");
        String first = hDecision(i.id(), "2026-12-23T09:14:00");
        history().adopt(hc("kinds", "one", "2026-12-23T09:14:00"), id, first);
        history().advance(hc("kinds", "one", "2026-12-23T09:15:00"), id);
        assertThat(accounts().historical(hc("kinds", "one", "2026-12-23T09:15:00"), id).cash())
                .isEqualTo("500.00");
        com.exchange.platform.research.service.AccountService.HistoricalContext next =
                hc("kinds", "one", "2026-12-24T09:14:00");
        history().advance(next, id);
        String unknown = hDecision(i.id(), "2026-12-24T09:14:00");
        assertThat(originalGet("/decisions/" + unknown).at("/result/status").asText())
                .isEqualTo("NO_DECISION");
        assertThat(history().adopt(next, id, unknown).path("adoptionStatus").asText())
                .isEqualTo("REJECTED");
        com.exchange.platform.research.api.response.StrategyEventView exit =
                runtime()
                        .trigger(
                                i.id(),
                                "EXIT_RISK",
                                java.time.LocalDateTime.parse("2026-12-24T09:14:00"),
                                "HISTORICAL");
        runtime().execute(exit.id());
        String cash =
                sql.queryForObject(
                        "SELECT id FROM research_strategy_decision WHERE event_id=?",
                        String.class,
                        exit.id());
        assertThat(
                        originalGet("/decisions/" + cash)
                                .at("/result/configuration/allCash")
                                .asBoolean())
                .isTrue();
        history().adopt(next, id, cash);
        history().advance(hc("kinds", "one", "2026-12-24T09:15:00"), id);
        assertThat(
                        sql.queryForObject(
                                "SELECT SUM(quantity) FROM research_account_position WHERE"
                                        + " account_id=?",
                                java.math.BigDecimal.class,
                                id))
                .isEqualByComparingTo("0");
        assertThat(accounts().historical(hc("kinds", "one", "2026-12-24T09:15:00"), id).cash())
                .isEqualTo("1000.00");
        // A fresh no-holdings instance produces HOLD+configuration; repeated risk checks are never
        // ordinary rebalances.
        String empty = hAccount("kinds", "two", "1000.00");
        JsonNode cashPublication =
                executableComplete(
                        "h-kinds-empty",
                        "template-complete",
                        Map.of("universe", List.of("000001.SZ"), "target-exposure", "0"));
        com.exchange.platform.research.api.response.StrategyInstanceView emptyInstance =
                hBind(cashPublication, empty, "kinds", "two");
        history().advance(hc("kinds", "two", "2026-12-24T09:14:00"), empty);
        String hold = hDecision(emptyInstance.id(), "2026-12-24T09:14:00");
        assertThat(originalGet("/decisions/" + hold).at("/result/status").asText())
                .isEqualTo("HOLD");
        assertThat(
                        history()
                                .adopt(hc("kinds", "two", "2026-12-24T09:14:00"), empty, hold)
                                .path("executionStatus")
                                .asText())
                .isEqualTo("NO_ACTION");
        com.exchange.platform.research.api.response.StrategyEventView risk =
                runtime()
                        .trigger(
                                emptyInstance.id(),
                                "EXIT_RISK",
                                java.time.LocalDateTime.parse("2026-12-24T09:14:00"),
                                "HISTORICAL");
        runtime().execute(risk.id());
        String riskDecision =
                sql.queryForObject(
                        "SELECT id FROM research_strategy_decision WHERE event_id=?",
                        String.class,
                        risk.id());
        JsonNode riskResult = originalGet("/decisions/" + riskDecision).path("result");
        assertThat(riskResult.path("status").asText()).isEqualTo("HOLD");
        assertThat(
                        history()
                                .adopt(
                                        hc("kinds", "two", "2026-12-24T09:14:00"),
                                        empty,
                                        riskDecision)
                                .path("executionStatus")
                                .asText())
                .isEqualTo("NO_ACTION");
        // Unknown source values produce NO_DECISION; the H owner records rejection, never a target
        // of zero.
        String missing = hAccount("kinds", "three", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView mi =
                hBind(p, missing, "kinds", "three");
        sql.update("DELETE FROM type_exchange_data.price_stock WHERE trade_date<='2026-12-22'");
        String noDecision = hDecision(mi.id(), "2026-12-23T09:14:00");
        assertThat(originalGet("/decisions/" + noDecision).at("/result/status").asText())
                .isEqualTo("NO_DECISION");
        assertThat(
                        history()
                                .adopt(
                                        hc("kinds", "three", "2026-12-23T09:14:00"),
                                        missing,
                                        noDecision)
                                .path("adoptionStatus")
                                .asText())
                .isEqualTo("REJECTED");
        long before = sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Long.class);
        history().advance(hc("kinds", "three", "2026-12-24T09:14:00"), missing);
        Files.writeString(
                directory.resolve("control.json"), "{\"mode\":\"oversized-runner-result\"}");
        try {
            com.exchange.platform.research.api.response.StrategyEventView failed =
                    runtime()
                            .trigger(
                                    mi.id(),
                                    "DECISION",
                                    java.time.LocalDateTime.parse("2026-12-24T09:14:00"),
                                    "HISTORICAL");
            runtime().execute(failed.id());
            assertThat(runtime().event(failed.id()).status()).isEqualTo("FAILED");
            assertThat(
                            sql.queryForObject(
                                    "SELECT COUNT(*) FROM research_strategy_decision WHERE"
                                            + " event_id=?",
                                    Integer.class,
                                    failed.id()))
                    .isZero();
            org.assertj.core.api.Assertions.assertThatThrownBy(
                            () ->
                                    history()
                                            .adopt(
                                                    hc("kinds", "three", "2026-12-24T09:14:00"),
                                                    missing,
                                                    failed.id()))
                    .hasMessageContaining("不匹配");
        } finally {
            Files.writeString(directory.resolve("control.json"), "{}");
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Long.class))
                .isEqualTo(before);
    }

    /**
     * Late production Runner responses cannot cross H attempt invalidation; clock advance cannot
     * overtake an active run.
     */
    @Test
    void historicalHLateResponseClockAndStoppedAttemptGuards() throws Exception {
        JsonNode p = hPublication("h-late", "0.5", List.of("000001.SZ"));
        String id = hAccount("late", "one", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView i =
                hBind(p, id, "late", "one");
        com.exchange.platform.research.api.response.StrategyEventView event =
                runtime()
                        .trigger(
                                i.id(),
                                "DECISION",
                                java.time.LocalDateTime.parse("2026-12-23T09:14:00"),
                                "HISTORICAL");
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"hold-runner-result\"}");
        java.util.concurrent.ExecutorService worker = Executors.newSingleThreadExecutor();
        java.util.concurrent.Future<?> future = worker.submit(() -> runtime().execute(event.id()));
        try {
            waitFor(() -> Files.exists(directory.resolve("runner-entered")));
            org.assertj.core.api.Assertions.assertThatThrownBy(
                            () -> history().advance(hc("late", "one", "2026-12-23T09:15:00"), id))
                    .hasMessageContaining("运行中");
            org.assertj.core.api.Assertions.assertThatThrownBy(
                            () ->
                                    history()
                                            .invalidate(
                                                    hc("late", "wrong", "2026-12-23T09:14:00"), id))
                    .isInstanceOf(RuntimeException.class);
            assertThat(runtime().instance(i.id()).status()).isEqualTo("RUNNING");
            history().invalidate(hc("late", "one", "2026-12-23T09:14:00"), id);
            Files.writeString(directory.resolve("runner-release"), "release");
            future.get(30, TimeUnit.SECONDS);
            assertThat(runtime().event(event.id()).status()).isEqualTo("CANCELLED");
            assertThat(
                            sql.queryForObject(
                                    "SELECT COUNT(*) FROM research_strategy_decision WHERE"
                                            + " event_id=?",
                                    Integer.class,
                                    event.id()))
                    .isZero();
            assertThat(
                            sql.queryForObject(
                                    "SELECT COUNT(*) FROM research_account_order", Integer.class))
                    .isZero();
        } finally {
            Files.writeString(directory.resolve("runner-release"), "release");
            worker.shutdownNow();
        }
    }

    /**
     * Adoption is serialized by S then H locks; changed actual cash and later S revisions cannot
     * adopt a stale target.
     */
    @Test
    void historicalHConcurrentAdoptionAndActualRevisionRefusal() throws Exception {
        JsonNode p = hPublication("h-adopt-race", "0.5", List.of("000001.SZ"));
        String id = hAccount("race", "one", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView i =
                hBind(p, id, "race", "one");
        String d = hDecision(i.id(), "2026-12-23T09:14:00");
        com.exchange.platform.research.service.AccountService.HistoricalContext context =
                hc("race", "one", "2026-12-23T09:14:00");
        java.util.concurrent.ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Future<com.fasterxml.jackson.databind.JsonNode> a =
                    workers.submit(() -> history().adopt(context, id, d));
            java.util.concurrent.Future<com.fasterxml.jackson.databind.JsonNode> b =
                    workers.submit(() -> history().adopt(context, id, d));
            assertThat(a.get(30, TimeUnit.SECONDS)).isEqualTo(b.get(30, TimeUnit.SECONDS));
        } finally {
            workers.shutdownNow();
        }
        assertThat(
                        sql.queryForObject(
                                "SELECT COUNT(*) FROM research_account_execution WHERE"
                                        + " decision_id=?",
                                Integer.class,
                                d))
                .isEqualTo(1);
        String other = hAccount("race", "two", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView oi =
                hBind(p, other, "race", "two");
        String od = hDecision(oi.id(), "2026-12-23T09:14:00");
        accounts()
                .historicalFunds(
                        hc("race", "two", "2026-12-23T09:14:00"),
                        other,
                        "RESERVE",
                        "fence",
                        "fence",
                        "1.00",
                        null);
        JsonNode refused = history().adopt(hc("race", "two", "2026-12-23T09:14:00"), other, od);
        assertThat(refused.path("adoptionStatus").asText()).isEqualTo("REJECTED");
        assertThat(refused.path("reason").asText()).contains("STALE");
    }

    /** 已生效方案在09:15成交；卖出被真实H拒绝后不得按预计回款发出买单。 */
    @Test
    void historicalHRejectedSalePreventsUnfundedBuy() throws Exception {
        JsonNode publication = hPublication("h-exact", "0.8", List.of("000001.SZ", "000002.SZ"));
        String id = hAccount("exact", "one", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView instance =
                hBind(publication, id, "exact", "one");
        String decision = hDecision(instance.id(), "2026-12-23T09:14:00");
        JsonNode execution = history().adopt(hc("exact", "one", "2026-12-23T09:14:00"), id, decision);
        com.exchange.platform.research.service.AccountService.HistoricalContext first =
                hc("exact", "one", "2026-12-23T09:15:00");
        history().advance(first, id);
        assertThat(history().execution(first, id, execution.path("id").asText())
                .path("executionStatus").asText()).isEqualTo("COMPLETED");
        assertThat(accounts().historical(first, id).cash()).isEqualTo("200.00");
        sql.update(
                "UPDATE type_exchange_data.h_price SET close=20 WHERE full_symbol='000001.SZ' AND"
                        + " trade_date='2026-12-23'");
        com.exchange.platform.research.service.AccountService.HistoricalContext next =
                hc("exact", "one", "2026-12-24T09:14:00");
        history().advance(next, id);
        String nextDecision = hDecision(instance.id(), "2026-12-24T09:14:00");
        JsonNode pending = history().adopt(next, id, nextDecision);
        JsonNode result;
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"reject-h-sale\"}");
        com.exchange.platform.research.service.AccountService.HistoricalContext window =
                hc("exact", "one", "2026-12-24T09:15:00");
        try {
            history().advance(window, id);
            result = history().execution(window, id, pending.path("id").asText());
        } finally {
            Files.writeString(directory.resolve("control.json"), "{}");
        }
        assertThat(result.path("executionStatus").asText()).isEqualTo("PARTIAL");
        assertThat(result.at("/result/orders").size()).isEqualTo(1);
        assertThat(result.at("/result/orders/0/status").asText()).isEqualTo("REJECTED");
        assertThat(accounts().historical(window, id).cash()).isEqualTo("200.00");
        assertThat(
                        sql.queryForObject(
                                "SELECT SUM(frozen_quantity) FROM research_account_position WHERE"
                                        + " account_id=?",
                                java.math.BigDecimal.class,
                                id))
                .isEqualByComparingTo("0");
        assertThat(
                        sql.queryForObject(
                                "SELECT COUNT(*) FROM research_account_order WHERE account_id=? AND"
                                        + " side='BUY'",
                                Integer.class,
                                id))
                .isEqualTo(2);
    }

    /** 真实H成交后的原反馈经Gateway/Chrome回看，Runner和市场离线仍可按原ID读取。 */
    @Test
    void historicalHBrowserReadsOriginalFeedbackWithRunnerAndMarketOffline() throws Exception {
        historicalBrowserOriginal(hPublication("h-browser", "0.5", List.of("000001.SZ")));
    }

    /** The same real Gateway/Chrome original-query contract also consumes custom decisions. */
    @Test
    void g3CustomBrowserOriginalFeedbackWithRunnerOffline() throws Exception {
        historicalBrowserOriginal(g3Publication("g3-browser", false));
    }

    /** Reuse the original Gateway/browser assertions for builtin and fixed custom publications. */
    private void historicalBrowserOriginal(JsonNode publication) throws Exception {
        historicalBrowserOriginal(publication, false);
    }

    /** G4 repeats the original H browser contract only after actual controlled deletion. */
    @Test
    void g4ActualDeletionRetainsOriginalHFeedbackAndChromePages() throws Exception {
        historicalBrowserOriginal(g3Publication("g4-browser", false), true);
    }

    private void historicalBrowserOriginal(JsonNode publication, boolean controlledCleanup) throws Exception {
        String id = hAccount("browser", "one", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView instance =
                hBind(publication, id, "browser", "one");
        String decision = hDecision(instance.id(), "2026-12-23T09:14:00");
        JsonNode adoption = history().adopt(hc("browser", "one", "2026-12-23T09:14:00"), id, decision);
        com.exchange.platform.research.service.AccountService.HistoricalContext cutover =
                hc("browser", "one", "2026-12-23T09:15:00");
        history().advance(cutover, id);
        JsonNode execution = history().execution(cutover, id, adoption.path("id").asText());
        assertThat(execution.path("executionStatus").asText()).isEqualTo("COMPLETED");
        String orderId = execution.at("/result/orders/0/orderId").asText();
        JsonNode originalOrder = history().originalOrder(cutover, id, orderId);
        JsonNode originalDecision = originalGet("/decisions/" + decision);
        JsonNode originalFeedback = originalGet("/decisions/" + decision + "/feedback");
        sql.update("UPDATE type_exchange_data.h_price SET close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-23'");
        history().advance(hc("browser", "one", "2026-12-24T09:14:00"), id);
        String nextDecision = hDecision(instance.id(), "2026-12-24T09:14:00");
        JsonNode nextActual = storedJson("SELECT investment_state_json FROM research_strategy_run WHERE id=(SELECT run_id FROM research_strategy_decision WHERE id=?)", nextDecision);
        assertThat(nextActual.at("/holdings/000001.SZ/quantity").asText()).isNotBlank();
        assertThat(new java.math.BigDecimal(nextActual.at("/holdings/000001.SZ/quantity").asText()).signum()).isPositive();
        if (controlledCleanup) {
            // A still-pending H adoption must be cancelled by irreversible invalidation before cleanup.
            JsonNode pending = history().adopt(hc("browser", "one", "2026-12-24T09:14:00"), id, nextDecision);
            assertThat(pending.path("executionStatus").asText()).isEqualTo("PENDING_WINDOW");
        }
        com.exchange.platform.research.api.response.StrategyEventView failedEvent = runtime().trigger(
                instance.id(), "EXIT_RISK", java.time.LocalDateTime.parse("2026-12-24T09:14:00"), "HISTORICAL");
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        runtime().execute(failedEvent.id());
        assertThat(runtime().event(failedEvent.id()).status()).isEqualTo("FAILED");
        String failedRun = sql.queryForObject("SELECT id FROM research_strategy_run WHERE event_id=?",
                String.class, failedEvent.id());
        String runId = originalDecision.path("record").path("runId").asText();
        int originalRuns = sql.queryForObject("SELECT COUNT(*) FROM research_strategy_run", Integer.class);
        int originalOrders = sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class);
        if (controlledCleanup) {
            // Valid inactive H is irreversible; a merely stopped instance must still refuse deletion.
            StrategyInstanceView running = runtime().instance(instance.id());
            runtime().control(running.id(), running.revision(), false);
            identities().setActive(publication.path("strategyId").asText(), false);
            for (String child : sql.queryForList("SELECT DISTINCT v.strategy_id FROM research_strategy_dependency d "
                    + "JOIN research_strategy_version v ON v.id=d.child_id WHERE d.parent_id=?", String.class, publication.path("id").asText())) {
                identities().setActive(child, false);
            }
            JsonNode recoverable = cleanup().preview("custom-complete", "1.0.0");
            assertThat(recoverable.at("/impact/canClean").asBoolean()).isFalse();
            assertThat(recoverable.at("/impact/blockers").toString()).contains("RECOVERABLE_INSTANCE", "ACTIVE_H_BINDING");
            history().invalidate(hc("browser", "one", "2026-12-24T09:14:00"), id);
            JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
            assertThat(preview.at("/impact/canClean").asBoolean()).as(preview.toString()).isTrue();
            cleanup().confirm("custom-complete", "1.0.0", preview.path("id").asText());
            assertThat(implementations().get("custom-complete", "1.0.0").artifactStatus()).isEqualTo("CLEANED");
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().control(instance.id(), runtime().instance(instance.id()).revision(), true))
                .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> hBind(publication, id, "browser", "one"))
                .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().create(
                new com.exchange.platform.research.api.request.StrategyInstanceCreateRequest(publication.path("strategyId").asText(),
                    "1.0.0", "HISTORICAL_BACKTEST", id, "one", json.valueToTree(Map.of("DECISION", "09:14:00", "EXIT_RISK", "09:14:00")))))
                .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
        } else {
            sql.update("UPDATE research_strategy SET status='INACTIVE'");
            sql.update("UPDATE research_strategy_artifact SET content=X''");
        }
        // Instance is a current projection; the next actual-state event legitimately changes its revision.
        JsonNode originalInstance = originalGet("/decisions/" + decision).path("instance");
        sql.update("DELETE FROM app_metric");
        sql.update("DELETE FROM type_exchange_data.h_price");
        stop(pythonProcess);
        try {
            runOriginalBrowser(Map.of(
                    "STRATEGY_ORIGINAL_IDS", decision,
                    "STRATEGY_H_EXECUTION", adoption.path("id").asText(),
                    "STRATEGY_H_ORDER", orderId,
                    "STRATEGY_FAILED_RUN", failedRun,
                    "STRATEGY_FAILED_EVENT", failedEvent.id(),
                    "STRATEGY_H_RUN", runId,
                    "STRATEGY_CLEANUP_CODE", controlledCleanup ? "custom-complete" : ""), controlledCleanup ? "g4-cleaned" : "h-offline");
            JsonNode reloadedDecision = originalGet("/decisions/" + decision);
            if (controlledCleanup) {
                assertThat(reloadedDecision.at("/instance/status").asText()).isEqualTo("STOPPED");
            }
            assertThat(reloadedDecision.path("instance")).isEqualTo(originalInstance);
            assertThat((JsonNode) ((ObjectNode) reloadedDecision.deepCopy()).without("instance"))
                .isEqualTo(((ObjectNode) originalDecision.deepCopy()).without("instance"));
            assertThat(originalGet("/decisions/" + decision + "/feedback")).isEqualTo(originalFeedback);
            assertThat(history().execution(cutover, id, adoption.path("id").asText())).isEqualTo(execution);
            assertThat(history().originalOrder(cutover, id, orderId)).isEqualTo(originalOrder);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_run", Integer.class)).isEqualTo(originalRuns);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class)).isEqualTo(originalOrders);
        } finally {
            pythonProcess = pythonBuilder.redirectOutput(ProcessBuilder.Redirect.appendTo(directory.resolve("python.log").toFile())).start();
            processes.add(pythonProcess);
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort
                    + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
        }
    }

    /** 新决策与普通历史新委托的09:15边界一致；此前到期方案不受影响。 */
    @Test
    void historicalHExactCutoverNewDecisionAndOrderWaitForNextWindow() throws Exception {
        JsonNode publication = hPublication("h-cutover", "0.5", List.of("000001.SZ"));
        String id = hAccount("cutover", "one", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView instance = history().bind(
                hc("cutover", "one", "2026-12-23T09:14:00"), id,
                publication.path("strategyId").asText(), "1.0.0",
                json.valueToTree(Map.of("DECISION", "09:15:00", "EXIT_RISK", "09:14:00")));
        com.exchange.platform.research.service.AccountService.HistoricalContext cutover =
                hc("cutover", "one", "2026-12-23T09:15:00");
        history().advance(cutover, id);
        String decision = hDecision(instance.id(), "2026-12-23T09:15:00");
        JsonNode pending = history().adopt(cutover, id, decision);
        assertThat(pending.path("executionStatus").asText()).isEqualTo("PENDING_WINDOW");
        assertThat(pending.path("effectiveDate").asText()).isEqualTo("2026-12-24");
        assertThat(accounts().historical(cutover, id).cash()).isEqualTo("1000.00");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class)).isZero();
        com.exchange.platform.research.service.AccountOrderService orders =
                research.getBean(com.exchange.platform.research.service.AccountOrderService.class);
        com.exchange.platform.research.api.request.AccountOrderRequest request =
                new com.exchange.platform.research.api.request.AccountOrderRequest(
                        "new-at-cutover", "000001.SZ", "BUY", "1", 0L);
        assertThat(orders.historicalPreview(cutover, id, request).effectiveDate()).isEqualTo("2026-12-24");
        com.exchange.platform.research.api.request.AccountOrderRequest planRequest =
                new com.exchange.platform.research.api.request.AccountOrderRequest(
                        "H09:" + pending.path("id").asText() + ":000001.SZ:BUY",
                        "000001.SZ", "BUY", "1", 0L);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> orders.historicalPlanPreview(
                cutover, id, pending.path("id").asText(), planRequest))
                .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
        com.exchange.platform.research.service.AccountService.HistoricalContext next =
                hc("cutover", "one", "2026-12-24T09:15:00");
        history().advance(next, id);
        assertThat(history().execution(next, id, pending.path("id").asText())
                .path("executionStatus").asText()).isEqualTo("COMPLETED");
        assertThat(accounts().historical(next, id).cash()).isEqualTo("500.00");
    }

    /** 收盘后策略结果须等待下一开市日09:15，不在显式休市日成交。 */
    @Test
    void historicalHClosedDayWaitsForNextOpenWindow() throws Exception {
        JsonNode publication = hPublication("h-holiday", "0.5", List.of("000001.SZ"));
        sql.update(
                "INSERT INTO md_market_trade_cal"
                    + " VALUES('2026-12-25',0,'2026-12-24'),('2026-12-26',0,'2026-12-24'),('2026-12-27',0,'2026-12-24'),('2026-12-28',1,'2026-12-24')");
        String id = hAccount("holiday", "one", "1000.00");
        com.exchange.platform.research.api.response.StrategyInstanceView instance =
                history()
                        .bind(
                                hc("holiday", "one", "2026-12-23T09:14:00"),
                                id,
                                publication.path("strategyId").asText(),
                                "1.0.0",
                                json.valueToTree(
                                        Map.of("DECISION", "18:00:00", "EXIT_RISK", "09:14:00")));
        com.exchange.platform.research.service.AccountService.HistoricalContext after =
                hc("holiday", "one", "2026-12-24T18:00:00");
        history().advance(after, id);
        String decision = hDecision(instance.id(), "2026-12-24T18:00:00");
        JsonNode execution = history().adopt(after, id, decision);
        assertThat(execution.path("effectiveDate").asText()).isEqualTo("2026-12-28");
        history().advance(hc("holiday", "one", "2026-12-25T09:15:00"), id);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class))
                .isZero();
        com.exchange.platform.research.service.AccountService.HistoricalContext window =
                hc("holiday", "one", "2026-12-28T09:15:00");
        history().advance(window, id);
        assertThat(
                        history()
                                .execution(window, id, execution.path("id").asText())
                                .path("executionStatus")
                                .asText())
                .isEqualTo("COMPLETED");
        assertThat(accounts().historical(window, id).cash()).isEqualTo("500.00");
    }
    /** Actual G2 upload and publication consumed by the production G3 Runner, never a fake BUILTIN. */
    private JsonNode g3Publication(String code, boolean failEvent) throws Exception {
        return g3Publication(code, failEvent, false);
    }

    private JsonNode g3Publication(String code, boolean failEvent, boolean development) throws Exception {
        return g3Publication(code, failEvent, development, null);
    }

    /** Reuses the real custom registration path with an explicit isolated event algorithm. */
    private JsonNode g3Publication(String code, boolean failEvent, boolean development, String eventHook) throws Exception {
        hPublication("seed-" + code, "0.8", List.of("000001.SZ", "000002.SZ"));
        String source = Files.readString(Path.of("../../../data-server/app/strategy_skeletons/complete_skeleton.py"));
        String hook = "    state[\"events\"] += 1\n"
            + "    if not context[\"sample\"]:\n"
            + (failEvent ? "        raise ValueError('isolated event failure')\n" :
                "        assert sdk.read('000001.SZ', 'exchangeCode', context['logicalTime']) == 'SZSE'\n"
                + "        return {\"output\": {\"weights\": {\"000001.SZ\": \"0.4\", \"000002.SZ\": \"0.4\"}, \"cashWeight\": \"0.2\"}, \"state\": state, \"evidence\": {\"events\": state[\"events\"]}}\n");
        source = source.replace("    state[\"events\"] += 1\n", eventHook == null ? hook : eventHook);
        byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
        ObjectNode request = json.createObjectNode().put("implementationCode", "custom-complete").put("version", "1.0.0")
            .put("templateCode", "g3-complete").put("templateVersion", "1.0.0").put("fileName", "complete.py")
            .put("description", "isolated G3")
            .put("sourceBase64", java.util.Base64.getEncoder().encodeToString(bytes))
            .put("expectedDigest", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        request.putObject("values");
        JsonNode admission = json.readTree(http.postForObject(root().replace("strategy-templates", "strategy-implementations")
            + (development ? "/development-registrations" : "/uploads"), request, String.class));
        assertThat(admission.path("code").asInt()).as(admission.toString()).isZero();
        assertThat(implementations().get("custom-complete", "1.0.0").source()).isEqualTo(development ? "DEVELOPMENT" : "UPLOAD");
        ObjectNode draft = json.createObjectNode().put("mode", "COMPLETE");
        draft.putObject("template").put("templateCode", "g3-complete").put("version", "1.0.0").putObject("values");
        ObjectNode events = draft.putObject("events");
        events.putObject("DECISION").put("unit", "TRADING_DAY").put("interval", 1);
        events.putObject("EXIT_RISK").put("unit", "TRADING_DAY").put("interval", 1);
        JsonNode created = createActiveStrategy( Map.of("code", code, "name", code, "styleTags", List.of(), "methodTags", List.of(), "draft", draft));
        assertThat(created.path("code").asInt()).as(created.toString()).isZero();
        JsonNode published = release(created.path("data").path("id").asText(), "1.0.0", 0);
        assertThat(published.path("code").asInt()).as(published.toString()).isZero();
        return published.path("data");
    }

    /** Real custom source -> fixed publication -> event SQL -> H sell/buy/feedback -> next actual state. */
    @Test
    void g3CustomHistoricalHActualAdoptionAndNextEvent() throws Exception {
        JsonNode p = g3Publication("g3-h-real", false);
        String id = hAccount("g3-real", "one", "1000.00");
        StrategyInstanceView instance = hBind(p, id, "g3-real", "one");
        String first = hDecision(instance.id(), "2026-12-23T09:14:00");
        HistoricalContext before = hc("g3-real", "one", "2026-12-23T09:14:00");
        JsonNode adopted = history().adopt(before, id, first);
        HistoricalContext cut = hc("g3-real", "one", "2026-12-23T09:15:00");
        history().advance(cut, id);
        assertThat(history().execution(cut, id, adopted.path("id").asText()).path("executionStatus").asText()).isEqualTo("COMPLETED");
        assertThat(accounts().historical(cut, id).cash()).isEqualTo("200.00");
        sql.update("UPDATE type_exchange_data.h_price SET close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-23'");
        HistoricalContext next = hc("g3-real", "one", "2026-12-24T09:14:00");
        history().advance(next, id);
        String second = hDecision(instance.id(), "2026-12-24T09:14:00");
        JsonNode actual = storedJson("SELECT investment_state_json FROM research_strategy_run WHERE id=(SELECT run_id FROM research_strategy_decision WHERE id=?)", second);
        assertThat(actual.at("/holdings/000001.SZ/quantity").asText()).startsWith("40");
        assertThat(storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id()).at("/nodes/root/custom/COMPLETE/events").asInt()).isEqualTo(2);
        JsonNode secondAdopted = history().adopt(next, id, second);
        HistoricalContext nextCut = hc("g3-real", "one", "2026-12-24T09:15:00");
        history().advance(nextCut, id);
        JsonNode result = history().execution(nextCut, id, secondAdopted.path("id").asText());
        assertThat(result.at("/plan/sizing/lines/0/side").asText()).isEqualTo("SELL");
        assertThat(result.at("/plan/sizing/lines/1/side").asText()).isEqualTo("BUY");
        assertThat(result.path("executionStatus").asText()).isEqualTo("COMPLETED");
        assertThat(originalGet("/decisions/" + second + "/feedback").at("/records/0/executionStatus").asText()).isEqualTo("COMPLETED");
        String plan = sql.queryForObject("SELECT plan_json FROM research_strategy_run WHERE id=(SELECT run_id FROM research_strategy_decision WHERE id=?)", String.class, second);
        assertThat(plan).doesNotContain("artifactBase64", "STRATEGY_DECLARATION", g3Key);
        long orders = sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Long.class);
        history().adopt(nextCut, id, second);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Long.class)).isEqualTo(orders);
    }

    /** Isolated custom failure never writes a decision, Runner state, order or account money. */
    @Test
    void g3CustomFailureNeverCommitsAssetsOrState() throws Exception {
        JsonNode p = g3Publication("g3-failed", true);
        String id = hAccount("g3-failure", "one", "1000.00");
        StrategyInstanceView instance = hBind(p, id, "g3-failure", "one");
        StrategyEventView event = runtime().trigger(instance.id(), "DECISION",
            java.time.LocalDateTime.parse("2026-12-23T09:14:00"), "HISTORICAL");
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status()).isEqualTo("FAILED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
        assertThat(storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id()).isEmpty()).isTrue();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class)).isZero();
        assertThat(accounts().historical(hc("g3-failure", "one", "2026-12-23T09:14:00"), id).cash()).isEqualTo("1000.00");
    }

    /** A genuine custom response is fenced by cancellation, expired lease and SQL rollback. */
    @Test
    void g3CustomCancellationLeaseAndSqlRollback() throws Exception {
        JsonNode p = g3Publication("g3-fences", false);
        for (String fault : List.of("cancel", "lease", "sql")) {
            StrategyInstanceView instance = runtimeInstance(p, "g3-fence-" + fault, "INDEPENDENT_PORTFOLIO");
            StrategyEventView event = runtime().manual(instance.id(), "DECISION");
            ExecutorService worker = Executors.newSingleThreadExecutor();
            holdRunner();
            try {
                Future<?> active = worker.submit(() -> runtime().execute(event.id()));
                waitFor(() -> Files.exists(directory.resolve("runner-entered")));
                if ("cancel".equals(fault)) {
                    runtime().cancel(event.id());
                } else if ("lease".equals(fault)) {
                    sql.update("UPDATE research_strategy_run SET lease_until=UTC_TIMESTAMP(6)+INTERVAL 8 HOUR-INTERVAL 1 SECOND WHERE event_id=?", event.id());
                } else {
                    sql.execute("CREATE TRIGGER g3_fail BEFORE INSERT ON research_strategy_decision FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='isolated failure'");
                }
                Files.writeString(directory.resolve("runner-release"), "release");
                active.get(30, TimeUnit.SECONDS);
                assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
                assertThat(storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", instance.id()).isEmpty()).isTrue();
            } finally {
                sql.execute("DROP TRIGGER IF EXISTS g3_fail");
                Files.writeString(directory.resolve("runner-release"), "release");
                Files.writeString(directory.resolve("control.json"), "{}");
                worker.shutdownNow();
            }
        }
    }

    /** Publish a fixed draft through the actual HTTP product API, retaining normal capability checks. */
    private JsonNode g3Publish(String code, JsonNode draft) throws Exception {
        JsonNode created = createActiveStrategy( Map.of("code", code, "name", code, "styleTags", List.of(), "methodTags", List.of(), "draft", draft));
        assertThat(created.path("code").asInt()).as(created.toString()).isZero();
        JsonNode publication = release(created.path("data").path("id").asText(), "1.0.0", 0);
        assertThat(publication.path("code").asInt()).as(publication.toString()).isZero();
        return publication.path("data");
    }

    /** Actual SQL fixed source/template pairs execute in all four partial-custom stage positions. */
    @Test
    void g3PartialCustomStagesUseExplicitNewBuiltinBuild() throws Exception {
        partialCustomStages(false);
    }

    @Test
    void b02CustomStagesUseOriginalRestrictedRunner() throws Exception {
        partialCustomStages(true);
    }

    /** Shared fixed custom-stage publication; select either original S or first B historical consumer. */
    private void partialCustomStages(boolean backtest) throws Exception {
        if (backtest) {
            hPublication("b02-stage-seed", "0.5", List.of("000001.SZ"));
        } else {
            seedRunnerInputs();
        }
        writeRunnerCoverage(null);
        for (String name : List.of("selection", "timing", "position", "exit-risk", "complete", "composite")) {
            JsonNode registered = json.readTree(http.postForObject(root().replace("strategy-templates", "strategy-implementations"),
                Map.of("implementationCode", "builtin-" + name, "version", "2.1.1"), String.class));
            assertThat(registered.path("code").asInt()).as(registered.toString()).isZero();
            assertThat(post("", Map.of("templateCode", "template-" + name, "version", "2.1.1")).path("code").asInt()).isZero();
        }
        for (String selected : List.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK")) {
            String slug = selected.toLowerCase().replace('_', '-');
            String source = Files.readString(Path.of("../../../data-server/app/strategy_skeletons/" + slug + "_skeleton.py"))
                .replace("{'candidates': []}", "{'candidates': ['000001.SZ']}")
                .replace("{'entryAllowed': False}", "{'entryAllowed': True}")
                .replace("{'weights': {}}", "{'weights': {'000001.SZ': '0.4'}}")
                .replace("'buyAllowed': False", "'buyAllowed': True");
            byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
            ObjectNode request = json.createObjectNode().put("implementationCode", "custom-" + slug).put("version", "1.0.0")
                .put("templateCode", "g3-" + slug).put("templateVersion", "1.0.0").put("fileName", slug + ".py")
                .put("description", "isolated G3 partial stage")
                .put("sourceBase64", java.util.Base64.getEncoder().encodeToString(bytes))
                .put("expectedDigest", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
            request.putObject("values");
            JsonNode admitted = json.readTree(http.postForObject(root().replace("strategy-templates", "strategy-implementations") + "/uploads", request, String.class));
            assertThat(admitted.path("code").asInt()).as(admitted.toString()).isZero();
            ObjectNode draft = json.createObjectNode().put("mode", "STAGE");
            ObjectNode stages = draft.putObject("stages");
            for (String stage : List.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK")) {
                String name = stage.toLowerCase().replace('_', '-');
                ObjectNode ref = stages.putObject(stage).put("templateCode", (stage.equals(selected) ? "g3-" : "template-") + name)
                    .put("version", stage.equals(selected) ? "1.0.0" : "2.1.1");
                ObjectNode values = ref.putObject("values");
                if ("SELECTION".equals(stage) && !stage.equals(selected)) {
                    values.put("include-suspended", true);
                    if (backtest) {
                        values.putArray("universe").add("000001.SZ");
                    }
                }
            }
            ObjectNode events = draft.putObject("events");
            events.putObject("DECISION").put("unit", "TRADING_DAY").put("interval", 1);
            events.putObject("EXIT_RISK").put("unit", "TRADING_DAY").put("interval", 1);
            JsonNode publication = g3Publish("g3-partial-" + slug, draft);
            if (backtest) {
                String task = backtests().create(b01Request(publication, "b02-stage-task-" + slug).put("initialCapital", "1000.00")).id();
                String attempt = b02Start(task, "b02-stage-start-" + slug).id();
                b02().work();
                com.exchange.platform.research.api.response.BacktestAttemptView done = b02().get(task, attempt);
                assertThat(done.status()).as(done.toString()).isEqualTo("SUCCEEDED");
                JsonNode state = storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", done.instanceId());
                assertThat(state.at("/nodes/root/custom/" + selected + "/events").asInt()).isPositive();
                continue;
            }
            StrategyInstanceView instance = runtimeInstance(publication, "g3-partial-" + slug, "INDEPENDENT_PORTFOLIO");
            StrategyEventView event = runtime().manual(instance.id(), "DECISION");
            runtime().execute(event.id());
            assertThat(runtime().event(event.id()).status()).as(selected).isEqualTo("SUCCEEDED");
            JsonNode result = storedJson("SELECT result_json FROM research_strategy_decision WHERE event_id=?", event.id());
            assertThat(result.path("status").asText()).as(result.toString()).isIn("VALID", "HOLD");
            assertThat(result.at("/state/nodes/root/custom/" + selected + "/events").asInt()).isEqualTo(1);
        }
    }

    /** FIX-002 preserves old bytes and original IDs while refusing the superseded execution build. */
    @Test
    void fix002OldCustomBuildRetainsOriginalIdentityAndRefusesExecution() throws Exception {
        seedRunnerInputs();
        writeRunnerCoverage(null);
        JsonNode registered = json.readTree(http.postForObject(root().replace("strategy-templates", "strategy-implementations"),
            Map.of("implementationCode", "builtin-complete", "version", "2.1.0"), String.class));
        assertThat(registered.path("code").asInt()).as(registered.toString()).isZero();
        assertThat(post("", Map.of("templateCode", "template-complete", "version", "2.1.0")).path("code").asInt()).isZero();
        ObjectNode draft = json.createObjectNode().put("mode", "COMPLETE");
        ObjectNode values = draft.putObject("template").put("templateCode", "template-complete").put("version", "2.1.0").putObject("values");
        values.putArray("universe").add("000001.SZ");
        ObjectNode events = draft.putObject("events");
        events.putObject("DECISION").put("unit", "TRADING_DAY").put("interval", 1);
        events.putObject("EXIT_RISK").put("unit", "TRADING_DAY").put("interval", 1);
        JsonNode publication = g3Publish("fix002-old-build", draft);
        String strategyId = publication.path("strategyId").asText();
        com.exchange.platform.research.service.StrategyRunnerService runner = research.getBean(
            com.exchange.platform.research.service.StrategyRunnerService.class);
        com.exchange.platform.data.client.dto.StrategyRunnerResult result = runner.evaluate(strategyId, "1.0.0",
            runnerEvent(publication.path("id").asText()), runnerCashState(), json.createObjectNode());
        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(result.diagnostics().toString()).contains("EXECUTION_BUILD_2_1_1_REQUIRED");
        assertThat(result.configuration().isNull()).isTrue();
        assertThat(result.state().isNull()).isTrue();
        assertThat(strategyGet("/" + strategyId + "/versions/1.0.0").path("data").path("snapshot"))
            .isEqualTo(publication.path("snapshot"));
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision", Integer.class)).isZero();
    }

    /** A real composite parent consumes a retained custom child with isolated state and exact budget. */
    @Test
    void g3CompositeCustomChildRunsThroughSameEventProtocol() throws Exception {
        JsonNode child = g3Publication("g3-child", false);
        JsonNode parent = compositePublication(child, "g3-child", "g3-parent", "0.5");
        StrategyInstanceView instance = runtimeInstance(parent, "g3-parent", "INDEPENDENT_PORTFOLIO");
        StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status()).isEqualTo("SUCCEEDED");
        JsonNode result = storedJson("SELECT result_json FROM research_strategy_decision WHERE event_id=?", event.id());
        assertThat(result.at("/configuration/weights/000001.SZ").asText()).isEqualTo("0.200000000000000000");
        assertThat(result.at("/state/nodes/root~1" + child.path("id").asText() + "/custom/COMPLETE/events").asInt()).isEqualTo(1);
        assertThat(result.at("/state/nodes/root/custom").isEmpty()).isTrue();
    }

    private JsonNode compositePublication(JsonNode child, String childCode, String parentCode, String budget) throws Exception {
        JsonNode registered = json.readTree(http.postForObject(root().replace("strategy-templates", "strategy-implementations"),
            Map.of("implementationCode", "builtin-composite", "version", "2.1.1"), String.class));
        assertThat(registered.path("code").asInt()).isZero();
        assertThat(post("", Map.of("templateCode", "template-composite", "version", "2.1.1")).path("code").asInt()).isZero();
        ObjectNode draft = json.createObjectNode().put("mode", "COMPLETE");
        ObjectNode values = draft.putObject("template").put("templateCode", "template-composite").put("version", "2.1.1").putObject("values");
        values.putArray("children").addObject().put("strategy-code", childCode).put("version", child.path("version").asText("1.0.0")).put("budget-weight", budget);
        ObjectNode events = draft.putObject("events");
        events.putObject("DECISION").put("unit", "TRADING_DAY").put("interval", 1);
        events.putObject("EXIT_RISK").put("unit", "TRADING_DAY").put("interval", 1);
        return g3Publish(parentCode, draft);
    }

    /** G5 upload through actual H fills, next actual state, cleanup and offline Gateway/Chrome original IDs. */
    @Test
    void g5UploadToHFeedbackCleanupAndOfflineOriginals() throws Exception {
        historicalBrowserOriginal(g3Publication("g5-upload-browser", false), true);
    }

    /** Development registration also runs as a fixed transitive child of a production BUILTIN composite. */
    @Test
    void g5DevelopmentCompositeToHFeedbackCleanupAndOfflineOriginals() throws Exception {
        JsonNode child = g3Publication("g5-dev-child", false, true);
        JsonNode parent = compositePublication(child, "g5-dev-child", "g5-dev-parent", "1");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_dependency WHERE parent_id=? AND child_id=?",
            Integer.class, parent.path("id").asText(), child.path("id").asText())).isEqualTo(1);
        historicalBrowserOriginal(parent, true);
    }

    /** G4 uses the actual service and SQL store; these helpers never touch a default business database. */
    private com.exchange.platform.research.service.StrategyArtifactCleanupService cleanup() {
        return research.getBean(com.exchange.platform.research.service.StrategyArtifactCleanupService.class);
    }

    private com.exchange.platform.research.service.StrategyIdentityService identities() {
        return research.getBean(com.exchange.platform.research.service.StrategyIdentityService.class);
    }

    private com.exchange.platform.research.service.StrategyImplementationService implementations() {
        return research.getBean(com.exchange.platform.research.service.StrategyImplementationService.class);
    }

    /** Independent S admission creates no P/H/B business objects. */
    private ObjectNode g4UploadDocument() throws Exception {
        byte[] source = (Files.readString(Path.of("../../../data-server/app/strategy_skeletons/complete_skeleton.py"))
            + "\n# isolated cleanup probe, not a deployed candidate\n").getBytes(StandardCharsets.UTF_8);
        ObjectNode request = json.createObjectNode().put("implementationCode", "custom-complete").put("version", "1.0.0")
            .put("templateCode", "g4-complete").put("templateVersion", "1.0.0").put("fileName", "complete.py")
            .put("description", "isolated G4 cleanup")
            .put("sourceBase64", java.util.Base64.getEncoder().encodeToString(source))
            .put("expectedDigest", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source)));
        request.putObject("values");
        return request;
    }

    private JsonNode g4Upload(ObjectNode request) throws Exception {
        return json.readTree(http.postForObject(root().replace("strategy-templates", "strategy-implementations") + "/uploads", request, String.class));
    }

    /** Physical NULL bytes, durable metadata/audit, idempotency, fresh auth and restart anti-rehydration. */
    @Test
    void g4IndependentDeletionIsRealAtomicAndIrreversible() throws Exception {
        ObjectNode document = g4UploadDocument();
        assertThat(g4Upload(document).path("code").asInt()).isZero();
        String digest = document.path("expectedDigest").asText();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
        JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
        assertThat(preview.at("/impact/canClean").asBoolean()).as(preview.toString()).isTrue();
        String token = preview.path("id").asText();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> cleanup().confirm("custom-complete", "9.0.0", token))
            .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
        sql.update("UPDATE research_strategy_artifact_cleanup SET expires_at='2000-01-01' WHERE id=?", token);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> cleanup().confirm("custom-complete", "1.0.0", token))
            .hasMessageContaining("过期");
        com.exchange.platform.research.api.response.StrategyImplementationView staleAvailable = implementations().get("custom-complete", "1.0.0");
        String confirmation = cleanup().preview("custom-complete", "1.0.0").path("id").asText();
        String originalDeclaration = sql.queryForObject("SELECT declaration_json FROM research_strategy_implementation_version WHERE digest=?", String.class, digest);
        JsonNode deleted = cleanup().confirm("custom-complete", "1.0.0", confirmation);
        assertThat(deleted.path("confirmedAt").isNull()).isFalse();
        assertThat(cleanup().confirm("custom-complete", "1.0.0", confirmation)).isEqualTo(deleted);
        assertThat(sql.queryForObject("SELECT content IS NULL AND cleaned_at IS NOT NULL FROM research_strategy_artifact WHERE digest=?", Boolean.class, digest)).isTrue();
        assertThat(sql.queryForObject("SELECT declaration_json FROM research_strategy_implementation_version WHERE digest=?", String.class, digest)).isEqualTo(originalDeclaration);
        assertThat(implementations().get("custom-complete", "1.0.0").artifactStatus()).isEqualTo("CLEANED");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> implementations().originalContent("custom-complete", "1.0.0")).hasMessageContaining("ARTIFACT_CLEANED");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> implementations().check("custom-complete", "1.0.0")).hasMessageContaining("ARTIFACT_CLEANED");
        assertThat(research.getBean(com.exchange.platform.research.service.StrategyTemplateService.class).get("g4-complete", "1.0.0").availability()).isEqualTo("UNAVAILABLE");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> research.getBean(com.exchange.platform.research.service.StrategyTemplateService.class)
            .retainCandidate("g4-new-template", "1.0.0", "stale successful admission", staleAvailable))
            .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
        String url = root().replace("strategy-templates", "strategy-implementations") + "/custom-complete/versions/1.0.0";
        JsonNode denied = json.readTree(new RestTemplate().postForObject(url + "/cleanup-previews", null, String.class));
        assertThat(denied.path("code").asInt()).isNotZero();
        // Both normal request entry and restart see the tombstone before importing the uploaded source.
        JsonNode retry = g4Upload(document);
        assertThat(retry.path("code").asInt()).isNotZero();
        research.close();
        startResearch();
        assertThat(implementations().get("custom-complete", "1.0.0").artifactStatus()).isEqualTo("CLEANED");
        assertThat(g4Upload(document).path("code").asInt()).isNotZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_artifact_operation", Integer.class)).isZero();
    }

    /** Audit failure rolls back the byte deletion and tombstone in the very same MySQL transaction. */
    @Test
    void g4SqlFailureCannotLeaveHalfDeletionOrAudit() throws Exception {
        ObjectNode document = g4UploadDocument();
        assertThat(g4Upload(document).path("code").asInt()).isZero();
        String token = cleanup().preview("custom-complete", "1.0.0").path("id").asText();
        sql.execute("CREATE TRIGGER g4_fail_audit BEFORE UPDATE ON research_strategy_artifact_cleanup FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='isolated rollback probe'");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> cleanup().confirm("custom-complete", "1.0.0", token)).isInstanceOf(RuntimeException.class);
            assertThat(implementations().get("custom-complete", "1.0.0").artifactStatus()).isEqualTo("PRESENT");
            assertThat(sql.queryForObject("SELECT confirmed_at FROM research_strategy_artifact_cleanup WHERE id=?", String.class, token)).isNull();
        } finally {
            sql.execute("DROP TRIGGER g4_fail_audit");
        }
        assertThat(cleanup().confirm("custom-complete", "1.0.0", token).path("confirmedAt").isNull()).isFalse();
    }

    /** Pins cover import/check/execution, including ambiguous transport outcomes; builtin deployed copies refuse. */
    @Test
    void g4PinsSharedDigestAndDeploymentCopiesRefuseCleanup() throws Exception {
        ObjectNode document = g4UploadDocument();
        assertThat(g4Upload(document).path("code").asInt()).isZero();
        String digest = document.path("expectedDigest").asText();
        com.exchange.platform.research.service.support.StrategyArtifactOperations operations =
            research.getBean(com.exchange.platform.research.service.support.StrategyArtifactOperations.class);
        String operation = operations.begin(List.of(digest));
        JsonNode pinned = cleanup().preview("custom-complete", "1.0.0");
        assertThat(pinned.at("/impact/operations")).hasSize(1);
        assertThat(pinned.at("/impact/canClean").asBoolean()).isFalse();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> cleanup().confirm("custom-complete", "1.0.0", pinned.path("id").asText())).hasMessageContaining("禁止清理");
        operations.completed(operation);
        // Seed an existing alternate identity sharing the digest to verify digest-wide rather than selected-version safety.
        sql.update("INSERT INTO research_strategy_implementation_version SELECT 'SIV-SHARED','shared-code',version,name,source,kind,stage,digest,declaration_json,registration_check_json,created_at FROM research_strategy_implementation_version WHERE digest=?", digest);
        JsonNode shared = cleanup().preview("custom-complete", "1.0.0");
        assertThat(shared.at("/impact/implementations")).hasSize(2);
        String selected = shared.path("id").asText();
        cleanup().confirm("custom-complete", "1.0.0", selected);
        assertThat(implementations().get("shared-code", "1.0.0").artifactStatus()).isEqualTo("CLEANED");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> operations.begin(List.of(digest))).hasMessageContaining("ARTIFACT_CLEANED");
        registerImplementations();
        JsonNode builtin = cleanup().preview("builtin-selection", "1.1.0");
        assertThat(builtin.at("/impact/blockers").toString()).contains("BUILTIN_DEPLOYMENT_COPY_PRESENT");
    }

    /** Two true SQL transactions race enabling against confirmation; they cannot both succeed. */
    @Test
    void g4ActivationAndCleanupAreMutuallyExclusive() throws Exception {
        JsonNode publication = g3Publication("g4-enable-race", false);
        String strategy = publication.path("strategyId").asText();
        identities().setActive(strategy, false);
        JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
        assertThat(preview.at("/impact/canClean").asBoolean()).as(preview.toString()).isTrue();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        try {
            Future<Boolean> deletion = workers.submit(() -> {
                start.await();
                try { cleanup().confirm("custom-complete", "1.0.0", preview.path("id").asText()); return true; }
                catch (com.exchange.platform.common.core.exception.BusinessException rejected) { return false; }
            });
            Future<Boolean> enabling = workers.submit(() -> {
                start.await();
                try { identities().setActive(strategy, true); return true; }
                catch (com.exchange.platform.common.core.exception.BusinessException rejected) { return false; }
            });
            start.countDown();
            boolean cleaned = deletion.get(30, TimeUnit.SECONDS);
            boolean active = enabling.get(30, TimeUnit.SECONDS);
            assertThat(cleaned ^ active).isTrue();
            assertThat("CLEANED".equals(implementations().get("custom-complete", "1.0.0").artifactStatus())).isEqualTo(cleaned);
            assertThat("ACTIVE".equals(identities().get(strategy).status())).isEqualTo(active);
        } finally { workers.shutdownNow(); }
    }

    /** Active composite ancestors, recoverable STOPPED and pending/lease facts protect a custom child digest. */
    @Test
    void g4TransitiveAndRecoverableReferencesBlockCleanup() throws Exception {
        JsonNode child = g3Publication("g4-child", false);
        JsonNode registered = json.readTree(http.postForObject(root().replace("strategy-templates", "strategy-implementations"),
            Map.of("implementationCode", "builtin-composite", "version", "2.1.1"), String.class));
        assertThat(registered.path("code").asInt()).isZero();
        assertThat(post("", Map.of("templateCode", "template-composite", "version", "2.1.1")).path("code").asInt()).isZero();
        ObjectNode draft = json.createObjectNode().put("mode", "COMPLETE");
        ObjectNode values = draft.putObject("template").put("templateCode", "template-composite").put("version", "2.1.1").putObject("values");
        values.putArray("children").addObject().put("strategy-code", "g4-child").put("version", "1.0.0").put("budget-weight", "1");
        ObjectNode events = draft.putObject("events");
        events.putObject("DECISION").put("unit", "TRADING_DAY").put("interval", 1);
        events.putObject("EXIT_RISK").put("unit", "TRADING_DAY").put("interval", 1);
        JsonNode createdParent = createActiveStrategy( Map.of("code", "g4-parent", "name", "g4-parent", "styleTags", List.of(), "draft", draft));
        assertThat(createdParent.path("code").asInt()).as(createdParent.toString()).isZero();
        identities().setActive(child.path("strategyId").asText(), false);
        JsonNode draftImpact = cleanup().preview("custom-complete", "1.0.0");
        assertThat(draftImpact.at("/impact/drafts").toString()).contains(createdParent.at("/data/id").asText());
        assertThat(draftImpact.at("/impact/canClean").asBoolean()).isFalse();
        identities().setActive(child.path("strategyId").asText(), true);
        JsonNode releaseParent = release(createdParent.at("/data/id").asText(), "1.0.0", 0);
        assertThat(releaseParent.path("code").asInt()).as(releaseParent.toString()).isZero();
        JsonNode parent = releaseParent.path("data");
        identities().setActive(child.path("strategyId").asText(), false);
        JsonNode transitive = cleanup().preview("custom-complete", "1.0.0");
        assertThat(transitive.at("/impact/versions").toString()).contains(parent.path("id").asText());
        assertThat(transitive.at("/impact/canClean").asBoolean()).isFalse();
        identities().setActive(child.path("strategyId").asText(), true);
        StrategyInstanceView instance = runtimeInstance(child, "g4-pending", "INDEPENDENT_PORTFOLIO");
        StrategyEventView event = runtime().manual(instance.id(), "DECISION");
        JsonNode pending = cleanup().preview("custom-complete", "1.0.0");
        assertThat(pending.at("/impact/events")).hasSize(1);
        runtime().control(instance.id(), instance.revision(), false);
        identities().setActive(child.path("strategyId").asText(), false);
        identities().setActive(parent.path("strategyId").asText(), false);
        JsonNode stopped = cleanup().preview("custom-complete", "1.0.0");
        assertThat(stopped.at("/impact/blockers").toString()).contains("RECOVERABLE_INSTANCE");
        assertThat(runtime().event(event.id()).status()).isEqualTo("CANCELLED");
    }

    /** Real queued transactions cannot create/restore/activate transitive references from stale observations. */
    @Test
    void g4CleanupBeforeQueuedCompositeWritesRejectsAllStaleReferences() throws Exception {
        JsonNode child = g3Publication("g4-queued-child", false);
        JsonNode registered = json.readTree(http.postForObject(root().replace("strategy-templates", "strategy-implementations"),
            Map.of("implementationCode", "builtin-composite", "version", "2.1.1"), String.class));
        assertThat(registered.path("code").asInt()).isZero();
        assertThat(post("", Map.of("templateCode", "template-composite", "version", "2.1.1")).path("code").asInt()).isZero();
        ObjectNode draft = json.createObjectNode().put("mode", "COMPLETE");
        draft.putObject("template").put("templateCode", "template-composite").put("version", "2.1.1")
            .putObject("values").putArray("children").addObject().put("strategy-code", "g4-queued-child")
            .put("version", "1.0.0").put("budget-weight", "1");
        ObjectNode events = draft.putObject("events");
        events.putObject("DECISION").put("unit", "TRADING_DAY").put("interval", 1);
        events.putObject("EXIT_RISK").put("unit", "TRADING_DAY").put("interval", 1);
        com.exchange.platform.research.api.request.StrategySaveRequest parentRequest =
            new com.exchange.platform.research.api.request.StrategySaveRequest("g4-queued-parent", "parent", "",
                json.createArrayNode(), json.createArrayNode(), draft, null);
        String parent = identities().create(parentRequest).id();
        identities().setActive(parent, false);
        identities().setActive(child.path("strategyId").asText(), false);
        JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
        assertThat(preview.at("/impact/canClean").asBoolean()).isTrue();
        com.exchange.platform.research.service.StrategyVersionService versions =
            research.getBean(com.exchange.platform.research.service.StrategyVersionService.class);
        List<java.util.concurrent.Callable<?>> writes = List.of(
            () -> identities().create(new com.exchange.platform.research.api.request.StrategySaveRequest(
                "g4-queued-new", "new", "", json.createArrayNode(), json.createArrayNode(), draft, null)),
            () -> identities().update(parent, new com.exchange.platform.research.api.request.StrategySaveRequest(
                "g4-queued-parent", "updated", "", json.createArrayNode(), json.createArrayNode(), draft, 0L)),
            () -> identities().setActive(parent, true),
            () -> versions.restore(child.path("strategyId").asText(), "1.0.0", 0));
        ExecutorService workers = Executors.newFixedThreadPool(writes.size());
        List<Future<Boolean>> results = new ArrayList<>();
        org.springframework.transaction.support.TransactionTemplate tx = new org.springframework.transaction.support.TransactionTemplate(
            research.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        try {
            tx.executeWithoutResult(status -> {
                research.getBean(com.exchange.platform.research.mapper.StrategyArtifactCleanupMapper.class).lockArtifactGate();
                for (java.util.concurrent.Callable<?> write : writes) {
                    results.add(workers.submit(() -> {
                        try { write.call(); return true; }
                        catch (com.exchange.platform.common.core.exception.BusinessException rejected) { return false; }
                    }));
                }
                try {
                    Thread.sleep(1200);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
                cleanup().confirm("custom-complete", "1.0.0", preview.path("id").asText());
            });
            for (Future<Boolean> result : results) {
                assertThat(result.get(30, TimeUnit.SECONDS)).isFalse();
            }
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> versions.publish(child.path("strategyId").asText(), "2.0.0", 0))
                .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
            assertThat(identities().get(parent).revision()).isZero();
            assertThat(identities().get(parent).status()).isEqualTo("INACTIVE");
        } finally {
            workers.shutdownNow();
        }
    }

    /** Real H market work holds account/instance rows; S conflicts must release the gate immediately. */
    @Test
    void g5SlowHRemoteDoesNotFreezeBindInvalidateRuntimeOrUnrelatedCleanup() throws Exception {
        slowHRemoteDoesNotFreezeIndependentS(false);
    }

    /** Adoption holds the same rows while reading the real published calendar through A. */
    @Test
    void g5SlowHAdoptionDoesNotFreezeBindInvalidateClaimOrUnrelatedCleanup() throws Exception {
        slowHRemoteDoesNotFreezeIndependentS(true);
    }

    private void slowHRemoteDoesNotFreezeIndependentS(boolean adopting) throws Exception {
        JsonNode publication = g3Publication("g5-slow-h", false);
        String account = hAccount("g5-slow", "one", "1000.00");
        StrategyInstanceView instance = hBind(publication, account, "g5-slow", "one");
        String decision = hDecision(instance.id(), "2026-12-23T09:14:00");
        if (!adopting) {
            history().adopt(hc("g5-slow", "one", "2026-12-23T09:14:00"), account, decision);
            history().advance(hc("g5-slow", "one", "2026-12-23T09:15:00"), account);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_position WHERE account_id=? AND quantity>0",
                Integer.class, account)).isEqualTo(2);
        }
        StrategyEventView queued = runtime().trigger(instance.id(), "EXIT_RISK", java.time.LocalDateTime.parse("2026-12-23T09:14:00"), "HISTORICAL");
        JsonNode independent = independentCleanupPreview();
        ExecutorService worker = Executors.newFixedThreadPool(2);
        g4RemoteEntered = new java.util.concurrent.CountDownLatch(1);
        g4RemoteRelease = new java.util.concurrent.CountDownLatch(1);
        g5HoldCalendar = adopting;
        Future<?> slow = worker.submit(() -> {
            if (adopting) {
                assertThat(history().adopt(hc("g5-slow", "one", "2026-12-23T09:14:00"), account, decision)
                    .path("executionStatus").asText()).isEqualTo("PENDING_WINDOW");
            } else {
                history().advance(hc("g5-slow", "one", "2026-12-24T09:14:00"), account);
            }
        });
        try {
            assertThat(g4RemoteEntered.await(10, TimeUnit.SECONDS)).as("production H reached its real remote read while retaining H rows").isTrue();
            assertBusy(worker, () -> hBind(publication, account, "g5-slow", "one"));
            assertBusy(worker, () -> runtime().control(instance.id(), instance.revision(), false));
            assertBusy(worker, () -> { runtime().execute(queued.id()); return null; });
            assertThat(runtime().event(queued.id()).status()).isEqualTo("PENDING");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_run WHERE event_id=?", Integer.class, queued.id())).isZero();
            assertBusy(worker, () -> {
                history().invalidate(hc("g5-slow", "one", "2026-12-23T09:15:00"), account);
                return null;
            });
            Future<JsonNode> cleaned = worker.submit(() -> cleanup().confirm("custom-complete", "2.0.0", independent.path("id").asText()));
            assertThat(cleaned.get(3, TimeUnit.SECONDS).path("confirmedAt").isNull()).isFalse();
            assertThat(slow.isDone()).as("unrelated cleanup completed before slow H was released").isFalse();
            assertThat(runtime().instance(instance.id()).status()).isEqualTo("RUNNING");
            assertThat(sql.queryForObject("SELECT active FROM research_historical_binding WHERE account_id=?", Boolean.class, account)).isTrue();
        } finally {
            g4RemoteRelease.countDown();
            try { slow.get(30, TimeUnit.SECONDS); }
            finally {
                g4RemoteEntered = null;
                g4RemoteRelease = null;
                g5HoldCalendar = false;
                worker.shutdownNow();
                assertThat(worker.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
            }
        }
        runtime().cancel(queued.id());
        if (adopting) {
            history().advance(hc("g5-slow", "one", "2026-12-23T09:15:00"), account);
            history().advance(hc("g5-slow", "one", "2026-12-24T09:14:00"), account);
        }
        assertThat(hDecision(instance.id(), "2026-12-24T09:14:00")).isNotBlank();
    }

    /** Account-only and binding-only contention cover admission/restart as well as invalidation. */
    @Test
    void g5BusyHRowsRejectAdmissionAndControlWithoutPartialChanges() throws Exception {
        JsonNode publication = g3Publication("g5-busy-h", false);
        String account = hAccount("g5-busy", "one", "1000.00");
        StrategyInstanceView running = hBind(publication, account, "g5-busy", "one");
        StrategyInstanceView stopped = runtime().control(running.id(), running.revision(), false);
        String unbound = hAccount("g5-admission", "one", "1000.00");
        sql.execute("CREATE TRIGGER g5_admission_failure BEFORE INSERT ON research_strategy_instance FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='isolated S admission rollback'");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> hBind(publication, unbound, "g5-admission", "one"))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        } finally { sql.execute("DROP TRIGGER g5_admission_failure"); }
        assertThat(sql.queryForObject("SELECT instance_id FROM research_historical_binding WHERE account_id=?", String.class, unbound)).isNull();
        JsonNode independent = independentCleanupPreview();
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            for (String table : List.of("research_account", "research_historical_binding")) {
                String key = table.equals("research_account") ? "id" : "account_id";
                try (java.sql.Connection holder = DriverManager.getConnection(jdbcUrl(), "root", "")) {
                    holder.setAutoCommit(false);
                    try (java.sql.PreparedStatement lock = holder.prepareStatement("SELECT * FROM " + table + " WHERE " + key + " IN (?,?) FOR UPDATE")) {
                        lock.setString(1, account);
                        lock.setString(2, unbound);
                        try (java.sql.ResultSet row = lock.executeQuery()) { assertThat(row.next()).isTrue(); }
                        assertBusy(worker, () -> hBind(publication, account, "g5-busy", "one"));
                        assertBusy(worker, () -> runtime().control(stopped.id(), stopped.revision(), true));
                        assertBusy(worker, () -> runtime().create(new com.exchange.platform.research.api.request.StrategyInstanceCreateRequest(
                            publication.path("strategyId").asText(), "1.0.0", "HISTORICAL_BACKTEST", unbound, "one",
                            json.valueToTree(Map.of("DECISION", "09:14:00", "EXIT_RISK", "09:14:00")))));
                        assertBusy(worker, () -> {
                            history().invalidate(hc("g5-busy", "one", "2026-12-23T09:14:00"), account);
                            return null;
                        });
                        Future<JsonNode> preview = worker.submit(() -> cleanup().preview("custom-complete", "2.0.0"));
                        assertThat(preview.get(3, TimeUnit.SECONDS).at("/impact/canClean").asBoolean()).isTrue();
                    } finally { holder.rollback(); }
                }
            }
            assertThat(runtime().instance(stopped.id()).revision()).isEqualTo(stopped.revision());
            assertThat(sql.queryForObject("SELECT active FROM research_historical_binding WHERE account_id=?", Boolean.class, account)).isTrue();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_instance", Integer.class)).isEqualTo(1);
            cleanup().confirm("custom-complete", "2.0.0", independent.path("id").asText());
            StrategyInstanceView resumed = runtime().control(stopped.id(), stopped.revision(), true);
            assertThat(resumed.status()).isEqualTo("RUNNING");
        } finally {
            worker.shutdownNow();
            assertThat(worker.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private JsonNode independentCleanupPreview() throws Exception {
        ObjectNode document = g4UploadDocument().put("version", "2.0.0").put("templateCode", "g5-unrelated");
        byte[] source = new String(java.util.Base64.getDecoder().decode(document.path("sourceBase64").asText()), StandardCharsets.UTF_8)
            .replace("'version': '1.0.0'", "'version': '2.0.0'").getBytes(StandardCharsets.UTF_8);
        document.put("sourceBase64", java.util.Base64.getEncoder().encodeToString(source));
        document.put("expectedDigest", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source)));
        JsonNode admitted = g4Upload(document);
        assertThat(admitted.path("code").asInt()).as(admitted.toString()).isZero();
        JsonNode preview = cleanup().preview("custom-complete", "2.0.0");
        assertThat(preview.at("/impact/canClean").asBoolean()).isTrue();
        return preview;
    }

    private void assertBusy(ExecutorService worker, java.util.concurrent.Callable<?> action) throws Exception {
        Future<?> result = worker.submit(() -> {
            org.assertj.core.api.Assertions.assertThatThrownBy(action::call)
                .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class)
                .hasMessageContaining("HISTORICAL_STATE_BUSY");
        });
        result.get(3, TimeUnit.SECONDS);
    }


    /** Resolve the real B application from the isolated research context. */
    private com.exchange.platform.research.service.BacktestTaskService backtests() {
        return research.getBean(com.exchange.platform.research.service.BacktestTaskService.class);
    }

    /** Fixed published identity and exact money, independent of H/P objects. */
    private ObjectNode b01Request(JsonNode publication, String key) {
        return json.createObjectNode().put("requestKey", key).put("strategyId", publication.path("strategyId").asText())
                .put("version", publication.path("version").asText()).put("startDate", "2026-12-22")
                .put("endDate", "2026-12-23").put("initialCapital", "9007199254740993.01");
    }

    /** B -> production S/A/M -> MySQL; it must remain independent of all investment objects. */
    @Test
    void b01FixedConfigurationOriginalAndSideEffectBoundaries() throws Exception {
        JsonNode publication = hPublication("b01-fixed", "0.5", List.of("000001.SZ"));
        ObjectNode request = b01Request(publication, "b01-fixed-key");
        com.exchange.platform.research.api.response.BacktestTaskView saved = backtests().create(request);
        assertThat(saved.status()).isEqualTo("CONFIGURED");
        assertThat(saved.request()).isEqualTo(request);
        assertThat(saved.plan().path("versions").path(publication.path("id").asText()).path("snapshot"))
                .isEqualTo(publication.path("snapshot"));
        assertThat(saved.plan().at("/environment/initialCapital").asText()).isEqualTo("9007199254740993.01");
        assertThat(saved.plan().path("tradingDays").toString()).isEqualTo("[\"2026-12-22\",\"2026-12-23\"]");
        assertThat(saved.observation().path("historicalExecutionReady").asBoolean()).isFalse();
        assertThat(saved.observation().path("historicalContentCoverage").asText()).isEqualTo("UNVERIFIED");
        assertThat(backtests().list(1, 1).total()).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference", Integer.class))
                .isEqualTo(1);
        release(publication.path("strategyId").asText(), "2.0.0", 0);
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"timeout\"}");
        assertThat(backtests().get(saved.id())).isEqualTo(saved);
        assertThat(backtests().create(request)).isEqualTo(saved);
        assertThat(backtests().check(saved.id()).path("dependenciesAvailable").asBoolean()).isFalse();
        assertThat(backtests().get(saved.id())).isEqualTo(saved);
        for (String table : List.of("research_portfolio", "research_account", "research_strategy_instance",
                "research_strategy_event",
                "research_strategy_run", "research_strategy_decision", "research_account_order")) {
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).as(table).isZero();
        }
    }

    /** Database gate and unique key handle repeated concurrent creates; different content conflicts. */
    @Test
    void b01ConcurrentIdempotencyAndReferenceFailureRollback() throws Exception {
        JsonNode publication = hPublication("b01-concurrent", "0.5", List.of("000001.SZ"));
        ObjectNode request = b01Request(publication, "b01-concurrent-key");
        java.util.concurrent.ExecutorService worker = Executors.newFixedThreadPool(3);
        try {
            List<Future<com.exchange.platform.research.api.response.BacktestTaskView>> futures = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                futures.add(worker.submit(() -> backtests().create(request)));
            }
            String id = futures.get(0).get(30, TimeUnit.SECONDS).id();
            for (Future<com.exchange.platform.research.api.response.BacktestTaskView> future : futures) {
                assertThat(future.get(30, TimeUnit.SECONDS).id()).isEqualTo(id);
            }
        } finally {
            worker.shutdownNow();
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference", Integer.class))
                .isEqualTo(1);
        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> backtests().create(request.deepCopy().put("initialCapital", "1.00")))
                .hasMessageContaining("创建身份");
        sql.execute(
                "CREATE TRIGGER b01_fail BEFORE INSERT ON research_backtest_artifact_reference FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='isolated rollback'");
        try {
            org.assertj.core.api.Assertions
                    .assertThatThrownBy(
                            () -> backtests().create(request.deepCopy().put("requestKey", "b01-rollback-key")))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            sql.execute("DROP TRIGGER b01_fail");
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference", Integer.class))
                .isEqualTo(1);
    }

    /** Actual uploaded child and builtin composite close all B digest references even after S is inactive. */
    @Test
    void b01TransitiveSharedDigestProtectsInactiveTasksAndStalePreview() throws Exception {
        JsonNode child = g3Publication("b01-child", false);
        JsonNode parent = compositePublication(child, "b01-child", "b01-parent", "0.5");
        String originalDigest = implementations().get("custom-complete", "1.0.0").digest();
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        JsonNode oldPreview = cleanup().preview("custom-complete", "1.0.0");
        assertThat(oldPreview.at("/impact/canClean").asBoolean()).isTrue();
        com.exchange.platform.research.api.response.BacktestTaskView task = backtests()
                .create(b01Request(parent, "b01-composite-key"));
        JsonNode impact = cleanup().preview("custom-complete", "1.0.0");
        assertThat(impact.at("/impact/backtestTasks/0/id").asText()).isEqualTo(task.id());
        assertThat(impact.at("/impact/canClean").asBoolean()).isFalse();
        assertThat(impact.at("/impact/blockers").toString()).contains("BACKTESTTASKS");
        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> cleanup().confirm("custom-complete", "1.0.0", oldPreview.path("id").asText()))
                .hasMessageContaining("变化");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference WHERE task_id=?",
                Integer.class, task.id())).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference WHERE digest=?",
                Integer.class, originalDigest)).isEqualTo(1);
        assertThat(backtests().get(task.id()).plan().path("versions").size()).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
        // A second implementation identity cannot bypass the digest-level B reference.
        sql.update(
                "INSERT INTO research_strategy_implementation_version SELECT 'B01-SHARED','b01-shared',version,name,source,kind,stage,digest,declaration_json,registration_check_json,created_at FROM research_strategy_implementation_version WHERE digest=?",
                originalDigest);
        assertThat(cleanup().preview("b01-shared", "1.0.0").at("/impact/canClean").asBoolean()).isFalse();
    }

    /** Real cleanup before the gate-held local recheck wins; creation must roll back completely. */
    @Test
    void b01CleanupAndCreationRaceHasAtMostOneWinner() throws Exception {
        JsonNode publication = g3Publication("b01-race", false);
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
        java.util.concurrent.ExecutorService worker = Executors.newFixedThreadPool(2);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        try {
            Future<Boolean> created = worker.submit(() -> {
                start.await();
                try {
                    backtests().create(b01Request(publication, "b01-race-key"));
                    return true;
                } catch (RuntimeException conflict) {
                    return false;
                }
            });
            Future<Boolean> cleaned = worker.submit(() -> {
                start.await();
                try {
                    cleanup().confirm("custom-complete", "1.0.0", preview.path("id").asText());
                    return true;
                } catch (RuntimeException conflict) {
                    return false;
                }
            });
            start.countDown();
            boolean a = created.get(30, TimeUnit.SECONDS);
            boolean b = cleaned.get(30, TimeUnit.SECONDS);
            assertThat(a ^ b).as("exactly one outcome: configured with retained bytes, or cleaned without task")
                    .isTrue();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class))
                    .isEqualTo(a ? 1 : 0);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference", Integer.class))
                    .isEqualTo(a ? 1 : 0);
            if (b) {
                org.assertj.core.api.Assertions
                        .assertThatThrownBy(() -> backtests().create(b01Request(publication, "b01-after-clean")))
                        .isInstanceOf(RuntimeException.class);
            }
        } finally {
            worker.shutdownNow();
        }
    }

    /** Invalid calendars and malformed optional benchmark identity cannot become a saved success. */
    @Test
    void b01MissingCalendarBrokenChainUnknownBenchmarkAndProtocolReject() throws Exception {
        JsonNode publication = hPublication("b01-boundaries", "0.5", List.of("000001.SZ"));
        ObjectNode request = b01Request(publication, "b01-boundary-key");
        for (String key : List.of("owner", "snapshot", "accountId", "parameters", "backtestType")) {
            JsonNode response = b01Http("", request.deepCopy().put(key, "forged"));
            assertThat(response.path("code").asInt()).as(key).isEqualTo(40001);
        }
        assertThat(b01Http("", request.deepCopy().put("benchmarkCode", "missing-index")).path("code").asInt())
                .isNotZero();
        sql.update("UPDATE md_market_trade_cal SET pretrade_date='2026-12-18' WHERE cal_date='2026-12-23'");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> backtests().create(request))
                .hasMessageContaining("日历");
        sql.update("DELETE FROM md_market_trade_cal WHERE cal_date='2026-12-23'");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> backtests().create(request))
                .hasMessageContaining("日历");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isZero();
    }

    /** Both STAGE and COMPLETE retain original input requirements; known legacy no-algorithm builds reject. */
    @Test
    void b01StageModeAndOldBuildRefusal() throws Exception {
        hPublication("b01-stage-seed", "0.5", List.of("000001.SZ"));
        JsonNode stage = executableStages("b01-stages", Map.of());
        com.exchange.platform.research.api.response.BacktestTaskView saved = backtests()
                .create(b01Request(stage, "b01-stages-key"));
        assertThat(saved.plan().path("versions").path(stage.path("id").asText()).at("/snapshot/raw/mode").asText())
                .isEqualTo("STAGE");
        registerImplementations();
        for (String code : List.of("template-selection", "template-timing", "template-position",
                "template-exit-risk")) {
            registerTemplate(code);
        }
        registerTemplate("template-complete");
        JsonNode old = createComplete("b01-legacy", "template-complete", Map.of("universe", List.of("000001.SZ")));
        JsonNode published = release(old.path("id").asText(), "1.0.0", 0).path("data");
        assertThat(published.path("id").asText()).isNotBlank();
        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> backtests().create(b01Request(published, "b01-legacy-key")))
                .hasMessageContaining("原声明版本没有固定投资算法");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isEqualTo(1);
    }

    /** Production B HTTP envelope for strict external request validation. */
    private JsonNode b01Http(String suffix, Object body) throws Exception {
        return json.readTree(http.postForObject(root().replace("strategy-templates", "backtest-tasks") + suffix, body,
                String.class));
    }

    /** Real Chrome -> Vite -> Gateway -> B -> S/A/M -> MySQL original reload. */
    @Test
    void b01BrowserCreatesAndReloadsFixedTaskThroughGateway() throws Exception {
        JsonNode publication = hPublication("b01-browser", "0.5", List.of("000001.SZ"));
        String strategyId = publication.path("strategyId").asText();
        com.exchange.platform.research.service.StrategyIdentityService identities =
                research.getBean(com.exchange.platform.research.service.StrategyIdentityService.class);
        for (int patch = 1; patch <= 20; patch++) {
            com.exchange.platform.research.api.response.StrategyView identity = identities.get(strategyId);
            ObjectNode draft = (ObjectNode) identity.draft().deepCopy();
            ((ObjectNode) draft.at("/template/values")).put("target-exposure",
                    new java.math.BigDecimal(patch).movePointLeft(2).toPlainString());
            identities.update(strategyId, new com.exchange.platform.research.api.request.StrategySaveRequest(
                    identity.code(), identity.name(), identity.description(), identity.styleTags(), identity.methodTags(),
                    draft, identity.revision()));
            assertThat(release(strategyId, "1.0." + patch, patch).path("code").asInt()).isZero();
        }
        executableComplete("b01-browser-other", "template-complete",
                Map.of("universe", List.of("000001.SZ"), "target-exposure", "0.5"));
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_version WHERE strategy_id=?",
                Integer.class, strategyId)).isEqualTo(21);
        int gatewayPort = freePort();
        int frontendPort = freePort();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath()
                .normalize();
        assertThat(gatewayJar).exists();
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
                "-jar", gatewayJar.toString(),
                "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
                "--spring.cloud.gateway.globalcors.cors-configurations.[/**].allowedOrigins[0]=http://127.0.0.1:"
                        + frontendPort,
                "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + researchPort);
        Process gateway = builder.redirectErrorStream(true)
                .redirectOutput(directory.resolve("b01-gateway.log").toFile()).start();
        processes.add(gateway);
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class)
                    .getStatusCode().is2xxSuccessful());
            Path result = directory.resolve("b01-browser-result.json");
            ProcessBuilder browser = new ProcessBuilder("node", "--test", "tests/backtest-task.browser.cjs")
                    .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browser.environment().put("STRATEGY_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browser.environment().put("STRATEGY_E2E_RESULT_FILE", result.toString());
            browser.environment().put("STRATEGY_FRONTEND_PORT", Integer.toString(frontendPort));
            Process node = browser.redirectErrorStream(true)
                    .redirectOutput(directory.resolve("b01-browser.log").toFile()).start();
            processes.add(node);
            assertThat(node.waitFor(140, TimeUnit.SECONDS)).isTrue();
            assertThat(node.exitValue()).as(Files.readString(directory.resolve("b01-browser.log"))).isZero();
            JsonNode browserResult = json.readTree(Files.readString(result));
            String id = browserResult.path("id").asText();
            assertThat(browserResult.path("versionCount").asInt()).isEqualTo(21);
            assertThat(browserResult.path("raceScenarios").size()).isEqualTo(4);
            assertThat(backtests().get(id).request().path("version").asText()).isEqualTo("1.0.20");
            assertThat(backtests().get(id).plan().path("versions").path(
                    browserResult.path("fixedVersionId").asText()).path("snapshot"))
                    .isEqualTo(browserResult.path("fixedSnapshot"));
            assertThat(backtests().get(id).request().path("initialCapital").asText()).isEqualTo("9007199254740993.01");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isEqualTo(1);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
        } finally {
            stop(gateway);
        }
    }

    /** Optional benchmark identity is resolved at the old interval, not at machine current date. */
    @Test
    void b01OptionalHistoricalBenchmarkAndMissingCoverageRemainExplicit() throws Exception {
        JsonNode publication = hPublication("b01-benchmark", "0.5", List.of("000001.SZ"));
        sql.update("DELETE FROM md_market_asset_index");
        sql.update(
                "INSERT INTO md_market_asset_index(asset_code,asset_name,launch_date,end_date) VALUES('B01.TEST','Historical benchmark','2020-01-01','2026-12-24')");
        sql.update(
                "INSERT INTO md_sync_batch(master_data_type,dataset_code,sync_type,status,published_at) VALUES('MARKET_ASSET_INDEX','B01_ISOLATED','FULL','PUBLISHED',NOW())");
        byte[] coverage = Files.readAllBytes(directory.resolve("runner-coverage.json"));
        Files.deleteIfExists(directory.resolve("runner-coverage.json"));
        ObjectNode request = b01Request(publication, "b01-benchmark-key").put("benchmarkCode", "B01.TEST");
        request.put("startDate", "2026-12-19");
        JsonNode preview = backtests().validate(request);
        assertThat(preview.at("/observation/sourceCoverage/status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(preview.at("/observation/configurationValid").asBoolean()).isTrue();
        assertThat(preview.at("/observation/dependenciesAvailable").asBoolean()).isFalse();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isZero();
        assertThat(b01Http("", request).path("code").asInt()).isEqualTo(50301);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference", Integer.class)).isZero();
        Files.write(directory.resolve("runner-coverage.json"), coverage);
        com.exchange.platform.research.api.response.BacktestTaskView task = backtests().create(request);
        assertThat(task.plan().at("/environment/benchmark/targetCode").asText()).isEqualTo("B01.TEST");
        assertThat(task.plan().at("/environment/startDate").asText()).isEqualTo("2026-12-19");
        assertThat(task.plan().path("tradingDays").get(0).asText()).isEqualTo("2026-12-21");
        assertThat(task.observation().path("historicalExecutionReady").asBoolean()).isFalse();
        sql.update("DELETE FROM md_market_asset_index");
        JsonNode current = backtests().check(task.id());
        assertThat(current.path("configurationValid").asBoolean()).isTrue();
        assertThat(current.path("dependenciesAvailable").asBoolean()).isFalse();
        assertThat(backtests().get(task.id())).isEqualTo(task);
    }

    /** A queued B create rejects after cleanup wins; the wait may occur at the earlier static-operation pin. */
    @Test
    void b01QueuedCreationRechecksRetainedBytesAfterCleanupCommits() throws Exception {
        JsonNode publication = g3Publication("b01-queued", false);
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        List<Future<Boolean>> results = new ArrayList<>();
        org.springframework.transaction.support.TransactionTemplate tx = new org.springframework.transaction.support.TransactionTemplate(
                research.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        try {
            tx.executeWithoutResult(status -> {
                research.getBean(com.exchange.platform.research.mapper.StrategyArtifactCleanupMapper.class)
                        .lockArtifactGate();
                results.add(worker.submit(() -> {
                    try {
                        backtests().create(b01Request(publication, "b01-queued-key"));
                        return true;
                    } catch (com.exchange.platform.common.core.exception.BusinessException rejected) {
                        return false;
                    }
                }));
                try {
                    waitFor(() -> sql.queryForObject(
                            "SELECT COUNT(*) FROM performance_schema.data_lock_waits w JOIN performance_schema.data_locks l ON l.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID WHERE l.OBJECT_NAME='research_strategy_artifact_gate'",
                            Integer.class) > 0);
                } catch (Exception failure) {
                    throw new IllegalStateException(failure);
                }
                cleanup().confirm("custom-complete", "1.0.0", preview.path("id").asText());
            });
            assertThat(results.get(0).get(30, TimeUnit.SECONDS)).isFalse();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isZero();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference", Integer.class))
                    .isZero();
        } finally {
            worker.shutdownNow();
        }
    }

    /** Cleanup wins after all real preparation, so only the final local gate can reject the new reference. */
    @Test
    void b01FinalGateRejectsCleanupAfterRemotePreparation() throws Exception {
        JsonNode publication = g3Publication("b01-final-gate", false);
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
        assertThat(preview.at("/impact/canClean").asBoolean()).isTrue();
        org.springframework.transaction.PlatformTransactionManager actualManager = research.getBean(
                org.springframework.transaction.PlatformTransactionManager.class);
        java.util.concurrent.CountDownLatch prepared = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch cleaned = new java.util.concurrent.CountDownLatch(1);
        org.springframework.transaction.PlatformTransactionManager observedManager =
                new org.springframework.transaction.PlatformTransactionManager() {
                    /** Pause only B's final transaction entry, after real S/A/M/Python preparation returns. */
                    @Override
                    public org.springframework.transaction.TransactionStatus getTransaction(
                            org.springframework.transaction.TransactionDefinition definition) {
                        assertThat(definition.getIsolationLevel()).isEqualTo(
                                org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
                        prepared.countDown();
                        try {
                            assertThat(cleaned.await(30, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(interrupted);
                        }
                        return actualManager.getTransaction(definition);
                    }

                    /** Commit uses the production transaction manager unchanged. */
                    @Override
                    public void commit(org.springframework.transaction.TransactionStatus status) {
                        actualManager.commit(status);
                    }

                    /** Rollback uses the production transaction manager unchanged. */
                    @Override
                    public void rollback(org.springframework.transaction.TransactionStatus status) {
                        actualManager.rollback(status);
                    }
                };
        com.exchange.platform.research.service.BacktestTaskService observed =
                new com.exchange.platform.research.service.impl.BacktestTaskServiceImpl(
                        research.getBean(com.exchange.platform.research.mapper.BacktestTaskMapper.class),
                        research.getBean(com.exchange.platform.research.service.StrategyVersionService.class),
                        research.getBean(com.exchange.platform.research.service.StrategyRunnerService.class),
                        research.getBean(com.exchange.platform.research.service.support.StrategyRunnerCompiler.class),
                        research.getBean(com.exchange.platform.research.service.support.PublishedTradingCalendar.class),
                        research.getBean(com.exchange.platform.research.service.support.TradingDayWindow.class),
                        research.getBean(com.exchange.platform.research.service.support.AccountBenchmarkResolver.class),
                        research.getBean(com.exchange.platform.research.service.support.StrategyRunnerSources.class),
                        research.getBean(ObjectMapper.class), research.getBean(java.time.Clock.class), observedManager, "0.00");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<?> creation = worker.submit(() -> org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> observed.create(b01Request(publication, "b01-final-gate-key")))
                    .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class)
                    .hasMessageContaining("ARTIFACT_CLEANED_OR_MISSING"));
            assertThat(prepared.await(30, TimeUnit.SECONDS)).as("all remote preparation returned").isTrue();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isZero();
            cleanup().confirm("custom-complete", "1.0.0", preview.path("id").asText());
            assertThat(cleanup().preview("custom-complete", "1.0.0").at("/impact/cleaned").asBoolean()).isTrue();
            cleaned.countDown();
            creation.get(30, TimeUnit.SECONDS);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isZero();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference", Integer.class))
                    .isZero();
        } finally {
            cleaned.countDown();
            worker.shutdownNow();
        }
    }

    /** Existing candidate admission rejects unsupported SDK dependencies before any fixed B reference. */
    @Test
    void b01KnownUnsupportedCustomInputIsRejectedBeforeNewReference() throws Exception {
        hPublication("b01-sdk-seed", "0.5", List.of("000001.SZ"));
        ObjectNode upload = g4UploadDocument();
        byte[] bytes = new String(java.util.Base64.getDecoder().decode(upload.path("sourceBase64").asText()),
                StandardCharsets.UTF_8)
                .replace("'code': 'market-assets'", "'code': 'metric-series'").getBytes(StandardCharsets.UTF_8);
        upload.put("sourceBase64", java.util.Base64.getEncoder().encodeToString(bytes));
        upload.put("expectedDigest", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        JsonNode admission = g4Upload(upload);
        assertThat(admission.path("code").asInt()).as(admission.toString()).isNotZero();
        assertThat(admission.path("message").asText()).contains("受限接入检查未通过");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isZero();
    }

    /** Development registration is a third real fixed source, with no B-owned copy or execution. */
    @Test
    void b01DevelopmentFixedConfigurationRetainsOriginalDeclaration() throws Exception {
        JsonNode publication = g3Publication("b01-development", false, true);
        com.exchange.platform.research.api.response.BacktestTaskView saved = backtests()
                .create(b01Request(publication, "b01-development-key"));
        assertThat(implementations().get("custom-complete", "1.0.0").source()).isEqualTo("DEVELOPMENT");
        assertThat(saved.plan().path("versions").path(publication.path("id").asText()).path("snapshot"))
                .isEqualTo(publication.path("snapshot"));
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference WHERE task_id=?",
                Integer.class, saved.id())).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_run", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
    }

    /** A complete published weekend is not a substitute for an executable trading-day set. */
    @Test
    void b01ClosedOnlyIntervalRejectsWithoutMovingOriginalEndpoints() throws Exception {
        JsonNode publication = hPublication("b01-closed", "0.5", List.of("000001.SZ"));
        ObjectNode request = b01Request(publication, "b01-closed-key")
                .put("startDate", "2026-12-19").put("endDate", "2026-12-20");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> backtests().create(request))
                .hasMessageContaining("请求区间没有交易日");
        assertThat(request.path("startDate").asText()).isEqualTo("2026-12-19");
        assertThat(request.path("endDate").asText()).isEqualTo("2026-12-20");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_artifact_reference", Integer.class))
                .isZero();
    }
    /** Resolve the production B orchestrator; test drivers do not implement its event loop. */
    private com.exchange.platform.research.service.BacktestExecutionService b02() {
        return research.getBean(com.exchange.platform.research.service.BacktestExecutionService.class);
    }

    /** Original-plan start with server-owned attempt identity. */
    private com.exchange.platform.research.api.response.BacktestAttemptView b02Start(String task, String key) {
        return b02().start(task, json.createObjectNode().put("requestKey", key));
    }

    /** Production B clock -> fixed S -> H fills -> snapshots/INITIAL returns and offline originals. */
    @Test
    void b02HistoricalClockNoncashAndOriginalReceipts() throws Exception {
        JsonNode p = hPublication("b02-clock", "0.5", List.of("000001.SZ"));
        sql.update("UPDATE type_exchange_data.h_price SET close=11 WHERE trade_date='2026-12-23'");
        String task = backtests().create(b01Request(p, "b02-clock-task").put("initialCapital", "1000.00")).id();
        com.exchange.platform.research.api.response.BacktestAttemptView accepted = b02Start(task, "b02-clock-start");
        assertThat(accepted.status()).isEqualTo("QUEUED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
        b02().work();
        com.exchange.platform.research.api.response.BacktestAttemptView done = b02().get(task, accepted.id());
        assertThat(done.status()).as(done.toString()).isEqualTo("SUCCEEDED");
        assertThat(done.completedDays()).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE status='FILLED'", Integer.class))
                .isEqualTo(1);
        assertThat(sql.queryForObject("SELECT quantity FROM research_account_position WHERE account_id=?", String.class,
                done.accountId())).startsWith("50.");
        assertThat(sql.queryForObject("SELECT effective_date FROM research_account_execution WHERE execution_status='COMPLETED'",
                String.class)).isEqualTo("2026-12-23");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot WHERE account_id=?", Integer.class,
                done.accountId())).isEqualTo(2);
        String result = sql.queryForObject("SELECT result_json FROM research_account_return WHERE id=?", String.class, done.returnId());
        assertThat(json.readTree(result).at("/summary/intervalReturn").asText()).isEqualTo("0.050000000000000000");
        assertThat(sql.queryForObject("SELECT active FROM research_historical_binding WHERE account_id=?", Boolean.class,
                done.accountId())).isFalse();
        assertThat(b02().events(task, done.id(), 1, 100).total()).isGreaterThan(20);
        assertThat(b02Start(task, "b02-clock-start").id()).isEqualTo(done.id());
        String other = backtests().create(b01Request(p, "b02-other-task")).id();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b02().get(other, done.id())).hasMessageContaining("不属于");
        sql.update("DELETE FROM type_exchange_data.h_price");
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        assertThat(b02().get(task, done.id())).isEqualTo(done);
        assertThat(b02().events(task, done.id(), 1, 100).records().toString()).contains("snapshotId", "strategyRunId", "decisionId");
        assertThat(backtests().get(task).status()).isEqualTo("SUCCEEDED");
    }

    /** Resolve production result management; no replacement accounting or calculation service. */
    private com.exchange.platform.research.service.BacktestResultService b06() {
        return research.getBean(com.exchange.platform.research.service.BacktestResultService.class);
    }

    /** Real B/S/H/Python execution and original analysis provide explicit matrix identities. */
    private ObjectNode b06Run(JsonNode publication, String key, boolean singleDay) {
        ObjectNode request = b01Request(publication, key + "-task").put("initialCapital", singleDay ? "2000.00" : "1000.00");
        if (singleDay) {
            request.put("endDate", "2026-12-22");
        }
        return b06Execute(request, key);
    }

    /** Execute an explicitly prepared fixed B request through production services. */
    private ObjectNode b06Execute(ObjectNode request, String key) {
        String task = backtests().create(request).id();
        String attempt = b02Start(task, key + "-start").id();
        b02().work();
        assertThat(b02().get(task, attempt).status()).as(b02().get(task, attempt).toString()).isEqualTo("SUCCEEDED");
        JsonNode original = b04().form(task, attempt);
        return json.createObjectNode().put("taskId", task).put("attemptId", attempt)
                .put("analysisId", original.path("id").asText());
    }

    /** Original values, automatic labels, exact AND filtering and unavailable matrix cells. */
    @Test
    void b06OriginalLabelsFiltersAndComparison() throws Exception {
        JsonNode publication = hPublication("b06-original", "0.5", List.of("000001.SZ"));
        sql.update("UPDATE type_exchange_data.h_price SET close=11 WHERE trade_date='2026-12-23'");
        ObjectNode one = b06Run(publication, "b06-original-one", false);
        JsonNode newer = release(publication.path("strategyId").asText(), "1.0.1", 0).path("data");
        assertThat(newer.path("version").asText()).isEqualTo("1.0.1");
        sql.update("INSERT INTO md_market_asset_index(asset_code,asset_name,launch_date,end_date) VALUES('B06.TEST','Fixed B6 index','2020-01-01','2026-12-24')");
        sql.update("INSERT INTO md_sync_batch(master_data_type,dataset_code,sync_type,status,published_at) VALUES('MARKET_ASSET_INDEX','B06_INDEX','FULL','PUBLISHED',NOW())");
        ObjectNode secondRequest = b01Request(newer, "b06-original-two-task").put("initialCapital", "2000.00")
                .put("endDate", "2026-12-22").put("benchmarkCode", "B06.TEST");
        ObjectNode two = b06Execute(secondRequest, "b06-original-two");
        String task = one.path("taskId").asText();
        String attempt = one.path("attemptId").asText();
        JsonNode original = b06().get(task, attempt);
        JsonNode savedAnalysis = original.path("analysis");
        assertThat(savedAnalysis.at("/result/metrics/cumulativeReturn/value").asText()).isEqualTo("0.050000000000000000");
        ObjectNode labels = json.createObjectNode().put("revision", 0);
        labels.putArray("labels").add("研究甲").add("精确结果");
        JsonNode annotation = b06().labels(task, attempt, labels);
        assertThat(annotation.path("revision").asLong()).isEqualTo(1);
        assertThat(b06().labels(task, attempt, labels)).isEqualTo(annotation);
        assertThat(b06().get(task, attempt).path("analysis")).isEqualTo(savedAnalysis);
        assertThat(b06().get(task, attempt).path("configuration")).isEqualTo(original.path("configuration"));
        assertThat(b06().get(task, attempt).path("automaticLabels")).isEqualTo(original.path("automaticLabels"));
        for (JsonNode automatic : original.path("automaticLabels")) {
            assertThat(b06().list(1, 20, task, null, null, null, null, automatic.asText()).total()).isEqualTo(1);
        }
        assertThat(b06().list(1, 20, task, null, null, null, null, "规则:forged").total()).isZero();
        assertThat(b06().list(1, 1, null, "SUCCEEDED", publication.path("strategyId").asText(), publication.path("id").asText(), "研究甲", null).total()).isEqualTo(1);
        assertThat(b06().list(1, 1, null, "SUCCEEDED", null, null, null, null).total()).isEqualTo(2);
        assertThat(b06().list(2, 1, null, null, null, null, null, null).records()).hasSize(1);
        assertThat(b06().list(Integer.MAX_VALUE, 100, null, null, null, null, null, null).records()).isEmpty();
        assertThat(b06().list(1, 20, two.path("taskId").asText(), null, null, null, "研究甲", null).total()).isZero();
        ObjectNode selection = json.createObjectNode();
        selection.putArray("results").add(one).add(two);
        JsonNode matrix = b06().compare(selection);
        assertThat(matrix.at("/columns/0/metrics/cumulativeReturn/value").asText()).isEqualTo("0.050000000000000000");
        assertThat(matrix.at("/columns/1/metrics/annualizedReturn/value").isNull()).isTrue();
        assertThat(matrix.at("/columns/1/metrics/annualizedReturn/status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(matrix.at("/columns/0/basis/samples/returnSamples").asInt()).isEqualTo(2);
        assertThat(matrix.at("/columns/1/basis/samples/returnSamples").asInt()).isEqualTo(1);
        for (String dimension : List.of("interval", "version", "parameters", "capital", "benchmark", "samples", "availability")) {
            assertThat(java.util.stream.StreamSupport.stream(matrix.path("differences").spliterator(), false)
                    .filter(item -> dimension.equals(item.path("dimension").asText())).findFirst().orElseThrow()
                    .path("different").asBoolean()).as(dimension).isTrue();
        }
        assertThat(matrix.at("/columns/1/basis/benchmark/targetCode").asText()).isEqualTo("B06.TEST");
        ObjectNode swapped = one.deepCopy().put("taskId", two.path("taskId").asText());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().get(swapped.path("taskId").asText(), attempt)).hasMessageContaining("不属于");
        selection.withArray("results").set(0, swapped);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().compare(selection)).hasMessageContaining("不属于");
        selection.withArray("results").set(0, two);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().compare(selection)).hasMessageContaining("不同");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_analysis WHERE status='SUCCEEDED'", Integer.class)).isEqualTo(2);
    }

    /** Mid-replacement SQL failures roll back both annotation revision and relations; stale writers conflict. */
    @Test
    void b06LabelsAtomicRollbackConcurrentAndStrictInputs() throws Exception {
        JsonNode publication = hPublication("b06-labels", "0", List.of("000001.SZ"));
        ObjectNode identity = b06Run(publication, "b06-labels-original", false);
        String task = identity.path("taskId").asText();
        String attempt = identity.path("attemptId").asText();
        ObjectNode initial = json.createObjectNode().put("revision", 0);
        initial.putArray("labels").add("old");
        JsonNode before = b06().labels(task, attempt, initial);
        sql.execute("CREATE TRIGGER b06_fail_tag BEFORE INSERT ON research_backtest_result_tag FOR EACH ROW BEGIN IF NEW.label='z-fail' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected tag SQL failure'; END IF; END");
        try {
            ObjectNode failed = json.createObjectNode().put("revision", 1);
            failed.putArray("labels").add("a-first").add("z-fail");
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().labels(task, attempt, failed)).isInstanceOf(RuntimeException.class);
            assertThat(b06().get(task, attempt).path("annotation")).isEqualTo(before);
        } finally {
            sql.execute("DROP TRIGGER b06_fail_tag");
        }
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (String label : List.of("one", "two")) {
                results.add(pool.submit(() -> {
                    ObjectNode request = json.createObjectNode().put("revision", 1);
                    request.putArray("labels").add(label);
                    try {
                        b06().labels(task, attempt, request);
                        return true;
                    } catch (com.exchange.platform.common.core.exception.BusinessException conflict) {
                        assertThat(conflict.getMessage()).contains("标签已变化");
                        return false;
                    }
                }));
            }
            assertThat(results.get(0).get(10, TimeUnit.SECONDS) ^ results.get(1).get(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }
        assertThat(b06().get(task, attempt).at("/annotation/revision").asLong()).isEqualTo(2);
        for (String bad : List.of("", " leading", "trailing ", "a\n", "x".repeat(65), "e\u0301")) {
            ObjectNode request = json.createObjectNode().put("revision", 2);
            request.putArray("labels").add(bad);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().labels(task, attempt, request)).isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
        }
        ObjectNode duplicate = json.createObjectNode().put("revision", 2);
        duplicate.putArray("labels").add("same").add("same");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().labels(task, attempt, duplicate)).hasMessageContaining("重复");
        ObjectNode extra = initial.deepCopy().put("automaticLabels", "forged");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().labels(task, attempt, extra)).hasMessageContaining("字段");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().list(0, 101, null, null, null, null, null, null)).hasMessageContaining("分页");
    }

    /** Cancelled/failed originals remain diagnostic, and cannot silently become formal comparison columns. */
    @Test
    void b06RejectedTerminalAndCrossAnalysisIdentities() throws Exception {
        JsonNode publication = hPublication("b06-failed", "0.5", List.of("000001.SZ"));
        ObjectNode one = b06Run(publication, "b06-good-one", false);
        ObjectNode two = b06Run(publication, "b06-good-two", true);
        String task = backtests().create(b01Request(publication, "b06-cancel-task").put("initialCapital", "1000.00")).id();
        String cancelled = b02Start(task, "b06-cancel-start").id();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().get(task, cancelled)).hasMessageContaining("尚未终结");
        b02().cancel(task, cancelled);
        b02().maintain();
        assertThat(b06().get(task, cancelled).at("/analysis/status").asText()).isEqualTo("NOT_FORMED");
        ObjectNode selection = json.createObjectNode();
        selection.putArray("results").add(one).add(two.deepCopy().put("analysisId", one.path("analysisId").asText()));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().compare(selection)).hasMessageContaining("不属于");
        selection.withArray("results").set(1, json.createObjectNode().put("taskId", task).put("attemptId", cancelled).put("analysisId", one.path("analysisId").asText()));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b06().compare(selection)).isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
        String failed = b02().start(task, json.createObjectNode().put("requestKey", "b06-failed-start").put("previousAttemptId", cancelled)).id();
        sql.update("DELETE FROM type_exchange_data.h_price");
        b02().work();
        assertThat(b06().get(task, failed).at("/attempt/status").asText()).isEqualTo("FAILED");
        assertThat(b06().get(task, failed).at("/analysis/status").asText()).isEqualTo("NOT_FORMED");
        assertThat(b06().list(1, 20, task, "FAILED", null, null, null, null).total()).isEqualTo(1);
        assertThat(b06().list(1, 20, task, "CANCELLED", null, null, null, null).total()).isEqualTo(1);
    }

    /** Replay previously observed source prices, not invented prices, through the complete production B chain. */
    @Test
    void b06ObservedSourceReplayAndMissingPriceBoundary() throws Exception {
        JsonNode publication = hPublication("b06-source-replay", "0.5", List.of("600000.SH"));
        JsonNode sample = json.readTree(Files.readString(Path.of("../../../docs/acceptance/h-d2-source-sample.json")));
        sql.update("INSERT INTO md_market_asset_stock(asset_code,asset_name,exchange_code,currency_code,list_date) VALUES('600000.SH','source replay','SSE','CNY','2000-01-01')");
        sql.update("DELETE FROM type_exchange_data.h_price");
        for (JsonNode day : sample.path("datasetRows")) {
            for (JsonNode value : day.path("rows")) {
                sql.update("INSERT INTO type_exchange_data.h_price VALUES(?,?,?,?)",
                        value.path("full_symbol").asText(), value.path("trade_date").asText(),
                        value.path("close").asText(), value.path("pre_close").asText());
            }
        }
        // Metadata and calendar remain explicit fixture controls; fixed single-asset scope needs no dynamic members.
        JsonNode coverage = json.readTree(Files.readString(directory.resolve("runner-coverage.json")));
        ArrayNode assets = json.createArrayNode();
        for (int index = 1; index <= 301; index++) {
            assets.addObject().put("assetCode", String.format("%06d.SZ", index)).put("exchangeCode", "SZSE")
                    .put("currencyCode", "CNY").put("listDate", "2000-01-01").putNull("delistDate");
        }
        assets.addObject().put("assetCode", "600000.SH").put("exchangeCode", "SSE")
                .put("currencyCode", "CNY").put("listDate", "2000-01-01").putNull("delistDate");
        ((ObjectNode) coverage.get(0)).put("definitionHash",
                com.exchange.platform.research.service.support.StrategyRunnerProtocol.hash(assets));
        Files.writeString(directory.resolve("runner-coverage.json"), coverage.toString());
        ObjectNode request = b01Request(publication, "b06-source-replay-task")
                .put("startDate", "2026-12-15").put("endDate", "2026-12-18").put("initialCapital", "1000.00");
        ObjectNode identity = b06Execute(request, "b06-source-replay");
        String accountId = b02().get(identity.path("taskId").asText(), identity.path("attemptId").asText()).accountId();
        assertThat(sql.queryForObject("SELECT total_assets FROM research_account_snapshot WHERE account_id=? AND trade_date='2026-12-18'",
                java.math.BigDecimal.class, accountId)).isEqualByComparingTo("1004.32");
        assertThat(sql.queryForObject("SELECT reference_price FROM research_account_order WHERE account_id=? AND side='BUY' LIMIT 1",
                java.math.BigDecimal.class, accountId)).isEqualByComparingTo("10.32");
        assertThat(b06().get(identity.path("taskId").asText(), identity.path("attemptId").asText()).toString()).contains("600000.SH");
        // A deliberately removed observed row is a missing-input test, never a successful substitute value.
        sql.update("DELETE FROM type_exchange_data.h_price WHERE trade_date='2026-12-17'");
        String rejectedTask = backtests().create(request.deepCopy().put("requestKey", "b06-source-missing-task")).id();
        String rejectedAttempt = b02Start(rejectedTask, "b06-source-missing-start").id();
        b02().work();
        assertThat(b02().get(rejectedTask, rejectedAttempt).status()).isEqualTo("FAILED");
        assertThat(b02().get(rejectedTask, rejectedAttempt).diagnostic().toString()).contains("600000.SH", "2026-12-17");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_analysis WHERE attempt_id=?", Integer.class,
                rejectedAttempt)).isZero();
        assertThat(b06().get(identity.path("taskId").asText(), identity.path("attemptId").asText()).toString()).contains(identity.path("analysisId").asText());
    }

    /** A deployment fee change cannot silently change fixed B rules or create a historical account. */
    @Test
    void b06FixedZeroFeeRejectsDeploymentChangeAndRetryKeepsOriginalRules() throws Exception {
        JsonNode publication = hPublication("b06-fee", "0.5", List.of("000001.SZ"));
        ObjectNode request = b01Request(publication, "b06-fee-original").put("initialCapital", "1000.00");
        String task = backtests().create(request).id();
        JsonNode originalPlan = backtests().get(task).plan();
        research.close();
        startResearch(false, "1.00");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> backtests().create(
                    b01Request(publication, "b06-fee-new"))).hasMessageContaining("零费用");
            assertThat(backtests().check(task).path("dependenciesAvailable").asBoolean()).isFalse();
            String first = b02().start(task, json.createObjectNode().put("requestKey", "b06-fee-attempt-one")).id();
            b02().work();
            assertThat(b02().get(task, first).status()).isEqualTo("FAILED");
            assertThat(b02().get(task, first).diagnostic().toString()).contains("费用");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account WHERE task_id=?", Integer.class, task)).isZero();
            assertThat(backtests().get(task).plan()).isEqualTo(originalPlan);
            research.close();
            startResearch(false);
            String retry = b02().start(task, json.createObjectNode().put("requestKey", "b06-fee-attempt-two")
                    .put("previousAttemptId", first)).id();
            b02().work();
            assertThat(b02().get(task, retry).status()).isEqualTo("SUCCEEDED");
            assertThat(backtests().get(task).plan()).isEqualTo(originalPlan);
            assertThat(sql.queryForObject("SELECT COALESCE(SUM(fee),0) FROM research_account_order WHERE account_id=?",
                    java.math.BigDecimal.class, b02().get(task, retry).accountId())).isEqualByComparingTo("0");
        } finally {
            research.close();
            startResearch(false);
        }
    }

    /** Chrome/Gateway originals survive actual custom byte cleanup and stopped Python/market reads. */
    @Test
    void b06BrowserCleanedArtifactsOfflineOriginalLabelsAndMatrix() throws Exception {
        JsonNode publication = g3Publication("b06-browser-custom", false);
        ObjectNode one = b06Run(publication, "b06-browser-one", false);
        ObjectNode two = b06Run(publication, "b06-browser-two", true);
        identities().setActive(publication.path("strategyId").asText(), false);
        // Successful execution without a formal original still protects bytes.
        String savedKey = one.path("attemptId").asText();
        sql.update("UPDATE research_backtest_analysis SET success_attempt_key=NULL WHERE success_attempt_key=?", savedKey);
        assertThat(cleanup().preview("custom-complete", "1.0.0").at("/impact/backtestTasks").size()).isEqualTo(1);
        sql.update("UPDATE research_backtest_analysis SET success_attempt_key=? WHERE id=?", savedKey, one.path("analysisId").asText());
        JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
        assertThat(preview.at("/impact/canClean").asBoolean()).as(preview.toString()).isTrue();
        int gatewayPort = freePort();
        int frontendPort = freePort();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
                "-jar", gatewayJar.toString(), "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
                "--spring.cloud.gateway.globalcors.cors-configurations.[/**].allowedOrigins[0]=http://127.0.0.1:" + frontendPort,
                "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + researchPort);
        Process gateway = builder.redirectErrorStream(true).redirectOutput(directory.resolve("b06-gateway.log").toFile()).start();
        processes.add(gateway);
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class).getStatusCode().is2xxSuccessful());
            Path result = directory.resolve("b06-browser-result.json");
            ProcessBuilder browser = new ProcessBuilder("node", "--test", "tests/backtest-result.browser.cjs")
                    .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browser.environment().put("STRATEGY_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browser.environment().put("STRATEGY_E2E_RESULT_FILE", result.toString());
            browser.environment().put("STRATEGY_FRONTEND_PORT", Integer.toString(frontendPort));
            browser.environment().put("BACKTEST_RESULT_IDENTITIES", json.writeValueAsString(List.of(one, two)));
            Process node = browser.redirectErrorStream(true).redirectOutput(directory.resolve("b06-browser.log").toFile()).start();
            processes.add(node);
            waitFor(() -> Files.exists(Path.of(result + ".formed")));
            cleanup().confirm("custom-complete", "1.0.0", preview.path("id").asText());
            assertThat(implementations().get("custom-complete", "1.0.0").artifactStatus()).isEqualTo("CLEANED");
            assertThat(sql.queryForObject("SELECT content IS NULL FROM research_strategy_artifact WHERE digest=(SELECT digest FROM research_strategy_implementation_version WHERE implementation_code='custom-complete')", Boolean.class)).isTrue();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> b02().start(one.path("taskId").asText(), json.createObjectNode().put("requestKey", "b06-no-retry-success").put("previousAttemptId", savedKey))).hasMessageContaining("仅可显式");
            stop(pythonProcess);
            sql.update("DELETE FROM type_exchange_data.h_price");
            Files.writeString(directory.resolve("runner-coverage.json"), "[]");
            Files.writeString(Path.of(result + ".offline"), "offline");
            assertThat(node.waitFor(100, TimeUnit.SECONDS)).isTrue();
            assertThat(node.exitValue()).as(Files.readString(directory.resolve("b06-browser.log"))).isZero();
            JsonNode evidence = json.readTree(Files.readString(result));
            assertThat(evidence.path("original")).isEqualTo(evidence.path("reloaded"));
            assertThat(evidence.path("matrix")).isEqualTo(evidence.path("reloadedMatrix"));
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_analysis WHERE status='SUCCEEDED'", Integer.class)).isEqualTo(2);
        } finally {
            stop(gateway);
            if (!pythonProcess.isAlive()) {
                pythonProcess = pythonBuilder.start();
                processes.add(pythonProcess);
                waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
            }
        }
    }

    /** Resolve the production B analysis boundary; every calculation uses the real Python service. */
    private com.exchange.platform.research.service.BacktestAnalysisService b04() {
        return research.getBean(com.exchange.platform.research.service.BacktestAnalysisService.class);
    }

    /** Full B/S/H execution, Decimal performance, scoped original paging and dependency-offline reads. */
    @Test
    void b04FormalPerformanceOriginalFactsAndOfflineRead() throws Exception {
        JsonNode publication = hPublication("b04-original", "0.5", List.of("000001.SZ"));
        sql.update("UPDATE type_exchange_data.h_price SET close=11 WHERE trade_date='2026-12-23'");
        String task = backtests().create(b01Request(publication, "b04-original-task").put("initialCapital", "1000.00")).id();
        String attempt = b02Start(task, "b04-original-start").id();
        assertThat(b04().latest(task, attempt).path("status").asText()).isEqualTo("NOT_FORMED");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().form(task, attempt)).hasMessageContaining("完整成功");
        b02().work();
        assertThat(b02().get(task, attempt).status()).isEqualTo("SUCCEEDED");
        JsonNode original = b04().form(task, attempt);
        assertThat(original.path("status").asText()).isEqualTo("SUCCEEDED");
        assertThat(original.at("/result/metrics/cumulativeReturn/value").asText()).isEqualTo("0.050000000000000000");
        assertThat(original.at("/result/metrics/maxDrawdown/value").asText()).isEqualTo("0.000000000000000000");
        assertThat(original.at("/result/metrics/sharpe/status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(original.at("/result/statistics/fillCount").asInt()).isEqualTo(1);
        assertThat(original.at("/result/statistics/grossAmount").asText()).isEqualTo("500.00");
        assertThat(original.at("/result/statistics/unrealizedPnl").asText()).isEqualTo("50.00");
        assertThat(original.at("/result/statistics/sellSampleCount").asInt()).isZero();
        String id = original.path("id").asText();
        assertThat(b04().facts(task, attempt, id, "fills", 1, 20, "000001.SZ", "2026-12-23", "BUY").total()).isEqualTo(1);
        assertThat(b04().facts(task, attempt, id, "fills", 1, 20, null, null, "SELL").total()).isZero();
        assertThat(b04().facts(task, attempt, id, "positions", 1, 20, null, null, null).records().get(0).path("weight").asText())
                .isEqualTo("0.523809523809523810");
        assertThat(b04().facts(task, attempt, id, "assets", 1, 1, null, null, null).total()).isEqualTo(2);
        assertThat(b04().facts(task, attempt, id, "ledger", 1, 100, null, null, null).total()).isGreaterThan(1);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().facts(task, attempt, id, "fills", 0, 101, null, null, null))
                .hasMessageContaining("分页");
        String other = backtests().create(b01Request(publication, "b04-other-task")).id();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().get(other, attempt, id)).hasMessageContaining("不属于");
        String savedInput = sql.queryForObject("SELECT input_json FROM research_backtest_analysis WHERE id=?", String.class, id);
        assertThat(json.readTree(savedInput).at("/returnsInput/origin/capital").asText()).isEqualTo("1000.00");
        assertThat(json.readTree(savedInput).at("/orders/0/calculation/result/grossAmount").asText()).isEqualTo("500.00");
        sql.update("DELETE FROM type_exchange_data.h_price");
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        pythonProcess.destroy();
        assertThat(pythonProcess.waitFor(10, TimeUnit.SECONDS)).isTrue();
        try {
            assertThat(b04().get(task, attempt, id)).isEqualTo(original);
            assertThat(b04().latest(task, attempt)).isEqualTo(original);
            assertThat(b04().form(task, attempt)).isEqualTo(original);
            assertThat(b04().facts(task, attempt, id, "fills", 1, 20, null, null, null).total()).isEqualTo(1);
        } finally {
            pythonProcess = pythonBuilder.start();
            processes.add(pythonProcess);
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
        }
    }

    /** Same-attempt concurrent computations commit one original, remote/SQL failures leave no half success. */
    @Test
    void b04ConcurrencyRemoteAndSqlFailureRetry() throws Exception {
        JsonNode publication = hPublication("b04-concurrent", "0.5", List.of("000001.SZ"));
        String task = backtests().create(b01Request(publication, "b04-concurrent-task").put("initialCapital", "1000.00")).id();
        String attempt = b02Start(task, "b04-concurrent-start").id();
        b02().work();
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"fail-analysis\"}");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().form(task, attempt)).hasMessageContaining("失败");
        assertThat(b04().latest(task, attempt).path("status").asText()).isEqualTo("FAILED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_analysis WHERE status='SUCCEEDED'", Integer.class)).isZero();
        Files.writeString(directory.resolve("control.json"), "{}");
        sql.execute("CREATE TRIGGER b04_fail_success BEFORE INSERT ON research_backtest_analysis FOR EACH ROW BEGIN IF NEW.status='SUCCEEDED' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected analysis SQL failure'; END IF; END");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().form(task, attempt)).hasMessageContaining("失败");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_analysis WHERE status='SUCCEEDED'", Integer.class)).isZero();
        } finally {
            sql.execute("DROP TRIGGER b04_fail_success");
        }
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<JsonNode> one = pool.submit(() -> b04().form(task, attempt));
            Future<JsonNode> two = pool.submit(() -> b04().form(task, attempt));
            assertThat(one.get(20, TimeUnit.SECONDS)).isEqualTo(two.get(20, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_analysis WHERE status='SUCCEEDED'", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_analysis WHERE status='FAILED'", Integer.class)).isEqualTo(2);
    }

    /** Corrupt remote identity, over-budget original and source mutation cannot commit a partial success. */
    @Test
    void b04ContractBudgetAndSourceChangeDuringCalculation() throws Exception {
        JsonNode publication = hPublication("b04-contract", "0.5", List.of("000001.SZ"));
        String task = backtests().create(b01Request(publication, "b04-contract-task").put("initialCapital", "1000.00")).id();
        String attempt = b02Start(task, "b04-contract-start").id();
        b02().work();
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"tamper-analysis\"}");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().form(task, attempt)).hasMessageContaining("失败");
        Files.writeString(directory.resolve("control.json"), "{}");
        String returnId = b02().get(task, attempt).returnId();
        String accountId = b02().get(task, attempt).accountId();
        JsonNode original = storedJson("SELECT input_json FROM research_account_return WHERE id=?", returnId);
        ObjectNode oversized = original.deepCopy();
        oversized.put("resourceEvidence", "x".repeat(9 * 1024 * 1024));
        sql.update("UPDATE research_account_return SET input_json=? WHERE id=?", json.writeValueAsString(oversized), returnId);
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().form(task, attempt)).hasMessageContaining("8MiB");
        } finally {
            sql.update("UPDATE research_account_return SET input_json=? WHERE id=?", json.writeValueAsString(original), returnId);
        }
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"hold-analysis\"}");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<?> pending = pool.submit(() -> b04().form(task, attempt));
            waitFor(() -> Files.exists(directory.resolve("analysis-entered")));
            sql.update("UPDATE research_account_snapshot_head SET invalidated_by='during-compute' WHERE account_id=?", accountId);
            Files.writeString(directory.resolve("analysis-release"), "release");
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> pending.get(10, TimeUnit.SECONDS)).hasCauseInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
        } finally {
            Files.writeString(directory.resolve("analysis-release"), "release");
            Files.writeString(directory.resolve("control.json"), "{}");
            pool.shutdownNow();
            sql.update("UPDATE research_account_snapshot_head SET invalidated_by=NULL WHERE account_id=?", accountId);
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_analysis WHERE status='SUCCEEDED'", Integer.class)).isZero();
        assertThat(b04().form(task, attempt).path("status").asText()).isEqualTo("SUCCEEDED");
    }

    /** Real sell fill is the sample; remaining shares only affect unrealized P/L. */
    @Test
    void b04ActualSalesAndHoldingsReconcile() throws Exception {
        JsonNode publication = hPublication("b04-sell", "0.5", List.of("000001.SZ"));
        sql.update("INSERT INTO md_market_trade_cal VALUES('2026-12-25',1,'2026-12-24')");
        sql.update("UPDATE type_exchange_data.h_price SET close=12 WHERE trade_date='2026-12-23'");
        sql.update("UPDATE type_exchange_data.h_price SET pre_close=12,close=9 WHERE trade_date='2026-12-24'");
        String task = backtests().create(b01Request(publication, "b04-sell-task").put("initialCapital", "1000.00").put("endDate", "2026-12-24")).id();
        String attempt = b02Start(task, "b04-sell-start").id();
        b02().work();
        assertThat(b02().get(task, attempt).status()).as(b02().get(task, attempt).toString()).isEqualTo("SUCCEEDED");
        JsonNode original = b04().form(task, attempt);
        assertThat(original.at("/result/statistics/realizedPnl").asText()).isEqualTo("10.00");
        assertThat(original.at("/result/statistics/unrealizedPnl").asText()).isEqualTo("-45.00");
        assertThat(original.at("/result/statistics/grossAmount").asText()).isEqualTo("560.00");
        assertThat(original.at("/result/statistics/sellSampleCount").asInt()).isEqualTo(1);
        assertThat(original.at("/result/statistics/winRate/value").asText()).isEqualTo("1.000000000000000000");
        assertThat(original.at("/result/statistics/profitLossRatio/status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(original.at("/result/metrics/cumulativeReturn/value").asText()).isEqualTo("-0.035000000000000000");
    }

    /** Chrome -> Gateway -> Java -> Python -> SQL, then stop Python and reload the same original. */
    @Test
    void b04BrowserOriginalAnalysisThroughGateway() throws Exception {
        JsonNode publication = hPublication("b04-browser", "0.5", List.of("000001.SZ"));
        sql.update("UPDATE type_exchange_data.h_price SET close=11 WHERE trade_date='2026-12-23'");
        String task = backtests().create(b01Request(publication, "b04-browser-task").put("initialCapital", "1000.00")).id();
        b02Start(task, "b04-browser-start");
        b02().work();
        int gatewayPort = freePort();
        int frontendPort = freePort();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
                "-jar", gatewayJar.toString(), "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
                "--spring.cloud.gateway.globalcors.cors-configurations.[/**].allowedOrigins[0]=http://127.0.0.1:" + frontendPort,
                "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + researchPort);
        Process gateway = builder.redirectErrorStream(true).redirectOutput(directory.resolve("b04-gateway.log").toFile()).start();
        processes.add(gateway);
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class).getStatusCode().is2xxSuccessful());
            Path result = directory.resolve("b04-browser-result.json");
            ProcessBuilder browser = new ProcessBuilder("node", "--test", "tests/backtest-analysis.browser.cjs")
                    .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browser.environment().put("STRATEGY_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browser.environment().put("STRATEGY_E2E_RESULT_FILE", result.toString());
            browser.environment().put("STRATEGY_FRONTEND_PORT", Integer.toString(frontendPort));
            browser.environment().put("BACKTEST_TASK_ID", task);
            Process node = browser.redirectErrorStream(true).redirectOutput(directory.resolve("b04-browser.log").toFile()).start();
            processes.add(node);
            waitFor(() -> Files.exists(Path.of(result + ".formed")));
            pythonProcess.destroy();
            assertThat(pythonProcess.waitFor(10, TimeUnit.SECONDS)).isTrue();
            sql.update("DELETE FROM type_exchange_data.h_price");
            Files.writeString(Path.of(result + ".offline"), "offline");
            assertThat(node.waitFor(100, TimeUnit.SECONDS)).isTrue();
            assertThat(node.exitValue()).as(Files.readString(directory.resolve("b04-browser.log"))).isZero();
            JsonNode evidence = json.readTree(Files.readString(result));
            assertThat(evidence.path("original")).isEqualTo(evidence.path("reloaded"));
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_analysis WHERE status='SUCCEEDED'", Integer.class)).isEqualTo(1);
        } finally {
            stop(gateway);
            if (!pythonProcess.isAlive()) {
                pythonProcess = pythonBuilder.start();
                processes.add(pythonProcess);
                waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
            }
        }
    }

    /** Failed/cancelled attempts, stale originals and cross-attempt fact reads cannot become formal success. */
    @Test
    void b04RejectedAttemptsAndStaleOriginals() throws Exception {
        JsonNode publication = hPublication("b04-invalid", "0.5", List.of("000001.SZ"));
        String task = backtests().create(b01Request(publication, "b04-invalid-task").put("initialCapital", "1000.00")).id();
        String cancelled = b02Start(task, "b04-cancelled-start").id();
        b02().cancel(task, cancelled);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().form(task, cancelled)).hasMessageContaining("完整成功");
        b02().maintain();
        String attempt = b02().start(task, json.createObjectNode().put("requestKey", "b04-valid-start").put("previousAttemptId", cancelled)).id();
        b02().work();
        String account = b02().get(task, attempt).accountId();
        sql.update("UPDATE research_account_snapshot_head SET invalidated_by='fixture' WHERE account_id=?", account);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().form(task, attempt)).hasMessageContaining("依据已变化");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_analysis WHERE status='SUCCEEDED'", Integer.class)).isZero();
        sql.update("UPDATE research_account_snapshot_head SET invalidated_by=NULL WHERE account_id=?", account);
        JsonNode original = b04().form(task, attempt);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().get(task, cancelled, original.path("id").asText())).hasMessageContaining("不属于");
        String failedTask = backtests().create(b01Request(publication, "b04-failed-task")).id();
        String failed = b02Start(failedTask, "b04-failed-start").id();
        sql.update("DELETE FROM type_exchange_data.h_price WHERE trade_date='2026-12-23'");
        b02().work();
        assertThat(b02().get(failedTask, failed).status()).isEqualTo("FAILED");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b04().form(failedTask, failed)).hasMessageContaining("完整成功");
    }

    /** Concurrent acceptance, deterministic failure location, new retry identities and queued cancellation. */
    @Test
    void b02ConcurrentStartFailureRetryAndQueuedCancel() throws Exception {
        JsonNode p = hPublication("b02-retry", "0.5", List.of("000001.SZ"));
        String task = backtests().create(b01Request(p, "b02-retry-task").put("initialCapital", "1000.00")).id();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> one = pool.submit(() -> b02Start(task, "b02-same-start"));
            Future<?> two = pool.submit(() -> b02Start(task, "b02-same-start"));
            one.get(10, TimeUnit.SECONDS);
            two.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_attempt", Integer.class)).isEqualTo(1);
        com.exchange.platform.research.api.response.BacktestAttemptView original = b02().list(task, 1, 20).records().get(0);
        sql.update("DELETE FROM type_exchange_data.h_price WHERE trade_date='2026-12-23'");
        b02().work();
        com.exchange.platform.research.api.response.BacktestAttemptView failed = b02().get(task, original.id());
        assertThat(failed.status()).as(failed.toString()).isEqualTo("FAILED");
        assertThat(failed.diagnostic().toString()).contains("2026-12-23", "000001.SZ", "DS_STOCK_DAILY_PRICE");
        assertThat(failed.returnId()).isNull();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> b02Start(task, "b02-unobserved"))
                .hasMessageContaining("显式");
        sql.update("INSERT INTO type_exchange_data.h_price VALUES('000001.SZ','2026-12-23',10,10)");
        com.exchange.platform.research.api.response.BacktestAttemptView retry = b02().start(task,
                json.createObjectNode().put("requestKey", "b02-retry-start").put("previousAttemptId", failed.id()));
        b02().work();
        com.exchange.platform.research.api.response.BacktestAttemptView done = b02().get(task, retry.id());
        assertThat(done.status()).as(done.toString()).isEqualTo("SUCCEEDED");
        assertThat(done.accountId()).isNotEqualTo(failed.accountId());
        assertThat(done.instanceId()).isNotEqualTo(failed.instanceId());
        assertThat(b02().get(task, failed.id()).status()).isEqualTo("FAILED");
        String cancelTask = backtests().create(b01Request(p, "b02-cancel-task")).id();
        String cancel = b02Start(cancelTask, "b02-queued-cancel").id();
        b02().cancel(cancelTask, cancel);
        b02().maintain();
        assertThat(b02().cancel(cancelTask, cancel).status()).isEqualTo("CANCELLED");
    }

    /** Cancel after real computation but before response: S late commit is fenced and no adoption is made. */
    @Test
    void b02CancelInFlightRunnerRejectsLateOutput() throws Exception {
        JsonNode p = hPublication("b02-late", "0.5", List.of("000001.SZ"));
        String task = backtests().create(b01Request(p, "b02-late-task").put("initialCapital", "1000.00")).id();
        String id = b02Start(task, "b02-late-start").id();
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"hold-runner-result\"}");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<?> running = pool.submit(() -> b02().work());
        try {
            waitFor(() -> Files.exists(directory.resolve("runner-entered")));
            String event = b02().get(task, id).currentEventId();
            assertThat(event).isNotNull();
            assertThat(research.getBean(com.exchange.platform.research.mapper.StrategyEventMapper.class).work()).isEmpty();
            b02().cancel(task, id);
            assertThat(runtime().event(event).status()).isEqualTo("CANCELLED");
            Files.writeString(directory.resolve("runner-release"), "release");
            running.get(30, TimeUnit.SECONDS);
            assertThat(b02().get(task, id).status()).isEqualTo("CANCELLED");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision", Integer.class)).isZero();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class)).isZero();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_return", Integer.class)).isZero();
        } finally {
            Files.writeString(directory.resolve("runner-release"), "release");
            pool.shutdownNow();
        }
    }

    /** Complete visible inputs with a false signal are valid NO_DECISION, not missing data or liquidation. */
    @Test
    void b02ValidNoDecisionRetainsActualHoldings() throws Exception {
        hPublication("b02-signal-seed", "0.5", List.of("000001.SZ"));
        // At 15:00, A daily inputs use the previous available close (17:30 readiness).
        sql.update("INSERT INTO type_exchange_data.price_stock VALUES('000001.SZ','2026-12-21',10),('000001.SZ','2026-12-22',1)");
        JsonNode p = executableComplete("b02-signal", "template-complete", Map.of("universe", List.of("000001.SZ"),
                "target-exposure", "0.5", "decision-conditions", List.of(Map.of("metric-code", "A", "operator", "GT", "threshold", "5"))));
        writeRunnerCoverage(p.at("/snapshot/metrics/A/binding"));
        String task = backtests().create(b01Request(p, "b02-signal-task").put("initialCapital", "1000.00")).id();
        String id = b02Start(task, "b02-signal-start").id();
        b02().work();
        com.exchange.platform.research.api.response.BacktestAttemptView done = b02().get(task, id);
        assertThat(done.status()).as(done.toString()).isEqualTo("SUCCEEDED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE JSON_UNQUOTE(JSON_EXTRACT(result_json,'$.status'))='NO_DECISION'", Integer.class)).isPositive();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE status='FILLED'", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT quantity FROM research_account_position WHERE account_id=?", String.class, done.accountId())).startsWith("50");
    }

    /** Sparse published fixture crosses the old 370/366-day boundaries without B truncation or resumption. */
    @Test
    void b02LongOriginalIntervalKeepsEveryPublishedTradingDay() throws Exception {
        JsonNode p = hPublication("b02-long", "0", List.of("000001.SZ"));
        java.time.LocalDate first = java.time.LocalDate.parse("2025-10-01");
        java.time.LocalDate last = first.plusDays(400);
        sql.update("DELETE FROM md_market_trade_cal");
        java.time.LocalDate previous = first.minusDays(2);
        for (int offset = -1; offset <= 401; offset++) {
            java.time.LocalDate day = first.plusDays(offset);
            boolean open = List.of(-1, 0, 200, 400, 401).contains(offset);
            sql.update("INSERT INTO md_market_trade_cal VALUES(?,?,?)", day, open ? 1 : 0, previous);
            if (open) {
                previous = day;
            }
        }
        ArrayNode coverage = (ArrayNode) json.readTree(Files.readString(directory.resolve("runner-coverage.json")));
        for (JsonNode value : coverage) {
            ((ObjectNode) value).put("start", first.minusDays(1).toString()).put("through", last.plusDays(1).toString());
        }
        Files.writeString(directory.resolve("runner-coverage.json"), coverage.toString());
        String task = backtests().create(b01Request(p, "b02-long-task").put("initialCapital", "1000.00")
                .put("startDate", first.toString()).put("endDate", last.toString())).id();
        String id = b02Start(task, "b02-long-start").id();
        b02().work();
        com.exchange.platform.research.api.response.BacktestAttemptView done = b02().get(task, id);
        assertThat(done.status()).as(done.toString()).isEqualTo("SUCCEEDED");
        assertThat(done.completedDays()).isEqualTo(3);
        assertThat(done.logicalTime().toLocalDate()).isEqualTo(last);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot WHERE account_id=?", Integer.class, done.accountId())).isEqualTo(3);
        assertThat(storedJson("SELECT result_json FROM research_account_return WHERE id=?", done.returnId()).path("points")).hasSize(3);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class)).isZero();
    }

    /** Published holidays and fixed cadence preserve a real next-open fill and HOLD without liquidation. */
    @Test
    void b02HolidayCadenceAndCalendarMutation() throws Exception {
        JsonNode original = hPublication("b02-holiday", "0.5", List.of("000001.SZ"));
        sql.update("UPDATE md_market_trade_cal SET is_open=0 WHERE cal_date='2026-12-21'");
        sql.update("UPDATE md_market_trade_cal SET pretrade_date='2026-12-18' WHERE cal_date='2026-12-22'");
        sql.update("UPDATE type_exchange_data.h_price SET close=11,pre_close=10 WHERE trade_date='2026-12-22'");
        com.exchange.platform.research.service.StrategyIdentityService identities = research.getBean(
                com.exchange.platform.research.service.StrategyIdentityService.class);
        com.exchange.platform.research.api.response.StrategyView identity = identities.get(original.path("strategyId").asText());
        ObjectNode draft = (ObjectNode) identity.draft().deepCopy();
        for (JsonNode event : draft.path("events")) {
            ((ObjectNode) event).put("interval", 2);
        }
        identities.update(identity.id(), new com.exchange.platform.research.api.request.StrategySaveRequest(
                identity.code(), identity.name(), identity.description(), identity.styleTags(), identity.methodTags(), draft, identity.revision()));
        JsonNode p = release(identity.id(), "1.1.0", 1).path("data");
        String task = backtests().create(b01Request(p, "b02-holiday-task").put("initialCapital", "1000.00")
                .put("startDate", "2026-12-18").put("endDate", "2026-12-22")).id();
        String id = b02Start(task, "b02-holiday-start").id();
        b02().work();
        com.exchange.platform.research.api.response.BacktestAttemptView done = b02().get(task, id);
        assertThat(done.status()).as(done.toString()).isEqualTo("SUCCEEDED");
        assertThat(done.completedDays()).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE status='FILLED' AND effective_date='2026-12-22'", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot", Integer.class)).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE JSON_UNQUOTE(JSON_EXTRACT(result_json,'$.status'))='HOLD'", Integer.class)).isPositive();
        assertThat(sql.queryForObject("SELECT quantity FROM research_account_position WHERE account_id=?", String.class, done.accountId())).startsWith("50");
        String changed = backtests().create(b01Request(p, "b02-mutated-task").put("initialCapital", "1000.00")).id();
        String rejected = b02Start(changed, "b02-mutated-start").id();
        sql.update("UPDATE md_market_trade_cal SET is_open=0 WHERE cal_date='2026-12-22'");
        b02().work();
        assertThat(b02().get(changed, rejected).status()).isEqualTo("FAILED");
        assertThat(b02().get(changed, rejected).phase()).isEqualTo("CALENDAR");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account WHERE task_id=?", Integer.class, changed)).isZero();
    }

    /** Cancellation retains already confirmed H transactions and rejects the later strategy output. */
    @Test
    void b02CancelKeepsConfirmedTrades() throws Exception {
        JsonNode p = hPublication("b02-confirmed", "0.5", List.of("000001.SZ"));
        String task = backtests().create(b01Request(p, "b02-confirmed-task").put("initialCapital", "1000.00")).id();
        String id = b02Start(task, "b02-confirmed-start").id();
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"hold-runner-after-two\"}");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<?> running = pool.submit(() -> b02().work());
        try {
            waitFor(() -> Files.exists(directory.resolve("runner-entered")));
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE status='FILLED'", Integer.class)).isEqualTo(1);
            b02().cancel(task, id);
            Files.writeString(directory.resolve("runner-release"), "release");
            running.get(30, TimeUnit.SECONDS);
            assertThat(b02().get(task, id).status()).isEqualTo("CANCELLED");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE status='FILLED'", Integer.class)).isEqualTo(1);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot", Integer.class)).isEqualTo(1);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_return", Integer.class)).isZero();
        } finally {
            Files.writeString(directory.resolve("runner-release"), "release");
            pool.shutdownNow();
        }
    }

    /** Expired work is fenced even before its first account/reservation commit. */
    @Test
    void b02ExpiredInitializationCannotResurrectAccountOrBinding() throws Exception {
        JsonNode p = hPublication("b02-init-fence", "0.5", List.of("000001.SZ"));
        String task = backtests().create(b01Request(p, "b02-init-task").put("initialCapital", "1000.00")).id();
        String id = b02Start(task, "b02-init-start").id();
        sql.update("UPDATE research_backtest_attempt SET status='RUNNING',worker_token='dead-worker',lease_until=NOW()-INTERVAL 1 DAY WHERE id=?", id);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> research.getBean(
                com.exchange.platform.research.service.BacktestAccountService.class).initialize(task, id)).hasMessageContaining("失效");
        b02().maintain();
        assertThat(b02().get(task, id).status()).isEqualTo("FAILED");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> research.getBean(
                com.exchange.platform.research.service.BacktestAccountService.class).initialize(task, id)).hasMessageContaining("失效");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_historical_binding", Integer.class)).isZero();
    }

    /** Chrome drives real durable scheduler, cancels in-flight OS Runner, retries and reloads SQL originals. */
    @Test
    void b02BrowserControlsRealSchedulerThroughGateway() throws Exception {
        JsonNode publication = hPublication("b02-browser", "0.5", List.of("000001.SZ"));
        String task = backtests().create(b01Request(publication, "b02-browser-task").put("initialCapital", "1000.00")).id();
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"hold-runner-result\"}");
        research.close();
        startResearch(true);
        int gatewayPort = freePort();
        int frontendPort = freePort();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath()
                .normalize();
        assertThat(gatewayJar).exists();
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
                "-jar", gatewayJar.toString(),
                "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
                "--spring.cloud.gateway.globalcors.cors-configurations.[/**].allowedOrigins[0]=http://127.0.0.1:"
                        + frontendPort,
                "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + researchPort);
        Process gateway = builder.redirectErrorStream(true)
                .redirectOutput(directory.resolve("b02-gateway.log").toFile()).start();
        processes.add(gateway);
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class)
                    .getStatusCode().is2xxSuccessful());
            Path result = directory.resolve("b02-browser-result.json");
            ProcessBuilder browser = new ProcessBuilder("node", "--test", "tests/backtest-execution.browser.cjs")
                    .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browser.environment().put("STRATEGY_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browser.environment().put("STRATEGY_E2E_RESULT_FILE", result.toString());
            browser.environment().put("STRATEGY_FRONTEND_PORT", Integer.toString(frontendPort));
            browser.environment().put("BACKTEST_TASK_ID", task);
            Process node = browser.redirectErrorStream(true)
                    .redirectOutput(directory.resolve("b02-browser.log").toFile()).start();
            processes.add(node);
            waitFor(() -> Files.exists(Path.of(result + ".cancelled")));
            Files.writeString(directory.resolve("runner-release"), "release");
            assertThat(node.waitFor(100, TimeUnit.SECONDS)).isTrue();
            assertThat(node.exitValue()).as(Files.readString(directory.resolve("b02-browser.log"))).isZero();
            JsonNode evidence = json.readTree(Files.readString(result));
            assertThat(evidence.at("/done/status").asText()).isEqualTo("SUCCEEDED");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_attempt WHERE task_id=?", Integer.class, task)).isEqualTo(2);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account WHERE task_id=?", Integer.class, task)).isEqualTo(2);
        } finally {
            Files.writeString(directory.resolve("runner-release"), "release");
            stop(gateway);
            research.close();
            startResearch();
        }
    }

    /** Simulated process death expires only the persisted lease; no old attempt is resumed. */
    @Test
    void b02InterruptedAttemptTerminatesBeforeRetry() throws Exception {
        JsonNode p = hPublication("b02-interrupt", "0.5", List.of("000001.SZ"));
        String task = backtests().create(b01Request(p, "b02-interrupt-task").put("initialCapital", "1000.00")).id();
        String id = b02Start(task, "b02-interrupt-start").id();
        sql.update("UPDATE research_backtest_attempt SET status='RUNNING',worker_token='dead-worker',lease_until=NOW()+INTERVAL 1 DAY WHERE id=?", id);
        JsonNode binding = research.getBean(com.exchange.platform.research.service.BacktestAccountService.class).initialize(task, id);
        sql.update("UPDATE research_backtest_attempt SET lease_until=NOW()-INTERVAL 1 DAY WHERE id=?", id);
        b02().maintain();
        assertThat(b02().get(task, id).status()).isEqualTo("FAILED");
        assertThat(b02().get(task, id).diagnostic().path("code").asText()).isEqualTo("SERVICE_INTERRUPTED");
        assertThat(runtime().instance(binding.at("/binding/instanceId").asText()).status()).isEqualTo("STOPPED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class)).isZero();
        // Recreate the actual research application. A new process identity must still read the old failure.
        research.close();
        startResearch();
        b02().work();
        assertThat(b02().get(task, id).status()).isEqualTo("FAILED");
    }

    /** Warm-up reads use pre-start data only; missing point and future disclosure both fail before a snapshot. */
    @Test
    void b02WarmupAndDisclosureFailuresDoNotBecomeNoDecisionSuccess() throws Exception {
        hPublication("b02-warmup-seed", "0.5", List.of("000001.SZ"));
        JsonNode stage = executableStages("b02-warmup", Map.of(
                "SELECTION", Map.of("include-suspended", true, "universe", List.of("000001.SZ")),
                "TIMING", Map.of("lookback-days", 2, "target-conditions",
                        List.of(Map.of("metric-code", "A", "operator", "GT", "threshold", "0")))));
        writeRunnerCoverage(stage.at("/snapshot/metrics/A/binding"));
        String task = backtests().create(b01Request(stage, "b02-warmup-task").put("initialCapital", "1000.00")
                .put("startDate", "2026-12-23").put("endDate", "2026-12-23")).id();
        String id = b02Start(task, "b02-warmup-start").id();
        b02().work();
        assertThat(b02().get(task, id).status()).isEqualTo("FAILED");
        assertThat(b02().get(task, id).diagnostic().toString()).contains("历史必要输入缺失", "target=", "source=", "field=", "warmup=2");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class)).isZero();
        for (String date : List.of("2026-12-21", "2026-12-22", "2026-12-23")) {
            sql.update("INSERT INTO type_exchange_data.price_stock SELECT full_symbol,?,close FROM type_exchange_data.price_stock WHERE trade_date='2026-12-24' AND full_symbol='000001.SZ'", date);
        }
        String retry = b02().start(task, json.createObjectNode().put("requestKey", "b02-warmup-ready").put("previousAttemptId", id)).id();
        b02().work();
        assertThat(b02().get(task, retry).status()).as(b02().get(task, retry).toString()).isEqualTo("SUCCEEDED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order", Integer.class)).isZero();
        sql.execute("CREATE TABLE IF NOT EXISTS type_exchange_data.fina_indicator(full_symbol VARCHAR(32), end_date DATE, ann_date DATE, eps DECIMAL(22,10))");
        sql.update("DELETE FROM type_exchange_data.fina_indicator");
        sql.update("INSERT INTO type_exchange_data.fina_indicator VALUES('000001.SZ','2025-12-31','2026-12-24',2)");
        seedExtraRunnerMetric("DS_STOCK_FINA_INDICATOR", "STOCK", "fina_indicator", "FINANCIAL", "F", "eps", "CNY", "PRICE");
        JsonNode financial = executableComplete("b02-financial", "template-complete", Map.of("universe", List.of("000001.SZ"),
                "decision-conditions", List.of(Map.of("metric-code", "F", "operator", "LT", "threshold", "3"))));
        appendRunnerCoverage("DATASET:DS_STOCK_FINA_INDICATOR", financial.at("/snapshot/metrics/F/binding"), "2026-12-01");
        String future = backtests().create(b01Request(financial, "b02-financial-task").put("initialCapital", "1000.00")
                .put("startDate", "2026-12-23").put("endDate", "2026-12-23")).id();
        String futureId = b02Start(future, "b02-financial-start").id();
        b02().work();
        assertThat(b02().get(future, futureId).status()).isEqualTo("FAILED");
        assertThat(b02().get(future, futureId).diagnostic().toString()).contains("DS_STOCK_FINA_INDICATOR", "eps");
    }

    /** Full B applies original actions before the next window and retains a terminal unfilled plan. */
    @Test
    void b02CompanyActionsAndTerminalPendingPlanStayInOriginalInterval() throws Exception {
        JsonNode p = hPublication("b02-actions", "0.5", List.of("000001.SZ"));
        sql.update("INSERT INTO md_market_trade_cal VALUES('2026-12-25',1,'2026-12-24')");
        sql.update("UPDATE type_exchange_data.h_price SET close=11 WHERE trade_date='2026-12-23'");
        sql.update("UPDATE type_exchange_data.h_price SET close=10,pre_close=9.090909090909090909 WHERE trade_date='2026-12-24'");
        Files.writeString(directory.resolve("h-events.json"), json.writeValueAsString(List.of(Map.of(
                "ts_code", "000001.SZ", "end_date", "20251231", "ex_date", "20261224", "div_proc", "实施",
                "cash_div_tax", "1", "stk_div", "0.1", "stk_bo_rate", "0.1", "stk_co_rate", "0", "imp_ann_date", "20261222"))));
        String task = backtests().create(b01Request(p, "b02-actions-task").put("initialCapital", "1000.00").put("endDate", "2026-12-24")).id();
        String id = b02Start(task, "b02-actions-start").id();
        b02().work();
        com.exchange.platform.research.api.response.BacktestAttemptView done = b02().get(task, id);
        assertThat(done.status()).as(done.toString()).isEqualTo("SUCCEEDED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_action WHERE account_id=?", Integer.class, done.accountId())).isEqualTo(1);
        String result = sql.queryForObject("SELECT result_json FROM research_account_return WHERE id=?", String.class, done.returnId());
        // 50 shares receive 50 cash + 5 shares; rebalance buys 2 @9.09, then closes @10.
        assertThat(json.readTree(result).at("/summary/intervalReturn").asText()).isEqualTo("0.101820000000000000");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot WHERE trade_date>'2026-12-24'", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_execution WHERE effective_date='2026-12-25' AND execution_status='CANCELLED'", Integer.class)).isEqualTo(1);
        assertThat(b02().events(task, id, 1, 100).records().toString()).contains("PENDING_WINDOW", "2026-12-25");
        JsonNode performance = b04().form(task, id);
        assertThat(performance.at("/result/metrics/cumulativeReturn/value").asText()).isEqualTo("0.101820000000000000");
        assertThat(performance.at("/result/statistics/dividends").asText()).isEqualTo("50.00");
        assertThat(performance.at("/result/statistics/reconciliationDifference").asText()).isEqualTo("0.00");
    }

    /** B consumes both custom sources and a fixed composite without substituting a built-in or sharing child state. */
    @Test
    void b02CustomCompleteAndCompositeKeepFixedChildrenAndAttemptState() throws Exception {
        for (boolean development : List.of(false, true)) {
            if (development) {
                reset();
            }
            JsonNode child = g3Publication("b02-custom-" + development, false, development);
            JsonNode parent = compositePublication(child, "b02-custom-" + development, "b02-parent-" + development, "0.5");
            String task = backtests().create(b01Request(parent, "b02-composite-task-" + development).put("initialCapital", "1000.00")).id();
            String id = b02Start(task, "b02-composite-start-" + development).id();
            b02().work();
            com.exchange.platform.research.api.response.BacktestAttemptView done = b02().get(task, id);
            assertThat(done.status()).as(done.toString()).isEqualTo("SUCCEEDED");
            JsonNode state = storedJson("SELECT state_json FROM research_strategy_instance WHERE id=?", done.instanceId());
            assertThat(state.path("nodes").size()).isEqualTo(2);
            assertThat(state.path("identity").path("attemptId").asText()).isEqualTo(id);
            assertThat(state.path("nodes").path("root/" + child.path("id").asText()).path("versionId").asText()).isEqualTo(child.path("id").asText());
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account WHERE task_id=?", Integer.class, task)).isEqualTo(1);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=? AND status='FILLED'", Integer.class, done.accountId())).isEqualTo(2);
            String completeTask = backtests().create(b01Request(child, "b02-custom-task-" + development).put("initialCapital", "1000.00")).id();
            String complete = b02Start(completeTask, "b02-custom-start-" + development).id();
            b02().work();
            assertThat(b02().get(completeTask, complete).status()).as(b02().get(completeTask, complete).toString()).isEqualTo("SUCCEEDED");
            assertThat(b02().get(completeTask, complete).accountId()).isNotEqualTo(done.accountId());
        }
    }

    /** 真实B原计划→H唯一资金/绑定→S实例，未建设B调度。 */
    @Test
    void b03AttemptIdentityFixedPlanTerminationAndOriginalRead() throws Exception {
        JsonNode p = hPublication("b03-life", "0.5", List.of("000001.SZ"));
        ObjectNode request = b01Request(p, "b03-life-key").put("initialCapital", "1000.00")
                .put("startDate", "2026-12-23").put("endDate", "2026-12-23");
        String task = backtests().create(request).id();
        com.exchange.platform.research.service.BacktestAccountService service = research
                .getBean(com.exchange.platform.research.service.BacktestAccountService.class);
        JsonNode one = service.initialize(task, "one");
        String account = one.at("/account/id").asText();
        assertThat(one.at("/account/initialCash").asText()).isEqualTo("1000.00");
        assertThat(one.at("/binding/versionId").asText()).isEqualTo(p.path("id").asText());
        assertThat(service.initialize(task, "one").at("/account/id").asText()).isEqualTo(account);
        JsonNode two = service.initialize(task, "two");
        assertThat(two.at("/account/id").asText()).isNotEqualTo(account);
        assertThat(two.at("/binding/instanceId").asText()).isNotEqualTo(one.at("/binding/instanceId").asText());
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_event WHERE event_type='INITIAL'",
                Integer.class)).isEqualTo(2);
        String conflict = hAccount(task, "conflict", "999.00");
        hBind(p, conflict, task, "conflict");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.initialize(task, "conflict"))
                .hasMessageContaining("原B计划冲突");
        java.time.OffsetDateTime close = java.time.OffsetDateTime.parse("2026-12-23T15:00:00+08:00");
        com.exchange.platform.research.api.response.AccountSnapshotView first = service.close(task, "one", close);
        assertThat(first.totalAssets()).isEqualTo("1000.00");
        assertThat(service.close(task, "one", close).id()).isEqualTo(first.id());
        assertThat(service.initialize(task, "one").at("/account/id").asText()).isEqualTo(account);
        com.exchange.platform.research.api.response.AccountReturnView result = service.returns(task, "one", close,
                "b03-return");
        assertThat(json.readTree(result.resultJson()).at("/summary/intervalReturn").asText())
                .isEqualTo("0.000000000000000000");
        assertThat(json.readTree(result.inputJson()).at("/origin/capital").asText()).isEqualTo("1000.00");
        service.terminate(task, "one", close);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.close(task, "one", close))
                .isInstanceOf(RuntimeException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.initialize(task, "one"))
                .hasMessageContaining("终结");
        assertThat(service.original(task, "one").at("/account/id").asText()).isEqualTo(account);
        assertThat(research.getBean(com.exchange.platform.research.service.AccountReturnService.class)
                .historical(hc(task, "one", "2026-12-23T15:00:00"), account, result.id()).resultJson())
                .isEqualTo(result.resultJson());
        org.assertj.core.api.Assertions
                .assertThatThrownBy(
                        () -> research.getBean(com.exchange.platform.research.service.AccountSnapshotService.class)
                                .historical(hc(task, "two", "2026-12-23T15:00:00"), account, first.id()))
                .isInstanceOf(RuntimeException.class);
        assertThat(service.original(task, "two").at("/binding/active").asBoolean()).isTrue();
    }

    /** 首日真实成交/原收盘+5%，逻辑时钟形成与SQL失败整体快照回滚。 */
    @Test
    void b03HistoricalNoncashFirstDaySnapshotsAndReturns() throws Exception {
        JsonNode p = hPublication("b03-first", "0.5", List.of("000001.SZ"));
        String id = hAccount("b03-first", "one", "1000.00");
        StrategyInstanceView i = hBind(p, id, "b03-first", "one");
        String decision = hDecision(i.id(), "2026-12-23T09:14:00");
        history().adopt(hc("b03-first", "one", "2026-12-23T09:14:00"), id, decision);
        history().advance(hc("b03-first", "one", "2026-12-23T09:15:00"), id);
        sql.update(
                "UPDATE type_exchange_data.h_price SET close=11 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-23'");
        HistoricalContext close = hc("b03-first", "one", "2026-12-23T15:00:00");
        history().advance(close, id);
        com.exchange.platform.research.service.AccountSnapshotService snapshots = research
                .getBean(com.exchange.platform.research.service.AccountSnapshotService.class);
        com.exchange.platform.research.service.AccountReturnService returns = research
                .getBean(com.exchange.platform.research.service.AccountReturnService.class);
        sql.execute(
                "CREATE TRIGGER b03_fail BEFORE INSERT ON research_account_snapshot_position FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='b03 snapshot rollback'");
        try {
            org.assertj.core.api.Assertions
                    .assertThatThrownBy(
                            () -> snapshots.formHistorical(close, id, "close", close.businessTime().toLocalDate()))
                    .isInstanceOf(RuntimeException.class);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot", Integer.class)).isZero();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot_request", Integer.class))
                    .isZero();
        } finally {
            sql.execute("DROP TRIGGER b03_fail");
        }
        sql.update("DELETE FROM type_exchange_data.h_price WHERE full_symbol='000001.SZ' AND trade_date='2026-12-23'");
        org.assertj.core.api.Assertions
                .assertThatThrownBy(
                        () -> snapshots.formHistorical(close, id, "missing-price", close.businessTime().toLocalDate()))
                .isInstanceOf(RuntimeException.class);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot_request", Integer.class))
                .isZero();
        sql.update("INSERT INTO type_exchange_data.h_price VALUES('000001.SZ','2026-12-23',11,10)");
        com.exchange.platform.research.api.response.AccountSnapshotView first = snapshots.formHistorical(close, id,
                "close", close.businessTime().toLocalDate());
        assertThat(first.cash()).isEqualTo("500.00");
        assertThat(first.marketValue()).isEqualTo("550.00");
        assertThat(first.totalAssets()).isEqualTo("1050.00");
        assertThat(first.positions().get(0).price()).startsWith("11");
        com.exchange.platform.research.api.response.AccountReturnView result = returns.calculateHistorical(close, id,
                new com.exchange.platform.research.api.request.AccountReturnRequest("first-return",
                        close.businessTime().toLocalDate(), close.businessTime().toLocalDate()));
        JsonNode original = json.readTree(result.resultJson());
        assertThat(original.at("/points/0/nav").asText()).isEqualTo("1.050000000000000000");
        assertThat(original.at("/points/0/dailyReturn").asText()).isEqualTo("0.050000000000000000");
        assertThat(original.at("/summary/intervalReturn").asText()).isEqualTo("0.050000000000000000");
        assertThat(original.at("/summary/intervalInvestmentPnl").asText()).isEqualTo("50.00");
        assertThat(snapshots.formHistorical(close, id, "close-again", close.businessTime().toLocalDate()).id())
                .isEqualTo(first.id());
        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> snapshots.form(id,
                        new com.exchange.platform.research.api.request.AccountSnapshotRequest("daily",
                                close.businessTime().toLocalDate())))
                .isInstanceOf(RuntimeException.class);
        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> snapshots.formHistorical(hc("b03-first", "one", "2026-12-24T15:00:00"), id,
                        "unadvanced", java.time.LocalDate.parse("2026-12-24")))
                .hasMessageContaining("逻辑时钟");
        Files.writeString(directory.resolve("h-events.json"), json.writeValueAsString(List.of(Map.of(
                "ts_code", "000001.SZ", "end_date", "20251231", "ex_date", "20261224", "div_proc", "实施",
                "cash_div_tax", "1", "stk_div", "0.1", "stk_bo_rate", "0.1", "stk_co_rate", "0", "imp_ann_date",
                "20261222"))));
        sql.update(
                "UPDATE type_exchange_data.h_price SET close=10,pre_close=9.090909090909090909 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-24'");
        HistoricalContext next = hc("b03-first", "one", "2026-12-24T09:15:00");
        history().advance(next, id);
        HistoricalContext nextClose = hc("b03-first", "one", "2026-12-24T15:00:00");
        history().advance(nextClose, id);
        com.exchange.platform.research.api.response.AccountSnapshotView second = snapshots.formHistorical(nextClose, id,
                "second-close", nextClose.businessTime().toLocalDate());
        assertThat(second.cash()).isEqualTo("550.00");
        assertThat(second.totalAssets()).isEqualTo("1100.00");
        assertThat(second.positions().get(0).quantity()).startsWith("55");
        com.exchange.platform.research.api.response.AccountReturnView full = returns.calculateHistorical(nextClose, id,
                new com.exchange.platform.research.api.request.AccountReturnRequest(
                        "second-return", close.businessTime().toLocalDate(), nextClose.businessTime().toLocalDate()));
        JsonNode fullResult = json.readTree(full.resultJson());
        assertThat(fullResult.at("/summary/intervalReturn").asText()).isEqualTo("0.100000000000000000");
        assertThat(fullResult.at("/points/1/dividends").asText()).isEqualTo("50.00");
        assertThat(fullResult.at("/points/1/shares").asText()).isEqualTo("1000.000000000000000000");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_action", Integer.class)).isEqualTo(1);
        sql.update("DELETE FROM type_exchange_data.h_price");
        assertThat(returns.historical(close, id, result.id()).resultJson()).isEqualTo(result.resultJson());
        assertThat(snapshots.historical(close, id, first.id()).totalAssets()).isEqualTo("1050.00");
    }

    /** 真H形成跨401自然日原序列，再由Java→Python整段计算；不以SQL造快照。 */
    @Test
    void b03LongHistoricalCalendarSnapshotsAndReturnsRemainContinuous() throws Exception {
        JsonNode p = hPublication("b03-long", "0.5", List.of("000001.SZ"));
        java.time.LocalDate first = java.time.LocalDate.parse("2025-11-18"),
                last = java.time.LocalDate.parse("2026-12-23");
        sql.update("DELETE FROM md_market_trade_cal");
        java.time.LocalDate previous = first.minusDays(1);
        for (java.time.LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            boolean open = day.getDayOfWeek().getValue() <= 5;
            sql.update("INSERT INTO md_market_trade_cal VALUES(?,?,?)", day, open ? 1 : 0, previous);
            if (open) {
                previous = day;
            }
        }
        HistoricalContext initial = hc("b03-long", "one", first + "T09:14:00");
        String id = accounts()
                .initializeHistorical(initial, new com.exchange.platform.research.api.request.AccountCreateRequest(
                        "long-initial", "long-initial", "long", null, "1000.00", null))
                .id();
        history().bind(initial, id, p.path("strategyId").asText(), "1.0.0",
                json.valueToTree(Map.of("DECISION", "15:00:00", "EXIT_RISK", "15:00:00")));
        com.exchange.platform.research.service.AccountSnapshotService snapshots = research
                .getBean(com.exchange.platform.research.service.AccountSnapshotService.class);
        int expected = 0;
        for (java.time.LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            if (day.getDayOfWeek().getValue() > 5) {
                continue;
            }
            HistoricalContext close = hc("b03-long", "one", day + "T15:00:00");
            history().advance(close, id);
            snapshots.formHistorical(close, id, "close." + day, day);
            expected++;
        }
        HistoricalContext close = hc("b03-long", "one", last + "T15:00:00");
        com.exchange.platform.research.service.AccountReturnService returns = research
                .getBean(com.exchange.platform.research.service.AccountReturnService.class);
        com.exchange.platform.research.api.response.AccountReturnView result = returns.calculateHistorical(close, id,
                new com.exchange.platform.research.api.request.AccountReturnRequest("long-return", first, last));
        JsonNode original = json.readTree(result.resultJson());
        assertThat(original.path("points").size()).isEqualTo(expected);
        assertThat(original.at("/summary/status").asText()).isEqualTo("AVAILABLE");
        assertThat(original.at("/summary/intervalReturn").asText()).isEqualTo("0.000000000000000000");
        assertThat(original.path("points").get(expected - 1).path("tradeDate").asText()).isEqualTo(last.toString());
        assertThat(json.readTree(result.inputJson()).path("origin").path("capital").asText()).isEqualTo("1000.00");
        sql.update("UPDATE md_market_trade_cal SET pretrade_date='2020-01-01' WHERE cal_date=?", first.plusDays(370));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> returns.calculateHistorical(close, id,
                new com.exchange.platform.research.api.request.AccountReturnRequest("broken-calendar", first, last)))
                .isInstanceOf(RuntimeException.class);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_return", Integer.class)).isEqualTo(1);
    }

    /** 真H成交持仓跨378自然日，分两段补齐权益但持有时长沿原取得日连续计算。 */
    @Test
    void b03NoncashHoldingDurationBeyond370DaysUsesOriginalAcquisition() throws Exception {
        JsonNode p = hPublication("b03-holding", "0.5", List.of("000001.SZ"));
        String id = hAccount("b03-holding", "one", "1000.00");
        StrategyInstanceView instance = hBind(p, id, "b03-holding", "one");
        String decision = hDecision(instance.id(), "2026-12-23T09:14:00");
        history().adopt(hc("b03-holding", "one", "2026-12-23T09:14:00"), id, decision);
        history().advance(hc("b03-holding", "one", "2026-12-23T09:15:00"), id);

        java.time.LocalDate first = java.time.LocalDate.parse("2026-12-01");
        java.time.LocalDate last = java.time.LocalDate.parse("2028-01-05");
        java.time.LocalDate previous = first.minusDays(1);
        sql.update("DELETE FROM md_market_trade_cal");
        sql.update("DELETE FROM type_exchange_data.h_price");
        for (java.time.LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            boolean open = day.getDayOfWeek().getValue() <= 5;
            sql.update("INSERT INTO md_market_trade_cal VALUES(?,?,?)", day, open ? 1 : 0, previous);
            if (open) {
                previous = day;
                sql.update("INSERT INTO type_exchange_data.h_price VALUES('000001.SZ',?,10,10)", day);
            }
        }
        history().advance(hc("b03-holding", "one", "2027-06-23T15:00:00"), id);
        HistoricalContext close = hc("b03-holding", "one", "2028-01-05T15:00:00");
        history().advance(close, id);
        JsonNode state = storedJson("SELECT state_json FROM research_historical_binding WHERE account_id=?", id);
        assertThat(state.at("/holdings/000001.SZ/holdingDays").asInt()).isEqualTo(270);
        assertThat(state.at("/holdings/000001.SZ/quantity").asText()).startsWith("50");
        assertThat(
                sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE status='FILLED'", Integer.class))
                .isEqualTo(1);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> history().advance(
                hc("b03-holding", "one", "2027-12-31T15:00:00"), id)).isInstanceOf(RuntimeException.class);
    }

    /** 固定B历史基准可已退市，INITIAL幂等不再查询机器当前身份。 */
    @Test
    void b03OptionalBenchmarkIsInheritedFromOriginalTask() throws Exception {
        JsonNode p = hPublication("b03-benchmark", "0.5", List.of("000001.SZ"));
        sql.update("DELETE FROM md_market_asset_index");
        sql.update(
                "INSERT INTO md_market_asset_index(asset_code,asset_name,launch_date,end_date) VALUES('B03.TEST','Original historical index','2020-01-01','2026-12-23')");
        sql.update(
                "INSERT INTO md_sync_batch(master_data_type,dataset_code,sync_type,status,published_at) VALUES('MARKET_ASSET_INDEX','ISOLATED_INDEX','FULL','PUBLISHED',NOW())");
        ObjectNode request = b01Request(p, "b03-index-key").put("initialCapital", "1000.00").put("benchmarkCode",
                "B03.TEST");
        String task = backtests().create(request).id();
        sql.update("DELETE FROM md_market_asset_index");
        com.exchange.platform.research.service.BacktestAccountService service = research
                .getBean(com.exchange.platform.research.service.BacktestAccountService.class);
        JsonNode created = service.initialize(task, "one");
        assertThat(created.at("/account/benchmark/targetCode").asText()).isEqualTo("B03.TEST");
        assertThat(created.at("/account/benchmark/targetName").asText()).isEqualTo("Original historical index");
        assertThat(service.initialize(task, "one").at("/account/id").asText())
                .isEqualTo(created.at("/account/id").asText());
    }

    /** P owns a fixed identity; new releases/deactivation never replace the original configuration. */
    @Test
    void p01FixedIdentityOriginalReadAndAllManualGuards() throws Exception {
        JsonNode publication = runtimePublication("p01-fixed");
        com.exchange.platform.research.api.response.PortfolioView saved = portfolios().create(p01Input(publication, "P01-FIXED"));
        assertThat(saved.strategyVersionId()).isEqualTo(publication.path("id").asText());
        assertThat(saved.assetTypes()).containsExactly(com.exchange.platform.common.core.enums.MarketAssetType.STOCK);
        assertThat(saved.netValue()).isNull();
        assertThat(saved.capabilities().canCopy()).isFalse();
        assertThat(portfolios().page(null, "STRATEGY", "INDEPENDENT",
                com.exchange.platform.common.core.enums.MarketAssetType.STOCK, "DRAFT", 1, 20).total()).isEqualTo(1);
        release(publication.path("strategyId").asText(), "2.0.0", 0);
        sql.update("UPDATE research_strategy SET name='renamed',status='INACTIVE'");
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"timeout\"}");
        assertThat(portfolios().strategy(saved.id()).fixed().snapshot()).isEqualTo(publication.path("snapshot"));
        assertThat(portfolios().strategy(saved.id()).strategyStatus()).isEqualTo("INACTIVE");
        com.exchange.platform.research.api.request.PortfolioSaveRequest original = p01Input(publication, "P01-FIXED");
        com.exchange.platform.research.api.request.PortfolioSaveRequest edit = new com.exchange.platform.research.api.request.PortfolioSaveRequest(
                original.code(), "updated", null, saved.assetTypes(), null, saved.version(), "STRATEGY", "INDEPENDENT",
                saved.strategyId(), saved.strategyVersion());
        com.exchange.platform.research.api.response.PortfolioView updated = portfolios().update(saved.id(), edit);
        assertThat(updated.strategyVersionId()).isEqualTo(saved.strategyVersionId());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().update(saved.id(), edit)).hasMessageContaining("已变更");
        String id = saved.id();
        long revision = updated.version();
        List<Runnable> rejected = List.of(
                () -> portfolios().draft(id),
                () -> portfolios().saveDraft(id, new com.exchange.platform.research.api.request.PortfolioDraftRequest(revision, List.of())),
                () -> portfolios().validateDraft(id, revision),
                () -> portfolios().equalWeightDraft(id, revision, 1),
                () -> portfolios().copy(id, new com.exchange.platform.research.api.request.PortfolioCopyRequest("p01-copy", "copy", revision)),
                () -> research.getBean(com.exchange.platform.research.service.PortfolioConfigurationService.class).submit(id, revision),
                () -> research.getBean(com.exchange.platform.research.service.PortfolioConfigurationService.class).cancel(id, "forged", revision),
                () -> research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(id,
                        new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-24"), null, null)));
        for (Runnable action : rejected) {
            org.assertj.core.api.Assertions.assertThatThrownBy(action::run).isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
        }
        for (String table : List.of("research_account", "research_backtest_task", "research_strategy_instance", "research_strategy_event",
                "research_strategy_run", "research_portfolio_configuration", "research_portfolio_snapshot", "research_portfolio_draft_member")) {
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).as(table).isZero();
        }
    }

    /** A real uploaded child protects its digest through the P root, without any instance. */
    @Test
    void p01TransitiveCleanupArchiveDeleteAndOriginalAfterCleanup() throws Exception {
        JsonNode child = g3Publication("p01-child", false);
        JsonNode parent = compositePublication(child, "p01-child", "p01-parent", "0.5");
        com.exchange.platform.research.api.response.PortfolioView one = portfolios().create(p01Input(parent, "P01-ONE"));
        com.exchange.platform.research.api.response.PortfolioView two = portfolios().create(p01Input(child, "P01-TWO"));
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        JsonNode protectedImpact = cleanup().preview("custom-complete", "1.0.0");
        assertThat(protectedImpact.at("/impact/portfolios").size()).isEqualTo(2);
        assertThat(protectedImpact.at("/impact/blockers").toString()).contains("RECOVERABLE_PORTFOLIO");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> cleanup().confirm("custom-complete", "1.0.0", protectedImpact.path("id").asText()))
                .hasMessageContaining("活跃引用");
        portfolios().archive(one.id(), one.version());
        assertThat(cleanup().preview("custom-complete", "1.0.0").at("/impact/canClean").asBoolean()).isFalse();
        portfolios().delete(two.id(), two.version());
        JsonNode released = cleanup().preview("custom-complete", "1.0.0");
        assertThat(released.at("/impact/portfolios/0/status").asText()).isEqualTo("ARCHIVED");
        assertThat(released.at("/impact/canClean").asBoolean()).isTrue();
        cleanup().confirm("custom-complete", "1.0.0", released.path("id").asText());
        assertThat(portfolios().strategy(one.id()).artifactsRetained()).isFalse();
        assertThat(portfolios().strategy(one.id()).fixed().snapshot()).isEqualTo(parent.path("snapshot"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().create(p01Input(parent, "P01-CLEANED")))
                .isInstanceOf(RuntimeException.class);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isEqualTo(1);
    }

    /** Production admission covers both modes and a real DEVELOPMENT source, with no execution side effects. */
    @Test
    void p01ModesDevelopmentAndUnavailableBoundaries() throws Exception {
        JsonNode development = g3Publication("p01-development", false, true);
        assertThat(portfolios().create(p01Input(development, "P01-DEV")).strategyVersionId()).isEqualTo(development.path("id").asText());
        assertThat(implementations().get("custom-complete", "1.0.0").source()).isEqualTo("DEVELOPMENT");
        JsonNode stages = executableStages("p01-stages", Map.of());
        assertThat(portfolios().create(p01Input(stages, "P01-STAGES")).assetTypes()).hasSize(1);
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().create(p01Input(stages, "P01-INACTIVE")))
                .hasMessageContaining("停用");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().create(new com.exchange.platform.research.api.request.PortfolioSaveRequest(
                "P01-UNPUBLISHED", "unpublished", null, List.of(), null, null, "STRATEGY", "INDEPENDENT", stages.path("strategyId").asText(), "9.9.9")))
                .isInstanceOf(RuntimeException.class);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_run", Integer.class)).isZero();
    }

    /** Unique conflicts, SQL failures and forbidden replacement fields never leave a partial P identity. */
    @Test
    void p01ConcurrentUniqueRollbackAndForbiddenFields() throws Exception {
        JsonNode publication = runtimePublication("p01-rollback");
        ExecutorService worker = Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futures.add(worker.submit(() -> {
                    try {
                        portfolios().create(p01Input(publication, "P01-UNIQUE"));
                        return true;
                    } catch (com.exchange.platform.common.core.exception.BusinessException conflict) {
                        return false;
                    }
                }));
            }
            assertThat(futures.get(0).get(30, TimeUnit.SECONDS) ^ futures.get(1).get(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            worker.shutdownNow();
        }
        sql.execute("CREATE TRIGGER p01_fail BEFORE INSERT ON research_portfolio FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='isolated failure'");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().create(p01Input(publication, "P01-ROLLBACK")))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            sql.execute("DROP TRIGGER p01_fail");
        }
        com.exchange.platform.research.api.response.PortfolioView row = portfolios().page(null, null, null, null, null, 1, 20).records().get(0);
        for (ObjectNode forged : List.of(
                ((ObjectNode) json.valueToTree(p01Input(publication, "P01-INVALID"))).put("source", "ACCOUNT"),
                ((ObjectNode) json.valueToTree(p01Input(publication, "P01-INVALID"))).put("strategyVersion", "9.9.9"))) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().create(json.treeToValue(forged,
                    com.exchange.platform.research.api.request.PortfolioSaveRequest.class))).isInstanceOf(Exception.class);
        }
        ObjectNode changed = json.valueToTree(p01Input(publication, row.code()));
        changed.put("version", row.version()).put("strategyVersion", "2.0.0");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().update(row.id(), json.treeToValue(changed,
                com.exchange.platform.research.api.request.PortfolioSaveRequest.class))).hasMessageContaining("不可更改");
        changed.put("strategyVersion", "1.0.0").putArray("assetTypes").add("INDEX");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().update(row.id(), json.treeToValue(changed,
                com.exchange.platform.research.api.request.PortfolioSaveRequest.class))).hasMessageContaining("继承");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isEqualTo(1);
    }

    /** A blocked create must see cleanup committed after its successful lock-free static admission. */
    @Test
    void p01CleanupWinsAfterStaticAdmission() throws Exception {
        JsonNode publication = g3Publication("p01-cleanup-race", false);
        ExecutorService worker = Executors.newSingleThreadExecutor();
        List<Future<Boolean>> futures = new ArrayList<>();
        org.springframework.transaction.support.TransactionTemplate tx = new org.springframework.transaction.support.TransactionTemplate(
                research.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        try {
            tx.executeWithoutResult(status -> {
                research.getBean(com.exchange.platform.research.mapper.StrategyArtifactCleanupMapper.class).lockArtifactGate();
                futures.add(worker.submit(() -> {
                    try {
                        portfolios().create(p01Input(publication, "P01-RACE"));
                        return true;
                    } catch (RuntimeException conflict) {
                        return false;
                    }
                }));
                try {
                    waitFor(() -> sql.queryForObject("SELECT COUNT(*) FROM performance_schema.data_lock_waits w JOIN performance_schema.data_locks l ON l.ENGINE_LOCK_ID=w.REQUESTING_ENGINE_LOCK_ID WHERE l.OBJECT_NAME='research_strategy_artifact_gate'", Integer.class) > 0);
                } catch (Exception failure) {
                    throw new IllegalStateException(failure);
                }
                research.getBean(com.exchange.platform.research.service.StrategyIdentityService.class).setActive(publication.path("strategyId").asText(), false);
                JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
                cleanup().confirm("custom-complete", "1.0.0", preview.path("id").asText());
            });
            assertThat(futures.get(0).get(30, TimeUnit.SECONDS)).isFalse();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isZero();
        } finally {
            worker.shutdownNow();
        }
    }

    /** Product inputs contain only P identity and an explicit S fixed version. */
    private com.exchange.platform.research.api.request.PortfolioSaveRequest p01Input(JsonNode publication, String code) {
        return new com.exchange.platform.research.api.request.PortfolioSaveRequest(code, code, null, List.of(), null, null,
                "STRATEGY", "INDEPENDENT", publication.path("strategyId").asText(), publication.path("version").asText());
    }

    /** Uses the production P application service and the same isolated SQL as real S publication. */
    private com.exchange.platform.research.service.PortfolioService portfolios() {
        return research.getBean(com.exchange.platform.research.service.PortfolioService.class);
    }


    /** Chrome manages fixed strategy P identities through production Gateway/P/S and reloads the same SQL original. */
    @Test
    void p01BrowserCreatesEditsArchivesAndDeletesThroughGateway() throws Exception {
        JsonNode publication = runtimePublication("p01-browser-strategy");
        com.exchange.platform.research.api.response.PortfolioView initial = portfolios().create(p01Input(publication, "P01-BROWSER"));
        executableComplete("p01-browser-other", "template-complete", Map.of("universe", List.of("000001.SZ"), "target-exposure", "0.2"));
        int gatewayPort = freePort();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
                "-jar", gatewayJar.toString(), "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
                "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + researchPort);
        Process gateway = builder.redirectErrorStream(true).redirectOutput(directory.resolve("p01-gateway.log").toFile()).start();
        processes.add(gateway);
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class).getStatusCode().is2xxSuccessful());
            Path result = directory.resolve("p01-browser-result.json");
            ProcessBuilder browser = new ProcessBuilder("node", "--test", "tests/portfolio-gateway.browser.cjs")
                    .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browser.environment().put("PORTFOLIO_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browser.environment().put("PORTFOLIO_E2E_RESULT_FILE", result.toString());
            browser.environment().put("PORTFOLIO_E2E_SPEC", json.writeValueAsString(Map.of("strategy", true, "id", "unused",
                    "strategyCode", "p01-browser-strategy", "strategyId", publication.path("strategyId").asText(),
                    "initialPortfolioId", initial.id(), "versionId", publication.path("id").asText())));
            Process node = browser.redirectErrorStream(true).redirectOutput(directory.resolve("p01-browser.log").toFile()).start();
            processes.add(node);
            assertThat(node.waitFor(100, TimeUnit.SECONDS)).isTrue();
            assertThat(node.exitValue()).as(Files.readString(directory.resolve("p01-browser.log"))).isZero();
            JsonNode original = json.readTree(Files.readString(result));
            assertThat(portfolios().get(original.path("id").asText()).status()).isEqualTo("ARCHIVED");
            assertThat(portfolios().strategy(original.path("id").asText()).fixed().id()).isEqualTo(publication.path("id").asText());
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio WHERE code='P01-BROWSER'", Integer.class)).isZero();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_snapshot", Integer.class)).isZero();
        } finally {
            stop(gateway);
        }
    }


    /** Busy P edits cannot freeze S gate holders; failed archive/delete preserve the reference atomically. */
    @Test
    void p01BusyRowsAndLifecycleSqlRollbackKeepProtection() throws Exception {
        JsonNode publication = g3Publication("p01-busy", false);
        com.exchange.platform.research.api.response.PortfolioView saved = portfolios().create(p01Input(publication, "P01-BUSY"));
        ExecutorService worker = Executors.newSingleThreadExecutor();
        org.springframework.transaction.support.TransactionTemplate tx = new org.springframework.transaction.support.TransactionTemplate(
                research.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        try {
            tx.executeWithoutResult(status -> {
                research.getBean(com.exchange.platform.research.mapper.PortfolioMapper.class).lockById(saved.id());
                Future<Boolean> denied = worker.submit(() -> {
                    try {
                        portfolios().archive(saved.id(), saved.version());
                        return false;
                    } catch (com.exchange.platform.common.core.exception.BusinessException busy) {
                        assertThat(busy.getMessage()).contains("正在修改");
                        return true;
                    }
                });
                try {
                    assertThat(denied.get(3, TimeUnit.SECONDS)).isTrue();
                    assertThat(worker.submit(() -> cleanup().preview("custom-complete", "1.0.0")).get(3, TimeUnit.SECONDS)
                            .at("/impact/portfolios/0/id").asText()).isEqualTo(saved.id());
                } catch (Exception failure) {
                    throw new IllegalStateException(failure);
                }
            });
        } finally {
            worker.shutdownNow();
        }
        sql.execute("CREATE TRIGGER p01_archive_fail BEFORE UPDATE ON research_portfolio FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='isolated archive rollback'");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().archive(saved.id(), saved.version()))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            sql.execute("DROP TRIGGER p01_archive_fail");
        }
        sql.execute("CREATE TRIGGER p01_delete_fail BEFORE DELETE ON research_portfolio FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='isolated delete rollback'");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().delete(saved.id(), saved.version()))
                    .isInstanceOf(RuntimeException.class);
        } finally {
            sql.execute("DROP TRIGGER p01_delete_fail");
        }
        assertThat(portfolios().get(saved.id()).version()).isEqualTo(1);
        assertThat(portfolios().get(saved.id()).status()).isEqualTo("DRAFT");
        assertThat(cleanup().preview("custom-complete", "1.0.0").at("/impact/blockers").toString()).contains("RECOVERABLE_PORTFOLIO");
    }

    /** Unrecognized HTTP overrides and real incompatible/legacy publications cannot create P references. */
    @Test
    void p01StrictHttpOverridesAndWrongEnvironmentAreRejected() throws Exception {
        runtimePublication("p01-strict-seed");
        ObjectNode upload = g4UploadDocument();
        byte[] source = new String(java.util.Base64.getDecoder().decode(upload.path("sourceBase64").asText()), StandardCharsets.UTF_8)
                .replace("['INDEPENDENT_PORTFOLIO', 'DAILY_ACCOUNT', 'HISTORICAL_BACKTEST']", "['DAILY_ACCOUNT', 'HISTORICAL_BACKTEST']")
                .getBytes(StandardCharsets.UTF_8);
        upload.put("sourceBase64", java.util.Base64.getEncoder().encodeToString(source));
        upload.put("expectedDigest", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source)));
        JsonNode accepted = g4Upload(upload);
        assertThat(accepted.path("code").asInt()).as(accepted.toString()).isZero();
        JsonNode created = createComplete("p01-daily-only", "g4-complete", Map.of());
        JsonNode publication = release(created.path("id").asText(), "1.0.0", 0).path("data");
        assertThat(publication.path("id").asText()).isNotBlank();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().create(p01Input(publication, "P01-WRONG-ENV")))
                .hasMessageContaining("不相容");
        String portfolioRoot = root().replace("strategy-templates", "portfolios");
        for (String field : List.of("parameters", "strategyVersionId", "members", "accountId")) {
            ObjectNode forged = json.valueToTree(p01Input(publication, "P01-FORGED"));
            forged.put(field, "forged");
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> http.postForObject(portfolioRoot, forged, String.class))
                    .isInstanceOf(org.springframework.web.client.HttpClientErrorException.BadRequest.class);
        }
        registerImplementations();
        registerTemplate("template-complete");
        JsonNode legacy = createComplete("p01-old-build", "template-complete", Map.of("universe", List.of("000001.SZ")));
        JsonNode old = release(legacy.path("id").asText(), "1.0.0", 0).path("data");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().create(p01Input(old, "P01-OLD")))
                .hasMessageContaining("没有固定投资算法");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isZero();
    }


    /** Fixes only the trusted business clock; no request can set this value. */
    private void p03Time(String local) {
        pStrategyInstant = java.time.LocalDateTime.parse(local).atZone(java.time.ZoneId.of("Asia/Shanghai")).toInstant();
    }

    /** Production P service entry, without a fabricated environment adapter. */
    private com.exchange.platform.research.service.PortfolioStrategyService p03() {
        return research.getBean(com.exchange.platform.research.service.PortfolioStrategyService.class);
    }

    /** P valuation uses real M metadata, A calendar, Dataset SQL, provider fixture and Python HTTP. */
    private void p03Prices() throws Exception {
        sql.execute("CREATE TABLE IF NOT EXISTS type_exchange_data.p03_prices(full_symbol VARCHAR(32),trade_date DATE,close DECIMAL(22,10),pre_close DECIMAL(22,10))");
        sql.update("DELETE FROM type_exchange_data.p03_prices");
        sql.update("INSERT INTO type_exchange_data.p03_prices VALUES('000001.SZ','2026-12-21',10,10),('000001.SZ','2026-12-22',10,10),('000001.SZ','2026-12-23',10.1,10),('000001.SZ','2026-12-24',10.201,10.1)");
        sql.update("DELETE FROM dataset WHERE dataset_code='DS_STOCK_DAILY_PRICE'");
        sql.update("DELETE FROM storage_column_mapping WHERE storage_mapping_code='DS_STOCK_DAILY_PRICE'");
        sql.update("DELETE FROM storage_mapping WHERE storage_mapping_code='DS_STOCK_DAILY_PRICE'");
        sql.update("DELETE FROM data_type_version WHERE data_type_code='DS_STOCK_DAILY_PRICE'");
        List<String> fields = List.of("full_symbol", "trade_date", "close", "pre_close");
        ArrayNode schema = json.createArrayNode();
        for (String field : fields) {
            schema.addObject().put("fieldCode", field).put("fieldType", field.equals("full_symbol") ? "VARCHAR" : field.equals("trade_date") ? "DATE" : "DECIMAL");
        }
        sql.update("INSERT INTO data_type_version(version,data_type_code,field_schema_content,created_at,updated_at) VALUES(1,'DS_STOCK_DAILY_PRICE',?,NOW(),NOW())", schema.toString());
        sql.update("INSERT INTO storage_mapping(storage_mapping_code,task_config_code,data_source_code,physical_schema_name,physical_table_name,created_at,updated_at) VALUES('DS_STOCK_DAILY_PRICE','DS_STOCK_DAILY_PRICE','FIXTURE','type_exchange_data','p03_prices',NOW(),NOW())");
        sql.update("INSERT INTO dataset(dataset_code,dataset_name,asset_type,data_type_code,data_type_version_no,storage_mapping_code,dataset_status,created_at,updated_at) VALUES('DS_STOCK_DAILY_PRICE','P03 fixture','STOCK','DS_STOCK_DAILY_PRICE',1,'DS_STOCK_DAILY_PRICE',1,NOW(),NOW())");
        for (String field : fields) {
            sql.update("INSERT INTO storage_column_mapping(storage_mapping_code,data_type_field_code,physical_column_name,created_at,updated_at) VALUES('DS_STOCK_DAILY_PRICE',?,?,NOW(),NOW())", field, field);
        }
        Long datasetId = sql.queryForObject("SELECT id FROM dataset WHERE dataset_code='DS_STOCK_DAILY_PRICE'", Long.class);
        for (Map.Entry<String, String> entry : Map.of("data_time_field", "trade_date", "data_granularity", "{\"unit\":\"DAY\",\"interval\":1}").entrySet()) {
            sql.update("INSERT INTO dataset_metadata(dataset_id,metadata_group,metadata_key,metadata_name,metadata_value,created_at,updated_at) VALUES(?,'BUSINESS',?,?,?,NOW(),NOW())", datasetId, entry.getKey(), entry.getKey(), entry.getValue());
        }
    }

    /** Original P identity -> unique instance -> actual event/Runner -> adopted configuration. */
    private String p03Instance(JsonNode publication, String code) throws Exception {
        com.exchange.platform.research.api.response.PortfolioView p = portfolios().create(p01Input(publication, code));
        StrategyInstanceView instance = p03().create(p.id(), json.valueToTree(Map.of("DECISION", "09:00:00", "EXIT_RISK", "09:10:00")));
        // Same fixture-only timestamp alignment as existing runtimeInstance: no production clock guard is weakened.
        sql.update("UPDATE research_strategy_instance SET created_at='2026-12-21 00:00:00' WHERE id=?", instance.id());
        p03().control(p.id(), instance.revision(), true);
        return p.id();
    }

    /** Executes the production worker and P consumer; no expected result/decision is injected. */
    private String p03Decision(String id, String type) {
        StrategyEventView event = runtime().manual(p03().instance(id).id(), type);
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status()).isEqualTo("SUCCEEDED");
        return sql.queryForObject("SELECT id FROM research_strategy_decision WHERE event_id=?", String.class, event.id());
    }

    /** Independent known values, original feedback and next real drift; no H/B objects are created. */
    @Test
    void p03TheoryLoopDriftFeedbackAndScopeIsolation() throws Exception {
        JsonNode publication = runtimePublication("p03-loop");
        p03Prices();
        p03Time("2026-12-23T09:14:00");
        String id = p03Instance(publication, "P03-LOOP");
        String other = p03Instance(publication, "P03-OTHER");
        String decision = p03Decision(id, "DECISION");
        JsonNode adopted = p03().adopt(id, decision);
        assertThat(adopted.path("adoptionStatus").asText()).isEqualTo("ADOPTED");
        assertThat(adopted.path("effectiveDate").asText()).isEqualTo("2026-12-23");
        assertThat(p03().adopt(id, decision)).isEqualTo(adopted);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> p03().adopt(other, decision)).hasMessageContaining("Scope");
        assertThat(originalGet("/decisions/" + decision + "/feedback").at("/records/0/executionStatus").asText()).isEqualTo("PENDING");
        p03Time("2026-12-23T18:01:00");
        research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class)
            .calculate(id, new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-23"), null, null));
        JsonNode first = storedJson("SELECT result_json FROM research_portfolio_snapshot WHERE portfolio_id=?", id);
        assertThat(new java.math.BigDecimal(first.path("netValue").asText())).isEqualByComparingTo("1.005");
        assertThat(new java.math.BigDecimal(first.path("cashValue").asText())).isEqualByComparingTo("0.5");
        assertThat(first.at("/members/0/currentWeight").asText()).isEqualTo("0.502487562189054726");
        JsonNode feedback = originalGet("/decisions/" + decision + "/feedback");
        assertThat(feedback.path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(feedback.at("/records/0/references").toString()).contains("PERFORMANCE", "PSNP");
        p03Time("2026-12-24T09:14:00");
        String next = p03Decision(id, "DECISION");
        JsonNode input = storedJson("SELECT investment_state_json FROM research_strategy_run WHERE id=(SELECT run_id FROM research_strategy_decision WHERE id=?)", next);
        assertThat(input.at("/holdings/000001.SZ/weight").asText()).isEqualTo("0.502487562189054726");
        assertThat(input.at("/holdings/000001.SZ/holdingDays").asInt()).isEqualTo(1);
        assertThat(input.path("netValue").asText()).isEqualTo("1.005000000000000000");
        assertThat(input.has("availableAmount")).isFalse();
        String otherDecision = p03Decision(other, "DECISION");
        JsonNode otherInput = storedJson("SELECT investment_state_json FROM research_strategy_run WHERE id=(SELECT run_id FROM research_strategy_decision WHERE id=?)", otherDecision);
        assertThat(otherInput.path("holdings").size()).isZero();
        assertThat(otherInput.path("cashWeight").asText()).isEqualTo("1");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration", Integer.class)).isEqualTo(1);
    }

    /** Rounded snapshot weights may exceed one; original values still yield a valid next Runner input. */
    @Test
    void p03FullyInvestedRoundingRetainsOriginalsAndContinuesRunner() throws Exception {
        List<String> codes = List.of("000001.SZ", "000002.SZ", "000003.SZ", "000004.SZ", "000005.SZ");
        JsonNode publication = hPublication("p03-rounding", "1", codes);
        p03Prices();
        sql.update("UPDATE type_exchange_data.p03_prices SET close=1,pre_close=1");
        for (String code : codes.subList(1, codes.size())) {
            sql.update("INSERT INTO type_exchange_data.p03_prices VALUES(?,'2026-12-22',1,1),(?,'2026-12-23',?,1)",
                code, code, code.equals("000005.SZ") ? 2 : 1);
        }
        p03Time("2026-12-23T09:14:00");
        String id = portfolios().create(p01Input(publication, "P03-ROUNDING")).id();
        StrategyInstanceView instance = p03().create(id, json.valueToTree(Map.of("DECISION", "09:14:00", "EXIT_RISK", "09:15:00")));
        sql.update("UPDATE research_strategy_instance SET created_at='2026-12-21 00:00:00' WHERE id=?", instance.id());
        p03().control(id, instance.revision(), true);
        JsonNode adopted = p03().adopt(id, p03Decision(id, "DECISION"));
        sql.update("DELETE FROM research_portfolio_configuration_member WHERE configuration_id=?", adopted.path("configurationId").asText());
        int order = 0;
        for (String code : codes) {
            sql.update("INSERT INTO research_portfolio_configuration_member(id,configuration_id,asset_type,asset_code,asset_name,weight_ratio,order_index) VALUES(?,?,'STOCK',?,?,'0.20000000000000',?)",
                com.exchange.platform.common.core.util.IdGenerator.generate("PTCM"), adopted.path("configurationId").asText(), code, code, order++);
        }
        p03Time("2026-12-23T18:01:00");
        research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(id,
            new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-23"), null, null));
        JsonNode original = storedJson("SELECT result_json FROM research_portfolio_snapshot WHERE portfolio_id=?", id);
        java.math.BigDecimal rounded = java.math.BigDecimal.ZERO;
        for (JsonNode member : original.path("members")) {
            rounded = rounded.add(new java.math.BigDecimal(member.path("currentWeight").asText()));
        }
        assertThat(rounded).isEqualByComparingTo("1.000000000000000001");
        assertThat(original.path("cashValue").asText()).isEqualTo("0.000000000000000000");
        assertThat(new java.math.BigDecimal(original.path("netValue").asText())).isEqualByComparingTo("1.2");
        // Both saved-close and next-open projections pass the actual HTTP Runner's strict sum contract.
        for (String time : List.of("2026-12-24T09:14:00", "2026-12-24T09:15:00")) {
            p03Time(time);
            String decision = p03Decision(id, time.endsWith("09:14:00") ? "DECISION" : "EXIT_RISK");
            JsonNode input = storedJson("SELECT investment_state_json FROM research_strategy_run WHERE id=(SELECT run_id FROM research_strategy_decision WHERE id=?)", decision);
            java.math.BigDecimal total = new java.math.BigDecimal(input.path("cashWeight").asText());
            for (JsonNode holding : input.path("holdings")) {
                assertThat(new java.math.BigDecimal(holding.path("weight").asText())).isNotNegative();
                total = total.add(new java.math.BigDecimal(holding.path("weight").asText()));
            }
            assertThat(total).isEqualByComparingTo("1");
            assertThat(input.path("holdings").size()).isEqualTo(5);
        }
        assertThat(storedJson("SELECT result_json FROM research_portfolio_snapshot WHERE portfolio_id=?", id)).isEqualTo(original);
    }

    /** Pause cancels future targets, effective allocation keeps valuing, resume never duplicates/replays old work. */
    @Test
    void p03CutoverPauseResumeArchiveAndOriginalReads() throws Exception {
        JsonNode publication = runtimePublication("p03-time");
        p03Prices();
        p03Time("2026-12-23T09:15:00");
        String id = p03Instance(publication, "P03-TIME");
        JsonNode adopted = p03().adopt(id, p03Decision(id, "DECISION"));
        assertThat(adopted.path("effectiveDate").asText()).isEqualTo("2026-12-24");
        String configuration = adopted.path("configurationId").asText();
        StrategyInstanceView original = p03().instance(id);
        p03().control(id, original.revision(), false);
        assertThat(sql.queryForObject("SELECT state FROM research_portfolio_configuration WHERE id=?", String.class, configuration)).isEqualTo("CANCELLED");
        assertThat(portfolios().get(id).status()).isEqualTo("DRAFT");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> p03().create(id, json.valueToTree(Map.of("DECISION", "09:00:00", "EXIT_RISK", "09:10:00")))).hasMessageContaining("已有");
        p03Time("2026-12-23T09:16:00");
        StrategyInstanceView stopped = p03().instance(id);
        p03().control(id, stopped.revision(), true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().manual(stopped.id(), "EXIT_RISK")).hasMessageContaining("补跑");
        // A later event of the same fixed arrangement remains runnable after the precise resume boundary.
        p03Time("2026-12-24T09:14:00");
        JsonNode second = p03().adopt(id, p03Decision(id, "DECISION"));
        assertThat(second.path("effectiveDate").asText()).isEqualTo("2026-12-24");
        p03Time("2026-12-24T18:01:00");
        research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class)
            .calculate(id, new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-24"), null, null));
        StrategyInstanceView running = p03().instance(id);
        p03().control(id, running.revision(), false);
        assertThat(sql.queryForObject("SELECT state FROM research_portfolio_configuration WHERE id=?", String.class, second.path("configurationId").asText())).isEqualTo("ACCEPTED");
        portfolios().archive(id, portfolios().get(id).version());
        assertThat(portfolios().get(id).status()).isEqualTo("ARCHIVED");
        assertThat(p03().instance(id).status()).isEqualTo("STOPPED");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> p03().control(id, p03().instance(id).revision(), true)).hasMessageContaining("不允许");
        long originals = sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_strategy_state", Long.class);
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        assertThat(p03().history(id, 1, 20).path("total").asInt()).isEqualTo(2);
        assertThat(p03().state(id, second.path("stateId").asText()).path("original").isObject()).isTrue();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_strategy_state", Long.class)).isEqualTo(originals);
    }


    /** Two actual daily decisions share one future window; explicit cash clears, HOLD never creates a target. */
    @Test
    void p03ReplacementExplicitCashHoldAndDevelopmentOriginals() throws Exception {
        String algorithm = "    state[\"events\"] += 1\n"
            + "    if not context[\"sample\"]:\n"
            + "        output = {\"weights\": {\"000001.SZ\": \"0.5\"}, \"cashWeight\": \"0.5\"} if state[\"events\"] == 1 else ({\"weights\": {\"000001.SZ\": \"0.8\"}, \"cashWeight\": \"0.2\"} if state[\"events\"] == 2 else {\"weights\": {}, \"cashWeight\": \"1\"})\n"
            + "        return {\"output\": output, \"state\": state, \"evidence\": {\"events\": state[\"events\"]}}\n";
        JsonNode publication = g3Publication("p03-cash-dev", false, true, algorithm);
        p03Prices();
        p03Time("2026-12-22T09:15:00");
        String id = p03Instance(publication, "P03-CASH");
        JsonNode first = p03().adopt(id, p03Decision(id, "DECISION"));
        assertThat(first.path("effectiveDate").asText()).isEqualTo("2026-12-23");
        p03Time("2026-12-23T09:14:00");
        JsonNode cash = p03().adopt(id, p03Decision(id, "DECISION"));
        assertThat(cash.path("adoptionStatus").asText()).isEqualTo("ADOPTED");
        assertThat(cash.path("effectiveDate").asText()).isEqualTo("2026-12-23");
        assertThat(sql.queryForObject("SELECT state FROM research_portfolio_configuration WHERE id=?", String.class, first.path("configurationId").asText())).isEqualTo("REPLACED");
        assertThat(sql.queryForObject("SELECT replaced_by FROM research_portfolio_configuration WHERE id=?", String.class, first.path("configurationId").asText())).isEqualTo(cash.path("configurationId").asText());
        assertThat(sql.queryForObject("SELECT weight_ratio FROM research_portfolio_configuration_member WHERE configuration_id=?", java.math.BigDecimal.class, cash.path("configurationId").asText())).isEqualByComparingTo("0.8");
        JsonNode held = p03().adopt(id, p03Decision(id, "EXIT_RISK"));
        assertThat(held.path("adoptionStatus").asText()).isEqualTo("NO_ACTION");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration", Integer.class)).isEqualTo(2);
        p03Time("2026-12-23T18:01:00");
        research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(id,
            new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-23"), null, null));
        p03Time("2026-12-24T09:14:00");
        JsonNode cleared = p03().adopt(id, p03Decision(id, "DECISION"));
        assertThat(cleared.path("adoptionStatus").asText()).isEqualTo("ADOPTED");
        assertThat(cleared.path("effectiveDate").asText()).isEqualTo("2026-12-24");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration_member WHERE configuration_id=?", Integer.class, cleared.path("configurationId").asText())).isZero();
        p03Time("2026-12-24T18:01:00");
        research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(id,
            new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-24"), null, null));
        JsonNode result = storedJson("SELECT result_json FROM research_portfolio_snapshot WHERE portfolio_id=? AND trade_date='2026-12-24'", id);
        assertThat(result.path("cashWeight").asText()).isEqualTo("1.000000000000000000");
        assertThat(new java.math.BigDecimal(result.path("netValue").asText())).isEqualByComparingTo("1.008");
    }

    /** Stage NO_DECISION and genuine custom failure produce no P target, including the background consumer. */
    @Test
    void p03StageUnknownAndUploadFailureNeverPublish() throws Exception {
        seedRunnerInputs();
        registerExecutableTemplates();
        JsonNode unknown = executableStages("p03-stage-unknown", Map.of("SELECTION", Map.of("include-suspended", true,
            "ranking", Map.of("metric-code", "A", "direction", "DESC"))));
        writeRunnerCoverage(unknown.at("/snapshot/metrics/A/binding"));
        sql.update("DELETE FROM type_exchange_data.price_stock WHERE full_symbol='000301.SZ'");
        p03Time("2026-12-23T09:14:00");
        String id = p03Instance(unknown, "P03-UNKNOWN");
        String decision = p03Decision(id, "DECISION");
        p03().consume();
        assertThat(p03().adopt(id, decision).path("reason").asText()).contains("NO_DECISION");
        JsonNode failed = g3Publication("p03-upload-fail", true);
        String failureId = p03Instance(failed, "P03-FAILED");
        StrategyEventView event = runtime().manual(p03().instance(failureId).id(), "DECISION");
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status()).isEqualTo("FAILED");
        p03().consume();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration", Integer.class)).isZero();
    }

    /** Real SQL failure rolls back adoption/member/header/P revision; concurrent retries return the same original. */
    @Test
    void p03AdoptionSqlRollbackConcurrentIdempotencyAndStaleRevision() throws Exception {
        JsonNode publication = runtimePublication("p03-adoption-tx");
        p03Time("2026-12-23T09:14:00");
        String id = p03Instance(publication, "P03-TX");
        String decision = p03Decision(id, "DECISION");
        long before = portfolios().get(id).version();
        sql.execute("CREATE TRIGGER p03_fail_adoption BEFORE INSERT ON research_portfolio_adoption FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='isolated P adoption rollback'");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> p03().adopt(id, decision)).isInstanceOf(RuntimeException.class);
        } finally {
            sql.execute("DROP TRIGGER p03_fail_adoption");
        }
        assertThat(portfolios().get(id).version()).isEqualTo(before);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration_member", Integer.class)).isZero();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<JsonNode> a = workers.submit(() -> p03().adopt(id, decision));
            Future<JsonNode> b = workers.submit(() -> p03().adopt(id, decision));
            assertThat(a.get(10, TimeUnit.SECONDS)).isEqualTo(b.get(10, TimeUnit.SECONDS));
        } finally {
            workers.shutdownNow();
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration", Integer.class)).isEqualTo(1);
        String staleId = p03Instance(publication, "P03-STALE");
        String staleDecision = p03Decision(staleId, "DECISION");
        // An actual independent edit advances the P revision after successful S execution.
        portfolios().update(staleId, new com.exchange.platform.research.api.request.PortfolioSaveRequest("P03-STALE", "edited", null, java.util.List.of(com.exchange.platform.common.core.enums.MarketAssetType.STOCK), null, portfolios().get(staleId).version(), "STRATEGY", "INDEPENDENT", publication.path("strategyId").asText(), "1.0.0"));
        assertThat(p03().adopt(staleId, staleDecision).path("reason").asText()).contains("STALE_P_STATE");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration WHERE portfolio_id=?", Integer.class, staleId)).isZero();
    }

    /** Missing/invalid original NAV and missing source rows refuse; the last good snapshot is never overwritten. */
    @Test
    void p03MissingSnapshotAndSourceAreNotInitialCash() throws Exception {
        JsonNode publication = runtimePublication("p03-missing");
        p03Prices();
        p03Time("2026-12-23T09:14:00");
        String id = p03Instance(publication, "P03-MISSING");
        p03().adopt(id, p03Decision(id, "DECISION"));
        p03Time("2026-12-24T09:14:00");
        StrategyEventView event = runtime().manual(p03().instance(id).id(), "DECISION");
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status()).isEqualTo("FAILED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
        p03Time("2026-12-23T18:01:00");
        sql.update("DELETE FROM type_exchange_data.p03_prices WHERE trade_date='2026-12-23'");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(id,
            new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-23"), null, null))).isInstanceOf(RuntimeException.class);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_snapshot", Integer.class)).isZero();
        sql.update("INSERT INTO type_exchange_data.p03_prices VALUES('000001.SZ','2026-12-23',10.1,10)");
        research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(id,
            new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-23"), null, null));
        sql.update("UPDATE research_portfolio_snapshot SET current_slot=NULL WHERE portfolio_id=?", id);
        p03Time("2026-12-24T09:14:00");
        runtime().retry(event.id());
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status()).isEqualTo("FAILED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_snapshot", Integer.class)).isEqualTo(1);
    }

    /** A late genuine Runner result after pause cannot commit; P/S originals stay mutually consistent. */
    @Test
    void p03LateWorkerAndBusyLifecycleNeverHoldArtifactGate() throws Exception {
        JsonNode publication = g3Publication("p03-late", false);
        p03Time("2026-12-23T09:14:00");
        String id = p03Instance(publication, "P03-LATE");
        StrategyEventView event = runtime().manual(p03().instance(id).id(), "DECISION");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        holdRunner();
        try {
            Future<?> active = worker.submit(() -> runtime().execute(event.id()));
            waitFor(() -> Files.exists(directory.resolve("runner-entered")));
            StrategyInstanceView running = p03().instance(id);
            p03().control(id, running.revision(), false);
            Files.writeString(directory.resolve("runner-release"), "release");
            active.get(30, TimeUnit.SECONDS);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration", Integer.class)).isZero();
            org.springframework.transaction.support.TransactionTemplate tx = new org.springframework.transaction.support.TransactionTemplate(
                research.getBean(org.springframework.transaction.PlatformTransactionManager.class));
            tx.executeWithoutResult(status -> {
                research.getBean(com.exchange.platform.research.mapper.PortfolioMapper.class).lockById(id);
                Future<Boolean> denied = worker.submit(() -> {
                    try {
                        portfolios().archive(id, portfolios().get(id).version());
                        return false;
                    } catch (com.exchange.platform.common.core.exception.BusinessException busy) {
                        assertThat(busy.getCode()).isEqualTo(40901);
                        assertThat(busy.getMessage()).contains("组合正在修改");
                        return true;
                    }
                });
                try {
                    assertThat(denied.get(3, TimeUnit.SECONDS)).isTrue();
                    assertThat(worker.submit(() -> cleanup().preview("custom-complete", "1.0.0")).get(3, TimeUnit.SECONDS)
                        .at("/impact/canClean").asBoolean()).isFalse();
                } catch (Exception failure) {
                    throw new IllegalStateException(failure);
                }
            });
        } finally {
            Files.writeString(directory.resolve("runner-release"), "release");
            Files.writeString(directory.resolve("control.json"), "{}");
            worker.shutdownNow();
        }
    }

    /** A real running upload remains protected while paused, then archived originals survive actual byte cleanup. */
    @Test
    void p03ArchiveCleanupRetainsOriginalsAndPauseProtection() throws Exception {
        JsonNode publication = g3Publication("p03-cleanup", false);
        p03Time("2026-12-23T09:14:00");
        String id = p03Instance(publication, "P03-CLEANUP");
        JsonNode adoption = p03().adopt(id, p03Decision(id, "DECISION"));
        p03Prices();
        sql.update("INSERT INTO type_exchange_data.p03_prices SELECT '000002.SZ',trade_date,close,pre_close FROM type_exchange_data.p03_prices WHERE full_symbol='000001.SZ'");
        p03Time("2026-12-23T18:01:00");
        research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(id,
            new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-23"), null, null));
        JsonNode retainedAnalysis = research.getBean(com.exchange.platform.research.service.PortfolioPerformanceReportService.class)
            .create(id, java.time.LocalDate.parse("2026-12-23"), java.time.LocalDate.parse("2026-12-23"), null, "s07-cleanup");
        StrategyInstanceView running = p03().instance(id);
        p03().control(id, running.revision(), false);
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        assertThat(cleanup().preview("custom-complete", "1.0.0").at("/impact/canClean").asBoolean()).isFalse();
        portfolios().archive(id, portfolios().get(id).version());
        JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
        assertThat(preview.at("/impact/canClean").asBoolean()).as(preview.toString()).isTrue();
        cleanup().confirm("custom-complete", "1.0.0", preview.path("id").asText());
        assertThat(portfolios().strategy(id).artifactsRetained()).isFalse();
        g5ReadAllOriginals(adoption.path("decisionId").asText());
        s07CleanedOfflineAnalysis(adoption.path("decisionId").asText(), "PORTFOLIO_ANALYSIS", retainedAnalysis);
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        long count = sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_strategy_state", Long.class);
        assertThat(p03().state(id, adoption.path("stateId").asText()).path("original").isObject()).isTrue();
        assertThat(originalGet("/decisions/" + adoption.path("decisionId").asText() + "/feedback").path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_strategy_state", Long.class)).isEqualTo(count);
    }


    /** A fresh P supports actual STAGE execution; lifetime uniqueness and lifecycle SQL writes are atomic. */
    @Test
    void p03StageExecutionConcurrentCreateAndLifecycleRollback() throws Exception {
        runtimePublication("p03-stage-seed");
        JsonNode stage = executableStages("p03-stage-live", Map.of("SELECTION", Map.of("universe", List.of("000001.SZ"), "include-suspended", true)));
        p03Time("2026-12-23T09:14:00");
        String id = portfolios().create(p01Input(stage, "P03-CONCURRENT")).id();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        java.util.concurrent.Callable<Boolean> create = () -> {
            try {
                p03().create(id, json.valueToTree(Map.of("DECISION", "09:00:00", "EXIT_RISK", "09:10:00")));
                return true;
            } catch (RuntimeException rejected) {
                return false;
            }
        };
        try {
            Future<Boolean> a = workers.submit(create);
            Future<Boolean> b = workers.submit(create);
            assertThat(java.util.List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS))).containsExactlyInAnyOrder(true, false);
        } finally {
            workers.shutdownNow();
        }
        StrategyInstanceView instance = p03().instance(id);
        sql.update("UPDATE research_strategy_instance SET created_at='2026-12-21 00:00:00' WHERE id=?", instance.id());
        p03().control(id, instance.revision(), true);
        JsonNode adoption = p03().adopt(id, p03Decision(id, "DECISION"));
        assertThat(adoption.path("adoptionStatus").asText()).as(adoption.toString()).isEqualTo("ADOPTED");
        sql.execute("CREATE TRIGGER p03_fail_pause BEFORE UPDATE ON research_portfolio FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='isolated P lifecycle rollback'");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> p03().control(id, p03().instance(id).revision(), false)).isInstanceOf(RuntimeException.class);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().archive(id, portfolios().get(id).version())).isInstanceOf(RuntimeException.class);
        } finally {
            sql.execute("DROP TRIGGER p03_fail_pause");
        }
        assertThat(p03().instance(id).status()).isEqualTo("RUNNING");
        assertThat(sql.queryForObject("SELECT state FROM research_portfolio_configuration WHERE id=?", String.class, adoption.path("configurationId").asText())).isEqualTo("ACCEPTED");
        assertThat(portfolios().get(id).status()).isEqualTo("PUBLISHED");
        // Archive while running performs stop + pending cancellation + archive in a single transaction.
        portfolios().archive(id, portfolios().get(id).version());
        assertThat(p03().instance(id).status()).isEqualTo("STOPPED");
        assertThat(portfolios().get(id).status()).isEqualTo("ARCHIVED");
        assertThat(sql.queryForObject("SELECT state FROM research_portfolio_configuration WHERE id=?", String.class, adoption.path("configurationId").asText())).isEqualTo("CANCELLED");
    }

    /** Real Chrome/Vite -> Gateway -> P/S -> Python/SQL, then drift, route fencing and offline original reads. */
    @Test
    void p03BrowserTheoryLoopAndOfflineOriginalsThroughGateway() throws Exception {
        JsonNode publication = runtimePublication("p03-browser");
        p03Prices();
        p03Time("2026-12-23T09:14:00");
        String id = portfolios().create(p01Input(publication, "P03-BROWSER")).id();
        String other = portfolios().create(p01Input(publication, "P03-BROWSER-OTHER")).id();
        int port = freePort();
        Path jar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
            "-jar", jar.toString(), "--server.address=127.0.0.1", "--server.port=" + port, "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + researchPort);
        Process gateway = builder.redirectErrorStream(true).redirectOutput(directory.resolve("p03-gateway.log").toFile()).start();
        processes.add(gateway);
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + port + "/actuator/health", String.class).getStatusCode().is2xxSuccessful());
            Path result = directory.resolve("p03-browser-result.json");
            ProcessBuilder browser = new ProcessBuilder("node", "--test", "tests/portfolio-gateway.browser.cjs")
                .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browser.environment().put("PORTFOLIO_GATEWAY_URL", "http://127.0.0.1:" + port);
            browser.environment().put("PORTFOLIO_E2E_RESULT_FILE", result.toString());
            browser.environment().put("PORTFOLIO_E2E_SPEC", json.writeValueAsString(Map.of("runtime", true, "id", id, "otherId", other)));
            Process node = browser.redirectErrorStream(true).redirectOutput(directory.resolve("p03-browser.log").toFile()).start();
            processes.add(node);
            java.util.Set<String> aligned = new java.util.HashSet<>();
            java.util.Set<String> phases = new java.util.HashSet<>();
            long originalCount = -1;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(110);
            while (node.isAlive() && System.nanoTime() < deadline) {
                for (String instance : sql.queryForList("SELECT instance_id FROM research_portfolio_strategy_binding", String.class)) {
                    if (aligned.add(instance)) {
                        // Align database creation time with the fixture clock, never positions/revisions/results.
                        sql.update("UPDATE research_strategy_instance SET created_at='2026-12-21 00:00:00' WHERE id=?", instance);
                    }
                }
                for (String event : sql.queryForList("SELECT id FROM research_strategy_event WHERE status='PENDING'", String.class)) {
                    runtime().execute(event);
                }
                p03().consume();
                for (String phase : List.of("close", "next", "offline")) {
                    if (Files.exists(Path.of(result + "." + phase)) && phases.add(phase)) {
                        if ("close".equals(phase)) {
                            p03Time("2026-12-23T18:01:00");
                        } else if ("next".equals(phase)) {
                            p03Time("2026-12-24T09:14:00");
                        } else {
                            Files.writeString(directory.resolve("runner-coverage.json"), "[]");
                            sql.update("UPDATE dataset SET dataset_status=0");
                            originalCount = sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_strategy_state", Long.class);
                        }
                        Files.writeString(Path.of(result + "." + phase + "-ready"), "ready");
                    }
                }
                Thread.sleep(50);
            }
            assertThat(node.isAlive()).isFalse();
            assertThat(node.exitValue()).as(Files.readString(directory.resolve("p03-browser.log"))).isZero();
            assertThat(json.readTree(Files.readString(result)).path("instanceId").asText()).isEqualTo(p03().instance(id).id());
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_adoption WHERE portfolio_id=?", Integer.class, id)).isEqualTo(2);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_snapshot WHERE portfolio_id=?", Integer.class, id)).isEqualTo(1);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_strategy_state", Long.class)).isEqualTo(originalCount);
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
        } finally {
            stop(gateway);
        }
    }

    /** Adoption uses actual trusted submission, including delayed consumption across closed days. */
    @Test
    void p03LateSubmissionAcrossHolidayDoesNotBackdate() throws Exception {
        JsonNode publication = runtimePublication("p03-holiday");
        p03Time("2026-12-23T09:14:00");
        String id = p03Instance(publication, "P03-HOLIDAY");
        String decision = p03Decision(id, "DECISION");
        sql.update("INSERT INTO md_market_trade_cal VALUES('2026-12-25',0,'2026-12-24'),('2026-12-26',0,'2026-12-24'),('2026-12-27',0,'2026-12-24'),('2026-12-28',1,'2026-12-24')");
        p03Time("2026-12-25T09:14:00");
        JsonNode adoption = p03().adopt(id, decision);
        assertThat(adoption.path("adoptionStatus").asText()).isEqualTo("ADOPTED");
        assertThat(adoption.path("effectiveDate").asText()).isEqualTo("2026-12-28");
        assertThat(sql.queryForObject("SELECT submitted_at FROM research_portfolio_configuration WHERE id=?", java.time.LocalDateTime.class, adoption.path("configurationId").asText()))
            .isEqualTo(java.time.LocalDateTime.parse("2026-12-25T01:14:00"));
    }

    /** Replays retained observed 600000.SH closes through real P/S, then proves a removed price is not zero return. */
    @Test
    void p03ObservedSourceReplayAndMissingBoundary() throws Exception {
        JsonNode publication = hPublication("p03-source-replay", "0.5", List.of("600000.SH"));
        JsonNode sample = json.readTree(Files.readString(Path.of("../../../docs/acceptance/h-d2-source-sample.json")));
        sql.update("INSERT INTO md_market_asset_stock(asset_code,asset_name,exchange_code,currency_code,list_date) VALUES('600000.SH','source replay','SSE','CNY','2000-01-01')");
        sql.update("DELETE FROM type_exchange_data.h_price");
        for (JsonNode day : sample.path("datasetRows")) {
            for (JsonNode value : day.path("rows")) {
                sql.update("INSERT INTO type_exchange_data.h_price VALUES(?,?,?,?)", value.path("full_symbol").asText(),
                    value.path("trade_date").asText(), value.path("close").asText(), value.path("pre_close").asText());
            }
        }
        JsonNode coverage = json.readTree(Files.readString(directory.resolve("runner-coverage.json")));
        ArrayNode assets = json.createArrayNode();
        for (int index = 1; index <= 301; index++) {
            assets.addObject().put("assetCode", String.format("%06d.SZ", index)).put("exchangeCode", "SZSE")
                .put("currencyCode", "CNY").put("listDate", "2000-01-01").putNull("delistDate");
        }
        assets.addObject().put("assetCode", "600000.SH").put("exchangeCode", "SSE")
            .put("currencyCode", "CNY").put("listDate", "2000-01-01").putNull("delistDate");
        ((ObjectNode) coverage.get(0)).put("definitionHash", com.exchange.platform.research.service.support.StrategyRunnerProtocol.hash(assets));
        Files.writeString(directory.resolve("runner-coverage.json"), coverage.toString());
        p03Time("2026-12-16T09:14:00");
        String id = p03Instance(publication, "P03-SOURCE");
        sql.update("UPDATE research_strategy_instance SET created_at='2026-12-01 00:00:00' WHERE id=?", p03().instance(id).id());
        JsonNode adoption = p03().adopt(id, p03Decision(id, "DECISION"));
        assertThat(adoption.path("effectiveDate").asText()).isEqualTo("2026-12-16");
        p03Time("2026-12-16T18:01:00");
        research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(id,
            new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-16"), null, null));
        JsonNode original = storedJson("SELECT result_json FROM research_portfolio_snapshot WHERE portfolio_id=?", id);
        // Independent expression: 50% cash + 50% * observed 10.40 / 10.32, rounded once to 18 places.
        assertThat(original.path("netValue").asText()).isEqualTo("1.003875968992248062");
        String snapshotId = sql.queryForObject("SELECT id FROM research_portfolio_snapshot WHERE portfolio_id=?", String.class, id);
        p03Time("2026-12-17T09:14:00");
        String next = p03Decision(id, "DECISION");
        JsonNode input = storedJson("SELECT investment_state_json FROM research_strategy_run WHERE id=(SELECT run_id FROM research_strategy_decision WHERE id=?)", next);
        assertThat(input.path("netValue")).isEqualTo(original.path("netValue"));
        assertThat(input.at("/holdings/600000.SH/holdingDays").asInt()).isEqualTo(1);
        sql.update("DELETE FROM type_exchange_data.h_price WHERE trade_date='2026-12-17'");
        p03Time("2026-12-17T18:01:00");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(id,
            new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse("2026-12-17"), null, null))).isInstanceOf(RuntimeException.class);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_snapshot WHERE portfolio_id=?", Integer.class, id)).isEqualTo(1);
        assertThat(storedJson("SELECT result_json FROM research_portfolio_snapshot WHERE id=?", snapshotId)).isEqualTo(original);
    }

    /** Real P adoption/stop/archive compete on the same scope; every winner leaves one coherent original lifecycle. */
    @Test
    void p03ConcurrentAdoptPauseArchiveLeaveNoPendingTarget() throws Exception {
        JsonNode publication = runtimePublication("p03-control-races");
        p03Time("2026-12-23T09:14:00");
        String id = p03Instance(publication, "P03-CONTROL-RACE");
        String decision = p03Decision(id, "DECISION");
        long version = portfolios().get(id).version();
        long revision = p03().instance(id).revision();
        ExecutorService workers = Executors.newFixedThreadPool(3);
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        try {
            Future<?> adopt = workers.submit(() -> {
                try { go.await(); p03().adopt(id, decision); }
                catch (com.exchange.platform.common.core.exception.BusinessException refused) { /* retry after the competing lifecycle commits */ }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IllegalStateException(interrupted); }
            });
            Future<?> pause = workers.submit(() -> {
                try { go.await(); p03().control(id, revision, false); }
                catch (com.exchange.platform.common.core.exception.BusinessException refused) { /* exact revision can lose */ }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IllegalStateException(interrupted); }
            });
            Future<?> archive = workers.submit(() -> {
                try { go.await(); portfolios().archive(id, version); }
                catch (com.exchange.platform.common.core.exception.BusinessException refused) { /* exact revision can lose */ }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IllegalStateException(interrupted); }
            });
            go.countDown();
            adopt.get(15, TimeUnit.SECONDS);
            pause.get(15, TimeUnit.SECONDS);
            archive.get(15, TimeUnit.SECONDS);
        } finally {
            workers.shutdownNow();
        }
        if (!"ARCHIVED".equals(portfolios().get(id).status())) {
            portfolios().archive(id, portfolios().get(id).version());
        }
        JsonNode retained = p03().adopt(id, decision);
        assertThat(java.util.Set.of("ADOPTED", "REJECTED")).contains(retained.path("adoptionStatus").asText());
        assertThat(portfolios().get(id).status()).isEqualTo("ARCHIVED");
        assertThat(p03().instance(id).status()).isEqualTo("STOPPED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration WHERE portfolio_id=? AND state='ACCEPTED'", Integer.class, id)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_adoption WHERE decision_id=?", Integer.class, decision)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio_strategy_binding WHERE portfolio_id=?", Integer.class, id)).isEqualTo(1);
    }
    /** Production daily environment, with server clock only supplied by the fixture. */
    private com.exchange.platform.research.service.DailyInvestmentService h09() {
        return research.getBean(com.exchange.platform.research.service.DailyInvestmentService.class);
    }

    private String h09Account(String code) {
        return accounts().create(new com.exchange.platform.research.api.request.AccountCreateRequest(
            "create-" + code, code, code, null, "1000.00", null)).id();
    }

    private StrategyInstanceView h09Bind(JsonNode publication, String id, String confirmation) {
        h09().bind(id, accounts().get(id).version(), publication.path("strategyId").asText(), "1.0.0",
            json.valueToTree(Map.of("DECISION", "09:14:00", "EXIT_RISK", "09:14:00")), confirmation);
        StrategyInstanceView i = h09().admit(id);
        sql.update("UPDATE research_strategy_instance SET created_at='2026-12-21 00:00:00' WHERE id=?", i.id());
        return h09().control(id, i.revision(), true);
    }

    private String h09Decision(String id, String type) {
        String instance = h09().current(id).path("instanceId").asText();
        StrategyEventView event = runtime().manual(instance, type);
        runtime().execute(event.id());
        assertThat(runtime().event(event.id()).status()).as(event.id() + " " + sql.queryForList(
            "SELECT status,diagnostic_json FROM research_strategy_run WHERE event_id=?", event.id())).isEqualTo("SUCCEEDED");
        return sql.queryForObject("SELECT id FROM research_strategy_decision WHERE event_id=?", String.class, event.id());
    }

    /** Known cash/quantity/cost, manual confirmation, actual feedback and independent second account. */
    @Test
    void h09DailyActualManualExecutionAndNextState() throws Exception {
        JsonNode publication = hPublication("h09-loop", "0.8", List.of("000001.SZ", "000002.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-LOOP");
        String other = h09Account("H09-OTHER");
        StrategyInstanceView instance = h09Bind(publication, id, "MANUAL");
        h09Bind(publication, other, "MANUAL");
        String decision = h09Decision(id, "DECISION");
        JsonNode adopted = h09().adopt(id, decision);
        assertThat(adopted.path("executionStatus").asText()).isEqualTo("PENDING_WINDOW");
        assertThat(h09().adopt(id, decision)).isEqualTo(adopted);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().adopt(other, decision)).hasMessageContaining("账户");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> research.getBean(com.exchange.platform.research.service.AccountOrderService.class)
            .preview(id, new com.exchange.platform.research.api.request.AccountOrderRequest("manual", "000001.SZ", "BUY", "10", accounts().get(id).version())))
            .hasMessageContaining("自主");
        p03Time("2026-12-23T09:15:00");
        String execution = adopted.path("id").asText();
        JsonNode plan = h09().plan(id, execution);
        assertThat(plan.path("executionStatus").asText()).isEqualTo("READY");
        JsonNode result = h09().confirm(id, execution, plan.path("revision").asLong());
        assertThat(result.path("executionStatus").asText()).isEqualTo("COMPLETED");
        assertThat(accounts().get(id).cash()).isEqualTo("200.00");
        assertThat(sql.queryForList("SELECT quantity,average_cost FROM research_account_position WHERE account_id=? ORDER BY asset_code", id))
            .hasSize(2);
        assertThat(sql.queryForObject("SELECT SUM(quantity) FROM research_account_position WHERE account_id=?", java.math.BigDecimal.class, id)).isEqualByComparingTo("80");
        assertThat(accounts().reconcile(id).consistent()).isTrue();
        assertThat(h09().confirm(id, execution, plan.path("revision").asLong())).isEqualTo(result);
        assertThat(originalGet("/decisions/" + decision + "/feedback").at("/records/0/executionStatus").asText()).isEqualTo("COMPLETED");
        assertThat(accounts().get(other).cash()).isEqualTo("1000.00");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_backtest_task", Integer.class)).isZero();
        p03Time("2026-12-24T09:14:00");
        String next = h09Decision(id, "DECISION");
        JsonNode state = storedJson("SELECT investment_state_json FROM research_strategy_run WHERE id=(SELECT run_id FROM research_strategy_decision WHERE id=?)", next);
        assertThat(state.at("/holdings/000001.SZ/quantity").asText()).startsWith("40");
        assertThat(state.at("/holdings/000001.SZ/cost").asText()).startsWith("10");
        assertThat(state.at("/holdings/000001.SZ/holdingDays").asInt()).isEqualTo(1);
        assertThat(state.path("availableAmount").asText()).isEqualTo("200.00");
    }

    /** A changed deposit/revision or reference price invalidates confirmation, without partial orders. */
    @Test
    void h09StaleConfirmationCancellationAndExpiry() throws Exception {
        JsonNode publication = hPublication("h09-stale", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-STALE");
        h09Bind(publication, id, "MANUAL");
        JsonNode adopted = h09().adopt(id, h09Decision(id, "DECISION"));
        String eid = adopted.path("id").asText();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().plan(id, eid)).hasMessageContaining("窗口");
        p03Time("2026-12-23T09:15:00");
        JsonNode plan = h09().plan(id, eid);
        accounts().cashFlow(id, new com.exchange.platform.research.api.request.AccountCashFlowRequest("deposit", "DEPOSIT", "100.00", "fund"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().confirm(id, eid, plan.path("revision").asLong())).hasMessageContaining("修订");
        JsonNode refreshed = h09().plan(id, eid);
        sql.update("UPDATE type_exchange_data.h_price SET close=11 WHERE trade_date='2026-12-22' AND full_symbol='000001.SZ'");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().confirm(id, eid, refreshed.path("revision").asLong())).hasMessageContaining("参考价");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=?", Integer.class, id)).isZero();
        JsonNode cancelled = h09().cancel(id, eid, refreshed.path("revision").asLong());
        assertThat(cancelled.path("executionStatus").asText()).isEqualTo("CANCELLED");
        assertThat(h09().cancel(id, eid, refreshed.path("revision").asLong())).isEqualTo(cancelled);
        p03Time("2026-12-24T09:14:00");
        JsonNode next = h09().adopt(id, h09Decision(id, "DECISION"));
        p03Time("2026-12-25T09:15:00");
        assertThat(h09().plan(id, next.path("id").asText()).path("executionStatus").asText()).isEqualTo("EXPIRED");
        assertThat(accounts().get(id).cash()).isEqualTo("1100.00");
    }

    /** Replacement retains real assets and originals, including replacing the very same version. */
    @Test
    void h09ReplacementKeepsAssetsAndFencesOldScope() throws Exception {
        JsonNode publication = hPublication("h09-replace", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-REPLACE");
        StrategyInstanceView old = h09Bind(publication, id, "AUTO");
        String decision = h09Decision(id, "DECISION");
        h09().consume();
        p03Time("2026-12-23T09:15:00");
        h09().consume();
        assertThat(accounts().get(id).cash()).isEqualTo("500.00");
        assertThat(sql.queryForObject("SELECT quantity FROM research_account_position WHERE account_id=? AND asset_code='000001.SZ'", java.math.BigDecimal.class, id)).isEqualByComparingTo("50");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().custom(id, accounts().get(id).version())).hasMessageContaining("停止");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> accounts().status(id,
            new com.exchange.platform.research.api.request.AccountStatusRequest(accounts().get(id).version(), false))).hasMessageContaining("停止");
        sql.update("UPDATE type_exchange_data.h_price SET close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-23'");
        p03Time("2026-12-24T09:14:00");
        String pendingDecision = h09Decision(id, "DECISION");
        JsonNode pending = h09().adopt(id, pendingDecision);
        JsonNode previous = h09().current(id);
        long ledger = sql.queryForObject("SELECT COUNT(*) FROM research_account_event WHERE account_id=?", Long.class, id);
        StrategyInstanceView fresh = h09Bind(publication, id, "MANUAL");
        assertThat(fresh.id()).isNotEqualTo(old.id());
        assertThat(h09().current(id).path("previousBindingId")).isEqualTo(previous.path("id"));
        assertThat(runtime().instance(old.id()).status()).isEqualTo("STOPPED");
        assertThat(h09().execution(id, pending.path("id").asText()).path("executionStatus").asText()).isEqualTo("CANCELLED");
        assertThat(accounts().get(id).cash()).isEqualTo("500.00");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_event WHERE account_id=?", Long.class, id)).isEqualTo(ledger);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().control(old.id(), runtime().instance(old.id()).revision(), true)).hasMessageContaining("绑定");
        String next = h09Decision(id, "DECISION");
        JsonNode state = storedJson("SELECT investment_state_json FROM research_strategy_run WHERE id=(SELECT run_id FROM research_strategy_decision WHERE id=?)", next);
        assertThat(state.at("/holdings/000001.SZ/quantity").asText()).startsWith("50");
        assertThat(state.at("/holdings/000001.SZ/holdingDays").asInt()).isEqualTo(1);
        assertThat(originalGet("/decisions/" + decision + "/feedback").at("/records/0/executionStatus").asText()).isEqualTo("COMPLETED");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().bind(id, accounts().get(id).version(), publication.path("strategyId").asText(),
            "9.9.9", json.valueToTree(Map.of("DECISION", "09:14:00", "EXIT_RISK", "09:14:00")), "AUTO"));
        assertThat(h09().current(id).path("instanceId").asText()).isEqualTo(fresh.id());
        assertThat(runtime().instance(fresh.id()).status()).isEqualTo("RUNNING");
    }

    /** Post-action sizing uses 55 shares and 550 cash, and applies the original dividend exactly once. */
    @Test
    void h09ActionsPrecedeAutomaticSizing() throws Exception {
        JsonNode publication = hPublication("h09-actions", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-ACTIONS");
        h09Bind(publication, id, "AUTO");
        h09Decision(id, "DECISION");
        h09().consume();
        p03Time("2026-12-23T09:15:00");
        h09().consume();
        sql.update("UPDATE type_exchange_data.h_price SET close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-23'");
        Files.writeString(directory.resolve("h-events.json"), json.writeValueAsString(List.of(Map.of(
            "ts_code", "000001.SZ", "end_date", "20251231", "ex_date", "20261224", "div_proc", "实施",
            "cash_div_tax", "1", "stk_div", "0.1", "stk_bo_rate", "0.1", "stk_co_rate", "0", "imp_ann_date", "20261222"))));
        p03Time("2026-12-24T09:14:00");
        String decision = h09Decision(id, "DECISION");
        JsonNode e = h09().adopt(id, decision);
        p03Time("2026-12-24T09:15:00");
        h09().consume();
        JsonNode result = h09().execution(id, e.path("id").asText());
        assertThat(result.at("/plan/input/quantities/000001.SZ").asText()).startsWith("55");
        assertThat(result.at("/plan/input/cash").asText()).isEqualTo("550.00");
        assertThat(result.path("executionStatus").asText()).isEqualTo("COMPLETED");
        h09().consume();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_action WHERE account_id=?", Integer.class, id)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_event WHERE account_id=? AND event_type='DIVIDEND'", Integer.class, id)).isEqualTo(1);
        assertThat(new java.math.BigDecimal(accounts().get(id).shares())).isEqualByComparingTo("1000");
        assertThat(accounts().reconcile(id).consistent()).isTrue();
        com.exchange.platform.research.api.response.AccountPortfolioView.Detail projection = portfolios().account("ACCOUNT:" + id, 1, 20);
        assertThat(projection.source().account().cash()).isEqualTo(accounts().get(id).cash());
        assertThat(new java.math.BigDecimal(projection.positions().records().get(0).quantity())).isEqualByComparingTo(
            sql.queryForObject("SELECT quantity FROM research_account_position WHERE account_id=?", java.math.BigDecimal.class, id));
        assertThat(projection.source().account().shares()).isEqualTo(accounts().get(id).shares());
    }

    /** Cash-only strategy accounts preserve deposit shares, daily snapshots and zero investment return. */
    @Test
    void h09FundsSnapshotsReturnsAndManagementSwitch() throws Exception {
        JsonNode publication = hPublication("h09-funds", "0", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-FUNDS");
        StrategyInstanceView i = h09Bind(publication, id, "MANUAL");
        accounts().cashFlow(id, new com.exchange.platform.research.api.request.AccountCashFlowRequest("deposit", "DEPOSIT", "200.00", "external"));
        assertThat(new java.math.BigDecimal(accounts().get(id).shares())).isEqualByComparingTo("1200");
        p03Time("2026-12-23T18:01:00");
        var snapshots = research.getBean(com.exchange.platform.research.service.AccountSnapshotService.class);
        snapshots.form(id, new com.exchange.platform.research.api.request.AccountSnapshotRequest("first", java.time.LocalDate.parse("2026-12-23")));
        p03Time("2026-12-24T09:14:00");
        accounts().cashFlow(id, new com.exchange.platform.research.api.request.AccountCashFlowRequest("withdraw", "WITHDRAW", "100.00", "external"));
        assertThat(new java.math.BigDecimal(accounts().get(id).shares())).isEqualByComparingTo("1100");
        p03Time("2026-12-24T18:01:00");
        snapshots.form(id, new com.exchange.platform.research.api.request.AccountSnapshotRequest("second", java.time.LocalDate.parse("2026-12-24")));
        var returns = research.getBean(com.exchange.platform.research.service.AccountReturnService.class).calculate(id,
            new com.exchange.platform.research.api.request.AccountReturnRequest("returns", java.time.LocalDate.parse("2026-12-23"), java.time.LocalDate.parse("2026-12-24")));
        assertThat(new java.math.BigDecimal(json.readTree(returns.resultJson()).at("/summary/intervalReturn").asText())).isEqualByComparingTo("0");
        h09().control(id, i.revision(), false);
        h09().custom(id, accounts().get(id).version());
        assertThat(accounts().get(id).managementMode()).isEqualTo("CUSTOM");
        assertThat(accounts().get(id).cash()).isEqualTo("1100.00");
        assertThat(h09().current(id).isNull()).isTrue();
        accounts().status(id, new com.exchange.platform.research.api.request.AccountStatusRequest(accounts().get(id).version(), false));
        assertThat(accounts().get(id).status()).isEqualTo("DISABLED");
        String historical = hAccount("h09-forbidden", "one", "1000.00");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().bind(historical, 1, publication.path("strategyId").asText(), "1.0.0",
            json.valueToTree(Map.of("DECISION", "09:14:00", "EXIT_RISK", "09:14:00")), "MANUAL")).hasMessageContaining("日常");
    }

    /** Failure midway through fills rolls the entire H execution back, and duplicate confirmation is idempotent. */
    @Test
    void h09SqlRollbackAndConcurrentConfirm() throws Exception {
        JsonNode publication = hPublication("h09-tx", "0.8", List.of("000001.SZ", "000002.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-TX");
        h09Bind(publication, id, "MANUAL");
        String decision = h09Decision(id, "DECISION");
        sql.execute("CREATE TRIGGER h09_adopt_failure BEFORE INSERT ON research_account_execution FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='h09 injected'");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().adopt(id, decision));
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_execution WHERE account_id=?", Integer.class, id)).isZero();
        } finally { sql.execute("DROP TRIGGER h09_adopt_failure"); }
        JsonNode adopted = h09().adopt(id, decision);
        String eid = adopted.path("id").asText();
        p03Time("2026-12-23T09:15:00");
        JsonNode plan = h09().plan(id, eid);
        sql.execute("CREATE TRIGGER h09_fill_failure BEFORE INSERT ON research_account_position FOR EACH ROW BEGIN IF NEW.asset_code='000002.SZ' THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='h09 second fill injected'; END IF; END");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().confirm(id, eid, plan.path("revision").asLong()));
            assertThat(accounts().get(id).cash()).isEqualTo("1000.00");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=?", Integer.class, id)).isZero();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_position WHERE account_id=?", Integer.class, id)).isZero();
            assertThat(h09().execution(id, eid).path("executionStatus").asText()).isEqualTo("READY");
        } finally { sql.execute("DROP TRIGGER h09_fill_failure"); }
        var worker = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var one = worker.submit(() -> h09().confirm(id, eid, plan.path("revision").asLong()));
            var two = worker.submit(() -> h09().confirm(id, eid, plan.path("revision").asLong()));
            assertThat(one.get(15, TimeUnit.SECONDS).path("executionStatus").asText()).isEqualTo("COMPLETED");
            assertThat(two.get(15, TimeUnit.SECONDS).path("executionStatus").asText()).isEqualTo("COMPLETED");
        } finally { worker.shutdownNow(); }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=? AND status='FILLED'", Integer.class, id)).isEqualTo(2);
        assertThat(accounts().reconcile(id).consistent()).isTrue();
    }

    /** The H unique reservation and S created hook prevent a second stopped or running instance. */
    @Test
    void h09ConcurrentBindingAndReplacementRollback() throws Exception {
        JsonNode publication = hPublication("h09-race", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-RACE");
        long revision = accounts().get(id).version();
        var worker = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> bind = () -> {
                try {
                    h09().bind(id, revision, publication.path("strategyId").asText(), "1.0.0",
                        json.valueToTree(Map.of("DECISION", "09:14:00", "EXIT_RISK", "09:14:00")), "MANUAL");
                    return true;
                } catch (com.exchange.platform.common.core.exception.BusinessException refused) { return false; }
            };
            var one = worker.submit(bind);
            var two = worker.submit(bind);
            assertThat(List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS))).containsExactlyInAnyOrder(true, false);
            StrategyInstanceView i = h09().admit(id);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().create(
                new com.exchange.platform.research.api.request.StrategyInstanceCreateRequest(publication.path("strategyId").asText(), "1.0.0",
                    "DAILY_ACCOUNT", id, h09().current(id).path("id").asText(), json.valueToTree(Map.of("DECISION", "09:14:00", "EXIT_RISK", "09:14:00"))))).hasMessageContaining("绑定");
            sql.update("UPDATE research_strategy_instance SET created_at='2026-12-21 00:00:00' WHERE id=?", i.id());
            h09().control(id, i.revision(), true);
            String pending = h09().adopt(id, h09Decision(id, "DECISION")).path("id").asText();
            JsonNode before = h09().current(id);
            sql.execute("CREATE TRIGGER h09_binding_failure BEFORE INSERT ON research_daily_strategy_binding FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='h09 injected'");
            try {
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().bind(id, accounts().get(id).version(), publication.path("strategyId").asText(), "1.0.0",
                    json.valueToTree(Map.of("DECISION", "09:14:00", "EXIT_RISK", "09:14:00")), "AUTO"));
                assertThat(h09().current(id)).isEqualTo(before);
                assertThat(h09().execution(id, pending).path("executionStatus").asText()).isEqualTo("PENDING_WINDOW");
            } finally { sql.execute("DROP TRIGGER h09_binding_failure"); }
        } finally { worker.shutdownNow(); }
    }

    /** DEVELOPMENT executes explicit cash and HOLD with original state, and same-window decisions replace safely. */
    @Test
    void h09DevelopmentExplicitCashHoldAndReplacement() throws Exception {
        String algorithm = "    state[\"events\"] += 1\n"
            + "    if not context[\"sample\"]:\n"
            + "        output = {\"weights\": {\"000001.SZ\": \"0.5\"}, \"cashWeight\": \"0.5\"} if state[\"events\"] == 1 else ({\"weights\": {\"000001.SZ\": \"0.8\"}, \"cashWeight\": \"0.2\"} if state[\"events\"] == 2 else {\"weights\": {}, \"cashWeight\": \"1\"})\n"
            + "        return {\"output\": output, \"state\": state, \"evidence\": {\"events\": state[\"events\"]}}\n";
        JsonNode publication = g3Publication("h09-development", false, true, algorithm);
        p03Time("2026-12-22T09:15:00");
        String id = h09Account("H09-DEV");
        h09Bind(publication, id, "AUTO");
        JsonNode first = h09().adopt(id, h09Decision(id, "DECISION"));
        assertThat(first.path("effectiveDate").asText()).isEqualTo("2026-12-23");
        p03Time("2026-12-23T09:14:00");
        JsonNode replacement = h09().adopt(id, h09Decision(id, "DECISION"));
        assertThat(h09().execution(id, first.path("id").asText()).path("executionStatus").asText()).isEqualTo("CANCELLED");
        JsonNode held = h09().adopt(id, h09Decision(id, "EXIT_RISK"));
        assertThat(held.path("executionStatus").asText()).isEqualTo("NO_ACTION");
        assertThat(held.path("reason").asText()).contains("HOLD");
        p03Time("2026-12-23T09:15:00");
        h09().consume();
        assertThat(h09().execution(id, replacement.path("id").asText()).path("executionStatus").asText()).isEqualTo("COMPLETED");
        assertThat(accounts().get(id).cash()).isEqualTo("200.00");
        p03Time("2026-12-24T09:14:00");
        JsonNode cash = h09().adopt(id, h09Decision(id, "DECISION"));
        assertThat(cash.at("/configuration/allCash").asBoolean()).isTrue();
        p03Time("2026-12-24T09:15:00");
        h09().consume();
        assertThat(accounts().get(id).cash()).isEqualTo("1000.00");
        assertThat(sql.queryForObject("SELECT SUM(quantity) FROM research_account_position WHERE account_id=?", java.math.BigDecimal.class, id)).isEqualByComparingTo("0");
        assertThat(h09().execution(id, cash.path("id").asText()).path("executionStatus").asText()).isEqualTo("COMPLETED");
    }

    /** Actual UPLOAD byte execution uses the production daily adapter and real H sell-before-buy fills. */
    @Test
    void h09UploadSellBeforeBuyAndOriginalCleanupProtection() throws Exception {
        JsonNode publication = g3Publication("h09-upload", false);
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-UPLOAD");
        StrategyInstanceView i = h09Bind(publication, id, "AUTO");
        h09Decision(id, "DECISION");
        h09().consume();
        p03Time("2026-12-23T09:15:00");
        h09().consume();
        assertThat(accounts().get(id).cash()).isEqualTo("200.00");
        sql.update("UPDATE type_exchange_data.h_price SET close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-23'");
        p03Time("2026-12-24T09:14:00");
        String decision = h09Decision(id, "DECISION");
        JsonNode adopted = h09().adopt(id, decision);
        p03Time("2026-12-24T09:15:00");
        h09().consume();
        JsonNode result = h09().execution(id, adopted.path("id").asText());
        assertThat(result.at("/plan/sizing/lines/0/side").asText()).isEqualTo("SELL");
        assertThat(result.at("/plan/sizing/lines/1/side").asText()).isEqualTo("BUY");
        assertThat(result.path("executionStatus").asText()).isEqualTo("COMPLETED");
        h09().control(id, runtime().instance(i.id()).revision(), false);
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        assertThat(cleanup().preview("custom-complete", "1.0.0").at("/impact/canClean").asBoolean()).isFalse();
        long states = sql.queryForObject("SELECT COUNT(*) FROM research_daily_account_state", Long.class);
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        sql.update("UPDATE dataset SET dataset_status=0 WHERE dataset_code='DS_STOCK_DAILY_PRICE'");
        assertThat(h09().execution(id, result.path("id").asText())).isEqualTo(result);
        assertThat(h09().state(id, result.at("/result/investmentStateId").asText()).path("holdings").isObject()).isTrue();
        assertThat(originalGet("/decisions/" + decision + "/feedback").at("/records/0/executionStatus").asText()).isEqualTo("COMPLETED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_daily_account_state", Long.class)).isEqualTo(states);
    }

    /** A genuine restricted custom event failure creates no adoptable decision or H trade. */
    @Test
    void h09FailedUploadHasNoDecisionOrTrades() throws Exception {
        JsonNode publication = g3Publication("h09-failed", true);
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-FAILED");
        StrategyInstanceView i = h09Bind(publication, id, "AUTO");
        StrategyEventView e = runtime().manual(i.id(), "DECISION");
        runtime().execute(e.id());
        assertThat(runtime().event(e.id()).status()).isEqualTo("FAILED");
        h09().consume();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE instance_id=?", Integer.class, i.id())).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_execution WHERE account_id=?", Integer.class, id)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=?", Integer.class, id)).isZero();
        assertThat(accounts().get(id).cash()).isEqualTo("1000.00");
    }

    /** Real STAGE decisions execute without a P object; missing metric data produces NO_DECISION. */
    @Test
    void h09StageAndUnknownNeverFabricateTargets() throws Exception {
        hPublication("h09-stage-seed", "0.5", List.of("000001.SZ"));
        JsonNode stage = executableStages("h09-stage", Map.of("SELECTION", Map.of("universe", List.of("000001.SZ"), "include-suspended", true)));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-STAGE");
        h09Bind(stage, id, "AUTO");
        h09Decision(id, "DECISION");
        h09().consume();
        p03Time("2026-12-23T09:15:00");
        h09().consume();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=? AND status='FILLED'", Integer.class, id)).isPositive();
        JsonNode unknown = executableStages("h09-unknown", Map.of("SELECTION", Map.of("include-suspended", true,
            "ranking", Map.of("metric-code", "A", "direction", "DESC"))));
        writeRunnerCoverage(unknown.at("/snapshot/metrics/A/binding"));
        sql.update("DELETE FROM type_exchange_data.price_stock WHERE full_symbol='000301.SZ'");
        p03Time("2026-12-24T09:14:00");
        String other = h09Account("H09-UNKNOWN");
        h09Bind(unknown, other, "AUTO");
        String noDecision = h09Decision(other, "DECISION");
        assertThat(originalGet("/decisions/" + noDecision).at("/result/status").asText()).isEqualTo("NO_DECISION");
        assertThat(h09().adopt(other, noDecision).path("executionStatus").asText()).isEqualTo("NO_ACTION");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=?", Integer.class, other)).isZero();
    }

    /** Real pending order reservations are released atomically when changing to another fixed strategy. */
    @Test
    void h09PendingReservationsReleasedByOtherStrategyReplacement() throws Exception {
        JsonNode publication = hPublication("h09-pending", "0.5", List.of("000001.SZ"));
        JsonNode other = executableComplete("h09-other-strategy", "template-complete",
            Map.of("universe", List.of("000002.SZ"), "target-exposure", "0.5"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-PENDING");
        StrategyInstanceView old = h09Bind(publication, id, "MANUAL");
        JsonNode adopted = h09().adopt(id, h09Decision(id, "DECISION"));
        String eid = adopted.path("id").asText();
        p03Time("2026-12-23T09:15:00");
        h09().plan(id, eid);
        var trades = research.getBean(com.exchange.platform.research.service.AccountOrderService.class);
        var request = new com.exchange.platform.research.api.request.AccountOrderRequest("H09:" + eid + ":000001.SZ:BUY",
            "000001.SZ", "BUY", "50", accounts().get(id).version());
        var preview = trades.dailyPlanPreview(id, eid, request);
        var pending = trades.dailyPlanSubmit(id, eid, new com.exchange.platform.research.api.request.AccountOrderRequest(
            request.eventId(), request.assetCode(), request.side(), request.quantity(), request.version(), preview.fingerprint()));
        assertThat(pending.status()).isEqualTo("PENDING");
        assertThat(accounts().get(id).frozen()).isEqualTo("500.00");
        StrategyInstanceView fresh = h09Bind(other, id, "MANUAL");
        assertThat(fresh.versionId()).isEqualTo(other.path("id").asText());
        assertThat(runtime().instance(old.id()).status()).isEqualTo("STOPPED");
        assertThat(accounts().get(id).cash()).isEqualTo("1000.00");
        assertThat(accounts().get(id).frozen()).isEqualTo("0.00");
        assertThat(sql.queryForObject("SELECT status FROM research_account_order WHERE id=?", String.class, pending.id())).isEqualTo("CANCELLED");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_reservation WHERE account_id=? AND status='ACTIVE'", Integer.class, id)).isZero();
        assertThat(accounts().reconcile(id).consistent()).isTrue();
        String cancelledId = h09Account("H09-CANCEL-RESERVE");
        h09Bind(publication, cancelledId, "MANUAL");
        String cancelledExecution = h09().adopt(cancelledId, h09Decision(cancelledId, "DECISION")).path("id").asText();
        // Adoption at 09:15 is next-day; this is a separate genuine due plan.
        p03Time("2026-12-24T09:15:00");
        JsonNode cancelPlan = h09().plan(cancelledId, cancelledExecution);
        var cancelRequest = new com.exchange.platform.research.api.request.AccountOrderRequest("H09:" + cancelledExecution + ":000001.SZ:BUY",
            "000001.SZ", "BUY", "50", accounts().get(cancelledId).version());
        var cancelPreview = trades.dailyPlanPreview(cancelledId, cancelledExecution, cancelRequest);
        trades.dailyPlanSubmit(cancelledId, cancelledExecution, new com.exchange.platform.research.api.request.AccountOrderRequest(
            cancelRequest.eventId(), cancelRequest.assetCode(), cancelRequest.side(), cancelRequest.quantity(), cancelRequest.version(), cancelPreview.fingerprint()));
        h09().cancel(cancelledId, cancelledExecution, cancelPlan.path("revision").asLong());
        assertThat(accounts().get(cancelledId).frozen()).isEqualTo("0.00");
        assertThat(accounts().get(cancelledId).cash()).isEqualTo("1000.00");
        assertThat(accounts().reconcile(cancelledId).consistent()).isTrue();
    }

    /** AUTO retries replan a previously saved preview after a real external deposit instead of waiting forever. */
    @Test
    void h09AutoReplansChangedActualRevision() throws Exception {
        JsonNode publication = hPublication("h09-auto-retry", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-AUTO-RETRY");
        h09Bind(publication, id, "AUTO");
        String execution = h09().adopt(id, h09Decision(id, "DECISION")).path("id").asText();
        p03Time("2026-12-23T09:15:00");
        h09().plan(id, execution);
        accounts().cashFlow(id, new com.exchange.platform.research.api.request.AccountCashFlowRequest("auto-deposit", "DEPOSIT", "200.00", "external"));
        h09().consume();
        assertThat(h09().execution(id, execution).path("executionStatus").asText()).isEqualTo("COMPLETED");
        assertThat(accounts().get(id).cash()).isEqualTo("600.00");
        assertThat(sql.queryForObject("SELECT quantity FROM research_account_position WHERE account_id=?", java.math.BigDecimal.class, id)).isEqualByComparingTo("60");
        assertThat(accounts().reconcile(id).consistent()).isTrue();
    }

    /** The real Runner may finish after replacement, but cannot create an old decision or H writes. */
    @Test
    void h09LateRunnerAndBusyAccountDoNotBlockUnrelatedCleanup() throws Exception {
        JsonNode publication = g3Publication("h09-late", false);
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-LATE");
        StrategyInstanceView old = h09Bind(publication, id, "AUTO");
        StrategyEventView event = runtime().manual(old.id(), "DECISION");
        ExecutorService worker = Executors.newSingleThreadExecutor();
        holdRunner();
        try {
            Future<?> running = worker.submit(() -> runtime().execute(event.id()));
            waitFor(() -> Files.exists(directory.resolve("runner-entered")));
            StrategyInstanceView fresh = h09Bind(publication, id, "MANUAL");
            Files.writeString(directory.resolve("runner-release"), "release");
            running.get(30, TimeUnit.SECONDS);
            h09().consume();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_decision WHERE event_id=?", Integer.class, event.id())).isZero();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=?", Integer.class, id)).isZero();
            JsonNode preview = independentCleanupPreview();
            try (java.sql.Connection holder = DriverManager.getConnection(jdbcUrl(), "root", "")) {
                holder.setAutoCommit(false);
                try (java.sql.PreparedStatement lock = holder.prepareStatement("SELECT id FROM research_account WHERE id=? FOR UPDATE")) {
                    lock.setString(1, id);
                    try (java.sql.ResultSet row = lock.executeQuery()) { assertThat(row.next()).isTrue(); }
                    worker.submit(() -> {
                        org.assertj.core.api.Assertions.assertThatThrownBy(() -> h09().control(id, fresh.revision(), false))
                            .hasMessageContaining("DAILY_STATE_BUSY");
                    }).get(3, TimeUnit.SECONDS);
                    assertThat(worker.submit(() -> cleanup().preview("custom-complete", "2.0.0"))
                        .get(3, TimeUnit.SECONDS).at("/impact/canClean").asBoolean()).isTrue();
                } finally { holder.rollback(); }
            }
            cleanup().confirm("custom-complete", "2.0.0", preview.path("id").asText());
            assertThat(runtime().instance(fresh.id()).status()).isEqualTo("RUNNING");
        } finally {
            Files.writeString(directory.resolve("runner-release"), "release");
            Files.writeString(directory.resolve("control.json"), "{}");
            worker.shutdownNow();
        }
    }

    /** Recoverable daily references protect bytes; ending an empty binding permits cleanup, preserving originals. */
    @Test
    void h09EndedBindingAllowsCleanupAndOfflineOriginals() throws Exception {
        JsonNode publication = g3Publication("h09-cleanup", false);
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-CLEANUP");
        StrategyInstanceView i = h09Bind(publication, id, "MANUAL");
        String decision = h09Decision(id, "DECISION");
        JsonNode adopted = h09().adopt(id, decision);
        h09().control(id, runtime().instance(i.id()).revision(), false);
        JsonNode original = h09().execution(id, adopted.path("id").asText());
        p03Time("2026-12-23T18:01:00");
        research.getBean(com.exchange.platform.research.service.AccountSnapshotService.class).form(id,
            new com.exchange.platform.research.api.request.AccountSnapshotRequest("s07-cleanup-close", java.time.LocalDate.parse("2026-12-23")));
        String retainedReturn = research.getBean(com.exchange.platform.research.service.AccountReturnService.class).calculate(id,
            new com.exchange.platform.research.api.request.AccountReturnRequest("s07-cleanup-return", java.time.LocalDate.parse("2026-12-23"), java.time.LocalDate.parse("2026-12-23"))).id();
        JsonNode retainedAnalysis = research.getBean(com.exchange.platform.research.service.AccountPortfolioAnalysisService.class)
            .create("ACCOUNT:" + id, retainedReturn, "s07-cleanup-analysis");
        sql.update("UPDATE research_strategy SET status='INACTIVE'");
        assertThat(cleanup().preview("custom-complete", "1.0.0").at("/impact/canClean").asBoolean()).isFalse();
        h09().custom(id, accounts().get(id).version());
        JsonNode preview = cleanup().preview("custom-complete", "1.0.0");
        assertThat(preview.at("/impact/canClean").asBoolean()).as(preview.toString()).isTrue();
        cleanup().confirm("custom-complete", "1.0.0", preview.path("id").asText());
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        sql.update("UPDATE dataset SET dataset_status=0");
        assertThat(h09().execution(id, original.path("id").asText())).isEqualTo(original);
        s07CleanedOfflineAnalysis(decision, "ACCOUNT_ANALYSIS", retainedAnalysis);
        g5ReadAllOriginals(decision);
        assertThat(originalGet("/decisions/" + decision + "/feedback").path("status").asText()).isEqualTo("AVAILABLE");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().control(i.id(), runtime().instance(i.id()).revision(), true));
    }

    /** Strict next-window adoption and immutable state capture work across 09:15, holidays and source failures. */
    @Test
    void h09WindowRetryLateAdoptionAndMissingSources() throws Exception {
        JsonNode publication = hPublication("h09-window", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-WINDOW");
        StrategyInstanceView i = h09Bind(publication, id, "MANUAL");
        var reader = research.getBean(com.exchange.platform.research.service.support.DailyAccountStateReader.class);
        var entity = research.getBean(com.exchange.platform.research.mapper.StrategyInstanceMapper.class).selectById(i.id());
        java.time.LocalDateTime logical = java.time.LocalDateTime.parse("2026-12-23T09:14:00");
        reader.prepare(entity, logical);
        p03Time("2026-12-23T09:15:00");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> reader.locked(entity, logical)).hasMessageContaining("窗口");
        reader.prepare(entity, logical);
        assertThat(reader.locked(entity, logical).path("holdings").isObject()).isTrue();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_daily_account_state WHERE account_id=?", Integer.class, id)).isEqualTo(2);
        String decision = h09Decision(id, "DECISION");
        JsonNode adopted = h09().adopt(id, decision);
        assertThat(adopted.path("effectiveDate").asText()).isEqualTo("2026-12-24");
        p03Time("2026-12-24T09:15:00");
        sql.update("DELETE FROM type_exchange_data.h_price WHERE trade_date='2026-12-23'");
        h09().consume();
        assertThat(h09().execution(id, adopted.path("id").asText()).path("executionStatus").asText()).isEqualTo("PENDING_WINDOW");
        assertThat(accounts().get(id).cash()).isEqualTo("1000.00");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=?", Integer.class, id)).isZero();
        sql.update("INSERT INTO type_exchange_data.h_price VALUES('000001.SZ','2026-12-23',10,10)");
        assertThat(h09().plan(id, adopted.path("id").asText()).path("executionStatus").asText()).isEqualTo("READY");
        h09().cancel(id, adopted.path("id").asText(), h09().execution(id, adopted.path("id").asText()).path("revision").asLong());
        sql.update("INSERT INTO md_market_trade_cal VALUES('2026-12-25',1,'2026-12-24'),('2026-12-26',0,'2026-12-25'),('2026-12-27',0,'2026-12-25'),('2026-12-28',1,'2026-12-25')");
        JsonNode extended = json.readTree(Files.readString(directory.resolve("runner-coverage.json")));
        for (JsonNode source : extended) { ((ObjectNode) source).put("through", "2026-12-28").put("watermark", "2026-12-28T18:00:00"); }
        Files.writeString(directory.resolve("runner-coverage.json"), extended.toString());
        p03Time("2026-12-25T09:15:00");
        String friday = h09Decision(id, "DECISION");
        assertThat(h09().adopt(id, friday).path("effectiveDate").asText()).isEqualTo("2026-12-28");
        p03Time("2026-12-28T09:14:00");
        sql.update("UPDATE md_sync_batch SET status='FAILED' WHERE master_data_type='MARKET_TRADE_CAL'");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> runtime().manual(i.id(), "DECISION"));
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=?", Integer.class, id)).isZero();
    }

    /** Replays the committed observed price sample through actual H sizing/fills; removes one row to prove refusal. */
    @Test
    void h09ObservedSourceReplayAndMissingBoundary() throws Exception {
        JsonNode publication = hPublication("h09-source-replay", "0.5", List.of("600000.SH"));
        JsonNode sample = json.readTree(Files.readString(Path.of("../../../docs/acceptance/h-d2-source-sample.json")));
        sql.update("INSERT INTO md_market_asset_stock(asset_code,asset_name,exchange_code,currency_code,list_date) VALUES('600000.SH','source replay','SSE','CNY','2000-01-01')");
        sql.update("DELETE FROM type_exchange_data.h_price");
        for (JsonNode day : sample.path("datasetRows")) {
            for (JsonNode value : day.path("rows")) {
                sql.update("INSERT INTO type_exchange_data.h_price VALUES(?,?,?,?)", value.path("full_symbol").asText(),
                    value.path("trade_date").asText(), value.path("close").asText(), value.path("pre_close").asText());
            }
        }
        JsonNode coverage = json.readTree(Files.readString(directory.resolve("runner-coverage.json")));
        ArrayNode assets = json.createArrayNode();
        for (int index = 1; index <= 301; index++) {
            assets.addObject().put("assetCode", String.format("%06d.SZ", index)).put("exchangeCode", "SZSE")
                .put("currencyCode", "CNY").put("listDate", "2000-01-01").putNull("delistDate");
        }
        assets.addObject().put("assetCode", "600000.SH").put("exchangeCode", "SSE")
            .put("currencyCode", "CNY").put("listDate", "2000-01-01").putNull("delistDate");
        ((ObjectNode) coverage.get(0)).put("definitionHash", com.exchange.platform.research.service.support.StrategyRunnerProtocol.hash(assets));
        Files.writeString(directory.resolve("runner-coverage.json"), coverage.toString());
        p03Time("2026-12-16T09:14:00");
        String id = h09Account("H09-SOURCE");
        StrategyInstanceView instance = h09Bind(publication, id, "MANUAL");
        sql.update("UPDATE research_strategy_instance SET created_at='2026-12-01 00:00:00' WHERE id=?", instance.id());
        JsonNode adoption = h09().adopt(id, h09Decision(id, "DECISION"));
        p03Time("2026-12-16T09:15:00");
        JsonNode plan = h09().plan(id, adoption.path("id").asText());
        JsonNode result = h09().confirm(id, adoption.path("id").asText(), plan.path("revision").asLong());
        assertThat(result.path("executionStatus").asText()).isEqualTo("COMPLETED");
        // 1000 * 0.5 / observed 10.32 floors to 48 shares, leaving 504.64 cash.
        assertThat(accounts().get(id).cash()).isEqualTo("504.64");
        assertThat(sql.queryForObject("SELECT quantity FROM research_account_position WHERE account_id=?", java.math.BigDecimal.class, id)).isEqualByComparingTo("48");
        p03Time("2026-12-16T18:01:00");
        var snapshots = research.getBean(com.exchange.platform.research.service.AccountSnapshotService.class);
        snapshots.form(id, new com.exchange.platform.research.api.request.AccountSnapshotRequest("observed-close", java.time.LocalDate.parse("2026-12-16")));
        assertThat(sql.queryForObject("SELECT total_assets FROM research_account_snapshot WHERE account_id=?", java.math.BigDecimal.class, id)).isEqualByComparingTo("1003.84");
        sql.update("DELETE FROM type_exchange_data.h_price WHERE trade_date='2026-12-17'");
        p03Time("2026-12-17T18:01:00");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> snapshots.form(id,
            new com.exchange.platform.research.api.request.AccountSnapshotRequest("observed-missing", java.time.LocalDate.parse("2026-12-17"))));
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_snapshot WHERE account_id=?", Integer.class, id)).isEqualTo(1);
        assertThat(h09().execution(id, adoption.path("id").asText())).isEqualTo(result);
    }

    /** Chrome consumes the production Vue controls and Gateway H/S routes, then reads offline originals. */
    @Test
    void h09BrowserDailyBindingConfirmationCancellationAndOfflineOriginals() throws Exception {
        hPublication("h09-browser", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("H09-BROWSER");
        h09Account("H09-OTHER");
        int port = freePort();
        Path jar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(), "-jar",
            jar.toString(), "--server.port=" + port, "--server.address=127.0.0.1", "--invest-research.base-url=" + root().replace("/api/v1/research/strategy-templates", ""),
            "--spring.redis.host=127.0.0.1", "--spring.redis.port=" + redisPort, "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", root().replace("/api/v1/research/strategy-templates", ""));
        Process gateway = builder.redirectErrorStream(true).redirectOutput(directory.resolve("h09-gateway.log").toFile()).start();
        processes.add(gateway);
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + port + "/actuator/health", String.class).getStatusCode().is2xxSuccessful());
            Path result = directory.resolve("h09-browser-result.json");
            ProcessBuilder browser = new ProcessBuilder("node", "--test", "tests/account-gateway.browser.cjs")
                .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browser.environment().put("ACCOUNT_GATEWAY_URL", "http://127.0.0.1:" + port);
            browser.environment().put("ACCOUNT_E2E_RESULT_FILE", result.toString());
            browser.environment().put("ACCOUNT_E2E_SPEC", json.writeValueAsString(Map.of("daily", true, "id", id)));
            Process node = browser.redirectErrorStream(true).redirectOutput(directory.resolve("h09-browser.log").toFile()).start();
            processes.add(node);
            java.util.Set<String> aligned = new java.util.HashSet<>();
            java.util.Set<String> phases = new java.util.HashSet<>();
            long originalCount = -1;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(140);
            while (node.isAlive() && System.nanoTime() < deadline) {
                for (String instance : sql.queryForList("SELECT instance_id FROM research_daily_strategy_binding WHERE instance_id IS NOT NULL", String.class)) {
                    if (aligned.add(instance)) {
                        sql.update("UPDATE research_strategy_instance SET created_at='2026-12-21 00:00:00' WHERE id=?", instance);
                    }
                }
                for (String event : sql.queryForList("SELECT id FROM research_strategy_event WHERE status='PENDING'", String.class)) { runtime().execute(event); }
                h09().consume();
                for (String phase : List.of("cutover", "next", "offline")) {
                    if (Files.exists(Path.of(result + "." + phase)) && phases.add(phase)) {
                        if ("cutover".equals(phase)) { p03Time("2026-12-23T09:15:00"); }
                        else if ("next".equals(phase)) {
                            sql.update("UPDATE type_exchange_data.h_price SET close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-23'");
                            p03Time("2026-12-24T09:14:00");
                        } else {
                            Files.writeString(directory.resolve("runner-coverage.json"), "[]");
                            sql.update("UPDATE dataset SET dataset_status=0");
                            originalCount = sql.queryForObject("SELECT COUNT(*) FROM research_daily_account_state", Long.class);
                        }
                        Files.writeString(Path.of(result + "." + phase + "-ready"), "ready");
                    }
                }
                Thread.sleep(50);
            }
            assertThat(node.isAlive()).as("daily Chrome within 140s").isFalse();
            assertThat(node.exitValue()).as(Files.readString(directory.resolve("h09-browser.log"))
                + "\nSQL events=" + sql.queryForList("SELECT id,status FROM research_strategy_event")
                + "\nSQL runs=" + sql.queryForList("SELECT id,status,diagnostic_json FROM research_strategy_run")
                + "\nSQL executions=" + sql.queryForList("SELECT id,adoption_status,execution_status,reason FROM research_account_execution")).isZero();
            assertThat(Files.exists(result)).isTrue();
            JsonNode evidence = json.readTree(Files.readString(result));
            assertThat(evidence.path("id").asText()).isEqualTo(id);
            assertThat(h09().execution(id, evidence.path("executionId").asText()).path("executionStatus").asText()).isEqualTo("COMPLETED");
            assertThat(accounts().get(id).cash()).isEqualTo("500.00");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_daily_account_state", Long.class)).isEqualTo(originalCount);
        } finally { stop(gateway); }
    }

    /** H-08真实固定策略绑定与自定义账户同日汇总；分析不执行Runner或复制账本。 */
    @Test
    void h08StrategyAndCustomAccountsUseSameOriginalFacts() throws Exception {
        JsonNode publication = hPublication("h08-modes", "0", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String custom = h09Account("H08-CUSTOM");
        String strategy = h09Account("H08-STRATEGY");
        h09Bind(publication, strategy, "MANUAL");
        p03Time("2026-12-23T18:01:00");
        com.exchange.platform.research.service.AccountSnapshotService snapshots = research.getBean(com.exchange.platform.research.service.AccountSnapshotService.class);
        for (String id : List.of(custom, strategy)) {
            snapshots.form(id, new com.exchange.platform.research.api.request.AccountSnapshotRequest("h08-close", java.time.LocalDate.parse("2026-12-23")));
        }
        com.exchange.platform.research.api.response.AccountReturnView original = research.getBean(com.exchange.platform.research.service.AccountReturnService.class).calculate(strategy,
            new com.exchange.platform.research.api.request.AccountReturnRequest("h08-strategy-return", java.time.LocalDate.parse("2026-12-23"), java.time.LocalDate.parse("2026-12-23")));
        java.util.Map<String, JsonNode> before = p01AccountFacts();
        com.exchange.platform.research.api.response.DailyAccountSummaryView summary = portfolios().summarizeAccounts(List.of(custom, strategy, strategy), java.time.LocalDate.parse("2026-12-23"));
        assertThat(summary.complete()).isTrue();
        assertThat(summary.selectedCount()).isEqualTo(2);
        assertThat(summary.totalAssets()).isEqualTo("2000.00");
        assertThat(summary.accounts()).extracting(com.exchange.platform.research.api.response.DailyAccountSummaryView.Account::weight)
            .containsOnly("0.500000000000000000");
        JsonNode result = research.getBean(com.exchange.platform.research.service.AccountPortfolioAnalysisService.class)
            .create("ACCOUNT:" + strategy, original.id(), "h08-strategy-analysis");
        assertThat(result.at("/result/structure/cash").asText()).isEqualTo("1000.00");
        assertThat(result.at("/result/contributions/reconciled").asBoolean()).isTrue();
        assertThat(p01AccountFacts()).isEqualTo(before);
    }

    /** Every daily H identity appears once; source ordering and offsets cross a real source boundary. */
    @Test
    void p01AccountProjectionPagingFiltersAndOwnership() throws Exception {
        JsonNode publication = hPublication("p01-account-list", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String first = h09Account("P01-A");
        String second = h09Account("P01-B");
        String third = h09Account("P01-C");
        h09Bind(publication, second, "MANUAL");
        accounts().status(third, new com.exchange.platform.research.api.request.AccountStatusRequest(1, false));
        String historical = hAccount("p01-hidden-history", "one", "1000.00");
        String foreign = h09Account("P01-FOREIGN");
        sql.update("UPDATE research_account SET owner_id='OTHER' WHERE id=?", foreign);
        com.exchange.platform.research.api.response.PortfolioView independent = portfolios().create(p01Input(publication, "P01-INDEPENDENT"));
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int index = 1; index <= 4; index++) {
            com.exchange.platform.common.core.page.PageResult<com.exchange.platform.research.api.response.PortfolioView> page =
                portfolios().page(null, null, null, null, null, index, 1);
            assertThat(page.total()).isEqualTo(4);
            assertThat(page.records()).hasSize(1);
            assertThat(seen.add(page.records().get(0).id())).isTrue();
            if (index == 1) {
                assertThat(page.records().get(0).id()).isEqualTo(independent.id());
            }
        }
        assertThat(seen).containsExactlyInAnyOrder(independent.id(), "ACCOUNT:" + first, "ACCOUNT:" + second, "ACCOUNT:" + third);
        assertThat(portfolios().page(null, null, null, null, null, Integer.MAX_VALUE, 100).records()).isEmpty();
        assertThat(portfolios().page(null, "STRATEGY", "ACCOUNT", null, null, 1, 20).records())
            .extracting(com.exchange.platform.research.api.response.PortfolioView::accountId).containsExactly(second);
        assertThat(portfolios().page("P01-C", "CUSTOM", "ACCOUNT", null, "DISABLED", 1, 20).total()).isEqualTo(1);
        assertThat(portfolios().page(null, null, "ACCOUNT", com.exchange.platform.common.core.enums.MarketAssetType.INDEX, null, 1, 20).total()).isZero();
        assertThat(portfolios().page(null, null, "ACCOUNT", null, "DRAFT", 1, 20).total()).isZero();
        assertThat(portfolios().page(null, null, "INDEPENDENT", null, "ENABLED", 1, 20).total()).isZero();
        for (String unavailable : List.of(historical, foreign, "ACCT-missing")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().get("ACCOUNT:" + unavailable)).hasMessageContaining("不存在");
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().account("ACCOUNT:" + unavailable, 1, 20)).hasMessageContaining("不存在");
        }
        assertThat(portfolios().get("ACCOUNT:" + first).netValue()).isNull();
        assertThat(portfolios().get("ACCOUNT:" + first).valuationUnavailableReason()).contains("尚无H原日终");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isEqualTo(1);
        JsonNode pageHttp = json.readTree(http.getForObject(root().replace("strategy-templates", "portfolios") + "?source=ACCOUNT&pageSize=2", String.class));
        assertThat(pageHttp.path("code").asInt()).isZero();
        assertThat(pageHttp.at("/data/total").asInt()).isEqualTo(3);
        assertThat(pageHttp.at("/data/records").size()).isEqualTo(2);
    }

    /** Actual H fills/costs survive binding replacement; strategy mode never changes the derived identity. */
    @Test
    void p01AccountStrategyReplacementAndAssetFacts() throws Exception {
        JsonNode publication = hPublication("p01-account-replace", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("P01-REPLACE");
        String derived = portfolios().get("ACCOUNT:" + id).id();
        h09Bind(publication, id, "AUTO");
        h09Decision(id, "DECISION");
        h09().consume();
        p03Time("2026-12-23T09:15:00");
        h09().consume();
        com.exchange.platform.research.api.response.AccountPortfolioView.Detail actual = portfolios().account(derived, 1, 20);
        assertThat(actual.source().account().cash()).isEqualTo("500.00");
        assertThat(actual.positions().records()).hasSize(1);
        assertThat(new java.math.BigDecimal(actual.positions().records().get(0).quantity())).isEqualByComparingTo("50");
        assertThat(new java.math.BigDecimal(actual.positions().records().get(0).averageCost())).isEqualByComparingTo("10");
        assertThat(actual.positions().records().get(0).remainingCost()).isEqualTo("500.00");
        assertThat(actual.positions().records().get(0).marketValue()).isNull();
        assertThat(actual.currentTotalAssets()).isNull();
        p03Time("2026-12-23T18:01:00");
        com.exchange.platform.research.service.AccountSnapshotService snapshots = research.getBean(com.exchange.platform.research.service.AccountSnapshotService.class);
        com.exchange.platform.research.api.response.AccountSnapshotView original = snapshots.form(id,
            new com.exchange.platform.research.api.request.AccountSnapshotRequest("projection-close", java.time.LocalDate.parse("2026-12-23")));
        actual = portfolios().account(derived, 1, 20);
        assertThat(actual.source().latestSnapshot().id()).isEqualTo(original.id());
        assertThat(actual.currentTotalAssets()).isEqualTo("1000.00");
        assertThat(actual.positions().records().get(0).weight()).isEqualTo("0.500000000000000000");
        assertThat(actual.currentCashWeight()).isEqualTo("0.500000000000000000");
        assertThat(actual.valuationDate()).isEqualTo("2026-12-23");
        p03Time("2026-12-24T09:14:00");
        h09Bind(publication, id, "MANUAL");
        assertThat(portfolios().get(derived).id()).isEqualTo(derived);
        assertThat(portfolios().get(derived).strategyVersionId()).isEqualTo(publication.path("id").asText());
        assertThat(portfolios().account(derived, 1, 20).source().account().cash()).isEqualTo("500.00");
        JsonNode replacement = executableComplete("p01-account-replace-other", "template-complete", Map.of("universe", List.of("000001.SZ"), "target-exposure", "0.2"));
        h09Bind(replacement, id, "MANUAL");
        assertThat(portfolios().get(derived).strategyId()).isEqualTo(replacement.path("strategyId").asText());
        assertThat(portfolios().page(null, null, "ACCOUNT", null, null, 1, 20).total()).isEqualTo(1);
        assertThat(portfolios().account(derived, 1, 20).currentTotalAssets()).isNull();
        assertThat(snapshots.get(id, original.id()).totalAssets()).isEqualTo(original.totalAssets());
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isZero();
    }

    /** Original H NAV/date is reused exactly; current cash flows and invalidated old snapshots are distinct. */
    @Test
    void p01AccountOriginalNavCashFlowsAndOfflineReads() throws Exception {
        hPublication("p01-account-nav", "0", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("P01-NAV");
        sql.update("DELETE FROM md_market_asset_index");
        sql.update("INSERT INTO md_market_asset_index(asset_code,asset_name,launch_date) VALUES('000300.SH','Projection index','2000-01-01')");
        sql.update("INSERT INTO md_sync_batch(master_data_type,dataset_code,sync_type,status,published_at) VALUES('MARKET_ASSET_INDEX','P01_INDEX','FULL','PUBLISHED',NOW())");
        accounts().update(id, new com.exchange.platform.research.api.request.AccountUpdateRequest(1, "P01-NAV", null, "000300.SH"));
        p03Time("2026-12-23T18:01:00");
        com.exchange.platform.research.service.AccountSnapshotService snapshots = research.getBean(com.exchange.platform.research.service.AccountSnapshotService.class);
        com.exchange.platform.research.api.response.AccountSnapshotView first = snapshots.form(id,
            new com.exchange.platform.research.api.request.AccountSnapshotRequest("first", java.time.LocalDate.parse("2026-12-23")));
        p03Time("2026-12-24T09:14:00");
        accounts().cashFlow(id, new com.exchange.platform.research.api.request.AccountCashFlowRequest("deposit", "DEPOSIT", "200.00", "projection"));
        p03Time("2026-12-24T18:01:00");
        com.exchange.platform.research.api.response.AccountSnapshotView latest = snapshots.form(id,
            new com.exchange.platform.research.api.request.AccountSnapshotRequest("second", java.time.LocalDate.parse("2026-12-24")));
        com.exchange.platform.research.api.response.AccountReturnView result = research.getBean(com.exchange.platform.research.service.AccountReturnService.class).calculate(id,
            new com.exchange.platform.research.api.request.AccountReturnRequest("nav", java.time.LocalDate.parse("2026-12-23"), java.time.LocalDate.parse("2026-12-24")));
        JsonNode lastPoint = json.readTree(result.resultJson()).path("points").get(1);
        com.exchange.platform.research.api.response.AccountPortfolioView.Detail actual = portfolios().account("ACCOUNT:" + id, 1, 20);
        assertThat(actual.source().netValue()).isEqualTo(lastPoint.path("nav").asText());
        assertThat(actual.source().returnRate()).isEqualTo(lastPoint.path("dailyReturn").asText());
        assertThat(actual.source().returnId()).isEqualTo(result.id());
        assertThat(actual.source().latestSnapshot().id()).isEqualTo(latest.id());
        assertThat(actual.source().account().benchmark().targetCode()).isEqualTo("000300.SH");
        assertThat(actual.currentTotalAssets()).isEqualTo("1200.00");
        assertThat(actual.currentCashWeight()).isEqualTo("1.000000000000000000");
        java.util.Map<String, JsonNode> facts = p01AccountFacts();
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        sql.update("UPDATE dataset SET dataset_status=0");
        for (int count = 0; count < 3; count++) {
            assertThat(portfolios().account("ACCOUNT:" + id, 1, 20)).isEqualTo(actual);
            assertThat(snapshots.get(id, first.id()).cash()).isEqualTo("1000.00");
        }
        assertThat(p01AccountFacts()).isEqualTo(facts);
        // A same-day fact invalidates the head; original ID/date/amount stays readable while current cash changes.
        accounts().cashFlow(id, new com.exchange.platform.research.api.request.AccountCashFlowRequest("deposit-late", "DEPOSIT", "100.00", "invalidate"));
        com.exchange.platform.research.api.response.AccountPortfolioView.Detail invalid = portfolios().account("ACCOUNT:" + id, 1, 20);
        assertThat(invalid.source().netValue()).isNull();
        assertThat(invalid.source().latestSnapshot().id()).isEqualTo(latest.id());
        assertThat(invalid.source().latestSnapshot().status()).isEqualTo("INVALIDATED");
        assertThat(snapshots.get(id, latest.id()).totalAssets()).isEqualTo(latest.totalAssets());
    }

    /** All forged product write channels are rejected, including server-only service calls, with SQL originals unchanged. */
    @Test
    void p01AccountAllWriteRoutesRejectWithoutSideEffects() throws Exception {
        JsonNode publication = hPublication("p01-account-readonly", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("P01-READONLY");
        String derived = "ACCOUNT:" + id;
        java.util.Map<String, JsonNode> before = p01AccountFacts();
        String endpoint = root().replace("strategy-templates", "portfolios");
        java.util.Map<String, Object> version = Map.of("version", 1);
        java.util.List<java.util.Map<String, Object>> attempts = List.of(
            Map.of("method", "POST", "path", "", "body", Map.of("code", "FORGED", "name", "forged", "source", "ACCOUNT")),
            Map.of("method", "POST", "path", "", "body", Map.of("id", derived, "code", "FORGED", "name", "forged")),
            Map.of("method", "PUT", "path", "/" + derived, "body", Map.of("code", "FORGED", "name", "forged", "version", 1)),
            Map.of("method", "POST", "path", "/" + derived + "/copy", "body", Map.of("code", "COPY", "name", "copy", "version", 1)),
            Map.of("method", "POST", "path", "/" + derived + "/archive", "body", version),
            Map.of("method", "DELETE", "path", "/" + derived + "?version=1", "body", version),
            Map.of("method", "PUT", "path", "/" + derived + "/draft", "body", Map.of("version", 1, "members", List.of())),
            Map.of("method", "POST", "path", "/" + derived + "/draft/validate", "body", version),
            Map.of("method", "POST", "path", "/" + derived + "/draft/equal-weight", "body", Map.of("version", 1, "memberCount", 1)),
            Map.of("method", "POST", "path", "/" + derived + "/configurations", "body", version),
            Map.of("method", "POST", "path", "/" + derived + "/configurations/missing/cancel", "body", version),
            Map.of("method", "POST", "path", "/" + derived + "/valuations", "body", Map.of("throughDate", "2026-12-23")),
            Map.of("method", "POST", "path", "/" + derived + "/strategy-runtime", "body", Map.of("arrangement", Map.of())),
            Map.of("method", "POST", "path", "/" + derived + "/strategy-runtime/status", "body", Map.of("running", true, "expectedRevision", 1)));
        for (java.util.Map<String, Object> attempt : attempts) {
            String body;
            try {
                body = http.exchange(endpoint + attempt.get("path"),
                    org.springframework.http.HttpMethod.valueOf(attempt.get("method").toString()),
                    new org.springframework.http.HttpEntity<>(attempt.get("body")), String.class).getBody();
            } catch (org.springframework.web.client.HttpStatusCodeException rejected) {
                body = rejected.getResponseBodyAsString();
            }
            assertThat(json.readTree(body).path("code").asInt()).as(attempt.toString()).isEqualTo(40001);
        }
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().update(derived, p01Input(publication, "FORGED"))).hasMessageContaining("只读");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> research.getBean(com.exchange.platform.research.service.PortfolioConfigurationService.class).submit(derived, 1)).hasMessageContaining("只读");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(derived, null)).hasMessageContaining("只读");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> p03().adopt(derived, "missing")).hasMessageContaining("只读");
        assertThat(p01AccountFacts()).isEqualTo(before);
        assertThat(portfolios().get(derived).capabilities()).isEqualTo(new com.exchange.platform.research.api.response.PortfolioView.Operations(false, false, false, false));
    }

    /** H outage is an explicit failed unified query; independent source remains queryable. */
    @Test
    void p01AccountUnavailableSourceDoesNotDisappear() throws Exception {
        JsonNode publication = hPublication("p01-account-unavailable", "0.5", List.of("000001.SZ"));
        portfolios().create(p01Input(publication, "P01-AVAILABLE"));
        sql.execute("RENAME TABLE research_account TO p01_unavailable_account");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> portfolios().page(null, null, null, null, null, 1, 20))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(portfolios().page(null, null, "INDEPENDENT", null, null, 1, 20).total()).isEqualTo(1);
        } finally {
            sql.execute("RENAME TABLE p01_unavailable_account TO research_account");
        }
    }

    /** All owned facts, including S/H/P outputs, are compared before/after read and rejected writes. */
    private java.util.Map<String, JsonNode> p01AccountFacts() {
        java.util.Map<String, JsonNode> result = new java.util.LinkedHashMap<>();
        for (String table : List.of("research_account", "research_account_event", "research_account_position",
                "research_account_order", "research_account_action", "research_account_reservation",
                "research_account_snapshot", "research_account_snapshot_head", "research_account_snapshot_position",
                "research_account_return", "research_daily_strategy_binding", "research_daily_account_state",
                "research_portfolio", "research_portfolio_draft_member", "research_portfolio_configuration",
                "research_portfolio_snapshot", "research_strategy_instance", "research_strategy_event", "research_strategy_run")) {
            result.put(table, new ObjectMapper().findAndRegisterModules().valueToTree(sql.queryForList("SELECT * FROM " + table + " ORDER BY id")));
        }
        return result;
    }

    /** Real Chrome uses the unified P list/detail and original H APIs through production Gateway. */
    @Test
    void p01AccountBrowserUnifiedListAndOfflineOriginals() throws Exception {
        JsonNode publication = hPublication("p01-account-browser", "0.5", List.of("000001.SZ"));
        p03Time("2026-12-23T09:14:00");
        String id = h09Account("P01-ACCOUNT-BROWSER");
        String other = h09Account("P01-OTHER-BROWSER");
        for (int index = 0; index < 21; index++) {
            h09Account("P01-PAGE-" + index);
        }
        portfolios().create(p01Input(publication, "P01-INDEPENDENT-BROWSER"));
        h09Bind(publication, id, "AUTO");
        h09Decision(id, "DECISION");
        h09().consume();
        p03Time("2026-12-23T09:15:00");
        h09().consume();
        p03Time("2026-12-23T18:01:00");
        com.exchange.platform.research.api.response.AccountSnapshotView original = research.getBean(com.exchange.platform.research.service.AccountSnapshotService.class).form(id,
            new com.exchange.platform.research.api.request.AccountSnapshotRequest("browser-close", java.time.LocalDate.parse("2026-12-23")));
        java.util.Map<String, JsonNode> before = p01AccountFacts();
        int gatewayPort = freePort();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar", gatewayJar.toString(),
            "--server.address=127.0.0.1", "--server.port=" + gatewayPort, "--spring.redis.host=127.0.0.1", "--spring.redis.port=" + redisPort,
            "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + researchPort);
        Process gateway = builder.redirectErrorStream(true).redirectOutput(directory.resolve("p01-account-gateway.log").toFile()).start();
        processes.add(gateway);
        try {
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class).getStatusCode().is2xxSuccessful());
            Path result = directory.resolve("p01-account-browser-result.json");
            ProcessBuilder browser = new ProcessBuilder("node", "--test", "tests/portfolio-gateway.browser.cjs")
                .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browser.environment().put("PORTFOLIO_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browser.environment().put("PORTFOLIO_E2E_RESULT_FILE", result.toString());
            browser.environment().put("PORTFOLIO_E2E_SPEC", json.writeValueAsString(Map.of("account", true, "id", "ACCOUNT:" + id,
                "accountId", id, "otherAccountId", other, "snapshotId", original.id(), "date", original.tradeDate())));
            Process node = browser.redirectErrorStream(true).redirectOutput(directory.resolve("p01-account-browser.log").toFile()).start();
            processes.add(node);
            java.util.Set<String> phases = new java.util.HashSet<>();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(100);
            while (node.isAlive() && System.nanoTime() < deadline) {
                for (String phase : List.of("rebind", "offline")) {
                    if (Files.exists(Path.of(result + "." + phase)) && phases.add(phase)) {
                        if ("rebind".equals(phase)) {
                            assertThat(p01AccountFacts()).isEqualTo(before);
                            p03Time("2026-12-24T09:14:00");
                            h09Bind(publication, id, "MANUAL");
                            accounts().update(id, new com.exchange.platform.research.api.request.AccountUpdateRequest(
                                accounts().get(id).version(), "P01-ACCOUNT-UPDATED", null, null));
                            before = p01AccountFacts();
                        } else {
                            Files.writeString(directory.resolve("runner-coverage.json"), "[]");
                            sql.update("UPDATE dataset SET dataset_status=0");
                        }
                        Files.writeString(Path.of(result + "." + phase + "-ready"), "ready");
                    }
                }
                Thread.sleep(50);
            }
            assertThat(node.isAlive()).as("Chrome within 100s").isFalse();
            assertThat(node.exitValue()).as(Files.readString(directory.resolve("p01-account-browser.log"))).isZero();
            assertThat(json.readTree(Files.readString(result)).path("snapshotId").asText()).isEqualTo(original.id());
            assertThat(p01AccountFacts()).isEqualTo(before);
            assertThat(portfolios().get("ACCOUNT:" + id).portfolioType()).isEqualTo("STRATEGY");
        } finally {
            stop(gateway);
        }
    }

    /** GET remains a snapshot read while a real H cash-flow transaction owns its write lock. */
    @Test
    void p01AccountConcurrentLedgerCommitHasCoherentReadRevision() throws Exception {
        hPublication("p01-account-concurrent", "0", List.of("000001.SZ"));
        p03Time("2026-12-23T18:01:00");
        String id = h09Account("P01-CONCURRENT");
        research.getBean(com.exchange.platform.research.service.AccountSnapshotService.class).form(id,
            new com.exchange.platform.research.api.request.AccountSnapshotRequest("before", java.time.LocalDate.parse("2026-12-23")));
        java.util.concurrent.CountDownLatch changed = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        org.springframework.transaction.support.TransactionTemplate tx = new org.springframework.transaction.support.TransactionTemplate(
            research.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        try {
            Future<?> writer = workers.submit(() -> tx.execute(status -> {
                accounts().cashFlow(id, new com.exchange.platform.research.api.request.AccountCashFlowRequest("concurrent", "DEPOSIT", "200.00", "projection"));
                changed.countDown();
                try {
                    assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
                return null;
            }));
            assertThat(changed.await(10, TimeUnit.SECONDS)).isTrue();
            Future<com.exchange.platform.research.api.response.AccountPortfolioView.Detail> reader = workers.submit(
                () -> portfolios().account("ACCOUNT:" + id, 1, 20));
            com.exchange.platform.research.api.response.AccountPortfolioView.Detail old = reader.get(3, TimeUnit.SECONDS);
            assertThat(old.source().account().cash()).isEqualTo("1000.00");
            assertThat(old.source().account().version()).isEqualTo(1);
            assertThat(old.source().latestSnapshot().status()).isEqualTo("VALID");
            release.countDown();
            writer.get(10, TimeUnit.SECONDS);
            com.exchange.platform.research.api.response.AccountPortfolioView.Detail fresh = portfolios().account("ACCOUNT:" + id, 1, 20);
            assertThat(fresh.source().account().cash()).isEqualTo("1200.00");
            assertThat(fresh.source().account().version()).isEqualTo(2);
            assertThat(fresh.source().latestSnapshot().status()).isEqualTo("INVALIDATED");
            assertThat(fresh.source().latestSnapshot().totalAssets()).isEqualTo("1000.00");
            assertThat(fresh.currentTotalAssets()).isEqualTo("1200.00");
        } finally {
            release.countDown();
            workers.shutdownNow();
        }
    }

    /** Same fixed version, three production environments, saved returns and offline exact-id reads. */
    @Test
    void g5ThreeEnvironmentsOriginalResultsAndOfflineBrowser() throws Exception {
        JsonNode publication = hPublication("g5-three", "0.5", List.of("000001.SZ"));
        sql.update("UPDATE type_exchange_data.h_price SET close=11 WHERE trade_date='2026-12-23'");
        String task = backtests().create(b01Request(publication, "g5-backtest-key").put("initialCapital", "1000.00")).id();
        String attempt = b02Start(task, "g5-backtest-start").id();
        b02().work();
        assertThat(b02().get(task, attempt).status()).isEqualTo("SUCCEEDED");
        JsonNode analysis = b04().form(task, attempt);
        assertThat(analysis.at("/result/metrics/cumulativeReturn/value").asText()).isEqualTo("0.050000000000000000");
        String historicalDecision = sql.queryForObject("SELECT id FROM research_strategy_decision WHERE instance_id=(SELECT instance_id FROM research_backtest_attempt WHERE id=?) ORDER BY id LIMIT 1", String.class, attempt);
        sql.update("UPDATE type_exchange_data.h_price SET close=10 WHERE trade_date='2026-12-23'");
        p03Time("2026-12-23T09:14:00");
        String account = h09Account("G5-DAILY");
        h09Bind(publication, account, "MANUAL");
        String dailyDecision = h09Decision(account, "DECISION");
        assertThat(originalGet("/decisions/" + dailyDecision + "/feedback").path("status").asText()).isEqualTo("AWAITING_FEEDBACK");
        assertThat(originalGet("/decisions/" + dailyDecision + "/feedback/results").path("total").asInt()).isZero();
        JsonNode adopted = h09().adopt(account, dailyDecision);
        p03Time("2026-12-23T09:15:00");
        JsonNode plan = h09().plan(account, adopted.path("id").asText());
        h09().confirm(account, adopted.path("id").asText(), plan.path("revision").asLong());
        assertThat(originalGet("/decisions/" + dailyDecision + "/feedback/projection").at("/comparison/status").asText()).isEqualTo("UNKNOWN");
        com.exchange.platform.research.service.AccountSnapshotService snapshots = research.getBean(com.exchange.platform.research.service.AccountSnapshotService.class);
        p03Time("2026-12-23T18:01:00");
        snapshots.form(account, new com.exchange.platform.research.api.request.AccountSnapshotRequest("g5-first", java.time.LocalDate.parse("2026-12-23")));
        p03Time("2026-12-24T18:01:00");
        snapshots.form(account, new com.exchange.platform.research.api.request.AccountSnapshotRequest("g5-second", java.time.LocalDate.parse("2026-12-24")));
        com.exchange.platform.research.api.response.AccountReturnView dailyReturn = research.getBean(com.exchange.platform.research.service.AccountReturnService.class).calculate(account,
            new com.exchange.platform.research.api.request.AccountReturnRequest("g5-return", java.time.LocalDate.parse("2026-12-23"), java.time.LocalDate.parse("2026-12-24")));
        JsonNode dailyProjection = originalGet("/decisions/" + dailyDecision + "/feedback/projection?pageSize=100");
        assertThat(dailyProjection.at("/comparison/status").asText()).isEqualTo("AVAILABLE");
        assertThat(dailyProjection.at("/comparison/rows/0/difference").asText()).isEqualTo("0.000000000000000000");
        p03Prices();
        p03Time("2026-12-23T09:14:00");
        String portfolio = p03Instance(publication, "G5-P");
        String pDecision = p03Decision(portfolio, "DECISION");
        assertThat(originalGet("/decisions/" + pDecision + "/feedback/results").path("total").asInt()).isZero();
        JsonNode pAdopted = p03().adopt(portfolio, pDecision);
        for (String date : List.of("2026-12-23", "2026-12-24")) {
            p03Time(date + "T18:01:00");
            research.getBean(com.exchange.platform.research.service.PortfolioValuationService.class).calculate(portfolio,
                new com.exchange.platform.research.api.request.PortfolioValuationRequest(java.time.LocalDate.parse(date), null, null));
        }
        JsonNode pResults = originalGet("/decisions/" + pDecision + "/feedback/results?pageSize=1");
        assertThat(pResults.path("total").asInt()).isEqualTo(2);
        String pSnapshot = pResults.at("/records/0/id").asText();
        String olderSnapshot = originalGet("/decisions/" + pDecision + "/feedback/results?pageSize=1&pageNo=2").at("/records/0/id").asText();
        assertThat(olderSnapshot).isNotEqualTo(pSnapshot);
        assertThat(originalGet("/decisions/" + pDecision + "/feedback/originals/PERFORMANCE/" + olderSnapshot).at("/data/result/netValue").asText()).isEqualTo("1.005000000000000000");
        JsonNode pProjection = originalGet("/decisions/" + pDecision + "/feedback/projection");
        assertThat(pProjection.at("/comparison/status").asText()).isEqualTo("AVAILABLE");
        assertThat(pProjection.at("/comparison/rows/0/actualWeight").asText()).isEqualTo("0.504975001237562497");
        assertThat(originalGet("/decisions/" + pDecision).at("/investmentState/holdings").size()).isZero();
        assertThat(originalGet("/decisions/" + dailyDecision + "/feedback/results").at("/records/0/id").asText()).isEqualTo(dailyReturn.id());
        assertThat(originalGet("/decisions/" + historicalDecision + "/feedback/results").path("total").asInt()).isEqualTo(2);
        com.exchange.platform.research.service.StrategyRuntimeQueryService query = research.getBean(com.exchange.platform.research.service.StrategyRuntimeQueryService.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> query.feedbackOriginal(dailyDecision, "RESULT", pAdopted.path("id").asText())).hasMessageContaining("Scope");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> query.feedbackOriginal(pDecision, "PERFORMANCE", dailyReturn.id())).hasMessageContaining("Scope");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> query.feedbackOriginal(historicalDecision, "BACKTEST_ATTEMPT", "foreign-attempt")).hasMessageContaining("Scope");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> query.feedbackResults(pDecision, 0, 101)).hasMessageContaining("分页");
        java.time.LocalDate from = java.time.LocalDate.parse("2026-12-23");
        java.time.LocalDate to = java.time.LocalDate.parse("2026-12-24");
        assertThat(query.feedbackAnalyses(pDecision, null, null, 1, 20).total()).isZero();
        JsonNode pAnalysis = research.getBean(com.exchange.platform.research.service.PortfolioPerformanceReportService.class)
            .create(portfolio, from, to, null, "s07-p-analysis");
        JsonNode pSecond = research.getBean(com.exchange.platform.research.service.PortfolioPerformanceReportService.class)
            .create(portfolio, from, to, null, "s07-p-second");
        JsonNode hAnalysis = research.getBean(com.exchange.platform.research.service.AccountPortfolioAnalysisService.class)
            .create("ACCOUNT:" + account, dailyReturn.id(), "s07-account-analysis");
        assertThat(pAnalysis.at("/result/contributions/status").asText()).isEqualTo("AVAILABLE");
        assertThat(hAnalysis.at("/result/metrics/intervalReturn/value").asText()).isEqualTo("0.000000000000000000");
        assertThat(hAnalysis.at("/result/contributions/reconciled").asBoolean()).isTrue();
        assertThat(originalGet("/decisions/" + pDecision + "/feedback/analyses?fromDate=2026-12-23&toDate=2026-12-24&pageSize=1").path("total").asInt()).isEqualTo(2);
        assertThat(query.feedbackAnalyses(pDecision, from, to, 2, 1).records()).hasSize(1);
        JsonNode invalidAnalysisDate = json.readTree(http.getForObject(root().replace("strategy-templates", "strategy-runtime/queries")
            + "/decisions/" + pDecision + "/feedback/analyses?fromDate=2026-12-23Z&toDate=2026-12-24", String.class));
        assertThat(invalidAnalysisDate.path("code").asInt()).isEqualTo(40001);
        assertThat(invalidAnalysisDate.path("message").asText()).contains("YYYY-MM-DD");
        assertThat(query.feedbackAnalyses(pDecision, from, from, 1, 20).total()).isZero();
        assertThat(query.feedbackAnalyses(dailyDecision, from, to, 1, 20).records().get(0).id()).isEqualTo(hAnalysis.path("id").asText());
        assertThat(query.feedbackAnalyses(historicalDecision, null, null, 1, 20).records().get(0).id()).isEqualTo(analysis.path("id").asText());
        assertThat(query.feedbackAnalyses(historicalDecision, from, to, 1, 20).records()).isEmpty();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> query.feedbackAnalyses(pDecision, from, null, 1, 20)).hasMessageContaining("日期");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> query.feedbackOriginal(pDecision, "PORTFOLIO_ANALYSIS", hAnalysis.path("id").asText())).hasMessageContaining("不存在");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> query.feedbackOriginal(dailyDecision, "ACCOUNT_ANALYSIS", pAnalysis.path("id").asText())).hasMessageContaining("原件");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> query.feedbackOriginal(historicalDecision, "ACCOUNT_ANALYSIS", hAnalysis.path("id").asText())).hasMessageContaining("Scope");
        p03().control(portfolio, p03().instance(portfolio).revision(), false);
        String dailyInstance = h09().current(account).path("instanceId").asText();
        h09().control(account, runtime().instance(dailyInstance).revision(), false);
        StrategyInstanceView replacement = h09Bind(publication, account, "MANUAL");
        assertThat(replacement.id()).isNotEqualTo(dailyInstance);
        h09().control(account, replacement.revision(), false);
        // A later real external flow makes H originals stale; the already saved analysis stays unchanged.
        accounts().cashFlow(account, new com.exchange.platform.research.api.request.AccountCashFlowRequest("s07-later-flow", "DEPOSIT", "1.00", "later binding"));
        assertThat(query.feedbackOriginal(dailyDecision, "PERFORMANCE", dailyReturn.id()).at("/data/status").asText()).isEqualTo("STALE");
        assertThat(query.feedbackOriginal(dailyDecision, "ACCOUNT_ANALYSIS", hAnalysis.path("id").asText()).at("/data/result")).isEqualTo(hAnalysis.path("result"));
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        sql.update("DELETE FROM type_exchange_data.h_price");
        sql.update("DELETE FROM type_exchange_data.p03_prices");
        pythonProcess.destroy();
        assertThat(pythonProcess.waitFor(10, TimeUnit.SECONDS)).isTrue();
        java.util.Map<String, JsonNode> before = g5Facts();
        try {
            for (String decision : List.of(pDecision, dailyDecision, historicalDecision)) {
                g5ReadAllOriginals(decision);
            }
            assertThat(query.feedbackOriginal(pDecision, "PORTFOLIO_ANALYSIS", pAnalysis.path("id").asText()).path("data").path("result")).isEqualTo(pAnalysis.path("result"));
            assertThat(query.feedbackOriginal(dailyDecision, "ACCOUNT_ANALYSIS", hAnalysis.path("id").asText()).path("data").path("result")).isEqualTo(hAnalysis.path("result"));
            JsonNode savedReturn = query.feedbackOriginal(dailyDecision, "PERFORMANCE", dailyReturn.id());
            assertThat(savedReturn.at("/data/result/points/1/nav").asText()).isEqualTo("1.000000000000000000");
            assertThat(query.feedbackOriginal(historicalDecision, "BACKTEST_ANALYSIS", analysis.path("id").asText())
                .at("/data/result/metrics/cumulativeReturn/value").asText()).isEqualTo("0.050000000000000000");
            sql.execute("RENAME TABLE research_portfolio_snapshot TO g5_unavailable_snapshot");
            try {
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> query.feedbackResults(pDecision, 1, 20));
                assertThat(originalGet("/decisions/" + pDecision).path("result").isObject()).isTrue();
            } finally {
                sql.execute("RENAME TABLE g5_unavailable_snapshot TO research_portfolio_snapshot");
            }
            sql.execute("RENAME TABLE research_portfolio_performance TO s07_unavailable_analysis");
            try {
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> query.feedbackAnalyses(pDecision, null, null, 1, 20));
                assertThat(originalGet("/decisions/" + pDecision).path("result").isObject()).isTrue();
            } finally {
                sql.execute("RENAME TABLE s07_unavailable_analysis TO research_portfolio_performance");
            }
            ObjectNode spec = json.createObjectNode();
            spec.putArray("cases")
                .addObject().put("decision", pDecision).put("kind", "PERFORMANCE").put("id", pSnapshot).put("basis", "理论组合");
            ((ArrayNode) spec.path("cases")).addObject().put("decision", dailyDecision).put("kind", "PERFORMANCE").put("id", dailyReturn.id()).put("basis", "日常模拟账户");
            ((ArrayNode) spec.path("cases")).addObject().put("decision", historicalDecision).put("kind", "BACKTEST_ANALYSIS").put("id", analysis.path("id").asText()).put("basis", "历史模拟回测");
            ObjectNode d8spec = spec.deepCopy();
            ((ObjectNode) d8spec.at("/cases/0")).put("kind", "PORTFOLIO_ANALYSIS").put("id", pAnalysis.path("id").asText());
            ((ObjectNode) d8spec.at("/cases/1")).put("kind", "ACCOUNT_ANALYSIS").put("id", hAnalysis.path("id").asText());
            runOriginalBrowser(Map.of("STRATEGY_S07_SPEC", d8spec.toString(), "STRATEGY_ORIGINAL_IDS", pDecision + "," + dailyDecision + "," + historicalDecision), "s07");
            runOriginalBrowser(Map.of("STRATEGY_G5_SPEC", spec.toString(), "STRATEGY_ORIGINAL_IDS", pDecision + "," + dailyDecision + "," + historicalDecision), "g5");
            ObjectNode application = d8spec.deepCopy();
            application.put("portfolioId", portfolio).put("accountId", account).put("instanceId", replacement.id())
                .put("portfolioCode", portfolios().get(portfolio).code()).put("accountCode", accounts().get(account).code())
                .put("taskId", task).put("attemptId", attempt).put("analysisId", analysis.path("id").asText());
            runOriginalBrowser(Map.of("STRATEGY_D7_APP_SPEC", application.toString(), "STRATEGY_ORIGINAL_IDS", pDecision + "," + dailyDecision + "," + historicalDecision), "d7-app");
            assertThat(g5Facts()).isEqualTo(before);
            application.put("sourceBoundary", "ISOLATED_SQL_AND_PROVIDER_FIXTURES_NOT_LIVE")
                .put("pythonOffline", true).put("completeFactRowsUnchanged", true)
                .put("portfolioAnalysisId", pAnalysis.path("id").asText())
                .put("accountAnalysisId", hAnalysis.path("id").asText())
                .put("accountReturnId", dailyReturn.id());
            ObjectNode factCounts = application.putObject("factTableCounts");
            before.forEach((table, rows) -> factCounts.put(table, rows.size()));
            Files.writeString(directory.resolve("d8-acceptance.json"), json.writerWithDefaultPrettyPrinter().writeValueAsString(application));
        } finally {
            pythonProcess = pythonBuilder.start();
            processes.add(pythonProcess);
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
        }
    }

    /** Failed B after an earlier genuine decision keeps that attempt's diagnostics and no invented analysis. */
    @Test
    void g5FailedBacktestRetainsExactAttemptWithoutAnalysis() throws Exception {
        JsonNode publication = hPublication("g5-failed", "0.5", List.of("000001.SZ"));
        sql.update("INSERT INTO md_market_trade_cal VALUES('2026-12-25',1,'2026-12-24')");
        sql.update("DELETE FROM type_exchange_data.h_price WHERE trade_date='2026-12-24'");
        String task = backtests().create(b01Request(publication, "g5-failed-backtest")
            .put("endDate", "2026-12-24").put("initialCapital", "1000.00")).id();
        String attempt = b02Start(task, "g5-failed-backtest-start").id();
        b02().work();
        assertThat(b02().get(task, attempt).status()).isEqualTo("FAILED");
        String decision = sql.queryForObject("SELECT id FROM research_strategy_decision WHERE instance_id="
            + "(SELECT instance_id FROM research_backtest_attempt WHERE id=?) ORDER BY id LIMIT 1", String.class, attempt);
        JsonNode refs = originalGet("/decisions/" + decision + "/feedback/results");
        assertThat(refs.path("total").asInt()).isEqualTo(1);
        assertThat(originalGet("/decisions/" + decision + "/feedback/analyses").path("total").asInt()).isZero();
        assertThat(refs.at("/records/0/id").asText()).isEqualTo(attempt);
        JsonNode saved = originalGet("/decisions/" + decision + "/feedback/originals/BACKTEST_ATTEMPT/" + attempt);
        assertThat(saved.at("/data/attempt/status").asText()).isEqualTo("FAILED");
        assertThat(saved.at("/data/analysis/status").asText()).isEqualTo("NOT_FORMED");
        assertThat(saved.at("/data/configuration/id").asText()).isEqualTo(task);
        assertThat(originalGet("/decisions/" + decision).path("result").isObject()).isTrue();
    }

    /** Every original ref and paged result resolves without changing either ledger. */
    private void g5ReadAllOriginals(String decision) throws Exception {
        JsonNode feedback = originalGet("/decisions/" + decision + "/feedback");
        assertThat(feedback.path("status").asText()).isEqualTo("AVAILABLE");
        for (JsonNode record : feedback.path("records")) {
            for (JsonNode ref : record.path("references")) {
                assertThat(originalGet("/decisions/" + decision + "/feedback/originals/" + ref.path("kind").asText() + "/" + ref.path("id").asText())
                    .at("/scope/decisionId").asText()).isEqualTo(decision);
            }
        }
        for (JsonNode ref : originalGet("/decisions/" + decision + "/feedback/results").path("records")) {
            assertThat(originalGet("/decisions/" + decision + "/feedback/originals/" + ref.path("kind").asText() + "/" + ref.path("id").asText()).path("data").isObject()).isTrue();
        }
        for (JsonNode ref : originalGet("/decisions/" + decision + "/feedback/analyses").path("records")) {
            assertThat(originalGet("/decisions/" + decision + "/feedback/originals/" + ref.path("kind").asText() + "/" + ref.path("id").asText()).path("data").isObject()).isTrue();
        }
    }

    /** Snapshot originals across all three owners to prove that GETs do not produce facts. */
    private java.util.Map<String, JsonNode> g5Facts() {
        java.util.Map<String, JsonNode> result = p01AccountFacts();
        for (String table : List.of("research_strategy_decision", "research_portfolio_adoption", "research_account_execution",
                "research_backtest_task", "research_backtest_attempt", "research_backtest_event", "research_backtest_analysis", "research_portfolio_performance")) {
            result.put(table, new ObjectMapper().findAndRegisterModules().valueToTree(sql.queryForList("SELECT * FROM " + table + " ORDER BY id")));
        }
        return result;
    }

    /** Actual custom bytes have already been cleaned; original analysis GET survives a stopped compute host. */
    private void s07CleanedOfflineAnalysis(String decision, String kind, JsonNode saved) throws Exception {
        Files.writeString(directory.resolve("runner-coverage.json"), "[]");
        java.util.Map<String, JsonNode> before = g5Facts();
        pythonProcess.destroy();
        assertThat(pythonProcess.waitFor(10, TimeUnit.SECONDS)).isTrue();
        try {
            assertThat(originalGet("/decisions/" + decision + "/feedback/originals/" + kind + "/" + saved.path("id").asText())
                .at("/data/result")).isEqualTo(saved.path("result"));
            assertThat(originalGet("/decisions/" + decision).path("result").isObject()).isTrue();
            assertThat(g5Facts()).isEqualTo(before);
        } finally {
            pythonProcess = pythonBuilder.start();
            processes.add(pythonProcess);
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
        }
    }

}
