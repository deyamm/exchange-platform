package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.fasterxml.jackson.databind.JsonNode;

/** Original-result management never starts execution or computes analysis. */
public interface BacktestResultService {
    /** Discover terminal attempts with exact automatic identity and user label filters. */
    PageResult<JsonNode> list(int pageNo, int pageSize, String task, String status,
            String strategy, String version, String label, String automaticLabel);

    /** Aggregate original configuration, diagnostics and saved analysis for one scoped attempt. */
    JsonNode get(String task, String attempt);

    /** Compare-and-set the whole user label set; identical retries replay without revision changes. */
    JsonNode labels(String task, String attempt, JsonNode request);

    /** Read a bounded matrix of explicit original successful analysis identities. */
    JsonNode compare(JsonNode request);
}
