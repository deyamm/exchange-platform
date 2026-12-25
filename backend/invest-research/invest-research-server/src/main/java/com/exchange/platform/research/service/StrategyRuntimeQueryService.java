package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.StrategyRuntimeQuery;
import com.exchange.platform.research.api.response.StrategyRuntimeDetail;
import com.exchange.platform.research.api.response.StrategyRuntimeOverview;
import com.exchange.platform.research.api.response.StrategyRuntimeRow;
import com.exchange.platform.research.api.response.StrategyFeedbackView;

/** Original S queries are independent from Runner/current data/version executability. */
public interface StrategyRuntimeQueryService {
    /** Small bounded facts filtered in SQL. */
    PageResult<StrategyRuntimeRow> list(String kind, StrategyRuntimeQuery query);

    /** Reads only the requested original fact and its fixed evidence. */
    StrategyRuntimeDetail detail(String kind, String id);

    /** Scoped original status counts and recent events/decisions. */
    StrategyRuntimeOverview overview(StrategyRuntimeQuery query);

    /** Environment-owned references for an exact original decision; no feedback is explicit. */
    StrategyFeedbackView feedback(String decisionId);
}
