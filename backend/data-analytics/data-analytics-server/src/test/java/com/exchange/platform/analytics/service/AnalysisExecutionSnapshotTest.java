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

class AnalysisExecutionSnapshotTest {
    private final ResultCacheFixture cache = new ResultCacheFixture();
    private final AppResultMapper results = mock(AppResultMapper.class);
    private final AnalysisStoreFixture stores = new AnalysisStoreFixture(cache.objectMapper, results);
    private final TargetScopeRequest scope = new TargetScopeRequest(MarketAssetType.STOCK, "BOARD", List.of("B"), "SW", 1);

    @Test
    void parameterPartitionsRoundTripNestedLogicNullsArraysAndOrderedRules() {
        var request = new ScreeningQueryRequest(MarketAssetType.STOCK, scope, null, List.of(
                new MetricConditionGroupRequest(List.of(new MetricConditionRequest("M", "IN", List.of("a", "b"), "OR"),
                        new MetricConditionRequest("N", "IS_NULL", null, null))),
                new MetricConditionGroupRequest(List.of(new MetricConditionRequest("M", "NOT_IN", List.of(1, 2), null)))),
                "AND", "M", "DESC");
        var execution = stores.executions.create(ResultType.FILTERING, request, List.of(), List.of("A", "B"), List.of("M", "N"), 0);
        assertEquals(request, stores.codec.request(execution, ScreeningQueryRequest.class));
        assertFalse(execution.getScopeParamsJson().contains("conditionGroups"));
        assertFalse(execution.getMetricParamsJson().contains("targetScope"));
        assertFalse(execution.getExecutionParamsJson().contains("targetType"));
        assertEquals(2, stores.codec.readMap(execution.getResolvedScopeJson()).get("count"));
        assertEquals(0, execution.getResultCount());
        var ranking = new RankingQueryRequest(MarketAssetType.STOCK, scope, java.time.LocalDateTime.of(2026, 11, 30, 10, 0),
                List.of(new RankingRuleRequest("N", "ASC", 1), new RankingRuleRequest("M", "DESC", 0)), 3);
        var ranked = stores.executions.create(ResultType.RANKING, ranking, List.of(), List.of("A", "B"), List.of("N", "M"), 0);
        assertEquals(ranking, stores.codec.request(ranked, RankingQueryRequest.class));
        var comparison = new ComparisonQueryRequest(MarketAssetType.INDEX, List.of("Z", "A"), List.of("N", "M"), null);
        var compared = stores.executions.create(ResultType.COMPARISON, comparison, Map.of(), List.of("Z", "A"), List.of("N", "M"), 2);
        assertEquals(comparison, stores.codec.request(compared, ComparisonQueryRequest.class));
        assertNotEquals(execution.getExecutionId(), ranked.getExecutionId());
        var decodedMap = stores.codec.read("{\"value\":123456789.123456789123456789}", Map.class);
        assertEquals(new java.math.BigDecimal("123456789.123456789123456789"), decodedMap.get("value"));
    }

    @Test
    void durableExecutionRetainsExactDecimalsMetadataFullScopeAndOriginalRowsAfterCacheLoss() {
        MetricValueQueryService metrics = mock(MetricValueQueryService.class);
        MarketTargetService market = mock(MarketTargetService.class);
        when(market.resolveScope(any(), any())).thenReturn(java.util.stream.IntStream.range(0, 100).mapToObj(i ->
                new MarketTargetService.TargetRef(MarketAssetType.STOCK, "A" + i, "Name" + i)).toList());
        BigDecimal exact = new BigDecimal("123456789.123456789123456789");
        when(metrics.queryMetricValues(any())).thenAnswer(call -> {
            MetricQueryRequest query = call.getArgument(0);
            return query.targetCodes().stream().map(code -> {
                var value = new MetricValueView(); value.setMetricCode("M"); value.setTargetCode(code); value.setValue(exact); return value;
            }).toList();
        });
        var service = new RankingServiceImpl(metrics, market, results, cache.cache, cache.objectMapper, stores.executions, stores.snapshots, stores.codec);
        var request = new RankingQueryRequest(MarketAssetType.STOCK, scope, null, List.of(new RankingRuleRequest("M", "DESC", 0)), 3);
        var first = service.execute(request, 1, 1);
        cache.data.clear(); clearInvocations(metrics, market);
        var page = service.getResultPage(first.getQueryId(), 2, 1);
        assertEquals(exact, page.getRows().get(0).getMetricValues().get("M"));
        assertEquals(3, page.getTotal()); assertEquals(100, page.getExecution().getResolvedScope().get("count"));
        var saved = service.saveResult(new RankingResultSaveRequest(first.getQueryId(), Map.of("pageSize", 1)));
        assertEquals(2, saved.getSchemaVersion()); assertEquals("VERIFIED", saved.getTrust());
        assertEquals(first.getExecution().getExecutedAt(), saved.getExecutedAt()); assertNotNull(saved.getSavedAt());
        var full = service.getSavedResult(saved.getResultId()); assertEquals(3, full.getResult().getRows().size());
        assertEquals(saved.getResultId(), service.saveResult(new RankingResultSaveRequest(first.getQueryId(), Map.of("pageSize", 1))).getResultId());
        assertEquals(1, stores.resultRows.size()); assertEquals(1, stores.snapshotRows.size());
        assertFalse(stores.resultRows.values().iterator().next().getResultSummaryJson().contains("rankingRules"));
        verifyNoInteractions(metrics, market);
        var wrongType = assertThrows(BusinessException.class, () -> stores.executions.require(ResultType.FILTERING, first.getQueryId()));
        assertEquals(41001, wrongType.getCode());
    }

    @Test
    void redisUnavailableStillReturnsAndSavesPersistedEmptyResultsButDatabaseFailureFailsExecution() {
        var metrics = mock(MetricValueQueryService.class); var market = mock(MarketTargetService.class);
        when(market.resolveScope(any(), any())).thenReturn(List.of());
        var unavailableCache = mock(AnalysisResultCache.class);
        doThrow(new org.springframework.data.redis.RedisConnectionFailureException("offline")).when(unavailableCache)
                .store(any(), anyString(), any(), any(), anyList());
        when(unavailableCache.page(any(), anyString(), anyInt(), anyInt(), any(), any()))
                .thenThrow(new org.springframework.data.redis.RedisConnectionFailureException("offline"));
        var service = new RankingServiceImpl(metrics, market, results, unavailableCache, cache.objectMapper, stores.executions, stores.snapshots, stores.codec);
        var request = new RankingQueryRequest(MarketAssetType.STOCK, scope, null, List.of(new RankingRuleRequest("M", "DESC", 0)), 50);
        var first = service.execute(request, 1, 20); assertEquals(0, first.getTotal());
        assertEquals(0, service.saveResult(new RankingResultSaveRequest(first.getQueryId())).getResult().getTotal());
        verifyNoInteractions(metrics);
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("write failed")).when(stores.executionMapper).insert(any(AnalysisExecution.class));
        assertThrows(org.springframework.dao.DataAccessException.class, () -> service.execute(request, 1, 20));
    }

    @Test
    void comparisonSavesOnlyServerExecutionAndLegacySnapshotsRemainUnverified() {
        var metrics = mock(MetricValueQueryService.class); var market = mock(MarketTargetService.class);
        when(metrics.queryMetricValues(any())).thenReturn(List.of()); when(market.findByCodes(any(), anyList())).thenReturn(List.of());
        var service = new ComparisonServiceImpl(metrics, stores.metricMapper, results, market, stores.executions, stores.snapshots, stores.codec);
        var first = service.execute(new ComparisonQueryRequest(MarketAssetType.STOCK, List.of("B", "A"), List.of("M"), null));
        var saved = service.saveResult(new ComparisonResultSaveRequest(first.getQueryId()));
        assertEquals(List.of("B", "A"), saved.getRequest().targetCodes());
        assertEquals("B", saved.getResult().getTargets().get(0).getTargetCode());
        assertEquals(first.getExecution().getExecutedAt(), saved.getExecutedAt());
        assertThrows(BusinessException.class, () -> service.saveResult(new ComparisonResultSaveRequest(null)));
        // Old request+matrix JSON cannot deserialize into a usable execution identifier.
        var forged = stores.codec.read("{\"request\":{},\"result\":{}}", com.fasterxml.jackson.databind.JsonNode.class);
        assertFalse(forged.has("queryId"));
        var legacy = new ComparisonSnapshotView(); legacy.setResultId("old"); legacy.setRequest(saved.getRequest()); legacy.setResult(first);
        stores.resultRows.put("old", new AppResult().setResultId("old").setResultType(ResultType.COMPARISON).setRelatedObjectType("COMPARISON_SNAPSHOT").setResultSummaryJson(stores.codec.write(legacy)));
        var old = service.getSavedResult("old"); assertEquals("LEGACY_UNVERIFIED", old.getTrust()); assertEquals(1, old.getSchemaVersion());
    }

    @Test
    void metadataFreezesScopeLabelsAndMetricValueTypeBeforeEnteringTheWriteTransaction() {
        var metric = new AppMetric().setMetricCode("M").setMetricName("历史名称").setTargetType("STOCK").setDatasetCode("D").setFieldCode("F");
        when(stores.metricMapper.selectList(any())).thenReturn(List.of(metric));
        var field = new com.exchange.platform.collection.api.response.dataType.DataTypeFieldView(); field.setFieldCode("F"); field.setFieldType("DECIMAL");
        var dataset = new com.exchange.platform.collection.api.response.execution.MetricDatasetConfigView(); dataset.setFields(List.of(field));
        when(stores.datasets.getDatasetsForMetricConfiguration(any())).thenAnswer(call -> {
            assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
            return Map.of("D", dataset);
        });
        var options = new TargetScopeOptionsView(); options.setBoard(List.of(new TargetScopeOptionView("B", "历史板块"), new TargetScopeOptionView("OTHER", "其他板块")));
        when(stores.targets.getScopeOptions(any())).thenReturn(options);
        var request = new RankingQueryRequest(MarketAssetType.STOCK, scope, null, List.of(new RankingRuleRequest("M", "DESC", 0)), 3);
        var execution = stores.executions.create(ResultType.RANKING, request, List.of(), List.of(), List.of("M"), 0);
        metric.setMetricName("新名称"); options.getBoard().get(0).setName("新板块"); field.setFieldType("STRING");
        var metadata = stores.codec.readMap(execution.getDisplayMetadataJson());
        assertEquals("历史名称", ((Map<?, ?>) ((Map<?, ?>) metadata.get("metrics")).get("M")).get("metricName"));
        assertEquals("DECIMAL", ((Map<?, ?>) ((Map<?, ?>) metadata.get("metrics")).get("M")).get("valueType"));
        var board = (List<?>) ((Map<?, ?>) metadata.get("scopeOptions")).get("board");
        assertEquals(1, board.size()); assertEquals("历史板块", ((Map<?, ?>) board.get(0)).get("name"));
    }

    @Test
    void viewStateRejectsInvalidSizesAndDropsDraftPageAndSelection() {
        assertThrows(BusinessException.class, () -> stores.snapshots.normalizeView(Map.of("pageSize", 201)));
        assertThrows(BusinessException.class, () -> stores.snapshots.normalizeView(Map.of("pageSize", "1.5")));
        assertEquals(Map.of("pageSize", 20), stores.snapshots.normalizeView(Map.of("pageNo", 10, "selectedCodes", List.of("A"), "draft", Map.of())));
        var request = new RankingQueryRequest(MarketAssetType.STOCK, scope, null, List.of(new RankingRuleRequest("M", "DESC", 0)), 3);
        var execution = stores.executions.create(ResultType.RANKING, request, List.of(), List.of(), List.of("M"), 0);
        assertEquals(stores.snapshots.save(ResultType.RANKING, execution, Map.of("sortMetricCode", "ignored"), null).getResultId(),
                stores.snapshots.save(ResultType.RANKING, execution, Map.of(), null).getResultId());
    }
}
