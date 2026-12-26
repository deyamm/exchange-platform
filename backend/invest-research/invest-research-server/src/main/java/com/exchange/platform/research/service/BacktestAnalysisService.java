package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.fasterxml.jackson.databind.JsonNode;

/** B-04/05 explicit original analysis; reads never execute or access market dependencies. */
public interface BacktestAnalysisService {
    /** Idempotent per successful attempt, no browser-supplied values or rules. */
    JsonNode form(String taskId, String attemptId);

    /** Returns original success or the latest diagnostic / NOT_FORMED. */
    JsonNode latest(String taskId, String attemptId);

    /** Exact saved computation identity survives reload and dependency outages. */
    JsonNode get(String taskId, String attemptId, String id);

    /** Bounded original rows, filtered by asset/date/side without recalculation. */
    PageResult<JsonNode> facts(String taskId, String attemptId, String id, String kind,
            int pageNo, int pageSize, String assetCode, String tradeDate, String side);
}
