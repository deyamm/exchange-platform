package com.exchange.platform.analytics.controller;

import java.util.List;
import java.util.Map;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.service.support.AnalysisSnapshotStore;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;

/** Recent saved executions, separated by analysis kind. */
@RestController
@RequestMapping("/api/v1/analytics/analysis")
public class AnalysisHistoryController {
    private final AnalysisSnapshotStore snapshots;
    public AnalysisHistoryController(AnalysisSnapshotStore snapshots) { this.snapshots = snapshots; }
    @GetMapping("/results")
    public ApiResponse<List<Map<String, Object>>> recent(@RequestParam ResultType resultType, HttpServletRequest request) {
        return ApiResponse.success(snapshots.recent(resultType), RequestIdHolder.getRequestId(request));
    }
}
