package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import com.exchange.platform.research.api.request.StrategyRuntimeQuery;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Feedback;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Reference;
import com.exchange.platform.research.api.response.StrategyRuntimeDetail;
import com.exchange.platform.research.api.response.StrategyRuntimeRow;
import com.exchange.platform.research.entity.StrategyDecision;
import com.exchange.platform.research.entity.StrategyInstance;
import com.exchange.platform.research.entity.StrategyRun;
import com.exchange.platform.research.entity.StrategyVersion;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.impl.StrategyRuntimeQueryServiceImpl;
import com.exchange.platform.research.service.support.StrategyFeedbackProvider;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Original read/feedback consumer rules without Runner, markets, optional execution adapters or a live environment. */
class StrategyRuntimeQueryServiceTest {
    private final StrategyRuntimeQueryMapper queries = mock(StrategyRuntimeQueryMapper.class);
    private final StrategyInstanceMapper instances = mock(StrategyInstanceMapper.class);
    private final StrategyRunMapper runs = mock(StrategyRunMapper.class);
    private final StrategyDecisionMapper decisions = mock(StrategyDecisionMapper.class);
    private final StrategyVersionMapper versions = mock(StrategyVersionMapper.class);
    private final StrategyEventMapper events = mock(StrategyEventMapper.class);

    /** Minimal saved facts; adapters/Runner are deliberately absent. */
    private StrategyRuntimeQueryServiceImpl service(List<StrategyFeedbackProvider> feedback) {
        StrategyInstance instance = new StrategyInstance();
        instance.setId("instance");
        instance.setStrategyId("strategy");
        instance.setVersionId("version");
        instance.setVersion("1.0.0");
        instance.setEnvironment("HISTORICAL_BACKTEST");
        instance.setExecutionObjectId("account");
        instance.setEnvironmentAttemptId("attempt");
        instance.setArrangementJson("{}");
        instance.setStatus("STOPPED");
        instance.setRevision(4L);
        when(instances.selectById("instance")).thenReturn(instance);
        StrategyDecision decision = new StrategyDecision();
        decision.setId("decision");
        decision.setInstanceId("instance");
        when(decisions.selectById("decision")).thenReturn(decision);
        return new StrategyRuntimeQueryServiceImpl(queries, instances, events, runs, decisions, versions,
            new ObjectMapper(), List.of(), feedback);
    }

    /** A late output remains FAILED, with exact original decimals and no implied submitted decision. */
    @Test
    void originalReadPreservesDecimalAndLateOutputWithoutExecutionDependencies() {
        StrategyRuntimeQueryServiceImpl service = service(List.of());
        StrategyRuntimeRow row = new StrategyRuntimeRow();
        row.setId("run");
        row.setRunId("run");
        row.setInstanceId("instance");
        row.setVersionId("version");
        row.setStatus("FAILED");
        when(queries.one("runs", "run")).thenReturn(row);
        StrategyRun run = new StrategyRun();
        run.setPlanJson("{\"original\":true}");
        run.setResultJson("{\"status\":\"VALID\",\"configuration\":{\"weights\":{\"000001.SZ\":\"0.123456789123456789\"},\"cashWeight\":\"0.876543210876543211\"}}");
        run.setDiagnosticJson("{\"reason\":\"lease expired\"}");
        when(runs.selectById("run")).thenReturn(run);
        StrategyVersion version = new StrategyVersion();
        version.setSnapshotJson("{\"raw\":{\"original\":true}}");
        when(versions.selectById("version")).thenReturn(version);
        StrategyRuntimeDetail result = service.detail("runs", "run");
        assertThat(result.record().getStatus()).isEqualTo("FAILED");
        assertThat(result.record().getDecisionId()).isNull();
        assertThat(result.result().at("/configuration/weights/000001.SZ").asText()).isEqualTo("0.123456789123456789");
        assertThat(result.productControlsSupported()).isFalse();
        assertThat(result.publication().at("/raw/original").asBoolean()).isTrue();
        run.setPlanJson(null);
        run.setResultJson(null);
        StrategyRuntimeDetail absent = service.detail("runs", "run");
        assertThat(absent.planAvailability()).isEqualTo("NOT_RETAINED");
        assertThat(absent.result().isNull()).isTrue();
        assertThat(absent.publication()).isEqualTo(result.publication());
    }

    /** Invalid dimensions and unbounded pages fail before SQL; unknown originals do not become empty successes. */
    @Test
    void rejectsInvalidFiltersAndMissingOriginals() {
        StrategyRuntimeQueryServiceImpl service = service(List.of());
        StrategyRuntimeQuery query = new StrategyRuntimeQuery();
        query.setPageSize(101);
        assertThatThrownBy(() -> service.list("runs", query)).hasMessageContaining("分页");
        query.setPageSize(20);
        query.setStatus("VALID");
        assertThatThrownBy(() -> service.list("runs", query)).hasMessageContaining("状态");
        query.setStatus(null);
        query.setEventId("event");
        assertThatThrownBy(() -> service.list("instances", query)).hasMessageContaining("筛选");
        query.setEventId(null);
        query.setFrom(LocalDateTime.parse("2026-12-24T18:00:00"));
        query.setUntil(query.getFrom());
        assertThatThrownBy(() -> service.list("runs", query)).hasMessageContaining("时间");
        assertThatThrownBy(() -> service.detail("runs", "missing")).hasMessageContaining("不存在");
        assertThatThrownBy(() -> service.list("arbitrary_sql", query)).hasMessageContaining("类型");
        assertThatThrownBy(() -> service.feedback("missing")).hasMessageContaining("不存在");
    }

    /** No provider and an attached provider with no original facts have different explicit empty semantics. */
    @Test
    void distinguishesUnconnectedAndAwaitingFeedback() {
        assertThat(service(List.of()).feedback("decision").status()).isEqualTo("NOT_CONNECTED");
        assertThat(service(List.of(provider(scope -> List.of()))).feedback("decision").status()).isEqualTo("AWAITING_FEEDBACK");
    }

    /** Repeated identical source facts deduplicate; any mixed identity or conflicting revision fails closed. */
    @Test
    void feedbackIsIdempotentAndRejectsCrossDecisionEnvironmentAndAttempt() {
        StrategyFeedbackProvider.Scope original = new StrategyFeedbackProvider.Scope("decision", "instance", "HISTORICAL_BACKTEST", "account", "attempt");
        Feedback fact = fact(original, 1);
        assertThat(service(List.of(provider(scope -> List.of(fact, fact)))).feedback("decision").records()).containsExactly(fact);
        for (StrategyFeedbackProvider.Scope foreign : List.of(
                new StrategyFeedbackProvider.Scope("other", "instance", "HISTORICAL_BACKTEST", "account", "attempt"),
                new StrategyFeedbackProvider.Scope("decision", "other", "HISTORICAL_BACKTEST", "account", "attempt"),
                new StrategyFeedbackProvider.Scope("decision", "instance", "DAILY_ACCOUNT", "account", "attempt"),
                new StrategyFeedbackProvider.Scope("decision", "instance", "HISTORICAL_BACKTEST", "other", "attempt"),
                new StrategyFeedbackProvider.Scope("decision", "instance", "HISTORICAL_BACKTEST", "account", "other"))) {
            assertThatThrownBy(() -> service(List.of(provider(scope -> List.of(fact(foreign, 1))))).feedback("decision"))
                .hasMessageContaining("身份");
        }
        assertThatThrownBy(() -> service(List.of(provider(scope -> List.of(fact, fact(original, 2))))).feedback("decision"))
            .hasMessageContaining("版本");
        assertThatThrownBy(() -> service(List.of(provider(scope -> List.of(fact(original, -1))))).feedback("decision"))
            .hasMessageContaining("版本");
    }

    /** An unavailable owner cannot be mislabeled as no feedback; original detail is a separate read. */
    @Test
    void feedbackSourceFailureRemainsExplicit() {
        StrategyRuntimeQueryServiceImpl service = service(List.of(provider(scope -> {
            throw new IllegalStateException("owner offline");
        })));
        assertThatThrownBy(() -> service.feedback("decision")).hasMessageContaining("owner offline");
    }

    /** Test-only environment consumer with no ledger or execution behavior. */
    private StrategyFeedbackProvider provider(Function<StrategyFeedbackProvider.Scope, List<Feedback>> read) {
        return new StrategyFeedbackProvider() {
            /** One trusted environment in this isolated unit fixture. */
            public String environment() {
                return "HISTORICAL_BACKTEST";
            }
            /** Returns fixture references, never a claimed H integration. */
            public List<Feedback> read(Scope scope) {
                return read.apply(scope);
            }
        };
    }

    /** A reference identifies the owner's original fact without copying its asset amounts. */
    private Feedback fact(StrategyFeedbackProvider.Scope scope, long revision) {
        return new Feedback("H_TEST_ONLY", "feedback", revision, scope.decisionId(), scope.instanceId(), scope.environment(),
            scope.executionObjectId(), scope.environmentAttemptId(), "ADOPTED", "PENDING", null, null, List.of(new Reference("PLAN", "original-plan")));
    }
    /** Exact Decimal differences are display-only; zero is distinct from a missing original or valuation. */
    @Test
    void weightComparisonRequiresCompleteDatedProjectionAndPreservesDecimal() throws Exception {
        ObjectMapper json = new ObjectMapper();
        com.fasterxml.jackson.databind.JsonNode target = json.readTree("{\"weights\":{\"A\":\"0.123456789123456789\",\"ZERO\":\"0\"},\"cashWeight\":\"0.876543210876543211\"}");
        com.fasterxml.jackson.databind.node.ObjectNode projection = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree("{\"weights\":{\"A\":\"0.123456789123456788\"},\"cashWeight\":\"0.876543210876543212\",\"asOf\":\"2026-12-24\",\"comparable\":true}");
        com.fasterxml.jackson.databind.JsonNode result = com.exchange.platform.research.service.support.StrategyWeightComparison.compare(json, target, projection);
        assertThat(result.path("status").asText()).isEqualTo("AVAILABLE");
        assertThat(result.at("/rows/0/difference").asText()).isEqualTo("-0.000000000000000001");
        assertThat(result.at("/rows/1/difference").asText()).isEqualTo("0");
        projection.put("comparable", false);
        assertThat(com.exchange.platform.research.service.support.StrategyWeightComparison.compare(json, target, projection).path("status").asText()).isEqualTo("UNKNOWN");
        projection.put("comparable", true).putNull("asOf");
        assertThat(com.exchange.platform.research.service.support.StrategyWeightComparison.compare(json, target, projection).path("status").asText()).isEqualTo("UNKNOWN");
        projection.put("asOf", "2026-12-24").putNull("cashWeight");
        assertThat(com.exchange.platform.research.service.support.StrategyWeightComparison.compare(json, target, projection).path("status").asText()).isEqualTo("UNKNOWN");
    }

    /** Optional providers cannot gate S originals, and new original reads never accept arbitrary reference kinds/pages. */
    @Test
    void originalLookupAndResultsKeepOptionalProviderBoundary() {
        StrategyRuntimeQueryServiceImpl service = service(List.of());
        assertThatThrownBy(() -> service.feedbackResults("decision", 1, 20)).hasMessageContaining("尚未接通");
        assertThatThrownBy(() -> service.feedbackProjection("decision", 1, 20)).hasMessageContaining("尚未接通");
        assertThatThrownBy(() -> service.feedbackOriginal("decision", "URL", "http://foreign")).hasMessageContaining("不一致");
        assertThatThrownBy(() -> service.feedbackResults("decision", 1000001, 20)).hasMessageContaining("分页");
    }

    /** Old providers retain the optional empty capability, while invalid ranges/pages and no connection fail explicitly. */
    @Test
    void intervalDiscoveryValidatesDatesAndOptionalBoundary() {
        java.time.LocalDate date = java.time.LocalDate.parse("2026-12-23");
        StrategyRuntimeQueryServiceImpl missing = service(List.of());
        assertThatThrownBy(() -> missing.feedbackAnalyses("decision", null, null, 1, 20)).hasMessageContaining("尚未接通");
        assertThatThrownBy(() -> missing.feedbackAnalyses("decision", date, null, 1, 20)).hasMessageContaining("日期");
        assertThatThrownBy(() -> missing.feedbackAnalyses("decision", date.plusDays(1), date, 1, 20)).hasMessageContaining("日期");
        assertThatThrownBy(() -> missing.feedbackAnalyses("decision", date, date, 1, 101)).hasMessageContaining("分页");
        assertThat(service(List.of(provider(scope -> List.of()))).feedbackAnalyses("decision", date, date, 1, 20).total()).isZero();
    }

    /** Reject contradictory interval/page metadata instead of letting a malformed owner page relabel saved results. */
    @Test
    void intervalDiscoveryRejectsMalformedOwnerMetadata() {
        java.time.LocalDate date = java.time.LocalDate.parse("2026-12-23");
        StrategyFeedbackProvider invalid = new StrategyFeedbackProvider() {
            /** Isolated trusted adapter fixture. */
            public String environment() { return "HISTORICAL_BACKTEST"; }
            /** No trading or feedback facts in this fixture. */
            public List<Feedback> read(Scope scope) { return List.of(); }
            /** Contradicts the requested original interval without touching storage. */
            public com.exchange.platform.common.core.page.PageResult<com.exchange.platform.research.api.response.StrategyAnalysisReference> analyses(
                Scope scope, java.time.LocalDate from, java.time.LocalDate to, int pageNo, int pageSize) {
                assertThat(scope.environmentAttemptId()).isEqualTo("attempt");
                return new com.exchange.platform.common.core.page.PageResult<>(pageNo, pageSize, 1,
                    List.of(new com.exchange.platform.research.api.response.StrategyAnalysisReference(
                        "BACKTEST_ANALYSIS", "analysis", date.minusDays(1), date, "BACKTEST_ATTEMPT_INTERVAL")));
            }
        };
        assertThatThrownBy(() -> service(List.of(invalid)).feedbackAnalyses("decision", date, date, 1, 20)).hasMessageContaining("不一致");
    }

}
