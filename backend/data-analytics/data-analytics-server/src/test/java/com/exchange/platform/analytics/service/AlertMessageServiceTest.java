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
import com.exchange.platform.analytics.api.request.MetricConditionRequest;
import com.exchange.platform.analytics.service.support.TagEvaluationWriter;

/**
 * 提醒调度回归场景，重点验证绑定隔离、批处理及标签准备失败时的提醒兜底。
 */
class AlertMessageServiceTest {
    static Map<String, Object> value(String type, String code, int value, int day) {
        try {
            MetricConditionRequest condition = com.exchange.platform.analytics.service.support.MetricAnalysisService
                    .readCondition(AlertRuleTestFixture.rule().getConditionJson());
            Map<String, Object> result = TemporalTestSupport.evaluate(Map.of("sources",
                    Map.of(code, Map.of("M", Map.of("rows",
                            List.of(Map.of("periodKey", "2026-12-" + String.format("%02d", day), "value", value)),
                            "outputUnit", "%", "capabilities",
                            Map.of("dataType", "NUMBER", "semanticType", "NUMBER", "methods", List.of("NONE"),
                                    "geometricModes", List.of("VALUE"), "periods", List.of())))),
                    "expressions", List.of(), "groups",
                    List.of(Map.of("conditions", List
                            .of(com.exchange.platform.analytics.service.support.MetricAnalysisService.map(condition)))),
                    "groupOperator", "AND", "targetType", type)).get(code);
            return result;
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void bindingsHaveIndependentWatermarksAndFalseToTrueTransitions() {
        AlertRuleTestFixture f = new AlertRuleTestFixture();
        AlertMessageMapper messages = mock(AlertMessageMapper.class);
        when(f.rules.selectForUpdate(1L)).thenReturn(f.rule());
        when(f.metrics.selectByMetricCodeForUpdate("M")).thenReturn(f.metric());
        when(f.targets.selectForUpdate(11L)).thenReturn(f.target(11, "STOCK", "A"));
        when(f.targets.selectForUpdate(12L)).thenReturn(f.target(12, "STOCK", "B"));
        HashMap<Long, AlertRuleRuntime> state = new HashMap<Long, AlertRuleRuntime>();
        when(f.runtimes.selectForUpdate(anyLong())).thenAnswer(call -> state.get(call.getArgument(0)));
        doAnswer(call -> {
            AlertRuleRuntime rt = call.getArgument(0);
            rt.setId(rt.getBindingId());
            state.put(rt.getBindingId(), rt);
            return 1;
        }).when(f.runtimes).insert(any());
        AlertEvaluationWriter writer = new AlertEvaluationWriter(f.rules, f.targets, f.runtimes, messages, f.metrics);
        AlertEvaluationWriter.WorkItem a = new WorkItem(1L, 1L, 11L, "STOCK", "A", "M", AlertRuleTestFixture.rule().getConditionJson());
        AlertEvaluationWriter.WorkItem b = new WorkItem(1L, 1L, 12L, "STOCK", "B", "M", AlertRuleTestFixture.rule().getConditionJson());
        assertEquals(1, writer.commit(a, value("STOCK", "A", 20, 2)));
        assertEquals(0, writer.commit(a, value("STOCK", "A", 20, 2))); // 同时间不重复。
        assertEquals(0, writer.commit(b, value("STOCK", "B", 5, 1)));
        assertEquals(1, writer.commit(b, value("STOCK", "B", 20, 2)));
        assertEquals(0, writer.commit(a, value("STOCK", "A", 5, 1))); // 旧值不能回退。
        assertTrue(state.get(11L).getConditionTrue());
        assertTrue(state.get(12L).getConditionTrue());
        verify(messages, times(2)).insert(any());
    }

    @Test
    void removedDisabledOrEditedWorkCannotCreateRuntimeOrMessages() {
        AlertRuleTestFixture f = new AlertRuleTestFixture();
        AlertMessageMapper messages = mock(AlertMessageMapper.class);
        AlertEvaluationWriter writer = new AlertEvaluationWriter(f.rules, f.targets, f.runtimes, messages, f.metrics);
        AlertEvaluationWriter.WorkItem item = new WorkItem(1L, 1L, 11L, "STOCK", "A", "M", AlertRuleTestFixture.rule().getConditionJson());
        when(f.metrics.selectByMetricCodeForUpdate("M")).thenReturn(f.metric());
        when(f.rules.selectForUpdate(1L)).thenReturn(null);
        assertEquals(0, writer.commit(item, value("STOCK", "A", 20, 1)));
        when(f.rules.selectForUpdate(1L)).thenReturn(f.rule().setConfigVersion(2L));
        assertEquals(0, writer.commit(item, value("STOCK", "A", 20, 1)));
        when(f.rules.selectForUpdate(1L))
                .thenReturn(f.rule().setStatus(com.exchange.platform.analytics.api.enums.CommonStatus.DISABLED));
        assertEquals(0, writer.commit(item, value("STOCK", "A", 20, 1)));
        when(f.rules.selectForUpdate(1L)).thenReturn(f.rule());
        when(f.targets.selectForUpdate(11L)).thenReturn(null);
        assertEquals(0, writer.commit(item, value("STOCK", "A", 20, 1)));
        verifyNoInteractions(f.runtimes, messages);
    }

    @Test
    void sameCodeAcrossTypesNeverSharesMetricValuesAndZeroBindingsDoNotFetch() {
        AlertRuleMapper rules = mock(AlertRuleMapper.class);
        AlertRuleTargetMapper targets = mock(AlertRuleTargetMapper.class);
        MetricMapper metrics = mock(MetricMapper.class);
        MetricValueQueryService values = mock(MetricValueQueryService.class);
        AlertEvaluationWriter writer = mock(AlertEvaluationWriter.class);
        when(rules.selectList(any())).thenReturn(List.of(AlertRuleTestFixture.rule()));
        when(metrics.selectList(any())).thenReturn(List.of(AlertRuleTestFixture.metric()));
        when(targets.selectBatch(anyLong(), anyLong(), anyInt())).thenReturn(List.of());
        AlertMessageServiceImpl service = new AlertMessageServiceImpl(rules, mock(AlertMessageMapper.class), targets, metrics, values,
                writer);
        assertEquals(0, service.evaluateEnabledRules());
        verifyNoInteractions(values);
        when(targets.selectBatch(anyLong(), anyLong(), anyInt()))
                .thenReturn(List.of(AlertRuleTestFixture.target(11, "STOCK", "A")));
        when(values.evaluate(any(), anyList(), any(), anyString(), any(), any(), any()))
                .thenReturn(TemporalTestSupport.evaluation(Map.of("A", value("INDEX", "A", 20, 1))));
        service.evaluateEnabledRules();
        verifyNoInteractions(writer);
        when(values.evaluate(any(), anyList(), any(), anyString(), any(), any(), any()))
                .thenReturn(TemporalTestSupport.evaluation(Map.of("A", value("STOCK", "A", 20, 1))));
        service.evaluateEnabledRules();
        verify(writer).commit(any(), any());
    }

    @Test
    void batchingIsBoundedAndWriterFailureDoesNotPreventOtherBindings() {
        AlertRuleTestFixture f = new AlertRuleTestFixture();
        MetricValueQueryService values = mock(MetricValueQueryService.class);
        AlertEvaluationWriter writer = mock(AlertEvaluationWriter.class);
        when(f.rules.selectList(any())).thenReturn(List.of(f.rule()));
        when(f.metrics.selectList(any())).thenReturn(List.of(f.metric()));
        List<AlertRuleTarget> bindings = java.util.stream.LongStream.rangeClosed(1, 205).mapToObj(id -> f.target(id, "STOCK", "T" + id))
                .toList();
        when(f.targets.selectBatch(1L, 0L, 200)).thenReturn(bindings.subList(0, 200));
        when(f.targets.selectBatch(1L, 200L, 200)).thenReturn(bindings.subList(200, 205));
        when(values.evaluate(any(), anyList(), any(), anyString(), any(), any(), any()))
                .thenAnswer(call -> {
                    List<String> codes = call.getArgument(1);
                    assertTrue(codes.size() <= 200);
                    LinkedHashMap<String, Map<String, Object>> result = new LinkedHashMap<String, Map<String, Object>>();
                    // This test isolates batching/transaction failure; truth evaluation has
                    // separate real-engine tests.
                    codes.forEach(code -> result.put(code, Map.of("targetType", "STOCK", "targetCode", code)));
                    return TemporalTestSupport.evaluation(result);
                });
        when(writer.commit(any(), any())).thenAnswer(call -> {
            if (((WorkItem) call.getArgument(0)).bindingId() == 1)
                throw new IllegalStateException("expected isolated failure");
            return 1;
        });
        AlertMessageServiceImpl service = new AlertMessageServiceImpl(f.rules, mock(AlertMessageMapper.class), f.targets, f.metrics, values,
                writer);
        assertEquals(204, service.evaluateEnabledRules());
        verify(values, times(2)).evaluate(any(), anyList(), any(), anyString(), any(), any(), any());
        verify(writer, times(205)).commit(any(), any());
    }

    /**
     * 标签领取异常时仍提交原有提醒计算，避免新增输出影响既有消息能力。
     */
    @Test
    void tagPreparationFailureDoesNotSuppressNotifications() {
        AlertRuleTestFixture f = new AlertRuleTestFixture();
        MetricValueQueryService values = mock(MetricValueQueryService.class);
        AlertEvaluationWriter writer = mock(AlertEvaluationWriter.class);
        TagEvaluationWriter tags = mock(com.exchange.platform.analytics.service.support.TagEvaluationWriter.class);
        when(f.rules.selectList(any())).thenReturn(List.of(f.rule()));
        when(f.metrics.selectList(any())).thenReturn(List.of(f.metric()));
        when(f.targets.selectBatch(anyLong(), anyLong(), anyInt())).thenReturn(List.of(f.target(11, "STOCK", "A")));
        when(tags.claim(any())).thenThrow(new IllegalStateException("tag preparation unavailable"));
        when(values.evaluate(any(), anyList(), any(), anyString(), any(), any(), any()))
                .thenReturn(TemporalTestSupport.evaluation(Map.of("A", value("STOCK", "A", 20, 1))));
        when(writer.commit(any(), any())).thenReturn(1);
        AlertMessageServiceImpl service = new AlertMessageServiceImpl(f.rules, mock(AlertMessageMapper.class), f.targets, f.metrics, values,
                writer);
        service.setTagWriter(tags);
        assertEquals(1, service.evaluateEnabledRules());
        verify(writer).commit(argThat(item -> item.tagTicket() == null), any());
    }
}
