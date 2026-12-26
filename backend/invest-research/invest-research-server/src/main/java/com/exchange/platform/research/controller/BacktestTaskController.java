package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.service.BacktestTaskService;
import com.fasterxml.jackson.databind.JsonNode;

/** Personal-profile B entry; no caller-provided owner, account state or execution event. */
@RestController
@RequestMapping("/api/v1/research/backtest-tasks")
public class BacktestTaskController {
    private final BacktestTaskService service;

    /** Depend on the B application interface. */
    public BacktestTaskController(BacktestTaskService service) {
        this.service = service;
    }

    /** Save one immutable task using the B business request identity. */
    @PostMapping
    public ApiResponse<?> create(@RequestBody JsonNode body, HttpServletRequest request) {
        return ok(service.create(body), request);
    }

    /** Preview static admission without creating an execution attempt. */
    @PostMapping("/validate")
    public ApiResponse<?> validate(@RequestBody JsonNode body, HttpServletRequest request) {
        return ok(service.validate(body), request);
    }

    /** List original fixed task facts. */
    @GetMapping
    public ApiResponse<?> list(@RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize, HttpServletRequest request) {
        return ok(service.list(pageNo, pageSize), request);
    }

    /** Read an original independently of calculation services. */
    @GetMapping("/{id}")
    public ApiResponse<?> get(@PathVariable String id, HttpServletRequest request) {
        return ok(service.get(id), request);
    }

    /** Explicitly observe current dependency availability. */
    @PostMapping("/{id}/check")
    public ApiResponse<?> check(@PathVariable String id, HttpServletRequest request) {
        return ok(service.check(id), request);
    }

    /** Preserve the shared API envelope and request tracing. */
    private ApiResponse<?> ok(Object result, HttpServletRequest request) {
        return ApiResponse.success(result, RequestIdHolder.getRequestId(request));
    }
}
