package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;

/** Durable acceptance/status view; acceptance is independent from successful calculation or adoption. */
public record StrategyEventView(String id, String instanceId, String eventType, LocalDateTime logicalTime,
        String triggerSource, String status, int attemptCount, String currentAttemptId) {
}
