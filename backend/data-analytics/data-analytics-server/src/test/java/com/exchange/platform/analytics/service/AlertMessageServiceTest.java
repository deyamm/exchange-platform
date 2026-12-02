package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.time.LocalDateTime;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.service.impl.AlertMessageServiceImpl;
import com.exchange.platform.analytics.service.support.AlertEvaluationWriter;
import com.exchange.platform.analytics.service.support.AlertEvaluationWriter.WorkItem;

class AlertMessageServiceTest {
    static MetricValueView value(String type, String code, int value, int day) {
        var row = new MetricValueView(); row.setTargetType(type); row.setTargetCode(code); row.setMetricCode("M");
        row.setValue(value); row.setDataTime("2026-12-" + String.format("%02d", day) + "T15:00:00"); return row;
    }
    @Test void bindingsHaveIndependentWatermarksAndFalseToTrueTransitions() {
        var f = new AlertRuleTestFixture(); var messages = mock(AlertMessageMapper.class);
        when(f.rules.selectForUpdate(1L)).thenReturn(f.rule()); when(f.metrics.selectOne(any())).thenReturn(f.metric());
        when(f.targets.selectForUpdate(11L)).thenReturn(f.target(11, "STOCK", "A"));
        when(f.targets.selectForUpdate(12L)).thenReturn(f.target(12, "STOCK", "B"));
        var state = new HashMap<Long, AlertRuleRuntime>();
        when(f.runtimes.selectForUpdate(anyLong())).thenAnswer(call -> state.get(call.getArgument(0)));
        doAnswer(call -> { AlertRuleRuntime rt = call.getArgument(0); rt.setId(rt.getBindingId()); state.put(rt.getBindingId(), rt); return 1; }).when(f.runtimes).insert(any());
        var writer = new AlertEvaluationWriter(f.rules, f.targets, f.runtimes, messages, f.metrics);
        var a = new WorkItem(1L, 1L, 11L, "STOCK", "A", "M"); var b = new WorkItem(1L, 1L, 12L, "STOCK", "B", "M");
        assertEquals(1, writer.commit(a, value("STOCK", "A", 20, 2)));
        assertEquals(0, writer.commit(a, value("STOCK", "A", 20, 2))); // 同时间不重复。
        assertEquals(0, writer.commit(b, value("STOCK", "B", 5, 1)));
        assertEquals(1, writer.commit(b, value("STOCK", "B", 20, 2)));
        assertEquals(0, writer.commit(a, value("STOCK", "A", 5, 1))); // 旧值不能回退。
        assertTrue(state.get(11L).getConditionTrue()); assertTrue(state.get(12L).getConditionTrue());
        verify(messages, times(2)).insert(any());
    }
    @Test void removedDisabledOrEditedWorkCannotCreateRuntimeOrMessages() {
        var f = new AlertRuleTestFixture(); var messages = mock(AlertMessageMapper.class);
        var writer = new AlertEvaluationWriter(f.rules, f.targets, f.runtimes, messages, f.metrics);
        var item = new WorkItem(1L, 1L, 11L, "STOCK", "A", "M");
        when(f.rules.selectForUpdate(1L)).thenReturn(null); assertEquals(0, writer.commit(item, value("STOCK", "A", 20, 1)));
        when(f.rules.selectForUpdate(1L)).thenReturn(f.rule().setConfigVersion(2L)); assertEquals(0, writer.commit(item, value("STOCK", "A", 20, 1)));
        when(f.rules.selectForUpdate(1L)).thenReturn(f.rule().setStatus(com.exchange.platform.analytics.api.enums.CommonStatus.DISABLED));
        assertEquals(0, writer.commit(item, value("STOCK", "A", 20, 1)));
        when(f.rules.selectForUpdate(1L)).thenReturn(f.rule()); when(f.targets.selectForUpdate(11L)).thenReturn(null);
        assertEquals(0, writer.commit(item, value("STOCK", "A", 20, 1)));
        verifyNoInteractions(f.runtimes, messages);
    }
    @Test void sameCodeAcrossTypesNeverSharesMetricValuesAndZeroBindingsDoNotFetch() {
        var rules = mock(AlertRuleMapper.class); var targets = mock(AlertRuleTargetMapper.class); var metrics = mock(MetricMapper.class);
        var values = mock(MetricValueQueryService.class); var writer = mock(AlertEvaluationWriter.class);
        when(rules.selectList(any())).thenReturn(List.of(AlertRuleTestFixture.rule()));
        when(metrics.selectList(any())).thenReturn(List.of(AlertRuleTestFixture.metric()));
        when(targets.selectBatch(anyLong(), anyLong(), anyInt())).thenReturn(List.of());
        var service = new AlertMessageServiceImpl(rules, mock(AlertMessageMapper.class), targets, metrics, values, writer);
        assertEquals(0, service.evaluateEnabledRules()); verifyNoInteractions(values);
        when(targets.selectBatch(anyLong(), anyLong(), anyInt())).thenReturn(List.of(AlertRuleTestFixture.target(11, "STOCK", "A")));
        when(values.queryMetricValues(any())).thenReturn(List.of(value("INDEX", "A", 20, 1)));
        service.evaluateEnabledRules(); verifyNoInteractions(writer);
        when(values.queryMetricValues(any())).thenReturn(List.of(value("STOCK", "A", 20, 1)));
        service.evaluateEnabledRules(); verify(writer).commit(any(), any());
    }
    @Test void batchingIsBoundedAndWriterFailureDoesNotPreventOtherBindings() {
        var f = new AlertRuleTestFixture(); var values = mock(MetricValueQueryService.class); var writer = mock(AlertEvaluationWriter.class);
        when(f.rules.selectList(any())).thenReturn(List.of(f.rule())); when(f.metrics.selectList(any())).thenReturn(List.of(f.metric()));
        var bindings = java.util.stream.LongStream.rangeClosed(1, 205).mapToObj(id -> f.target(id, "STOCK", "T" + id)).toList();
        when(f.targets.selectBatch(1L, 0L, 200)).thenReturn(bindings.subList(0, 200));
        when(f.targets.selectBatch(1L, 200L, 200)).thenReturn(bindings.subList(200, 205));
        when(values.queryMetricValues(any())).thenAnswer(call -> {
            var request = (com.exchange.platform.analytics.api.request.MetricQueryRequest)call.getArgument(0);
            assertTrue(request.targetCodes().size() <= 200); assertEquals(1, request.metricCodes().size());
            return request.targetCodes().stream().map(code -> value("STOCK", code, 20, 1)).toList();
        });
        when(writer.commit(any(), any())).thenAnswer(call -> { if (((WorkItem)call.getArgument(0)).bindingId() == 1) throw new IllegalStateException("expected isolated failure"); return 1; });
        var service = new AlertMessageServiceImpl(f.rules, mock(AlertMessageMapper.class), f.targets, f.metrics, values, writer);
        assertEquals(204, service.evaluateEnabledRules()); verify(values, times(2)).queryMetricValues(any()); verify(writer, times(205)).commit(any(), any());
    }
}
