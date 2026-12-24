package com.exchange.platform.data.client.dto;

import com.fasterxml.jackson.databind.JsonNode;

/** S-05 computation only; a configuration is neither a persisted decision nor a trade. */
public record StrategyRunnerResult(int schemaVersion, String calculationVersion, String executionId,
        String planHash, String eventId, String versionId, String logicalTime, String status,
        JsonNode configuration, JsonNode evidence, JsonNode state, JsonNode diagnostics) {
}
