package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.math.BigDecimal;
import java.sql.Connection;
import java.util.List;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import com.exchange.platform.analytics.api.enums.*;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.service.support.*;
import com.exchange.platform.analytics.service.support.AlertEvaluationWriter.WorkItem;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.analytics.api.response.AlertRuleTargetView;
import com.exchange.platform.analytics.api.response.AlertRuleView;
import com.exchange.platform.common.core.page.PageResult;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 使用临时 MySQL 验证规则生命周期、数据迁移和并发提交边界。
 */
@EnabledIfSystemProperty(named = "analytics.alert.mysql.integration", matches = "true")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AlertRuleLifecycleIntegrationTest {
    static AlertRuleMySqlFixture db;
    static AlertRuleService service;
    static AlertEvaluationWriter writer;
    @BeforeAll
    static void start() throws Exception {
        db = new AlertRuleMySqlFixture();
        MarketTargetService market = mock(MarketTargetService.class);
        when(market.findByCodes(any(), any())).thenAnswer(call -> {
            MarketAssetType type = call.getArgument(0);
            List<String> codes = call.getArgument(1);
            return codes.stream().map(code -> new MarketTargetService.TargetRef(type, code, "名称" + code)).toList();
        });
        CollectionDatasetMetadataClient metadata = mock(CollectionDatasetMetadataClient.class);
        AlertRuleTestFixture.metadata(metadata);
        service = db.transactional(
                AlertRuleTestFixture.service(db.rules, db.metrics, db.targets, db.runtimes, market, metadata));
        writer = db
                .transactional(new AlertEvaluationWriter(db.rules, db.targets, db.runtimes, db.messages, db.metrics));
    }

    @AfterAll
    static void stop() throws Exception {
        if (db != null)
            db.close();
    }

    @Test
    @Order(1)
    void createsCurrentV2SchemaAndPreservesCurrentWatermarkAndEvidence() throws Exception {
        assertEquals(1, db.jdbc.queryForObject(
                "SELECT COUNT(*) FROM alert_rule_target WHERE rule_id=1 AND target_type='STOCK' AND target_code='A'",
                Integer.class));
        assertEquals("2026-12-01 00:00:00", db.jdbc.queryForObject(
                "SELECT DATE_FORMAT(last_evaluated_data_time,'%Y-%m-%d %H:%i:%s') FROM alert_rule_runtime WHERE binding_id IS NOT NULL",
                String.class));
        assertEquals(1, db.jdbc.queryForObject("SELECT COUNT(*) FROM alert_message", Integer.class));
        assertEquals("示例规则", service.getAlertRule("OLD").getRuleName());
        assertEquals("STOCK", service.getAlertRule("OLD").getTargetType().name());
        try (Connection connection = db.dataSource.getConnection()) {
            connection.createStatement().execute("CREATE DATABASE alert_rule_fresh CHARACTER SET utf8mb4");
        }
        db.migrate("alert_rule_fresh", null);
        JdbcTemplate fresh = new org.springframework.jdbc.core.JdbcTemplate(db.source("alert_rule_fresh"));
        assertEquals(0, fresh.queryForObject("SELECT COUNT(*) FROM alert_rule_target", Integer.class));
        assertEquals(6,
                fresh.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success=1", Integer.class));
        assertEquals(3, fresh.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema='alert_rule_fresh' AND table_name='md_market_trade_cal'", Integer.class));
        assertEquals(1, fresh.queryForObject("SELECT COUNT(*) FROM information_schema.columns "
                + "WHERE table_schema='alert_rule_fresh' AND table_name='app_metric' AND column_name='semantic_type'", Integer.class));
    }

    void seed() {
        db.clear();
        db.metrics.insert(AlertRuleTestFixture.metric());
        db.rules.insert(AlertRuleTestFixture.rule());
    }

    WorkItem item(AlertRuleTarget target, long version) {
        return new WorkItem(1L, version, target.getId(), target.getTargetType(), target.getTargetCode(), "M",
                AlertRuleTestFixture.rule().getConditionJson());
    }

    @Test
    @Order(2)
    void paginationFiltersBeforeCountingAndMarksBindingsForCompleteIdentity() {
        seed();
        AppMetric indexMetric = AlertRuleTestFixture.metric().setMetricCode("IM").setTargetType("INDEX")
                .setMetricCategory("MARKET");
        db.metrics.insert(indexMetric);
        for (int i = 0; i < 45; i++)
            db.rules.insert(AlertRuleTestFixture.rule().setId(null).setRuleCode("FIN_" + i).setRuleName("候选" + i));
        for (int i = 0; i < 5; i++)
            db.rules.insert(AlertRuleTestFixture.rule().setId(null).setRuleCode("INDEX_" + i).setMetricCode("IM"));
        db.rules.insert(AlertRuleTestFixture.rule().setId(null).setRuleCode("OFF").setStatus(CommonStatus.DISABLED));
        AlertRuleQueryRequest query = new AlertRuleQueryRequest();
        query.setSelectable(true);
        query.setTargetType(MarketAssetType.STOCK);
        query.setMetricCategory("FINANCE");
        query.setPageNo(2);
        query.setKeyword("FIN_");
        query.setBindingTargetCode("A");
        PageResult<AlertRuleView> second = service.getAlertRuleList(query);
        assertEquals(45, second.total());
        assertEquals(20, second.records().size());
        assertTrue(second.records().stream().allMatch(row -> row.getTargetType() == MarketAssetType.STOCK));
        String code = second.records().get(0).getRuleCode();
        service.addTarget(code, new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "A"));
        assertTrue(service.getAlertRuleList(query).records().get(0).isBoundToTarget());
        query.setBindingTargetCode("B");
        assertFalse(service.getAlertRuleList(query).records().get(0).isBoundToTarget());
        query.setSelectable(false);
        query.setKeyword(null);
        query.setTargetCode("A");
        assertEquals(1, service.getAlertRuleList(query).total());
        query.setTargetType(MarketAssetType.INDEX);
        assertEquals(0, service.getAlertRuleList(query).total());
    }

    @Test
    @Order(3)
    void concurrentDuplicateBindingsCreateOneRowAndIndependentRuntime() throws Exception {
        seed();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Callable<Long> add = () -> {
                start.await();
                return service.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "A")).id();
            };
            Future<Long> first = pool.submit(add);
            Future<Long> second = pool.submit(add);
            start.countDown();
            assertEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            service.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "B"));
            List<AlertRuleTarget> bindings = db.targets.selectBatch(1L, 0L, 200);
            assertEquals(2, bindings.size());
            assertEquals(1,
                    writer.commit(item(bindings.get(0), 1), AlertMessageServiceTest.value("STOCK", "A", 20, 2)));
            assertEquals(0, writer.commit(item(bindings.get(1), 1), AlertMessageServiceTest.value("STOCK", "B", 5, 1)));
            service.removeTarget("R", MarketAssetType.STOCK, "A");
            assertEquals(1, db.jdbc.queryForObject("SELECT COUNT(*) FROM alert_rule_runtime", Integer.class));
            assertEquals(1, db.jdbc.queryForObject("SELECT COUNT(*) FROM alert_message", Integer.class));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @Order(4)
    void lateResultsAreDiscardedAfterRemoveReaddEditDisableAndDelete() {
        seed();
        AlertRuleTargetView added = service.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "A"));
        WorkItem old = new WorkItem(1L, 1L, added.id(), "STOCK", "A", "M", AlertRuleTestFixture.rule().getConditionJson());
        service.removeTarget("R", MarketAssetType.STOCK, "A");
        AlertRuleTargetView readded = service.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "A"));
        assertNotEquals(added.id(), readded.id());
        assertEquals(0, writer.commit(old, AlertMessageServiceTest.value("STOCK", "A", 20, 1)));
        WorkItem current = new WorkItem(1L, 1L, readded.id(), "STOCK", "A", "M",
                AlertRuleTestFixture.rule().getConditionJson());
        service.saveOrUpdateAlertRule(new AlertRuleSaveRequest("R", "规则", RuleType.METRIC, "M",
                TemporalTestSupport.condition("M", "GT", BigDecimal.valueOf(15), null), CommonStatus.ENABLED, null));
        assertEquals(0, writer.commit(current, AlertMessageServiceTest.value("STOCK", "A", 20, 1)));
        current = new WorkItem(1L, 2L, readded.id(), "STOCK", "A", "M", AlertRuleTestFixture.rule().getConditionJson());
        service.updateAlertRuleStatus("R", CommonStatus.DISABLED);
        service.updateAlertRuleStatus("R", CommonStatus.ENABLED);
        assertEquals(0, writer.commit(current, AlertMessageServiceTest.value("STOCK", "A", 20, 1)));
        service.deleteAlertRule("R");
        assertEquals(0, writer.commit(current, AlertMessageServiceTest.value("STOCK", "A", 20, 1)));
        assertEquals(0, db.jdbc.queryForObject("SELECT COUNT(*) FROM alert_rule_runtime", Integer.class));
        assertEquals(0, db.jdbc.queryForObject("SELECT COUNT(*) FROM alert_message", Integer.class));
    }

    @Test
    @Order(5)
    void concurrentOldValueCannotRegressWatermarkAndHistoryDedupStillCommitsRuntime() throws Exception {
        seed();
        AlertRuleTargetView target = service.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "A"));
        WorkItem item = new WorkItem(1L, 1L, target.id(), "STOCK", "A", "M", AlertRuleTestFixture.rule().getConditionJson());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Future<Integer> latest = pool.submit(() -> {
                start.await();
                return writer.commit(item, AlertMessageServiceTest.value("STOCK", "A", 20, 2));
            });
            Future<Integer> older = pool.submit(() -> {
                start.await();
                return writer.commit(item, AlertMessageServiceTest.value("STOCK", "A", 5, 1));
            });
            start.countDown();
            assertEquals(1, latest.get(10, TimeUnit.SECONDS));
            assertEquals(0, older.get(10, TimeUnit.SECONDS));
            assertEquals("2026-12-02 00:00:00",
                    db.jdbc.queryForObject(
                            "SELECT DATE_FORMAT(last_evaluated_data_time,'%Y-%m-%d %H:%i:%s') FROM alert_rule_runtime",
                            String.class));
            service.saveOrUpdateAlertRule(new AlertRuleSaveRequest("R", "规则", RuleType.METRIC, "M",
                    TemporalTestSupport.condition("M", "GT", BigDecimal.valueOf(15), null), CommonStatus.ENABLED,
                    null));
            WorkItem edited = new WorkItem(1L, 2L, target.id(), "STOCK", "A", "M",
                    service.getAlertRule("R").getCondition() == null
                            ? ""
                            : com.exchange.platform.analytics.service.support.MetricAnalysisService
                                    .json(service.getAlertRule("R").getCondition()));
            Map<String, Object> proof = AlertMessageServiceTest.value("STOCK", "A", 20, 2);
            Map<String, Object> results = com.exchange.platform.analytics.service.support.MetricAnalysisService
                    .map(proof.get("conditionResults"));
            proof.put("conditionResults",
                    java.util.Map.of(com.exchange.platform.analytics.service.support.MetricAnalysisService
                            .readCondition(edited.conditionJson()).id(), results.values().iterator().next()));
            assertEquals(1, writer.commit(edited, proof));
            assertEquals(1,
                    db.jdbc.queryForObject(
                            "SELECT COUNT(*) FROM alert_rule_runtime WHERE config_version=2 AND condition_true=1",
                            Integer.class));
            assertEquals(2, db.jdbc.queryForObject("SELECT COUNT(*) FROM alert_message", Integer.class));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @Order(6)
    void zeroTargetRuleStillPreventsMetricDisableAndDelete() {
        seed();
        CollectionDatasetMetadataClient metadata = mock(CollectionDatasetMetadataClient.class);
        AppMetricService metrics = db.transactional(
                new com.exchange.platform.analytics.service.impl.AppMetricServiceImpl(db.rules, metadata) {
                    {
                        baseMapper = db.metrics;
                    }
                });
        assertEquals(0, service.getAlertRule("R").getTargetCount());
        assertThrows(com.exchange.platform.common.core.exception.BusinessException.class,
                () -> metrics.updateMetricStatus("M", CommonStatus.DISABLED));
        assertThrows(com.exchange.platform.common.core.exception.BusinessException.class,
                () -> metrics.deleteMetric("M"));
        assertEquals(CommonStatus.ENABLED, db.metrics.selectByMetricCodeForUpdate("M").getStatus());
        service.deleteAlertRule("R");
        assertDoesNotThrow(() -> metrics.deleteMetric("M"));
        assertNull(db.metrics.selectByMetricCodeForUpdate("M"));
    }
}
