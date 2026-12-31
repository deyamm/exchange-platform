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

/** 真MySQL/Flyway→research→FastAPI→固定制品链；无模板、策略、P/H/B业务对象。 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class StrategyImplementationIntegrationTest {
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
    private Process pythonProcess;
    private ProcessBuilder pythonBuilder;
    private int pythonPort;
    private int redisPort;
    private int researchPort;
    private ConfigurableApplicationContext research;
    private JdbcTemplate sql;
    private String digest;
    private final String checkKey = java.util.UUID.randomUUID().toString() + java.util.UUID.randomUUID().toString();

    /** 单写入隔离数据库，不读取任何项目默认库或修改受信工程制品。 */
    @BeforeAll
    void start() throws Exception {
        directory = Files.createTempDirectory("s04-integration-");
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
            statement.execute("CREATE DATABASE s04_test CHARACTER SET utf8mb4");
        }
        sql = new JdbcTemplate(new DriverManagerDataSource(jdbcUrl(), "root", ""));
        redisPort = freePort();
        spawn("redis.log", "redis-server", "--bind", "127.0.0.1", "--port", Integer.toString(redisPort),
            "--save", "", "--appendonly", "no", "--dir", directory.toString());
        resetFiles();
        pythonPort = freePort();
        pythonBuilder = new ProcessBuilder("/home/deyam/anaconda3/envs/py311/bin/python", "-m", "uvicorn",
            "tests.strategy_http_fixture:app", "--host", "127.0.0.1", "--port", Integer.toString(pythonPort), "--log-level", "warning")
            .directory(Path.of("../../../data-server").toAbsolutePath().normalize().toFile());
        pythonBuilder.environment().put("S04_FIXTURE_DIRECTORY", directory.toString());
        pythonBuilder.environment().put("STRATEGY_CHECK_ENABLED", "true");
        pythonBuilder.environment().put("STRATEGY_CHECK_KEY", checkKey);
        pythonProcess = pythonBuilder.redirectErrorStream(true).redirectOutput(directory.resolve("python.log").toFile()).start();
        processes.add(pythonProcess);
        waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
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
            "--feign.client.config.default.connectTimeout=1000", "--feign.client.config.default.readTimeout=600",
            "--portfolio.valuation.scheduler-enabled=false", "--account.order.scheduler-enabled=false",
            "--strategy.check.enabled=true", "--strategy.check.key=" + checkKey);
        researchPort = ((ServletWebServerApplicationContext) research).getWebServer().getPort();
    }

    /** 每例仅清理S专属临时表和部署副本，原工程字节保持不变。 */
    @BeforeEach
    void reset() throws Exception {
        for (String table : List.of("research_strategy_dependency", "research_strategy_version", "research_strategy_draft",
                "research_strategy", "research_strategy_template_version", "research_strategy_template", "research_strategy_implementation_check", "research_strategy_implementation_version",
                "research_strategy_artifact", "research_strategy_implementation")) {
            sql.update("DELETE FROM " + table);
        }
        sql.update("DELETE FROM research_strategy_candidate_check");
        resetFiles();
    }

    /** 真实目录登记/分页/筛选/原读及拒绝未知外部字段。 */
    @Test
    void registerAndQueryFixedOriginalWithoutOtherBusinessObjects() throws Exception {
        assertThat(get("/builtins").path("data").size()).isEqualTo(2);
        JsonNode registered = register("1.0.0");
        assertThat(registered.path("digest").asText()).isEqualTo(digest);
        assertThat(registered.path("executionStatus").asText()).isEqualTo("NOT_INTEGRATED");
        assertThat(registered.path("declaration").path("parameters").get(1).path("defaultValue").booleanValue()).isFalse();
        assertThat(get("?kind=STAGE&stage=SELECTION&source=BUILTIN&pageNo=1&pageSize=1").path("data").path("total").asInt()).isEqualTo(1);
        assertThat(get("?kind=COMPLETE").path("data").path("total").asInt()).isZero();
        assertThat(get("?kind=UNKNOWN").path("code").asInt()).isEqualTo(40001);
        assertThat(get("?pageSize=101").path("code").asInt()).isEqualTo(40001);
        assertThat(get("/builtin-selection/versions/latest").path("code").asInt()).isEqualTo(40001);
        assertThat(get("/builtin-selection/versions/9.0.0").path("code").asInt()).isEqualTo(40401);
        assertThat(post("", Map.of("implementationCode", "builtin-selection", "version", "1.0.0", "source", "BUILTIN")).path("code").asInt()).isEqualTo(40001);
        assertThat(post("", Map.of("implementationCode", "builtin-selection", "version", 1)).path("code").asInt()).isEqualTo(40001);
        assertThat(get("/builtin-selection/versions/1.0.0").path("data").has("artifactBase64")).isFalse();
        assertThat(sql.queryForObject("SELECT content FROM research_strategy_artifact WHERE digest=?", byte[].class, digest)).isEqualTo(original);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
    }

    /** 同内容并发请求只产生一个版本，升级不覆盖v1；同版本异内容明确冲突。 */
    @Test
    void concurrencyIdempotencyUpgradeAndConflict() throws Exception {
        java.util.concurrent.ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            List<java.util.concurrent.Future<JsonNode>> futures = new ArrayList<java.util.concurrent.Future<JsonNode>>();
            for (int i = 0; i < 4; i++) {
                futures.add(executor.submit(() -> register("1.0.0")));
            }
            for (java.util.concurrent.Future<JsonNode> future : futures) {
                assertThat(future.get(20, TimeUnit.SECONDS).path("digest").asText()).isEqualTo(digest);
            }
        } finally {
            executor.shutdownNow();
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_implementation_version", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_artifact", Integer.class)).isEqualTo(1);
        ObjectNode changed = (ObjectNode) json.readTree(original);
        ((ObjectNode) changed.path("declaration")).put("name", "不同内容");
        Files.writeString(directory.resolve("v1.json"), changed.toString());
        assertThat(post("", identity("1.0.0")).path("code").asInt()).isEqualTo(40901);
        assertThat(get("/builtin-selection/versions/1.0.0").path("data").path("name").asText()).isEqualTo("内置标的选择配置");
        assertThat(get("/builtin-selection/versions/1.0.0").path("data").path("latestCheck").path("digest").asText()).isEqualTo(digest);
        JsonNode v2 = register("2.0.0");
        assertThat(v2.path("digest").asText()).isNotEqualTo(digest);
        assertThat(get("/builtin-selection/versions/1.0.0").path("data").path("digest").asText()).isEqualTo(digest);
        assertThat(sql.queryForObject("SELECT content FROM research_strategy_artifact WHERE digest=?", byte[].class, digest)).isEqualTo(original);
    }

    /** SQL最后一步失败回滚身份/字节/版本，诊断观测保留且可重新登记。 */
    @Test
    void databaseFailureRollsBackAllRegistrationFacts() throws Exception {
        sql.execute("CREATE TRIGGER s04_fail BEFORE INSERT ON research_strategy_implementation_version FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected failure'");
        try {
            assertThat(post("", identity("1.0.0")).path("code").asInt()).isNotZero();
            for (String table : List.of("research_strategy_implementation", "research_strategy_artifact", "research_strategy_implementation_version")) {
                assertThat(sql.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).isZero();
            }
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_implementation_check", Integer.class)).isEqualTo(1);
        } finally {
            sql.execute("DROP TRIGGER s04_fail");
        }
        register("1.0.0");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_artifact", Integer.class)).isEqualTo(1);
    }

    /** 声明检查服务离线不影响原读；失败观测不改登记时原成功。 */
    @Test
    void serviceTimeoutKeepsOriginalAndAllowsExplicitRetry() throws Exception {
        JsonNode originalView = register("1.0.0");
        Files.writeString(directory.resolve("control.json"), "{\"mode\":\"timeout\"}");
        JsonNode response = post("/builtin-selection/versions/1.0.0/checks", null);
        assertThat(response.path("code").asInt()).isZero();
        JsonNode view = response.path("data");
        assertThat(view.path("latestCheck").path("diagnostics").get(0).path("code").asText()).isEqualTo("CHECK_SERVICE_UNAVAILABLE");
        assertThat(view.path("artifactStatus").asText()).isEqualTo("PRESENT");
        assertThat(view.path("registrationCheck")).isEqualTo(originalView.path("registrationCheck"));
        assertThat(get("/builtin-selection/versions/1.0.0").path("data").path("declaration")).isEqualTo(originalView.path("declaration"));
        Files.writeString(directory.resolve("control.json"), "{}");
        JsonNode recovered = post("/builtin-selection/versions/1.0.0/checks", null).path("data");
        assertThat(recovered.path("latestCheck").path("declarationStatus").asText()).isEqualTo("PASSED");
        assertThat(recovered.path("registrationCheck")).isEqualTo(originalView.path("registrationCheck"));
    }

    /** 原字节损坏/缺失不丢元数据，不静默从当前目录修复。 */
    @Test
    void missingAndDamagedOriginalsKeepMetadataAndDiagnostics() throws Exception {
        register("1.0.0");
        sql.update("UPDATE research_strategy_artifact SET content=? WHERE digest=?", "corrupt".getBytes(StandardCharsets.UTF_8), digest);
        JsonNode bad = post("/builtin-selection/versions/1.0.0/checks", null).path("data");
        assertThat(bad.path("artifactStatus").asText()).isEqualTo("DIGEST_MISMATCH");
        assertThat(bad.path("latestCheck").path("diagnostics").get(0).path("code").asText()).isEqualTo("DIGEST_MISMATCH");
        sql.update("DELETE FROM research_strategy_artifact WHERE digest=?", digest);
        JsonNode missing = post("/builtin-selection/versions/1.0.0/checks", null).path("data");
        assertThat(missing.path("artifactStatus").asText()).isEqualTo("MISSING");
        assertThat(missing.path("declaration").path("parameters").size()).isEqualTo(2);
        assertThat(missing.path("registrationCheck").path("artifactStatus").asText()).isEqualTo("PRESENT");
        register("1.0.0");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_artifact", Integer.class)).isZero();
    }

    /** 非法声明、精确依赖/协议不兼容及响应错配均无可用版本。 */
    @Test
    void failedDeclarationsDependenciesProtocolsAndResponseMismatches() throws Exception {
        Files.writeString(directory.resolve("v1.json"), "not-valid-json");
        JsonNode malformed = post("", identity("1.0.0"));
        assertThat(malformed.path("code").asInt()).isEqualTo(40001);
        assertThat(malformed.path("message").asText()).contains("DECLARATION_INVALID");
        for (String field : List.of("source", "protocolVersion", "runtimeDependencies")) {
            ObjectNode bundle = (ObjectNode) json.readTree(original);
            ObjectNode declaration = (ObjectNode) bundle.path("declaration");
            if (field.equals("source")) {
                declaration.put("source", "UPLOAD");
            }
            if (field.equals("protocolVersion")) {
                declaration.put("protocolVersion", "future-v2");
            }
            if (field.equals("runtimeDependencies")) {
                ((ObjectNode) declaration.path(field).get(0)).put("version", "0.0.0");
            }
            Files.writeString(directory.resolve("v1.json"), bundle.toString());
            JsonNode rejected = post("", identity("1.0.0"));
            assertThat(rejected.path("code").asInt()).isEqualTo(40001);
        }
        Files.write(directory.resolve("v1.json"), original);
        for (String mode : List.of("identity", "digest", "declaration", "status", "checker", "timeout")) {
            Files.writeString(directory.resolve("control.json"), json.writeValueAsString(Map.of("mode", mode)));
            assertThat(post("", identity("1.0.0")).path("code").asInt()).isNotZero();
            String check = sql.queryForObject("SELECT result_json FROM research_strategy_implementation_check ORDER BY id DESC LIMIT 1", String.class);
            assertThat(json.readTree(check).path("declarationStatus").asText()).isEqualTo("NOT_CHECKED");
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_implementation_version", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_artifact", Integer.class)).isZero();
    }

    /** 真实research重启、Flyway复核及部署移除后仍读原字节/原定义。 */
    @Test
    void restartAndDeploymentRemovalPreserveOriginals() throws Exception {
        JsonNode before = register("1.0.0");
        Files.delete(directory.resolve("v1.json"));
        research.close();
        startResearch();
        JsonNode after = get("/builtin-selection/versions/1.0.0").path("data");
        assertThat(after).isEqualTo(before);
        JsonNode checked = post("/builtin-selection/versions/1.0.0/checks", null).path("data");
        assertThat(checked.path("latestCheck").path("declarationStatus").asText()).isEqualTo("PASSED");
        assertThat(checked.path("registrationCheck")).isEqualTo(before.path("registrationCheck"));
        assertThat(sql.queryForObject("SELECT content FROM research_strategy_artifact WHERE digest=?", byte[].class, digest)).isEqualTo(original);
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
            ProcessBuilder browser = new ProcessBuilder("node", "--test", "tests/strategy-implementation.browser.cjs")
                .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile());
            browser.environment().put("STRATEGY_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browser.environment().put("STRATEGY_E2E_RESULT_FILE", result.toString());
            browser.environment().put("STRATEGY_FRONTEND_PORT", Integer.toString(frontendPort));
            browser.environment().put("STRATEGY_CHECK_KEY", checkKey);
            Process node = browser.redirectErrorStream(true).redirectOutput(directory.resolve("browser.log").toFile()).start();
            processes.add(node);
            assertThat(node.waitFor(120, TimeUnit.SECONDS)).as("Chrome在120秒内完成").isTrue();
            assertThat(node.exitValue()).as(Files.readString(directory.resolve("browser.log"))).isZero();
            JsonNode browserResult = json.readTree(Files.readString(result));
            assertThat(browserResult.path("digest").asText()).isEqualTo(digest);
            assertThat(browserResult.path("customVersionId").asText()).isNotBlank();
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_version WHERE id=?", Integer.class,
                browserResult.path("customVersionId").asText())).isEqualTo(1);
            assertThat(sql.queryForObject("SELECT digest FROM research_strategy_implementation_version WHERE implementation_code='builtin-selection'", String.class)).isEqualTo(digest);
            assertThat(sql.queryForObject("SELECT content FROM research_strategy_artifact WHERE digest=?", byte[].class, digest)).isEqualTo(original);
        } finally {
            stop(gateway);
        }
    }

    /** Real research→Feign→FastAPI→Bubblewrap→SQL observations for all five resources. */
    @Test
    void isolatedCandidatesAndResourcesWithoutRegisteredBusinessObjects() throws Exception {
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-Strategy-Check-Key", checkKey);
        for (String kind : List.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK", "COMPLETE")) {
            byte[] source = http.exchange(root() + "/development-resources/" + kind, HttpMethod.GET,
                new HttpEntity<>(headers), byte[].class).getBody();
            assertThat(source).isNotEmpty();
            String expectedDigest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source));
            Map<String, Object> request = Map.of("implementationCode", "custom-" + kind.toLowerCase(java.util.Locale.ROOT).replace('_', '-'),
                "version", "1.0.0", "sourceBase64", java.util.Base64.getEncoder().encodeToString(source),
                "expectedDigest", expectedDigest, "values", Map.of());
            JsonNode result = json.readTree(http.exchange(root() + "/candidate-checks", HttpMethod.POST,
                new HttpEntity<>(request, headers), String.class).getBody());
            assertThat(result.path("code").asInt()).as(result.toString()).isZero();
            JsonNode check = result.path("data");
            assertThat(check.path("status").asText()).as(check.toString()).isEqualTo("PASSED");
            assertThat(check.path("digest").asText()).isEqualTo(expectedDigest);
            assertThat(check.path("checkScope").asText()).isEqualTo("CANDIDATE");
            assertThat(check.path("environment").path("profile").asText()).isEqualTo("bwrap-check-v1");
            assertThat(check.has("sourceBase64")).isFalse();
            String original = http.exchange(root() + "/candidate-checks/" + check.path("checkId").asText(), HttpMethod.GET,
                new HttpEntity<>(headers), String.class).getBody();
            assertThat(json.readTree(original).path("data")).isEqualTo(check);
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_candidate_check", Integer.class)).isEqualTo(5);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_implementation_version", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_implementation_check", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
        assertThat(post("/candidate-checks", Map.of()).path("code").asInt()).isEqualTo(40301);
    }

    /** Corrupt digest/unknown inputs are rejected before any executable check observation is inserted. */
    @Test
    void candidateInputAndForgedCheckResponseRejected() throws Exception {
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-Strategy-Check-Key", checkKey);
        byte[] source = Files.readAllBytes(Path.of("../../../data-server/app/strategy_skeletons/selection_skeleton.py"));
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source));
        ObjectNode request = json.createObjectNode();
        request.put("implementationCode", "custom-selection").put("version", "1.0.0")
            .put("sourceBase64", java.util.Base64.getEncoder().encodeToString(source)).put("expectedDigest", "0".repeat(64));
        request.putObject("values");
        JsonNode invalid = json.readTree(http.exchange(root() + "/candidate-checks", HttpMethod.POST,
            new HttpEntity<>(request, headers), String.class).getBody());
        assertThat(invalid.path("code").asInt()).isEqualTo(40001);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_candidate_check", Integer.class)).isZero();
        request.put("expectedDigest", digest);
        for (String mode : List.of("candidate-identity", "candidate-output", "candidate-policy")) {
            Files.writeString(directory.resolve("control.json"), json.writeValueAsString(Map.of("mode", mode)));
            JsonNode response = json.readTree(http.exchange(root() + "/candidate-checks", HttpMethod.POST,
                new HttpEntity<>(request, headers), String.class).getBody()).path("data");
            assertThat(response.path("status").asText()).isEqualTo("FAILED");
            assertThat(response.path("diagnostics").get(0).path("code").asText()).isEqualTo("CHECK_RESPONSE_UNAVAILABLE");
        }
    }

    /** Four stages and complete templates use the same real OS checker and atomic fixed-fact admission. */
    @Test
    void threeSourcesCreateFixedTemplatesAndStagePublication() throws Exception {
        register("1.0.0");
        ObjectNode draft = json.createObjectNode().put("mode", "STAGE");
        ObjectNode stages = draft.putObject("stages");
        for (String kind : List.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK", "COMPLETE")) {
            ObjectNode input = sourceRequest(kind, "1.0.0", "template-custom-" + kind.toLowerCase().replace('_', '-'));
            String path = kind.equals("COMPLETE") ? "/development-registrations" : "/uploads";
            JsonNode admitted = authorized(path, input);
            assertThat(admitted.path("code").asInt()).as(admitted.toString()).isZero();
            JsonNode implementation = admitted.path("data").path("implementation");
            JsonNode template = admitted.path("data").path("template");
            assertThat(implementation.path("source").asText()).isEqualTo(kind.equals("COMPLETE") ? "DEVELOPMENT" : "UPLOAD");
            assertThat(implementation.path("declaration").path("source").asText()).isEqualTo("CANDIDATE");
            assertThat(template.path("source")).isEqualTo(implementation.path("source"));
            assertThat(template.path("parameters")).isEqualTo(implementation.path("declaration").path("parameters"));
            assertThat(template.path("implementationDigest").asText()).isEqualTo(input.path("expectedDigest").asText());
            if (!kind.equals("COMPLETE")) {
                ObjectNode ref = stages.putObject(kind).put("templateCode", template.path("templateCode").asText()).put("version", "1.0.0");
                ref.putObject("values");
            }
        }
        ObjectNode events = draft.putObject("events");
        events.putObject("DECISION").put("unit", "TRADING_DAY").put("interval", 1);
        events.putObject("EXIT_RISK").put("unit", "TRADING_DAY").put("interval", 1);
        JsonNode strategy = createCustomStrategy("custom-stage", draft);
        JsonNode publication = authorizedUrl(strategyRoot() + "/" + strategy.path("id").asText() + "/versions",
            Map.of("version", "1.0.0", "expectedRevision", 0));
        assertThat(publication.path("code").asInt()).as(publication.toString()).isZero();
        assertThat(publication.path("data").path("snapshot").path("implementations").size()).isEqualTo(4);
        assertThat(get("?source=UPLOAD").path("data").path("total").asInt()).isEqualTo(4);
        assertThat(get("?source=DEVELOPMENT").path("data").path("total").asInt()).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_portfolio", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
    }

    /** Auth, path/format, forged trust/dependency/output and failed checks cannot create referenceable rows. */
    @Test
    void customAdmissionRejectsUntrustedInputsWithoutHalfObjects() throws Exception {
        ObjectNode valid = sourceRequest("COMPLETE", "1.0.0", "template-custom-complete");
        assertThat(post("/uploads", valid).path("code").asInt()).isEqualTo(40301);
        for (String field : List.of("source", "module", "path", "dependencies")) {
            ObjectNode bad = valid.deepCopy().put(field, "BUILTIN");
            assertThat(authorized("/uploads", bad).path("code").asInt()).isEqualTo(40001);
        }
        for (String file : List.of("../candidate.py", "/tmp/candidate.py", "candidate.zip", "two.py\nother.py")) {
            ObjectNode bad = valid.deepCopy().put("fileName", file);
            assertThat(authorized("/uploads", bad).path("code").asInt()).isEqualTo(40001);
        }
        assertThat(authorized("/uploads", valid.deepCopy().put("expectedDigest", "0".repeat(64))).path("code").asInt()).isEqualTo(40001);
        ObjectNode failure = valid.deepCopy();
        replaceSource(failure, sourceText(failure) + "\nraise RuntimeError('do not echo candidate secret')\n");
        JsonNode rejected = authorized("/uploads", failure);
        assertThat(rejected.path("code").asInt()).isEqualTo(40001);
        assertThat(rejected.toString()).doesNotContain("candidate secret");
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_implementation_version", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_template_version", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_artifact", Integer.class)).isZero();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_candidate_check", Integer.class)).isEqualTo(1);
    }

    /** Immutable retries, cross-source conflicts and template SQL failures preserve the whole local transaction. */
    @Test
    void customAdmissionIdempotencyConflictsAndAtomicRollback() throws Exception {
        ObjectNode request = sourceRequest("COMPLETE", "1.0.0", "template-custom-complete");
        JsonNode first = authorized("/uploads", request);
        assertThat(first.path("code").asInt()).as(first.toString()).isZero();
        JsonNode retry = authorized("/uploads", request);
        assertThat(retry.path("data").path("template").path("createdAt")).isEqualTo(first.path("data").path("template").path("createdAt"));
        assertThat(authorized("/development-registrations", request).path("code").asInt()).isEqualTo(40901);
        ObjectNode changed = request.deepCopy();
        replaceSource(changed, sourceText(changed) + "\n# new exact bytes\n");
        assertThat(authorized("/uploads", changed).path("code").asInt()).isEqualTo(40901);
        ObjectNode second = sourceRequest("TIMING", "1.0.0", "template-custom-complete");
        assertThat(authorized("/uploads", second).path("code").asInt()).isEqualTo(40901);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_implementation_version", Integer.class)).isEqualTo(1);
        sql.execute("CREATE TRIGGER s04_g2_fail BEFORE INSERT ON research_strategy_template_version FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='test atomic admission'");
        try {
            second.put("templateCode", "template-custom-timing");
            assertThat(authorized("/uploads", second).path("code").asInt()).isNotZero();
        } finally {
            sql.execute("DROP TRIGGER s04_g2_fail");
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_implementation_version", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_implementation", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_template", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_artifact", Integer.class)).isEqualTo(1);
        assertThat(authorized("/uploads", second).path("code").asInt()).isZero();
    }

    /** One current observation can be safely committed concurrently; SQL identity locks own idempotency. */
    @Test
    void concurrentCustomPersistenceUsesIdentityLocksAndRejectsBorrowedEvidence() throws Exception {
        ObjectNode input = sourceRequest("COMPLETE", "1.0.0", "template-custom-complete");
        ObjectNode inspection = input.deepCopy();
        inspection.remove(List.of("templateCode", "templateVersion", "description", "fileName"));
        JsonNode observed = authorized("/candidate-checks", inspection).path("data");
        assertThat(observed.path("status").asText()).isEqualTo("PASSED");
        byte[] bytes = java.util.Base64.getDecoder().decode(input.path("sourceBase64").asText());
        com.exchange.platform.research.service.StrategyImplementationService implementations =
            research.getBean(com.exchange.platform.research.service.StrategyImplementationService.class);
        com.exchange.platform.research.service.StrategyTemplateService templates =
            research.getBean(com.exchange.platform.research.service.StrategyTemplateService.class);
        org.springframework.transaction.support.TransactionTemplate transaction = new org.springframework.transaction.support.TransactionTemplate(
            research.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        java.util.concurrent.ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<java.util.concurrent.Callable<String>> calls = new ArrayList<>();
            for (int index = 0; index < 4; index++) {
                calls.add(() -> transaction.execute(status -> {
                    com.exchange.platform.research.api.response.StrategyImplementationView implementation = implementations.retainCandidate(
                        "custom-complete", "1.0.0", bytes, observed, input.path("values"), "UPLOAD");
                    return templates.retainCandidate("template-custom-complete", "1.0.0", "concurrent", implementation).implementationDigest();
                }));
            }
            for (java.util.concurrent.Future<String> future : pool.invokeAll(calls)) {
                assertThat(future.get()).isEqualTo(input.path("expectedDigest").asText());
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_implementation_version", Integer.class)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_template_version", Integer.class)).isEqualTo(1);
        byte[] changed = (sourceText(input) + "\n# changed\n").getBytes(StandardCharsets.UTF_8);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> implementations.retainCandidate(
            "custom-complete", "1.0.0", changed, observed, input.path("values"), "UPLOAD"))
            .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
        ObjectNode forged = observed.deepCopy();
        forged.put("digest", "0".repeat(64));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> implementations.retainCandidate(
            "custom-complete", "1.0.0", bytes, forged, input.path("values"), "UPLOAD"))
            .isInstanceOf(com.exchange.platform.common.core.exception.BusinessException.class);
    }

    /** Custom names never inherit built-in metric/composite semantics from a coincidentally named parameter. */
    @Test
    void customParameterVocabularyDoesNotCreateForeignDependencies() throws Exception {
        ObjectNode input = sourceRequest("COMPLETE", "1.0.0", "template-custom-complete");
        String source = sourceText(input).replace("'code': 'exposure'", "'code': 'metric-code'").replace("parameters[\"exposure\"]", "parameters[\"metric-code\"]");
        replaceSource(input, source);
        assertThat(authorized("/uploads", input).path("code").asInt()).isZero();
        JsonNode strategy = createCustomStrategy("custom-vocabulary", customDraft("template-custom-complete"));
        JsonNode publication = authorizedUrl(strategyRoot() + "/" + strategy.path("id").asText() + "/versions",
            Map.of("version", "1.0.0", "expectedRevision", 0));
        assertThat(publication.path("code").asInt()).as(publication.toString()).isZero();
        assertThat(publication.path("data").path("snapshot").path("metrics").isEmpty()).isTrue();
        assertThat(publication.path("data").path("snapshot").path("closure").isEmpty()).isTrue();
    }

    /** Real custom business validation rejects a generically valid draft and publication; upgrades leave old snapshots fixed. */
    @Test
    void customActualParametersAreIsolatedAndPublishedVersionsStayFixed() throws Exception {
        ObjectNode request = sourceRequest("COMPLETE", "1.0.0", "template-custom-complete");
        replaceSource(request, sourceText(request).replace("if parameters[\"window\"] < 0:",
            "if parameters[\"enabled\"] and parameters[\"window\"] == 0:"));
        assertThat(authorized("/uploads", request).path("code").asInt()).isZero();
        ObjectNode draft = customDraft("template-custom-complete");
        ((ObjectNode) draft.path("template").path("values")).put("enabled", true);
        ObjectNode badStrategy = strategyRequest("custom-invalid", draft);
        assertThat(authorizedUrl(strategyRoot(), badStrategy).path("code").asInt()).isEqualTo(40001);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy", Integer.class)).isZero();
        ((ObjectNode) draft.path("template").path("values")).put("enabled", false).put("exposure", "0.100000000000000001");
        JsonNode created = createCustomStrategy("custom-published", draft);
        String versions = strategyRoot() + "/" + created.path("id").asText() + "/versions";
        JsonNode published = authorizedUrl(versions, Map.of("version", "1.0.0", "expectedRevision", 0));
        assertThat(published.path("code").asInt()).as(published.toString()).isZero();
        JsonNode effective = published.path("data").path("snapshot").path("effective").path("template").path("values");
        assertThat(effective.path("window").asInt()).isZero();
        assertThat(effective.path("enabled").booleanValue()).isFalse();
        assertThat(effective.path("exposure").asText()).isEqualTo("0.100000000000000001");
        // Raw SQL fault injection proves publication independently validates current actual values.
        ObjectNode tampered = draft.deepCopy();
        ((ObjectNode) tampered.path("template").path("values")).put("enabled", true);
        sql.update("UPDATE research_strategy_draft SET draft_json=? WHERE strategy_id=?", tampered.toString(), created.path("id").asText());
        assertThat(authorizedUrl(versions, Map.of("version", "1.0.1", "expectedRevision", 0)).path("code").asInt()).isEqualTo(40001);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_version", Integer.class)).isEqualTo(1);
        ObjectNode upgrade = sourceRequest("COMPLETE", "2.0.0", "template-custom-complete");
        upgrade.put("templateVersion", "2.0.0");
        assertThat(authorized("/uploads", upgrade).path("code").asInt()).isZero();
        JsonNode original = json.readTree(http.getForObject(versions + "/1.0.0", String.class));
        assertThat(original.path("data").path("snapshot")).isEqualTo(published.path("data").path("snapshot"));
        assertThat(original.path("data").path("snapshot").path("templates").path("COMPLETE").path("implementationDigest").asText())
            .isEqualTo(request.path("expectedDigest").asText());
    }

    /** A later isolated load may not change capabilities while preserving the parameter schema. */
    @Test
    void changedDeclarationBetweenTemplateAndActualChecksCannotSaveOrPublish() throws Exception {
        ObjectNode request = sourceRequest("COMPLETE", "1.0.0", "template-custom-complete");
        assertThat(authorized("/uploads", request).path("code").asInt()).isZero();
        JsonNode created = createCustomStrategy("custom-fixed-declaration", customDraft("template-custom-complete"));
        Path control = directory.resolve("control.json");
        try {
            Files.writeString(control, "{\"mode\":\"candidate-declaration-after-first\"}");
            JsonNode rejectedDraft = authorizedUrl(strategyRoot(), strategyRequest("custom-drifted", customDraft("template-custom-complete")));
            assertThat(rejectedDraft.path("code").asInt()).as(rejectedDraft.toString()).isEqualTo(40001);
            assertThat(rejectedDraft.toString()).contains("固定原实现不一致");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy", Integer.class)).isEqualTo(1);
            Files.writeString(control, "{\"mode\":\"candidate-declaration-after-first\"}");
            JsonNode rejectedVersion = authorizedUrl(strategyRoot() + "/" + created.path("id").asText() + "/versions",
                Map.of("version", "1.0.0", "expectedRevision", 0));
            assertThat(rejectedVersion.path("code").asInt()).as(rejectedVersion.toString()).isEqualTo(40001);
            assertThat(rejectedVersion.toString()).contains("固定原实现不一致");
            assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_strategy_version", Integer.class)).isZero();
        } finally {
            Files.deleteIfExists(control);
        }
        JsonNode published = authorizedUrl(strategyRoot() + "/" + created.path("id").asText() + "/versions",
            Map.of("version", "1.0.0", "expectedRevision", 0));
        assertThat(published.path("code").asInt()).as(published.toString()).isZero();
    }

    /** Retained facts and original bytes remain readable with the actual Python process stopped. */
    @Test
    void customOriginalReadsSurvivePythonOutageAndRestart() throws Exception {
        ObjectNode request = sourceRequest("COMPLETE", "1.0.0", "template-custom-complete");
        assertThat(authorized("/uploads", request).path("code").asInt()).isZero();
        stop(pythonProcess);
        try {
            JsonNode original = get("/custom-complete/versions/1.0.0").path("data");
            assertThat(original.path("source").asText()).isEqualTo("UPLOAD");
            String templateUrl = "http://127.0.0.1:" + researchPort + "/api/v1/research/strategy-templates/template-custom-complete/versions/1.0.0";
            assertThat(json.readTree(http.getForObject(templateUrl, String.class)).path("data").path("implementationDigest").asText())
                .isEqualTo(request.path("expectedDigest").asText());
            org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
            headers.set("X-Strategy-Check-Key", checkKey);
            byte[] bytes = http.exchange(root() + "/custom-complete/versions/1.0.0/content", HttpMethod.GET,
                new HttpEntity<>(headers), byte[].class).getBody();
            assertThat(bytes).isEqualTo(java.util.Base64.getDecoder().decode(request.path("sourceBase64").asText()));
            assertThat(authorized("/custom-complete/versions/1.0.0/checks", Map.of()).path("data").path("latestCheck").path("declarationStatus").asText()).isEqualTo("FAILED");
        } finally {
            pythonProcess = pythonBuilder.redirectOutput(directory.resolve("python-restart.log").toFile()).start();
            processes.add(pythonProcess);
            waitFor(() -> http.getForEntity("http://127.0.0.1:" + pythonPort + "/api/v1/research/strategy-implementations/builtins", String.class).getStatusCode().is2xxSuccessful());
        }
        assertThat(authorized("/custom-complete/versions/1.0.0/checks", Map.of()).path("data").path("latestCheck").path("declarationStatus").asText()).isEqualTo("PASSED");
        research.close();
        startResearch();
        assertThat(get("/custom-complete/versions/1.0.0").path("data").path("digest").asText()).isEqualTo(request.path("expectedDigest").asText());
    }

    /** Source helper never imports the candidate in the Java/Python service process. */
    private ObjectNode sourceRequest(String kind, String version, String template) throws Exception {
        String slug = kind.toLowerCase().replace('_', '-');
        String text = Files.readString(Path.of("../../../data-server/app/strategy_skeletons/" + slug + "_skeleton.py"));
        ObjectNode request = json.createObjectNode().put("implementationCode", "custom-" + slug).put("version", version)
            .put("templateCode", template).put("templateVersion", "1.0.0").put("description", "isolated G2 integration sample")
            .put("fileName", slug + ".py");
        request.putObject("values");
        replaceSource(request, text.replace("'version': '1.0.0'", "'version': '" + version + "'"));
        return request;
    }

    /** Update exact bytes and their claimed identity together for explicit conflict/failure cases. */
    private void replaceSource(ObjectNode request, String text) throws Exception {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        request.put("sourceBase64", java.util.Base64.getEncoder().encodeToString(bytes));
        request.put("expectedDigest", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
    }

    /** Read source only as test data, without evaluating or reconstructing a declaration. */
    private String sourceText(JsonNode request) {
        return new String(java.util.Base64.getDecoder().decode(request.path("sourceBase64").asText()), StandardCharsets.UTF_8);
    }

    /** Fixed complete-mode draft includes all declared event periods. */
    private ObjectNode customDraft(String template) {
        ObjectNode draft = json.createObjectNode().put("mode", "COMPLETE");
        draft.putObject("template").put("templateCode", template).put("version", "1.0.0").putObject("values");
        ObjectNode events = draft.putObject("events");
        events.putObject("DECISION").put("unit", "TRADING_DAY").put("interval", 1);
        events.putObject("EXIT_RISK").put("unit", "TRADING_DAY").put("interval", 1);
        return draft;
    }

    /** Strategy requests contain only identity, raw parameter filling and existing event configuration. */
    private ObjectNode strategyRequest(String code, JsonNode draft) {
        ObjectNode input = json.createObjectNode().put("code", code).put("name", code).put("description", "G2 sample");
        input.putArray("styleTags");
        input.putArray("methodTags");
        input.set("draft", draft);
        return input;
    }

    /** Publication fixtures explicitly activate the new identity after asserting its default state. */
    private JsonNode createCustomStrategy(String code, JsonNode draft) throws Exception {
        JsonNode result = authorizedUrl(strategyRoot(), strategyRequest(code, draft));
        assertThat(result.path("code").asInt()).as(result.toString()).isZero();
        assertThat(result.at("/data/status").asText()).isEqualTo("INACTIVE");
        JsonNode active = authorizedUrl(strategyRoot() + "/" + result.at("/data/id").asText() + "/status", Map.of("active", true));
        assertThat(active.path("code").asInt()).as(active.toString()).isZero();
        assertThat(active.at("/data/status").asText()).isEqualTo("ACTIVE");
        return active.path("data");
    }

    /** Concrete strategy product root, independent of implementation admission routes. */
    private String strategyRoot() {
        return "http://127.0.0.1:" + researchPort + "/api/v1/research/strategies";
    }

    /** Scoped authorization is supplied only for the explicit operation, never stored in facts. */
    private JsonNode authorized(String suffix, Object input) throws Exception {
        return authorizedUrl(root() + suffix, input);
    }

    /** Read real HTTP business failures without losing the rejection code to a transport exception. */
    private JsonNode authorizedUrl(String url, Object input) throws Exception {
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-Strategy-Check-Key", checkKey);
        try {
            return json.readTree(http.exchange(url, HttpMethod.POST, new HttpEntity<>(input, headers), String.class).getBody());
        } catch (org.springframework.web.client.HttpStatusCodeException failure) {
            return json.readTree(failure.getResponseBodyAsString());
        }
    }

    /** 永久证据只输出内容身份和数量，不拷贝连接凭据。 */
    @AfterAll
    void close() throws Exception {
        if (research != null) {
            research.close();
        }
        for (int i = processes.size() - 1; i >= 0; i--) {
            stop(processes.get(i));
        }
        if (directory != null) {
            System.out.println("S04 isolated evidence: " + directory);
        }
    }

    /** 每例独立目录副本，v2只演示固定升级而非额外生产算法。 */
    private void resetFiles() throws Exception {
        Files.write(directory.resolve("v1.json"), original);
        ObjectNode second = (ObjectNode) json.readTree(original);
        ((ObjectNode) second.path("declaration")).put("version", "2.0.0").put("name", "隔离升级样本");
        Files.writeString(directory.resolve("v2.json"), second.toString());
        Files.writeString(directory.resolve("control.json"), "{}");
    }

    /** 产品API身份固定，不传内部制品字节。 */
    private Map<String, String> identity(String version) {
        return Map.of("implementationCode", "builtin-selection", "version", version);
    }

    /** 登记成功必须有code=0，避免错误被空data掩盖。 */
    private JsonNode register(String version) throws Exception {
        JsonNode response = post("", identity(version));
        assertThat(response.path("code").asInt()).as(response.toString()).isZero();
        return response.path("data");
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
        return "http://127.0.0.1:" + researchPort + "/api/v1/research/strategy-implementations";
    }

    /** 只指向此实例的隔离schema，全部Flyway迁移由正式工程运行。 */
    private String jdbcUrl() {
        return "jdbc:mysql://127.0.0.1:" + mysqlPort + "/s04_test?useSSL=false&serverTimezone=GMT%2B8";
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
}
