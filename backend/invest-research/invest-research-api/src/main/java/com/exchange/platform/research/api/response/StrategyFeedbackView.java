package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import java.util.List;

/** Environment-owned feedback references; these never represent a second S asset ledger. */
public record StrategyFeedbackView(String status, List<Feedback> records) {
    /** Immutable source revision and exact S/environment identity, with environment-defined processing status. */
    public record Feedback(String source, String feedbackId, long revision, String decisionId,
            String instanceId, String environment, String executionObjectId, String environmentAttemptId,
            String adoptionStatus, String executionStatus, LocalDateTime effectiveAt, String reason,
            List<Reference> references) {
    }

    /** Opaque original fact identity; consumers resolve it through the owning environment, never an arbitrary URL. */
    public record Reference(String kind, String id) {
    }
}
