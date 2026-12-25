package com.exchange.platform.research.service.support;

import java.util.List;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Feedback;

/** Trusted environment read adapter; no product endpoint accepts uploaded execution feedback. */
public interface StrategyFeedbackProvider {
    /** One registered owner per execution environment. */
    String environment();

    /** Bounded original references only, no computation/trading or S ledger writes; empty means awaiting feedback. */
    List<Feedback> read(Scope scope);

    /** Exact original identity prevents adoption/attempt references from bleeding into another decision. */
    record Scope(String decisionId, String instanceId, String environment, String executionObjectId,
            String environmentAttemptId) {
    }
}
