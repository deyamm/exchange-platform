package com.exchange.platform.analytics.service;

import java.util.List;
import com.fasterxml.jackson.databind.JsonNode;

/** A owns metric definition, units and temporal capability resolution. */
public interface StrategyMetricService {
    /** Returns a deterministic trusted view; it does not promise historical data coverage. */
    JsonNode resolve(List<String> codes);
}
