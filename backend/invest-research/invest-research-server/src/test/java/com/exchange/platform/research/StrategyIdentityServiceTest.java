package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.PlatformTransactionManager;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.api.request.StrategySaveRequest;
import com.exchange.platform.research.api.response.StrategyTemplateView;
import com.exchange.platform.research.api.response.StrategyView;
import com.exchange.platform.research.entity.StrategyDraft;
import com.exchange.platform.research.entity.StrategyIdentity;
import com.exchange.platform.research.mapper.StrategyDraftMapper;
import com.exchange.platform.research.mapper.StrategyIdentityMapper;
import com.exchange.platform.research.service.StrategyTemplateService;
import com.exchange.platform.research.service.impl.StrategyIdentityServiceImpl;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Core draft mode, template reference, raw value and missing-required rules without optional services. */
class StrategyIdentityServiceTest {
    private final ObjectMapper json = new ObjectMapper();

    /** Missing required values remain diagnosable, while explicit invalid and unknown values are rejected. */
    @Test
    void preservesMissingRequiredButRejectsUnknownAndWrongTypedValues() throws Exception {
        StrategyIdentityServiceImpl service = service();
        JsonNode valid = json.readTree("{\"mode\":\"STAGE\",\"stages\":{"
            + "\"SELECTION\":{\"templateCode\":\"selection\",\"version\":\"1.0.0\",\"values\":{}},"
            + "\"TIMING\":{\"templateCode\":\"timing\",\"version\":\"1.0.0\",\"values\":{}},"
            + "\"POSITION\":{\"templateCode\":\"position\",\"version\":\"1.0.0\",\"values\":{}},"
            + "\"EXIT_RISK\":{\"templateCode\":\"exit-risk\",\"version\":\"1.0.0\",\"values\":{}}}}");
        StrategyView result = service.create(new StrategySaveRequest("sample", "Sample", "", json.createArrayNode(), json.createArrayNode(), valid, null));
        assertThat(result.validation()).hasSize(4);
        assertThat(result.draft()).isEqualTo(valid);

        JsonNode unknown = json.readTree(valid.toString().replace("\"values\":{}", "\"values\":{\"unknown\":1}"));
        assertThatThrownBy(() -> service.create(new StrategySaveRequest("unknown", "Unknown", "", json.createArrayNode(), json.createArrayNode(), unknown, null)))
            .isInstanceOf(BusinessException.class);
        JsonNode invalid = json.readTree(valid.toString().replace("\"values\":{}", "\"values\":{\"asset-type\":1}"));
        assertThatThrownBy(() -> service.create(new StrategySaveRequest("invalid", "Invalid", "", json.createArrayNode(), json.createArrayNode(), invalid, null)))
            .isInstanceOf(BusinessException.class);
    }

    /** Stale revisions must fail before an identity or draft update is issued. */
    @Test
    void rejectsStaleDraftRevision() throws Exception {
        StrategyIdentityMapper identities = org.mockito.Mockito.mock(StrategyIdentityMapper.class);
        StrategyDraftMapper drafts = org.mockito.Mockito.mock(StrategyDraftMapper.class);
        StrategyTemplateService templates = org.mockito.Mockito.mock(StrategyTemplateService.class);
        PlatformTransactionManager manager = org.mockito.Mockito.mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any(TransactionDefinition.class))).thenReturn(org.mockito.Mockito.mock(TransactionStatus.class));
        StrategyIdentity identity = new StrategyIdentity();
        identity.setId("strategy-1");
        identity.setCode("sample");
        StrategyDraft current = new StrategyDraft();
        current.setStrategyId("strategy-1");
        current.setRevision(3L);
        when(identities.lock("strategy-1")).thenReturn("strategy-1");
        when(identities.selectById("strategy-1")).thenReturn(identity);
        when(drafts.selectById("strategy-1")).thenReturn(current);
        when(drafts.revision("strategy-1")).thenReturn(3L);
        StrategyIdentityServiceImpl service = new StrategyIdentityServiceImpl(identities, drafts, templates, json,
            Clock.fixed(Instant.parse("2026-12-24T00:00:00Z"), ZoneOffset.UTC), manager, org.mockito.Mockito.mock(com.exchange.platform.research.service.support.StrategyCustomChecks.class));
        JsonNode draft = json.readTree("{\"mode\":\"COMPLETE\",\"template\":{\"templateCode\":\"x\",\"version\":\"1.0.0\",\"values\":{}}}");
        StrategySaveRequest request = new StrategySaveRequest("sample", "Sample", "", json.createArrayNode(), json.createArrayNode(), draft, 2L);
        assertThatThrownBy(() -> service.update("strategy-1", request)).isInstanceOf(BusinessException.class);
        org.mockito.Mockito.verify(identities, org.mockito.Mockito.never()).updateEditable(
            org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
            org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
    }

    /** Supplies four real template shapes while keeping the identity service independently testable. */
    private StrategyIdentityServiceImpl service() throws Exception {
        StrategyIdentityMapper identities = org.mockito.Mockito.mock(StrategyIdentityMapper.class);
        StrategyDraftMapper drafts = org.mockito.Mockito.mock(StrategyDraftMapper.class);
        StrategyTemplateService templates = org.mockito.Mockito.mock(StrategyTemplateService.class);
        PlatformTransactionManager manager = org.mockito.Mockito.mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any(TransactionDefinition.class))).thenReturn(org.mockito.Mockito.mock(TransactionStatus.class));
        when(identities.lockReference(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString())).thenReturn("digest");
        JsonNode parameters = json.readTree("[{\"code\":\"asset-type\",\"type\":\"ENUM\",\"required\":true,\"options\":[\"STOCK\"]}]");
        for (String stage : List.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK")) {
            String code = stage.toLowerCase().replace('_', '-');
            when(templates.check(code, "1.0.0")).thenReturn(new StrategyTemplateView(code, "1.0.0", code, "", "STAGE",
                stage, "BUILTIN", parameters, json.createObjectNode(), "impl", "1.0.0", "digest", "REFERENCEABLE", "ok", null));
            when(templates.get(code, "1.0.0")).thenAnswer(invocation -> templates.check(code, "1.0.0"));
        }
        return new StrategyIdentityServiceImpl(identities, drafts, templates, json,
            Clock.fixed(Instant.parse("2026-12-24T00:00:00Z"), ZoneOffset.UTC), manager, org.mockito.Mockito.mock(com.exchange.platform.research.service.support.StrategyCustomChecks.class));
    }
}
