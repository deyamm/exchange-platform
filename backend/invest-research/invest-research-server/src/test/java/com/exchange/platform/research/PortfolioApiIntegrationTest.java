package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThat;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.boot.test.mock.mockito.MockBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.client.MasterDataClient;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.research.api.request.PortfolioSaveRequest;
import com.exchange.platform.research.api.response.PortfolioView;

/** 隔离 MySQL/Redis 与真实 HTTP 服务验证迁移、唯一约束、事务、分页和生命周期。 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PortfolioApiIntegrationTest {
    private static final IsolatedServices SERVICES = new IsolatedServices();

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private ObjectMapper objectMapper;

    @LocalServerPort
    private int port;

    @MockBean
    private MasterDataClient masterDataClient;

    /** 只覆盖本任务专用schema、Redis实例与端口，不读取项目默认连接。 */
    @DynamicPropertySource
    static void isolatedProperties(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.dynamic.datasource.sys_invest_research.url", SERVICES::portfolioJdbcUrl);
        properties.add("spring.datasource.dynamic.datasource.sys_invest_research.username", () -> "root");
        properties.add("spring.datasource.dynamic.datasource.sys_invest_research.password", () -> "");
        properties.add("spring.flyway.url", SERVICES::portfolioJdbcUrl);
        properties.add("spring.flyway.user", () -> "root");
        properties.add("spring.flyway.password", () -> "");
        properties.add("spring.redis.host", () -> "127.0.0.1");
        properties.add("spring.redis.port", SERVICES::redisPort);
        properties.add("spring.redis.database", () -> "0");
    }

    /** 每个测试只清理隔离组合表。 */
    @BeforeEach
    void clear() throws Exception {
        try (Connection connection = DriverManager.getConnection(SERVICES.portfolioJdbcUrl(), "root", "");
                Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM research_portfolio");
        }
        when(masterDataClient.publishedRows(any(PublishedMasterDataQueryRequest.class))).thenReturn(
            ApiResponse.success(new PageResult<>(1, 2, 1, List.of(Map.of(
                "assetCode", "000300.SH", "assetName", "沪深300", "launchDate", "2005-04-08"))), "fixture"));
    }

    /** 真实MySQL唯一约束、分页/详情、版本冲突和归档守卫均由HTTP路径观察。 */
    @Test
    void createsFiltersUpdatesCopiesAndProtectsArchivedMaster() {
        PortfolioView created = create("g1-main", List.of(MarketAssetType.STOCK), null);
        assertThat(created.code()).isEqualTo("G1-MAIN");
        assertThat(created.source()).isEqualTo("INDEPENDENT");
        assertThat(created.calculationProperty()).isEqualTo("TRADABLE");
        assertThat(created.memberCount()).isZero();
        assertThat(created.netValue()).isNull();

        var duplicate = http.postForObject(url(""), request("g1-main", List.of(), null), ApiResponse.class);
        assertThat(duplicate.code()).isEqualTo(40901);

        ApiResponse updatedResponse = http.exchange(url("/" + created.id()), org.springframework.http.HttpMethod.PUT,
            new org.springframework.http.HttpEntity<>(new PortfolioSaveRequest("G1-MAIN", "新名称", null,
                List.of(), null, 1L, "CUSTOM", "INDEPENDENT")), ApiResponse.class).getBody();
        PortfolioView updated = objectMapper.convertValue(updatedResponse.data(), PortfolioView.class);
        assertThat(updated.version()).isEqualTo(2L);
        assertThat(updated.assetTypes()).isEmpty();
        assertThat(updated.calculationProperty()).isNull();

        var stale = http.exchange(url("/" + created.id()), org.springframework.http.HttpMethod.PUT,
            new org.springframework.http.HttpEntity<>(new PortfolioSaveRequest("G1-MAIN", "迟到编辑", "x",
                List.of(), null, 1L, "CUSTOM", "INDEPENDENT")), ApiResponse.class).getBody();
        assertThat(stale.code()).isEqualTo(40902);

        var copied = http.postForObject(url("/" + created.id() + "/copy"),
            Map.of("code", "G1-COPY", "name", "复制", "version", 2), ApiResponse.class);
        assertThat(copied.code()).isZero();
        PortfolioView copy = objectMapper.convertValue(copied.data(), PortfolioView.class);
        assertThat(copy.id()).isNotEqualTo(created.id());
        assertThat(copy.version()).isEqualTo(1L);

        var page = http.getForObject(url("?assetType=STOCK&pageNo=1&pageSize=10"), ApiResponse.class);
        assertThat(page.code()).isZero();
        var archived = http.postForObject(url("/" + copy.id() + "/archive"), Map.of("version", 1), ApiResponse.class);
        assertThat(archived.code()).isZero();
        assertThat(((Map<?, ?>) archived.data()).get("status")).isEqualTo("ARCHIVED");
        var rejected = http.exchange(url("/" + copy.id() + "?version=2"), org.springframework.http.HttpMethod.DELETE,
            new org.springframework.http.HttpEntity<>(null), ApiResponse.class);
        assertThat(rejected.getBody().code()).isEqualTo(40903);

        PortfolioView deletable = create("g1-delete", List.of(), null);
        var deleted = http.exchange(url("/" + deletable.id() + "?version=1"), org.springframework.http.HttpMethod.DELETE,
            new org.springframework.http.HttpEntity<>(null), ApiResponse.class);
        assertThat(deleted.getBody().code()).isZero();
        var missing = http.getForObject(url("/" + deletable.id()), ApiResponse.class);
        assertThat(missing.code()).isEqualTo(40401);
    }

    /** 混类先拒绝；未支持单类拒绝；选择基准时精确读已发布主数据。 */
    @Test
    void validatesAssetPropertiesAndOptionalPublishedBenchmark() {
        var mixed = http.postForObject(url(""), request("mixed", List.of(MarketAssetType.STOCK, MarketAssetType.INDEX), null), ApiResponse.class);
        assertThat(mixed.code()).isEqualTo(40001);
        var unsupported = http.postForObject(url(""), request("future", List.of(MarketAssetType.FUTURE), null), ApiResponse.class);
        assertThat(unsupported.code()).isEqualTo(40001);
        PortfolioView index = create("index", List.of(MarketAssetType.INDEX),
            new PortfolioSaveRequest.Benchmark(MarketAssetType.INDEX, "000300.SH"));
        assertThat(index.benchmark().targetName()).isEqualTo("沪深300");
        assertThat(index.calculationProperty()).isEqualTo("INDICATOR");
    }

    /** 只使用测试进程的动态端口。 */
    private String url(String suffix) {
        return "http://localhost:" + port + "/api/v1/research/portfolios" + suffix;
    }

    /** 创建草稿并核对公共响应。 */
    private PortfolioView create(String code, List<MarketAssetType> types, PortfolioSaveRequest.Benchmark benchmark) {
        ApiResponse<?> response = http.postForObject(url(""), request(code, types, benchmark), ApiResponse.class);
        assertThat(response.code()).isZero();
        return objectMapper.convertValue(response.data(), PortfolioView.class);
    }

    /** 独立测试输入仅包含本次允许的组合字段。 */
    private PortfolioSaveRequest request(String code, List<MarketAssetType> types, PortfolioSaveRequest.Benchmark benchmark) {
        return new PortfolioSaveRequest(code, code, "说明", types, benchmark, null, "CUSTOM", "INDEPENDENT");
    }

    /** 停止本测试自建服务，保留所有项目数据库及Redis。 */
    @AfterAll
    static void closeServices() throws Exception {
        SERVICES.close();
    }

    /** 进程级隔离服务；无Docker依赖、无业务库连接、数据目录在临时路径。 */
    private static final class IsolatedServices implements AutoCloseable {
        private final Path directory;
        private final Process mysql;
        private final Process redis;
        private final int mysqlPort;
        private final int redisPort;

        /** 初始化临时空库和仅监听回环地址的服务。 */
        private IsolatedServices() {
            try {
                directory = Files.createTempDirectory("p01-isolated-");
                Path data = Files.createDirectory(directory.resolve("mysql"));
                Process initialize = new ProcessBuilder("mysqld", "--no-defaults", "--initialize-insecure",
                    "--datadir=" + data, "--log-error=" + directory.resolve("init.log"))
                    .redirectErrorStream(true).redirectOutput(directory.resolve("init.out").toFile()).start();
                if (!initialize.waitFor(30, java.util.concurrent.TimeUnit.SECONDS) || initialize.exitValue() != 0) {
                    throw new IllegalStateException("隔离MySQL初始化失败");
                }
                mysqlPort = freePort();
                mysql = new ProcessBuilder("mysqld", "--no-defaults", "--datadir=" + data,
                    "--port=" + mysqlPort, "--bind-address=127.0.0.1", "--mysqlx=0",
                    "--socket=" + directory.resolve("mysql.sock"), "--pid-file=" + directory.resolve("mysql.pid"),
                    "--log-error=" + directory.resolve("mysql.log"), "--skip-log-bin")
                    .redirectErrorStream(true).redirectOutput(directory.resolve("mysql.out").toFile()).start();
                waitForMysql();
                try (Connection connection = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + mysqlPort + "/?serverTimezone=UTC", "root", "");
                        Statement statement = connection.createStatement()) {
                    statement.execute("CREATE DATABASE p01_test CHARACTER SET utf8mb4");
                }
                redisPort = freePort();
                redis = new ProcessBuilder("redis-server", "--port", String.valueOf(redisPort),
                    "--bind", "127.0.0.1", "--save", "", "--appendonly", "no", "--dir", directory.toString())
                    .redirectErrorStream(true).redirectOutput(directory.resolve("redis.out").toFile()).start();
                waitForRedis();
            } catch (Exception failure) {
                throw new IllegalStateException("无法启动任务专用MySQL/Redis fixture", failure);
            }
        }

        /** 生成仅指向一次性数据库的连接URL。 */
        private String portfolioJdbcUrl() {
            return "jdbc:mysql://127.0.0.1:" + mysqlPort + "/p01_test?useSSL=false&serverTimezone=UTC";
        }

        /** 提供Redis动态端口。 */
        private String redisPort() {
            return String.valueOf(redisPort);
        }

        /** 检查临时数据库启动。 */
        private boolean canConnect() {
            try (Connection ignored = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + mysqlPort + "/?serverTimezone=UTC", "root", "")) {
                return true;
            } catch (Exception failure) {
                return false;
            }
        }

        /** 等待临时MySQL完全可接受连接，启动失败时尽早中止测试。 */
        private void waitForMysql() throws Exception {
            for (int attempt = 0; attempt < 300 && mysql.isAlive(); attempt++) {
                if (canConnect()) {
                    return;
                }
                Thread.sleep(100);
            }
            throw new IllegalStateException("隔离MySQL未能启动");
        }

        /** 等待临时Redis只监听回环地址的本地端口。 */
        private void waitForRedis() throws Exception {
            for (int attempt = 0; attempt < 150 && redis.isAlive(); attempt++) {
                try (java.net.Socket socket = new java.net.Socket("127.0.0.1", redisPort)) {
                    return;
                } catch (java.io.IOException failure) {
                    Thread.sleep(100);
                }
            }
            throw new IllegalStateException("隔离Redis未能启动");
        }

        /** 取得暂未占用的本地TCP端口。 */
        private int freePort() throws Exception {
            try (ServerSocket socket = new ServerSocket(0)) {
                return socket.getLocalPort();
            }
        }

        /** 关闭fixture创建的进程并移除临时数据目录。 */
        @Override
        public void close() throws Exception {
            redis.destroy();
            mysql.destroy();
            redis.waitFor();
            mysql.waitFor();
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }
}
