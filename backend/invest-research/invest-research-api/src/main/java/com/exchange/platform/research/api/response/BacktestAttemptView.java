package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import com.fasterxml.jackson.databind.JsonNode;

/** B control/status original; SUCCEEDED means execution complete, not G4 formal performance. */
public record BacktestAttemptView(String id, String taskId, int attemptNo, String status,
        int completedDays, int totalDays, LocalDateTime logicalTime, String phase,
        String accountId, String instanceId, String currentEventId, String returnId,
        JsonNode diagnostic, LocalDateTime createdAt, LocalDateTime finishedAt) {
}
