package com.exchange.platform.analytics.service;

import com.exchange.platform.analytics.api.request.ScreeningQueryRequest;
import com.exchange.platform.analytics.api.request.ScreeningResultSaveRequest;
import com.exchange.platform.analytics.api.response.ScreeningResultView;
import com.exchange.platform.analytics.api.response.ScreeningSnapshotView;
import com.exchange.platform.analytics.api.response.TargetScopeOptionsView;
import com.exchange.platform.common.core.enums.MarketAssetType;

/** 指标条件筛选的业务入口；与统一指标读取、排行和对比保持分层。 */
public interface ScreeningService {
    default ScreeningResultView execute(ScreeningQueryRequest request) { return execute(request, 1, 20); }

    ScreeningResultView execute(ScreeningQueryRequest request, int pageNo, int pageSize);

    ScreeningResultView getResultPage(String queryId, int pageNo, int pageSize);

    ScreeningResultView getResultPage(String queryId, int pageNo, int pageSize, String sortMetricCode, String sortDirection);

    TargetScopeOptionsView getScopeOptions(MarketAssetType targetType);

    ScreeningSnapshotView saveResult(ScreeningResultSaveRequest request);

    ScreeningSnapshotView getSavedResult(String resultId);

    ScreeningSnapshotView getSavedResult(String resultId, int pageNo, int pageSize);
}
