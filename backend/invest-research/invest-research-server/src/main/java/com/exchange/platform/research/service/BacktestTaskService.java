package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.BacktestTaskView;
import com.exchange.platform.research.api.response.BacktestTaskSummaryView;
import com.fasterxml.jackson.databind.JsonNode;

/** B-01 configuration only. Execution/control belong to a later functional group. */
public interface BacktestTaskService {
    /** Save or idempotently replay immutable configuration. */
    BacktestTaskView create(JsonNode request);

    /** Preview static admission without persistence. */
    JsonNode validate(JsonNode request);

    /** Read the saved original only. */
    BacktestTaskView get(String id);

    /** Page saved tasks without resolving dependencies. */
    PageResult<BacktestTaskSummaryView> list(int pageNo, int pageSize);

    /** Return current observations without mutating the original. */
    JsonNode check(String id);
}
