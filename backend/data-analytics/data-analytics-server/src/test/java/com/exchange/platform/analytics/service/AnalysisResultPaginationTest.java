package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.api.response.*;
import com.exchange.platform.analytics.entity.AppResult;
import com.exchange.platform.analytics.mapper.AppResultMapper;
import com.exchange.platform.analytics.service.impl.RankingServiceImpl;
import com.exchange.platform.analytics.service.impl.ScreeningServiceImpl;
import com.exchange.platform.analytics.service.support.AnalysisResultCache;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import java.util.ArrayList;

class AnalysisResultPaginationTest {
    private final ResultCacheFixture fixture = new ResultCacheFixture();
    private final MetricValueQueryService metrics = mock(MetricValueQueryService.class);
    private final MarketTargetService targets = mock(MarketTargetService.class);
    private final AppResultMapper results = mock(AppResultMapper.class);
    private final AnalysisStoreFixture stores = new AnalysisStoreFixture(fixture.objectMapper, results);
    private final RankingServiceImpl ranking = new RankingServiceImpl(metrics, targets, fixture.cache,
            stores.executions, stores.snapshots);
    private final ScreeningServiceImpl screening = new ScreeningServiceImpl(metrics, targets, fixture.cache,
            stores.executions, stores.snapshots);
    private final TargetScopeRequest scope = new TargetScopeRequest(MarketAssetType.STOCK, "ALL", List.of(), null,
            null);
    private final LocalDateTime asOf = LocalDateTime.of(2026, 11, 27, 15, 0);

    @BeforeEach
    void universe() {
        when(targets.resolveScope(any(), any())).thenReturn(IntStream.range(0, 65)
                .mapToObj(i -> new MarketTargetService.TargetRef(MarketAssetType.STOCK, code(i), "名称" + i)).toList());
        TemporalTestSupport.bridge(metrics);
        when(metrics.queryMetricValues(any())).thenAnswer(call -> {
            MetricQueryRequest request = call.getArgument(0);
            return request.targetCodes().stream().map(code -> {
                MetricValueView value = new MetricValueView();
                value.setTargetCode(code);
                value.setMetricCode("M");
                value.setValue(new BigDecimal(code));
                return value;
            }).toList();
        });
    }

    @Test
    void filteringPagesTheSortedCompleteMatchSetWithoutRequeryingMetrics() {
        ScreeningResultView first = screening.execute(filter(5), 1, 20);
        assertEquals(60, first.getTotal());
        assertEquals(20, first.getRows().size());
        assertEquals(code(64), first.getRows().get(0).getTargetCode());
        clearInvocations(metrics, targets, fixture.hashes);
        ScreeningResultView second = screening.getResultPage(first.getQueryId(), 2, 20);
        assertEquals(code(44), second.getRows().get(0).getTargetCode());
        assertEquals(60, second.getTotal());
        assertEquals(2, second.getPageNo());
        verifyNoInteractions(metrics, targets);
        verify(fixture.hashes).multiGet(anyString(),
                eq(IntStream.range(20, 40).mapToObj(i -> "row:" + (59 - i)).toList()));
        ScreeningResultView resized = screening.getResultPage(first.getQueryId(), 2, 50);
        assertEquals(10, resized.getRows().size());
        assertTrue(screening.getResultPage(first.getQueryId(), Integer.MAX_VALUE, 200).getRows().isEmpty());
    }

    @Test
    void filteringChangesSortOnTheSameCacheAndReusesItsIndexWithoutRequerying() {
        ScreeningResultView first = screening.execute(filter(5), 1, 20);
        String id = first.getQueryId();
        LocalDateTime executedAt = fixture.cache
                .all(ResultType.FILTERING, id, ScreeningQueryRequest.class, ScreeningResultRowView.class).executedAt();
        clearInvocations(metrics, targets, fixture.redis, fixture.hashes);
        ScreeningResultView ascending = screening.getResultPage(id, 1, 20, "M", "ASC");
        assertEquals(id, ascending.getQueryId());
        assertEquals(code(5), ascending.getRows().get(0).getTargetCode());
        assertEquals(60, ascending.getTotal());
        clearInvocations(fixture.hashes);
        ScreeningResultView second = screening.getResultPage(id, 2, 20, "M", "ASC");
        assertEquals(code(25), second.getRows().get(0).getTargetCode());
        verify(fixture.hashes).multiGet(anyString(), eq(IntStream.range(20, 40).mapToObj(i -> "row:" + i).toList()));
        verify(fixture.hashes, times(1)).multiGet(anyString(), anyList());
        assertEquals(code(64), screening.getResultPage(id, 1, 20, "M", "DESC").getRows().get(0).getTargetCode());
        assertEquals(code(5), screening.getResultPage(id, 1, 20, "", "").getRows().get(0).getTargetCode());
        assertEquals(executedAt, fixture.cache
                .all(ResultType.FILTERING, id, ScreeningQueryRequest.class, ScreeningResultRowView.class).executedAt());
        assertEquals(1, fixture.data.size());
        verify(fixture.redis, never()).expire(anyString(), any(Duration.class));
        verifyNoInteractions(metrics, targets);
    }

    @Test
    void filteringSortRejectsUnknownMetricsInvalidDirectionsAndExpiredCaches() {
        ScreeningResultView first = screening.execute(filter(5), 1, 20);
        clearInvocations(metrics, targets);
        assertEquals(40001, assertThrows(BusinessException.class,
                () -> screening.getResultPage(first.getQueryId(), 1, 20, "unknown", "ASC")).getCode());
        assertEquals(40001, assertThrows(BusinessException.class,
                () -> screening.getResultPage(first.getQueryId(), 1, 20, "M", "invalid")).getCode());
        assertEquals(40001, assertThrows(BusinessException.class,
                () -> screening.getResultPage(first.getQueryId(), 1, 20, "", "DESC")).getCode());
        assertThrows(BusinessException.class, () -> screening.getResultPage(first.getQueryId(), 0, 20, "M", "ASC"));
        assertThrows(BusinessException.class, () -> screening.getResultPage(first.getQueryId(), 1, 201, "M", "ASC"));
        fixture.data.clear();
        assertEquals(41001, assertThrows(BusinessException.class,
                () -> screening.getResultPage(first.getQueryId(), 1, 20, "M", "ASC")).getCode());
        verifyNoInteractions(metrics, targets);
    }

    @Test
    void filteringSortSwitchesMetricsAndKeepsMissingValuesLastAndTiesStable() {
        ScreeningQueryRequest request = new ScreeningQueryRequest(MarketAssetType.STOCK, scope, asOf,
                List.of(new MetricConditionGroupRequest(
                        List.of(TemporalTestSupport.condition("M", "IS_NOT_NULL", null, "AND"),
                                TemporalTestSupport.condition("N", "IS_NOT_NULL", null, null)))),
                "AND", null, null, 2);
        ArrayList<ScreeningResultRowView> rows = new java.util.ArrayList<ScreeningResultRowView>();
        for (int i : new int[] { 3, 2, 0, 1 }) {
            ScreeningResultRowView row = new ScreeningResultRowView();
            row.setTargetCode(code(i));
            Map<String, Object> values = new java.util.HashMap<>();
            values.put("M", i == 0 ? null : new BigDecimal(i < 3 ? "10.000000000000000001" : "2"));
            values.put("N", i == 0 ? null : new BigDecimal(i));
            row.setExpressionValues(values);
            rows.add(row);
        }
        String id = fixture.cache.store(ResultType.FILTERING, request, rows);
        assertEquals(List.of(code(3), code(1), code(2), code(0)), screening.getResultPage(id, 1, 20, "M", "ASC")
                .getRows().stream().map(ScreeningResultRowView::getTargetCode).toList());
        assertEquals(List.of(code(1), code(2), code(3), code(0)), screening.getResultPage(id, 1, 20, "M", "DESC")
                .getRows().stream().map(ScreeningResultRowView::getTargetCode).toList());
        assertEquals(List.of(code(3), code(2), code(1), code(0)), screening.getResultPage(id, 1, 20, "N", "DESC")
                .getRows().stream().map(ScreeningResultRowView::getTargetCode).toList());
        assertEquals(List.of(code(3), code(2), code(0), code(1)), screening.getResultPage(id, 1, 20, "", "").getRows()
                .stream().map(ScreeningResultRowView::getTargetCode).toList());
        verifyNoInteractions(metrics, targets);
    }

    @Test
    void filteringSnapshotUsesTheCurrentSortAndOriginalValuesAndExecutionTime() {
        ScreeningResultView first = screening.execute(filter(5), 1, 20);
        AnalysisResultCache.CachedResult<ScreeningQueryRequest, ScreeningResultRowView> original = fixture.cache.all(ResultType.FILTERING, first.getQueryId(), ScreeningQueryRequest.class,
                ScreeningResultRowView.class);
        clearInvocations(metrics, targets);
        ScreeningSnapshotView saved = screening.saveResult(new ScreeningResultSaveRequest(first.getQueryId(), "M", "ASC"));
        ArgumentCaptor<AppResult> entity = ArgumentCaptor.forClass(AppResult.class);
        verify(results).insert(entity.capture());
        ScreeningSnapshotView full = screening.getSavedResult(saved.getResultId());
        assertEquals(original.executedAt(), full.getExecutedAt());
        assertEquals("DESC", full.getRequest().sortDirection());
        assertEquals("ASC", full.getViewState().get("sortDirection"));
        assertEquals(filter(5).conditionGroups(), full.getRequest().conditionGroups());
        assertEquals(60, full.getResult().getRows().size());
        assertEquals(code(5), full.getResult().getRows().get(0).getTargetCode());
        assertEquals(code(64), full.getResult().getRows().get(59).getTargetCode());
        assertEquals(code(64), screening.getResultPage(first.getQueryId(), 1, 20).getRows().get(0).getTargetCode());
        verifyNoInteractions(metrics, targets);
    }

    @Test
    void rankingTotalIsTopNAndRanksAreGlobalAcrossPages() {
        RankingResultView first = ranking.execute(rank(25), 1, 20);
        assertEquals(25, first.getTotal());
        assertEquals(20, first.getRows().size());
        assertEquals(1, first.getRows().get(0).getRank());
        RankingResultView last = ranking.getResultPage(first.getQueryId(), 2, 20);
        assertEquals(5, last.getRows().size());
        assertEquals(21, last.getRows().get(0).getRank());
        assertEquals(code(44), last.getRows().get(0).getTargetCode());
        assertTrue(ranking.getResultPage(first.getQueryId(), 3, 20).getRows().isEmpty());
        assertEquals(65, ranking.execute(rank(100), 1, 20).getTotal());
        assertEquals(50, ranking.execute(rank(null), 1, 20).getTotal());
    }

    @Test
    void filteringSnapshotSavesEveryCachedRowAndTheOriginalExecutedRequest() {
        ScreeningQueryRequest request = filter(5);
        ScreeningResultView first = screening.execute(request, 1, 20);
        clearInvocations(metrics, targets);
        ScreeningSnapshotView saved = screening.saveResult(new ScreeningResultSaveRequest(first.getQueryId()));
        assertEquals(20, saved.getResult().getRows().size());
        ArgumentCaptor<AppResult> entity = ArgumentCaptor.forClass(AppResult.class);
        verify(results).insert(entity.capture());
        ScreeningSnapshotView full = screening.getSavedResult(saved.getResultId());
        assertEquals(request, full.getRequest());
        assertEquals(asOf, entity.getValue().getSourceDataTime());
        assertEquals(60, full.getResult().getRows().size());
        assertEquals(60, full.getResult().getTotal());
        assertNull(full.getResult().getQueryId());
        assertEquals(first.getQueryId(), full.getExecution().getExecutionId());
        assertTrue(full.getExecution().getDisplayMetadata().containsKey("metadata"));
        assertTrue(full.getResult().getRows().stream().noneMatch(row -> row.getAnalysis().containsKey("metadata")));
        fixture.data.clear();
        ScreeningSnapshotView historicalPage = screening.getSavedResult(saved.getResultId(), 3, 20);
        assertEquals(code(24), historicalPage.getResult().getRows().get(0).getTargetCode());
        verifyNoInteractions(metrics, targets);
    }

    @Test
    void rankingSnapshotContainsTheCompleteTopNWithOriginalRulesAndValues() {
        RankingQueryRequest request = rank(25);
        RankingResultView first = ranking.execute(request, 1, 20);
        clearInvocations(metrics, targets);
        RankingSnapshotView saved = ranking.saveResult(new RankingResultSaveRequest(first.getQueryId()));
        ArgumentCaptor<AppResult> entity = ArgumentCaptor.forClass(AppResult.class);
        verify(results).insert(entity.capture());
        RankingSnapshotView full = ranking.getSavedResult(saved.getResultId());
        assertEquals(request, full.getRequest());
        assertEquals(25, full.getResult().getRows().size());
        assertEquals(25, full.getResult().getRows().get(24).getRank());
        RankingSnapshotView second = ranking.getSavedResult(saved.getResultId(), 2, 20);
        assertEquals(5, second.getResult().getRows().size());
        verifyNoInteractions(metrics, targets);
    }

    @Test
    void emptyCacheResultsRemainReadableAndEveryResultHasAnExplicitTtl() {
        ScreeningResultView empty = screening.execute(filter(100), 1, 20);
        assertEquals(0, empty.getTotal());
        assertTrue(empty.getRows().isEmpty());
        assertTrue(screening.getResultPage(empty.getQueryId(), 2, 20).getRows().isEmpty());
        verify(fixture.redis).expire(anyString(), eq(Duration.ofMinutes(30)));
        ScreeningSnapshotView saved = screening.saveResult(new ScreeningResultSaveRequest(empty.getQueryId()));
        assertTrue(saved.getResult().getRows().isEmpty());
    }

    @Test
    void invalidPagesExpiryAndWrongResultTypesFailExplicitlyWithoutRecalculation() {
        assertThrows(BusinessException.class, () -> ranking.execute(rank(25), 0, 20));
        assertThrows(BusinessException.class, () -> screening.execute(filter(0), 1, 201));
        verifyNoInteractions(metrics);
        RankingResultView first = ranking.execute(rank(25), 1, 20);
        assertThrows(BusinessException.class, () -> screening.getResultPage(first.getQueryId(), 1, 20));
        assertThrows(BusinessException.class, () -> ranking.getResultPage("invalid", 1, 20));
        fixture.data.clear();
        assertEquals(41001,
                assertThrows(BusinessException.class, () -> ranking.getResultPage(first.getQueryId(), 1, 20))
                        .getCode());
        assertThrows(BusinessException.class,
                () -> ranking.saveResult(new RankingResultSaveRequest(first.getQueryId())));
    }

    @Test
    void expiryBetweenMetadataAndRowsCannotReturnAnIncompletePage() {
        RankingResultView first = ranking.execute(rank(25), 1, 20);
        fixture.data.values().forEach(fields -> fields.remove("row:20"));
        assertEquals(41001,
                assertThrows(BusinessException.class, () -> ranking.getResultPage(first.getQueryId(), 2, 20))
                        .getCode());
    }

    private ScreeningQueryRequest filter(int minimum) {
        return new ScreeningQueryRequest(MarketAssetType.STOCK, scope, asOf, List
                .of(new MetricConditionGroupRequest(List.of(TemporalTestSupport.condition("M", "GTE", minimum, null)))),
                "AND", "M", "DESC", 2);
    }

    private RankingQueryRequest rank(Integer topN) {
        return new RankingQueryRequest(MarketAssetType.STOCK, scope, asOf,
                List.of(new RankingRuleRequest(TemporalTestSupport.raw("M"), "DESC", 0)), topN, List.of(), "AND", 2);
    }

    private static String code(int i) {
        return String.format("%03d", i);
    }
}
