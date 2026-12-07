package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.exchange.platform.analytics.api.request.MetricConditionGroupRequest;
import com.exchange.platform.analytics.api.request.MetricConditionRequest;
import com.exchange.platform.analytics.api.request.MetricQueryRequest;
import com.exchange.platform.analytics.api.request.ScreeningQueryRequest;
import com.exchange.platform.analytics.api.request.ScreeningResultSaveRequest;
import com.exchange.platform.analytics.api.request.TargetScopeRequest;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.analytics.entity.AppResult;
import com.exchange.platform.analytics.mapper.AppResultMapper;
import com.exchange.platform.analytics.service.impl.ScreeningServiceImpl;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.analytics.api.response.ScreeningResultView;
import com.exchange.platform.analytics.api.response.ScreeningSnapshotView;
import com.fasterxml.jackson.databind.JsonNode;

class ScreeningConditionTest {
    private final ResultCacheFixture fixture = new ResultCacheFixture();
    private final MetricValueQueryService metrics = mock(MetricValueQueryService.class);
    private final MarketTargetService targets = mock(MarketTargetService.class);
    private final AppResultMapper results = mock(AppResultMapper.class);
    private final AnalysisStoreFixture stores = new AnalysisStoreFixture(fixture.objectMapper, results);
    private final ScreeningServiceImpl screening = new ScreeningServiceImpl(metrics, targets, fixture.cache,
            stores.executions, stores.snapshots);
    private final TargetScopeRequest scope = new TargetScopeRequest(MarketAssetType.STOCK, "ALL", List.of(), null,
            null);

    @Test
    void andPrecedesOrForEveryTruthAssignmentAndBothGroupOperators() {
        List<List<String>> connectors = List.of(List.of("OR", "AND", "OR", "AND"), List.of("AND", "OR", "AND", "OR"),
                List.of("AND", "AND", "AND", "AND"), List.of("OR", "OR", "OR", "OR"));
        // Explicit boolean expressions provide an independent precedence oracle.
        List<IntPredicate> expectedExpressions = List.of(
                bits -> bit(bits, 0) || bit(bits, 1) && bit(bits, 2) || bit(bits, 3) && bit(bits, 4),
                bits -> bit(bits, 0) && bit(bits, 1) || bit(bits, 2) && bit(bits, 3) || bit(bits, 4),
                bits -> bit(bits, 0) && bit(bits, 1) && bit(bits, 2) && bit(bits, 3) && bit(bits, 4),
                bits -> bit(bits, 0) || bit(bits, 1) || bit(bits, 2) || bit(bits, 3) || bit(bits, 4));
        universe(IntStream.range(0, 128).mapToObj(bits -> {
            Map<String, Object> values = new LinkedHashMap<>();
            IntStream.range(0, 7).filter(index -> bit(bits, index)).forEach(index -> values.put("M" + index, 1));
            return values;
        }).toList());

        for (int scenario = 0; scenario < connectors.size(); scenario++) {
            List<MetricConditionRequest> conditions = new ArrayList<>();
            for (int index = 0; index < 5; index++) {
                conditions.add(TemporalTestSupport.condition("M" + index, "IS_NOT_NULL", null,
                        index < 4 ? connectors.get(scenario).get(index) : null));
            }
            List<MetricConditionGroupRequest> groups = List.of(new MetricConditionGroupRequest(conditions),
                    group(TemporalTestSupport.condition("M5", "IS_NOT_NULL", null, "OR"),
                            TemporalTestSupport.condition("M6", "IS_NOT_NULL", null, null)));
            IntPredicate first = expectedExpressions.get(scenario);
            for (String outer : List.of("AND", "OR")) {
                List<String> expected = IntStream.range(0, 128).filter(bits -> {
                    boolean second = bit(bits, 5) || bit(bits, 6);
                    return "AND".equals(outer) ? first.test(bits) && second : first.test(bits) || second;
                }).mapToObj(String::valueOf).toList();
                ScreeningResultView actual = screening.execute(request(groups, outer), 1, 200);
                assertEquals(expected, actual.getRows().stream().map(row -> row.getTargetCode()).toList(),
                        "scenario=" + scenario + ", outer=" + outer);
                assertEquals(expected.size(), actual.getTotal());
            }
        }
    }

    @Test
    void duplicateBoundsQueryOneMetricAndPreserveTheOriginalRequestInSnapshots() {
        universe(List.of(Map.of("PE", 9), Map.of("PE", 10), Map.of("PE", 15), Map.of("PE", 20), Map.of("PE", 21),
                Map.of()));
        ScreeningQueryRequest request = request(List.of(group(TemporalTestSupport.condition("PE", "GTE", 10, "AND"),
                TemporalTestSupport.condition("PE", "LTE", 20, null))), "AND");
        ScreeningResultView actual = screening.execute(request);
        assertEquals(List.of("1", "2", "3"), actual.getRows().stream().map(row -> row.getTargetCode()).toList());
        ArgumentCaptor<MetricQueryRequest> query = ArgumentCaptor.forClass(MetricQueryRequest.class);
        verify(metrics).queryMetricValues(query.capture());
        assertEquals(List.of("PE"), query.getValue().metricCodes());

        JsonNode json = fixture.objectMapper.valueToTree(request);
        assertFalse(json.at("/conditionGroups/0").has("operator"));
        assertEquals("AND", json.at("/conditionGroups/0/conditions/0/nextOperator").asText());
        clearInvocations(metrics, targets);
        ScreeningSnapshotView saved = screening.saveResult(new ScreeningResultSaveRequest(actual.getQueryId()));
        ArgumentCaptor<AppResult> entity = ArgumentCaptor.forClass(AppResult.class);
        verify(results).insert(entity.capture());
        assertEquals(request, screening.getSavedResult(saved.getResultId()).getRequest());
        verifyNoInteractions(metrics, targets);
    }

    @Test
    void mixedExpressionsAreEvaluatedWithoutConvertingToHundredsOfGroups() {
        universe(List.of(Map.of("M", 1)));
        List<MetricConditionRequest> conditions = IntStream.range(0, 18)
                .mapToObj(index -> new MetricConditionRequest("c" + index, TemporalTestSupport.raw("M"), "IS_NOT_NULL",
                        null, null, index == 17 ? null : index % 2 == 0 ? "AND" : "OR"))
                .toList();
        assertEquals(1,
                screening.execute(request(List.of(new MetricConditionGroupRequest(conditions)), "AND")).getTotal());
        ArgumentCaptor<MetricQueryRequest> query = ArgumentCaptor.forClass(MetricQueryRequest.class);
        verify(metrics).queryMetricValues(query.capture());
        assertEquals(List.of("M"), query.getValue().metricCodes());
    }

    @Test
    void missingValuesOnlyMatchNullChecksAndNeverBecomeZero() {
        universe(List.of(Map.of(), Map.of("M", 0), Map.of("M", 2)));
        assertEquals(List.of("0"), matching(TemporalTestSupport.condition("M", "IS_NULL", null, null)));
        assertEquals(List.of("1", "2"), matching(TemporalTestSupport.condition("M", "IS_NOT_NULL", null, null)));
        assertEquals(List.of("1", "2"), matching(TemporalTestSupport.condition("M", "NE", 1, null)));
        assertEquals(List.of("1", "2"), matching(TemporalTestSupport.condition("M", "NOT_IN", List.of(1), null)));
        assertEquals(List.of("1"), matching(TemporalTestSupport.condition("M", "EQ", 0, null)));
    }

    @Test
    void invalidConnectorsAreRejectedBeforeResolvingTargetsOrReadingMetrics() {
        for (String connector : Arrays.asList(null, "", "XOR")) {
            assertInvalid(List.of(group(TemporalTestSupport.condition("A", "IS_NULL", null, connector),
                    TemporalTestSupport.condition("B", "IS_NULL", null, null))), "AND");
        }
        for (String connector : List.of("AND", "OR", "XOR", "")) {
            assertInvalid(List.of(group(TemporalTestSupport.condition("A", "IS_NULL", null, connector))), "AND");
        }
        assertInvalid(List.of(group(TemporalTestSupport.condition("A", "IS_NULL", null, null))), "XOR");
        verify(targets, never()).resolveScope(any(), any());
        verifyNoInteractions(metrics);
    }

    @Test
    void malformedConditionsAndRemovedBetweenOperatorFailAsBusinessErrors() {
        assertInvalid(null, "AND");
        assertInvalid(List.of(), "AND");
        assertInvalid(Arrays.asList((MetricConditionGroupRequest) null), "AND");
        assertInvalid(List.of(new MetricConditionGroupRequest(null)), "AND");
        assertInvalid(List.of(new MetricConditionGroupRequest(List.of())), "AND");
        assertInvalid(List.of(new MetricConditionGroupRequest(Arrays.asList((MetricConditionRequest) null))), "AND");
        for (MetricConditionRequest condition : List.of(TemporalTestSupport.condition(" ", "IS_NULL", null, null),
                TemporalTestSupport.condition("A", "BETWEEN", List.of(1, 2), null),
                TemporalTestSupport.condition("A", "GT", "text", null),
                TemporalTestSupport.condition("A", "EQ", null, null),
                TemporalTestSupport.condition("A", "IN", List.of(), null),
                TemporalTestSupport.condition("A", null, 1, null))) {
            assertInvalid(List.of(group(condition)), "AND");
        }
        verify(targets, never()).resolveScope(any(), any());
        verifyNoInteractions(metrics);
    }

    private void universe(List<Map<String, Object>> values) {
        when(targets.resolveScope(any(), any())).thenReturn(IntStream.range(0, values.size()).mapToObj(
                index -> new MarketTargetService.TargetRef(MarketAssetType.STOCK, String.valueOf(index), "标的" + index))
                .toList());
        TemporalTestSupport.bridge(metrics);
        when(metrics.queryMetricValues(any())).thenAnswer(call -> {
            MetricQueryRequest query = call.getArgument(0);
            List<MetricValueView> response = new ArrayList<>();
            query.targetCodes().forEach(code -> query.metricCodes().forEach(metric -> {
                Object actual = values.get(Integer.parseInt(code)).get(metric);
                if (actual != null) {
                    MetricValueView value = new MetricValueView();
                    value.setTargetCode(code);
                    value.setMetricCode(metric);
                    value.setValue(actual);
                    response.add(value);
                }
            }));
            return response;
        });
    }

    private List<String> matching(MetricConditionRequest condition) {
        return screening.execute(request(List.of(group(condition)), "AND")).getRows().stream()
                .map(row -> row.getTargetCode()).toList();
    }

    private void assertInvalid(List<MetricConditionGroupRequest> groups, String outer) {
        assertEquals(40001,
                assertThrows(BusinessException.class, () -> screening.execute(request(groups, outer))).getCode());
    }

    private ScreeningQueryRequest request(List<MetricConditionGroupRequest> groups, String outer) {
        return new ScreeningQueryRequest(MarketAssetType.STOCK, scope, null, groups, outer, null, null, 2);
    }

    private static MetricConditionGroupRequest group(MetricConditionRequest... conditions) {
        return new MetricConditionGroupRequest(Arrays.asList(conditions));
    }

    private static boolean bit(int bits, int index) {
        return (bits & (1 << index)) != 0;
    }
}
