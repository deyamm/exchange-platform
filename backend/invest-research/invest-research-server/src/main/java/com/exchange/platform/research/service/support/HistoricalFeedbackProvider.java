package com.exchange.platform.research.service.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.StrategyAnalysisReference;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Feedback;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Reference;
import com.exchange.platform.research.entity.AccountExecution;
import com.exchange.platform.research.mapper.AccountExecutionMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * First production feedback owner. Original H references only; this read cannot trade or fetch
 * market data.
 */
@Component
public class HistoricalFeedbackProvider implements StrategyFeedbackProvider {
    private final AccountExecutionMapper executions;
    private final ObjectMapper json;
    private final AccountFeedbackReader originals;

    public HistoricalFeedbackProvider(AccountExecutionMapper executions, ObjectMapper json, AccountFeedbackReader originals) {
        this.executions = executions;
        this.json = json;
        this.originals = originals;
    }

    @Override
    public String environment() {
        return "HISTORICAL_BACKTEST";
    }

    @Override
    public List<Feedback> read(Scope s) {
        AccountExecution e =
            executions.selectOne(
                new QueryWrapper<AccountExecution>().eq("decision_id", s.decisionId()));
        if (e == null) {
            return List.of();
        }
        if (!environment().equals(s.environment())
            || !e.getInstanceId().equals(s.instanceId())
            || !e.getAccountId().equals(s.executionObjectId())
            || !e.getAttemptId().equals(s.environmentAttemptId())) {
            throw new BusinessException(40901, "H原反馈身份不匹配");
        }
        List<Reference> refs = new ArrayList<>();
        refs.add(new Reference("RESULT", e.getId()));
        if (e.getConfigurationJson() != null) {
            refs.add(new Reference("CONFIGURATION", e.getId()));
        }
        if (e.getPlanJson() != null) {
            refs.add(new Reference("PLAN", e.getId()));
        }
        JsonNode result = parse(e.getResultJson());
        if (result.hasNonNull("investmentStateId")) {
            refs.add(new Reference("INVESTMENT_STATE", result.path("investmentStateId").asText()));
        }
        for (JsonNode order : result.path("orders")) {
            // The immutable H execution result links orders and their actual fill statuses.
            refs.add(new Reference("ORDER", order.path("orderId").asText()));
            if ("FILLED".equals(order.path("status").asText())) {
                refs.add(new Reference("TRADE", order.path("orderId").asText()));
            }
        }
        // S protocol permits at most 100 refs; complete order list remains in the original
        // PLAN/RESULT.
        if (refs.size() > 100) {
            refs = new ArrayList<>(refs.subList(0, 100));
        }
        return List.of(
            new Feedback(
                "H",
                e.getId(),
                e.getRevision(),
                e.getDecisionId(),
                e.getInstanceId(),
                environment(),
                e.getAccountId(),
                e.getAttemptId(),
                e.getAdoptionStatus(),
                e.getExecutionStatus(),
                e.getResultJson() == null ? null : e.getEffectiveDate().atTime(9, 15),
                e.getReason(),
                List.copyOf(refs)));
    }

    @Override
    public PageResult<Reference> results(Scope scope, int pageNo, int pageSize) {
        return originals.results(scope, pageNo, pageSize);
    }

    /** Existing H/B owner enforces binding and exact attempt on saved interval discovery. */
    @Override
    public PageResult<StrategyAnalysisReference> analyses(
        Scope scope, LocalDate fromDate, LocalDate toDate, int pageNo, int pageSize) {
        return originals.analyses(scope, fromDate, toDate, pageNo, pageSize);
    }

    @Override
    public JsonNode original(Scope scope, Reference reference) {
        return originals.original(scope, reference);
    }

    @Override
    public JsonNode projection(Scope scope, int pageNo, int pageSize) {
        return originals.projection(scope, pageNo, pageSize);
    }

    private JsonNode parse(String s) {
        try {
            return s == null ? json.nullNode() : json.readTree(s);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
