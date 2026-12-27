package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.service.BacktestResultService;
import com.fasterxml.jackson.databind.JsonNode;

/** Personal-profile B originals; task/attempt ownership is checked by the service for every read/write. */
@RestController
@RequestMapping("/api/v1/research/backtest-results")
public class BacktestResultController {
    private final BacktestResultService service;

    /** Uses B-owned data and the existing public envelope. */
    public BacktestResultController(BacktestResultService service) {
        this.service = service;
    }

    /** Exact filters do not trigger current strategy or market lookup. */
    @GetMapping
    public ApiResponse<?> list(@RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize, @RequestParam(required = false) String taskId,
            @RequestParam(required = false) String status, @RequestParam(required = false) String strategyId,
            @RequestParam(required = false) String versionId, @RequestParam(required = false) String label, @RequestParam(required = false) String automaticLabel,
            HttpServletRequest request) {
        return ok(service.list(pageNo, pageSize, taskId, status, strategyId, versionId, label, automaticLabel), request);
    }

    /** Exact attempt identity is stable across newer attempts and label edits. */
    @GetMapping("/{taskId}/{attemptId}")
    public ApiResponse<?> get(@PathVariable String taskId, @PathVariable String attemptId, HttpServletRequest request) {
        return ok(service.get(taskId, attemptId), request);
    }

    /** Only user annotations are mutable. */
    @PutMapping("/{taskId}/{attemptId}/labels")
    public ApiResponse<?> labels(@PathVariable String taskId, @PathVariable String attemptId,
            @RequestBody JsonNode body, HttpServletRequest request) {
        return ok(service.labels(taskId, attemptId, body), request);
    }

    /** POST carries a bounded read selection; it never creates a new result. */
    @PostMapping("/compare")
    public ApiResponse<?> compare(@RequestBody JsonNode body, HttpServletRequest request) {
        return ok(service.compare(body), request);
    }

    /** Preserve request correlation without using it as annotation concurrency identity. */
    private ApiResponse<?> ok(Object value, HttpServletRequest request) {
        return ApiResponse.success(value, RequestIdHolder.getRequestId(request));
    }
}
