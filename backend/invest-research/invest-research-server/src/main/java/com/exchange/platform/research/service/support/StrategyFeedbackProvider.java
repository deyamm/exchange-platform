package com.exchange.platform.research.service.support;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.StrategyAnalysisReference;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Feedback;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Reference;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.List;

/** Trusted environment read adapter; no product endpoint accepts uploaded execution feedback. */
public interface StrategyFeedbackProvider {
    /** One registered owner per execution environment. */
    String environment();

    /** Bounded original references only, no computation/trading or S ledger writes; empty means awaiting feedback. */
    List<Feedback> read(Scope scope);

    /** Environment-owned saved results, bounded independently from execution order references. */
    default PageResult<Reference> results(Scope scope, int pageNo, int pageSize) {
        return new PageResult<>(pageNo, pageSize, 0L, List.of());
    }

    /** Optional saved interval analyses; exact inclusive dates, both absent means all saved intervals. */
    default PageResult<StrategyAnalysisReference> analyses(Scope scope, LocalDate fromDate, LocalDate toDate,
        int pageNo, int pageSize) {
        return new PageResult<>(pageNo, pageSize, 0L, List.of());
    }

    /** Must check the complete original scope and reference provenance, including old paged-out ids. */
    default JsonNode original(Scope scope, Reference reference) {
        throw new BusinessException(40901, "环境尚未接通原件读取");
    }

    /** Optional current saved projection; never prepare state, synchronize, value or fetch market data. */
    default JsonNode projection(Scope scope, int pageNo, int pageSize) {
        throw new BusinessException(40901, "环境尚未接通当前只读投影");
    }

    /** Exact original identity prevents adoption/attempt references from bleeding into another decision. */
    record Scope(String decisionId, String instanceId, String environment, String executionObjectId,
        String environmentAttemptId) {
    }
}
