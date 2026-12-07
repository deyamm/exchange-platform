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

/** Runs against an automatically created disposable MySQL instance. */
@EnabledIfSystemProperty(named = "analytics.alert.mysql.integration", matches = "true")
class AnalysisExecutionMySqlTest {
    @Test
    void v2SnapshotPrecisionConcurrentSaveAndRecentHistory() throws Exception {
        try (AlertRuleMySqlFixture db = new AlertRuleMySqlFixture()) {
            DriverManagerDataSource dataSource = db.dataSource;
            JdbcTemplate jdbc = db.jdbc;
            RankingQueryRequest request = new RankingQueryRequest(MarketAssetType.STOCK,
                    new TargetScopeRequest(MarketAssetType.STOCK, "ALL", List.of(), null, null), null,
                    List.of(new RankingRuleRequest(MetricAnalysisService.raw("M", "M"), "DESC", 0)), 10, List.of(),
                    "AND", 2);
            AnalysisExecutionContextView context = new AnalysisExecutionContextView();
            context.setSchemaVersion(2);
            context.setExecutionId(UUID.randomUUID().toString().replace("-", ""));
            context.setExecutedAt(LocalDateTime.now());
            context.setRequest(request);
            context.setDisplayMetadata(Map.of());
            context.setResolvedScope(Map.of("count", 10));
            BigDecimal exact = new BigDecimal("123456789.123456789123456789");
            MybatisConfiguration configuration = new MybatisConfiguration();
            configuration.setMapUnderscoreToCamelCase(true);
            configuration.setDefaultEnumTypeHandler(MybatisEnumTypeHandler.class);
            configuration.addMapper(AppResultMapper.class);
            MybatisSqlSessionFactoryBean factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(dataSource);
            factory.setConfiguration(configuration);
            SqlSessionTemplate session = new SqlSessionTemplate(factory.getObject());
            AnalysisParameterCodec codec = new AnalysisParameterCodec(new ObjectMapper().findAndRegisterModules());
            AppResultMapper mapper = session.getMapper(AppResultMapper.class);
            AnalysisSnapshotStore snapshots = new AnalysisSnapshotStore(mapper, codec);
            List<RankingResultRowView> rows = java.util.stream.IntStream.range(0, 10000).mapToObj(i -> {
                RankingResultRowView row = new RankingResultRowView();
                row.setTargetCode("C" + i);
                row.setExpressionValues(Map.of("M", exact));
                return row;
            }).toList();
            RankingResultView result = new RankingResultView();
            result.setRows(rows);
            result.setTotal(rows.size());
            ExecutorService pool = Executors.newFixedThreadPool(8);
            CountDownLatch gate = new CountDownLatch(1);
            String saved;
            try {
                ArrayList<Future<String>> calls = new ArrayList<Future<String>>();
                for (int i = 0; i < 8; i++)
                    calls.add(pool.submit(() -> {
                        gate.await();
                        return snapshots.save(ResultType.RANKING, context.getExecutionId(), request, result, context,
                                Map.of("pageSize", 50), null);
                    }));
                gate.countDown();
                Set<String> ids = new HashSet<>();
                for (Future<String> call : calls)
                    ids.add(call.get(30, TimeUnit.SECONDS));
                assertEquals(1, ids.size());
                saved = ids.iterator().next();
                assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM app_result WHERE related_object_id=?",
                        Integer.class, context.getExecutionId()));
            } finally {
                pool.shutdownNow();
            }
            RankingSnapshotView restored = snapshots.read(ResultType.RANKING, saved, RankingSnapshotView.class);
            assertEquals(10000, restored.getResult().getRows().size());
            assertEquals(exact, restored.getResult().getRows().get(9999).getExpressionValues().get("M"));
            // Add twelve small snapshots with deterministic execution times; a different
            // kind must stay out.
            for (int i = 0; i < 12; i++) {
                context.setExecutionId(UUID.randomUUID().toString().replace("-", ""));
                context.setExecutedAt(LocalDateTime.of(2030, 1, 1, 0, i));
                snapshots.save(ResultType.RANKING, context.getExecutionId(), request,
                        Map.of("total", i, "rows", List.of()), context, Map.of(), null);
            }
            context.setExecutionId(UUID.randomUUID().toString().replace("-", ""));
            snapshots.save(ResultType.COMPARISON, context.getExecutionId(), request, Map.of("targets", List.of()),
                    context, Map.of(), null);
            List<Map<String, Object>> recent = snapshots.recent(ResultType.RANKING);
            assertEquals(10, recent.size());
            assertEquals(11, recent.get(0).get("resultCount"));
            assertEquals(2, recent.get(9).get("resultCount"));
            assertTrue(recent.stream().noneMatch(item -> item.containsKey("result")));
            AppResultMapper failingMapper = mock(AppResultMapper.class);
            doThrow(new org.springframework.dao.DataIntegrityViolationException("forced failure")).when(failingMapper)
                    .insert(any(AppResult.class));
            AnalysisSnapshotStore failing = new AnalysisSnapshotStore(failingMapper, codec);
            long before = jdbc.queryForObject("SELECT COUNT(*) FROM app_result", Long.class);
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                    () -> failing.save(ResultType.RANKING, "failing", request, result, context, Map.of(), null));
            assertEquals(before, jdbc.queryForObject("SELECT COUNT(*) FROM app_result", Long.class));
        }
    }
}
