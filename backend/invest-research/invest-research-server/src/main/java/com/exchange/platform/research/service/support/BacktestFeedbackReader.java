package com.exchange.platform.research.service.support;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.StrategyAnalysisReference;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Reference;
import com.exchange.platform.research.entity.BacktestAttempt;
import com.exchange.platform.research.mapper.BacktestAttemptMapper;
import com.exchange.platform.research.service.BacktestAnalysisService;
import com.exchange.platform.research.service.BacktestExecutionService;
import com.exchange.platform.research.service.BacktestTaskService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** B-owned original lookup; an H-only historical driver need not have a B attempt. */
@Component
public class BacktestFeedbackReader {
    private final BacktestAttemptMapper attempts;
    private final ObjectProvider<BacktestAnalysisService> analyses;
    private final ObjectProvider<BacktestExecutionService> executions;
    private final ObjectMapper json;
    private final ObjectProvider<BacktestTaskService> tasks;

    /** Lazy services avoid a query -> B execution -> S query construction cycle. */
    public BacktestFeedbackReader(BacktestAttemptMapper attempts, ObjectProvider<BacktestAnalysisService> analyses,
        ObjectProvider<BacktestExecutionService> executions, ObjectProvider<BacktestTaskService> tasks, ObjectMapper json) {
        this.attempts = attempts;
        this.analyses = analyses;
        this.executions = executions;
        this.json = json;
        this.tasks = tasks;
    }

    /** Discovers an existing attempt and analysis; absence never triggers a calculation. */
    public PageResult<Reference> results(StrategyFeedbackProvider.Scope scope, int pageNo, int pageSize) {
        BacktestAttempt attempt = owned(scope);
        List<Reference> refs = new ArrayList<>();
        if (attempt != null) {
            refs.add(new Reference("BACKTEST_ATTEMPT", attempt.getId()));
            JsonNode saved = analyses.getObject().latest(attempt.getTaskId(), attempt.getId());
            if (saved.path("id").isTextual()) {
                refs.add(new Reference("BACKTEST_ANALYSIS", saved.path("id").asText()));
            }
        }
        int from = (int) Math.min((long) (pageNo - 1) * pageSize, refs.size());
        return new PageResult<>(pageNo, pageSize, refs.size(), List.copyOf(refs.subList(from, Math.min(from + pageSize, refs.size()))));
    }

    /** B intervals use the fixed task environment and exact saved analysis, including failure diagnostics. */
    public PageResult<StrategyAnalysisReference> analyses(
        StrategyFeedbackProvider.Scope scope, LocalDate fromDate, LocalDate toDate,
        int pageNo, int pageSize) {
        BacktestAttempt attempt = owned(scope);
        List<StrategyAnalysisReference> refs = new ArrayList<>();
        if (attempt != null) {
            JsonNode saved = analyses.getObject().latest(attempt.getTaskId(), attempt.getId());
            if (saved.path("id").isTextual()) {
                JsonNode environment = tasks.getObject().get(attempt.getTaskId()).plan().path("environment");
                LocalDate start = LocalDate.parse(environment.path("startDate").asText());
                LocalDate end = LocalDate.parse(environment.path("endDate").asText());
                if (fromDate == null || fromDate.equals(start) && toDate.equals(end)) {
                    refs.add(new StrategyAnalysisReference("BACKTEST_ANALYSIS",
                        saved.path("id").asText(), start, end, "BACKTEST_ATTEMPT_INTERVAL"));
                }
            }
        }
        return new PageResult<>(pageNo, pageSize, refs.size(), pageNo == 1 ? refs : List.of());
    }

    /** Analysis read checks the requested original id, with no latest-attempt substitution. */
    public JsonNode original(StrategyFeedbackProvider.Scope scope, Reference ref) {
        BacktestAttempt attempt = owned(scope);
        if (attempt == null) {
            throw new BusinessException(40401, "该历史执行没有B原任务");
        }
        if ("BACKTEST_ATTEMPT".equals(ref.kind()) && attempt.getId().equals(ref.id())) {
            ObjectNode node = json.createObjectNode().put("taskId", attempt.getTaskId()).put("attemptId", attempt.getId());
            node.set("attempt", json.valueToTree(executions.getObject().get(attempt.getTaskId(), attempt.getId())));
            node.set("configuration", json.valueToTree(tasks.getObject().get(attempt.getTaskId())));
            node.set("analysis", analyses.getObject().latest(attempt.getTaskId(), attempt.getId()));
            return node;
        }
        if ("BACKTEST_ANALYSIS".equals(ref.kind())) {
            return analyses.getObject().get(attempt.getTaskId(), attempt.getId(), ref.id());
        }
        throw new BusinessException(40901, "B原件不属于原决策Scope");
    }

    /** Checks original owner scope before resolving an opaque reference. */
    private BacktestAttempt owned(StrategyFeedbackProvider.Scope scope) {
        BacktestAttempt attempt = attempts.selectById(scope.environmentAttemptId());
        if (attempt != null && (!scope.executionObjectId().equals(attempt.getAccountId())
            || !scope.instanceId().equals(attempt.getInstanceId()))) {
            throw new BusinessException(40901, "B原尝试Scope不匹配");
        }
        return attempt;
    }
}
