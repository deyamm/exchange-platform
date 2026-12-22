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
@Import(PortfolioApiIntegrationTest.TestTime.class)
class PortfolioApiIntegrationTest {
    private static final java.util.concurrent.atomic.AtomicReference<java.time.Instant> TIME =
        new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.parse("2026-12-17T01:14:00Z"));

    @TestConfiguration(proxyBeanMethods = false)
    static class TestTime {
        @Bean
        @org.springframework.context.annotation.Primary
        java.time.Clock testClock() {
            return new java.time.Clock() {
                public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
                public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
                public java.time.Instant instant() { return TIME.get(); }
            };
        }
    }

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
            statement.executeUpdate("DELETE FROM research_portfolio_configuration_member");
            statement.executeUpdate("DELETE FROM research_portfolio_configuration");
            statement.executeUpdate("DELETE FROM research_portfolio_draft_member");
            statement.executeUpdate("DELETE FROM research_portfolio");
        }
        TIME.set(java.time.Instant.parse("2026-12-17T01:14:00Z"));
        JdbcTemplate a = SERVICES.analyticsJdbc();
        a.update("DELETE FROM md_market_trade_cal");
        a.update("DELETE FROM md_sync_batch");
        a.update("DELETE FROM md_market_asset_stock");
        a.update("DELETE FROM md_market_asset_index");
        a.update("INSERT INTO md_sync_batch(master_data_type,dataset_code,sync_type,status,published_at) VALUES "
            + "('MARKET_ASSET_STOCK','P02_STOCK','FULL','PUBLISHED',NOW()),"
            + "('MARKET_ASSET_INDEX','P02_INDEX','FULL','PUBLISHED',NOW())");
        a.update("INSERT INTO md_sync_batch(master_data_type,dataset_code,sync_type,status,published_at) VALUES "
            + "('MARKET_TRADE_CAL','P03_CAL','FULL','PUBLISHED',NOW())");
        java.time.LocalDate previous = java.time.LocalDate.of(2026, 11, 30);
        for (java.time.LocalDate date = java.time.LocalDate.of(2026, 12, 1);
                !date.isAfter(java.time.LocalDate.of(2028, 1, 1)); date = date.plusDays(1)) {
            boolean open = date.getDayOfWeek().getValue() < 6 && !date.equals(java.time.LocalDate.of(2026, 12, 21));
            a.update("INSERT INTO md_market_trade_cal(cal_date,is_open,pretrade_date) VALUES (?,?,?)", date, open ? 1 : 0, previous);
            if (open) previous = date;
        }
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

    /** 真实P HTTP→Feign→A生产查询→MySQL，断言冻结、边界、类别锁、撤销与归档。 */
    @Test
    void publishesRebalancesAndPreservesOriginalConfigurations() {
        PortfolioView portfolio = create("g3-main", List.of(), null);
        assertThat(saveDraft(portfolio.id(), 1, List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "50"),
            Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", "0"))).code()).isZero();
        var first = configuration(postConfiguration(portfolio.id(), 2));
        assertThat(first.version()).isEqualTo(3);
        assertThat(first.initialNetValue()).isEqualTo("1.0");
        assertThat(first.firstEffectiveDate()).isEqualTo(java.time.LocalDate.of(2026, 12, 17));
        assertThat(first.pending()).hasSize(1);
        assertThat(first.pending().get(0).cashWeightPercent()).isEqualTo("50.000000000000");
        assertThat(first.pending().get(0).members()).hasSize(2);
        assertThat(first.pending().get(0).effectiveAt()).isEqualTo(java.time.Instant.parse("2026-12-17T01:15:00Z"));
        String old = first.pending().get(0).id();
        assertThat(postConfiguration(portfolio.id(), 2).code()).isEqualTo(40902); // 重复请求没有第二份历史
        assertThat(get(portfolio.id()).status()).isEqualTo("PUBLISHED");
        assertThat(get(portfolio.id()).capabilities().canDelete()).isFalse();
        var second = configuration(postConfiguration(portfolio.id(), 3));
        assertThat(second.history()).hasSize(2);
        assertThat(second.history().get(1).status()).isEqualTo("REPLACED");
        assertThat(second.history().get(1).replacedBy()).isEqualTo(second.pending().get(0).id());
        var cancelled = configuration(cancelConfiguration(portfolio.id(), second.pending().get(0).id(), 4));
        assertThat(cancelled.pending()).isEmpty();
        assertThat(cancelled.effective()).isNull();
        assertThat(cancelled.initialNetValue()).isNull();
        assertThat(get(portfolio.id()).status()).isEqualTo("DRAFT");
        assertThat(cancelConfiguration(portfolio.id(), old, 5).code()).isEqualTo(40903);
        assertThat(saveDraft(portfolio.id(), 5, List.of()).code()).isZero();
        assertThat(get(portfolio.id()).calculationProperty()).isEqualTo("TRADABLE");
        assertThat(get(portfolio.id()).fixedAssetType()).isEqualTo("STOCK");
        ApiResponse<?> filtered = http.getForObject(url("?assetType=STOCK&pageNo=1&pageSize=10"), ApiResponse.class);
        assertThat(((Map<?, ?>) filtered.data()).get("total").toString()).isEqualTo("1");
        var categoryChange = http.exchange(url("/" + portfolio.id()), org.springframework.http.HttpMethod.PUT,
            new org.springframework.http.HttpEntity<>(new PortfolioSaveRequest(portfolio.code(), "changed", null,
                List.of(MarketAssetType.INDEX), null, 6L, "CUSTOM", "INDEPENDENT")), ApiResponse.class);
        assertThat(categoryChange.getBody().code()).isEqualTo(40001);
        var copied = http.postForObject(url("/" + portfolio.id() + "/copy"),
            Map.of("code", "G3-NEW-DRAFT", "name", "复制为新草稿", "version", 6), ApiResponse.class);
        assertThat(copied.code()).isZero();
        PortfolioView copy = objectMapper.convertValue(copied.data(), PortfolioView.class);
        assertThat(copy.fixedAssetType()).isNull();
        assertThat(copy.status()).isEqualTo("DRAFT");
        assertThat(state(copy.id()).historyTotal()).isZero();
        assertThat(saveDraft(portfolio.id(), 6, List.of(Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "100"))).code()).isEqualTo(40001);
        var delete = http.exchange(url("/" + portfolio.id() + "?version=6"), org.springframework.http.HttpMethod.DELETE,
            new org.springframework.http.HttpEntity<>(null), ApiResponse.class);
        assertThat(delete.getBody().code()).isEqualTo(40903);
        assertThat(saveDraft(portfolio.id(), 6, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "80"))).code()).isZero();
        var effective = configuration(postConfiguration(portfolio.id(), 7));
        TIME.set(java.time.Instant.parse("2026-12-17T01:15:00Z"));
        var state = state(portfolio.id());
        assertThat(state.effective().id()).isEqualTo(effective.pending().get(0).id());
        assertThat(cancelConfiguration(portfolio.id(), state.effective().id(), 8).code()).isEqualTo(40903);
        assertThat(saveDraft(portfolio.id(), 8, List.of(Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", "30"))).code()).isZero();
        var next = configuration(postConfiguration(portfolio.id(), 9));
        assertThat(next.pending().get(0).effectiveDate()).isEqualTo(java.time.LocalDate.of(2026, 12, 18));
        assertThat(next.effective().members().get(0).assetCode()).isEqualTo("600000.SH");
        assertThat(next.effective().members().get(0).weightPercent()).isEqualTo("80.000000000000");
        assertThat(next.effective().validUntilExclusive()).isEqualTo(java.time.LocalDate.of(2026, 12, 18));
        // 原历史查询不读取最新主数据；归档仅消费日历，不伪造净值。
        SERVICES.analyticsJdbc().update("DELETE FROM md_market_asset_stock");
        assertThat(state(portfolio.id()).history()).hasSize(4);
        assertThat(http.postForObject(url("/" + portfolio.id() + "/archive"), Map.of("version", 10), ApiResponse.class).code()).isZero();
        var archived = state(portfolio.id());
        assertThat(archived.pending()).isEmpty();
        assertThat(archived.effective()).isNull();
        assertThat(archived.valuationCutoffDate()).isEqualTo(java.time.LocalDate.of(2026, 12, 17));
        assertThat(archived.archivedAt()).isEqualTo(TIME.get());
        assertThat(postConfiguration(portfolio.id(), 11).code()).isEqualTo(40903);
        assertThat(get(portfolio.id()).netValue()).isNull();
    }

    /** 真实日历非交易日/覆盖不足/未发布、指数总量与生效日存续拒绝。 */
    @Test
    void usesPublishedCalendarAndRejectsIncompleteOrInvalidInputs() {
        PortfolioView portfolio = create("g3-calendar", List.of(MarketAssetType.INDEX), null);
        assertThat(saveDraft(portfolio.id(), 1, List.of(Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "70"))).code()).isZero();
        assertThat(postConfiguration(portfolio.id(), 2).code()).isEqualTo(40001);
        assertThat(saveDraft(portfolio.id(), 2, List.of(Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "100"))).code()).isZero();
        TIME.set(java.time.Instant.parse("2026-12-19T03:00:00Z"));
        SERVICES.analyticsJdbc().update("DELETE FROM md_market_trade_cal WHERE cal_date='2026-12-20'");
        assertThat(postConfiguration(portfolio.id(), 3).code()).isEqualTo(50301);
        assertThat(get(portfolio.id()).version()).isEqualTo(3);
        SERVICES.analyticsJdbc().update("INSERT INTO md_market_trade_cal(cal_date,is_open,pretrade_date) VALUES ('2026-12-20',0,'2026-12-18')");
        SERVICES.analyticsJdbc().update("UPDATE md_market_asset_index SET end_date='2026-12-21'");
        assertThat(postConfiguration(portfolio.id(), 3).code()).isEqualTo(40001);
        SERVICES.analyticsJdbc().update("UPDATE md_market_asset_index SET end_date=NULL");
        SERVICES.analyticsJdbc().update("DELETE FROM md_sync_batch WHERE master_data_type='MARKET_TRADE_CAL'");
        assertThat(postConfiguration(portfolio.id(), 3).code()).isEqualTo(50301);
        SERVICES.analyticsJdbc().update("INSERT INTO md_sync_batch(master_data_type,dataset_code,sync_type,status,published_at) VALUES ('MARKET_TRADE_CAL','P03_CAL','FULL','PUBLISHED',NOW())");
        var valid = configuration(postConfiguration(portfolio.id(), 3));
        assertThat(valid.pending().get(0).effectiveDate()).isEqualTo(java.time.LocalDate.of(2026, 12, 22));
        assertThat(valid.pending().get(0).cashWeightPercent()).isNull();
        TIME.set(java.time.Instant.parse("2028-02-01T01:00:00Z"));
        assertThat(postConfiguration(portfolio.id(), 4).code()).isEqualTo(50301);
    }

    /** 行锁+version保护真实并发；替换/成员写故障全部回滚。 */
    @Test
    void serializesConcurrentSubmissionsAndRollsBackReplacements() throws Exception {
        PortfolioView portfolio = create("g3-race", List.of(MarketAssetType.STOCK), null);
        assertThat(saveDraft(portfolio.id(), 1, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "100"))).code()).isZero();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var responses = pool.invokeAll(List.of(() -> postConfiguration(portfolio.id(), 2).code(),
                () -> postConfiguration(portfolio.id(), 2).code()));
            assertThat(List.of(responses.get(0).get(), responses.get(1).get())).containsExactlyInAnyOrder(0, 40902);
        } finally { pool.shutdownNow(); }
        var first = state(portfolio.id());
        JdbcTemplate database = SERVICES.portfolioJdbc();
        assertThat(database.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration WHERE active_slot IS NOT NULL", Integer.class)).isEqualTo(1);
        database.execute("CREATE TRIGGER p03_fail_insert BEFORE INSERT ON research_portfolio_configuration_member FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='P03 controlled failure'");
        try {
            assertThat(postConfiguration(portfolio.id(), 3).code()).isNotZero();
            assertThat(state(portfolio.id()).historyTotal()).isEqualTo(1);
            assertThat(state(portfolio.id()).pending().get(0).id()).isEqualTo(first.pending().get(0).id());
            assertThat(get(portfolio.id()).version()).isEqualTo(3);
        } finally { database.execute("DROP TRIGGER p03_fail_insert"); }
        var replacement = configuration(postConfiguration(portfolio.id(), 3));
        assertThat(replacement.historyTotal()).isEqualTo(2);
        assertThat(cancelConfiguration(portfolio.id(), first.pending().get(0).id(), 4).code()).isEqualTo(40903);
        // 数据库唯一键独立于应用守卫，拒绝另一个同日占位。
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> database.update("INSERT INTO research_portfolio_configuration(id,portfolio_id,source_version,asset_type,submitted_at,effective_date,effective_at,state,active_slot) SELECT 'duplicate-slot',portfolio_id,source_version,asset_type,submitted_at,effective_date,effective_at,state,active_slot FROM research_portfolio_configuration WHERE id=?", replacement.pending().get(0).id()))).isNotNull();
    }

    /** 并发撤销/替换仍只承认一次版本；归档写入失败不会留下已取消的配置。 */
    @Test
    void protectsCancelSubmitRaceAndArchiveAtomicity() throws Exception {
        PortfolioView portfolio = create("g3-cancel-race", List.of(MarketAssetType.STOCK), null);
        assertThat(saveDraft(portfolio.id(), 1, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "0"))).code()).isZero();
        var first = configuration(postConfiguration(portfolio.id(), 2));
        String originalId = first.pending().get(0).id();
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var responses = pool.invokeAll(List.of(() -> cancelConfiguration(portfolio.id(), originalId, 3).code(),
                () -> postConfiguration(portfolio.id(), 3).code()));
            assertThat(List.of(responses.get(0).get(), responses.get(1).get())).containsExactlyInAnyOrder(0, 40902);
        } finally { pool.shutdownNow(); }
        var after = state(portfolio.id());
        assertThat(after.version()).isEqualTo(4);
        assertThat(after.pending()).hasSizeLessThanOrEqualTo(1);
        assertThat(after.history().stream().filter(item -> item.id().equals(originalId)).findFirst().orElseThrow().status())
            .isIn("REPLACED", "CANCELLED");
        if (after.pending().isEmpty()) after = configuration(postConfiguration(portfolio.id(), 4));
        long version = after.version();
        String pendingId = after.pending().get(0).id();
        assertThat(after.pending().get(0).cashWeightPercent()).isEqualTo("100.000000000000");
        JdbcTemplate database = SERVICES.portfolioJdbc();
        database.execute("CREATE TRIGGER p03_fail_archive BEFORE UPDATE ON research_portfolio FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='P03 archive controlled failure'");
        try {
            assertThat(http.postForObject(url("/" + portfolio.id() + "/archive"), Map.of("version", version), ApiResponse.class).code()).isNotZero();
            var rollback = state(portfolio.id());
            assertThat(rollback.version()).isEqualTo(version);
            assertThat(rollback.archivedAt()).isNull();
            assertThat(rollback.pending().get(0).id()).isEqualTo(pendingId);
        } finally { database.execute("DROP TRIGGER p03_fail_archive"); }
        assertThat(http.postForObject(url("/" + portfolio.id() + "/archive"), Map.of("version", version), ApiResponse.class).code()).isZero();
        var archived = state(portfolio.id());
        assertThat(archived.pending()).isEmpty();
        assertThat(archived.firstEffectiveDate()).isNull();
        assertThat(archived.valuationCutoffDate()).isNull(); // 首次切换前全部取消，没有日终估值义务
        assertThat(archived.history().get(0).status()).isEqualTo("CANCELLED");
    }

    private ApiResponse<?> postConfiguration(String id, long version) {
        return http.postForObject(url("/" + id + "/configurations"), Map.of("version", version), ApiResponse.class);
    }

    private ApiResponse<?> cancelConfiguration(String id, String configurationId, long version) {
        return http.postForObject(url("/" + id + "/configurations/" + configurationId + "/cancel"), Map.of("version", version), ApiResponse.class);
    }

    private com.exchange.platform.research.api.response.PortfolioConfigurationStateView configuration(ApiResponse<?> response) {
        assertThat(response.code()).as(String.valueOf(response)).isZero();
        return objectMapper.convertValue(response.data(), com.exchange.platform.research.api.response.PortfolioConfigurationStateView.class);
    }

    private com.exchange.platform.research.api.response.PortfolioConfigurationStateView state(String id) {
        return configuration(http.getForObject(url("/" + id + "/configurations"), ApiResponse.class));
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
