package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.api.response.*;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.service.impl.*;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.analytics.service.support.*;
import com.exchange.platform.collection.api.response.dataType.DataTypeFieldView;
import com.exchange.platform.collection.api.response.execution.MetricDatasetConfigView;

class AnalysisExecutionSnapshotTest {
    private final ResultCacheFixture cache = new ResultCacheFixture();
    private final AppResultMapper results = mock(AppResultMapper.class);
    private final AnalysisStoreFixture stores = new AnalysisStoreFixture(cache.objectMapper, results);
    private final TargetScopeRequest scope = new TargetScopeRequest(MarketAssetType.STOCK, "BOARD", List.of("B"), "SW",
            1);

    @Test
    void snapshotCodecRoundTripsNestedLogicNullsArraysOrderedRulesAndExactDecimals() {
        ScreeningQueryRequest request = new ScreeningQueryRequest(
                MarketAssetType.STOCK, scope, null, List.of(
                        new MetricConditionGroupRequest(
                                List.of(TemporalTestSupport.condition("M", "IN", List.of("001", "a,b"), "OR"),
                                        TemporalTestSupport.condition("N", "IS_NULL", null, null))),
                        new MetricConditionGroupRequest(
                                List.of(TemporalTestSupport.condition("M", "NOT_IN", List.of(1, 2), null)))),
                "AND", "M", "DESC", 2);
        assertEquals(request, stores.codec.read(stores.codec.write(request), ScreeningQueryRequest.class));
        RankingQueryRequest ranking = new RankingQueryRequest(MarketAssetType.STOCK, scope,
                java.time.LocalDateTime.of(2026, 11, 30, 10, 0),
                List.of(new RankingRuleRequest(TemporalTestSupport.raw("N"), "ASC", 1),
                        new RankingRuleRequest(TemporalTestSupport.raw("M"), "DESC", 0)),
                3, List.of(), "AND", 2);
        assertEquals(ranking, stores.codec.read(stores.codec.write(ranking), RankingQueryRequest.class));
        ComparisonQueryRequest comparison = new ComparisonQueryRequest(MarketAssetType.INDEX, List.of("Z", "A"),
                TemporalTestSupport.rows(List.of("N", "M")), null, 2);
        assertEquals(comparison, stores.codec.read(stores.codec.write(comparison), ComparisonQueryRequest.class));
        BigDecimal exact = new BigDecimal("123456789.123456789123456789");
        assertEquals(exact, stores.codec.readMap(stores.codec.write(Map.of("value", exact))).get("value"));
    }

    @Test
    void executionOnlyCachesAndSaveAtomicallyPersistsParametersFullScopeMetadataAndRows() {
        MetricValueQueryService metrics = mock(MetricValueQueryService.class);
        MarketTargetService market = mock(MarketTargetService.class);
        when(market.resolveScope(any(), any())).thenReturn(java.util.stream.IntStream.range(0, 100)
                .mapToObj(i -> new MarketTargetService.TargetRef(MarketAssetType.STOCK, "A" + i, "Name" + i)).toList());
        BigDecimal exact = new BigDecimal("123456789.123456789123456789");
        TemporalTestSupport.bridge(metrics);
        when(metrics.queryMetricValues(any())).thenAnswer(call -> {
            MetricQueryRequest query = call.getArgument(0);
            return query.targetCodes().stream().map(code -> {
                MetricValueView value = new MetricValueView();
                value.setMetricCode("M");
                value.setTargetCode(code);
                value.setValue(exact);
                return value;
            }).toList();
        });
        RankingServiceImpl service = new RankingServiceImpl(metrics, market, cache.cache, stores.executions, stores.snapshots);
        RankingQueryRequest request = new RankingQueryRequest(MarketAssetType.STOCK, scope, null,
                List.of(new RankingRuleRequest(TemporalTestSupport.raw("M"), "DESC", 0)), 3, List.of(), "AND", 2);
        RankingResultView first = service.execute(request, 1, 1);
        verify(results, never()).insert(any(AppResult.class));
        assertTrue(stores.resultRows.isEmpty());
        RankingResultView page = service.getResultPage(first.getQueryId(), 2, 1);
        assertEquals(exact.toPlainString(), page.getRows().get(0).getExpressionValues().get("M"));
        assertEquals(3, page.getTotal());
        assertEquals(100, page.getExecution().getResolvedScope().get("count"));
        RankingSnapshotView saved = service.saveResult(new RankingResultSaveRequest(first.getQueryId(), Map.of("pageSize", 1)));
        assertEquals(2, saved.getSchemaVersion());
        assertEquals("VERIFIED", saved.getTrust());
        assertEquals(request, saved.getRequest());
        assertEquals(first.getExecution().getExecutedAt(), saved.getExecutedAt());
        assertNotNull(saved.getSavedAt());
        assertEquals(saved.getResultId(), service
                .saveResult(new RankingResultSaveRequest(first.getQueryId(), Map.of("pageSize", 1))).getResultId());
        assertEquals(1, stores.resultRows.size());
        clearInvocations(metrics, market);
        cache.data.clear();
        RankingSnapshotView restored = service.getSavedResult(saved.getResultId(), 2, 1);
        assertNull(restored.getResult().getQueryId());
        assertEquals(exact.toPlainString(), restored.getResult().getRows().get(0).getExpressionValues().get("M"));
        assertEquals(request, restored.getRequest());
        assertEquals(3, restored.getResult().getTotal());
        assertEquals(100, restored.getExecution().getResolvedScope().get("count"));
        verifyNoInteractions(metrics, market);
        assertThrows(BusinessException.class, () -> service.getResultPage(first.getQueryId(), 1, 20));
        assertThrows(BusinessException.class,
                () -> stores.snapshots.read(ResultType.FILTERING, saved.getResultId(), ScreeningSnapshotView.class));
    }

    @Test
    void emptyExecutionDoesNotWriteAndFailedSaveLeavesNoPartialRecord() {
        MetricValueQueryService metrics = mock(MetricValueQueryService.class);
        MarketTargetService market = mock(MarketTargetService.class);
        when(market.resolveScope(any(), any())).thenReturn(List.of());
        RankingServiceImpl service = new RankingServiceImpl(metrics, market, cache.cache, stores.executions, stores.snapshots);
        RankingQueryRequest request = new RankingQueryRequest(MarketAssetType.STOCK, scope, null,
                List.of(new RankingRuleRequest(TemporalTestSupport.raw("M"), "DESC", 0)), 50, List.of(), "AND", 2);
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("write failed")).when(results)
                .insert(any(AppResult.class));
        RankingResultView first = service.execute(request, 1, 20);
        assertEquals(0, first.getTotal());
        assertThrows(org.springframework.dao.DataAccessException.class,
                () -> service.saveResult(new RankingResultSaveRequest(first.getQueryId())));
        assertTrue(stores.resultRows.isEmpty());
        verifyNoInteractions(metrics);
        // An unsaved execution cannot be recovered after its temporary cache expires.
        cache.data.clear();
        assertThrows(BusinessException.class,
                () -> service.saveResult(new RankingResultSaveRequest(first.getQueryId())));
    }

    @Test
    void comparisonOnlySavesServerCachedRequestAndMatrixAndRestoresWithoutCache() {
        MetricValueQueryService metrics = mock(MetricValueQueryService.class);
        MarketTargetService market = mock(MarketTargetService.class);
        TemporalTestSupport.bridge(metrics);
        when(metrics.queryMetricValues(any())).thenReturn(List.of());
        when(market.findByCodes(any(), anyList())).thenReturn(List.of());
        ComparisonServiceImpl service = new ComparisonServiceImpl(metrics, market, stores.executions, stores.snapshots, cache.cache);
        ComparisonResultView first = service.execute(new ComparisonQueryRequest(MarketAssetType.STOCK, List.of("B", "A"),
                TemporalTestSupport.rows(List.of("M")), null, 2));
        assertTrue(stores.resultRows.isEmpty());
        ComparisonSnapshotView saved = service.saveResult(new ComparisonResultSaveRequest(first.getQueryId()));
        cache.data.clear();
        saved = service.getSavedResult(saved.getResultId());
        assertEquals(List.of("B", "A"), saved.getRequest().targetCodes());
        assertEquals("B", saved.getResult().getTargets().get(0).getTargetCode());
        assertEquals(first.getExecution().getExecutedAt(), saved.getExecutedAt());
        assertNull(saved.getResult().getQueryId());
        assertThrows(BusinessException.class, () -> service.saveResult(new ComparisonResultSaveRequest(null)));
        ComparisonSnapshotView legacy = new ComparisonSnapshotView();
        legacy.setResultId("old");
        legacy.setRequest(saved.getRequest());
        legacy.setResult(first);
        stores.resultRows.put("old", new AppResult().setResultId("old").setResultType(ResultType.COMPARISON)
                .setRelatedObjectType("COMPARISON_SNAPSHOT").setResultSummaryJson(stores.codec.write(legacy)));
        assertThrows(BusinessException.class, () -> service.getSavedResult("old"));
    }

    @Test
    void metadataFreezesScopeLabelsAndMetricValueTypeWithoutPersistence() {
        AppMetric metric = new AppMetric().setMetricCode("M").setMetricName("历史名称").setTargetType("STOCK").setDatasetCode("D")
                .setFieldCode("F");
        when(stores.metricMapper.selectList(any())).thenReturn(List.of(metric));
        DataTypeFieldView field = new com.exchange.platform.collection.api.response.dataType.DataTypeFieldView();
        field.setFieldCode("F");
        field.setFieldType("DECIMAL");
        MetricDatasetConfigView dataset = new com.exchange.platform.collection.api.response.execution.MetricDatasetConfigView();
        dataset.setFields(List.of(field));
        when(stores.datasets.getDatasetsForMetricConfiguration(any())).thenReturn(Map.of("D", dataset));
        TargetScopeOptionsView options = new TargetScopeOptionsView();
        options.setBoard(List.of(new TargetScopeOptionView("B", "历史板块"), new TargetScopeOptionView("OTHER", "其他板块")));
        when(stores.targets.getScopeOptions(any())).thenReturn(options);
        RankingQueryRequest request = new RankingQueryRequest(MarketAssetType.STOCK, scope, null,
                List.of(new RankingRuleRequest(TemporalTestSupport.raw("M"), "DESC", 0)), 3, List.of(), "AND", 2);
        AnalysisExecutionContextView execution = stores.executions.create(request, List.of(), List.of("M"));
        metric.setMetricName("新名称");
        options.getBoard().get(0).setName("新板块");
        field.setFieldType("STRING");
        Map<String, Object> metadata = execution.getDisplayMetadata();
        assertEquals("历史名称", ((Map<?, ?>) ((Map<?, ?>) metadata.get("metrics")).get("M")).get("metricName"));
        assertEquals("DECIMAL", ((Map<?, ?>) ((Map<?, ?>) metadata.get("metrics")).get("M")).get("valueType"));
        List<?> board = (List<?>) ((Map<?, ?>) metadata.get("scopeOptions")).get("board");
        assertEquals(1, board.size());
        assertEquals("历史板块", ((Map<?, ?>) board.get(0)).get("name"));
        verifyNoInteractions(results);
    }

    @Test
    void viewStateRejectsInvalidSizesAndDropsDraftPageAndSelection() {
        assertThrows(BusinessException.class, () -> stores.snapshots.normalizeView(Map.of("pageSize", 201)));
        assertThrows(BusinessException.class, () -> stores.snapshots.normalizeView(Map.of("pageSize", "1.5")));
        assertEquals(Map.of("pageSize", 20),
                stores.snapshots.normalizeView(Map.of("pageNo", 10, "selectedCodes", List.of("A"), "draft", Map.of())));
    }

    @Test
    void recentRecordsExposeSummaryWithoutResultPayloadAndRejectUnrelatedTypes() {
        AppResult summary = new AppResult().setResultId("saved")
                .setResultSummaryJson("{\"executedAt\":\"2026-12-01T10:00:00\",\"request\":{},\"resultCount\":3}");
        when(results.selectRecentAnalysis(ResultType.RANKING)).thenReturn(List.of(summary));
        List<Map<String, Object>> history = stores.snapshots.recent(ResultType.RANKING);
        assertEquals("saved", history.get(0).get("resultId"));
        assertEquals(3, history.get(0).get("resultCount"));
        assertFalse(history.get(0).containsKey("result"));
        assertThrows(BusinessException.class, () -> stores.snapshots.recent(ResultType.ALERT));
    }
}
