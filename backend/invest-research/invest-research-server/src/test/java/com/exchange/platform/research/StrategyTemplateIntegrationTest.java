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
import java.util.concurrent.Executors;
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
import com.fasterxml.jackson.databind.node.ObjectNode;

/** 真MySQL/Flyway→research→FastAPI→固定模板制品链；无策略、P/H/B或Runner业务对象。 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class StrategyTemplateIntegrationTest {
    /** 仅扫描生产research层，避免普通启动扫描到其他JUnit嵌套的M/A测试应用。 */
    @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
    @org.springframework.boot.autoconfigure.EnableAutoConfiguration
    @org.springframework.context.annotation.ComponentScan(basePackages = {
        "com.exchange.platform.research.controller", "com.exchange.platform.research.service"})
    @org.mybatis.spring.annotation.MapperScan("com.exchange.platform.research.mapper")
    static class ResearchTestApplication {
    }
    private final ObjectMapper json = new ObjectMapper();
    private final RestTemplate http = new RestTemplate();
    private final List<Process> processes = new ArrayList<>();
    private Path directory;
    private byte[] original;
    private int mysqlPort;
    private int pythonPort;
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
        ProcessBuilder python = new ProcessBuilder("/home/deyam/anaconda3/envs/py311/bin/python", "-m", "uvicorn",
            "tests.strategy_template_http_fixture:app", "--host", "127.0.0.1", "--port", Integer.toString(pythonPort), "--log-level", "warning")
            .directory(Path.of("../../../data-server").toAbsolutePath().normalize().toFile());
        python.environment().put("S02_FIXTURE_DIRECTORY", directory.toString());
        processes.add(python.redirectErrorStream(true).redirectOutput(directory.resolve("python.log").toFile()).start());
        waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
        startMetadata();
        startResearch();
    }

    /** 完整research装配，配置明确指向临时服务；启动空P/H表不创建业务对象。 */
    private void startResearch() {
        research = new SpringApplicationBuilder(ResearchTestApplication.class).run(
            "--server.address=127.0.0.1", "--server.port=0", "--logging.level.root=ERROR", "--debug=false",
            "--spring.datasource.dynamic.datasource.sys_invest_research.url=" + jdbcUrl(),
            "--spring.datasource.dynamic.datasource.sys_invest_research.username=root",
            "--spring.datasource.dynamic.datasource.sys_invest_research.password=",
            "--spring.flyway.url=" + jdbcUrl(), "--spring.flyway.user=root", "--spring.flyway.password=",
            "--spring.flyway.locations=filesystem:src/main/resources/db/migration", "--spring.cache.type=none",
            "--spring.redis.host=127.0.0.1", "--spring.redis.port=" + redisPort,
            "--task-handler.base-url=http://127.0.0.1:" + pythonPort,
            "--analytics.base-url=http://127.0.0.1:" + analyticsPort,
            "--feign.client.config.default.connectTimeout=1000", "--feign.client.config.default.readTimeout=600",
            "--portfolio.valuation.scheduler-enabled=false", "--account.order.scheduler-enabled=false");
        researchPort = ((ServletWebServerApplicationContext) research).getWebServer().getPort();
    }


    /** 每例只清理隔离S表和部署副本。 */
    @BeforeEach
    void reset() throws Exception {
        for (String table : List.of("research_strategy_dependency", "research_strategy_version", "research_strategy_draft", "research_strategy", "research_strategy_template_version", "research_strategy_template",
                "research_strategy_implementation_check", "research_strategy_implementation_version",
                "research_strategy_artifact", "research_strategy_implementation")) {
            sql.update("DELETE FROM " + table);
        }
        resetFiles();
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
        assertThat(strategyHttp("?status=INACTIVE", HttpMethod.GET, null).path("data").path("total").asInt()).isZero();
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
        return json.readTree(Files.readString(Path.of("src/main/resources/strategy_templates/builtin-v1.json")));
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
        assertThat(get("/builtins").path("data").size()).isEqualTo(6);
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
        assertThat(get("?source=UPLOAD").path("code").asInt()).isEqualTo(40001);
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
        com.exchange.platform.analytics.client.CollectionDatasetMetadataClient.class})
    static class AnalyticsSlice { }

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
    private JsonNode createComplete(String code, String template, Object values) throws Exception {
        JsonNode response = strategyPost("", Map.of("code",code,"name",code,"styleTags",List.of(),"draft",Map.of("mode","COMPLETE",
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
        JsonNode self = createComplete("self-fixed","template-composite",Map.of("children",List.of(Map.of("strategy-code","self-fixed","version","1.0.0","budget-weight","1"))));
        assertThat(release(self.path("id").asText(),"1.0.0",0).path("code").asInt()).isNotZero();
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
        JsonNode created = strategyPost("",Map.of("code","stage-release","name","Stage","styleTags",List.of(),"draft",Map.of("mode","STAGE","stages",stages,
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

}
