package com.exchange.platform.research.controller;

import java.util.Set;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.response.StrategyInstanceView;
import com.exchange.platform.research.service.PortfolioStrategyService;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.fasterxml.jackson.databind.JsonNode;

/** P control accepts schedule/revision only; investment state and adoption stay server-owned. */
@RestController
@RequestMapping("/api/v1/research/portfolios/{id}/strategy-runtime")
public class PortfolioStrategyController {
    private final PortfolioStrategyService service;

    /** Delegate every operation and original scope check to P's service boundary. */
    public PortfolioStrategyController(PortfolioStrategyService service) {
        this.service = service;
    }

    /** Original binding remains queryable without market/Runner readiness. */
    @GetMapping
    public ApiResponse<StrategyInstanceView> instance(@PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.instance(id), RequestIdHolder.getRequestId(http));
    }

    /** The original fixed version, object and attempt are supplied by P, never by this request. */
    @PostMapping
    public ApiResponse<StrategyInstanceView> create(@PathVariable String id, @RequestBody JsonNode request,
            HttpServletRequest http) {
        keys(request, Set.of("arrangement"));
        return ApiResponse.success(service.create(id, request.path("arrangement")), RequestIdHolder.getRequestId(http));
    }

    /** Pause/resume the same instance; a stale browser cannot control a newer revision. */
    @PostMapping("/status")
    public ApiResponse<StrategyInstanceView> control(@PathVariable String id, @RequestBody JsonNode request,
            HttpServletRequest http) {
        keys(request, Set.of("running", "expectedRevision"));
        if (!request.path("running").isBoolean() || !request.path("expectedRevision").isIntegralNumber()
                || !request.path("expectedRevision").canConvertToLong() || request.path("expectedRevision").asLong() < 0) {
            throw new BusinessException(40001, "运行状态或修订非法");
        }
        return ApiResponse.success(service.control(id, request.path("expectedRevision").asLong(),
            request.path("running").asBoolean()), RequestIdHolder.getRequestId(http));
    }

    /** Read-only bounded original adoption/configuration/feedback history. */
    @GetMapping("/adoptions")
    public ApiResponse<JsonNode> history(@PathVariable String id, @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize, HttpServletRequest http) {
        return ApiResponse.success(service.history(id, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** Offline original state/evidence read, never a request to prepare current state. */
    @GetMapping("/states/{stateId}")
    public ApiResponse<JsonNode> state(@PathVariable String id, @PathVariable String stateId, HttpServletRequest http) {
        return ApiResponse.success(service.state(id, stateId), RequestIdHolder.getRequestId(http));
    }

    /** Exact fields prevent state, time, version or scope injection through product requests. */
    private void keys(JsonNode request, Set<String> expected) {
        if (request == null || !request.isObject() || !StrategyDeclarationRules.keys(request).equals(expected)) {
            throw new BusinessException(40001, "P运行请求字段非法，不接受投资状态或时钟覆盖");
        }
    }
}
