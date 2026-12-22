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
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.ConfigurableApplicationContext;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import com.exchange.platform.analytics.controller.MasterDataController;
import com.exchange.platform.analytics.service.impl.MasterDataServiceImpl;
import com.exchange.platform.analytics.service.SourceBindingService;
import com.exchange.platform.analytics.service.masterdata.MasterDataPublishApplicationService;
import com.exchange.platform.analytics.service.masterdata.MasterDataTypeRegistry;
import com.exchange.platform.analytics.utils.masterdata.MasterDataStore;
import com.exchange.platform.analytics.mapper.masterdata.MdSyncBatchMapper;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.research.api.request.PortfolioSaveRequest;
import com.exchange.platform.research.api.response.PortfolioView;
import com.exchange.platform.research.api.response.PortfolioDraftView;

/** 隔离 MySQL/Redis 与真实 HTTP 服务验证迁移、唯一约束、事务、分页和生命周期。 */
@SpringBootTest(classes = InvestResearchApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PortfolioApiIntegrationTest {
    private static final IsolatedServices SERVICES = new IsolatedServices();

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private ObjectMapper objectMapper;

    @LocalServerPort
    private int port;

    /** 只覆盖本任务专用schema、Redis实例与端口，不读取项目默认连接。 */
    @DynamicPropertySource
    static void isolatedProperties(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.dynamic.datasource.sys_invest_research.url", SERVICES::portfolioJdbcUrl);
        properties.add("spring.datasource.dynamic.datasource.sys_invest_research.username", () -> "root");
        properties.add("spring.datasource.dynamic.datasource.sys_invest_research.password", () -> "");
        properties.add("spring.flyway.locations", () -> "filesystem:src/main/resources/db/migration");
        properties.add("spring.flyway.url", SERVICES::portfolioJdbcUrl);
        properties.add("analytics.base-url", SERVICES::analyticsUrl);
        properties.add("logging.level.root", () -> "ERROR");
        properties.add("debug", () -> "false");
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
            statement.executeUpdate("DELETE FROM research_portfolio_draft_member");
            statement.executeUpdate("DELETE FROM research_portfolio");
        }
        JdbcTemplate a = SERVICES.analyticsJdbc();
        a.update("DELETE FROM md_sync_batch");
        a.update("DELETE FROM md_market_asset_stock");
        a.update("DELETE FROM md_market_asset_index");
        a.update("INSERT INTO md_sync_batch(master_data_type,dataset_code,sync_type,status,published_at) VALUES "
            + "('MARKET_ASSET_STOCK','P02_STOCK','FULL','PUBLISHED',NOW()),"
            + "('MARKET_ASSET_INDEX','P02_INDEX','FULL','PUBLISHED',NOW())");
        a.update("INSERT INTO md_market_asset_stock(asset_code,asset_name,list_date) VALUES "
            + "('600000.SH','浦发银行','1999-11-10'),('000001.SZ','平安银行','1991-04-03')");
        a.update("INSERT INTO md_market_asset_index(asset_code,asset_name,launch_date) VALUES "
            + "('000300.SH','沪深300','2005-04-08')");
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

    /** 成员保存经真实HTTP/MySQL事务写入，重载、计数、复制和删除边界保持一致。 */
    @Test
    void savesOrdersCopiesAndProtectsDraftMembers() {
        PortfolioView created = create("g2-stock", List.of(), null);
        Map<String, Object> body = Map.of("version", 1, "members", List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", 50),
            Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", 20)));
        var saved = http.exchange(url("/" + created.id() + "/draft"), org.springframework.http.HttpMethod.PUT,
            new org.springframework.http.HttpEntity<>(body), ApiResponse.class).getBody();
        assertThat(saved.code()).isZero();
        PortfolioDraftView draft = objectMapper.convertValue(saved.data(), PortfolioDraftView.class);
        assertThat(draft.members()).extracting(PortfolioDraftView.Member::assetCode)
            .containsExactly("600000.SH", "000001.SZ");
        assertThat(draft.cashWeightPercent()).isEqualTo("30.000000000000");
        assertThat(draft.validForSubmission()).isTrue();

        var equalPreview = http.postForObject(url("/" + created.id() + "/draft/equal-weight"),
            Map.of("version", 2, "memberCount", 3), ApiResponse.class);
        assertThat(equalPreview.code()).isZero();
        assertThat(equalPreview.data()).asList().containsExactly("33.333333333333", "33.333333333333",
            "33.333333333334");
        assertThat(get(created.id()).version()).isEqualTo(2L);

        PortfolioView reloaded = get(created.id());
        assertThat(reloaded.memberCount()).isEqualTo(2);
        var copied = http.postForObject(url("/" + created.id() + "/copy"),
            Map.of("code", "G2-COPY", "name", "含草稿副本", "version", reloaded.version()), ApiResponse.class);
        PortfolioView copiedView = objectMapper.convertValue(copied.data(), PortfolioView.class);
        assertThat(copiedView.memberCount()).isEqualTo(2);

        var deleted = http.exchange(url("/" + created.id() + "?version=" + reloaded.version()),
            org.springframework.http.HttpMethod.DELETE, new org.springframework.http.HttpEntity<>(null), ApiResponse.class);
        assertThat(deleted.getBody().code()).isZero();
        assertThat(SERVICES.portfolioJdbc().queryForObject(
            "SELECT COUNT(*) FROM research_portfolio_draft_member WHERE portfolio_id=?", Integer.class, created.id())).isZero();
        assertThat(get(copiedView.id()).memberCount()).isEqualTo(2);
    }

    /** 指数可保存不完整草稿，但提交前校验不能把缺口当作现金。 */
    @Test
    void indexDraftRequiresOneHundredPercentBeforeSubmission() {
        PortfolioView created = create("g2-index", List.of(MarketAssetType.INDEX), null);
        Map<String, Object> body = Map.of("version", 1, "members", List.of(
            Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", 70)));
        var saved = http.exchange(url("/" + created.id() + "/draft"), org.springframework.http.HttpMethod.PUT,
            new org.springframework.http.HttpEntity<>(body), ApiResponse.class);
        assertThat(saved.getBody().code()).isZero();
        PortfolioDraftView draft = objectMapper.convertValue(saved.getBody().data(), PortfolioDraftView.class);
        assertThat(draft.cashWeightPercent()).isNull();
        var validation = http.postForObject(url("/" + created.id() + "/draft/validate"),
            Map.of("version", 2), ApiResponse.class);
        assertThat(validation.code()).isEqualTo(40001);
    }

    /** 输入约束、远程身份失败和整组替换回滚均通过真实HTTP路径验证。 */
    @Test
    void rejectsInvalidDraftsAndKeepsPreviousRowsOnResolverFailure() {
        PortfolioView created = create("g2-reject", List.of(), null);
        var duplicate = saveDraft(created.id(), 1, List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "10"),
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "20")));
        assertThat(duplicate.code()).isEqualTo(40001);

        var mixed = saveDraft(created.id(), 1, List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "10"),
            Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "90")));
        assertThat(mixed.code()).isEqualTo(40001);

        var precision = saveDraft(created.id(), 1, List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "1.1234567890123")));
        assertThat(precision.code()).isEqualTo(40001);

        var overTotal = saveDraft(created.id(), 1, List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "60"),
            Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", "50")));
        assertThat(overTotal.code()).isEqualTo(40001);

        var saved = saveDraft(created.id(), 1, List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "10")));
        assertThat(saved.code()).isZero();
        PortfolioDraftView beforeFailure = objectMapper.convertValue(saved.data(), PortfolioDraftView.class);
        var unavailable = saveDraft(created.id(), beforeFailure.version(), List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "20"),
            Map.of("assetType", "STOCK", "assetCode", "999999.SH", "weightPercent", "80")));
        assertThat(unavailable.code()).isEqualTo(40001);
        ApiResponse<?> reloaded = http.getForObject(url("/" + created.id() + "/draft"), ApiResponse.class);
        PortfolioDraftView afterFailure = objectMapper.convertValue(reloaded.data(), PortfolioDraftView.class);
        assertThat(afterFailure.version()).isEqualTo(beforeFailure.version());
        assertThat(afterFailure.members()).extracting(PortfolioDraftView.Member::assetCode)
            .containsExactly("600000.SH");
        assertThat(afterFailure.members().get(0).weightPercent()).isEqualTo("10.000000000000");
    }

    /** 已发布身份的存续和可用性每次写入/校验都重查，失败不留下半个副本。 */
    @Test
    void refusesExpiredAndUnpublishedMembersAndRollsBackCopy() {
        PortfolioView created = create("g2-live", List.of(MarketAssetType.STOCK), null);
        var saved = saveDraft(created.id(), 1, List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "100")));
        assertThat(saved.code()).isZero();
        SERVICES.analyticsJdbc().update("UPDATE md_market_asset_stock SET delist_date='2000-01-01' WHERE asset_code='600000.SH'");
        var expired = saveDraft(created.id(), 2, List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "90")));
        assertThat(expired.code()).isEqualTo(40001);
        var copied = http.postForObject(url("/" + created.id() + "/copy"),
            Map.of("code", "G2-BAD-COPY", "name", "失效标的复制", "version", 2), ApiResponse.class);
        assertThat(copied.code()).isEqualTo(40001);
        assertThat(SERVICES.portfolioJdbc().queryForObject(
            "SELECT COUNT(*) FROM research_portfolio WHERE code='G2-BAD-COPY'", Integer.class)).isZero();
        assertThat(get(created.id()).version()).isEqualTo(2L);

        SERVICES.analyticsJdbc().update("DELETE FROM md_sync_batch WHERE master_data_type='MARKET_ASSET_STOCK'");
        var unpublished = http.postForObject(url("/" + created.id() + "/draft/validate"),
            Map.of("version", 2), ApiResponse.class);
        assertThat(unpublished.code()).isEqualTo(50301);
        assertThat(get(created.id()).memberCount()).isEqualTo(1);
    }

    /** 同版本两个写入只能一个成功；后续顺序、删除成员、空草稿与归档守卫保持一致。 */
    @Test
    void serializesConcurrentWritesAndPersistsOrderAndRemoval() throws Exception {
        PortfolioView created = create("g2-race", List.of(), null);
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        var start = new java.util.concurrent.CountDownLatch(1);
        try {
            var first = executor.submit(() -> {
                start.await();
                return saveDraft(created.id(), 1, List.of(
                    Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "50.123456789012")));
            });
            var second = executor.submit(() -> {
                start.await();
                return saveDraft(created.id(), 1, List.of(
                    Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", "20")));
            });
            start.countDown();
            assertThat(List.of(first.get(15, java.util.concurrent.TimeUnit.SECONDS).code(),
                second.get(15, java.util.concurrent.TimeUnit.SECONDS).code())).containsExactlyInAnyOrder(0, 40902);
        } finally {
            executor.shutdownNow();
        }
        assertThat(get(created.id()).version()).isEqualTo(2L);
        var reordered = saveDraft(created.id(), 2, List.of(
            Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", "0"),
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "50.123456789012")));
        assertThat(reordered.code()).isZero();
        PortfolioDraftView ordered = objectMapper.convertValue(reordered.data(), PortfolioDraftView.class);
        assertThat(ordered.members()).extracting(PortfolioDraftView.Member::assetCode).containsExactly("000001.SZ", "600000.SH");
        assertThat(ordered.members()).extracting(PortfolioDraftView.Member::orderIndex).containsExactly(0, 1);
        assertThat(SERVICES.portfolioJdbc().queryForObject(
            "SELECT weight_ratio FROM research_portfolio_draft_member WHERE portfolio_id=? AND asset_code='600000.SH'",
            java.math.BigDecimal.class, created.id())).isEqualByComparingTo("0.50123456789012");
        var page = http.getForObject(url("?keyword=G2-RACE&assetType=STOCK"), ApiResponse.class);
        assertThat(((Number) ((Map<?, ?>) page.data()).get("total")).longValue()).isEqualTo(1L);
        assertThat(saveDraft(created.id(), 3, List.of()).code()).isZero();
        assertThat(get(created.id()).memberCount()).isZero();
        assertThat(get(created.id()).calculationProperty()).isNull();
        assertThat(saveDraft(created.id(), 4, List.of(
            Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "100"))).code()).isZero();
        var validation = http.postForObject(url("/" + created.id() + "/draft/validate"), Map.of("version", 5), ApiResponse.class);
        assertThat(validation.code()).isZero();
        assertThat(http.postForObject(url("/" + created.id() + "/archive"), Map.of("version", 5), ApiResponse.class).code()).isZero();
        assertThat(saveDraft(created.id(), 6, List.of()).code()).isEqualTo(40903);
    }

    /** 通过隔离库真实写入错误验证成员替换和主档删除共享同一事务。 */
    @Test
    void rollsBackMemberReplacementAndDeletionWhenDatabaseWriteFails() {
        PortfolioView created = create("g2-atomic", List.of(MarketAssetType.STOCK), null);
        assertThat(saveDraft(created.id(), 1, List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "10"))).code()).isZero();
        JdbcTemplate database = SERVICES.portfolioJdbc();
        database.execute("CREATE TRIGGER p02_fail_insert BEFORE INSERT ON research_portfolio_draft_member "
            + "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='P02 controlled failure'");
        try {
            assertThat(saveDraft(created.id(), 2, List.of(
                Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", "20"))).code()).isNotZero();
            assertThat(database.queryForObject("SELECT asset_code FROM research_portfolio_draft_member WHERE portfolio_id=?",
                String.class, created.id())).isEqualTo("600000.SH");
            assertThat(get(created.id()).version()).isEqualTo(2L);
        } finally {
            database.execute("DROP TRIGGER p02_fail_insert");
        }
        database.execute("CREATE TRIGGER p02_fail_delete BEFORE DELETE ON research_portfolio "
            + "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='P02 controlled failure'");
        try {
            var deleted = http.exchange(url("/" + created.id() + "?version=2"), org.springframework.http.HttpMethod.DELETE,
                new org.springframework.http.HttpEntity<>(null), ApiResponse.class);
            assertThat(deleted.getBody().code()).isNotZero();
            assertThat(get(created.id()).memberCount()).isEqualTo(1);
        } finally {
            database.execute("DROP TRIGGER p02_fail_delete");
        }
    }

    private ApiResponse<?> saveDraft(String id, long version, List<? extends Map<String, ?>> members) {
        return http.exchange(url("/" + id + "/draft"), org.springframework.http.HttpMethod.PUT,
            new org.springframework.http.HttpEntity<>(Map.of("version", version, "members", members)),
            ApiResponse.class).getBody();
    }

    private PortfolioView get(String id) {
        ApiResponse response = http.getForObject(url("/" + id), ApiResponse.class);
        return objectMapper.convertValue(response.data(), PortfolioView.class);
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

    /** A真实生产已发布查询切片；仅无关发布/来源写入口使用桩。 */
    @TestConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = MdSyncBatchMapper.class)
    @Import({MasterDataController.class, MasterDataServiceImpl.class, MasterDataTypeRegistry.class, MasterDataStore.class})
    static class AnalyticsQuerySlice {
        @Bean
        SourceBindingService sourceBindingService() { return org.mockito.Mockito.mock(SourceBindingService.class); }
        @Bean
        MasterDataPublishApplicationService publishApplicationService() {
            return org.mockito.Mockito.mock(MasterDataPublishApplicationService.class);
        }
        @Bean
        CollectionDatasetMetadataClient collectionDatasetMetadataClient() {
            return org.mockito.Mockito.mock(CollectionDatasetMetadataClient.class);
        }
    }

    /** 进程级隔离服务；无Docker依赖、无业务库连接、数据目录在临时路径。 */
    private static final class IsolatedServices implements AutoCloseable {
        private final Path directory;
        private final Process mysql;
        private final Process redis;
        private final int mysqlPort;
        private final int redisPort;
        private final ConfigurableApplicationContext analytics;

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
                    statement.execute("CREATE DATABASE p02_analytics_test CHARACTER SET utf8mb4");
                }
                redisPort = freePort();
                redis = new ProcessBuilder("redis-server", "--port", String.valueOf(redisPort),
                    "--bind", "127.0.0.1", "--save", "", "--appendonly", "no", "--dir", directory.toString())
                    .redirectErrorStream(true).redirectOutput(directory.resolve("redis.out").toFile()).start();
                waitForRedis();
                ResourceDatabasePopulator schema = new ResourceDatabasePopulator(
                    new FileSystemResource("../../data-analytics/data-analytics-server/src/main/resources/db/migration/V4__master_data_sources.sql"),
                    new FileSystemResource("../../data-analytics/data-analytics-server/src/main/resources/db/migration/V5__securities_master_data.sql"));
                schema.execute(analyticsDataSource());
                analytics = new SpringApplicationBuilder(AnalyticsQuerySlice.class).run(
                    "--server.address=127.0.0.1", "--server.port=0", "--spring.config.name=p02-isolated-a",
                    "--spring.datasource.dynamic.enabled=false", "--spring.datasource.url=" + analyticsJdbcUrl(),
                    "--spring.datasource.username=root", "--spring.datasource.password=", "--spring.flyway.enabled=false",
                    "--spring.cache.type=none", "--spring.redis.host=127.0.0.1", "--spring.redis.port=" + redisPort,
                    "--mybatis-plus.configuration.default-enum-type-handler=com.baomidou.mybatisplus.core.handlers.MybatisEnumTypeHandler",
                    "--logging.level.root=ERROR");
            } catch (Exception failure) {
                throw new IllegalStateException("无法启动任务专用MySQL/Redis fixture", failure);
            }
        }

        /** 生成仅指向一次性数据库的连接URL。 */
        private String portfolioJdbcUrl() {
            return "jdbc:mysql://127.0.0.1:" + mysqlPort + "/p01_test?useSSL=false&serverTimezone=UTC";
        }

        private String analyticsJdbcUrl() {
            return "jdbc:mysql://127.0.0.1:" + mysqlPort + "/p02_analytics_test?useSSL=false&serverTimezone=UTC";
        }

        private DriverManagerDataSource analyticsDataSource() {
            return new DriverManagerDataSource(analyticsJdbcUrl(), "root", "");
        }

        private JdbcTemplate analyticsJdbc() {
            return new JdbcTemplate(analyticsDataSource());
        }

        private JdbcTemplate portfolioJdbc() {
            return new JdbcTemplate(new DriverManagerDataSource(portfolioJdbcUrl(), "root", ""));
        }

        private String analyticsUrl() {
            return "http://127.0.0.1:" + ((ServletWebServerApplicationContext) analytics).getWebServer().getPort();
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
            analytics.close();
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
