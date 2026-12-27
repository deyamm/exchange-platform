package com.exchange.platform.research.controller;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.service.DailyInvestmentService;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

/** Product requests carry fixed references and observed revisions; H supplies state, clocks and quotes. */
@RestController
@RequestMapping("/api/v1/research/accounts/{id}/strategy-runtime")
public class DailyInvestmentController {
    private final DailyInvestmentService service;

    public DailyInvestmentController(DailyInvestmentService service) { this.service = service; }

    @GetMapping
    public ApiResponse<?> current(@PathVariable String id, HttpServletRequest http) {
        return ok(service.current(id), http);
    }

    /** Binding returns a durable reservation. Remote instance admission is explicitly retryable. */
    @PostMapping("/binding")
    public ApiResponse<?> bind(@PathVariable String id, @RequestBody JsonNode request, HttpServletRequest http) {
        keys(request, Set.of("expectedVersion", "strategyId", "version", "arrangement", "confirmationMode"));
        return ok(service.bind(id, revision(request, "expectedVersion"), text(request, "strategyId"),
            text(request, "version"), request.path("arrangement"), text(request, "confirmationMode")), http);
    }

    @PostMapping("/admit")
    public ApiResponse<?> admit(@PathVariable String id, @RequestBody JsonNode request, HttpServletRequest http) {
        keys(request, Set.of());
        return ok(service.admit(id), http);
    }

    @PostMapping("/status")
    public ApiResponse<?> status(@PathVariable String id, @RequestBody JsonNode request, HttpServletRequest http) {
        keys(request, Set.of("expectedRevision", "running"));
        if (!request.path("running").isBoolean()) { throw invalid(); }
        return ok(service.control(id, revision(request, "expectedRevision"), request.path("running").asBoolean()), http);
    }

    @PostMapping("/custom")
    public ApiResponse<?> custom(@PathVariable String id, @RequestBody JsonNode request, HttpServletRequest http) {
        keys(request, Set.of("expectedVersion"));
        service.custom(id, revision(request, "expectedVersion"));
        return ok(null, http);
    }

    @GetMapping("/history")
    public ApiResponse<?> history(@PathVariable String id, @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize, HttpServletRequest http) {
        return ok(service.history(id, pageNo, pageSize), http);
    }

    @GetMapping("/executions/{executionId}")
    public ApiResponse<?> execution(@PathVariable String id, @PathVariable String executionId, HttpServletRequest http) {
        return ok(service.execution(id, executionId), http);
    }

    @GetMapping("/states/{stateId}")
    public ApiResponse<?> state(@PathVariable String id, @PathVariable String stateId, HttpServletRequest http) {
        return ok(service.state(id, stateId), http);
    }

    @PostMapping("/executions/{executionId}/preview")
    public ApiResponse<?> plan(@PathVariable String id, @PathVariable String executionId,
            @RequestBody JsonNode request, HttpServletRequest http) {
        keys(request, Set.of());
        return ok(service.plan(id, executionId), http);
    }

    @PostMapping("/executions/{executionId}/confirm")
    public ApiResponse<?> confirm(@PathVariable String id, @PathVariable String executionId,
            @RequestBody JsonNode request, HttpServletRequest http) {
        keys(request, Set.of("expectedRevision"));
        return ok(service.confirm(id, executionId, revision(request, "expectedRevision")), http);
    }

    @PostMapping("/executions/{executionId}/cancel")
    public ApiResponse<?> cancel(@PathVariable String id, @PathVariable String executionId,
            @RequestBody JsonNode request, HttpServletRequest http) {
        keys(request, Set.of("expectedRevision"));
        return ok(service.cancel(id, executionId, revision(request, "expectedRevision")), http);
    }

    private ApiResponse<?> ok(Object data, HttpServletRequest http) {
        return ApiResponse.success(data, RequestIdHolder.getRequestId(http));
    }

    private void keys(JsonNode request, Set<String> expected) {
        if (request == null || !request.isObject() || !StrategyDeclarationRules.keys(request).equals(expected)) { throw invalid(); }
    }

    private long revision(JsonNode request, String key) {
        JsonNode value = request.path(key);
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.asLong() < 0) { throw invalid(); }
        return value.asLong();
    }

    private String text(JsonNode request, String key) {
        JsonNode value = request.path(key);
        if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > 64) { throw invalid(); }
        return value.asText();
    }

    private BusinessException invalid() { return new BusinessException(40001, "日常策略请求字段非法，不接受投资状态或时钟覆盖"); }
}
