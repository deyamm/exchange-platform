package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import java.nio.file.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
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
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Dedicated disposable MySQL only. Set analytics.mysql.integration=true and analytics.mysql.test-url. */
@EnabledIfSystemProperty(named = "analytics.mysql.integration", matches = "true")
class AnalysisExecutionMySqlTest {
    @Test
    void flywayJsonPayloadPrecisionConcurrentIdempotenceAndRollback() throws Exception {
        String url = System.getProperty("analytics.mysql.test-url");
        assertNotNull(url, "Supply the isolated test database URL");
        assertTrue(url.contains("/analysis_execution_test"), "Only the dedicated disposable database is allowed");
        var dataSource = new DriverManagerDataSource(url, "root", "");
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE IF NOT EXISTS app_result (id BIGINT AUTO_INCREMENT PRIMARY KEY, result_id VARCHAR(64) UNIQUE NOT NULL, result_type TINYINT NOT NULL, scene_code VARCHAR(64), target_code VARCHAR(64), metric_code VARCHAR(64), related_object_type VARCHAR(64), related_object_id VARCHAR(64), result_summary_json JSON, source_data_time DATETIME, created_at DATETIME(3))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS analysis_migration_probe (id INT PRIMARY KEY)");
        // Flyway executes the exact new migration in a separate schema so prior manual probes cannot mask DDL failures.
        jdbc.execute("CREATE DATABASE IF NOT EXISTS analysis_execution_test_flyway");
        Path directory = Files.createTempDirectory("analysis-flyway-");
        try (var source = getClass().getResourceAsStream("/db/migration/V9__analysis_execution_snapshots.sql")) {
            assertNotNull(source); Files.copy(source, directory.resolve("V9__analysis_execution_snapshots.sql"));
        }
        String flywayUrl = url.replace("/analysis_execution_test?", "/analysis_execution_test_flyway?");
        var flyway = org.flywaydb.core.Flyway.configure().dataSource(flywayUrl, "root", "").locations("filesystem:" + directory).load();
        flyway.migrate(); flyway.validate();
        assertEquals("9", flyway.info().current().getVersion().getVersion());
        var configuration = new MybatisConfiguration(); configuration.setMapUnderscoreToCamelCase(true);
        configuration.setDefaultEnumTypeHandler(MybatisEnumTypeHandler.class);
        for (Class<?> mapper : List.of(AnalysisExecutionMapper.class, AnalysisSnapshotMapper.class, AppResultMapper.class)) configuration.addMapper(mapper);
        var factory = new MybatisSqlSessionFactoryBean(); factory.setDataSource(dataSource); factory.setConfiguration(configuration);
        var session = new SqlSessionTemplate(factory.getObject());
        var json = new ObjectMapper().findAndRegisterModules(); var codec = new AnalysisParameterCodec(json);
        var metricMapper = mock(MetricMapper.class); when(metricMapper.selectList(any())).thenReturn(List.of());
        var executions = new AnalysisExecutionStore(session.getMapper(AnalysisExecutionMapper.class), metricMapper, codec,
                mock(CollectionDatasetMetadataClient.class), mock(MarketTargetService.class), new DataSourceTransactionManager(dataSource));
        var snapshots = new AnalysisSnapshotStore(session.getMapper(AnalysisSnapshotMapper.class), session.getMapper(AppResultMapper.class), codec, new DataSourceTransactionManager(dataSource));
        var request = new RankingQueryRequest(MarketAssetType.STOCK, new TargetScopeRequest(MarketAssetType.STOCK, "ALL", List.of(), null, null), null,
                List.of(new RankingRuleRequest("M", "DESC", 0)), 0);
        BigDecimal exact = new BigDecimal("123456789.123456789123456789");
        var rows = java.util.stream.IntStream.range(0, 10000).mapToObj(i -> Map.of("targetCode", "C" + i, "metricValues", Map.of("M", exact))).toList();
        long start = System.nanoTime();
        var execution = executions.create(ResultType.RANKING, request, rows, List.of("A", "B"), List.of("M"), rows.size());
        long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        assertEquals(request, codec.request(executions.require(ResultType.RANKING, execution.getExecutionId()), RankingQueryRequest.class));
        var payload = codec.rows(executions.require(ResultType.RANKING, execution.getExecutionId()), Map.class);
        assertEquals(10000, payload.size()); assertEquals(exact, ((Map<?, ?>) payload.get(9999).get("metricValues")).get("M"));
        System.out.println("MYSQL_PAYLOAD bytes=" + execution.getResultPayloadJson().getBytes(java.nio.charset.StandardCharsets.UTF_8).length + " writeMs=" + duration);
        var pool = Executors.newFixedThreadPool(8); var gate = new CountDownLatch(1);
        try {
            var calls = new ArrayList<Future<String>>();
            for (int i = 0; i < 8; i++) calls.add(pool.submit(() -> { gate.await(); return snapshots.save(ResultType.RANKING, execution, Map.of("pageSize", 50), null).getResultId(); }));
            gate.countDown(); Set<String> ids = new HashSet<>(); for (var call : calls) ids.add(call.get(30, TimeUnit.SECONDS));
            assertEquals(1, ids.size());
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM app_analysis_snapshot WHERE execution_id=?", Integer.class, execution.getExecutionId()));
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM app_result WHERE related_object_id=?", Integer.class, execution.getExecutionId()));
        } finally { pool.shutdownNow(); }
        // Fail app_result insertion after snapshot insertion and prove the first insert rolled back.
        var failingResults = mock(AppResultMapper.class); doThrow(new org.springframework.dao.DataIntegrityViolationException("forced failure")).when(failingResults).insert(any(AppResult.class));
        var failing = new AnalysisSnapshotStore(session.getMapper(AnalysisSnapshotMapper.class), failingResults, codec, new DataSourceTransactionManager(dataSource));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> failing.save(ResultType.RANKING, execution, Map.of("pageSize", 100), null));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM app_analysis_snapshot WHERE execution_id=?", Integer.class, execution.getExecutionId()));
    }
}
