package com.exchange.platform.research.api.request;

import com.fasterxml.jackson.databind.JsonNode;

/** Fixed business references and daily Shanghai event times; contains no caller-created investment state. */
public record StrategyInstanceCreateRequest(String strategyId, String version, String environment,
        String executionObjectId, String environmentAttemptId, JsonNode arrangement) {
}
