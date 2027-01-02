package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.controller.MasterDataController;
import com.exchange.platform.analytics.mapper.masterdata.MdSyncBatchMapper;
import com.exchange.platform.analytics.service.SourceBindingService;
import com.exchange.platform.analytics.service.impl.MasterDataServiceImpl;
import com.exchange.platform.analytics.service.masterdata.MasterDataPublishApplicationService;
import com.exchange.platform.analytics.service.masterdata.MasterDataTypeRegistry;
import com.exchange.platform.analytics.utils.masterdata.MasterDataStore;
import com.exchange.platform.collection.controller.DatasetController;
import com.exchange.platform.collection.service.impl.DatasetServiceImpl;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.research.api.request.AccountCashFlowRequest;
import com.exchange.platform.research.api.request.AccountCreateRequest;
import com.exchange.platform.research.api.request.AccountOrderRequest;
import com.exchange.platform.research.api.request.AccountReturnRequest;
import com.exchange.platform.research.api.request.AccountSnapshotCorrectionRequest;
import com.exchange.platform.research.api.request.AccountSnapshotRequest;
import com.exchange.platform.research.api.request.AccountStatusRequest;
import com.exchange.platform.research.api.request.AccountUpdateRequest;
import com.exchange.platform.research.api.request.PortfolioSaveRequest;
import com.exchange.platform.research.api.response.AccountCorporateActionView;
import com.exchange.platform.research.api.response.AccountOrderPreviewView;
import com.exchange.platform.research.api.response.AccountOrderView;
import com.exchange.platform.research.api.response.AccountPositionView;
import com.exchange.platform.research.api.response.AccountReturnView;
import com.exchange.platform.research.api.response.AccountSnapshotView;
import com.exchange.platform.research.api.response.AccountView;
import com.exchange.platform.research.api.response.PortfolioConfigurationStateView;
import com.exchange.platform.research.api.response.PortfolioDraftView;
import com.exchange.platform.research.api.response.PortfolioSnapshotView;
import com.exchange.platform.research.api.response.PortfolioValuationRunView;
import com.exchange.platform.research.api.response.PortfolioValuationStateView;
import com.exchange.platform.research.api.response.PortfolioView;
import com.exchange.platform.research.service.AccountDailyValuationService;
import com.exchange.platform.research.service.AccountOrderService;
import com.exchange.platform.research.service.AccountReturnService;
import com.exchange.platform.research.service.AccountService;
import com.exchange.platform.research.service.AccountSnapshotService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.servlet.Filter;
import javax.servlet.http.HttpServletResponse;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.ResourceAccessException;

/** 隔离 MySQL/Redis 与真实 HTTP 服务验证迁移、唯一约束、事务、分页和生命周期。 */
@SpringBootTest(classes = InvestResearchApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PortfolioApiIntegrationTest.TestTime.class)
class PortfolioApiIntegrationTest {
    private static final AtomicReference<Instant> TIME =
        new AtomicReference<>(Instant.parse("2026-12-17T01:14:00Z"));

    @TestConfiguration(proxyBeanMethods = false)
    static class TestTime {
        @Bean
        @Primary
        Clock testClock() {
            return new Clock() {
                public ZoneId getZone() { return ZoneOffset.UTC; }
                public Clock withZone(ZoneId zone) { return this; }
                public Instant instant() { return TIME.get(); }
            };
        }
    }

    private static final IsolatedServices SERVICES = new IsolatedServices();

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AccountOrderService accountOrders;

    @Autowired
    private AccountSnapshotService accountSnapshots;

    @Autowired
    private AccountReturnService accountReturns;

    @Autowired
    private AccountDailyValuationService dailyValuation;

    @LocalServerPort
    private int port;

    /** 只覆盖本任务专用schema、Redis实例与端口，不读取项目默认连接。 */
    @DynamicPropertySource
    static void isolatedProperties(DynamicPropertyRegistry properties) {
        properties.add("collection-metadata.base-url", SERVICES::collectionUrl);
        properties.add("task-handler.base-url", SERVICES::pythonUrl);
        properties.add("portfolio.valuation.scheduler-enabled", () -> "false");
        properties.add("account.valuation.scheduler-enabled", () -> "false");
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
        properties.add("spring.redis.password", () -> "");
    }

    /** 每个测试只清理隔离组合表。 */
    @BeforeEach
    void clear() throws Exception {
        try (Connection connection = DriverManager.getConnection(SERVICES.portfolioJdbcUrl(), "root", "");
                Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM research_account_day");
            statement.executeUpdate("DELETE FROM research_account_accounting_state");
            statement.executeUpdate("DELETE FROM research_account_return");
            statement.executeUpdate("DELETE FROM research_account_snapshot_request");
            statement.executeUpdate("DELETE FROM research_account_snapshot_head");
            statement.executeUpdate("DELETE FROM research_account_snapshot_position");
            statement.executeUpdate("DELETE FROM research_account_snapshot");
            statement.executeUpdate("DELETE FROM research_account_reservation");
            statement.executeUpdate("DELETE FROM research_account_action");
            statement.executeUpdate("DELETE FROM research_account_order");
            statement.executeUpdate("DELETE FROM research_account_position");
            statement.executeUpdate("DELETE FROM research_account_event");
            statement.executeUpdate("DELETE FROM research_account");
            statement.executeUpdate("DELETE FROM research_portfolio_performance");
            statement.executeUpdate("DELETE FROM research_portfolio_valuation_attempt");
            statement.executeUpdate("DELETE FROM research_portfolio_snapshot");
            statement.executeUpdate("DELETE FROM research_portfolio_configuration_member");
            statement.executeUpdate("DELETE FROM research_portfolio_configuration");
            statement.executeUpdate("DELETE FROM research_portfolio_draft_member");
            statement.executeUpdate("DELETE FROM research_portfolio");
        }
        TIME.set(Instant.parse("2026-12-17T01:14:00Z"));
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
        LocalDate previous = LocalDate.of(2026, 11, 30);
        for (LocalDate date = LocalDate.of(2026, 12, 1);
                !date.isAfter(LocalDate.of(2028, 1, 1)); date = date.plusDays(1)) {
            boolean open = date.getDayOfWeek().getValue() < 6 && !date.equals(LocalDate.of(2026, 12, 21));
            a.update("INSERT INTO md_market_trade_cal(cal_date,is_open,pretrade_date) VALUES (?,?,?)", date, open ? 1 : 0, previous);
            if (open) previous = date;
        }
        a.update("INSERT INTO md_market_asset_stock(asset_code,asset_name,list_date) VALUES "
            + "('600000.SH','浦发银行','1999-11-10'),('000001.SZ','平安银行','1991-04-03')");
        a.update("INSERT INTO md_market_asset_index(asset_code,asset_name,launch_date) VALUES "
            + "('000300.SH','沪深300','2005-04-08')");
        SERVICES.resetValuationData();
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

        ApiResponse updatedResponse = http.exchange(url("/" + created.id()), HttpMethod.PUT,
            new HttpEntity<>(new PortfolioSaveRequest("G1-MAIN", "新名称", null,
                List.of(), null, 1L, "CUSTOM", "INDEPENDENT")), ApiResponse.class).getBody();
        PortfolioView updated = objectMapper.convertValue(updatedResponse.data(), PortfolioView.class);
        assertThat(updated.version()).isEqualTo(2L);
        assertThat(updated.assetTypes()).isEmpty();
        assertThat(updated.calculationProperty()).isNull();

        var stale = http.exchange(url("/" + created.id()), HttpMethod.PUT,
            new HttpEntity<>(new PortfolioSaveRequest("G1-MAIN", "迟到编辑", "x",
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
        var rejected = http.exchange(url("/" + copy.id() + "?version=2"), HttpMethod.DELETE,
            new HttpEntity<>(null), ApiResponse.class);
        assertThat(rejected.getBody().code()).isEqualTo(40903);

        PortfolioView deletable = create("g1-delete", List.of(), null);
        var deleted = http.exchange(url("/" + deletable.id() + "?version=1"), HttpMethod.DELETE,
            new HttpEntity<>(null), ApiResponse.class);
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
        var saved = http.exchange(url("/" + created.id() + "/draft"), HttpMethod.PUT,
            new HttpEntity<>(body), ApiResponse.class).getBody();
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
            HttpMethod.DELETE, new HttpEntity<>(null), ApiResponse.class);
        assertThat(deleted.getBody().code()).isZero();
        assertThat(SERVICES.portfolioJdbc().queryForObject(
            "SELECT COUNT(*) FROM research_portfolio_draft_member WHERE portfolio_id=?", Integer.class, created.id())).isZero();
        assertThat(get(copiedView.id()).memberCount()).isEqualTo(2);
    }

    /** 相同内容无副作用，十进制尾零等价；并发编辑仍由原组合版本保护。 */
    @Test
    void avoidsDuplicateDraftWritesAndSerializesEdits() throws Exception {
        PortfolioView portfolio = create("opt-draft", List.of(), null);
        List<Map<String, String>> members = List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "50"));
        assertThat(saveDraft(portfolio.id(), 1, members).code()).isZero();
        List<String> ids = SERVICES.portfolioJdbc().queryForList("SELECT id FROM research_portfolio_draft_member WHERE portfolio_id=?", String.class, portfolio.id());
        assertThat(saveDraft(portfolio.id(), 2, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "50.000000000000"))).code()).isZero();
        assertThat(get(portfolio.id()).version()).isEqualTo(2);
        assertThat(SERVICES.portfolioJdbc().queryForList("SELECT id FROM research_portfolio_draft_member WHERE portfolio_id=?", String.class, portfolio.id())).isEqualTo(ids);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Map<String, String>> changed = List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "60"));
            List<Future<Integer>> responses = pool.invokeAll(List.of(() -> saveDraft(portfolio.id(), 2, changed).code(), () -> saveDraft(portfolio.id(), 2, changed).code()));
            assertThat(List.of(responses.get(0).get(), responses.get(1).get())).containsExactlyInAnyOrder(0, 40902);
        } finally { pool.shutdownNow(); }
        assertThat(get(portfolio.id()).version()).isEqualTo(3);
        assertThat(saveDraft(portfolio.id(), 3, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "60.0"))).code()).isZero();
        assertThat(get(portfolio.id()).version()).isEqualTo(3);
    }

    /** 指数可保存不完整草稿，但提交前校验不能把缺口当作现金。 */
    @Test
    void indexDraftRequiresOneHundredPercentBeforeSubmission() {
        PortfolioView created = create("g2-index", List.of(MarketAssetType.INDEX), null);
        Map<String, Object> body = Map.of("version", 1, "members", List.of(
            Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", 70)));
        var saved = http.exchange(url("/" + created.id() + "/draft"), HttpMethod.PUT,
            new HttpEntity<>(body), ApiResponse.class);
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
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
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
            assertThat(List.of(first.get(15, TimeUnit.SECONDS).code(),
                second.get(15, TimeUnit.SECONDS).code())).containsExactlyInAnyOrder(0, 40902);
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
            BigDecimal.class, created.id())).isEqualByComparingTo("0.50123456789012");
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
            var deleted = http.exchange(url("/" + created.id() + "?version=2"), HttpMethod.DELETE,
                new HttpEntity<>(null), ApiResponse.class);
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
        assertThat(first.firstEffectiveDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(first.pending()).hasSize(1);
        assertThat(first.pending().get(0).cashWeightPercent()).isEqualTo("50.000000000000");
        assertThat(first.pending().get(0).members()).hasSize(2);
        assertThat(first.pending().get(0).effectiveAt()).isEqualTo(Instant.parse("2026-12-17T01:15:00Z"));
        String old = first.pending().get(0).id();
        assertThat(postConfiguration(portfolio.id(), 2).code()).isEqualTo(40902); // 重复请求没有第二份历史
        assertThat(get(portfolio.id()).status()).isEqualTo("PUBLISHED");
        assertThat(get(portfolio.id()).capabilities().canDelete()).isFalse();
        assertThat(postConfiguration(portfolio.id(), 3).code()).isEqualTo(40903);
        assertThat(state(portfolio.id()).historyTotal()).isEqualTo(1);
        assertThat(cancelConfiguration(portfolio.id(), old, 3).code()).isZero();
        // 无需保存新草稿，撤销后允许相同内容再次提交；来源版本仍是组合修订号。
        var second = configuration(postConfiguration(portfolio.id(), 4));
        assertThat(second.history()).hasSize(2);
        assertThat(second.history().get(1).status()).isEqualTo("CANCELLED");
        var cancelled = configuration(cancelConfiguration(portfolio.id(), second.pending().get(0).id(), 5));
        assertThat(cancelled.pending()).isEmpty();
        assertThat(cancelled.effective()).isNull();
        assertThat(cancelled.initialNetValue()).isNull();
        assertThat(get(portfolio.id()).status()).isEqualTo("DRAFT");
        assertThat(cancelConfiguration(portfolio.id(), old, 6).code()).isEqualTo(40903);
        assertThat(saveDraft(portfolio.id(), 6, List.of()).code()).isZero();
        assertThat(get(portfolio.id()).calculationProperty()).isEqualTo("TRADABLE");
        assertThat(get(portfolio.id()).fixedAssetType()).isEqualTo("STOCK");
        ApiResponse<?> filtered = http.getForObject(url("?assetType=STOCK&pageNo=1&pageSize=10"), ApiResponse.class);
        assertThat(((Map<?, ?>) filtered.data()).get("total").toString()).isEqualTo("1");
        var categoryChange = http.exchange(url("/" + portfolio.id()), HttpMethod.PUT,
            new HttpEntity<>(new PortfolioSaveRequest(portfolio.code(), "changed", null,
                List.of(MarketAssetType.INDEX), null, 7L, "CUSTOM", "INDEPENDENT")), ApiResponse.class);
        assertThat(categoryChange.getBody().code()).isEqualTo(40001);
        var copied = http.postForObject(url("/" + portfolio.id() + "/copy"),
            Map.of("code", "G3-NEW-DRAFT", "name", "复制为新草稿", "version", 7), ApiResponse.class);
        assertThat(copied.code()).isZero();
        PortfolioView copy = objectMapper.convertValue(copied.data(), PortfolioView.class);
        assertThat(copy.fixedAssetType()).isNull();
        assertThat(copy.status()).isEqualTo("DRAFT");
        assertThat(state(copy.id()).historyTotal()).isZero();
        assertThat(saveDraft(portfolio.id(), 7, List.of(Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "100"))).code()).isEqualTo(40001);
        var delete = http.exchange(url("/" + portfolio.id() + "?version=7"), HttpMethod.DELETE,
            new HttpEntity<>(null), ApiResponse.class);
        assertThat(delete.getBody().code()).isEqualTo(40903);
        assertThat(saveDraft(portfolio.id(), 7, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "80"))).code()).isZero();
        var effective = configuration(postConfiguration(portfolio.id(), 8));
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        var state = state(portfolio.id());
        assertThat(state.effective().id()).isEqualTo(effective.pending().get(0).id());
        assertThat(cancelConfiguration(portfolio.id(), state.effective().id(), 9).code()).isEqualTo(40903);
        assertThat(saveDraft(portfolio.id(), 9, List.of(Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", "30"))).code()).isZero();
        var next = configuration(postConfiguration(portfolio.id(), 10));
        assertThat(next.pending().get(0).effectiveDate()).isEqualTo(LocalDate.of(2026, 12, 18));
        assertThat(next.effective().members().get(0).assetCode()).isEqualTo("600000.SH");
        assertThat(next.effective().members().get(0).weightPercent()).isEqualTo("80.000000000000");
        assertThat(next.effective().validUntilExclusive()).isEqualTo(LocalDate.of(2026, 12, 18));
        // 原历史查询不读取最新主数据；归档仅消费日历，不伪造净值。
        SERVICES.analyticsJdbc().update("DELETE FROM md_market_asset_stock");
        assertThat(state(portfolio.id()).history()).hasSize(4);
        assertThat(http.postForObject(url("/" + portfolio.id() + "/archive"), Map.of("version", 11), ApiResponse.class).code()).isZero();
        var archived = state(portfolio.id());
        assertThat(archived.pending()).isEmpty();
        assertThat(archived.effective()).isNull();
        assertThat(archived.valuationCutoffDate()).isEqualTo(LocalDate.of(2026, 12, 17));
        assertThat(archived.archivedAt()).isEqualTo(TIME.get());
        assertThat(postConfiguration(portfolio.id(), 12).code()).isEqualTo(40903);
        assertThat(get(portfolio.id()).netValue()).isNull();
    }

    /** 已生效配置不阻止再次使用相同草稿；待生效守卫不依赖内容或保存次数。 */
    @Test
    void allowsIdenticalRebalanceAfterEffectiveWithoutDraftSave() {
        PortfolioView portfolio = create("opt-identical", List.of(MarketAssetType.STOCK), null);
        assertThat(saveDraft(portfolio.id(), 1, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "50"))).code()).isZero();
        PortfolioConfigurationStateView first = configuration(postConfiguration(portfolio.id(), 2));
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        PortfolioConfigurationStateView second = configuration(postConfiguration(portfolio.id(), 3));
        assertThat(second.version()).isEqualTo(4);
        assertThat(second.effective().id()).isEqualTo(first.pending().get(0).id());
        assertThat(second.pending()).hasSize(1);
        assertThat(second.pending().get(0).sourceVersion()).isEqualTo(3);
        assertThat(second.pending().get(0).members()).isEqualTo(first.pending().get(0).members());
        assertThat(postConfiguration(portfolio.id(), 4).code()).isEqualTo(40903);
        assertThat(state(portfolio.id()).historyTotal()).isEqualTo(2);
    }

    /** 真实日历非交易日/覆盖不足/未发布、指数总量与生效日存续拒绝。 */
    @Test
    void usesPublishedCalendarAndRejectsIncompleteOrInvalidInputs() {
        PortfolioView portfolio = create("g3-calendar", List.of(MarketAssetType.INDEX), null);
        assertThat(saveDraft(portfolio.id(), 1, List.of(Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "70"))).code()).isZero();
        assertThat(postConfiguration(portfolio.id(), 2).code()).isEqualTo(40001);
        assertThat(saveDraft(portfolio.id(), 2, List.of(Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "100"))).code()).isZero();
        TIME.set(Instant.parse("2026-12-19T03:00:00Z"));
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
        assertThat(valid.pending().get(0).effectiveDate()).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(valid.pending().get(0).cashWeightPercent()).isNull();
        TIME.set(Instant.parse("2028-02-01T01:00:00Z"));
        assertThat(postConfiguration(portfolio.id(), 4).code()).isEqualTo(50301);
    }

    /** 行锁+version保护真实并发；待生效拦截及成员写故障全部回滚。 */
    @Test
    void serializesConcurrentSubmissionsAndRollsBackReplacements() throws Exception {
        PortfolioView portfolio = create("g3-race", List.of(MarketAssetType.STOCK), null);
        assertThat(saveDraft(portfolio.id(), 1, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "100"))).code()).isZero();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            var responses = pool.invokeAll(List.of(() -> postConfiguration(portfolio.id(), 2).code(),
                () -> postConfiguration(portfolio.id(), 2).code()));
            assertThat(List.of(responses.get(0).get(), responses.get(1).get())).containsExactlyInAnyOrder(0, 40902);
        } finally { pool.shutdownNow(); }
        var first = state(portfolio.id());
        JdbcTemplate database = SERVICES.portfolioJdbc();
        assertThat(database.queryForObject("SELECT COUNT(*) FROM research_portfolio_configuration WHERE active_slot IS NOT NULL", Integer.class)).isEqualTo(1);
        assertThat(postConfiguration(portfolio.id(), 3).code()).isEqualTo(40903);
        assertThat(cancelConfiguration(portfolio.id(), first.pending().get(0).id(), 3).code()).isZero();
        database.execute("CREATE TRIGGER p03_fail_insert BEFORE INSERT ON research_portfolio_configuration_member FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='P03 controlled failure'");
        try {
            assertThat(postConfiguration(portfolio.id(), 4).code()).isNotZero();
            assertThat(state(portfolio.id()).historyTotal()).isEqualTo(1);
            assertThat(state(portfolio.id()).pending()).isEmpty();
            assertThat(get(portfolio.id()).version()).isEqualTo(4);
        } finally { database.execute("DROP TRIGGER p03_fail_insert"); }
        var replacement = configuration(postConfiguration(portfolio.id(), 4));
        assertThat(replacement.historyTotal()).isEqualTo(2);
        assertThat(cancelConfiguration(portfolio.id(), first.pending().get(0).id(), 5).code()).isEqualTo(40903);
        // 数据库唯一键独立于应用守卫，拒绝另一个同日占位。
        assertThat(Assertions.catchThrowable(() -> database.update("INSERT INTO research_portfolio_configuration(id,portfolio_id,source_version,asset_type,submitted_at,effective_date,effective_at,state,active_slot) SELECT 'duplicate-slot',portfolio_id,source_version,asset_type,submitted_at,effective_date,effective_at,state,active_slot FROM research_portfolio_configuration WHERE id=?", replacement.pending().get(0).id()))).isNotNull();
    }

    /** 并发撤销/提交仍只承认一次版本；归档写入失败不会留下已取消的配置。 */
    @Test
    void protectsCancelSubmitRaceAndArchiveAtomicity() throws Exception {
        PortfolioView portfolio = create("g3-cancel-race", List.of(MarketAssetType.STOCK), null);
        assertThat(saveDraft(portfolio.id(), 1, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "0"))).code()).isZero();
        var first = configuration(postConfiguration(portfolio.id(), 2));
        String originalId = first.pending().get(0).id();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            var responses = pool.invokeAll(List.of(() -> cancelConfiguration(portfolio.id(), originalId, 3).code(),
                () -> postConfiguration(portfolio.id(), 3).code()));
            assertThat(responses.get(0).get()).isEqualTo(0);
            assertThat(responses.get(1).get()).isIn(40902, 40903);
        } finally { pool.shutdownNow(); }
        var after = state(portfolio.id());
        assertThat(after.version()).isEqualTo(4);
        assertThat(after.pending()).hasSizeLessThanOrEqualTo(1);
        assertThat(after.history().stream().filter(item -> item.id().equals(originalId)).findFirst().orElseThrow().status())
            .isEqualTo("CANCELLED");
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

    private PortfolioConfigurationStateView configuration(ApiResponse<?> response) {
        assertThat(response.code()).as(String.valueOf(response)).isZero();
        return objectMapper.convertValue(response.data(), PortfolioConfigurationStateView.class);
    }

    private PortfolioConfigurationStateView state(String id) {
        return configuration(http.getForObject(url("/" + id + "/configurations"), ApiResponse.class));
    }

    private ApiResponse<?> saveDraft(String id, long version, List<? extends Map<String, ?>> members) {
        return http.exchange(url("/" + id + "/draft"), HttpMethod.PUT,
            new HttpEntity<>(Map.of("version", version, "members", members)),
            ApiResponse.class).getBody();
    }

    private PortfolioView get(String id) {
        ApiResponse response = http.getForObject(url("/" + id), ApiResponse.class);
        return objectMapper.convertValue(response.data(), PortfolioView.class);
    }

    /** G1真实原配置/估值→Python统计；修改当前草稿/身份/行情不改变历史。 */
    @Test
    void p05OriginalStructureUsesFrozenFactsWithoutHAndQueryWrites() throws Exception {
        String id = publishedForValuation("p05-original", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=10.302 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=20.301 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-18'");
        calculate(id, "2026-12-18");
        Map<String, List<Map<String, Object>>> before = p05Facts();
        long calls = SERVICES.providerCalls();
        JsonNode result = p05Structure(id, "2026-12-18", "2026-12-17", "2026-12-18", "TOTAL");
        assertThat(result.path("source").asText()).isEqualTo("INDEPENDENT");
        assertThat(result.at("/rules/countDenominator").asInt()).isEqualTo(2);
        assertThat(result.at("/cash/configuredWeight").asText()).isEqualTo("0.300000000000000000");
        assertThat(result.at("/concentration/topWeight/value").asText()).isEqualTo("0.705336358546718920");
        assertThat(result.at("/correlation/pairs/0/sampleCount").asInt()).isEqualTo(2);
        assertThat(result.at("/correlation/pairs/0/coefficient/value").asText()).isEqualTo("1.000000000000000000");
        assertThat(result.at("/distributions/industry/0/label").asText()).isEqualTo("UNKNOWN");
        assertThat(result.at("/distributions/market/0/label").asText()).isEqualTo("SSE");
        assertThat(result.path("snapshotId").asText()).isEqualTo(valuations(id).latest().id());
        assertThat(p05Facts()).isEqualTo(before);
        assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();

        assertThat(saveDraft(id, get(id).version(), List.of(
            Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", "100"))).code()).isZero();
        SERVICES.analyticsJdbc().update("UPDATE md_market_asset_stock SET asset_name='当前名称已变'");
        SERVICES.marketJdbc().update("DELETE FROM price_stock");
        Map<String, List<Map<String, Object>>> changedCurrent = p05Facts();
        assertThat(p05Structure(id, "2026-12-18", "2026-12-17", "2026-12-18", "TOTAL")).isEqualTo(result);
        assertThat(p05Facts()).isEqualTo(changedCurrent);
        assertThat(SERVICES.providerCalls()).isEqualTo(calls);
    }

    /** P-03的UTC生效时点必须按上海09:15比较，待生效配置不能成为历史。 */
    @Test
    void p05RejectsPendingDatesSourcesAndInvalidRanges() {
        String id = publishedForValuation("p05-cutover", "20");
        String query = "/structure?asOfDate=2026-12-17&fromDate=2026-12-17&toDate=2026-12-17";
        assertThat(http.getForObject(url("/" + id + query), ApiResponse.class).code()).isEqualTo(40903);
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        JsonNode effective = p05Structure(id, "2026-12-17", "2026-12-17", "2026-12-17", "TOTAL");
        assertThat(effective.path("snapshotId").isNull()).isTrue();
        assertThat(effective.at("/members/0/currentWeight/value").isNull()).isTrue();
        assertThat(http.getForObject(url("/ACCOUNT:example" + query), ApiResponse.class).code()).isEqualTo(40001);
        assertThat(http.getForObject(url("/" + id + query + "&weightBasis=OTHER"), ApiResponse.class).code()).isEqualTo(40001);
        assertThat(http.getForObject(url("/" + id + "/structure?asOfDate=2026-12-17&fromDate=2025-01-01&toDate=2026-12-17"), ApiResponse.class).code()).isEqualTo(40001);
        assertThat(http.getForObject(url("/" + id + "/structure?asOfDate=2026-12-18&fromDate=2026-12-17&toDate=2026-12-18"), ApiResponse.class).code()).isEqualTo(40001);
    }

    /** 缺同日快照/日历不冒用最近值；相关性披露缺日/零方差与样本数。 */
    @Test
    void p05MissingSnapshotsCalendarAndSingleSamplesRemainExplicit() {
        String id = publishedForValuation("p05-missing", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        calculate(id, "2026-12-18");
        JsonNode missing = p05Structure(id, "2026-12-22", "2026-12-17", "2026-12-22", "TOTAL");
        assertThat(missing.path("snapshotId").isNull()).isTrue();
        assertThat(missing.at("/members/0/currentWeight/status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(missing.at("/correlation/missingSnapshotDates/0").asText()).isEqualTo("2026-12-22");
        assertThat(missing.at("/correlation/pairs/0/excludedDates/0").asText()).isEqualTo("2026-12-22");
        assertThat(missing.at("/correlation/pairs/0/coefficient/reason").asText()).contains("方差为零");
        JsonNode single = p05Structure(id, "2026-12-18", "2026-12-18", "2026-12-18", "SECURITIES");
        assertThat(single.at("/correlation/pairs/0/sampleCount").asInt()).isEqualTo(1);
        assertThat(single.at("/correlation/pairs/0/coefficient/value").isNull()).isTrue();
        SERVICES.analyticsJdbc().update("DELETE FROM md_market_trade_cal WHERE cal_date='2026-12-18'");
        JsonNode noCalendar = p05Structure(id, "2026-12-18", "2026-12-17", "2026-12-18", "TOTAL");
        assertThat(noCalendar.at("/correlation/status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(noCalendar.at("/correlation/reason").asText()).contains("日历");
        assertThat(noCalendar.path("snapshotId").asText()).isEqualTo(valuations(id).latest().id());
    }

    /** 全现金与零权重的数量语义、指数单成员拒绝相关性均经真实HTTP计算。 */
    @Test
    void p05CashZeroWeightsAndIndexAreIndependent() {
        String zero = publishedForValuation("p05-zero", "0");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        calculate(zero, "2026-12-17");
        JsonNode zeroResult = p05Structure(zero, "2026-12-17", "2026-12-17", "2026-12-17", "TOTAL");
        assertThat(zeroResult.at("/rules/countDenominator").asInt()).isEqualTo(2);
        assertThat(zeroResult.at("/cash/configuredWeight").asText()).isEqualTo("0.500000000000000000");
        assertThat(zeroResult.at("/concentration/rankedMembers/1/currentWeight/value").asText()).isEqualTo("0.000000000000000000");
        TIME.set(Instant.parse("2026-12-17T01:14:00Z"));
        PortfolioView cash = create("p05-cash", List.of(MarketAssetType.STOCK), null);
        assertThat(saveDraft(cash.id(), 1, List.of()).code()).isZero();
        assertThat(http.postForObject(url("/" + cash.id() + "/configurations"), Map.of("version", 1), ApiResponse.class).code()).isZero();
        PortfolioView index = create("p05-index", List.of(MarketAssetType.INDEX), null);
        assertThat(saveDraft(index.id(), 1, List.of(Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "100"))).code()).isZero();
        assertThat(http.postForObject(url("/" + index.id() + "/configurations"), Map.of("version", 2), ApiResponse.class).code()).isZero();
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        calculate(cash.id(), "2026-12-17");
        calculate(index.id(), "2026-12-17");
        JsonNode allCash = p05Structure(cash.id(), "2026-12-17", "2026-12-17", "2026-12-17", "SECURITIES");
        assertThat(allCash.at("/rules/countDenominator").asInt()).isZero();
        assertThat(allCash.at("/cash/currentWeight/value").asText()).isEqualTo("1.000000000000000000");
        assertThat(allCash.at("/concentration/status").asText()).isEqualTo("UNAVAILABLE");
        JsonNode indexResult = p05Structure(index.id(), "2026-12-17", "2026-12-17", "2026-12-17", "TOTAL");
        assertThat(indexResult.at("/distributions/assetType/0/label").asText()).isEqualTo("INDEX");
        assertThat(indexResult.at("/correlation/status").asText()).isEqualTo("UNAVAILABLE");
    }

    /** 显式修订保留旧原件，分析引用新有效修订且不混入失效后继。 */
    @Test
    void p05RevisionUsesCurrentOriginalIdsAndDisclosesInvalidatedSuccessors() {
        String id = publishedForValuation("p05-revision", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        calculate(id, "2026-12-18");
        PortfolioValuationStateView old = valuations(id);
        String first = old.history().records().get(1).id();
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=10.2 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=10.2 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        ApiResponse<?> revised = http.postForObject(url("/" + id + "/valuations"),
            Map.of("throughDate", "2026-12-17", "revisesSnapshotId", first, "reason", "P05原引用回归"), ApiResponse.class);
        assertThat(revised.code()).isZero();
        Map<String, List<Map<String, Object>>> before = p05Facts();
        JsonNode result = p05Structure(id, "2026-12-18", "2026-12-17", "2026-12-18", "TOTAL");
        assertThat(result.path("snapshotId").isNull()).isTrue();
        assertThat(result.at("/correlation/snapshots").size()).isEqualTo(1);
        assertThat(result.at("/correlation/snapshots/0/revision").asInt()).isEqualTo(2);
        assertThat(result.at("/correlation/snapshots/0/snapshotId").asText()).isNotEqualTo(first);
        assertThat(result.at("/correlation/missingSnapshotDates/0").asText()).isEqualTo("2026-12-18");
        assertThat(result.at("/correlation/pairs/0/sampleCount").asInt()).isEqualTo(1);
        assertThat(p05Facts()).isEqualTo(before);
        assertThat(http.getForObject(url("/" + id + "/valuations/" + first), ApiResponse.class).code()).isZero();
        calculate(id, "2026-12-18");
        JsonNode restored = p05Structure(id, "2026-12-18", "2026-12-17", "2026-12-18", "TOTAL");
        assertThat(restored.path("snapshotRevision").asInt()).isEqualTo(2);
        assertThat(restored.at("/correlation/pairs/0/sampleCount").asInt()).isEqualTo(2);
    }

    /** 真实Vue→Gateway→P/H→FastAPI，原件整页重载及双账户汇总不写H。 */
    @Test
    void h08AnalysisAndSummaryThroughGatewayBrowserAndOriginalReload() throws Exception {
        String accountId = snapshotPendingAccount("h08-browser");
        String second = hCreate("h08-cash", "200.00", null).id();
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        closeDaily(accountId, snapshotRequest("h08-browser-close", "2026-12-17"));
        closeDaily(second, snapshotRequest("h08-cash-close", "2026-12-17"));
        AccountReturnView original = accountReturns.calculate(accountId, returnRequest("h08-browser-return", "2026-12-17", "2026-12-17"));
        Map<String, List<Map<String, Object>>> before = h08Facts();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        assertThat(gatewayJar).exists();
        int gatewayPort = SERVICES.freePort();
        Path gatewayLog = SERVICES.directory.resolve("h08-gateway.log");
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-jar", gatewayJar.toString(), "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
            "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + port);
        Process gateway = builder.redirectErrorStream(true).redirectOutput(gatewayLog.toFile()).start();
        try {
            boolean ready = false;
            for (int attempt = 0; attempt < 200 && gateway.isAlive(); attempt++) {
                try {
                    ResponseEntity<String> response = http.getForEntity(
                        "http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class);
                    if (response.getStatusCodeValue() == 200) {
                        ready = true;
                        break;
                    }
                } catch (ResourceAccessException waiting) {
                    // 独立Gateway尚未监听回环端口，等待其健康检查就绪。
                }
                Thread.sleep(100);
            }
            assertThat(ready).as(Files.readString(gatewayLog)).isTrue();
            Map<String, Object> spec = new HashMap<>(Map.of("id", "ACCOUNT:" + accountId,
                "accountId", accountId, "returnId", original.id(), "accountAnalysis", true,
                "accountCodes", List.of("H08-BROWSER", "H08-CASH"), "summaryTotal", "1201.00"));
            verifyBrowserSnapshot(gatewayPort, spec, 0);
            assertThat(h08Facts()).isEqualTo(before);
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_portfolio_performance", Integer.class)).isEqualTo(1);
        } finally {
            gateway.destroy();
            if (!gateway.waitFor(10, TimeUnit.SECONDS)) {
                gateway.destroyForcibly().waitFor();
            }
        }
    }

    /** 真实详情Vue→Gateway→P→FastAPI，重载/失败保留及SQL无写入。 */
    @Test
    void p06PerformanceThroughGatewayBrowserAndOriginalReload() throws Exception {
        String id = publishedForValuation("p06-browser", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=10.302 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=20.301 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-18'");
        calculate(id, "2026-12-18");
        Map<String, List<Map<String, Object>>> before = p05Facts();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        assertThat(gatewayJar).exists();
        int gatewayPort = SERVICES.freePort();
        Path gatewayLog = SERVICES.directory.resolve("p06-gateway.log");
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-jar", gatewayJar.toString(), "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
            "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + port);
        Process gateway = builder.redirectErrorStream(true).redirectOutput(gatewayLog.toFile()).start();
        try {
            boolean ready = false;
            for (int attempt = 0; attempt < 200 && gateway.isAlive(); attempt++) {
                try {
                    ResponseEntity<String> response = http.getForEntity(
                        "http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class);
                    if (response.getStatusCodeValue() == 200) {
                        ready = true;
                        break;
                    }
                } catch (ResourceAccessException waiting) {
                    // 独立Gateway尚未监听回环端口，等待其健康检查就绪。
                }
                Thread.sleep(100);
            }
            assertThat(ready).as(Files.readString(gatewayLog)).isTrue();
            Map<String, Object> spec = browserSpec(id, "2026-12-18", "1.018110000000000000", "2026-12-18", 0);
            spec.put("performance", true);
            spec.put("expectedSnapshotId", valuations(id).latest().id());
            verifyBrowserSnapshot(gatewayPort, spec, 2);
            assertThat(p05Facts()).isEqualTo(before);
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_portfolio_performance", Integer.class)).isEqualTo(1);
        } finally {
            gateway.destroy();
            if (!gateway.waitFor(10, TimeUnit.SECONDS)) {
                gateway.destroyForcibly().waitFor();
            }
        }
    }

    /** 真实详情Vue→Gateway→P→FastAPI，重载/失败保留及SQL无写入。 */
    @Test
    void p05StructureThroughGatewayBrowserAndReloadHasNoWrites() throws Exception {
        String id = publishedForValuation("p05-browser", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=10.302 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=20.301 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-18'");
        calculate(id, "2026-12-18");
        Map<String, List<Map<String, Object>>> before = p05Facts();
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        assertThat(gatewayJar).exists();
        int gatewayPort = SERVICES.freePort();
        Path gatewayLog = SERVICES.directory.resolve("p05-gateway.log");
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-jar", gatewayJar.toString(), "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
            "--logging.level.root=ERROR");
        builder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + port);
        Process gateway = builder.redirectErrorStream(true).redirectOutput(gatewayLog.toFile()).start();
        try {
            boolean ready = false;
            for (int attempt = 0; attempt < 200 && gateway.isAlive(); attempt++) {
                try {
                    ResponseEntity<String> response = http.getForEntity(
                        "http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class);
                    if (response.getStatusCodeValue() == 200) {
                        ready = true;
                        break;
                    }
                } catch (ResourceAccessException waiting) {
                    // 独立Gateway尚未监听回环端口，等待其健康检查就绪。
                }
                Thread.sleep(100);
            }
            assertThat(ready).as(Files.readString(gatewayLog)).isTrue();
            Map<String, Object> spec = browserSpec(id, "2026-12-18", "1.018110000000000000", "2026-12-18", 0);
            spec.put("structure", true);
            spec.put("expectedSnapshotId", valuations(id).latest().id());
            verifyBrowserSnapshot(gatewayPort, spec, 2);
            assertThat(p05Facts()).isEqualTo(before);
        } finally {
            gateway.destroy();
            if (!gateway.waitFor(10, TimeUnit.SECONDS)) {
                gateway.destroyForcibly().waitFor();
            }
        }
    }

    /** 正式P配置→估值→Python表现，原记录/重试/只读/历史不随当前数据改写。 */
    @Test
    void p06OriginalPerformanceAndSavedHistoryRemainImmutable() throws Exception {
        String id = publishedForValuation("p06-original", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=10.302 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=20.301 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-18'");
        calculate(id, "2026-12-18");
        Map<String, List<Map<String, Object>>> before = p05Facts();
        long calls = SERVICES.providerCalls();
        JsonNode result = p06Performance(id, "2026-12-17", "2026-12-18", "");
        assertThat(result.at("/weighted/metrics/intervalReturn/value").asText()).isEqualTo("0.018110000000000000");
        assertThat(result.at("/equal/metrics/intervalReturn/value").asText()).isEqualTo("0.022612500000000000");
        assertThat(result.at("/contributions/sum/value").asText()).isEqualTo("0.018110000000000000");
        assertThat(result.at("/contributions/difference/value").asText()).isEqualTo("0.000000000000000000");
        assertThat(result.at("/benchmark/status").asText()).isEqualTo("NOT_CONFIGURED");
        Map<String, Object> request = Map.of("fromDate", "2026-12-17", "toDate", "2026-12-18", "eventId", "p06-save");
        ApiResponse<?> saved = http.postForObject(url("/" + id + "/performance"), request, ApiResponse.class);
        assertThat(saved.code()).as(saved.message()).isZero();
        JsonNode original = objectMapper.valueToTree(saved.data());
        String report = original.path("id").asText();
        assertThat(original.path("result")).isEqualTo(result);
        assertThat(objectMapper.<JsonNode>valueToTree(http.postForObject(url("/" + id + "/performance"), request, ApiResponse.class).data())).isEqualTo(original);
        assertThat(p05Facts()).isEqualTo(before);
        assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
        assertThat(saveDraft(id, get(id).version(), List.of(Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", "100"))).code()).isZero();
        SERVICES.marketJdbc().update("DELETE FROM price_stock");
        SERVICES.analyticsJdbc().update("UPDATE md_market_asset_stock SET asset_name='当前已变化'");
        assertThat(p06Performance(id, "2026-12-17", "2026-12-18", "")).isEqualTo(result);
        SERVICES.analyticsJdbc().update("DELETE FROM md_market_trade_cal");
        Files.writeString(SERVICES.directory.resolve("p-performance-fail"), "offline-original-read");
        ApiResponse<?> reloaded;
        try {
            reloaded = http.getForObject(url("/" + id + "/performance/results/" + report), ApiResponse.class);
        } finally {
            Files.delete(SERVICES.directory.resolve("p-performance-fail"));
        }
        assertThat(reloaded.code()).isZero();
        assertThat(objectMapper.<JsonNode>valueToTree(reloaded.data())).isEqualTo(original);
        assertThat(SERVICES.providerCalls()).isEqualTo(calls);
        assertThat(http.getForObject(url("/other/performance/results/" + report), ApiResponse.class).code()).isEqualTo(40401);
        assertThat(http.postForObject(url("/" + id + "/performance"), Map.of("fromDate", "2026-12-18", "toDate", "2026-12-18", "eventId", "p06-save"), ApiResponse.class).code()).isEqualTo(40901);
        ApiResponse<?> history = http.getForObject(url("/" + id + "/performance/results"), ApiResponse.class);
        assertThat(objectMapper.<JsonNode>valueToTree(history.data()).path("total").asInt()).isEqualTo(1);
    }

    /** 基准可信口径、共同日期及原结果冻结，未知/缺行情不补值。 */
    @Test
    void p06BenchmarkBasisAndSavedEvidenceAreSeparateFromCurrentMarket() {
        PortfolioView portfolio = create("p06-benchmark", List.of(MarketAssetType.STOCK),
            new PortfolioSaveRequest.Benchmark(MarketAssetType.INDEX, "000300.SH"));
        String id = portfolio.id();
        assertThat(saveDraft(id, 1, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "100"))).code()).isZero();
        assertThat(postConfiguration(id, 2).code()).isZero();
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        calculate(id, "2026-12-18");
        SERVICES.marketJdbc().update("INSERT INTO price_index(full_symbol,trade_date,close,previous_close) VALUES ('000300.SH','2026-12-18',1050,1020)");
        assertThat(p06Performance(id, "2026-12-17", "2026-12-18", "").at("/benchmark/status").asText()).isEqualTo("BASIS_UNKNOWN");
        enableReturnBenchmarkBasis();
        JsonNode result = p06Performance(id, "2026-12-17", "2026-12-18", "");
        assertThat(result.at("/benchmark/status").asText()).isEqualTo("AVAILABLE");
        assertThat(result.at("/benchmark/commonDates").size()).isEqualTo(2);
        assertThat(result.at("/benchmark/points/0/portfolioNav").asText()).isEqualTo("1.010000000000000000");
        assertThat(result.at("/benchmark/points/0/benchmarkNav").asText()).isEqualTo("1.020000000000000000");
        assertThat(result.at("/benchmark/benchmarkReturn").asText()).isEqualTo("0.050000000000000000");
        ApiResponse<?> response = http.postForObject(url("/" + id + "/performance"),
            Map.of("fromDate", "2026-12-17", "toDate", "2026-12-18", "eventId", "base-original"), ApiResponse.class);
        assertThat(response.code()).as(response.message()).isZero();
        JsonNode report = objectMapper.valueToTree(response.data());
        assertThat(report.at("/result/benchmark/evidence").size()).isEqualTo(3);
        SERVICES.marketJdbc().update("DELETE FROM price_index WHERE trade_date='2026-12-18'");
        assertThat(p06Performance(id, "2026-12-17", "2026-12-18", "").at("/benchmark/status").asText()).isEqualTo("UNAVAILABLE");
        ApiResponse<?> old = http.getForObject(url("/" + id + "/performance/results/" + report.path("id").asText()), ApiResponse.class);
        assertThat(objectMapper.<JsonNode>valueToTree(old.data())).isEqualTo(report);
    }

    /** 新修订不覆盖旧链；指定旧末端原ID仍还原其全部原引用。 */
    @Test
    void p06RevisionAndInvalidSuccessorsUseExplicitOriginalChains() {
        String id = publishedForValuation("p06-revision", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        calculate(id, "2026-12-18");
        PortfolioValuationStateView old = valuations(id);
        String oldLast = old.latest().id();
        JsonNode original = p06Performance(id, "2026-12-17", "2026-12-18", "");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=10.2 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=10.2 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        assertThat(http.postForObject(url("/" + id + "/valuations"), Map.of("throughDate", "2026-12-17",
            "revisesSnapshotId", old.history().records().get(1).id(), "reason", "P06修订"), ApiResponse.class).code()).isZero();
        JsonNode missing = p06Performance(id, "2026-12-17", "2026-12-18", "");
        assertThat(missing.at("/weighted/status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(missing.at("/rules/missingDates/0").asText()).isEqualTo("2026-12-18");
        JsonNode oldChain = p06Performance(id, "2026-12-17", "2026-12-18", "&endSnapshotId=" + oldLast);
        assertThat(oldChain.at("/weighted/metrics")).isEqualTo(original.at("/weighted/metrics"));
        assertThat(oldChain.at("/points/1/snapshotId").asText()).isEqualTo(oldLast);
        assertThat(oldChain.at("/points/1/current").asBoolean()).isFalse();
        calculate(id, "2026-12-18");
        assertThat(p06Performance(id, "2026-12-17", "2026-12-18", "").at("/points/1/revision").asInt()).isEqualTo(2);
    }

    /** 分红价值转移后按正常收益贡献，旧公司行为原链仍可读。 */
    @Test
    void p06DividendOriginalContributionsDoNotDoubleCount() throws Exception {
        appliesDividendsAndExplicitlyRevisesDependentHistory();
        String id = SERVICES.portfolioJdbc().queryForObject("SELECT id FROM research_portfolio WHERE code='G4-DIVIDEND'", String.class);
        String old = SERVICES.portfolioJdbc().queryForObject("SELECT id FROM research_portfolio_snapshot WHERE portfolio_id=? AND trade_date='2026-12-22' AND revision=1", String.class, id);
        JsonNode result = p06Performance(id, "2026-12-17", "2026-12-22", "&endSnapshotId=" + old);
        assertThat(result.at("/contributions/sum/value").asText()).isEqualTo("0.012000000000000000");
        assertThat(result.at("/contributions/difference/value").asText()).isEqualTo("0.000000000000000000");
        assertThat(result.at("/contributions/cashContribution").asText()).isEqualTo("0.000000000000000000");
    }

    /** 送股/转增仅反映原归一价值，不二次引入权益收益。 */
    @Test
    void p06BonusAndCapitalizationOriginalValuesReconcile() throws Exception {
        processesCombinedCashBonusAndDuplicateImplementationRows();
        String id = SERVICES.portfolioJdbc().queryForObject("SELECT id FROM research_portfolio WHERE code='G4-BONUS'", String.class);
        JsonNode result = p06Performance(id, "2026-12-17", "2026-12-18", "");
        assertThat(result.at("/contributions/sum/value").asText()).isEqualTo("0.150000000000000000");
        assertThat(result.at("/contributions/difference/value").asText()).isEqualTo("0.000000000000000000");
    }

    /** 退出/恢复/全现金属于原配置链，贡献保留退出成员而等权不补零。 */
    @Test
    void p06MemberExitsAndCashPeriodsRemainSeparate() throws Exception {
        valuesHistoricalMemberIntervalsIncludingCashOnlyDays();
        String id = SERVICES.portfolioJdbc().queryForObject("SELECT id FROM research_portfolio WHERE code='G4-MEMBER-INTERVALS'", String.class);
        JsonNode result = p06Performance(id, "2026-12-17", "2026-12-22", "");
        assertThat(result.at("/weighted/metrics/intervalReturn/value").asText()).isEqualTo("0.106600000000000000");
        assertThat(result.at("/equal/status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(result.at("/contributions/members").size()).isEqualTo(2);
        assertThat(result.at("/contributions/difference/value").asText()).isEqualTo("0.000000000000000000");
    }

    /** 输入限额、未发布/缺日历/错来源和异常计算均不伪造成功净值。 */
    @Test
    void p06BoundsMissingDependenciesAndFailureDoNotCreateReports() throws Exception {
        PortfolioView draft = create("p06-unpublished", List.of(MarketAssetType.STOCK), null);
        JsonNode empty = p06Performance(draft.id(), "2026-12-17", "2026-12-17", "");
        assertThat(empty.at("/weighted/status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(empty.path("points").isEmpty()).isTrue();
        assertThat(http.getForObject(url("/" + draft.id() + "/performance?fromDate=2000-01-01&toDate=2026-12-17"), ApiResponse.class).code()).isEqualTo(40001);
        assertThat(http.getForObject(url("/ACCOUNT:missing/performance?fromDate=2026-12-17&toDate=2026-12-17"), ApiResponse.class).code()).isEqualTo(40001);
        String id = publishedForValuation("p06-failure", "0");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        calculate(id, "2026-12-18");
        Map<String, List<Map<String, Object>>> before = p05Facts();
        Files.writeString(SERVICES.directory.resolve("p-performance-fail"), "fail");
        try {
            ApiResponse<?> failed = http.postForObject(url("/" + id + "/performance"),
                Map.of("fromDate", "2026-12-17", "toDate", "2026-12-18", "eventId", "failed"), ApiResponse.class);
            assertThat(failed.code()).isEqualTo(50303);
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_portfolio_performance", Integer.class)).isZero();
            assertThat(p05Facts()).isEqualTo(before);
        } finally {
            Files.delete(SERVICES.directory.resolve("p-performance-fail"));
        }
        SERVICES.analyticsJdbc().update("DELETE FROM md_market_trade_cal WHERE cal_date='2026-12-18'");
        assertThat(p06Performance(id, "2026-12-17", "2026-12-18", "").at("/weighted/status").asText()).isEqualTo("UNAVAILABLE");
    }

    /** 同一事件并发重试只生成一个原结果，主档锁不改变原P事实。 */
    @Test
    void p06ConcurrentRetriesSaveOneOriginalReport() throws Exception {
        String id = publishedForValuation("p06-concurrent", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        calculate(id, "2026-12-18");
        Map<String, List<Map<String, Object>>> before = p05Facts();
        Map<String, Object> request = Map.of("fromDate", "2026-12-17", "toDate", "2026-12-18", "eventId", "concurrent-original");
        CompletableFuture<ApiResponse<?>> first = CompletableFuture.supplyAsync(
            () -> http.postForObject(url("/" + id + "/performance"), request, ApiResponse.class));
        CompletableFuture<ApiResponse<?>> second = CompletableFuture.supplyAsync(
            () -> http.postForObject(url("/" + id + "/performance"), request, ApiResponse.class));
        ApiResponse<?> a = first.get(30, TimeUnit.SECONDS);
        ApiResponse<?> b = second.get(30, TimeUnit.SECONDS);
        assertThat(a.code()).as(a.message()).isZero();
        assertThat(b.code()).as(b.message()).isZero();
        assertThat(objectMapper.<JsonNode>valueToTree(a.data()))
            .isEqualTo(objectMapper.<JsonNode>valueToTree(b.data()));
        assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_portfolio_performance", Integer.class)).isEqualTo(1);
        assertThat(p05Facts()).isEqualTo(before);
    }

    /** P-04合法高净值的收益舍入可传播；P分析不得把原件拒绝为50303。 */
    @Test
    void p06LargeOriginalNavUsesRoundingBoundAcrossRealHttp() throws Exception {
        String id = publishedForValuation("rev013-large-nav", "50");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=0.75 WHERE trade_date='2026-12-16'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=3000,pre_close=0.75 WHERE trade_date='2026-12-17'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=4000,pre_close=3000 WHERE trade_date='2026-12-18'");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        assertThat(calculate(id, "2026-12-18").calculatedDays()).isEqualTo(2);
        Map<String, List<Map<String, Object>>> before = p05Facts();
        JsonNode result = p06Performance(id, "2026-12-17", "2026-12-18", "");
        assertThat(result.at("/weighted/status").asText()).isEqualTo("AVAILABLE");
        assertThat(result.at("/equal/status").asText()).isEqualTo("AVAILABLE");
        assertThat(result.at("/points/1/equalNav").asText()).isEqualTo("5333.333333333333333333");
        assertThat(p05Facts()).isEqualTo(before);
    }

    /** 所有表现查询经正式Java HTTP/Feign/FastAPI，原数值不经double。 */
    private JsonNode p06Performance(String id, String from, String to, String extra) {
        ApiResponse<?> response = http.getForObject(url("/" + id + "/performance?fromDate=" + from + "&toDate=" + to + extra), ApiResponse.class);
        assertThat(response.code()).as(response.message()).isZero();
        return objectMapper.valueToTree(response.data());
    }

    /** 原P关键表完整行用于证明GET不修改配置、估值或执行诊断。 */
    private Map<String, List<Map<String, Object>>> p05Facts() {
        Map<String, List<Map<String, Object>>> facts = new LinkedHashMap<>();
        for (String table : List.of("research_portfolio", "research_portfolio_draft_member",
                "research_portfolio_configuration", "research_portfolio_configuration_member",
                "research_portfolio_snapshot", "research_portfolio_valuation_attempt")) {
            facts.put(table, SERVICES.portfolioJdbc().queryForList("SELECT * FROM " + table + " ORDER BY id"));
        }
        return facts;
    }

    /** 所有统计调用走正式Java HTTP→Feign→FastAPI协议，JSON不经double转换。 */
    private JsonNode p05Structure(String id, String asOf, String from, String to, String basis) {
        ApiResponse<?> response = http.getForObject(url("/" + id + "/structure?asOfDate=" + asOf
            + "&fromDate=" + from + "&toDate=" + to + "&weightBasis=" + basis), ApiResponse.class);
        assertThat(response.code()).as(response.message()).isZero();
        return objectMapper.valueToTree(response.data());
    }

    /** 真实P→M/A→Python→MySQL链验证正式算例、自然漂移、幂等和原读。 */
    @Test
    void calculatesOrderedOriginalSnapshotsAndReusesSuccessfulFacts() throws Exception {
        String id = publishedForValuation("g4-original", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        PortfolioValuationRunView run = calculate(id, "2026-12-18");
        assertThat(run.calculatedDays()).isEqualTo(2);
        assertThat(run.complete()).isTrue();
        PortfolioValuationStateView state = valuations(id);
        assertThat(state.history().total()).isEqualTo(2);
        assertThat(state.latest().result().get("netValue")).isEqualTo("1.012055000000000000");
        assertThat(state.history().records().get(1).result().get("netValue")).isEqualTo("1.006000000000000000");
        assertThat(get(id).netValue()).isEqualByComparingTo("1.012055");
        assertThat(get(id).latestNavDate()).isEqualTo(LocalDate.parse("2026-12-18"));
        long calls = SERVICES.providerCalls();
        assertThat(calculate(id, "2026-12-18").calculatedDays()).isZero();
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=1 WHERE trade_date='2026-12-18'");
        PortfolioValuationStateView original = valuations(id);
        assertThat(original.latest().result()).isEqualTo(state.latest().result());
        ApiResponse<?> read = http.getForObject(url("/" + id + "/valuations/" + state.latest().id()), ApiResponse.class);
        assertThat(read.code()).isZero();
        assertThat(SERVICES.providerCalls()).isEqualTo(calls);
        assertThat(state.latest().result().toString()).doesNotContain("schemaName", "tableName", "physicalColumns");
    }

    /** 缺行情停止在已成功前序；停牌仅解释，不生成0收益，补齐后续接。 */
    @Test
    void diagnosesMissingInputsAndResumesWithoutPartialDay() {
        String id = publishedForValuation("g4-missing", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        SERVICES.marketJdbc().update("DELETE FROM price_stock WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        PortfolioValuationRunView partial = calculate(id, "2026-12-18");
        assertThat(partial.calculatedDays()).isEqualTo(1);
        assertThat(partial.complete()).isFalse();
        assertThat(partial.diagnostic()).contains("600000.SH", "2026-12-18", "expected one close row");
        assertThat(valuations(id).history().total()).isEqualTo(1);
        assertThat(valuations(id).lastAttempt().complete()).isFalse();
        SERVICES.marketJdbc().update("INSERT INTO price_stock VALUES ('600000.SH','2026-12-18',10.201,10.1)");
        assertThat(calculate(id, "2026-12-18").calculatedDays()).isEqualTo(1);
        assertThat(valuations(id).latest().result().get("netValue")).isEqualTo("1.012055000000000000");
        // 重复自然键与零权重成员行情缺失同样拒绝，不缩小等权样本。
        String zero = publishedForValuationAtStart("g4-zero", "0");
        SERVICES.marketJdbc().update("DELETE FROM price_stock WHERE full_symbol='000001.SZ' AND trade_date='2026-12-17'");
        ApiResponse<?> missingZero = http.postForObject(url("/" + zero + "/valuations"), Map.of("throughDate", "2026-12-17"), ApiResponse.class);
        assertThat(missingZero.code()).isEqualTo(50303);
        assertThat(valuations(zero).latest()).isNull();
        assertThat(valuations(zero).lastAttempt().diagnostic()).contains("000001.SZ");
    }

    /** 显式来源更正保留原分红/后继，重算链引用新前序。 */
    @Test
    void appliesDividendsAndExplicitlyRevisesDependentHistory() throws Exception {
        String id = publishedForValuation("g4-dividend", "30");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=10 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-17'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=9.18,pre_close=9 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=20.2,pre_close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-18'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=9.18,pre_close=9.18 WHERE full_symbol='600000.SH' AND trade_date='2026-12-22'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=20.2,pre_close=20.2 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-22'");
        String event = "[{\"ts_code\":\"600000.SH\",\"end_date\":\"20251231\",\"ex_date\":\"20261218\",\"div_proc\":\"实施\",\"cash_div_tax\":\"1\",\"stk_div\":\"0\",\"imp_ann_date\":\"20261215\"}]";
        Files.writeString(SERVICES.directory.resolve("events.json"), event);
        assertThat(calculate(id, "2026-12-22").calculatedDays()).isEqualTo(3);
        PortfolioValuationStateView before = valuations(id);
        assertThat(before.latest().result().get("netValue")).isEqualTo("1.012000000000000000");
        PortfolioSnapshotView old18 = before.history().records().get(1);
        assertThat(old18.result().get("cashValue")).isEqualTo("0.250000000000000000");
        Files.writeString(SERVICES.directory.resolve("events.json"), event.replace("\"cash_div_tax\":\"1\"", "\"cash_div_tax\":\"0.5\""));
        SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=9.5 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        ApiResponse<?> revision = http.postForObject(url("/" + id + "/valuations"),
            Map.of("throughDate", "2026-12-18", "revisesSnapshotId", old18.id(), "reason", "来源现金分红更正"), ApiResponse.class);
        assertThat(revision.code()).isZero();
        PortfolioValuationStateView after = valuations(id);
        assertThat(after.latest().tradeDate()).isEqualTo(LocalDate.parse("2026-12-18"));
        assertThat(after.latest().result().get("netValue")).isEqualTo("0.987000000000000000");
        assertThat(after.latest().revisesSnapshotId()).isEqualTo(old18.id());
        assertThat(after.history().records()).filteredOn(row -> row.id().equals(old18.id())).allSatisfy(row -> {
            assertThat(row.valid()).isFalse();
            assertThat(row.result()).isEqualTo(old18.result());
        });
        assertThat(calculate(id, "2026-12-22").calculatedDays()).isEqualTo(1);
        assertThat(valuations(id).latest().previousSnapshotId()).isEqualTo(after.latest().id());
        ApiResponse<?> stale = http.postForObject(url("/" + id + "/valuations"),
            Map.of("throughDate", "2026-12-18", "revisesSnapshotId", old18.id(), "reason", "重复旧修订"), ApiResponse.class);
        assertThat(stale.code()).isEqualTo(40904);
    }

    /** 新修订插入失败必须恢复所有有效指针，数据库不留下半条更正链。 */
    @Test
    void rollsBackRevisionInvalidationWhenSnapshotInsertFails() {
        String id = publishedForValuation("g4-rollback", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        calculate(id, "2026-12-18");
        PortfolioSnapshotView old = valuations(id).history().records().get(1);
        JdbcTemplate p = SERVICES.portfolioJdbc();
        p.execute("CREATE TRIGGER p04_fail_snapshot BEFORE INSERT ON research_portfolio_snapshot FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture snapshot rejection'");
        try {
            ApiResponse<?> failed = http.postForObject(url("/" + id + "/valuations"),
                Map.of("throughDate", "2026-12-17", "revisesSnapshotId", old.id(), "reason", "回滚验证"), ApiResponse.class);
            assertThat(failed.code()).isEqualTo(50303);
            assertThat(valuations(id).history().records()).hasSize(2).allSatisfy(row -> assertThat(row.valid()).isTrue());
            assertThat(valuations(id).latest().tradeDate()).isEqualTo(LocalDate.parse("2026-12-18"));
        } finally {
            p.execute("DROP TRIGGER p04_fail_snapshot");
        }
    }

    /** 两个真实HTTP写入竞争同主档锁，日唯一键及原前序保证不重复收益。 */
    @Test
    void serializesConcurrentValuationRequests() throws Exception {
        String id = publishedForValuation("g4-concurrent", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<PortfolioValuationRunView> first = pool.submit(() -> calculate(id, "2026-12-18"));
            Future<PortfolioValuationRunView> second = pool.submit(() -> calculate(id, "2026-12-18"));
            assertThat(first.get().calculatedDays() + second.get().calculatedDays()).isEqualTo(2);
            assertThat(valuations(id).history().total()).isEqualTo(2);
            assertThat(valuations(id).latest().result().get("netValue")).isEqualTo("1.012055000000000000");
        } finally {
            pool.shutdownNow();
        }
    }

    /** 归档截止日仍完成估值，后续不新增；指数仅用自身行情。 */
    @Test
    void completesArchiveCutoffAndValuesIndexWithoutCorporateActions() throws Exception {
        String id = publishedForValuation("g4-archive", "20");
        TIME.set(Instant.parse("2026-12-18T02:00:00Z"));
        ApiResponse<?> archived = http.postForObject(url("/" + id + "/archive"), Map.of("version", get(id).version()), ApiResponse.class);
        assertThat(archived.code()).isZero();
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        assertThat(calculate(id, "2026-12-22").calculatedDays()).isEqualTo(2);
        assertThat(valuations(id).latest().tradeDate()).isEqualTo(LocalDate.parse("2026-12-18"));
        assertThat(calculate(id, "2026-12-22").calculatedDays()).isZero();
        TIME.set(Instant.parse("2026-12-17T01:14:00Z"));
        PortfolioView index = create("g4-index", List.of(MarketAssetType.INDEX), null);
        assertThat(saveDraft(index.id(), 1, List.of(Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "100"))).code()).isZero();
        assertThat(http.postForObject(url("/" + index.id() + "/configurations"), Map.of("version", 2), ApiResponse.class).code()).isZero();
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        long calls = SERVICES.providerCalls();
        assertThat(calculate(index.id(), "2026-12-17").calculatedDays()).isEqualTo(1);
        assertThat(valuations(index.id()).latest().result().get("netValue")).isEqualTo("1.020000000000000000");
        assertThat(SERVICES.providerCalls()).isEqualTo(calls);
    }

    /** 完整调仓为全现金后无成员收益不适用；恢复时延续原净值和等权基准。 */
    @Test
    void valuesHistoricalMemberIntervalsIncludingCashOnlyDays() throws Exception {
        String id = publishedForValuation("g4-member-intervals", "20");
        TIME.set(Instant.parse("2026-12-17T02:00:00Z"));
        assertThat(saveDraft(id, 3, List.of()).code()).isZero();
        assertThat(http.postForObject(url("/" + id + "/configurations"), Map.of("version", 4), ApiResponse.class).code()).isZero();
        TIME.set(Instant.parse("2026-12-18T02:00:00Z"));
        assertThat(saveDraft(id, 5, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "100"))).code()).isZero();
        assertThat(http.postForObject(url("/" + id + "/configurations"), Map.of("version", 6), ApiResponse.class).code()).isZero();
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11.2211 WHERE full_symbol='600000.SH' AND trade_date='2026-12-22'");
        assertThat(calculate(id, "2026-12-22").calculatedDays()).isEqualTo(3);
        PortfolioValuationStateView state = valuations(id);
        Map<String, Object> cashDay = state.history().records().get(1).result();
        assertThat(cashDay.get("netValue")).isEqualTo("1.006000000000000000");
        assertThat(cashDay.get("cashWeight")).isEqualTo("1.000000000000000000");
        assertThat(cashDay.get("equalObservation")).isEqualTo(false);
        assertThat(cashDay.get("equalReturn")).isNull();
        assertThat((List<?>) cashDay.get("members")).isEmpty();
        assertThat(state.latest().result().get("netValue")).isEqualTo("1.106600000000000000");
        assertThat(state.latest().result().get("equalNetValue")).isEqualTo("1.108250000000000000");
        assertThat((List<?>) state.history().records().get(2).result().get("members")).hasSize(2);

        TIME.set(Instant.parse("2026-12-17T01:14:00Z"));
        PortfolioView unknown = create("g4-empty-unknown", List.of(), null);
        assertThat(http.postForObject(url("/" + unknown.id() + "/configurations"), Map.of("version", 1), ApiResponse.class).code()).isEqualTo(40001);
        PortfolioView known = create("g4-empty-stock", List.of(MarketAssetType.STOCK), null);
        assertThat(http.postForObject(url("/" + known.id() + "/configurations"), Map.of("version", 1), ApiResponse.class).code()).isZero();
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        long calls = SERVICES.providerCalls();
        assertThat(calculate(known.id(), "2026-12-17").calculatedDays()).isEqualTo(1);
        assertThat(valuations(known.id()).latest().result().get("netValue")).isEqualTo("1.000000000000000000");
        assertThat(SERVICES.providerCalls()).isEqualTo(calls);
    }

    /** 送股/转增总比例与分红同时发生，原事件重复不重复入账。 */
    @Test
    void processesCombinedCashBonusAndDuplicateImplementationRows() throws Exception {
        String id = publishedForValuation("g4-bonus", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=13 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=8,pre_close=8 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=20 WHERE full_symbol='000001.SZ' AND trade_date IN ('2026-12-17','2026-12-18')");
        SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-18'");
        String event = "{\"ts_code\":\"600000.SH\",\"end_date\":\"20251231\",\"ex_date\":\"20261218\",\"div_proc\":\"实施\",\"cash_div_tax\":\"1\",\"stk_div\":\"0.5\",\"stk_bo_rate\":\"0.2\",\"stk_co_rate\":\"0.3\",\"imp_ann_date\":\"20261215\"}";
        Files.writeString(SERVICES.directory.resolve("events.json"), "[" + event + "," + event + "]");
        calculate(id, "2026-12-18");
        PortfolioValuationStateView state = valuations(id);
        assertThat(state.history().records().get(1).result().get("netValue")).isEqualTo("1.150000000000000000");
        assertThat(state.latest().result().get("netValue")).isEqualTo("1.150000000000000000");
        assertThat(state.latest().result().get("cashValue")).isEqualTo("0.350000000000000000");
        assertThat(calculate(id, "2026-12-18").calculatedDays()).isZero();
    }

    /** 不接收未来/未收盘日期；缺日历或重复行情不留下成功快照。 */
    @Test
    void refusesUnreadyCalendarDuplicateRowsAndUnclosedDates() {
        String id = publishedForValuation("g4-unready", "20");
        ApiResponse<?> unclosed = http.postForObject(url("/" + id + "/valuations"), Map.of("throughDate", "2026-12-17"), ApiResponse.class);
        assertThat(unclosed.code()).isEqualTo(40001);
        String closeBoundary = publishedForValuation("g4-close-boundary", "20");
        TIME.set(Instant.parse("2026-12-17T09:29:59.999Z"));
        assertThat(http.postForObject(url("/" + closeBoundary + "/valuations"),
            Map.of("throughDate", "2026-12-17"), ApiResponse.class).code()).isEqualTo(40001);
        TIME.set(Instant.parse("2026-12-17T09:30:00Z"));
        assertThat(calculate(closeBoundary, "2026-12-17").calculatedDays()).isEqualTo(1);
        assertThat(valuations(closeBoundary).latest().result().get("netValue")).isEqualTo("1.006000000000000000");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        SERVICES.analyticsJdbc().update("DELETE FROM md_market_trade_cal WHERE cal_date='2026-12-17'");
        ApiResponse<?> missingCalendar = http.postForObject(url("/" + id + "/valuations"), Map.of("throughDate", "2026-12-17"), ApiResponse.class);
        assertThat(missingCalendar.code()).isEqualTo(50301);
        assertThat(valuations(id).latest()).isNull();
        SERVICES.analyticsJdbc().update("INSERT INTO md_market_trade_cal(cal_date,is_open,pretrade_date) VALUES ('2026-12-17',1,'2026-12-16')");
        SERVICES.marketJdbc().update("INSERT INTO price_stock VALUES ('600000.SH','2026-12-17',10.1,10)");
        ApiResponse<?> duplicate = http.postForObject(url("/" + id + "/valuations"), Map.of("throughDate", "2026-12-17"), ApiResponse.class);
        assertThat(duplicate.code()).isEqualTo(50303);
        assertThat(valuations(id).history().total()).isZero();
        assertThat(valuations(id).lastAttempt().diagnostic()).contains("got 2");
    }

    /** 真实Chrome经正式Gateway调用本P服务，并从页面回看本次请求写入的同一原快照。 */
    @Test
    void calculatesAndReadsPersistedSnapshotThroughGatewayInRealBrowser() throws Exception {
        String id = publishedForValuation("int-browser-gateway", "20");
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));

        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        assertThat(gatewayJar).as("先执行 mvn -o -pl gateway-server -am -DskipTests package").exists();
        int gatewayPort = SERVICES.freePort();
        Path gatewayLog = SERVICES.directory.resolve("gateway-e2e.log");
        ProcessBuilder gatewayBuilder = new ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar", gatewayJar.toString(),
            "--server.address=127.0.0.1", "--server.port=" + gatewayPort, "--logging.level.root=ERROR");
        gatewayBuilder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + port);
        Process gateway = gatewayBuilder.redirectErrorStream(true).redirectOutput(gatewayLog.toFile()).start();
        try {
            boolean ready = false;
            for (int attempt = 0; attempt < 200 && gateway.isAlive(); attempt++) {
                try {
                    var response = http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class);
                    if (response.getStatusCodeValue() == 200) { ready = true; break; }
                } catch (ResourceAccessException ignored) { /* 等待独立Gateway绑定端口。 */ }
                Thread.sleep(100);
            }
            assertThat(ready).as(Files.readString(gatewayLog)).isTrue();
            Map<String, Object> first = browserSpec(id, "2026-12-17", "1.006000000000000000", "2026-12-17", 1);
            first.put("startEmpty", true);
            first.put("crud", true);
            verifyBrowserSnapshot(gatewayPort, first, 1);
            assertThat(SERVICES.portfolioJdbc().queryForObject(
                "SELECT COUNT(*) FROM research_portfolio WHERE code='INT-UI-CRUD'", Integer.class)).isZero();
            assertThat(SERVICES.portfolioJdbc().queryForObject(
                "SELECT status FROM research_portfolio WHERE code='INT-UI-COPY'", String.class)).isEqualTo("ARCHIVED");

            SERVICES.marketJdbc().update("DELETE FROM price_stock WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
            Map<String, Object> partial = browserSpec(id, "2026-12-18", "1.006000000000000000", "2026-12-17", null);
            partial.put("expectedText", List.of("expected one close row", "600000.SH"));
            verifyBrowserSnapshot(gatewayPort, partial, 1);
            SERVICES.marketJdbc().update("INSERT INTO price_stock VALUES ('600000.SH','2026-12-18',10.201,10.1)");
            verifyBrowserSnapshot(gatewayPort, browserSpec(id, "2026-12-18", "1.012055000000000000", "2026-12-18", 1), 2);
            verifyBrowserSnapshot(gatewayPort, browserSpec(id, "2026-12-18", "1.012055000000000000", "2026-12-18", 0), 2);

            // 零权重成员仍进入等权样本；INDEX只消费自身序列。
            String zero = publishedForValuationAtStart("int-browser-zero", "0");
            verifyBrowserSnapshot(gatewayPort, browserSpec(zero, "2026-12-17", "1.005000000000000000", "2026-12-17", 1), 1);
            assertThat(valuations(zero).latest().result().get("equalNetValue")).isEqualTo("1.007500000000000000");
            TIME.set(Instant.parse("2026-12-17T01:14:00Z"));
            PortfolioView index = create("int-browser-index", List.of(MarketAssetType.INDEX), null);
            assertThat(saveDraft(index.id(), 1, List.of(Map.of("assetType", "INDEX", "assetCode", "000300.SH", "weightPercent", "100"))).code()).isZero();
            assertThat(http.postForObject(url("/" + index.id() + "/configurations"), Map.of("version", 2), ApiResponse.class).code()).isZero();
            TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
            long indexCalls = SERVICES.providerCalls();
            verifyBrowserSnapshot(gatewayPort, browserSpec(index.id(), "2026-12-17", "1.020000000000000000", "2026-12-17", 1), 1);
            assertThat(SERVICES.providerCalls()).isEqualTo(indexCalls);

            // 完整调仓→全现金空档→恢复；原净值和历史等权线均连续。
            TIME.set(Instant.parse("2026-12-17T01:14:00Z"));
            String intervals = publishedForValuation("int-browser-intervals", "20");
            TIME.set(Instant.parse("2026-12-17T02:00:00Z"));
            assertThat(saveDraft(intervals, 3, List.of()).code()).isZero();
            assertThat(postConfiguration(intervals, 4).code()).isZero();
            TIME.set(Instant.parse("2026-12-18T02:00:00Z"));
            assertThat(saveDraft(intervals, 5, List.of(Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "100"))).code()).isZero();
            assertThat(postConfiguration(intervals, 6).code()).isZero();
            TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=11.2211 WHERE full_symbol='600000.SH' AND trade_date='2026-12-22'");
            verifyBrowserSnapshot(gatewayPort, browserSpec(intervals, "2026-12-18", "1.006000000000000000", "2026-12-18", 2), 2);
            assertThat(valuations(intervals).latest().result().get("equalObservation")).isEqualTo(false);
            assertThat(valuations(intervals).latest().result().get("cashWeight")).isEqualTo("1.000000000000000000");
            verifyBrowserSnapshot(gatewayPort, browserSpec(intervals, "2026-12-22", "1.106600000000000000", "2026-12-22", 1), 3);
            assertThat(valuations(intervals).latest().result().get("equalNetValue")).isEqualTo("1.108250000000000000");

            String archivedId = publishedForValuationAtStart("int-browser-archive", "20");
            TIME.set(Instant.parse("2026-12-18T02:00:00Z"));
            assertThat(http.postForObject(url("/" + archivedId + "/archive"), Map.of("version", get(archivedId).version()), ApiResponse.class).code()).isZero();
            TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
            Map<String, Object> archive = browserSpec(archivedId, "2026-12-22", "1.012055000000000000", "2026-12-18", 2);
            archive.put("expectedText", List.of("截止日组合净值 1.0121"));
            verifyBrowserSnapshot(gatewayPort, archive, 2);
            archive.put("expectedDays", 0);
            verifyBrowserSnapshot(gatewayPort, archive, 2);

            // 分红例与来源更正：原18日及后继22日保留，修订后再顺序补齐。
            String dividend = publishedForValuationAtStart("int-browser-dividend", "30");
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=10 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-17'");
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=9.18,pre_close=9 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=20.2,pre_close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-18'");
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=9.18,pre_close=9.18 WHERE full_symbol='600000.SH' AND trade_date='2026-12-22'");
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=20.2,pre_close=20.2 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-22'");
            String event = "[{\"ts_code\":\"600000.SH\",\"end_date\":\"20251231\",\"ex_date\":\"20261218\",\"div_proc\":\"实施\",\"cash_div_tax\":\"1\",\"stk_div\":\"0\",\"imp_ann_date\":\"20261215\"}]";
            Files.writeString(SERVICES.directory.resolve("events.json"), event);
            verifyBrowserSnapshot(gatewayPort, browserSpec(dividend, "2026-12-22", "1.012000000000000000", "2026-12-22", 3), 3);
            PortfolioSnapshotView old18 = valuations(dividend).history().records().get(1);
            assertThat(old18.result().get("cashValue")).isEqualTo("0.250000000000000000");
            Files.writeString(SERVICES.directory.resolve("events.json"), event.replace("\"cash_div_tax\":\"1\"", "\"cash_div_tax\":\"0.5\""));
            SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=9.5 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
            Map<String, Object> revision = browserSpec(dividend, "2026-12-18", "0.987000000000000000", "2026-12-18", 1);
            revision.put("revisionDate", "2026-12-18");
            verifyBrowserSnapshot(gatewayPort, revision, 4);
            assertThat(valuations(dividend).latest().revisesSnapshotId()).isEqualTo(old18.id());
            assertThat(valuations(dividend).history().records()).filteredOn(row -> row.id().equals(old18.id())).allSatisfy(row -> {
                assertThat(row.valid()).isFalse();
                assertThat(row.result()).isEqualTo(old18.result());
            });
            verifyBrowserSnapshot(gatewayPort, browserSpec(dividend, "2026-12-22", "0.987000000000000000", "2026-12-22", 1), 5);

            // stk_div合计0.3（送0.1+转0.2）重复来源行只计一次。
            String bonus = publishedForValuationAtStart("int-browser-bonus", "20");
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=13 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=10,pre_close=10 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=20 WHERE full_symbol='000001.SZ' AND trade_date IN ('2026-12-17','2026-12-18')");
            SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=20 WHERE full_symbol='000001.SZ' AND trade_date='2026-12-18'");
            String bonusEvent = "{\"ts_code\":\"600000.SH\",\"end_date\":\"20251231\",\"ex_date\":\"20261218\",\"div_proc\":\"实施\",\"cash_div_tax\":\"0\",\"stk_div\":\"0.3\",\"stk_bo_rate\":\"0.1\",\"stk_co_rate\":\"0.2\",\"imp_ann_date\":\"20261215\"}";
            Files.writeString(SERVICES.directory.resolve("events.json"), "[" + bonusEvent + "," + bonusEvent + "]");
            verifyBrowserSnapshot(gatewayPort, browserSpec(bonus, "2026-12-18", "1.150000000000000000", "2026-12-18", 2), 2);
            assertThat(valuations(bonus).latest().result().get("cashValue")).isEqualTo("0.300000000000000000");
        } finally {
            gateway.destroy();
            if (!gateway.waitFor(10, TimeUnit.SECONDS)) gateway.destroyForcibly().waitFor();
        }
    }

    /** 业务预期由JUnit给定，Chrome只使用正式页面/API，不替换核心模块。 */
    private Map<String, Object> browserSpec(String id, String throughDate, String nav, String date, Integer days) {
        Map<String, Object> spec = new LinkedHashMap<>();
        spec.put("id", id);
        spec.put("throughDate", throughDate);
        spec.put("expectedNav", nav);
        spec.put("expectedDate", date);
        if (days != null) spec.put("expectedDays", days);
        return spec;
    }

    /** 每次浏览器操作和整页重载显示的原ID/日期/净值，与同次隔离SQL逐一核对。 */
    private void verifyBrowserSnapshot(int gatewayPort, Map<String, Object> spec, int historyCount) throws Exception {
        if (!Boolean.TRUE.equals(spec.get("accountAnalysis")) && !Boolean.TRUE.equals(spec.get("performance"))
                && !Boolean.TRUE.equals(spec.get("structure")) && !Boolean.TRUE.equals(spec.get("readOnly"))
                && !spec.containsKey("revisionDate")) {
            ApiResponse<?> maintained = http.postForObject(url("/" + spec.get("id") + "/valuations"),
                    Map.of("throughDate", spec.get("throughDate")), ApiResponse.class);
            if (!spec.containsKey("expectedText")) {
                assertThat(maintained.code()).as(maintained.message()).isZero();
            }
        }
        Path browserResult = SERVICES.directory.resolve("browser-snapshot-id.txt");
        Path browserLog = SERVICES.directory.resolve("browser-gateway-e2e.log");
        Files.deleteIfExists(browserResult);
        ProcessBuilder builder = new ProcessBuilder("node", "--test", "tests/portfolio-gateway.browser.cjs")
            .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile())
            .redirectErrorStream(true).redirectOutput(browserLog.toFile());
        builder.environment().put("PORTFOLIO_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
        builder.environment().put("PORTFOLIO_E2E_SPEC", objectMapper.writeValueAsString(spec));
        builder.environment().put("PORTFOLIO_E2E_RESULT_FILE", browserResult.toString());
        Process browser = builder.start();
        try {
            assertThat(browser.waitFor(90, TimeUnit.SECONDS)).as("Chrome业务用例90秒内完成：" + spec).isTrue();
            assertThat(browser.exitValue()).as(spec + "\n" + Files.readString(browserLog)).isZero();
        } finally {
            if (browser.isAlive()) {
                browser.descendants().forEach(ProcessHandle::destroyForcibly);
                browser.destroyForcibly().waitFor();
            }
        }
        assertThat(browserResult).exists();
        String snapshotId = Files.readString(browserResult).trim();
        if (Boolean.TRUE.equals(spec.get("accountAnalysis"))) {
            assertThat(h08Get((String) spec.get("accountId"), snapshotId).path("result").isObject()).isTrue();
            return;
        }
        PortfolioValuationStateView persisted = valuations((String) spec.get("id"));
        assertThat(persisted.history().total()).isEqualTo(historyCount);
        assertThat(persisted.latest().id()).isEqualTo(snapshotId);
        assertThat(persisted.latest().tradeDate().toString()).isEqualTo(spec.get("expectedDate"));
        assertThat(persisted.latest().result().get("netValue")).isEqualTo(spec.get("expectedNav"));
        Map<String, Object> stored = SERVICES.portfolioJdbc().queryForMap(
            "SELECT id, trade_date, net_value, result_json FROM research_portfolio_snapshot WHERE id=?", snapshotId);
        assertThat(stored.get("trade_date").toString()).startsWith((String) spec.get("expectedDate"));
        assertThat((BigDecimal) stored.get("net_value")).isEqualByComparingTo((String) spec.get("expectedNav"));
        Map<?, ?> storedResult = objectMapper.readValue((String) stored.get("result_json"), Map.class);
        assertThat(storedResult.get("netValue")).isEqualTo(spec.get("expectedNav"));
        System.out.println("D1_BROWSER_SQL_PASS " + spec + " snapshot=" + snapshotId);
    }

    /** 首日配置经真实草稿/提交入口形成，不直接插配置表。 */
    private String publishedForValuation(String code, String secondWeight) {
        PortfolioView portfolio = create(code, List.of(MarketAssetType.STOCK), null);
        assertThat(saveDraft(portfolio.id(), 1, List.of(
            Map.of("assetType", "STOCK", "assetCode", "600000.SH", "weightPercent", "50"),
            Map.of("assetType", "STOCK", "assetCode", "000001.SZ", "weightPercent", secondWeight))).code()).isZero();
        assertThat(http.postForObject(url("/" + portfolio.id() + "/configurations"), Map.of("version", 2), ApiResponse.class).code()).isZero();
        return portfolio.id();
    }

    /** 在同一用例内创建另一首日组合后恢复实际补算时钟。 */
    private String publishedForValuationAtStart(String code, String secondWeight) {
        TIME.set(Instant.parse("2026-12-17T01:14:00Z"));
        String id = publishedForValuation(code, secondWeight);
        TIME.set(Instant.parse("2026-12-22T12:00:00Z"));
        return id;
    }

    /** 补算HTTP结果必须为业务成功，错误场景由调用方直接观察原响应。 */
    private PortfolioValuationRunView calculate(String id, String through) {
        ApiResponse<?> response = http.postForObject(url("/" + id + "/valuations"), Map.of("throughDate", through), ApiResponse.class);
        assertThat(response.code()).as(response.message()).isZero();
        return objectMapper.convertValue(response.data(), PortfolioValuationRunView.class);
    }

    /** 读取原状态用于断言查询不重算与修订保留。 */
    private PortfolioValuationStateView valuations(String id) {
        ApiResponse<?> response = http.getForObject(url("/" + id + "/valuations"), ApiResponse.class);
        assertThat(response.code()).isZero();
        return objectMapper.convertValue(response.data(), PortfolioValuationStateView.class);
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
        assertThat(index.calculationProperty()).isEqualTo("INDEX");
    }

    /** H账户资金测试通过实际生产Service及真实Feign，初始和流水均在隔离MySQL提交。 */
    @Autowired
    private AccountService accountService;

    /** H真实HTTP→Python份额→隔离SQL的1000+200-300及冻结释放已知预期。 */
    @Test
    void accountCashFlowsAreAtomicIdempotentAndReconciled() {
        AccountView initial = hCreate("h-cash", "1000.00", null);
        assertThat(initial.cash()).isEqualTo("1000.00");
        assertThat(initial.shares()).isEqualTo("1000.000000000000000000");
        assertThat(hCreate("h-cash", "1000.00", null)).isEqualTo(initial);
        AccountView deposited = accountService.cashFlow(initial.id(),
            hFlow("deposit", "DEPOSIT", "200.00"));
        assertThat(accountService.cashFlow(initial.id(), hFlow("deposit", "DEPOSIT", "200.00"))).isEqualTo(deposited);
        assertThatThrownBy(() -> accountService.cashFlow(initial.id(), hFlow("deposit", "DEPOSIT", "201.00")))
            .isInstanceOf(BusinessException.class);
        accountService.cashFlow(initial.id(), hFlow("withdraw", "WITHDRAW", "300.00"));
        AccountView reserved = accountService.reserve(initial.id(), "reserve", "order-1", "100.00");
        assertThat(reserved.cash()).isEqualTo("900.00");
        assertThat(reserved.available()).isEqualTo("800.00");
        assertThat(accountService.reserve(initial.id(), "reserve", "order-1", "100.00")).isEqualTo(reserved);
        assertThatThrownBy(() -> accountService.status(initial.id(),
            new AccountStatusRequest(reserved.version(), false)))
            .isInstanceOf(BusinessException.class);
        AccountView released = accountService.release(initial.id(), "release", "order-1");
        assertThat(accountService.release(initial.id(), "release", "order-1")).isEqualTo(released);
        assertThat(released.available()).isEqualTo("900.00");
        assertThat(released.shares()).isEqualTo("900.000000000000000000");
        assertThat(accountService.reconcile(initial.id()).consistent()).isTrue();
        assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT SUM(cash_delta) FROM research_account_event WHERE account_id=?",
            BigDecimal.class, initial.id())).isEqualByComparingTo("900.00");
        assertThat(accountService.ledger(initial.id(), 1, 2).total()).isEqualTo(5);
        assertThat(accountService.ledger(initial.id(), 1, 2).records()).hasSize(2);
    }

    /** 真实行锁保证并发超额出金最多合法请求成功。 */
    @Test
    void concurrentAccountWithdrawalsAndRepeatedEventsAreSafe() throws Exception {
        String id = hCreate("h-concurrent", "1000.00", null).id();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Boolean>> requests = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                int index = i;
                requests.add(pool.submit(() -> {
                    try {
                        accountService.cashFlow(id, hFlow("parallel-" + index, "WITHDRAW", "200.00"));
                        return true;
                    } catch (BusinessException rejected) {
                        return false;
                    }
                }));
            }
            int succeeded = 0;
            for (Future<Boolean> request : requests) {
                if (request.get()) {
                    succeeded++;
                }
            }
            assertThat(succeeded).isEqualTo(5);
            assertThat(accountService.get(id).cash()).isEqualTo("0.00");
            assertThat(accountService.get(id).shares()).isEqualTo("0.000000000000000000");
            assertThat(accountService.ledger(id, 1, 20).total()).isEqualTo(6);
            accountService.cashFlow(id, hFlow("reopen", "DEPOSIT", "50.00"));
            assertThat(accountService.get(id).segment()).isEqualTo(2);
            assertThat(accountService.reconcile(id).consistent()).isTrue();
            List<Future<AccountView>> duplicates = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                duplicates.add(pool.submit(() -> accountService.cashFlow(id, hFlow("same-event", "DEPOSIT", "1.00"))));
            }
            for (Future<AccountView> duplicate : duplicates) {
                assertThat(duplicate.get().cash()).isEqualTo("51.00");
            }
            assertThat(accountService.get(id).cash()).isEqualTo("51.00");
        } finally {
            pool.shutdownNow();
        }
    }

    /** 基准真实A查询切片、基础编辑清空、历史归属及HTTP越界拒绝。 */
    @Test
    void accountIdentityStatusBenchmarkAndHistoricalIsolation() {
        AccountView account = hCreate("h-index", "0.00", "000300.SH");
        assertThat(account.benchmark().targetName()).isEqualTo("沪深300");
        assertThat(http.postForObject(accountUrl(""), Map.of("eventId", "invalid-index", "code", "INVALID-INDEX",
            "name", "无效基准", "initialCash", "1.00", "benchmarkCode", "DOES-NOT-EXIST"), ApiResponse.class).code())
            .isEqualTo(40001);
        AccountView updated = accountService.update(account.id(),
            new AccountUpdateRequest(account.version(), "新名称", null, null));
        assertThat(updated.benchmark()).isNull();
        assertThat(accountService.get(account.id()).name()).isEqualTo("新名称");
        assertThatThrownBy(() -> accountService.update(account.id(),
            new AccountUpdateRequest(account.version(), "旧更新", null, null)))
            .isInstanceOf(BusinessException.class);
        accountService.status(account.id(), new AccountStatusRequest(updated.version(), false));
        assertThatThrownBy(() -> accountService.cashFlow(account.id(), hFlow("disabled-deposit", "DEPOSIT", "1.00")))
            .isInstanceOf(BusinessException.class);
        AccountService.HistoricalContext context =
            new AccountService.HistoricalContext("task-1", "attempt-1",
                OffsetDateTime.parse("2020-01-02T09:15:00+08:00"));
        AccountCreateRequest init =
            new AccountCreateRequest("history-init", "HISTORY", "历史", null, "1000.00", null);
        AccountView historical = accountService.initializeHistorical(context, init);
        assertThat(accountService.initializeHistorical(context, init)).isEqualTo(historical);
        assertThat(historical.managementMode()).isEqualTo("STRATEGY");
        assertThat(accountService.page(1, 20).records()).extracting("id").doesNotContain(historical.id());
        assertThat(accountService.historical(context, historical.id()).cash()).isEqualTo("1000.00");
        assertThatThrownBy(() -> accountService.historical(new AccountService.HistoricalContext(
            "task-1", "attempt-2", context.businessTime()), historical.id())).isInstanceOf(BusinessException.class);
        assertThat(http.getForObject(accountUrl("/" + historical.id()), ApiResponse.class).code()).isEqualTo(40401);
        assertThat(http.postForObject(accountUrl("/" + historical.id() + "/cash-flows"),
            hFlow("no-history-deposit", "DEPOSIT", "1.00"), ApiResponse.class).code()).isEqualTo(40401);
        assertThat(accountService.get(account.id()).status()).isEqualTo("DISABLED");
    }

    /** MySQL触发器在余额回写后故障，主档/流水/份额/预留必须一起回滚。 */
    @Test
    void accountDatabaseFailuresRollbackEveryFactAndCanRetry() {
        JdbcTemplate db = SERVICES.portfolioJdbc();
        db.execute("CREATE TRIGGER h_event_fail BEFORE INSERT ON research_account_event FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected ledger failure'");
        try {
            ApiResponse<?> failed = http.postForObject(accountUrl(""), Map.of("eventId", "rollback-create", "code", "ROLLBACK", "name", "失败", "initialCash", "1000.00"), ApiResponse.class);
            assertThat(failed.code()).isNotZero();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM research_account", Integer.class)).isZero();
        } finally {
            db.execute("DROP TRIGGER h_event_fail");
        }
        String id = hCreate("h-rollback", "1000.00", null).id();
        db.execute("CREATE TRIGGER h_event_fail BEFORE INSERT ON research_account_event FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected ledger failure'");
        try {
            assertThatThrownBy(() -> accountService.cashFlow(id, hFlow("rollback-flow", "DEPOSIT", "200.00")))
                .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> accountService.reserve(id, "rollback-reserve", "reservation", "100.00"))
                .isInstanceOf(DataAccessException.class);
            assertThat(accountService.get(id).cash()).isEqualTo("1000.00");
            assertThat(accountService.get(id).frozen()).isEqualTo("0.00");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM research_account_reservation", Integer.class)).isZero();
            assertThat(accountService.ledger(id, 1, 20).total()).isEqualTo(1);
        } finally {
            db.execute("DROP TRIGGER h_event_fail");
        }
        accountService.cashFlow(id, hFlow("rollback-flow", "DEPOSIT", "200.00"));
        assertThat(accountService.get(id).cash()).isEqualTo("1200.00");
        assertThat(accountService.reconcile(id).consistent()).isTrue();
    }

    /** 实际预留结算保持份额，不伪装外部出金；后续资金流须等真实证券估值。 */
    @Test
    void accountSettlementDoesNotRedeemSharesOrPermitCashValuationFallback() {
        String id = hCreate("h-settle", "1000.00", null).id();
        accountService.reserve(id, "reserve-1", "order-1", "100.00");
        AccountView settled = accountService.settle(id, "settle-1", "order-1", "80.00");
        assertThat(settled.cash()).isEqualTo("920.00");
        assertThat(settled.frozen()).isEqualTo("0.00");
        assertThat(settled.shares()).isEqualTo("1000.000000000000000000");
        assertThat(accountService.settle(id, "settle-1", "order-1", "80.00")).isEqualTo(settled);
        assertThatThrownBy(() -> accountService.release(id, "late-release", "order-1"))
            .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> accountService.cashFlow(id, hFlow("after-settle", "DEPOSIT", "10.00")))
            .isInstanceOf(BusinessException.class);
        assertThat(accountService.reconcile(id).consistent()).isTrue();
    }

    /** G2委托真实MySQL预留/取消及隔离HTTP查询。 */
    @Test
    void accountOrderPreviewSubmissionAndCancelUseActualCashReservation() {
        String id = hCreate("h-order", "1000.00", null).id();
        AccountOrderRequest request = hOrder(id, "order-event", "600000.SH", "BUY", "10", accountService.get(id).version());
        AccountOrderPreviewView preview = accountOrders.preview(id, request);
        assertThat(preview.effectiveDate()).isEqualTo("2026-12-17");
        assertThat(preview.referencePrice()).isEqualTo("10.000000000000000000");
        assertThat(preview.requiredCash()).isEqualTo("100.00");
        ExecutorService pool = Executors.newFixedThreadPool(4);
        AccountOrderView pending;
        try {
            List<Future<AccountOrderView>> submits = new ArrayList<>();
            for (int i = 0; i < 4; i++) submits.add(pool.submit(() -> accountOrders.submit(id, request)));
            pending = submits.get(0).get();
            for (var submit : submits) assertThat(submit.get()).isEqualTo(pending);
        } catch (Exception failure) {
            throw new AssertionError(failure);
        } finally {
            pool.shutdownNow();
        }
        assertThat(pending.status()).isEqualTo("PENDING");
        assertThat(accountService.get(id).frozen()).isEqualTo("100.00");
        assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=?",
            Integer.class, id)).isEqualTo(1);
        assertThatThrownBy(() -> accountOrders.submit(id,
            hOrder(id, "order-event", "600000.SH", "BUY", "11", accountService.get(id).version())))
            .isInstanceOf(BusinessException.class);
        assertThat(accountOrders.cancel(id, "order-event").status()).isEqualTo("CANCELLED");
        assertThat(accountService.get(id).frozen()).isEqualTo("0.00");
        assertThat(accountService.reconcile(id).consistent()).isTrue();
        assertThat(accountOrders.orders(id, 1, 20).records()).singleElement().extracting(AccountOrderView::status).isEqualTo("CANCELLED");
    }

    /** 09:15为包含端点；周末和发布日历休市日期均顺延到首个真实开市日。 */
    @Test
    void accountOrderWindowUsesCutoverEndpointAndPublishedHolidayCalendar() {
        String id = hCreate("h-window", "1000.00", null).id();
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        AccountOrderPreviewView atCutover = accountOrders.preview(id,
            hOrder(id, "cutover-next-day", "600000.SH", "BUY", "1", accountService.get(id).version()));
        assertThat(atCutover.effectiveDate()).isEqualTo("2026-12-18");
        TIME.set(Instant.parse("2026-12-19T02:00:00Z"));
        AccountOrderPreviewView weekend = accountOrders.preview(id,
            hOrder(id, "weekend-next-open", "600000.SH", "BUY", "1", accountService.get(id).version()));
        assertThat(weekend.effectiveDate()).isEqualTo("2026-12-22");
    }

    /** 预览确认绑定生效日/行情；09:15跨日后旧确认不得静默提交。 */
    @Test
    void accountOrderRejectsPreviewWhenEffectiveDateChanges() {
        String id = hCreate("h-preview-confirm", "1000.00", null).id();
        TIME.set(Instant.parse("2026-12-17T01:14:00Z"));
        long version = accountService.get(id).version();
        AccountOrderRequest request = hOrder(id, "preview-confirm", "600000.SH", "BUY", "1", version);
        AccountOrderPreviewView preview = accountOrders.preview(id, request);
        assertThat(preview.effectiveDate()).isEqualTo("2026-12-17");
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        AccountOrderRequest confirmed = new AccountOrderRequest("preview-confirm", "600000.SH", "BUY", "1", version,
            preview.fingerprint());
        assertThatThrownBy(() -> accountOrders.submit(id, confirmed))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("重新预览");
        assertThat(accountOrders.orders(id, 1, 20).total()).isZero();
    }

    /** 同一生效日先卖后买；尚未到账的卖出回款可以支撑买单实际预留与成交。 */
    @Test
    void accountSameDaySellFundsLaterBuyAfterCutover() {
        String id = hCreate("h-sell-buy", "100.00", null).id();
        AccountOrderView seed = accountOrders.submit(id,
            hOrder(id, "seed-position", "600000.SH", "BUY", "10", accountService.get(id).version()));
        assertThat(seed.effectiveDate()).isEqualTo("2026-12-17");
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        assertThat(accountService.get(id).cash()).isEqualTo("0.00");

        TIME.set(Instant.parse("2026-12-17T01:16:00Z"));
        AccountOrderView sell = accountOrders.submit(id,
            hOrder(id, "sell-before-buy", "600000.SH", "SELL", "10", accountService.get(id).version()));
        AccountOrderView buy = accountOrders.submit(id,
            hOrder(id, "buy-after-sell", "600000.SH", "BUY", "10", accountService.get(id).version()));
        assertThat(buy.reservedCash()).isEqualTo("0.00");
        TIME.set(Instant.parse("2026-12-18T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(2);
        assertThat(accountOrders.orders(id, 1, 20).records()).filteredOn(order ->
            List.of("sell-before-buy", "buy-after-sell").contains(order.eventId()))
            .extracting(AccountOrderView::status).containsOnly("FILLED");
        assertThat(accountService.get(id).cash()).isEqualTo("0.00");
        assertThat(accountOrders.positions(id, 1, 20).records()).singleElement()
            .extracting(AccountPositionView::quantity).isEqualTo("10.000000000000000000");
        assertThat(accountService.reconcile(id).consistent()).isTrue();
    }

    /** 自动同步已到期委托会推进版本；旧预览版本必须被拒，不能静默基于新账提交。 */
    @Test
    void accountOrderRejectsStaleVersionAfterSynchronizingDueOrders() {
        String id = hCreate("h-stale-version", "1000.00", null).id();
        accountOrders.submit(id, hOrder(id, "first-due", "600000.SH", "BUY", "1", accountService.get(id).version()));
        long previewVersion = accountService.get(id).version();
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        assertThatThrownBy(() -> accountOrders.submit(id,
            hOrder(id, "stale-second", "600000.SH", "BUY", "1", previewVersion)))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("账户已变化");
        assertThat(accountOrders.orders(id, 1, 20).records()).extracting(AccountOrderView::eventId)
            .containsExactly("first-due");
        // The rejected submit rolls its synchronization back; the ordinary retry completes it.
        assertThat(accountOrders.orders(id, 1, 20).records()).singleElement()
            .extracting(AccountOrderView::status).isEqualTo("PENDING");
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
    }

    /** 依赖失败保留委托和可见诊断，恢复后重试完成同一委托。 */
    @Test
    void accountDeferredOrderKeepsDiagnosticAndCanRetry() throws Exception {
        String id = hCreate("h-deferred", "1000.00", null).id();
        accountOrders.submit(id, hOrder(id, "deferred-order", "600000.SH", "BUY", "1", accountService.get(id).version()));
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        Path flag = SERVICES.directory.resolve("h-securities-fail");
        Files.createFile(flag);
        try {
            assertThat(accountOrders.processDueOrders()).isZero();
            AccountOrderView deferred = accountOrders.orders(id, 1, 20).records().get(0);
            assertThat(deferred.status()).isEqualTo("PENDING");
            assertThat(deferred.diagnostic()).isNotBlank();
        } finally {
            Files.deleteIfExists(flag);
        }
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        AccountOrderView retried = accountOrders.orders(id, 1, 20).records().get(0);
        assertThat(retried.status()).isEqualTo("FILLED");
        assertThat(retried.diagnostic()).isNull();
    }

    /** 无待处理委托但已有持仓时，公司行为/估值同步失败仍出现在账户并可恢复。 */
    @Test
    void accountSecuritiesFailureWithoutPendingOrderHasAccountDiagnostic() throws Exception {
        String id = hCreate("h-sync-diagnostic", "100.00", null).id();
        accountOrders.submit(id, hOrder(id, "diagnostic-seed", "600000.SH", "BUY", "10", accountService.get(id).version()));
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        assertThat(accountOrders.orders(id, 1, 20).records()).extracting(AccountOrderView::status).containsOnly("FILLED");
        TIME.set(Instant.parse("2026-12-18T01:15:00Z"));
        Path flag = SERVICES.directory.resolve("h-securities-fail");
        Files.createFile(flag);
        try {
            assertThat(accountOrders.processDueOrders()).isZero();
            assertThat(accountOrders.orders(id, 1, 20).records()).extracting(AccountOrderView::status).containsOnly("FILLED");
            assertThat(accountService.get(id).securitiesDiagnostic()).contains("参考价或估值数据暂不可用");
        } finally {
            Files.deleteIfExists(flag);
        }
        assertThat(accountOrders.processDueOrders()).isZero();
        assertThat(accountService.get(id).securitiesDiagnostic()).isNull();
        assertThat(accountOrders.positions(id, 1, 20).records()).singleElement()
            .extracting(AccountPositionView::quantity).isEqualTo("10.000000000000000000");
    }

    /** 非零费用贯穿Python HTTP、预留/结算、买入成本、卖出回款及已实现盈亏。 */
    @Test
    void accountNonzeroFeeFlowsThroughCashAndPositionLedger() {
        Object target = AopTestUtils.getTargetObject(accountOrders);
        ReflectionTestUtils.setField(target, "fee", new BigDecimal("1.00"));
        try {
            String id = hCreate("h-fee", "1000.00", null).id();
            AccountOrderView buy = accountOrders.submit(id,
                hOrder(id, "fee-buy", "600000.SH", "BUY", "10", accountService.get(id).version()));
            assertThat(buy.reservedCash()).isEqualTo("101.00");
            TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
            assertThat(accountOrders.processDueOrders()).isEqualTo(1);
            assertThat(accountService.get(id).cash()).isEqualTo("899.00");
            AccountPositionView afterBuy = accountOrders.positions(id, 1, 20).records().get(0);
            assertThat(afterBuy.averageCost()).isEqualTo("10.100000000000000000");

            TIME.set(Instant.parse("2026-12-17T01:16:00Z"));
            accountOrders.submit(id,
                hOrder(id, "fee-sell", "600000.SH", "SELL", "5", accountService.get(id).version()));
            TIME.set(Instant.parse("2026-12-18T01:15:00Z"));
            assertThat(accountOrders.processDueOrders()).isEqualTo(1);
            assertThat(accountService.get(id).cash()).isEqualTo("948.50");
            AccountPositionView afterSell = accountOrders.positions(id, 1, 20).records().get(0);
            assertThat(afterSell.averageCost()).isEqualTo("10.100000000000000000");
            assertThat(afterSell.realizedPnl()).isEqualTo("-1.00");
            assertThat(afterSell.fees()).isEqualTo("2.00");
            assertThat(accountService.reconcile(id).consistent()).isTrue();
        } finally {
            ReflectionTestUtils.setField(target, "fee", new BigDecimal("0.00"));
        }
    }

    /** 现金为零仍用持仓估值计算份额；缺少行情时资金和份额原事实保持不变。 */
    @Test
    void accountZeroCashUsesSecuritiesValueAndMissingPriceRejectsDeposit() {
        String id = hCreate("h-zero-cash", "100.00", null).id();
        accountOrders.submit(id, hOrder(id, "zero-cash-buy", "600000.SH", "BUY", "10", accountService.get(id).version()));
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        assertThat(accountService.get(id).cash()).isEqualTo("0.00");
        assertThat(accountService.get(id).shares()).isEqualTo("100.000000000000000000");

        TIME.set(Instant.parse("2026-12-18T00:00:00Z"));
        assertThat(accountService.cashFlow(id, hFlow("zero-cash-deposit", "DEPOSIT", "10.00")).shares())
            .isEqualTo("109.900990099009900990");
        var before = accountService.get(id);
        long ledgerCount = accountService.ledger(id, 1, 100).total();
        SERVICES.marketJdbc().update("DELETE FROM price_stock WHERE full_symbol=?", "600000.SH");
        try {
            assertThatThrownBy(() -> accountService.cashFlow(id, hFlow("missing-position-price", "DEPOSIT", "10.00")))
                .isInstanceOf(BusinessException.class);
            assertThat(accountService.get(id)).isEqualTo(before);
            assertThat(accountService.ledger(id, 1, 100).total()).isEqualTo(ledgerCount);
        } finally {
            SERVICES.marketJdbc().update("INSERT INTO price_stock VALUES ('600000.SH','2026-12-16',10,10),"
                + "('600000.SH','2026-12-17',10.1,10),('600000.SH','2026-12-18',10.201,10.1),"
                + "('600000.SH','2026-12-22',10.201,10.201)");
        }
    }

    /** Java→Python真实HTTP成交金额/移动成本与H行锁下的SQL持仓原账一致。 */
    @Test
    void accountTradeSettlementAndPositionsPersistOneAtomicResult() {
        String id = hCreate("h-trade", "1000.00", null).id();
        AccountOrderRequest request = hOrder(id, "trade-event", "600000.SH", "BUY", "10", accountService.get(id).version());
        AccountOrderView pending = accountOrders.submit(id, request);
        assertThat(pending.effectiveDate()).isEqualTo("2026-12-17");
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        assertThat(accountOrders.orders(id, 1, 20).records()).singleElement()
            .extracting(AccountOrderView::status).isEqualTo("FILLED");
        assertThat(accountService.get(id).cash()).isEqualTo("900.00");
        assertThat(accountService.reconcile(id).consistent()).isTrue();
        AccountPositionView holding = accountOrders.positions(id, 1, 20).records().get(0);
        assertThat(holding.quantity()).isEqualTo("10.000000000000000000");
        assertThat(holding.averageCost()).isEqualTo("10.000000000000000000");
    }

    /** 已有持仓先获现金分红/送转，再卖出；外部入金按现金+证券总资产调整份额。 */
    @Test
    void accountCorporateActionsPrecedeSellAndCashFlowUsesTotalAssets() throws Exception {
        Files.writeString(SERVICES.directory.resolve("events.json"), "[{\"ts_code\":\"600000.SH\",\"end_date\":\"20251231\","
            + "\"ex_date\":\"20261218\",\"div_proc\":\"实施\",\"cash_div_tax\":\"0.5\",\"stk_div\":\"0.1\","
            + "\"stk_bo_rate\":\"1.0\",\"stk_co_rate\":\"2.0\",\"imp_ann_date\":\"20261217\"}]");
        TIME.set(Instant.parse("2026-12-16T07:16:00Z"));
        String id = hCreate("h-action", "1000.00", null).id();
        AccountOrderView buy = accountOrders.submit(id, hOrder(id, "before-ex-buy", "600000.SH", "BUY", "10", accountService.get(id).version()));
        assertThat(buy.effectiveDate()).isEqualTo("2026-12-17");
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        assertThat(accountService.get(id).cash()).isEqualTo("900.00");

        TIME.set(Instant.parse("2026-12-17T01:16:00Z"));
        AccountOrderView sell = accountOrders.submit(id, hOrder(id, "ex-date-sell", "600000.SH", "SELL", "5", accountService.get(id).version()));
        assertThat(sell.effectiveDate()).isEqualTo("2026-12-18");
        TIME.set(Instant.parse("2026-12-18T01:15:00Z"));
        SERVICES.portfolioJdbc().execute("CREATE TRIGGER fail_h_action BEFORE INSERT ON research_account_action "
            + "FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='injected H action failure'");
        try {
            assertThatThrownBy(() -> accountOrders.synchronize(id)).isInstanceOf(RuntimeException.class);
            assertThat(accountService.get(id).cash()).isEqualTo("900.00");
            assertThat(accountOrders.orders(id, 1, 20).records()).filteredOn(order -> order.eventId().equals("ex-date-sell"))
                .singleElement().extracting(AccountOrderView::status).isEqualTo("PENDING");
            assertThat(accountOrders.corporateActions(id, 1, 20).total()).isZero();
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT securities_date FROM research_account WHERE id=?",
                LocalDate.class, id)).isEqualTo(LocalDate.parse("2026-12-17"));
        } finally {
            SERVICES.portfolioJdbc().execute("DROP TRIGGER fail_h_action");
        }
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        assertThat(accountOrders.orders(id, 1, 20).records()).filteredOn(order -> order.eventId().equals("ex-date-sell"))
            .singleElement().extracting(AccountOrderView::status).isEqualTo("FILLED");
        AccountPositionView holding = accountOrders.positions(id, 1, 20).records().get(0);
        assertThat(holding.quantity()).isEqualTo("6.000000000000000000");
        assertThat(holding.averageCost()).isEqualTo("9.090909090909090909");
        assertThat(holding.marketPrice()).isEqualTo("8.727272727272727273");
        assertThat(accountService.get(id).cash()).isEqualTo("948.64");
        assertThat(accountOrders.corporateActions(id, 1, 20).records()).singleElement()
            .extracting(AccountCorporateActionView::assetCode).isEqualTo("600000.SH");

        TIME.set(Instant.parse("2026-12-18T01:16:00Z"));
        var deposited = accountService.cashFlow(id, hFlow("after-ex-deposit", "DEPOSIT", "100.00"));
        assertThat(deposited.cash()).isEqualTo("1048.64");
        assertThat(deposited.shares()).isEqualTo("1099.900099900099900100");
        assertThat(accountService.ledger(id, 1, 20).records()).filteredOn(row -> row.eventId().equals("after-ex-deposit"))
            .singleElement().extracting(row -> row.calculationJson()).asString().contains("securitiesEvidence");
        assertThat(accountService.reconcile(id).consistent()).isTrue();
    }

    /** 金额和初始事件只接受精确文本，拒绝无效域及非外部现金流类型。 */
    @Test
    void accountInvalidMoneyEventsAndOverflowLeaveNoLedger() {
        String id = hCreate("h-invalid", "1.00", null).id();
        for (String amount : List.of("0", "-1", "1.001", "NaN", "Infinity", "1e2", "", "99999999999999999")) {
            assertThat(http.postForObject(accountUrl("/" + id + "/cash-flows"),
                hFlow("bad-amount", "DEPOSIT", amount), ApiResponse.class).code()).isNotZero();
        }
        assertThat(http.postForObject(accountUrl("/" + id + "/cash-flows"), hFlow("dividend", "DIVIDEND", "1.00"), ApiResponse.class).code()).isEqualTo(40001);
        assertThat(http.postForObject(accountUrl("/" + id + "/cash-flows"), hFlow("insufficient", "WITHDRAW", "1.01"), ApiResponse.class).code()).isEqualTo(40001);
        assertThat(accountService.ledger(id, 1, 20).total()).isEqualTo(1);
        assertThat(accountService.get(id).cash()).isEqualTo("1.00");
        String maximum = hCreate("h-maximum", "9999999999999999.99", null).id();
        assertThat(http.postForObject(accountUrl("/" + maximum + "/cash-flows"),
            hFlow("overflow", "DEPOSIT", "0.01"), ApiResponse.class).code()).isEqualTo(40001);
        assertThat(accountService.get(maximum).cash()).isEqualTo("9999999999999999.99");
        assertThat(accountService.ledger(maximum, 1, 20).total()).isEqualTo(1);
    }

    /** 已知1000-100+110=1010；同状态幂等及行情消失后原读均不改变原事实。 */
    @Test
    void accountSnapshotsPersistConsistentOriginalsAndReplayWithoutMarket() throws Exception {
        String id = snapshotPendingAccount("snap-original");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        AccountSnapshotView snapshot = closeDaily(id, snapshotRequest("original", "2026-12-17"));
        assertThat(snapshot.cash()).isEqualTo("900.00");
        assertThat(snapshot.marketValue()).isEqualTo("110.00");
        assertThat(snapshot.totalAssets()).isEqualTo("1010.00");
        assertThat(snapshot.positions()).hasSize(1);
        assertThat(snapshot.positions().get(0).quantity()).isEqualTo("10.000000000000000000");
        assertThat(snapshot.positions().get(0).sourceDate()).isEqualTo("2026-12-17");
        Map<?, ?> evidence = objectMapper.readValue(snapshot.positions().get(0).evidenceJson(), Map.class);
        assertThat(((Map<?, ?>) evidence.get("evidence")).get("inputPlan")).isNotNull();
        assertThat(snapshot.positions().get(0).evidenceJson()).contains("physicalColumns", "DS_STOCK_DAILY_PRICE", "h-market-v1");
        assertThat(snapshot.accountVersion()).isEqualTo(accountService.get(id).version());
        assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT cash+market_value-total_assets FROM research_account_snapshot WHERE id=?",
            BigDecimal.class, snapshot.id())).isEqualByComparingTo("0");
        assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT SUM(market_value) FROM research_account_snapshot_position WHERE snapshot_id=?",
            BigDecimal.class, snapshot.id())).isEqualByComparingTo("110");
        SERVICES.marketJdbc().update("DELETE FROM price_stock");
        long calls = SERVICES.providerCalls();
        assertThat(accountSnapshots.get(id, snapshot.id())).isEqualTo(snapshot);
        assertThat(closeDaily(id, snapshotRequest("original", "2026-12-17"))).isEqualTo(snapshot);
        assertThat(closeDaily(id, snapshotRequest("alias", "2026-12-17"))).isEqualTo(snapshot);
        assertThat(accountSnapshots.page(id, LocalDate.parse("2026-12-17"), 1, 20).total()).isEqualTo(1);
        assertThat(SERVICES.providerCalls()).isEqualTo(calls);
        assertThatThrownBy(() -> accountSnapshots.form(id, snapshotRequest("original", "2026-12-18")))
            .hasMessageContaining("不同请求");
    }

    /** H-08仅按唯一DAILY身份汇总同日H原日终；缺失日期使总额不可用，不补零。 */
    @Test
    void h08AggregatesSelectedDailyOriginalsOnceAndMarksMissingIncomplete() throws Exception {
        TIME.set(Instant.parse("2026-12-17T08:00:00Z"));
        String first = hCreate("h08-first", "100.00", null).id();
        String second = hCreate("h08-second", "200.00", null).id();
        closeDaily(first, snapshotRequest("h08-first-close", "2026-12-17"));
        closeDaily(second, snapshotRequest("h08-second-close", "2026-12-17"));

        ResponseEntity<ApiResponse> response = http.getForEntity(
            url("/accounts/summary?accountIds=" + first + "&accountIds=" + first + "&accountIds=" + second
                + "&tradeDate=2026-12-17"), ApiResponse.class);
        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        JsonNode summary = objectMapper.valueToTree(response.getBody().data());
        assertThat(summary.path("complete").asBoolean()).isTrue();
        assertThat(summary.path("selectedCount").asInt()).isEqualTo(2);
        assertThat(summary.path("totalAssets").asText()).isEqualTo("300.00");
        assertThat(summary.path("cash").asText()).isEqualTo("300.00");

        ResponseEntity<ApiResponse> incomplete = http.getForEntity(
            url("/accounts/summary?accountIds=" + first + "&accountIds=" + second
                + "&tradeDate=2026-12-16"), ApiResponse.class);
        JsonNode unavailable = objectMapper.valueToTree(incomplete.getBody().data());
        assertThat(unavailable.path("complete").asBoolean()).isFalse();
        assertThat(unavailable.path("totalAssets").isNull()).isTrue();
        assertThat(unavailable.path("diagnostics").toString()).contains("H08-FIRST", "H08-SECOND", "暂无日终记录");
        assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_account_snapshot", Integer.class))
            .isEqualTo(2);
    }

    /** 实际成交含费用→H原收益→P原件；退出标的及实际现金归因可独立核对。 */
    @Test
    void h08ActualAnalysisPreservesLedgerFeesAndOriginalAfterRevision() throws Exception {
        Object target = AopTestUtils.getTargetObject(accountOrders);
        ReflectionTestUtils.setField(target, "fee", new BigDecimal("1.00"));
        String id;
        AccountSnapshotView first;
        try {
            id = snapshotPendingAccount("h08-fees");
            SERVICES.marketJdbc().update("UPDATE price_stock SET close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
            TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
            first = closeDaily(id, snapshotRequest("h08-fees-17", "2026-12-17"));
            TIME.set(Instant.parse("2026-12-18T01:14:00Z"));
            accountOrders.submit(id, hOrder(id, "h08-sell", "600000.SH", "SELL", "10", accountService.get(id).version()));
            TIME.set(Instant.parse("2026-12-18T07:00:00Z"));
            closeDaily(id, snapshotRequest("h08-fees-18", "2026-12-18"));
        } finally {
            ReflectionTestUtils.setField(target, "fee", new BigDecimal("0.00"));
        }
        AccountReturnView saved = accountReturns.calculate(id, returnRequest("h08-fees-return", "2026-12-17", "2026-12-18"));
        Map<String, List<Map<String, Object>>> before = h08Facts();
        JsonNode report = h08Analyze(id, saved.id(), "h08-fees-analysis");
        assertThat(report.at("/result/contributions/contributionSum").asText()).isEqualTo("8.00");
        assertThat(report.at("/result/contributions/feesIncluded").asText()).isEqualTo("2.00");
        assertThat(report.at("/result/contributions/reconciled").asBoolean()).isTrue();
        assertThat(report.at("/result/contributions/members/0/endValue").asText()).isEqualTo("0.00");
        assertThat(report.at("/result/contributions/assetTypes/0/label").asText()).isEqualTo("STOCK");
        assertThat(report.at("/result/contributions/assetTypes/0/contribution").asText()).isEqualTo("8.00");
        assertThat(report.at("/result/contributions/assetTypes/1/contribution").asText()).isEqualTo("0.00");
        assertThat(report.at("/result/contributions/industries/0/label").asText()).isEqualTo("UNKNOWN");
        assertThat(report.at("/result/contributions/industries/0/contribution").asText()).isEqualTo("8.00");
        assertThat(h08Analyze(id, saved.id(), "h08-fees-analysis")).isEqualTo(report);
        assertThat(h08Facts()).isEqualTo(before);
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=12 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        accountSnapshots.correct(id, first.id(), new AccountSnapshotCorrectionRequest("h08-fix", "原行情修订"));
        JsonNode stale = h08Analyze(id, saved.id(), "h08-stale-analysis");
        assertThat(stale.at("/result/sourceStatus").asText()).isEqualTo("CURRENT");
        assertThat(stale.at("/result/contributions/status").asText()).isEqualTo("UNAVAILABLE");
        Files.writeString(SERVICES.directory.resolve("h-analysis-fail"), "fail");
        try {
            SERVICES.marketJdbc().update("DELETE FROM price_stock");
            assertThat(h08Get(id, report.path("id").asText())).isEqualTo(report);
            ApiResponse<?> failed = http.postForObject(url("/ACCOUNT:" + id + "/account-analysis"),
                Map.of("fromDate", saved.startDate(), "toDate", saved.endDate(), "eventId", "h08-fail"), ApiResponse.class);
            assertThat(failed.code()).isEqualTo(50303);
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_portfolio_performance", Integer.class)).isEqualTo(2);
        } finally {
            Files.deleteIfExists(SERVICES.directory.resolve("h-analysis-fail"));
        }
    }

    /** 并发同键、不同原件冲突、跨户及伪造字段拒绝；P写入不改变H任何原表。 */
    @Test
    void h08AnalysisConcurrencyAndScopeAreEnforced() throws Exception {
        String id = snapshotPendingAccount("h08-race");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        closeDaily(id, snapshotRequest("h08-race-close", "2026-12-17"));
        AccountReturnView saved = accountReturns.calculate(id, returnRequest("h08-race-return", "2026-12-17", "2026-12-17"));
        AccountReturnView otherReturn = accountReturns.calculate(id, returnRequest("h08-race-other", "2026-12-17", "2026-12-17"));
        Map<String, List<Map<String, Object>>> before = h08Facts();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Future<JsonNode> a = pool.submit(() -> {
                start.await();
                return h08Analyze(id, saved.id(), "h08-race");
            });
            Future<JsonNode> b = pool.submit(() -> {
                start.await();
                return h08Analyze(id, saved.id(), "h08-race");
            });
            start.countDown();
            assertThat(a.get()).isEqualTo(b.get());
        } finally {
            pool.shutdownNow();
        }
        assertThat(h08Facts()).isEqualTo(before);
        assertThat(http.postForObject(url("/ACCOUNT:" + id + "/account-analysis"), Map.of("fromDate", "2026-12-18", "toDate", "2026-12-18", "eventId", "h08-race"), ApiResponse.class).code()).isEqualTo(40901);
        String other = hCreate("h08-other", "100", null).id();
        String reportId = h08Analyze(id, saved.id(), "h08-race").path("id").asText();
        assertThat(http.getForObject(url("/ACCOUNT:" + other + "/account-analysis/results/" + reportId), ApiResponse.class).code()).isEqualTo(40401);
        assertThat(http.postForEntity(url("/ACCOUNT:" + id + "/account-analysis"), Map.of("fromDate", saved.startDate(), "toDate", saved.endDate(), "eventId", "forged", "cash", "999"), ApiResponse.class).getStatusCodeValue()).isEqualTo(400);
        assertThat(http.getForObject(url("/ACCOUNT:" + id + "/account-analysis/results?pageSize=101"), ApiResponse.class).code()).isEqualTo(40001);
        assertThat(http.getForObject(url("/accounts/summary?accountIds=ACCOUNT:" + id + "&tradeDate=2026-12-17"), ApiResponse.class).code()).isEqualTo(40401);
    }

    /** 历史日终不混当前资金；部分账户/异币及失效估值不能冒充完整合计。 */
    @Test
    void h08HistoricalDateAndInvalidSourcesStayExplicit() throws Exception {
        String id = snapshotPendingAccount("h08-history");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        closeDaily(id, snapshotRequest("h08-history-17", "2026-12-17"));
        TIME.set(Instant.parse("2026-12-18T00:00:00Z"));
        accountService.cashFlow(id, hFlow("h08-later", "DEPOSIT", "100"));
        ApiResponse<?> summary = http.getForObject(url("/accounts/summary?accountIds=" + id + "&tradeDate=2026-12-17"), ApiResponse.class);
        JsonNode original = objectMapper.valueToTree(summary.data());
        assertThat(original.path("complete").asBoolean()).isTrue();
        assertThat(original.path("totalAssets").asText()).isEqualTo("1001.00");
        assertThat(original.at("/accounts/0/diagnostic").asText()).contains("所选日终");
        SERVICES.portfolioJdbc().update("UPDATE research_account SET currency='USD' WHERE id=?", id);
        ApiResponse<?> mismatch = http.getForObject(url("/accounts/summary?accountIds=" + id + "&tradeDate=2026-12-17"), ApiResponse.class);
        assertThat(objectMapper.valueToTree(mismatch.data()).path("complete").asBoolean()).isFalse();
        AccountService.HistoricalContext context = new AccountService.HistoricalContext("h08-task", "h08-attempt", OffsetDateTime.parse("2026-12-17T09:14:00+08:00"));
        String historical = accountService.initializeHistorical(context, new AccountCreateRequest("h08-hist", "H08-HIST", "历史", null, "100", null)).id();
        assertThat(http.getForObject(url("/accounts/summary?accountIds=" + historical + "&tradeDate=2026-12-17"), ApiResponse.class).code()).isEqualTo(40401);
    }

    /** 正式HTTP生成账户原分析，断言受理成功。 */
    private JsonNode h08Analyze(String id, String returnId, String eventId) {
        AccountReturnView source = accountReturns.get(id, returnId);
        ApiResponse<?> response = http.postForObject(url("/ACCOUNT:" + id + "/account-analysis"),
                Map.of("fromDate", source.startDate(), "toDate", source.endDate(), "eventId", eventId), ApiResponse.class);
        assertThat(response.code()).as(response.message()).isZero();
        return objectMapper.valueToTree(response.data());
    }

    /** 正式HTTP按原ID回看P账户原件。 */
    private JsonNode h08Get(String id, String reportId) {
        ApiResponse<?> response = http.getForObject(url("/ACCOUNT:" + id + "/account-analysis/results/" + reportId), ApiResponse.class);
        assertThat(response.code()).as(response.message()).isZero();
        return objectMapper.valueToTree(response.data());
    }

    /** 完整行内容而非行数断言；覆盖所有H所属账务、原日终及收益表。 */
    private Map<String, List<Map<String, Object>>> h08Facts() {
        Map<String, List<Map<String, Object>>> rows = new LinkedHashMap<>();
        for (String table : List.of("research_account", "research_account_event", "research_account_reservation", "research_account_position", "research_account_order", "research_account_action",
                "research_account_snapshot", "research_account_snapshot_position", "research_account_snapshot_head", "research_account_snapshot_request", "research_account_return")) {
            rows.put(table, SERVICES.portfolioJdbc().queryForList("SELECT * FROM " + table + " ORDER BY id"));
        }
        return rows;
    }

    /** 无须先保存H报告，P可直接查询并保存；保存核对页面结果。 */
    @Test
    void dailyAnalysisQueriesCurrentFactsAndChecksSavedResult() throws Exception {
        String id = snapshotPendingAccount("daily-analysis");
        TIME.set(Instant.parse("2026-12-17T09:30:00Z"));
        dailyValuation.retry(id);
        String endpoint = "/ACCOUNT:" + id + "/account-analysis";
        ApiResponse<?> queried = http.getForObject(url(endpoint + "?fromDate=2026-12-17&toDate=2026-12-17"), ApiResponse.class);
        assertThat(queried.code()).as(queried.message()).isZero();
        JsonNode preview = objectMapper.valueToTree(queried.data());
        assertThat(preview.path("id").isNull()).isTrue();
        assertThat(preview.at("/result/summary/intervalReturn").asText()).isEqualTo("0.001000000000000000");
        assertThat(preview.at("/result/contributions/reconciled").asBoolean()).isTrue();
        assertThat(accountReturns.page(id, 1, 20).total()).isZero();
        assertThat(SERVICES.portfolioJdbc().queryForObject(
                "SELECT COUNT(*) FROM research_portfolio_performance", Long.class)).isZero();
        ApiResponse<?> saved = http.postForObject(url(endpoint), Map.of("fromDate", "2026-12-17",
                "toDate", "2026-12-17", "eventId", "daily-analysis-save", "expectedResult", preview.path("result")), ApiResponse.class);
        assertThat(saved.code()).as(saved.message()).isZero();
        assertThat(objectMapper.valueToTree(saved.data()).path("result")).isEqualTo(preview.path("result"));
        assertThat(accountReturns.page(id, 1, 20).total()).isZero();
        ApiResponse<?> changed = http.postForObject(url(endpoint), Map.of("fromDate", "2026-12-17",
                "toDate", "2026-12-17", "eventId", "daily-analysis-changed", "expectedResult", Map.of()), ApiResponse.class);
        assertThat(changed.code()).isEqualTo(40901);
        AccountReturnView query = accountReturns.query(id, LocalDate.parse("2026-12-17"), LocalDate.parse("2026-12-17"));
        ApiResponse<?> returnSaved = http.postForObject(accountUrl("/" + id + "/returns"), Map.of("startDate", "2026-12-17",
                "endDate", "2026-12-17", "eventId", "daily-return-save", "expectedResult", objectMapper.readTree(query.resultJson())), ApiResponse.class);
        assertThat(returnSaved.code()).as(returnSaved.message()).isZero();
        ApiResponse<?> returnChanged = http.postForObject(accountUrl("/" + id + "/returns"), Map.of("startDate", "2026-12-17",
                "endDate", "2026-12-17", "eventId", "daily-return-changed", "expectedResult", Map.of()), ApiResponse.class);
        assertThat(returnChanged.code()).isEqualTo(40901);
    }

    /** 净值和同日汇总读取已维护结果，收益服务故障不影响资产查看。 */
    @Test
    void dailySummaryReadsMaintainedResultWithoutPython() throws Exception {
        String id = snapshotPendingAccount("daily-summary");
        TIME.set(Instant.parse("2026-12-17T09:30:00Z"));
        dailyValuation.retry(id);
        Files.writeString(SERVICES.directory.resolve("h-returns-fail"), "503");
        try {
            ApiResponse<?> summary = http.getForObject(url("/accounts/summary?accountIds=" + id + "&tradeDate=2026-12-17"), ApiResponse.class);
            assertThat(summary.code()).as(summary.message()).isZero();
            JsonNode result = objectMapper.valueToTree(summary.data());
            assertThat(result.at("/accounts/0/netValue").asText()).isEqualTo("1.001000000000000000");
            assertThat(result.at("/accounts/0/intervalReturn").asText()).isEqualTo("0.001000000000000000");
            assertThat(accountReturns.page(id, 1, 20).total()).isZero();
        } finally {
            Files.deleteIfExists(SERVICES.directory.resolve("h-returns-fail"));
        }
    }

    /** 测试通过日终维护准备结果，随后核对内部快照请求去重。 */
    private AccountSnapshotView closeDaily(String accountId, AccountSnapshotRequest request) {
        Instant cutoff = request.tradeDate().atTime(17, 30)
                .atZone(ZoneId.of("Asia/Shanghai")).toInstant();
        if (TIME.get().isBefore(cutoff)) {
            TIME.set(cutoff);
        }
        dailyValuation.maintain(accountId, request.tradeDate());
        return accountSnapshots.form(accountId, request);
    }

    /** 17:30边界固定，晚执行与重复执行不改变交易日归属。 */
    @Test
    void dailyCutoffIncludesOnlyEarlierOperationsAndQueriesDoNotSaveReports() throws Exception {
        String id = hCreate("daily-cash", "1000.00", null).id();
        TIME.set(Instant.parse("2026-12-17T09:29:59.999Z"));
        accountService.cashFlow(id, hFlow("before-cutoff", "DEPOSIT", "100.00"));
        TIME.set(Instant.parse("2026-12-17T09:30:00Z"));
        accountService.cashFlow(id, hFlow("at-cutoff", "DEPOSIT", "200.00"));
        TIME.set(Instant.parse("2026-12-17T11:00:00Z"));
        dailyValuation.maintain(id, LocalDate.parse("2026-12-17"));
        AccountSnapshotView close = accountSnapshots.series(id, LocalDate.parse("2026-12-17"),
                LocalDate.parse("2026-12-17")).get(0);
        assertThat(close.cash()).isEqualTo("1100.00");
        assertThat(accountService.get(id).cash()).isEqualTo("1300.00");
        assertThat(objectMapper.readTree(close.basisJson()).path("shares").decimalValue())
                .isEqualByComparingTo("1100");
        long reportsBefore = accountReturns.page(id, 1, 20).total();
        AccountReturnView query = accountReturns.query(id, LocalDate.parse("2026-12-17"),
                LocalDate.parse("2026-12-17"));
        assertThat(query.id()).isNull();
        assertThat(objectMapper.readTree(query.resultJson()).at("/summary/intervalNetFlow").asText()).isEqualTo("100.00");
        assertThat(accountReturns.page(id, 1, 20).total()).isEqualTo(reportsBefore);
        dailyValuation.maintain(id, LocalDate.parse("2026-12-17"));
        assertThat(accountSnapshots.page(id, null, 1, 20).total()).isEqualTo(1);
        TIME.set(Instant.parse("2026-12-18T09:30:00Z"));
        dailyValuation.maintain(id, LocalDate.parse("2026-12-18"));
        assertThat(accountSnapshots.series(id, LocalDate.parse("2026-12-18"),
                LocalDate.parse("2026-12-18")).get(0).cash()).isEqualTo("1300.00");
    }

    /** 缺行情时冻结账务；截止后入金以及次日重试均不改变当天份额。 */
    @Test
    void dailyDelayedPricesKeepCutoffBasisAndRecoverSuccessors() throws Exception {
        String id = snapshotPendingAccount("daily-delayed");
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        accountOrders.synchronize(id);
        TIME.set(Instant.parse("2026-12-17T09:30:00Z"));
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=NULL WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        assertThatThrownBy(() -> dailyValuation.maintain(id, LocalDate.parse("2026-12-17")))
                .isInstanceOf(RuntimeException.class);
        String frozen = SERVICES.portfolioJdbc().queryForObject(
                "SELECT basis_json FROM research_account_day WHERE account_id=? AND trade_date='2026-12-17'", String.class, id);
        assertThat(frozen).isNotBlank();
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=10.1 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        TIME.set(Instant.parse("2026-12-17T09:45:00Z"));
        accountService.cashFlow(id, hFlow("delayed-deposit", "DEPOSIT", "101.00"));
        TIME.set(Instant.parse("2026-12-18T10:00:00Z"));
        dailyValuation.maintain(id, LocalDate.parse("2026-12-18"));
        List<AccountSnapshotView> series = accountSnapshots.series(id, LocalDate.parse("2026-12-17"),
                LocalDate.parse("2026-12-18"));
        assertThat(series).hasSize(2);
        assertThat(objectMapper.readTree(series.get(0).basisJson())).isEqualTo(objectMapper.readTree(frozen));
        assertThat(series.get(0).totalAssets()).isEqualTo("1001.00");
        assertThat(objectMapper.readTree(series.get(0).basisJson()).path("shares").decimalValue())
                .isEqualByComparingTo("1000");
        assertThat(objectMapper.readTree(accountReturns.query(id, LocalDate.parse("2026-12-17"),
                LocalDate.parse("2026-12-17")).resultJson()).at("/summary/intervalReturn").asText())
                .isEqualTo("0.001000000000000000");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        accountSnapshots.correct(id, series.get(0).id(), new AccountSnapshotCorrectionRequest("daily-reprice", "收盘价更新"));
        assertThat(accountSnapshots.get(id, series.get(1).id()).status()).isEqualTo("INVALIDATED");
        assertThatThrownBy(() -> dailyValuation.maintain(id, LocalDate.parse("2026-12-18")))
                .isInstanceOf(RuntimeException.class);
        SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        dailyValuation.maintain(id, LocalDate.parse("2026-12-18"));
        assertThat(accountSnapshots.series(id, LocalDate.parse("2026-12-18"),
                LocalDate.parse("2026-12-18")).get(0).status()).isEqualTo("VALID");
    }

    /** 并发维护只发布一次；编辑名称和说明不让资产失效。 */
    @Test
    void dailyConcurrentCloseAndMetadataChangesKeepOneSnapshot() throws Exception {
        String id = hCreate("daily-concurrent", "1000.00", null).id();
        TIME.set(Instant.parse("2026-12-17T09:30:00Z"));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> dailyValuation.maintain(id, LocalDate.parse("2026-12-17")));
            Future<?> second = pool.submit(() -> dailyValuation.maintain(id, LocalDate.parse("2026-12-17")));
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(accountSnapshots.page(id, null, 1, 20).total()).isEqualTo(1);
        AccountSnapshotView before = accountSnapshots.series(id, LocalDate.parse("2026-12-17"),
                LocalDate.parse("2026-12-17")).get(0);
        accountService.update(id, new AccountUpdateRequest(
                accountService.get(id).version(), "账户新名称", "修改说明", null));
        assertThat(accountSnapshots.get(id, before.id()).status()).isEqualTo("VALID");
        dailyValuation.maintain(id, LocalDate.parse("2026-12-17"));
        assertThat(accountSnapshots.page(id, null, 1, 20).total()).isEqualTo(1);
    }

    /** 零资金账户可照常完成日终，重新入金后有可核对的净值段。 */
    @Test
    void dailyEmptyAccountContinuesAfterDeposit() throws Exception {
        String id = hCreate("daily-empty", "0.00", null).id();
        TIME.set(Instant.parse("2026-12-17T09:30:00Z"));
        dailyValuation.retry(id);
        assertThat(dailyValuation.status(id).status()).isEqualTo("COMPLETE");
        TIME.set(Instant.parse("2026-12-18T01:00:00Z"));
        accountService.cashFlow(id, hFlow("empty-deposit", "DEPOSIT", "100.00"));
        TIME.set(Instant.parse("2026-12-18T09:30:00Z"));
        dailyValuation.retry(id);
        AccountReturnView result = accountReturns.query(id, LocalDate.parse("2026-12-18"), LocalDate.parse("2026-12-18"));
        assertThat(objectMapper.readTree(result.resultJson()).at("/summary/intervalReturn").asText()).isEqualTo("0.000000000000000000");
    }

    /** 保留旧版、显式更正及后续失效/顺序恢复；原账务不受价格修订影响。 */
    @Test
    void accountSnapshotsRevisionsInvalidateAndRestoreFollowingDates() {
        String id = snapshotPendingAccount("snap-revision");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        AccountSnapshotView first = closeDaily(id, snapshotRequest("day17", "2026-12-17"));
        TIME.set(Instant.parse("2026-12-18T07:00:00Z"));
        AccountSnapshotView following = closeDaily(id, snapshotRequest("day18", "2026-12-18"));
        TIME.set(Instant.parse("2026-12-22T07:00:00Z"));
        AccountSnapshotView last = closeDaily(id, snapshotRequest("day22", "2026-12-22"));
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        AccountSnapshotCorrectionRequest request = new AccountSnapshotCorrectionRequest("fix17", "日线价格来源修订");
        AccountSnapshotView corrected = accountSnapshots.correct(id, first.id(), request);
        assertThat(corrected.revision()).isEqualTo(2);
        assertThat(corrected.previousId()).isEqualTo(first.id());
        assertThat(corrected.basisJson()).isEqualTo(first.basisJson());
        assertThat(corrected.totalAssets()).isEqualTo("1010.00");
        assertThat(accountSnapshots.get(id, first.id()).totalAssets()).isEqualTo("1001.00");
        assertThat(accountSnapshots.get(id, first.id()).status()).isEqualTo("SUPERSEDED");
        assertThat(accountSnapshots.get(id, following.id()).status()).isEqualTo("INVALIDATED");
        assertThat(accountSnapshots.get(id, following.id()).invalidatedBy()).isEqualTo(corrected.id());
        assertThatThrownBy(() -> accountSnapshots.correct(id, last.id(), new AccountSnapshotCorrectionRequest("out-of-order", "错误恢复顺序")))
            .hasMessageContaining("更早的失效快照");
        assertThat(accountSnapshots.correct(id, first.id(), request).id()).isEqualTo(corrected.id());
        assertThatThrownBy(() -> accountSnapshots.correct(id, first.id(), new AccountSnapshotCorrectionRequest("stale", "旧版更正")))
            .hasMessageContaining("版本已变化");
        SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        AccountSnapshotView restored = accountSnapshots.correct(id, following.id(), new AccountSnapshotCorrectionRequest("fix18", "依次复核来源"));
        assertThat(restored.status()).isEqualTo("VALID");
        assertThat(restored.previousId()).isEqualTo(following.id());
        assertThat(accountSnapshots.get(id, last.id()).invalidatedBy()).isEqualTo(restored.id());
        assertThat(accountSnapshots.correct(id, last.id(), new AccountSnapshotCorrectionRequest("fix22", "顺序复核完成")).status()).isEqualTo("VALID");
        assertThat(accountService.get(id).cash()).isEqualTo("900.00");
        assertThat(closeDaily(id, snapshotRequest("day17", "2026-12-17")).id()).isEqualTo(first.id());
    }

    /** 截止和交易日守卫；估值失败保留已完成证券账务及冻结依据。 */
    @Test
    void accountSnapshotsRejectUnclosedMissingAndFutureState() {
        String id = snapshotPendingAccount("snap-guards");
        assertThatThrownBy(() -> dailyValuation.maintain(id, LocalDate.parse("2026-12-17")))
            .hasMessageContaining("日终截止时间");
        TIME.set(Instant.parse("2026-12-17T06:59:59.999Z"));
        assertThatThrownBy(() -> dailyValuation.maintain(id, LocalDate.parse("2026-12-17")))
            .hasMessageContaining("日终截止时间");
        SERVICES.marketJdbc().update("DELETE FROM price_stock WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        assertThatThrownBy(() -> closeDaily(id, snapshotRequest("missing", "2026-12-17")))
            .hasMessageContaining("不可用");
        assertThat(accountService.get(id).cash()).isEqualTo("900.00");
        assertThat(accountOrders.orders(id, 1, 20).records().get(0).status()).isEqualTo("FILLED");
        assertThat(accountSnapshots.page(id, null, 1, 20).total()).isZero();
        SERVICES.marketJdbc().update("INSERT INTO price_stock VALUES ('600000.SH','2026-12-17',10.1,10)");
        TIME.set(Instant.parse("2026-12-19T07:00:00Z"));
        dailyValuation.maintain(id, LocalDate.parse("2026-12-19"));
        assertThat(accountSnapshots.page(id, LocalDate.parse("2026-12-19"), 1, 20).total()).isZero();
        String late = hCreate("snap-late", "100.00", null).id();
        assertThatThrownBy(() -> accountSnapshots.form(late, snapshotRequest("past", "2026-12-17")))
            .hasMessageContaining("账务依据尚未就绪");
    }

    /** 明确停牌方可用旧价，实际来源日不能伪装成快照日。 */
    @Test
    void accountSnapshotsRetainSuspensionSourceDate() throws Exception {
        String id = snapshotPendingAccount("snap-suspended");
        SERVICES.marketJdbc().update("DELETE FROM price_stock WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        Files.writeString(SERVICES.directory.resolve("suspensions.json"),
            "[{\"ts_code\":\"600000.SH\",\"trade_date\":\"20261217\",\"suspend_type\":\"S\"}]");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        AccountSnapshotView snapshot = closeDaily(id, snapshotRequest("suspended", "2026-12-17"));
        assertThat(snapshot.totalAssets()).isEqualTo("1000.00");
        assertThat(snapshot.positions().get(0).sourceDate()).isEqualTo("2026-12-16");
        assertThat(snapshot.positions().get(0).valuationStatus()).isEqualTo("SUSPENDED_USING_LAST_CLOSE");
    }

    /** 权益和成交先落账后保存；未来委托冻结保留且不从总资产再扣一次。 */
    @Test
    void accountSnapshotsIncludeCorporateActionsAndFutureReservations() throws Exception {
        String id = snapshotPendingAccount("snap-actions");
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        Files.writeString(SERVICES.directory.resolve("events.json"), "[{\"ts_code\":\"600000.SH\",\"end_date\":\"20251231\","
            + "\"ex_date\":\"20261218\",\"div_proc\":\"实施\",\"cash_div_tax\":\"0.5\",\"stk_div\":\"0.1\","
            + "\"stk_bo_rate\":\"0.1\",\"stk_co_rate\":\"0\",\"imp_ann_date\":\"20261217\"}]");
        SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=8.7272727273,close=9 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        TIME.set(Instant.parse("2026-12-18T07:00:00Z"));
        AccountSnapshotView snapshot = closeDaily(id, snapshotRequest("actions", "2026-12-18"));
        assertThat(snapshot.cash()).isEqualTo("905.00");
        assertThat(snapshot.marketValue()).isEqualTo("99.00");
        assertThat(snapshot.totalAssets()).isEqualTo("1004.00");
        assertThat(snapshot.positions().get(0).quantity()).isEqualTo("11.000000000000000000");
        assertThat(accountOrders.corporateActions(id, 1, 20).total()).isEqualTo(1);
        accountOrders.submit(id, hOrder(id, "future-buy", "600000.SH", "BUY", "1", accountService.get(id).version()));
        assertThat(accountSnapshots.get(id, snapshot.id()).status()).isEqualTo("VALID");
        AccountSnapshotView frozen = accountSnapshots.correct(id, snapshot.id(),
            new AccountSnapshotCorrectionRequest("future-freeze", "复核下一交易日委托冻结"));
        assertThat(frozen.cash()).isEqualTo("905.00");
        assertThat(frozen.frozen()).isEqualTo("0.00");
        assertThat(frozen.totalAssets()).isEqualTo("1004.00");
        accountService.cashFlow(id, hFlow("after-snapshot", "DEPOSIT", "0.01"));
        Files.writeString(SERVICES.directory.resolve("events.json"), "[]");
        SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=10.1 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        assertThatThrownBy(() -> accountSnapshots.correct(id, frozen.id(),
            new AccountSnapshotCorrectionRequest("action-change", "不得用价格修订掩盖权益变更")))
            .hasMessageContaining("权益输入发生变化");
    }

    /** 明细插入/修订提交失败不保留主档、幂等记录、头指针或失效半状态。 */
    @Test
    void accountSnapshotsSqlFailuresRollBackWholeRevisionAndSecurities() {
        String id = snapshotPendingAccount("snap-rollback");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        JdbcTemplate db = SERVICES.portfolioJdbc();
        db.execute("CREATE TRIGGER h_snapshot_fail BEFORE INSERT ON research_account_snapshot_position FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='controlled detail failure'");
        try {
            assertThatThrownBy(() -> closeDaily(id, snapshotRequest("atomic", "2026-12-17")))
                .isInstanceOf(RuntimeException.class);
            assertThat(accountSnapshots.page(id, null, 1, 20).total()).isZero();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM research_account_snapshot_head", Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM research_account_snapshot_request", Integer.class)).isZero();
            assertThat(accountService.get(id).cash()).isEqualTo("900.00");
        } finally {
            db.execute("DROP TRIGGER h_snapshot_fail");
        }
        AccountSnapshotView original = closeDaily(id, snapshotRequest("atomic", "2026-12-17"));
        TIME.set(Instant.parse("2026-12-18T07:00:00Z"));
        AccountSnapshotView later = closeDaily(id, snapshotRequest("later", "2026-12-18"));
        db.execute("CREATE TRIGGER h_request_fail BEFORE INSERT ON research_account_snapshot_request FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='controlled request failure'");
        try {
            assertThatThrownBy(() -> accountSnapshots.correct(id, original.id(), new AccountSnapshotCorrectionRequest("atomic-fix", "事务回滚")))
                .isInstanceOf(RuntimeException.class);
            assertThat(accountSnapshots.get(id, original.id()).status()).isEqualTo("VALID");
            assertThat(accountSnapshots.get(id, later.id()).status()).isEqualTo("VALID");
            assertThat(accountSnapshots.page(id, null, 1, 20).total()).isEqualTo(2);
        } finally {
            db.execute("DROP TRIGGER h_request_fail");
        }
    }

    /** 同账户并发形成唯一版本，与同时出金不会拼出混合水位。 */
    @Test
    void accountSnapshotsConcurrentRequestsAndCashFlowsSerialize() throws Exception {
        String id = hCreate("snap-race", "1000.00", null).id();
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<AccountSnapshotView>> formed = new ArrayList<>();
            for (int index = 0; index < 4; index++) {
                int number = index;
                formed.add(pool.submit(() -> closeDaily(id, snapshotRequest("race-" + number, "2026-12-17"))));
            }
            String snapshotId = formed.get(0).get().id();
            for (Future<AccountSnapshotView> future : formed) {
                assertThat(future.get().id()).isEqualTo(snapshotId);
            }
            assertThat(accountSnapshots.page(id, null, 1, 20).total()).isEqualTo(1);
            Future<?> cash = pool.submit(() -> accountService.cashFlow(id, hFlow("late-cash", "WITHDRAW", "100.00")));
            Future<AccountSnapshotView> original = pool.submit(() -> accountSnapshots.get(id, snapshotId));
            assertThat(original.get().cash()).isEqualTo("1000.00");
            cash.get();
            assertThat(accountSnapshots.get(id, snapshotId).status()).isEqualTo("VALID");
            assertThat(accountSnapshots.get(id, snapshotId).invalidatedBy()).isNull();
            assertThat(accountSnapshots.get(id, snapshotId).cash()).isEqualTo("1000.00");
            AccountSnapshotView nextDay = closeDaily(id, snapshotRequest("race-next", "2026-12-18"));
            assertThat(nextDay.cash()).isEqualTo("900.00");
            assertThat(nextDay.totalAssets()).isEqualTo("900.00");
            assertThat(nextDay.status()).isEqualTo("VALID");
        } finally {
            pool.shutdownNow();
        }
    }

    /** 普通HTTP拒绝伪造输入及跨户/历史读取，且提供有界原版本分页。 */
    @Test
    void accountSnapshotsHttpScopeAndStrictInputsAreEnforced() {
        String id = hCreate("snap-http", "1000.00", null).id();
        TIME.set(Instant.parse("2026-12-17T09:30:00Z"));
        ApiResponse<?> response = http.postForObject(accountUrl("/" + id + "/daily-valuations/retry"), null, ApiResponse.class);
        assertThat(response.code()).as(response.message()).isZero();
        AccountSnapshotView snapshot = accountSnapshots.series(id, LocalDate.parse("2026-12-17"),
                LocalDate.parse("2026-12-17")).get(0);
        String other = hCreate("snap-other", "50.00", null).id();
        assertThat(http.getForObject(accountUrl("/" + other + "/snapshots/" + snapshot.id()), ApiResponse.class).code()).isEqualTo(40401);
        assertThat(http.postForObject(accountUrl("/" + id + "/snapshots"),
            Map.of("eventId", "forged", "tradeDate", "2026-12-17", "cash", "1.00"), ApiResponse.class).code()).isNotZero();
        assertThat(http.postForEntity(accountUrl("/" + id + "/snapshots/" + snapshot.id() + "/corrections"),
            Map.of("eventId", "no-reason", "reason", " "), ApiResponse.class).getStatusCodeValue()).isEqualTo(400);
        AccountService.HistoricalContext context =
            new AccountService.HistoricalContext("snap-task", "snap-attempt",
                OffsetDateTime.parse("2026-12-17T15:00:00+08:00"));
        String historical = accountService.initializeHistorical(context,
            new AccountCreateRequest("history-snap", "HISTORY-SNAP", "历史", null, "100.00", null)).id();
        assertThat(http.getForObject(accountUrl("/" + historical + "/snapshots"), ApiResponse.class).code()).isEqualTo(40401);
        assertThatThrownBy(() -> accountSnapshots.historical(new AccountService.HistoricalContext(
            "snap-task", "other-attempt", context.businessTime()), historical, snapshot.id())).hasMessageContaining("不存在");
        assertThatThrownBy(() -> accountSnapshots.historical(context, historical, snapshot.id())).hasMessageContaining("快照不存在");
        assertThat(accountSnapshots.page(id, LocalDate.parse("2026-12-17"), 1, 1).total()).isEqualTo(1);
    }

    /** 真实H原账→Python→SQL，出入金101只改变100份，净值仍1.01。 */
    @Test
    void accountReturnsOriginalSharesCashFlowsAndOriginalReads() throws Exception {
        String id = snapshotPendingAccount("returns-flows");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11 WHERE full_symbol='600000.SH' AND trade_date>='2026-12-17'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET pre_close=11 WHERE full_symbol='600000.SH' AND trade_date>'2026-12-17'");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        closeDaily(id, snapshotRequest("r17", "2026-12-17"));
        TIME.set(Instant.parse("2026-12-18T01:14:00Z"));
        assertThat(accountService.cashFlow(id, hFlow("r-in", "DEPOSIT", "101.00")).shares()).isEqualTo("1100.000000000000000000");
        TIME.set(Instant.parse("2026-12-18T07:00:00Z"));
        closeDaily(id, snapshotRequest("r18", "2026-12-18"));
        TIME.set(Instant.parse("2026-12-22T01:14:00Z"));
        assertThat(accountService.cashFlow(id, hFlow("r-out", "WITHDRAW", "101.00")).shares()).isEqualTo("1000.000000000000000000");
        TIME.set(Instant.parse("2026-12-22T07:00:00Z"));
        closeDaily(id, snapshotRequest("r22", "2026-12-22"));
        AccountReturnRequest request = returnRequest("flows", "2026-12-17", "2026-12-22");
        ApiResponse<?> response = http.postForObject(accountUrl("/" + id + "/returns"), request, ApiResponse.class);
        assertThat(response.code()).isZero();
        AccountReturnView saved = objectMapper.convertValue(response.data(), AccountReturnView.class);
        JsonNode result = objectMapper.readTree(saved.resultJson());
        assertThat(result.path("summary").path("intervalReturn").asText()).isEqualTo("0.010000000000000000");
        assertThat(result.path("summary").path("intervalNetFlow").asText()).isEqualTo("0.00");
        assertThat(result.path("summary").path("intervalInvestmentPnl").asText()).isEqualTo("10.00");
        assertThat(result.path("points")).hasSize(3);
        for (JsonNode point : result.path("points")) {
            assertThat(point.path("nav").asText()).isEqualTo("1.010000000000000000");
            assertThat(point.path("investmentPnl").asText()).isEqualTo("10.00");
            assertThat(point.path("reconciliationDifference").asText()).isEqualTo("0.00");
        }
        assertThat(result.path("points").get(1).path("shares").asText()).isEqualTo("1100.000000000000000000");
        assertThat(saved.inputJson()).contains("sharesBefore", "snapshotId", "accountVersion");
        assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT result_json FROM research_account_return WHERE id=?", String.class, saved.id())).isEqualTo(saved.resultJson());
        AccountReturnView partial = accountReturns.calculate(id, returnRequest("one-flow", "2026-12-17", "2026-12-18"));
        assertThat(objectMapper.readTree(partial.resultJson()).path("summary").path("intervalNetFlow").asText()).isEqualTo("101.00");
        long calls = SERVICES.providerCalls();
        Path failed = SERVICES.directory.resolve("h-returns-fail");
        Files.writeString(failed, "503");
        AnalyticsQuerySlice.failRequests = true;
        try {
            SERVICES.marketJdbc().update("DELETE FROM price_stock");
            assertThat(accountReturns.get(id, saved.id())).isEqualTo(saved);
            assertThat(accountReturns.calculate(id, request)).isEqualTo(saved);
            assertThat(accountReturns.page(id, 1, 1).total()).isEqualTo(2);
            assertThat(accountReturns.page(id, 1, 1).records().get(0).resultJson()).isNull();
            assertThat(SERVICES.providerCalls()).isEqualTo(calls);
        } finally {
            Files.delete(failed);
            AnalyticsQuerySlice.failRequests = false;
        }
    }

    /** 日终修订让旧收益STALE；缺失/失效不跨点，显式重算保留旧版。 */
    @Test
    void accountReturnsSnapshotCorrectionsInvalidateOldResultAndRecalculateExplicitly() throws Exception {
        String id = snapshotPendingAccount("returns-correction");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        AccountSnapshotView first = closeDaily(id, snapshotRequest("c17", "2026-12-17"));
        TIME.set(Instant.parse("2026-12-18T07:00:00Z"));
        AccountSnapshotView last = closeDaily(id, snapshotRequest("c18", "2026-12-18"));
        AccountReturnView original = accountReturns.calculate(id, returnRequest("before", "2026-12-17", "2026-12-18"));
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        AccountSnapshotView corrected = accountSnapshots.correct(id, first.id(), new AccountSnapshotCorrectionRequest("c-fix17", "来源复核"));
        AccountReturnView stale = accountReturns.get(id, original.id());
        assertThat(stale.status()).isEqualTo("STALE");
        assertThat(stale.resultJson()).isEqualTo(original.resultJson());
        AccountReturnView invalid = accountReturns.calculate(id, returnRequest("during", "2026-12-17", "2026-12-18"));
        JsonNode pending = objectMapper.readTree(invalid.resultJson());
        assertThat(pending.path("summary").path("intervalReturn").isNull()).isTrue();
        assertThat(pending.path("points").get(1).path("status").asText()).isEqualTo("INVALIDATED");
        assertThat(pending.path("points").get(0).path("snapshotId").asText()).isEqualTo(corrected.id());
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11,pre_close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        accountSnapshots.correct(id, last.id(), new AccountSnapshotCorrectionRequest("c-fix18", "顺序复核"));
        AccountReturnView recomputed = accountReturns.calculate(id, returnRequest("after", "2026-12-17", "2026-12-18"));
        assertThat(objectMapper.readTree(recomputed.resultJson()).path("summary").path("intervalReturn").asText()).isEqualTo("0.010000000000000000");
        assertThat(accountReturns.get(id, original.id()).resultJson()).isEqualTo(original.resultJson());
        assertThat(accountReturns.page(id, 1, 20).total()).isEqualTo(3);
    }

    /** 缺交易日快照保留MISSING，后来补上原快照使旧分析失效，不自动重算。 */
    @Test
    void accountReturnsMissingDatesAndNewSegmentsNeverConnect() throws Exception {
        String id = hCreate("returns-segments", "1000.00", null).id();
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        closeDaily(id, snapshotRequest("s17", "2026-12-17"));
        TIME.set(Instant.parse("2026-12-18T01:14:00Z"));
        accountService.cashFlow(id, hFlow("s-empty", "WITHDRAW", "1000.00"));
        TIME.set(Instant.parse("2026-12-18T07:00:00Z"));
        closeDaily(id, snapshotRequest("s18", "2026-12-18"));
        TIME.set(Instant.parse("2026-12-22T01:14:00Z"));
        accountService.cashFlow(id, hFlow("s-new", "DEPOSIT", "50.00"));
        TIME.set(Instant.parse("2026-12-22T07:00:00Z"));
        AccountReturnView missing = accountReturns.calculate(id, returnRequest("s-missing", "2026-12-17", "2026-12-22"));
        JsonNode before = objectMapper.readTree(missing.resultJson());
        assertThat(before.path("points").get(1).path("status").asText()).isEqualTo("SEGMENT_ENDED");
        assertThat(before.path("points").get(2).path("status").asText()).isEqualTo("MISSING");
        closeDaily(id, snapshotRequest("s22", "2026-12-22"));
        assertThat(accountReturns.get(id, missing.id()).status()).isEqualTo("STALE");
        AccountReturnView complete = accountReturns.calculate(id, returnRequest("s-complete", "2026-12-17", "2026-12-22"));
        JsonNode result = objectMapper.readTree(complete.resultJson());
        assertThat(result.path("points").get(2).path("segment").asInt()).isEqualTo(2);
        assertThat(result.path("points").get(2).path("nav").asText()).isEqualTo("1.000000000000000000");
        assertThat(result.path("points").get(2).path("dailyReturn").isNull()).isTrue();
        assertThat(result.path("summary").path("intervalReturn").isNull()).isTrue();
        assertThat(result.path("summary").path("currentSegmentReturn").asText()).isEqualTo("0.000000000000000000");
    }

    /** 基准通过真实M绑定/受控SQL/Python读取；未知口径不影响账户净值。 */
    @Test
    void accountReturnsBenchmarkUnknownConfirmedMissingAndDuplicateAreSeparated() throws Exception {
        TIME.set(Instant.parse("2026-12-16T07:16:00Z"));
        String id = hCreate("returns-benchmark", "1000.00", "000300.SH").id();
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        closeDaily(id, snapshotRequest("b17", "2026-12-17"));
        TIME.set(Instant.parse("2026-12-18T07:00:00Z"));
        closeDaily(id, snapshotRequest("b18", "2026-12-18"));
        SERVICES.marketJdbc().update("INSERT INTO price_index(full_symbol,trade_date,close,previous_close) VALUES ('000300.SH','2026-12-18',1050,1020)");
        AccountReturnView unknown = accountReturns.calculate(id, returnRequest("b-unknown", "2026-12-17", "2026-12-18"));
        JsonNode result = objectMapper.readTree(unknown.resultJson());
        assertThat(result.path("benchmark").path("status").asText()).isEqualTo("BASIS_UNKNOWN");
        assertThat(result.path("points").get(1).path("nav").asText()).isEqualTo("1.000000000000000000");
        enableReturnBenchmarkBasis();
        AccountReturnView known = accountReturns.calculate(id, returnRequest("b-known", "2026-12-17", "2026-12-18"));
        result = objectMapper.readTree(known.resultJson());
        assertThat(result.path("benchmark").path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(result.path("benchmark").path("seriesType").asText()).isEqualTo("PRICE_INDEX");
        assertThat(result.path("benchmark").path("benchmarkReturn").asText()).isEqualTo("0.050000000000000000");
        assertThat(result.path("benchmark").path("excessReturn").asText()).isEqualTo("-0.050000000000000000");
        assertThat(result.path("benchmark").path("sourceEvidence")).hasSize(3);
        SERVICES.marketJdbc().update("DELETE FROM price_index WHERE trade_date='2026-12-18'");
        result = objectMapper.readTree(accountReturns.calculate(id, returnRequest("b-missing", "2026-12-17", "2026-12-18")).resultJson());
        assertThat(result.path("benchmark").path("status").asText()).isEqualTo("UNAVAILABLE");
        SERVICES.marketJdbc().update("INSERT INTO price_index SELECT * FROM price_index WHERE trade_date='2026-12-17'");
        result = objectMapper.readTree(accountReturns.calculate(id, returnRequest("b-duplicate", "2026-12-17", "2026-12-18")).resultJson());
        assertThat(result.path("benchmark").path("status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(accountReturns.get(id, known.id()).resultJson()).isEqualTo(known.resultJson());
        SERVICES.analyticsJdbc().update("DELETE FROM md_market_asset_index");
        result = objectMapper.readTree(accountReturns.calculate(id,
            returnRequest("b-identity-unavailable", "2026-12-17", "2026-12-18")).resultJson());
        assertThat(result.path("benchmark").path("status").asText()).isEqualTo("UNAVAILABLE");
        assertThat(result.path("summary").path("intervalReturn").asText()).isEqualTo("0.000000000000000000");
    }

    /** 同键并发只保存一份；Python/SQL失败均无成功记录，恢复同键可重试。 */
    @Test
    void accountReturnsIdempotencyConcurrentRequestsAndFailuresAreAtomic() throws Exception {
        String id = hCreate("returns-atomic", "1000.00", null).id();
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        closeDaily(id, snapshotRequest("a17", "2026-12-17"));
        AccountReturnRequest request = returnRequest("r-atomic", "2026-12-17", "2026-12-17");
        Path flag = SERVICES.directory.resolve("h-returns-fail");
        Files.writeString(flag, "503");
        try {
            assertThatThrownBy(() -> accountReturns.calculate(id, request)).hasMessageContaining("收益计算暂不可用");
            assertThat(accountReturns.page(id, 1, 20).total()).isZero();
        } finally {
            Files.delete(flag);
        }
        SERVICES.portfolioJdbc().execute("CREATE TRIGGER h_fail_return BEFORE INSERT ON research_account_return FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture rejection'");
        try {
            assertThatThrownBy(() -> accountReturns.calculate(id, request)).isInstanceOf(RuntimeException.class);
            assertThat(accountReturns.page(id, 1, 20).total()).isZero();
            assertThat(accountService.get(id).cash()).isEqualTo("1000.00");
        } finally {
            SERVICES.portfolioJdbc().execute("DROP TRIGGER h_fail_return");
        }
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<AccountReturnView>> futures = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                futures.add(pool.submit(() -> accountReturns.calculate(id, request)));
            }
            String identity = futures.get(0).get().id();
            for (Future<AccountReturnView> future : futures) {
                assertThat(future.get().id()).isEqualTo(identity);
            }
            assertThat(accountReturns.page(id, 1, 20).total()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        assertThatThrownBy(() -> accountReturns.calculate(id, returnRequest("r-atomic", "2026-12-17", "2026-12-18"))).hasMessageContaining("其他区间");
        assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_account_event WHERE account_id=?", Integer.class, id)).isEqualTo(1);
    }

    /** HTTP拒绝伪造归属/价格、超范围日期与分页；历史账号无普通收益入口。 */
    @Test
    void accountReturnsHttpScopeStrictRequestsAndUnavailableCalendarAreEnforced() {
        String id = hCreate("returns-http", "1000.00", null).id();
        TIME.set(Instant.parse("2026-12-17T06:59:59.999Z"));
        assertThatThrownBy(() -> accountReturns.calculate(id, returnRequest("before-close", "2026-12-17", "2026-12-17"))).hasMessageContaining("尚未闭市");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        closeDaily(id, snapshotRequest("h17", "2026-12-17"));
        AccountReturnView saved = accountReturns.calculate(id, returnRequest("h-good", "2026-12-17", "2026-12-17"));
        String other = hCreate("returns-other", "50.00", null).id();
        assertThat(http.getForObject(accountUrl("/" + other + "/returns/" + saved.id()), ApiResponse.class).code()).isEqualTo(40401);
        SERVICES.portfolioJdbc().update("UPDATE research_account SET owner_id='OTHER' WHERE id=?", other);
        assertThat(http.getForObject(accountUrl("/" + other + "/returns"), ApiResponse.class).code()).isEqualTo(40401);
        assertThat(http.postForEntity(accountUrl("/" + id + "/returns"), Map.of("eventId", "forged", "startDate", "2026-12-17", "endDate", "2026-12-17", "shares", "1"), ApiResponse.class).getStatusCodeValue()).isEqualTo(400);
        assertThat(http.getForEntity(accountUrl("/" + id + "/returns?pageSize=101"), ApiResponse.class).getStatusCodeValue()).isEqualTo(400);
        assertThatThrownBy(() -> accountReturns.calculate(id, returnRequest("too-long", "2025-01-01", "2026-12-17"))).hasMessageContaining("366");
        AccountService.HistoricalContext context = new AccountService.HistoricalContext(
            "returns-task", "returns-attempt", OffsetDateTime.parse("2026-12-17T15:00:00+08:00"));
        String historical = accountService.initializeHistorical(context, new AccountCreateRequest(
            "returns-historical", "RETURNS-HISTORICAL", "历史", null, "100.00", null)).id();
        assertThat(http.getForObject(accountUrl("/" + historical + "/returns"), ApiResponse.class).code()).isEqualTo(40401);
        assertThat(http.postForObject(accountUrl("/" + historical + "/returns"), returnRequest("history-forged", "2026-12-17", "2026-12-17"), ApiResponse.class).code()).isEqualTo(40401);
        SERVICES.analyticsJdbc().update("DELETE FROM md_market_trade_cal WHERE cal_date='2026-12-17'");
        assertThatThrownBy(() -> accountReturns.calculate(id, returnRequest("no-calendar", "2026-12-17", "2026-12-17"))).hasMessageContaining("日历不完整");
        assertThat(accountReturns.get(id, saved.id()).id()).isEqualTo(saved.id());
    }

    /** 原份额18位经过Java JSON/Python/SQL链保持精度，不经double丢失尾数。 */
    @Test
    void accountReturnsPreservesFractionalOriginalShares() throws Exception {
        String id = snapshotPendingAccount("returns-fractional");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11,pre_close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        closeDaily(id, snapshotRequest("f17", "2026-12-17"));
        TIME.set(Instant.parse("2026-12-18T01:14:00Z"));
        assertThat(accountService.cashFlow(id, hFlow("fractional", "DEPOSIT", "1.00")).shares()).isEqualTo("1000.990099009900990099");
        TIME.set(Instant.parse("2026-12-18T07:00:00Z"));
        closeDaily(id, snapshotRequest("f18", "2026-12-18"));
        AccountReturnView saved = accountReturns.calculate(id, returnRequest("fractional", "2026-12-17", "2026-12-18"));
        assertThat(saved.inputJson()).contains("1000.990099009900990099");
        JsonNode result = objectMapper.readTree(saved.resultJson());
        assertThat(result.path("points").get(1).path("shares").asText()).isEqualTo("1000.990099009900990099");
        assertThat(result.path("points").get(1).path("nav").asText()).isEqualTo("1.010000000000000000");
        assertThat(result.path("summary").path("intervalReturn").asText()).isEqualTo("0.010000000000000000");
        assertThat(result.path("summary").path("intervalInvestmentPnl").asText()).isEqualTo("10.00");
    }

    /** 选定两天的真实原收益输入请求。 */
    /** G5同一账户HTTP闭环：外部流不造收益，分红送转后清仓仍保留原盈亏。 */
    @Test
    void accountD2FullLifecycleReconcilesActionsLiquidationSnapshotsAndReturns() throws Exception {
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=10,pre_close=9.5454545455 WHERE full_symbol='600000.SH' AND trade_date='2026-12-18'");
        SERVICES.marketJdbc().update("UPDATE price_stock SET close=10,pre_close=10 WHERE full_symbol='600000.SH' AND trade_date='2026-12-22'");
        Files.writeString(SERVICES.directory.resolve("events.json"), "[{\"ts_code\":\"600000.SH\",\"end_date\":\"20251231\","
            + "\"ex_date\":\"20261218\",\"div_proc\":\"实施\",\"cash_div_tax\":\"0.5\",\"stk_div\":\"0.1\","
            + "\"stk_bo_rate\":\"1.0\",\"stk_co_rate\":\"0.0\",\"imp_ann_date\":\"20261217\"}]");
        String id = hCreate("d2-lifecycle", "1000.00", null).id();
        var submitted = http.postForObject(accountUrl("/" + id + "/orders"),
            hOrder(id, "d2-buy", "600000.SH", "BUY", "10", accountService.get(id).version()), ApiResponse.class);
        assertThat(submitted.code()).isZero();
        assertThat(accountService.get(id).frozen()).isEqualTo("100.00");
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        TIME.set(Instant.parse("2026-12-17T07:00:00Z"));
        AccountSnapshotView first = closeDaily(id, snapshotRequest("d2-s17", "2026-12-17"));
        assertThat(first.totalAssets()).isEqualTo("1010.00");
        TIME.set(Instant.parse("2026-12-18T01:14:00Z"));
        for (String direction : List.of("DEPOSIT", "WITHDRAW")) {
            ApiResponse<?> flow = http.postForObject(accountUrl("/" + id + "/cash-flows"),
                hFlow("d2-" + direction, direction, "101.00"), ApiResponse.class);
            assertThat(flow.code()).isZero();
            assertThat(objectMapper.convertValue(flow.data(), AccountView.class).shares())
                .isEqualTo("DEPOSIT".equals(direction) ? "1100.000000000000000000" : "1000.000000000000000000");
        }
        TIME.set(Instant.parse("2026-12-18T07:00:00Z"));
        AccountSnapshotView actionDay = closeDaily(id, snapshotRequest("d2-s18", "2026-12-18"));
        assertThat(actionDay.cash()).isEqualTo("905.00");
        assertThat(actionDay.marketValue()).isEqualTo("110.00");
        assertThat(actionDay.totalAssets()).isEqualTo("1015.00");
        assertThat(accountOrders.corporateActions(id, 1, 20).total()).isEqualTo(1);
        ApiResponse<?> sellResponse = http.postForObject(accountUrl("/" + id + "/orders"),
            hOrder(id, "d2-sell", "600000.SH", "SELL", "11", accountService.get(id).version()), ApiResponse.class);
        assertThat(sellResponse.code()).isZero();
        // 截止后提交的委托归下一交易日，不改变已完成日终。
        assertThat(accountSnapshots.get(id, actionDay.id()).status()).isEqualTo("VALID");
        TIME.set(Instant.parse("2026-12-22T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        TIME.set(Instant.parse("2026-12-22T07:00:00Z"));
        AccountSnapshotView last = closeDaily(id, snapshotRequest("d2-s22", "2026-12-22"));
        assertThat(last.cash()).isEqualTo("1015.00");
        assertThat(last.marketValue()).isEqualTo("0.00");
        assertThat(last.positions()).isEmpty();
        AccountReturnRequest request = returnRequest("d2-returns", "2026-12-17", "2026-12-22");
        ApiResponse<?> returnResponse = http.postForObject(accountUrl("/" + id + "/returns"), request, ApiResponse.class);
        assertThat(returnResponse.code()).isZero();
        AccountReturnView original = objectMapper.convertValue(returnResponse.data(), AccountReturnView.class);
        var result = objectMapper.readTree(original.resultJson());
        assertThat(result.path("summary").path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(result.path("summary").path("intervalReturn").asText()).isEqualTo("0.015000000000000000");
        assertThat(result.path("summary").path("intervalNetFlow").asText()).isEqualTo("0.00");
        assertThat(result.path("summary").path("intervalInvestmentPnl").asText()).isEqualTo("15.00");
        assertThat(result.path("points").get(0).path("nav").asText()).isEqualTo("1.010000000000000000");
        assertThat(result.path("points").get(1).path("nav").asText()).isEqualTo("1.015000000000000000");
        var end = result.path("points").get(2);
        assertThat(end.path("investmentPnl").asText()).isEqualTo("15.00");
        assertThat(end.path("realizedPnl").asText()).isEqualTo("10.00");
        assertThat(end.path("dividends").asText()).isEqualTo("5.00");
        assertThat(end.path("fees").asText()).isEqualTo("0.00");
        assertThat(end.path("reconciliationDifference").asText()).isEqualTo("0.00");
        assertThat(accountService.reconcile(id).consistent()).isTrue();
        JdbcTemplate sql = SERVICES.portfolioJdbc();
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_action WHERE account_id=?", Integer.class, id)).isEqualTo(1);
        assertThat(sql.queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=? AND status='FILLED'", Integer.class, id)).isEqualTo(2);
        assertThat(sql.queryForObject("SELECT quantity FROM research_account_position WHERE account_id=?", BigDecimal.class, id)).isEqualByComparingTo("0");
        assertThat(sql.queryForObject("SELECT result_json FROM research_account_return WHERE id=?", String.class, original.id())).isEqualTo(original.resultJson());
        Map<String, List<Map<String, Object>>> hBeforeAnalysis = h08Facts();
        JsonNode accountAnalysis = h08Analyze(id, original.id(), "h08-lifecycle");
        assertThat(accountAnalysis.at("/result/contributions/contributionSum").asText()).isEqualTo("15.00");
        assertThat(accountAnalysis.at("/result/contributions/reconciled").asBoolean()).isTrue();
        assertThat(accountAnalysis.at("/result/contributions/members/0/netInvestmentCash").asText()).isEqualTo("15.00");
        assertThat(h08Facts()).isEqualTo(hBeforeAnalysis);
        writeAccountAcceptance("lifecycle", Map.of("accountId", id, "snapshotIds", List.of(first.id(), actionDay.id(), last.id()),
            "returnId", original.id(), "result", result, "sqlReconciled", true));
        long calls = SERVICES.providerCalls();
        AnalyticsQuerySlice.failRequests = true;
        Files.writeString(SERVICES.directory.resolve("h-returns-fail"), "503");
        try {
            SERVICES.marketJdbc().update("DELETE FROM price_stock");
            ApiResponse<?> reloaded = http.getForObject(accountUrl("/" + id + "/returns/" + original.id()), ApiResponse.class);
            assertThat(reloaded.code()).isZero();
            assertThat(objectMapper.convertValue(reloaded.data(), AccountReturnView.class)).isEqualTo(original);
            assertThat(accountReturns.calculate(id, request)).isEqualTo(original);
            assertThat(accountSnapshots.get(id, first.id()).totalAssets()).isEqualTo("1010.00");
            assertThat(accountSnapshots.get(id, last.id()).totalAssets()).isEqualTo("1015.00");
            assertThat(SERVICES.providerCalls()).isEqualTo(calls);
        } finally {
            AnalyticsQuerySlice.failRequests = false;
            Files.delete(SERVICES.directory.resolve("h-returns-fail"));
        }
    }

    /** 卖单没有现金预留，但有待处理委托时仍不能停用账户。 */
    @Test
    void accountD2PendingSellPreventsDisableUntilCancelled() {
        String id = hCreate("d2-stop-sell", "1000.00", null).id();
        accountOrders.submit(id, hOrder(id, "stop-buy", "600000.SH", "BUY", "10", accountService.get(id).version()));
        TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        TIME.set(Instant.parse("2026-12-17T01:16:00Z"));
        accountOrders.submit(id, hOrder(id, "stop-sell", "600000.SH", "SELL", "5", accountService.get(id).version()));
        var before = accountService.get(id);
        assertThat(before.frozen()).isEqualTo("0.00");
        ApiResponse<?> rejected = http.postForObject(accountUrl("/" + id + "/status"),
            new AccountStatusRequest(before.version(), false), ApiResponse.class);
        assertThat(rejected.code()).isEqualTo(40901);
        assertThat(accountService.get(id)).isEqualTo(before);
        assertThat(accountOrders.positions(id, 1, 20).records()).singleElement()
            .extracting(AccountPositionView::availableQuantity).isEqualTo("5.000000000000000000");
        accountOrders.cancel(id, "stop-sell");
        ApiResponse<?> stopped = http.postForObject(accountUrl("/" + id + "/status"),
            new AccountStatusRequest(accountService.get(id).version(), false), ApiResponse.class);
        assertThat(stopped.code()).isZero();
        assertThat(accountService.get(id).status()).isEqualTo("DISABLED");
        assertThat(accountService.reconcile(id).consistent()).isTrue();
    }

    /** 只回放已另行live核验的来源原行；服务/SQL真实，供应商边界仍明确为回放。 */
    @Test
    void accountD2ObservedSourceReplayDoesNotCreditExDateBuyer() throws Exception {
        Path sample = Path.of("../../../docs/acceptance/h-d2-source-sample.json");
        var source = objectMapper.readTree(Files.readString(sample));
        assertThat(source.path("assetCode").asText()).isEqualTo("600000.SH");
        assertThat(source.path("observedAt").asText()).startsWith("2026-12-23");
        SERVICES.marketJdbc().update("DELETE FROM price_stock");
        for (var entry : source.path("datasetRows")) {
            if (!List.of("2026-07-15", "2026-07-16", "2026-07-17").contains(entry.path("date").asText())) continue;
            assertThat(entry.path("rows")).hasSize(1);
            var row = entry.path("rows").get(0);
            SERVICES.marketJdbc().update("INSERT INTO price_stock VALUES (?,?,?,?)", row.path("full_symbol").asText(),
                row.path("trade_date").asText(), row.path("close").asText(), row.path("pre_close").asText());
        }
        Files.writeString(SERVICES.directory.resolve("events.json"), source.path("checks").get(0).path("events").toString());
        JdbcTemplate calendar = SERVICES.analyticsJdbc();
        LocalDate previous = LocalDate.parse("2026-07-14");
        for (LocalDate day = LocalDate.parse("2026-07-15");
                !day.isAfter(LocalDate.parse("2026-07-17")); day = day.plusDays(1)) {
            calendar.update("INSERT INTO md_market_trade_cal(cal_date,is_open,pretrade_date) VALUES (?,1,?)", day, previous);
            previous = day;
        }
        TIME.set(Instant.parse("2026-07-16T01:14:00Z"));
        String id = hCreate("d2-source-replay", "1000.00", null).id();
        AccountOrderView buy = accountOrders.submit(id, hOrder(id, "observed-buy", "600000.SH", "BUY", "10", accountService.get(id).version()));
        assertThat(buy.effectiveDate()).isEqualTo("2026-07-16");
        TIME.set(Instant.parse("2026-07-16T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        assertThat(accountService.get(id).cash()).isEqualTo("911.10");
        assertThat(accountOrders.corporateActions(id, 1, 20).total()).isZero();
        TIME.set(Instant.parse("2026-07-16T07:00:00Z"));
        AccountSnapshotView first = closeDaily(id, snapshotRequest("observed-16", "2026-07-16"));
        assertThat(first.totalAssets()).isEqualTo("999.60");
        assertThat(first.positions()).singleElement().extracting(AccountSnapshotView.Position::sourceDate).isEqualTo("2026-07-16");
        accountOrders.submit(id, hOrder(id, "observed-sell", "600000.SH", "SELL", "10", accountService.get(id).version()));
        accountSnapshots.correct(id, first.id(), new AccountSnapshotCorrectionRequest("observed-refresh16", "补入未来委托冻结水位"));
        TIME.set(Instant.parse("2026-07-17T01:15:00Z"));
        assertThat(accountOrders.processDueOrders()).isEqualTo(1);
        TIME.set(Instant.parse("2026-07-17T07:00:00Z"));
        AccountSnapshotView last = closeDaily(id, snapshotRequest("observed-17", "2026-07-17"));
        assertThat(last.totalAssets()).isEqualTo("999.60");
        AccountReturnView saved = accountReturns.calculate(id, returnRequest("observed-returns", "2026-07-16", "2026-07-17"));
        var result = objectMapper.readTree(saved.resultJson());
        assertThat(result.path("summary").path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(result.path("summary").path("intervalReturn").asText()).isEqualTo("-0.000400000000000000");
        var point = result.path("points").get(1);
        assertThat(point.path("nav").asText()).isEqualTo("0.999600000000000000");
        assertThat(point.path("investmentPnl").asText()).isEqualTo("-0.40");
        assertThat(point.path("realizedPnl").asText()).isEqualTo("-0.40");
        assertThat(point.path("dividends").asText()).isEqualTo("0.00");
        assertThat(point.path("reconciliationDifference").asText()).isEqualTo("0.00");
        assertThat(accountService.reconcile(id).consistent()).isTrue();
        writeAccountAcceptance("source-replay", Map.of("accountId", id, "snapshotIds", List.of(first.id(), last.id()),
            "returnId", saved.id(), "result", result, "sqlReconciled", true, "sourceMode", "OBSERVED_REPLAY"));
    }

    /** 可选导出已断言的隔离原事实，供阶段证据保留ID；默认测试不写仓库。 */
    private void writeAccountAcceptance(String name, Map<?, ?> evidence) throws Exception {
        String output = System.getProperty("account.acceptance.output");
        if (output != null) {
            Path directory = Path.of(output);
            Files.createDirectories(directory);
            Files.writeString(directory.resolve(name + ".json"), objectMapper.writeValueAsString(evidence));
        }
    }

    private AccountReturnRequest returnRequest(String event, String start, String end) {
        return new AccountReturnRequest(event, LocalDate.parse(start), LocalDate.parse(end));
    }

    /** 仅在隔离fixture扩充已确认口径字段，不变更生产BD-09或采集。 */
    private void enableReturnBenchmarkBasis() {
        JdbcTemplate metadata = new JdbcTemplate(new DriverManagerDataSource(SERVICES.collectionJdbcUrl(), "root", ""));
        String schema = metadata.queryForObject("SELECT field_schema_content FROM data_type_version WHERE data_type_code='INDEX'", String.class);
        String expanded = schema.substring(0, schema.length() - 1) + ",{\"fieldCode\":\"series_type\",\"fieldType\":\"VARCHAR\"},{\"fieldCode\":\"return_basis\",\"fieldType\":\"VARCHAR\"}]";
        metadata.update("UPDATE data_type_version SET field_schema_content=? WHERE data_type_code='INDEX'", expanded);
        for (String field : List.of("series_type", "return_basis")) {
            metadata.update("INSERT INTO storage_column_mapping(storage_mapping_code,data_type_field_code,physical_column_name,created_at,updated_at) VALUES ('INDEX',?,?,NOW(),NOW())", field, field);
        }
        SERVICES.marketJdbc().update("UPDATE price_index SET series_type='PRICE_INDEX',return_basis='PRICE_RETURN'");
    }

    /** 生产入口创建待成交十股委托，快照形成负责在其事务中同步。 */
    private String snapshotPendingAccount(String code) {
        String id = hCreate(code, "1000.00", null).id();
        accountOrders.submit(id, hOrder(id, "buy-" + code, "600000.SH", "BUY", "10", accountService.get(id).version()));
        return id;
    }

    /** 快照请求只包含日期和业务幂等身份。 */
    private AccountSnapshotRequest snapshotRequest(String event, String date) {
        return new AccountSnapshotRequest(event, LocalDate.parse(date));
    }

    /** 真实Chrome→Vite→生产Gateway→H→Python→MySQL，重载后核对同一原账。 */
    @Test
    void accountBrowserUsesGatewayAndReloadsOriginalLedger() throws Exception {
        Path gatewayJar = Path.of("../../gateway-server/target/gateway-server-1.0.0-SNAPSHOT.jar").toAbsolutePath().normalize();
        assertThat(gatewayJar).exists();
        int gatewayPort = SERVICES.freePort();
        int frontendPort = SERVICES.freePort();
        Path gatewayLog = SERVICES.directory.resolve("h-gateway.log");
        ProcessBuilder gatewayBuilder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-jar", gatewayJar.toString(), "--server.address=127.0.0.1", "--server.port=" + gatewayPort,
            "--spring.cloud.gateway.globalcors.cors-configurations.[/**].allowedOrigins[0]=http://localhost:" + frontendPort,
            "--logging.level.root=ERROR");
        gatewayBuilder.environment().put("RESEARCH_SERVICE_URL", "http://127.0.0.1:" + port);
        Process gateway = gatewayBuilder.redirectErrorStream(true).redirectOutput(gatewayLog.toFile()).start();
        try {
            boolean ready = false;
            for (int attempt = 0; attempt < 200 && gateway.isAlive(); attempt++) {
                try {
                    if (http.getForEntity("http://127.0.0.1:" + gatewayPort + "/actuator/health", String.class).getStatusCodeValue() == 200) {
                        ready = true;
                        break;
                    }
                } catch (ResourceAccessException ignored) {
                    // 等待本次独立Gateway进程绑定临时端口。
                }
                Thread.sleep(100);
            }
            assertThat(ready).as(Files.readString(gatewayLog)).isTrue();
            Path result = SERVICES.directory.resolve("h-browser-result.json");
            Path log = SERVICES.directory.resolve("h-browser.log");
            Path coordination = SERVICES.directory.resolve("h-browser-clock");
            Files.createDirectories(coordination);
            ProcessBuilder browserBuilder = new ProcessBuilder("node", "--test", "tests/account-gateway.browser.cjs")
                .directory(Path.of("../../../frontend").toAbsolutePath().normalize().toFile())
                .redirectErrorStream(true).redirectOutput(log.toFile());
            browserBuilder.environment().put("ACCOUNT_GATEWAY_URL", "http://127.0.0.1:" + gatewayPort);
            browserBuilder.environment().put("ACCOUNT_E2E_RESULT_FILE", result.toString());
            browserBuilder.environment().put("ACCOUNT_E2E_COORD_DIR", coordination.toString());
            browserBuilder.environment().put("ACCOUNT_FRONTEND_PORT", Integer.toString(frontendPort));
            Process browser = browserBuilder.start();
            try {
                Path pendingMarker = coordination.resolve("order-pending");
                boolean pending = false;
                for (int attempt = 0; attempt < 600 && browser.isAlive(); attempt++) {
                    if (Files.exists(pendingMarker)) {
                        pending = true;
                        break;
                    }
                    Thread.sleep(50);
                }
                assertThat(pending).as("browser must submit a real pending order before clock advance; log: %s",
                    Files.exists(log) ? Files.readString(log) : "(not created)").isTrue();
                TIME.set(Instant.parse("2026-12-17T01:15:00Z"));
                assertThat(accountOrders.processDueOrders()).isEqualTo(1);
                Files.writeString(coordination.resolve("order-released"), "settled");
                boolean closed = false;
                boolean sourceCorrected = false;
                for (int attempt = 0; attempt < 3000 && browser.isAlive(); attempt++) {
                    if (!closed && Files.exists(coordination.resolve("snapshots-ready"))) {
                        TIME.set(Instant.parse("2026-12-17T09:30:00Z"));
                        SERVICES.marketJdbc().update("UPDATE price_stock SET close=11 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
                        String browserAccount = SERVICES.portfolioJdbc().queryForObject(
                                "SELECT id FROM research_account WHERE code='H-UI-CASH'", String.class);
                        dailyValuation.retry(browserAccount);
                        Files.writeString(coordination.resolve("snapshots-closed"), "closed");
                        closed = true;
                    }
                    if (!sourceCorrected && Files.exists(coordination.resolve("snapshot-formed"))) {
                        SERVICES.marketJdbc().update("UPDATE price_stock SET close=12 WHERE full_symbol='600000.SH' AND trade_date='2026-12-17'");
                        Files.writeString(coordination.resolve("snapshot-source-corrected"), "updated");
                        sourceCorrected = true;
                    }
                    Thread.sleep(50);
                }
                assertThat(browser.waitFor(1, TimeUnit.SECONDS)).isTrue();
                assertThat(browser.exitValue()).as(Files.readString(log)).isZero();
                assertThat(closed && sourceCorrected).isTrue();
            } finally {
                if (browser.isAlive()) {
                    browser.descendants().forEach(ProcessHandle::destroyForcibly);
                    browser.destroyForcibly().waitFor();
                }
            }
            Map<?, ?> visible = objectMapper.readValue(Files.readString(result), Map.class);
            String id = ((Map<?, ?>) visible.get("account")).get("id").toString();
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_account_event WHERE account_id=?",
                Integer.class, id)).isEqualTo(5);
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_account_order WHERE account_id=? AND status='FILLED'",
                Integer.class, id)).isEqualTo(1);
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT quantity FROM research_account_position WHERE account_id=? AND asset_code='600000.SH'",
                BigDecimal.class, id)).isEqualByComparingTo("10.000000000000000000");
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT cash FROM research_account WHERE id=?",
                BigDecimal.class, id)).isEqualByComparingTo("800.00");
            assertThat(accountService.get(id).benchmark()).isNull();
            assertThat(accountService.reconcile(id).consistent()).isTrue();
            assertThat(SERVICES.portfolioJdbc().queryForList("SELECT total_assets FROM research_account_snapshot WHERE account_id=? ORDER BY revision",
                BigDecimal.class, id)).containsExactly(new BigDecimal("910.00"), new BigDecimal("920.00"));
            assertThat(((List<?>) visible.get("snapshots"))).hasSize(2);
            assertThat(((List<?>) visible.get("returns"))).hasSize(2);
            List<String> storedReturns = SERVICES.portfolioJdbc().queryForList(
                "SELECT result_json FROM research_account_return WHERE account_id=? ORDER BY created_at,id", String.class, id);
            assertThat(storedReturns).hasSize(2);
            List<String> investmentProfits = new ArrayList<>();
            for (String stored : storedReturns) {
                investmentProfits.add(objectMapper.readTree(stored).path("points").get(0).path("investmentPnl").asText());
            }
            assertThat(investmentProfits).containsExactlyInAnyOrder("10.00", "20.00");
            writeAccountAcceptance("browser", visible);
        } finally {
            gateway.destroy();
            if (!gateway.waitFor(10, TimeUnit.SECONDS)) {
                gateway.destroyForcibly().waitFor();
            }
        }
    }

    /** Python实际HTTP不可用不留下半笔初始资金/流水，同键恢复后可提交。 */
    @Test
    void accountCalculationHttpFailureRollsBackCreationAndCashFlow() throws Exception {
        String id = hCreate("h-http-failure", "1000.00", null).id();
        Path flag = SERVICES.directory.resolve("h-fail");
        Files.writeString(flag, "503");
        try {
            assertThatThrownBy(() -> accountService.cashFlow(id, hFlow("unavailable", "DEPOSIT", "200.00")))
                .isInstanceOf(BusinessException.class);
            ApiResponse<?> response = http.postForObject(accountUrl(""), Map.of("eventId", "failed-create",
                "code", "HTTP-FAILED", "name", "失败", "initialCash", "1000.00"), ApiResponse.class);
            assertThat(response.code()).isEqualTo(50301);
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_account WHERE code='HTTP-FAILED'",
                Integer.class)).isZero();
            assertThat(accountService.get(id).cash()).isEqualTo("1000.00");
            assertThat(accountService.ledger(id, 1, 20).total()).isEqualTo(1);
        } finally {
            Files.deleteIfExists(flag);
        }
        accountService.cashFlow(id, hFlow("unavailable", "DEPOSIT", "200.00"));
        assertThat(accountService.get(id).cash()).isEqualTo("1200.00");
    }

    /** 并发同一初始化最终只建一个账户，日常HTTP拒绝自证历史归属和JSON数字。 */
    @Test
    void accountConcurrentInitializationAndUnauthorizedFieldsAreRejected() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<ApiResponse>> requests = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                requests.add(pool.submit(() -> http.postForObject(accountUrl(""), Map.of("eventId", "h-concurrent-create",
                    "code", "H-CREATE-RACE", "name", "创建竞争", "initialCash", "1000.00"), ApiResponse.class)));
            }
            for (Future<ApiResponse> request : requests) {
                assertThat(request.get().code()).isZero();
            }
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_account WHERE code='H-CREATE-RACE'",
                Integer.class)).isEqualTo(1);
            assertThat(SERVICES.portfolioJdbc().queryForObject("SELECT COUNT(*) FROM research_account_event", Integer.class)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        for (String field : List.of("ownerId", "accountType", "managementMode", "taskId", "cash", "shares")) {
            assertThat(http.postForObject(accountUrl(""), Map.of("eventId", "bad-field", "code", "FORGED", "name", "越界",
                "initialCash", "1.00", field, "FORGED"), ApiResponse.class).code()).isEqualTo(40001);
        }
        assertThat(http.postForObject(accountUrl(""), Map.of("eventId", "bad-number", "code", "NUMERIC", "name", "数值",
            "initialCash", 1.01), ApiResponse.class).code()).isEqualTo(40001);
    }

    /** 真实A响应中的重复身份及HTTP故障不能写入伪基准；无基准不调用A。 */
    @Test
    void accountBenchmarkAmbiguityAndUnavailableRollBackEdits() {
        AccountView account = hCreate("h-benchmark", "100.00", "000300.SH");
        JdbcTemplate db = SERVICES.analyticsJdbc();
        db.execute("ALTER TABLE md_market_asset_index DROP INDEX uk_md_stock_business_key");
        try {
            db.update("INSERT INTO md_market_asset_index(asset_code,asset_name) VALUES ('000300.SH','重复身份')");
            assertThat(http.postForObject(accountUrl(""), Map.of("eventId", "duplicate-index", "code", "DUPLICATE-INDEX",
                "name", "重复", "initialCash", "1.00", "benchmarkCode", "000300.SH"), ApiResponse.class).code()).isEqualTo(40001);
            assertThatThrownBy(() -> accountService.update(account.id(),
                new AccountUpdateRequest(account.version(), "不可保存", null, "000300.SH")))
                .isInstanceOf(BusinessException.class);
            assertThat(accountService.get(account.id())).isEqualTo(account);
        } finally {
            db.update("DELETE FROM md_market_asset_index WHERE asset_name='重复身份'");
            db.execute("ALTER TABLE md_market_asset_index ADD UNIQUE KEY uk_md_stock_business_key(asset_code)");
        }
        String independent = hCreate("h-without-a", "50.00", null).id();
        AnalyticsQuerySlice.failRequests = true;
        try {
            assertThatThrownBy(() -> accountService.cashFlow(independent, hFlow("without-a", "DEPOSIT", "10.00")))
                    .isInstanceOf(BusinessException.class);
            assertThat(accountService.get(independent).cash()).isEqualTo("50.00");
            assertThat(http.postForObject(accountUrl(""), Map.of("eventId", "a-unavailable", "code", "A-FAILED",
                "name", "不可用", "initialCash", "1.00", "benchmarkCode", "000300.SH"), ApiResponse.class).code()).isEqualTo(50301);
            assertThatThrownBy(() -> accountService.update(account.id(),
                new AccountUpdateRequest(account.version(), "不可保存", null, "000300.SH")))
                .isInstanceOf(BusinessException.class);
            assertThat(accountService.get(account.id())).isEqualTo(account);
            assertThat(SERVICES.portfolioJdbc().queryForObject(
                "SELECT COUNT(*) FROM research_account WHERE code IN ('A-FAILED','DUPLICATE-INDEX')", Integer.class)).isZero();
        } finally {
            AnalyticsQuerySlice.failRequests = false;
        }
    }

    /** 同预留并发幂等；释放与结算竞争只能有一笔终态事实。 */
    @Test
    void accountConcurrentReservationsAndFinalizationAreSerialized() throws Exception {
        String id = hCreate("h-reservation-race", "1000.00", null).id();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<AccountView>> requests = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                requests.add(pool.submit(() -> accountService.reserve(id, "same-reserve", "order-race", "100.00")));
            }
            for (Future<AccountView> request : requests) {
                assertThat(request.get().frozen()).isEqualTo("100.00");
            }
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Boolean>> completions = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                int index = i;
                completions.add(pool.submit(() -> {
                    start.await();
                    try {
                        if (index % 2 == 0) {
                            accountService.release(id, "release-" + index, "order-race");
                        } else {
                            accountService.settle(id, "settle-" + index, "order-race", "80.00");
                        }
                        return true;
                    } catch (BusinessException rejected) {
                        return false;
                    }
                }));
            }
            start.countDown();
            int succeeded = 0;
            for (Future<Boolean> completion : completions) {
                if (completion.get()) {
                    succeeded++;
                }
            }
            assertThat(succeeded).isEqualTo(1);
            assertThat(accountService.get(id).frozen()).isEqualTo("0.00");
            assertThat(accountService.get(id).cash()).isIn("1000.00", "920.00");
            assertThat(accountService.get(id).shares()).isEqualTo("1000.000000000000000000");
            assertThat(accountService.ledger(id, 1, 20).total()).isEqualTo(3);
            assertThat(accountService.reconcile(id).consistent()).isTrue();
        } finally {
            pool.shutdownNow();
        }
    }

    /** 日常主档HTTP辅助，返回真实服务写入结果。 */
    private AccountOrderRequest hOrder(String id, String event, String code, String side, String quantity, Long version) {
        AccountOrderRequest input = new AccountOrderRequest(event, code, side, quantity, version);
        return new AccountOrderRequest(event, code, side, quantity, version, accountOrders.preview(id, input).fingerprint());
    }

    private AccountView hCreate(String code, String initial, String benchmark) {
        Map<String, Object> request = new HashMap<>(Map.of("eventId", "create-" + code,
            "code", code, "name", code, "initialCash", initial));
        if (benchmark != null) {
            request.put("benchmarkCode", benchmark);
        }
        ApiResponse<?> response = http.postForObject(accountUrl(""), request, ApiResponse.class);
        assertThat(response.code()).as(response.message()).isZero();
        return objectMapper.convertValue(response.data(), AccountView.class);
    }

    /** 固定已知输入，避免期望值镜像实现算法。 */
    private AccountCashFlowRequest hFlow(String event, String direction, String amount) {
        return new AccountCashFlowRequest(event, direction, amount, "资金测试");
    }

    /** H接口路径不复用P主档路径。 */
    private String accountUrl(String suffix) {
        return "http://127.0.0.1:" + port + "/api/v1/research/accounts" + suffix;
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
        private static volatile boolean failRequests;
        private static final AtomicInteger requestCount = new AtomicInteger();

        /** 仅测试边界注入HTTP失败；正常请求仍执行生产Controller/Service/Mapper。 */
        @Bean
        FilterRegistrationBean<Filter> accountDependencyFailureFilter() {
            FilterRegistrationBean<Filter> registration =
                new FilterRegistrationBean<>();
            registration.setFilter((request, response, chain) -> {
                requestCount.incrementAndGet();
                if (failRequests) {
                    ((HttpServletResponse) response).sendError(503);
                } else {
                    chain.doFilter(request, response);
                }
            });
            return registration;
        }
        @Bean
        SourceBindingService sourceBindingService() { return Mockito.mock(SourceBindingService.class); }
        @Bean
        MasterDataPublishApplicationService publishApplicationService() {
            return Mockito.mock(MasterDataPublishApplicationService.class);
        }
        @Bean
        CollectionDatasetMetadataClient collectionDatasetMetadataClient() {
            return Mockito.mock(CollectionDatasetMetadataClient.class);
        }
    }

    /** M生产Dataset元数据查询切片；实际Mapper和SQL，不使用元数据HTTP桩。 */
    @TestConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @MapperScan(basePackages = "com.exchange.platform.collection.mapper")
    @Import({DatasetController.class,
        DatasetServiceImpl.class})
    static class CollectionQuerySlice { }

    /** 进程级隔离服务；无Docker依赖、无业务库连接、数据目录在临时路径。 */
    private static final class IsolatedServices implements AutoCloseable {
        private final Path directory;
        private final Process mysql;
        private final Process redis;
        private final int mysqlPort;
        private final int redisPort;
        private final ConfigurableApplicationContext analytics;
        private final ConfigurableApplicationContext collection;
        private final Process python;
        private final int pythonPort;

        /** 初始化临时空库和仅监听回环地址的服务。 */
        private IsolatedServices() {
            try {
                directory = Files.createTempDirectory("p01-isolated-");
                Path data = Files.createDirectory(directory.resolve("mysql"));
                Process initialize = new ProcessBuilder("mysqld", "--no-defaults", "--initialize-insecure",
                    "--datadir=" + data, "--log-error=" + directory.resolve("init.log"))
                    .redirectErrorStream(true).redirectOutput(directory.resolve("init.out").toFile()).start();
                if (!initialize.waitFor(30, TimeUnit.SECONDS) || initialize.exitValue() != 0) {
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
                    statement.execute("CREATE DATABASE p04_collection_test CHARACTER SET utf8mb4");
                    statement.execute("CREATE DATABASE type_exchange_data CHARACTER SET utf8mb4");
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
                initializeValuationFixtures();
                Files.writeString(directory.resolve("events.json"), "[]");
                Files.writeString(directory.resolve("suspensions.json"), "[]");
                pythonPort = freePort();
                ProcessBuilder pythonBuilder = new ProcessBuilder(
                    "/home/deyam/anaconda3/envs/py311/bin/python", "-m", "uvicorn", "tests.portfolio_http_fixture:app",
                    "--host", "127.0.0.1", "--port", String.valueOf(pythonPort), "--log-level", "warning");
                pythonBuilder.directory(Path.of("../../../data-server").toAbsolutePath().normalize().toFile());
                Map<String, String> environment = pythonBuilder.environment();
                environment.put("P04_FIXTURE_DIRECTORY", directory.toString());
                for (String key : List.of("BASIC_DATA_URI", "EXCHANGE_DATA_URI", "FINANCE_DATA_URI")) {
                    environment.put(key, "mysql+aiomysql://root@127.0.0.1:" + mysqlPort + "/type_exchange_data");
                }
                environment.put("TUSHARE_TOKEN", "fixture-only-no-external-calls");
                python = pythonBuilder.redirectErrorStream(true).redirectOutput(directory.resolve("python.log").toFile()).start();
                waitForPython();
                collection = new SpringApplicationBuilder(CollectionQuerySlice.class).run(
                    "--server.address=127.0.0.1", "--server.port=0", "--spring.config.name=p04-isolated-m",
                    "--spring.datasource.dynamic.enabled=false", "--spring.datasource.url=" + collectionJdbcUrl(),
                    "--spring.datasource.username=root", "--spring.datasource.password=", "--spring.flyway.enabled=false",
                    "--spring.cache.type=none", "--spring.redis.host=127.0.0.1", "--spring.redis.port=" + redisPort,
                    "--mybatis-plus.configuration.default-enum-type-handler=com.baomidou.mybatisplus.core.handlers.MybatisEnumTypeHandler",
                    "--logging.level.root=ERROR");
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

        /** M与行情均为本进程新建独立schema。 */
        private String collectionJdbcUrl() {
            return "jdbc:mysql://127.0.0.1:" + mysqlPort + "/p04_collection_test?useSSL=false&serverTimezone=UTC";
        }

        /** P真实Feign读取M生产控制器/服务。 */
        private String collectionUrl() {
            return "http://127.0.0.1:" + ((ServletWebServerApplicationContext) collection).getWebServer().getPort();
        }

        /** Python使用独立回环动态端口。 */
        private String pythonUrl() {
            return "http://127.0.0.1:" + pythonPort;
        }

        /** 只初始化此次查询切片真实使用的M迁移与一次性行情表。 */
        private void initializeValuationFixtures() throws Exception {
            ResourceDatabasePopulator schema = new ResourceDatabasePopulator();
            for (String migration : List.of("V4__create_data_type_version_table.sql", "V10__create_task_template_version_table.sql",
                    "V15__create_execution_config_snapshot_table.sql", "V12__create_storage_mapping_table.sql",
                    "V13__create_storage_column_mapping_table.sql", "V17__create_dataset_table.sql", "V22__create_data_source_table.sql",
                    "V25__alter_dataset_for_management.sql", "V26__create_dataset_metadata_table.sql",
                    "V27__alter_storage_mapping_add_dataset_fields.sql",
                    "V28__alter_execution_snapshot_add_dataset_code.sql",
                    "V31__add_dataset_asset_type.sql")) {
                schema.addScript(new FileSystemResource("../../data-collection/data-collection-server/src/main/resources/db/migration/" + migration));
            }
            schema.execute(new DriverManagerDataSource(collectionJdbcUrl(), "root", ""));
            JdbcTemplate market = marketJdbc();
            market.execute("CREATE TABLE price_stock(full_symbol VARCHAR(64),trade_date DATE,close DECIMAL(22,10),pre_close DECIMAL(22,10))");
            market.execute("CREATE TABLE price_index(full_symbol VARCHAR(64),trade_date DATE,close DECIMAL(22,10),previous_close DECIMAL(22,10),series_type VARCHAR(32),return_basis VARCHAR(32))");
        }

        /** 独立预期行情/元数据，可在测试中更正或删除以验证补算。 */
        private void resetValuationData() throws Exception {
            Files.writeString(directory.resolve("events.json"), "[]");
            Files.writeString(directory.resolve("suspensions.json"), "[]");
            Files.writeString(directory.resolve("provider-calls.txt"), "");
            JdbcTemplate market = marketJdbc();
            market.update("DELETE FROM price_stock");
            market.update("DELETE FROM price_index");
            for (String[] row : List.of(new String[]{"600000.SH", "2026-12-16", "10", "10"},
                    new String[]{"600000.SH", "2026-12-17", "10.1", "10"},
                    new String[]{"600000.SH", "2026-12-18", "10.201", "10.1"},
                    new String[]{"600000.SH", "2026-12-22", "10.201", "10.201"},
                    new String[]{"000001.SZ", "2026-12-16", "20", "20"},
                    new String[]{"000001.SZ", "2026-12-17", "20.1", "20"},
                    new String[]{"000001.SZ", "2026-12-18", "20.2005", "20.1"},
                    new String[]{"000001.SZ", "2026-12-22", "20.2005", "20.2005"})) {
                market.update("INSERT INTO price_stock VALUES (?,?,?,?)", (Object[]) row);
            }
            market.update("INSERT INTO price_index(full_symbol,trade_date,close,previous_close) VALUES ('000300.SH','2026-12-16',1000,1000),('000300.SH','2026-12-17',1020,1000)");
            JdbcTemplate m = new JdbcTemplate(new DriverManagerDataSource(collectionJdbcUrl(), "root", ""));
            for (String table : List.of("dataset_metadata", "dataset", "storage_column_mapping", "storage_mapping", "data_source_config", "data_type_version")) {
                m.update("DELETE FROM " + table);
            }
            m.update("INSERT INTO data_source_config(data_source_code,data_source_name,data_source_type,host,port,username,password,database_name,status,created_at,updated_at) VALUES ('FIXTURE','隔离','MYSQL','127.0.0.1',?,'root','','type_exchange_data',1,NOW(),NOW())", mysqlPort);
            for (String type : List.of("STOCK", "INDEX")) {
                String dataset = "DS_" + type + "_DAILY_PRICE";
                String field = "STOCK".equals(type) ? "pre_close" : "previousClose";
                String physical = "STOCK".equals(type) ? "pre_close" : "previous_close";
                String fields = "[{\"fieldCode\":\"full_symbol\",\"fieldType\":\"VARCHAR\"},{\"fieldCode\":\"trade_date\",\"fieldType\":\"DATE\"},{\"fieldCode\":\"close\",\"fieldType\":\"DECIMAL\"},{\"fieldCode\":\"" + field + "\",\"fieldType\":\"DECIMAL\"}]";
                m.update("INSERT INTO data_type_version(version,data_type_code,field_schema_content,created_at,updated_at) VALUES (1,?,?,NOW(),NOW())", type, fields);
                m.update("INSERT INTO storage_mapping(storage_mapping_code,task_config_code,data_source_code,physical_schema_name,physical_table_name,created_at,updated_at) VALUES (?,?,'FIXTURE','type_exchange_data',?,NOW(),NOW())", type, type, "price_" + type.toLowerCase());
                m.update("INSERT INTO dataset(dataset_code,dataset_name,asset_type,data_type_code,data_type_version_no,storage_mapping_code,dataset_status,created_at,updated_at) VALUES (?,?,?,?,1,?,1,NOW(),NOW())", dataset, dataset, type, type, type);
                Long datasetId = m.queryForObject("SELECT id FROM dataset WHERE dataset_code=?", Long.class, dataset);
                m.update("INSERT INTO dataset_metadata(dataset_id,metadata_group,metadata_key,metadata_name,metadata_value,created_at,updated_at) VALUES (?,'BUSINESS','data_time_field','时间','trade_date',NOW(),NOW()),(?,'BUSINESS','data_granularity','频率','{\"unit\":\"DAY\",\"interval\":1}',NOW(),NOW())", datasetId, datasetId);
                for (String logical : List.of("full_symbol", "trade_date", "close", field)) {
                    m.update("INSERT INTO storage_column_mapping(storage_mapping_code,data_type_field_code,physical_column_name,created_at,updated_at) VALUES (?,?,?,NOW(),NOW())", type, logical, logical.equals(field) ? physical : logical);
                }
            }
        }

        /** 仅返回此次隔离行情库连接。 */
        private JdbcTemplate marketJdbc() {
            return new JdbcTemplate(new DriverManagerDataSource(
                "jdbc:mysql://127.0.0.1:" + mysqlPort + "/type_exchange_data?useSSL=false&serverTimezone=UTC", "root", ""));
        }

        /** 来源样本计数用于证明原快照查询不会重新取数。 */
        private long providerCalls() throws Exception {
            return Files.readAllLines(directory.resolve("provider-calls.txt")).size();
        }

        /** 等待真实FastAPI可接受连接，不触发付费来源。 */
        private void waitForPython() throws Exception {
            for (int attempt = 0; attempt < 300 && python.isAlive(); attempt++) {
                try (Socket socket = new Socket("127.0.0.1", pythonPort)) {
                    return;
                } catch (IOException failure) {
                    Thread.sleep(100);
                }
            }
            throw new IllegalStateException("Python fixture未启动，检查 " + directory.resolve("python.log"));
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
                try (Socket socket = new Socket("127.0.0.1", redisPort)) {
                    return;
                } catch (IOException failure) {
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
            collection.close();
            python.destroy();
            python.waitFor();
            redis.destroy();
            mysql.destroy();
            redis.waitFor();
            mysql.waitFor();
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }
}
