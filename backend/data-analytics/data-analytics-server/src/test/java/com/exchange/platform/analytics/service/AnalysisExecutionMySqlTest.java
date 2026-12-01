package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import java.nio.file.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.mybatis.spring.SqlSessionTemplate;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.handlers.MybatisEnumTypeHandler;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.service.support.*;
import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.api.response.*;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Dedicated disposable MySQL only. Set analytics.mysql.integration=true and analytics.mysql.test-url. */
@EnabledIfSystemProperty(named = "analytics.mysql.integration", matches = "true")
class AnalysisExecutionMySqlTest {
    @Test
    void mergedSnapshotMigrationPrecisionConcurrentSaveAndRecentHistory() throws Exception {
        String url = System.getProperty("analytics.mysql.test-url");
        assertNotNull(url); assertTrue(url.contains("/analysis_execution_test"), "Only a dedicated disposable database is allowed");
        var dataSource = new DriverManagerDataSource(url, "root", "");
        var jdbc = new JdbcTemplate(dataSource);
        Path directory = Files.createTempDirectory("analysis-merge-flyway-");
        for (String file : List.of("V2__application_display_management.sql", "V6__analysis_execution_snapshots.sql", "V7__merge_analysis_snapshots.sql")) {
            try (var source = getClass().getResourceAsStream("/db/migration/" + file)) {
                assertNotNull(source); Files.copy(source, directory.resolve(file));
            }
        }
        var flyway = org.flywaydb.core.Flyway.configure().dataSource(dataSource).locations("filesystem:" + directory).target("6").load();
        flyway.migrate(); flyway.validate();
        String scope = "{\"targetType\":\"STOCK\",\"targetScope\":{\"targetType\":\"STOCK\",\"scopeType\":\"ALL\",\"scopeValues\":[]}}";
        String metric = "{\"rankingRules\":[{\"metricCode\":\"M\",\"sortDirection\":\"DESC\",\"priority\":0}]}";
        String payload = "[{\"targetCode\":\"OLD\",\"metricValues\":{\"M\":{\"__analysis_decimal_v2__\":\"123456789.123456789123456789\"}}}]";
        String executionId = "a".repeat(32);
        jdbc.update("INSERT INTO app_analysis_execution (execution_id,result_type,target_type,schema_version,scope_params_json,metric_params_json,execution_params_json,resolved_scope_json,display_metadata_json,result_payload_json,result_count,executed_at,created_at) VALUES (?,3,'STOCK',2,?,?,?,?,'{}',?,1,NOW(3),NOW(3))",
                executionId, scope, metric, "{\"asOfTime\":null,\"topN\":10}", "{\"count\":10}", payload);
        jdbc.update("INSERT INTO app_analysis_snapshot VALUES ('old-snapshot',?,2,'{\"pageSize\":50}',?,NOW(3))", executionId, "b".repeat(64));
        jdbc.update("INSERT INTO app_result (result_id,result_type,related_object_type,related_object_id,result_summary_json,created_at) VALUES ('old-snapshot',3,'ANALYSIS_SNAPSHOT_V2',?,'{}',NOW(3))", executionId);
        var migrated = org.flywaydb.core.Flyway.configure().dataSource(dataSource).locations("filesystem:" + directory).load();
        migrated.migrate(); migrated.validate();
        assertEquals("7", migrated.info().current().getVersion().getVersion());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('app_analysis_execution','app_analysis_snapshot')", Integer.class));
        var configuration = new MybatisConfiguration(); configuration.setMapUnderscoreToCamelCase(true);
        configuration.setDefaultEnumTypeHandler(MybatisEnumTypeHandler.class); configuration.addMapper(AppResultMapper.class);
        var factory = new MybatisSqlSessionFactoryBean(); factory.setDataSource(dataSource); factory.setConfiguration(configuration);
        var session = new SqlSessionTemplate(factory.getObject());
        var codec = new AnalysisParameterCodec(new ObjectMapper().findAndRegisterModules());
        var mapper = session.getMapper(AppResultMapper.class); var snapshots = new AnalysisSnapshotStore(mapper, codec);
        var old = snapshots.read(ResultType.RANKING, "old-snapshot", RankingSnapshotView.class);
        assertEquals("OLD", old.getResult().getRows().get(0).getTargetCode());
        BigDecimal exact = new BigDecimal("123456789.123456789123456789");
        assertEquals(exact, old.getResult().getRows().get(0).getMetricValues().get("M"));
        assertEquals(50, old.getViewState().get("pageSize")); assertEquals(10, old.getRequest().topN());
        var request = old.getRequest();
        var context = old.getExecution(); context.setExecutionId(UUID.randomUUID().toString().replace("-", ""));
        var rows = java.util.stream.IntStream.range(0, 10000).mapToObj(i -> {
            var row = new RankingResultRowView(); row.setTargetCode("C" + i); row.setMetricValues(Map.of("M", exact)); return row;
        }).toList();
        var result = new RankingResultView(); result.setRows(rows); result.setTotal(rows.size());
        var pool = Executors.newFixedThreadPool(8); var gate = new CountDownLatch(1); String saved;
        try {
            var calls = new ArrayList<Future<String>>();
            for (int i = 0; i < 8; i++) calls.add(pool.submit(() -> { gate.await(); return snapshots.save(ResultType.RANKING, context.getExecutionId(), request, result, context, Map.of("pageSize", 50), null); }));
            gate.countDown(); Set<String> ids = new HashSet<>(); for (var call : calls) ids.add(call.get(30, TimeUnit.SECONDS));
            assertEquals(1, ids.size()); saved = ids.iterator().next();
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM app_result WHERE related_object_id=?", Integer.class, context.getExecutionId()));
        } finally { pool.shutdownNow(); }
        var restored = snapshots.read(ResultType.RANKING, saved, RankingSnapshotView.class);
        assertEquals(10000, restored.getResult().getRows().size());
        assertEquals(exact, restored.getResult().getRows().get(9999).getMetricValues().get("M"));
        // Add twelve small snapshots with deterministic execution times; a different kind must stay out.
        for (int i = 0; i < 12; i++) {
            context.setExecutionId(UUID.randomUUID().toString().replace("-", "")); context.setExecutedAt(LocalDateTime.of(2030, 1, 1, 0, i));
            snapshots.save(ResultType.RANKING, context.getExecutionId(), request, Map.of("total", i, "rows", List.of()), context, Map.of(), null);
        }
        context.setExecutionId(UUID.randomUUID().toString().replace("-", ""));
        snapshots.save(ResultType.COMPARISON, context.getExecutionId(), request, Map.of("targets", List.of()), context, Map.of(), null);
        var recent = snapshots.recent(ResultType.RANKING);
        assertEquals(10, recent.size()); assertEquals(11, recent.get(0).get("resultCount")); assertEquals(2, recent.get(9).get("resultCount"));
        assertTrue(recent.stream().noneMatch(item -> item.containsKey("result")));
        var failingMapper = mock(AppResultMapper.class); doThrow(new org.springframework.dao.DataIntegrityViolationException("forced failure")).when(failingMapper).insert(any(AppResult.class));
        var failing = new AnalysisSnapshotStore(failingMapper, codec);
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM app_result", Long.class);
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> failing.save(ResultType.RANKING, "failing", request, result, context, Map.of(), null));
        assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM app_result", Long.class));
    }
}
