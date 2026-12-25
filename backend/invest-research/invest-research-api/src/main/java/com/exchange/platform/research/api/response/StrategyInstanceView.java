package com.exchange.platform.research.api.response;

import com.fasterxml.jackson.databind.JsonNode;

/** Control view; fixed binding and revision are sufficient for safe subsequent operations. */
public record StrategyInstanceView(String id, String strategyId, String versionId, String version,
        String environment, String executionObjectId, String environmentAttemptId,
        JsonNode arrangement, String status, long revision) {
}
