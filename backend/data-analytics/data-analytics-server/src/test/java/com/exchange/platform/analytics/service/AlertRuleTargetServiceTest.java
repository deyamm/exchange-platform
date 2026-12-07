package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.exchange.platform.analytics.api.request.AlertRuleTargetSaveRequest;
import com.exchange.platform.analytics.service.support.MarketTargetService.TargetRef;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.analytics.api.response.AlertRuleTargetView;
import com.exchange.platform.analytics.entity.AlertRuleTarget;

class AlertRuleTargetServiceTest {
    private AlertRuleTestFixture fixture() {
        AlertRuleTestFixture f = new AlertRuleTestFixture(); when(f.rules.selectOne(any())).thenReturn(f.rule());
        when(f.rules.selectByCodeForUpdate("R")).thenReturn(f.rule());
        when(f.metrics.selectByMetricCodeForUpdate("M")).thenReturn(f.metric()); return f;
    }
    @Test void addingUsesPublishedIdentityAndServerNameAndRepeatingIsIdempotent() {
        AlertRuleTestFixture f = fixture();
        when(f.market.findByCodes(MarketAssetType.STOCK, List.of("A"))).thenReturn(List.of(new TargetRef(MarketAssetType.STOCK, "A", "服务端名称")));
        AlertRuleTargetView added = f.service.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "A"));
        assertEquals("服务端名称", added.targetName()); verify(f.targets).insert(any());
        when(f.targets.selectOne(any())).thenReturn(f.target(1, "STOCK", "A")); when(f.targets.selectCount(any())).thenReturn(1L);
        assertEquals(1, f.service.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "A")).targetCount());
        verify(f.targets, times(1)).insert(any()); verify(f.market, times(1)).findByCodes(any(), any());
    }
    @Test void rejectsWrongTypeUnpublishedAndDisabledRules() {
        AlertRuleTestFixture f = fixture();
        assertThrows(BusinessException.class, () -> f.service.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.INDEX, "A")));
        assertThrows(BusinessException.class, () -> f.service.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "A")));
        when(f.rules.selectByCodeForUpdate("R")).thenReturn(f.rule().setStatus(com.exchange.platform.analytics.api.enums.CommonStatus.DISABLED));
        assertThrows(BusinessException.class, () -> f.service.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "A")));
        verify(f.targets, never()).insert(any());
    }
    @Test void removalClearsOnlyBindingRuntimeAndDoesNotRequirePublishedMasterData() {
        AlertRuleTestFixture f = fixture(); AlertRuleTarget a = f.target(11, "STOCK", "A");
        when(f.targets.selectOne(any())).thenReturn(a);
        f.service.removeTarget("R", MarketAssetType.STOCK, "A");
        verify(f.targets).deleteById(11L); verify(f.runtimes).delete(any()); verifyNoInteractions(f.market);
        when(f.targets.selectOne(any())).thenReturn(null);
        assertDoesNotThrow(() -> f.service.removeTarget("R", MarketAssetType.STOCK, "A"));
        verify(f.targets, times(1)).deleteById(anyLong());
    }
}
