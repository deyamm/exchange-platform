package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.scripting.xmltags.XMLLanguageDriver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.StrategyRuntimeQuery;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Feedback;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Reference;
import com.exchange.platform.research.api.response.StrategyRuntimeDetail;
import com.exchange.platform.research.api.response.StrategyRuntimeRow;
import com.exchange.platform.research.entity.StrategyDecision;
import com.exchange.platform.research.entity.StrategyInstance;
import com.exchange.platform.research.entity.StrategyRun;
import com.exchange.platform.research.entity.StrategyVersion;
import com.exchange.platform.research.controller.StrategyRuntimeQueryController;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.StrategyRuntimeQueryService;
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

    /** Supported filters are trimmed before both count and page; blank values remove a condition. */
    @Test
    void runtimeFiltersNormalizeAndRetainExactIdentityAndStatus() {
        StrategyRuntimeQueryServiceImpl service = service(List.of());
        StrategyRuntimeQuery query = new StrategyRuntimeQuery();
        query.setStrategyId(" strategy ");
        query.setVersion(" 1.2.3 ");
        query.setInstanceId(" instance ");
        query.setEventId(" event ");
        query.setStatus(" VALID ");
        query.setPageNo(3);
        query.setPageSize(10);
        StrategyRuntimeRow row = new StrategyRuntimeRow();
        row.setId("decision");
        when(queries.count("decisions", query)).thenReturn(21L);
        when(queries.page("decisions", query)).thenReturn(List.of(row));
        var result = service.list("decisions", query);
        assertThat(query.getStrategyId()).isEqualTo("strategy");
        assertThat(query.getVersion()).isEqualTo("1.2.3");
        assertThat(query.getInstanceId()).isEqualTo("instance");
        assertThat(query.getEventId()).isEqualTo("event");
        assertThat(query.getStatus()).isEqualTo("VALID");
        assertThat(query.getOffset()).isEqualTo(20L);
        assertThat(result.total()).isEqualTo(21L);
        assertThat(result.records()).containsExactly(row);
        verify(queries).count("decisions", query);
        verify(queries).page("decisions", query);
        query.setStrategyId(" ");
        query.setVersion("");
        query.setInstanceId(" ");
        query.setEventId("");
        query.setStatus(" ");
        service.list("instances", query);
        assertThat(query.getStrategyId()).isNull();
        assertThat(query.getVersion()).isNull();
        assertThat(query.getInstanceId()).isNull();
        assertThat(query.getEventId()).isNull();
        assertThat(query.getStatus()).isNull();
    }

    /** Removing time filters must not loosen supported filter combinations or page bounds. */
    @Test
    void runtimeFiltersRejectIncompatibleStatusEventAndInvalidPages() {
        StrategyRuntimeQueryServiceImpl service = service(List.of());
        StrategyRuntimeQuery query = new StrategyRuntimeQuery();
        query.setStatus("VALID");
        assertThatThrownBy(() -> service.list("runs", query)).hasMessageContaining("状态");
        query.setStatus(null);
        query.setEventId("event");
        assertThatThrownBy(() -> service.list("instances", query)).hasMessageContaining("筛选");
        assertThatThrownBy(() -> service.overview(query)).hasMessageContaining("概况");
        query.setEventId(null);
        query.setStatus("FAILED");
        assertThatThrownBy(() -> service.overview(query)).hasMessageContaining("概况");
        query.setStatus(null);
        query.setPageSize(101);
        assertThatThrownBy(() -> service.list("runs", query)).hasMessageContaining("分页");
        query.setPageSize(20);
        query.setPageNo(0);
        assertThatThrownBy(() -> service.list("runs", query)).hasMessageContaining("分页");
    }

    /** Render real MyBatis predicates for every kind, covering page/count/overview without a live database. */
    @Test
    void runtimeFiltersSqlBindsSupportedFieldsWithoutRecordedTimePredicates() {
        for (String kind : List.of("instances", "events", "runs", "decisions")) {
            StrategyRuntimeQuery query = new StrategyRuntimeQuery();
            query.setStrategyId("strategy");
            query.setVersion("1.2.3");
            query.setInstanceId("instance");
            query.setEventId("instances".equals(kind) ? null : "event");
            query.setStatus("RUNNING");
            Map<String, Object> parameters = Map.of("kind", kind, "query", query);
            for (Function<Map<String, Object>, String> sql : List.<Function<Map<String, Object>, String>>of(
                    StrategyRuntimeQuerySql::page, StrategyRuntimeQuerySql::count, StrategyRuntimeQuerySql::counts)) {
                BoundSql bound = new XMLLanguageDriver().createSqlSource(new Configuration(), sql.apply(parameters), Map.class)
                    .getBoundSql(parameters);
                String rendered = bound.getSql().replaceAll("\\s+", " ");
                assertThat(rendered).contains("i.strategy_id=?", "i.version=?", "i.id=?");
                assertThat(rendered).contains(("instances".equals(kind) ? "i" : "t") + ".status=?");
                assertThat(rendered).doesNotContain("created_at >=", "created_at <", "started_at >=", "started_at <", "committed_at >=", "committed_at <");
                var properties = bound.getParameterMappings().stream().map(mapping -> mapping.getProperty()).toList();
                assertThat(properties).contains("query.strategyId", "query.version", "query.instanceId", "query.status")
                    .doesNotContain("query.from", "query.until");
                if (!"instances".equals(kind)) {
                    assertThat(rendered).contains(("events".equals(kind) ? "t.id" : "e.id") + "=?");
                    assertThat(properties).contains("query.eventId");
                }
                if (sql.apply(parameters).contains("LIMIT")) {
                    assertThat(properties).contains("query.pageSize", "query.offset");
                }
            }
            Map<String, Object> empty = Map.of("kind", kind, "query", new StrategyRuntimeQuery());
            String unfiltered = new XMLLanguageDriver().createSqlSource(new Configuration(), StrategyRuntimeQuerySql.page(empty), Map.class)
                .getBoundSql(empty).getSql();
            assertThat(unfiltered).doesNotContain("WHERE");
        }
    }

    /** Legacy time URL parameters are ignored by MVC while supported filters still bind on both endpoints. */
    @Test
    void runtimeFiltersHttpIgnoresRemovedTimeParameters() throws Exception {
        StrategyRuntimeQueryService service = mock(StrategyRuntimeQueryService.class);
        when(service.list(eq("decisions"), any())).thenReturn(new PageResult<>(1, 20, 0, List.of()));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new StrategyRuntimeQueryController(service)).build();
        String base = "/api/v1/research/strategy-runtime/queries";
        mvc.perform(get(base + "/decisions").param("from", "invalid-legacy-time").param("until", "2026-01-01T00:00:00Z")
                .param("strategyId", "strategy").param("version", "1.2.3").param("instanceId", "instance")
                .param("eventId", "event").param("status", "VALID").param("pageNo", "2").param("pageSize", "10"))
            .andExpect(status().isOk());
        ArgumentCaptor<StrategyRuntimeQuery> list = ArgumentCaptor.forClass(StrategyRuntimeQuery.class);
        verify(service).list(eq("decisions"), list.capture());
        assertThat(list.getValue().getStrategyId()).isEqualTo("strategy");
        assertThat(list.getValue().getVersion()).isEqualTo("1.2.3");
        assertThat(list.getValue().getInstanceId()).isEqualTo("instance");
        assertThat(list.getValue().getEventId()).isEqualTo("event");
        assertThat(list.getValue().getStatus()).isEqualTo("VALID");
        assertThat(list.getValue().getPageNo()).isEqualTo(2);
        assertThat(list.getValue().getPageSize()).isEqualTo(10);
        mvc.perform(get(base + "/overview").param("from", "invalid-legacy-time").param("until", "invalid-legacy-time")
                .param("strategyId", "strategy").param("version", "1.2.3").param("instanceId", "instance"))
            .andExpect(status().isOk());
        ArgumentCaptor<StrategyRuntimeQuery> overview = ArgumentCaptor.forClass(StrategyRuntimeQuery.class);
        verify(service).overview(overview.capture());
        assertThat(overview.getValue().getStrategyId()).isEqualTo("strategy");
        assertThat(overview.getValue().getVersion()).isEqualTo("1.2.3");
        assertThat(overview.getValue().getInstanceId()).isEqualTo("instance");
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
