package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.service.BacktestAnalysisService;
import com.fasterxml.jackson.databind.JsonNode;

/** Personal-profile B analysis, scoped by task, B attempt and original calculation identity. */
@RestController
@RequestMapping("/api/v1/research/backtest-tasks/{taskId}/attempts/{attemptId}/analysis")
public class BacktestAnalysisController {
    private final BacktestAnalysisService service;

    /** Service owns admission and scoping; the browser supplies no holdings or calculation rules. */
    public BacktestAnalysisController(BacktestAnalysisService service) {
        this.service = service;
    }

    /** Explicit formation is idempotent for a successful attempt. */
    @PostMapping
    public ApiResponse<?> form(@PathVariable String taskId, @PathVariable String attemptId,
            @RequestBody JsonNode body, HttpServletRequest request) {
        if (body == null || !body.isObject() || !body.isEmpty()) {
            throw new BusinessException(40001, "原分析不接受客户端计算字段");
        }
        return ok(service.form(taskId, attemptId), request);
    }

    /** No implicit computation when opening or reloading a task. */
    @GetMapping
    public ApiResponse<?> latest(@PathVariable String taskId, @PathVariable String attemptId, HttpServletRequest request) {
        return ok(service.latest(taskId, attemptId), request);
    }

    /** Read a retained original identity after services/data are offline. */
    @GetMapping("/{id}")
    public ApiResponse<?> get(@PathVariable String taskId, @PathVariable String attemptId,
            @PathVariable String id, HttpServletRequest request) {
        return ok(service.get(taskId, attemptId, id), request);
    }

    /** Filter saved rows, not a fresh H or market query. */
    @GetMapping("/{id}/facts")
    public ApiResponse<?> facts(@PathVariable String taskId, @PathVariable String attemptId,
            @PathVariable String id, @RequestParam String kind, @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize, @RequestParam(required = false) String assetCode,
            @RequestParam(required = false) String tradeDate, @RequestParam(required = false) String side,
            HttpServletRequest request) {
        return ok(service.facts(taskId, attemptId, id, kind, pageNo, pageSize, assetCode, tradeDate, side), request);
    }

    /** Same public envelope as task controls. */
    private ApiResponse<?> ok(Object value, HttpServletRequest request) {
        return ApiResponse.success(value, RequestIdHolder.getRequestId(request));
    }
}
