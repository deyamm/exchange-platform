package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.StrategyRuntimeQuery;
import com.exchange.platform.research.api.response.StrategyAnalysisReference;
import com.exchange.platform.research.api.response.StrategyFeedbackView;
import com.exchange.platform.research.api.response.StrategyRuntimeDetail;
import com.exchange.platform.research.api.response.StrategyRuntimeOverview;
import com.exchange.platform.research.api.response.StrategyRuntimeRow;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;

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

    /** Saved environment results are independently paged; no implicit analysis. */
    PageResult<StrategyFeedbackView.Reference> feedbackResults(String decisionId, int pageNo, int pageSize);

    /** Discovers saved owner analyses by exact original interval, without forming or recomputing results. */
    PageResult<StrategyAnalysisReference> feedbackAnalyses(
        String decisionId, LocalDate fromDate, LocalDate toDate, int pageNo, int pageSize);

    /** The environment verifies original provenance even when a reference has left the first page. */
    JsonNode feedbackOriginal(String decisionId, String kind, String referenceId);

    /** Explicit current saved projection, separate from the immutable decision input. */
    JsonNode feedbackProjection(String decisionId, int pageNo, int pageSize);
}
