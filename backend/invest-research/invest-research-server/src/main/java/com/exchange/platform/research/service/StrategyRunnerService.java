package com.exchange.platform.research.service;

import com.exchange.platform.data.client.dto.StrategyRunnerResult;
import com.fasterxml.jackson.databind.JsonNode;

/** Internal trusted-adapter entry point. No HTTP endpoint accepts caller-created investment state. */
public interface StrategyRunnerService {
    /** Evaluates one fixed logical event; G2 owns durable event admission and committing returned state. */
    StrategyRunnerResult evaluate(String strategyId, String version, JsonNode event,
            JsonNode investmentState, JsonNode priorState);
}
