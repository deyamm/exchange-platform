package com.exchange.platform.research.service.impl;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.StrategyRuntimeQuery;
import com.exchange.platform.research.api.response.StrategyAnalysisReference;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Feedback;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Reference;
import com.exchange.platform.research.api.response.StrategyFeedbackView;
import com.exchange.platform.research.api.response.StrategyInstanceView;
import com.exchange.platform.research.api.response.StrategyRuntimeDetail;
import com.exchange.platform.research.api.response.StrategyRuntimeOverview;
import com.exchange.platform.research.api.response.StrategyRuntimeRow;
import com.exchange.platform.research.entity.StrategyDecision;
import com.exchange.platform.research.entity.StrategyInstance;
import com.exchange.platform.research.entity.StrategyRun;
import com.exchange.platform.research.entity.StrategyVersion;
import com.exchange.platform.research.mapper.StrategyDecisionMapper;
import com.exchange.platform.research.mapper.StrategyEventMapper;
import com.exchange.platform.research.mapper.StrategyInstanceMapper;
import com.exchange.platform.research.mapper.StrategyRunMapper;
import com.exchange.platform.research.mapper.StrategyRuntimeQueryMapper;
import com.exchange.platform.research.mapper.StrategyVersionMapper;
import com.exchange.platform.research.service.StrategyRuntimeQueryService;
import com.exchange.platform.research.service.support.StrategyEnvironmentAdapter;
import com.exchange.platform.research.service.support.StrategyFeedbackProvider;
import com.exchange.platform.research.service.support.StrategyWeightComparison;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads persisted originals without Runner, environment state reads, coverage checks or mutable definitions. */
@Service
@Transactional(readOnly = true)
public class StrategyRuntimeQueryServiceImpl implements StrategyRuntimeQueryService {
    private static final Map<String, Set<String>> STATUSES = Map.of(
        "instances", Set.of("RUNNING", "STOPPED"),
        "events", Set.of("PENDING", "RUNNING", "SUCCEEDED", "FAILED", "CANCELLED"),
        "runs", Set.of("RUNNING", "SUCCEEDED", "FAILED", "CANCELLED", "EXPIRED"),
        "decisions", Set.of("VALID", "HOLD", "NO_DECISION"));
    private static final Set<String> REFERENCE_KINDS = Set.of("CONFIGURATION", "PLAN", "ORDER", "TRADE",
        "INVESTMENT_STATE", "RESULT", "PERFORMANCE", "BACKTEST_ATTEMPT", "BACKTEST_ANALYSIS", "PORTFOLIO_ANALYSIS", "ACCOUNT_ANALYSIS");
    private final StrategyRuntimeQueryMapper queries;
    private final StrategyInstanceMapper instances;
    private final StrategyEventMapper events;
    private final StrategyRunMapper runs;
    private final StrategyDecisionMapper decisions;
    private final StrategyVersionMapper versions;
    private final ObjectMapper json;
    private final Set<String> controllable;
    private final Map<String, StrategyFeedbackProvider> feedbackProviders;

    /** Only adapter registration is inspected; creating/reading environment investment state is never a query prerequisite. */
    public StrategyRuntimeQueryServiceImpl(StrategyRuntimeQueryMapper queries, StrategyInstanceMapper instances, StrategyEventMapper events,
        StrategyRunMapper runs, StrategyDecisionMapper decisions, StrategyVersionMapper versions,
        ObjectMapper json, List<StrategyEnvironmentAdapter> environments, List<StrategyFeedbackProvider> feedbackProviders) {
        this.queries = queries;
        this.instances = instances;
        this.events = events;
        this.runs = runs;
        this.decisions = decisions;
        this.versions = versions;
        this.json = json;
        this.controllable = environments.stream().map(StrategyEnvironmentAdapter::environment).collect(Collectors.toSet());
        this.feedbackProviders = feedbackProviders.stream().collect(Collectors.toUnmodifiableMap(
            StrategyFeedbackProvider::environment, Function.identity()));
    }

    /** Count and page share one database snapshot, excluding all large evidence columns. */
    @Override
    public PageResult<StrategyRuntimeRow> list(String kind, StrategyRuntimeQuery query) {
        validate(kind, query);
        return new PageResult<>(query.getPageNo(), query.getPageSize(), queries.count(kind, query), queries.page(kind, query));
    }

    /** Original output and exceptions remain inspectable even if execution/feedback dependencies are offline. */
    @Override
    public StrategyRuntimeDetail detail(String kind, String id) {
        requireKind(kind);
        requireId(id);
        StrategyRuntimeRow row = queries.one(kind, id);
        if (row == null) {
            throw new BusinessException(40401, "原运行记录不存在");
        }
        StrategyInstance instance = instances.selectById(row.getInstanceId());
        StrategyVersion version = versions.selectById(row.getVersionId());
        StrategyRun run = ("runs".equals(kind) || "decisions".equals(kind)) ? runs.selectById(row.getRunId()) : null;
        StrategyDecision decision = "decisions".equals(kind) ? decisions.selectById(id) : null;
        JsonNode plan = parse(run == null ? null : run.getPlanJson());
        JsonNode result = parse(decision != null ? decision.getResultJson() : run == null ? null : run.getResultJson());
        StrategyInstanceView saved = new StrategyInstanceView(instance.getId(), instance.getStrategyId(), instance.getVersionId(),
            instance.getVersion(), instance.getEnvironment(), instance.getExecutionObjectId(), instance.getEnvironmentAttemptId(),
            parse(instance.getArrangementJson()), instance.getStatus(), instance.getRevision());
        // Feedback has its own endpoint: a failed external original-reference lookup cannot break S original evidence.
        return new StrategyRuntimeDetail(row, saved,
            controllable.contains(instance.getEnvironment()) && !"HISTORICAL_BACKTEST".equals(instance.getEnvironment()),
            parse(version == null ? null : version.getSnapshotJson()), parse(run == null ? null : run.getIdentityJson()),
            run == null && row.getEventId() != null ? json.valueToTree(events.selectById(row.getEventId())) : parse(run == null ? null : run.getEventJson()),
            parse(run == null ? null : run.getInvestmentStateJson()),
            parse(run == null ? null : run.getPriorStateJson()), plan, result, parse(run == null ? null : run.getDiagnosticJson()),
            plan.isNull() ? "NOT_RETAINED" : "RETAINED", result.isNull() ? "NOT_RETAINED" : "RETAINED");
    }

    /** Status is deliberately disallowed here: event/worker/decision statuses are different dimensions. */
    @Override
    public StrategyRuntimeOverview overview(StrategyRuntimeQuery query) {
        validate("events", query);
        if (query.getStatus() != null) {
            throw new BusinessException(40001, "概况不接受跨维度状态筛选");
        }
        if (query.getEventId() != null) {
            throw new BusinessException(40001, "概况按策略/版本/实例筛选");
        }
        query.setPageNo(1);
        query.setPageSize(5);
        return new StrategyRuntimeOverview(counts("instances", query), counts("events", query), counts("runs", query),
            counts("decisions", query), queries.page("events", query), queries.page("decisions", query));
    }

    /** Source failures propagate explicitly; they are never mislabeled as no feedback or a successful fill. */
    @Override
    public StrategyFeedbackView feedback(String decisionId) {
        requireId(decisionId);
        StrategyDecision decision = decisions.selectById(decisionId);
        if (decision == null) {
            throw new BusinessException(40401, "原决策不存在");
        }
        StrategyInstance instance = instances.selectById(decision.getInstanceId());
        StrategyFeedbackProvider provider = feedbackProviders.get(instance.getEnvironment());
        if (provider == null) {
            return new StrategyFeedbackView("NOT_CONNECTED", List.of());
        }
        StrategyFeedbackProvider.Scope scope = new StrategyFeedbackProvider.Scope(decisionId, instance.getId(),
            instance.getEnvironment(), instance.getExecutionObjectId(), instance.getEnvironmentAttemptId());
        List<Feedback> original = provider.read(scope);
        if (original == null || original.size() > 100) {
            throw invalidFeedback();
        }
        Map<List<String>, Feedback> unique = new LinkedHashMap<>();
        for (Feedback feedback : original) {
            validateFeedback(scope, feedback);
            List<String> key = List.of(feedback.source(), feedback.feedbackId());
            Feedback previous = unique.putIfAbsent(key, feedback);
            if (previous != null && !previous.equals(feedback)) {
                throw invalidFeedback();
            }
        }
        return new StrategyFeedbackView(unique.isEmpty() ? "AWAITING_FEEDBACK" : "AVAILABLE", List.copyOf(unique.values()));
    }

    /** Result discovery is optional and independent of the original S evidence endpoint. */
    @Override
    public PageResult<Reference> feedbackResults(String decisionId, int pageNo, int pageSize) {
        page(pageNo, pageSize);
        StrategyFeedbackProvider.Scope scope = scope(decisionId);
        PageResult<Reference> result = provider(scope).results(scope, pageNo, pageSize);
        if (result == null || result.records() == null || result.records().size() > pageSize) {
            throw invalidFeedback();
        }
        for (Reference reference : result.records()) {
            reference(reference);
        }
        return result;
    }

    /** Keeps the saved interval distinct from recorded-time filters and current projection dates. */
    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public PageResult<StrategyAnalysisReference> feedbackAnalyses(
        String decisionId, LocalDate fromDate, LocalDate toDate, int pageNo, int pageSize) {
        page(pageNo, pageSize);
        if ((fromDate == null) != (toDate == null) || fromDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessException(40001, "原分析起止日期须同时提供且有序");
        }
        StrategyFeedbackProvider.Scope scope = scope(decisionId);
        PageResult<StrategyAnalysisReference> result =
            provider(scope).analyses(scope, fromDate, toDate, pageNo, pageSize);
        if (result == null || result.records() == null || result.pageNo() != pageNo || result.pageSize() != pageSize
            || result.total() < result.records().size() || result.records().size() > pageSize) {
            throw invalidFeedback();
        }
        for (StrategyAnalysisReference row : result.records()) {
            if (row == null || row.kind() == null || !Set.of("PORTFOLIO_ANALYSIS", "ACCOUNT_ANALYSIS", "BACKTEST_ANALYSIS").contains(row.kind())
                || !text(row.id(), 200) || row.fromDate() == null || row.toDate() == null
                || row.fromDate().isAfter(row.toDate()) || !text(row.attribution(), 100)
                || fromDate != null && (!fromDate.equals(row.fromDate()) || !toDate.equals(row.toDate()))) {
                throw invalidFeedback();
            }
        }
        return result;
    }

    /** GET accepts only opaque ids; the owning provider rechecks the exact decision provenance. */
    @Override
    public JsonNode feedbackOriginal(String decisionId, String kind, String referenceId) {
        StrategyFeedbackProvider.Scope scope = scope(decisionId);
        Reference ref = new Reference(kind, referenceId);
        reference(ref);
        return evidence(scope, "ORIGINAL", kind, referenceId, provider(scope).original(scope, ref));
    }

    /** Current saved values must never overwrite the original run's investmentState. */
    @Override
    public JsonNode feedbackProjection(String decisionId, int pageNo, int pageSize) {
        page(pageNo, pageSize);
        StrategyFeedbackProvider.Scope scope = scope(decisionId);
        JsonNode projection = provider(scope).projection(scope, pageNo, pageSize);
        ObjectNode result = evidence(scope, "CURRENT_SAVED_PROJECTION", "INVESTMENT_STATE", scope.executionObjectId(), projection);
        StrategyDecision decision = decisions.selectById(decisionId);
        JsonNode target = parse(decision.getResultJson()).path("configuration");
        result.set("comparison", StrategyWeightComparison.compare(json, target, projection));
        return result;
    }

    /** Wraps owner data with explicit identity and temporal role; never merges it into the original run. */
    private ObjectNode evidence(StrategyFeedbackProvider.Scope scope,
        String role, String kind, String id, JsonNode data) {
        ObjectNode node = json.createObjectNode();
        node.set("scope", json.valueToTree(scope));
        node.put("basis", switch (scope.environment()) {
                case "INDEPENDENT_PORTFOLIO" -> "THEORETICAL";
                case "DAILY_ACCOUNT" -> "SIMULATED_DAILY";
                case "HISTORICAL_BACKTEST" -> "SIMULATED_HISTORICAL";
                default -> "UNKNOWN";
        });
        node.put("temporalRole", role).put("kind", kind).put("referenceId", id);
        node.set("data", data);
        return node;
    }

    /** Reconstructs all scope fields from original S facts, excluding caller-supplied environment identities. */
    private StrategyFeedbackProvider.Scope scope(String id) {
        requireId(id);
        StrategyDecision decision = decisions.selectById(id);
        if (decision == null) {
            throw new BusinessException(40401, "原决策不存在");
        }
        StrategyInstance instance = instances.selectById(decision.getInstanceId());
        if (instance == null) {
            throw invalidFeedback();
        }
        return new StrategyFeedbackProvider.Scope(id, instance.getId(), instance.getEnvironment(),
            instance.getExecutionObjectId(), instance.getEnvironmentAttemptId());
    }

    /** Missing optional adapters remain explicit and do not gate the separate S detail endpoint. */
    private StrategyFeedbackProvider provider(StrategyFeedbackProvider.Scope scope) {
        StrategyFeedbackProvider provider = feedbackProviders.get(scope.environment());
        if (provider == null) {
            throw new BusinessException(40901, "执行环境尚未接通");
        }
        return provider;
    }

    /** Rejects unbounded or invalid environment result pages before querying owner storage. */
    private void page(int pageNo, int pageSize) {
        if (pageNo < 1 || pageNo > 1000000 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(40001, "环境原件分页非法");
        }
    }

    /** Accepts only bounded opaque original ids and registered reference kinds. */
    private void reference(Reference reference) {
        if (reference == null || !REFERENCE_KINDS.contains(reference.kind() == null ? "" : reference.kind())
            || !text(reference.id(), 200)) {
            throw invalidFeedback();
        }
    }

    /** Identity and opaque references are checked again at S's consumer boundary. */
    private void validateFeedback(StrategyFeedbackProvider.Scope scope, Feedback feedback) {
        if (feedback == null || !scope.decisionId().equals(feedback.decisionId())
            || !scope.instanceId().equals(feedback.instanceId()) || !scope.environment().equals(feedback.environment())
            || !scope.executionObjectId().equals(feedback.executionObjectId())
            || !scope.environmentAttemptId().equals(feedback.environmentAttemptId())
            || !text(feedback.source(), 100) || !text(feedback.feedbackId(), 100) || feedback.revision() < 0
            || !Set.of("PENDING", "ADOPTED", "REJECTED").contains(feedback.adoptionStatus() == null ? "" : feedback.adoptionStatus())
            || !text(feedback.executionStatus(), 64) || feedback.reason() != null && feedback.reason().length() > 2000
            || feedback.references() == null || feedback.references().size() > 100) {
            throw invalidFeedback();
        }
        for (Reference reference : feedback.references()) {
            if (reference == null || !REFERENCE_KINDS.contains(reference.kind() == null ? "" : reference.kind()) || !text(reference.id(), 200)) {
                throw invalidFeedback();
            }
        }
    }

    /** Distinguishes incompatible feedback identity/revision from an ordinary empty response. */
    private BusinessException invalidFeedback() {
        return new BusinessException(40901, "执行环境反馈身份、版本或引用不一致");
    }

    /** Only original count rows are materialized. */
    private Map<String, Long> counts(String kind, StrategyRuntimeQuery query) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (Map<String, Object> row : queries.counts(kind, query)) {
            result.put(row.get("status").toString(), ((Number) row.get("total")).longValue());
        }
        return result;
    }

    /** Filters are exact identities; blank strings normalize to absent and invalid combinations fail explicitly. */
    private void validate(String kind, StrategyRuntimeQuery query) {
        requireKind(kind);
        query.setStrategyId(clean(query.getStrategyId(), 40));
        query.setVersion(clean(query.getVersion(), 20));
        query.setInstanceId(clean(query.getInstanceId(), 40));
        query.setEventId(clean(query.getEventId(), 40));
        query.setStatus(clean(query.getStatus(), 20));
        if (query.getPageNo() < 1 || query.getPageNo() > 1000000 || query.getPageSize() < 1 || query.getPageSize() > 100
            || query.getFrom() != null && query.getUntil() != null && !query.getFrom().isBefore(query.getUntil())
            || query.getStatus() != null && !STATUSES.get(kind).contains(query.getStatus())
            || "instances".equals(kind) && query.getEventId() != null) {
            throw new BusinessException(40001, "分页、状态或时间筛选非法");
        }
    }

    /** No user-controlled SQL identifier is accepted. */
    private void requireKind(String kind) {
        if (!STATUSES.containsKey(kind)) {
            throw new BusinessException(40001, "原运行记录类型非法");
        }
    }

    /** Bounded business ids are independent from executable availability. */
    private void requireId(String id) {
        if (!text(id, 40)) {
            throw new BusinessException(40001, "原运行ID非法");
        }
    }

    /** Consistent exact-filter normalization. */
    private String clean(String value, int maximum) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String result = value.trim();
        if (!text(result, maximum)) {
            throw new BusinessException(40001, "查询标识过长");
        }
        return result;
    }

    /** Null/blank and control characters are never meaningful feedback identities. */
    private boolean text(String value, int maximum) {
        return value != null && !value.isBlank() && value.length() <= maximum && value.chars().noneMatch(Character::isISOControl);
    }

    /** Absence stays null; malformed persisted JSON is an explicit query failure, never an empty success. */
    private JsonNode parse(String value) {
        if (value == null) {
            return NullNode.instance;
        }
        try {
            return json.readTree(value);
        } catch (JsonProcessingException failure) {
            throw new BusinessException(40901, "原运行证据格式异常");
        }
    }
}
