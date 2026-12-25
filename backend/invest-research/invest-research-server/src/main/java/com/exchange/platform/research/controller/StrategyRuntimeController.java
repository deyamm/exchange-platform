package com.exchange.platform.research.controller;

import java.util.Set;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.StrategyInstanceCreateRequest;
import com.exchange.platform.research.api.response.StrategyEventView;
import com.exchange.platform.research.api.response.StrategyInstanceView;
import com.exchange.platform.research.service.StrategyRuntimeService;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.fasterxml.jackson.databind.JsonNode;

/** Minimum instance/event controls; original decision/analysis queries are delivered by D4/G3. */
@RestController
@RequestMapping("/api/v1/research/strategy-runtime")
public class StrategyRuntimeController {
    private final StrategyRuntimeService service;

    /** Delegates durable business operations to the runtime service. */
    public StrategyRuntimeController(StrategyRuntimeService service) {
        this.service = service;
    }

    /** Client may supply business identities and arrangement, never physical bindings or investment state. */
    @PostMapping("/instances")
    public ApiResponse<StrategyInstanceView> create(@RequestBody JsonNode request, HttpServletRequest http) {
        keys(request, Set.of("strategyId", "version", "environment", "executionObjectId", "environmentAttemptId", "arrangement"));
        for (String key : Set.of("strategyId", "version", "environment", "executionObjectId", "environmentAttemptId")) {
            if (!request.path(key).isTextual()) {
                throw invalid();
            }
        }
        if ("HISTORICAL_BACKTEST".equals(request.path("environment").asText())) {
            throw new BusinessException(40001, "历史实例仅由受信任务创建和控制");
        }
        return ApiResponse.success(service.create(new StrategyInstanceCreateRequest(request.path("strategyId").asText(),
            request.path("version").asText(), request.path("environment").asText(), request.path("executionObjectId").asText(),
            request.path("environmentAttemptId").asText(), request.path("arrangement"))), RequestIdHolder.getRequestId(http));
    }

    /** Saved control view is available without market data or executable code. */
    @GetMapping("/instances/{id}")
    public ApiResponse<StrategyInstanceView> instance(@PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.instance(id), RequestIdHolder.getRequestId(http));
    }

    /** Revision is mandatory so a stale browser cannot restart or stop a newer instance lifecycle. */
    @PostMapping("/instances/{id}/status")
    public ApiResponse<StrategyInstanceView> control(@PathVariable String id, @RequestBody JsonNode request, HttpServletRequest http) {
        productControl(id);
        keys(request, Set.of("running", "expectedRevision"));
        if (!request.path("running").isBoolean() || !request.path("expectedRevision").isIntegralNumber()
                || !request.path("expectedRevision").canConvertToLong() || request.path("expectedRevision").asLong() < 0) {
            throw invalid();
        }
        return ApiResponse.success(service.control(id, request.path("expectedRevision").asLong(), request.path("running").asBoolean()),
            RequestIdHolder.getRequestId(http));
    }

    /** Manual triggering cannot override logical time, parameters, state or retry identity. */
    @PostMapping("/instances/{id}/events")
    public ApiResponse<StrategyEventView> manual(@PathVariable String id, @RequestBody JsonNode request, HttpServletRequest http) {
        keys(request, Set.of("eventType"));
        if (!request.path("eventType").isTextual()) {
            throw invalid();
        }
        return ApiResponse.success(service.manual(id, request.path("eventType").asText()), RequestIdHolder.getRequestId(http));
    }

    /** Cancels the saved event without pretending a remote HTTP calculation was forcibly terminated. */
    @PostMapping("/events/{id}/cancel")
    public ApiResponse<StrategyEventView> cancel(@PathVariable String id, HttpServletRequest http) {
        productControl(service.event(id).instanceId());
        return ApiResponse.success(service.cancel(id), RequestIdHolder.getRequestId(http));
    }

    /** Retry keeps logical identity and creates a fresh durable attempt when claimed. */
    @PostMapping("/events/{id}/retry")
    public ApiResponse<StrategyEventView> retry(@PathVariable String id, HttpServletRequest http) {
        productControl(service.event(id).instanceId());
        return ApiResponse.success(service.retry(id), RequestIdHolder.getRequestId(http));
    }

    /** Saved control status is queryable without reading any market/environment data. */
    @GetMapping("/events/{id}")
    public ApiResponse<StrategyEventView> event(@PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.event(id), RequestIdHolder.getRequestId(http));
    }

    /** Product controls cannot take ownership of a historical task's clock or cancellation protocol. */
    private void productControl(String instanceId) {
        if ("HISTORICAL_BACKTEST".equals(service.instance(instanceId).environment())) {
            throw new BusinessException(40001, "历史实例仅由受信任务创建和控制");
        }
    }

    /** Exact external fields prevent silent parameter/state injection. */
    private void keys(JsonNode request, Set<String> expected) {
        if (!request.isObject() || !StrategyDeclarationRules.keys(request).equals(expected)) {
            throw invalid();
        }
    }

    /** Returns the existing business validation envelope. */
    private BusinessException invalid() {
        return new BusinessException(40001, "运行控制请求字段或类型非法");
    }
}
