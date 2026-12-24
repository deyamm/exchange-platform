package com.exchange.platform.data.client.dto;

import com.fasterxml.jackson.databind.JsonNode;

/** Internal, hash-bound plan compiled from retained S versions and server-owned source evidence. */
public record StrategyRunnerPlan(int schemaVersion, String calculationVersion, String executionId,
        String planHash, JsonNode event, JsonNode investmentState, JsonNode priorState,
        JsonNode versions, JsonNode assets, JsonNode referenceAssets, JsonNode calendar, JsonNode coverage,
        JsonNode metricPlans, boolean suspensionRequired) {
}
