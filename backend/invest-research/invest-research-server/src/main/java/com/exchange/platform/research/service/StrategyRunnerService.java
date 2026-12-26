package com.exchange.platform.research.service;

import com.exchange.platform.data.client.dto.StrategyRunnerResult;
import com.fasterxml.jackson.databind.JsonNode;

/** Internal trusted-adapter entry point. No HTTP endpoint accepts caller-created investment state. */
public interface StrategyRunnerService {
    /** Static fixed-build admission, with no event, investment state, market read or execution. */
    JsonNode inspectConfiguration(String strategyId, String version, String environment);

    /** Evaluates one fixed logical event; G2 owns durable event admission and committing returned state. */
    StrategyRunnerResult evaluate(String strategyId, String version, JsonNode event,
            JsonNode investmentState, JsonNode priorState);

    /** Validates executable fixed dependencies without invoking calculation or taking an environment's assets. */
    void validate(String strategyId, String version, JsonNode event);

    /** Retains the exact trusted plan before HTTP, so failed attempts retain their original calculation basis. */
    StrategyRunnerResult evaluate(String strategyId, String version, JsonNode event,
            JsonNode investmentState, JsonNode priorState, java.util.function.Consumer<JsonNode> retainPlan);

    /** Captures the parsed original response before protocol/source rechecks may reject committing it. */
    StrategyRunnerResult evaluate(String strategyId, String version, JsonNode event,
            JsonNode investmentState, JsonNode priorState, java.util.function.Consumer<JsonNode> retainPlan,
            java.util.function.Consumer<StrategyRunnerResult> retainResponse);
}
