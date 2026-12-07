package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import com.exchange.platform.analytics.api.enums.*;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.entity.AlertRule;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.analytics.api.response.AlertRuleView;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.collection.api.response.dataType.DataTypeFieldView;
import com.exchange.platform.collection.api.response.execution.MetricDatasetConfigView;

class AlertRuleServiceTest {
    private AlertRuleSaveRequest request(String metric, String name, int threshold) {
        return new AlertRuleSaveRequest("R", name, RuleType.METRIC, metric, TemporalTestSupport.condition(metric,"GT",BigDecimal.valueOf(threshold),null), CommonStatus.ENABLED, "说明");
    }
    @Test void createsDefinitionWithoutTargetAndInheritsMetricMetadata() {
        AlertRuleTestFixture f = new AlertRuleTestFixture();
        when(f.metrics.selectByMetricCodeForUpdate("M")).thenReturn(f.metric()); AlertRuleTestFixture.metadata(f.metadata);
        doAnswer(call -> { ((AlertRule)call.getArgument(0)).setId(1L); return 1; }).when(f.rules).insert(any());
        AlertRuleView view = f.service.saveOrUpdateAlertRule(request("M", "规则", 10));
        assertEquals(0, view.getTargetCount()); assertEquals("FINANCE", view.getMetricCategory());
        assertEquals("STOCK", view.getTargetType().name()); assertEquals("指标", view.getMetricName());
        verifyNoInteractions(f.market); verify(f.targets, never()).insert(any());
    }
    @Test void conditionChangeInvalidatesAllBindingRuntimesButNameChangePreservesThem() {
        AlertRuleTestFixture f = new AlertRuleTestFixture(); AlertRule rule = f.rule();
        when(f.rules.selectByCodeForUpdate("R")).thenReturn(rule);
        when(f.metrics.selectByMetricCodeForUpdate("M")).thenReturn(f.metric()); AlertRuleTestFixture.metadata(f.metadata);
        f.service.saveOrUpdateAlertRule(request("M", "新名称", 10));
        assertEquals(1L, rule.getConfigVersion()); verify(f.runtimes, never()).delete(any());
        f.service.saveOrUpdateAlertRule(request("M", "新名称", 20));
        assertEquals(2L, rule.getConfigVersion()); verify(f.runtimes).delete(any());
    }
    @Test void rejectsCrossTypeMetricWhileBindingsExistAndAllowsItAfterUnbinding() {
        AlertRuleTestFixture f = new AlertRuleTestFixture();
        when(f.rules.selectByCodeForUpdate("R")).thenReturn(f.rule());
        AppMetric next = f.metric().setMetricCode("INDEX_M").setTargetType("INDEX");
        when(f.metrics.selectByMetricCodeForUpdate("INDEX_M")).thenReturn(next);
        AlertRuleTestFixture.metadata(f.metadata);
        MetricDatasetConfigView dataset = f.metadata.getDatasetsForMetricConfiguration(java.util.List.of("D")).get("D");
        dataset.setAssetType(com.exchange.platform.common.core.enums.MarketAssetType.INDEX);
        when(f.targets.selectCount(any())).thenReturn(2L, 2L);
        assertThrows(BusinessException.class, () -> f.service.saveOrUpdateAlertRule(request("INDEX_M", "规则", 10)));
        when(f.targets.selectCount(any())).thenReturn(0L);
        assertDoesNotThrow(() -> f.service.saveOrUpdateAlertRule(request("INDEX_M", "规则", 10)));
    }
    @Test void rejectsInvalidMetricConditionAndNonNumericSource() {
        AlertRuleTestFixture f = new AlertRuleTestFixture();
        when(f.metrics.selectByMetricCodeForUpdate("M")).thenReturn(f.metric()); AlertRuleTestFixture.metadata(f.metadata);
        DataTypeFieldView field = f.metadata.getDatasetsForMetricConfiguration(java.util.List.of("D")).get("D").getFields().get(0);
        field.setFieldType("STRING");
        assertThrows(BusinessException.class, () -> f.service.saveOrUpdateAlertRule(request("M", "规则", 10)));
        assertThrows(BusinessException.class, () -> f.service.saveOrUpdateAlertRule(new AlertRuleSaveRequest("R", "规则", RuleType.METRIC, "M", TemporalTestSupport.condition("M","INVALID",BigDecimal.ONE,null), CommonStatus.ENABLED, null)));
        verify(f.rules, never()).insert(any());
    }
    @Test void statusTransitionsInvalidateInFlightWorkWithoutDeletingWatermarks() {
        AlertRuleTestFixture f = new AlertRuleTestFixture(); AlertRule rule = f.rule();
        when(f.rules.selectByCodeForUpdate("R")).thenReturn(rule);
        f.service.updateAlertRuleStatus("R", CommonStatus.DISABLED);
        f.service.updateAlertRuleStatus("R", CommonStatus.ENABLED);
        assertEquals(3L, rule.getConfigVersion()); verify(f.runtimes, times(2)).update(isNull(), any()); verify(f.runtimes, never()).delete(any());
    }
    @Test void targetQueriesRequireCompleteIdentity() {
        AlertRuleTestFixture f = new AlertRuleTestFixture(); AlertRuleQueryRequest query = new AlertRuleQueryRequest(); query.setTargetCode("A");
        assertThrows(BusinessException.class, () -> f.service.getAlertRuleList(query));
        query.setTargetCode(null); query.setSelectable(true);
        assertThrows(BusinessException.class, () -> f.service.getAlertRuleList(query));
    }
}
