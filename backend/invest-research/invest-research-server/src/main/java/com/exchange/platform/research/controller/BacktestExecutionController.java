package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.service.BacktestExecutionService;
import com.fasterxml.jackson.databind.JsonNode;

/** Personal-profile B task controls; arbitrary clocks, holdings and runtime identities are never accepted. */
@RestController
@RequestMapping("/api/v1/research/backtest-tasks/{taskId}/attempts")
public class BacktestExecutionController {
    private final BacktestExecutionService service;

    /** All authorization/scoping and business transitions remain in the application service. */
    public BacktestExecutionController(BacktestExecutionService service) {
        this.service = service;
    }

    /** Durable acceptance; async calculation has its own terminal status. */
    @PostMapping
    public ApiResponse<?> start(@PathVariable String taskId, @RequestBody JsonNode body, HttpServletRequest request) {
        return ok(service.start(taskId, body), request);
    }

    /** Explicit cancellation retains originals and already confirmed trades. */
    @PostMapping("/{id}/cancel")
    public ApiResponse<?> cancel(@PathVariable String taskId, @PathVariable String id, HttpServletRequest request) {
        return ok(service.cancel(taskId, id), request);
    }

    /** Bounded read-only original attempt list. */
    @GetMapping
    public ApiResponse<?> list(@PathVariable String taskId, @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize, HttpServletRequest request) {
        return ok(service.list(taskId, pageNo, pageSize), request);
    }

    /** Scoped original progress and diagnostics. */
    @GetMapping("/{id}")
    public ApiResponse<?> get(@PathVariable String taskId, @PathVariable String id, HttpServletRequest request) {
        return ok(service.get(taskId, id), request);
    }

    /** Paged boundary evidence survives data/Runner outages. */
    @GetMapping("/{id}/events")
    public ApiResponse<?> events(@PathVariable String taskId, @PathVariable String id,
            @RequestParam(defaultValue = "1") int pageNo, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest request) {
        return ok(service.events(taskId, id, pageNo, pageSize), request);
    }

    /** Shared API envelope with trace identity distinct from task/attempt/requestKey. */
    private ApiResponse<?> ok(Object value, HttpServletRequest request) {
        return ApiResponse.success(value, RequestIdHolder.getRequestId(request));
    }
}
