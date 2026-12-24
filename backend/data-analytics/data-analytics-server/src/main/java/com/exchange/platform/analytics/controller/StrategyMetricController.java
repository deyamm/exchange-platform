package com.exchange.platform.analytics.controller;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.analytics.api.request.StrategyMetricResolveRequest;
import com.exchange.platform.analytics.service.StrategyMetricService;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.fasterxml.jackson.databind.JsonNode;

/** Internal trusted metadata boundary; callers cannot supply physical bindings. */
@RestController
@RequestMapping("/api/v1/analytics/strategy-metrics")
public class StrategyMetricController {
    private final StrategyMetricService service;
    /** Injects A-owned resolution only. */
    public StrategyMetricController(StrategyMetricService service) { this.service = service; }
    /** Freezes definitions and source metadata without calculating metric values. */
    @PostMapping("/resolve")
    public ApiResponse<JsonNode> resolve(@Valid @RequestBody StrategyMetricResolveRequest body, HttpServletRequest request) {
        return ApiResponse.success(service.resolve(body.codes()), RequestIdHolder.getRequestId(request));
    }
}
