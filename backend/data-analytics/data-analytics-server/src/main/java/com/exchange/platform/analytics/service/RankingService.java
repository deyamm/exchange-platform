package com.exchange.platform.analytics.service;

import com.exchange.platform.analytics.api.request.RankingQueryRequest;
import com.exchange.platform.analytics.api.request.RankingResultSaveRequest;
import com.exchange.platform.analytics.api.response.RankingResultView;
import com.exchange.platform.analytics.api.response.RankingSnapshotView;

public interface RankingService {
    default RankingResultView execute(RankingQueryRequest request) { return execute(request, 1, 20); }
    RankingResultView execute(RankingQueryRequest request, int pageNo, int pageSize);
    RankingResultView getResultPage(String queryId, int pageNo, int pageSize);
    RankingSnapshotView saveResult(RankingResultSaveRequest request);
    RankingSnapshotView getSavedResult(String resultId);
    RankingSnapshotView getSavedResult(String resultId, int pageNo, int pageSize);
}
