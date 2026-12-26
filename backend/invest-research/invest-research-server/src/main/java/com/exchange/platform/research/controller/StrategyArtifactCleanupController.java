package com.exchange.platform.research.controller;

import java.util.Set;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.service.StrategyArtifactCleanupService;
import com.exchange.platform.research.service.StrategyCandidateService;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.fasterxml.jackson.databind.JsonNode;

/** Destructive artifact operations share the existing explicit deployment capability; defaults stay closed. */
@RestController
@RequestMapping("/api/v1/research/strategy-implementations/{code}/versions/{version}")
public class StrategyArtifactCleanupController {
    private final StrategyArtifactCleanupService service;
    private final StrategyCandidateService authorization;

    public StrategyArtifactCleanupController(StrategyArtifactCleanupService service, StrategyCandidateService authorization) {
        this.service = service;
        this.authorization = authorization;
    }

    /** Authorization is checked on each preview, independently of any page state. */
    @PostMapping("/cleanup-previews")
    public ApiResponse<JsonNode> preview(@PathVariable String code, @PathVariable String version, HttpServletRequest http) {
        authorization.authorize(http.getHeader("X-Strategy-Check-Key"));
        return ApiResponse.success(service.preview(code, version), RequestIdHolder.getRequestId(http));
    }

    /** A literal confirmation and the exact server preview token are mandatory. */
    @PostMapping("/cleanup-confirmations")
    public ApiResponse<JsonNode> confirm(@PathVariable String code, @PathVariable String version,
            @RequestBody JsonNode body, HttpServletRequest http) {
        authorization.authorize(http.getHeader("X-Strategy-Check-Key"));
        if (!body.isObject() || !StrategyDeclarationRules.keys(body).equals(Set.of("previewId", "confirmed"))
                || !body.path("previewId").isTextual() || !body.path("confirmed").isBoolean()
                || !body.path("confirmed").booleanValue()) {
            throw new BusinessException(40001, "清理必须明确确认原影响预览");
        }
        return ApiResponse.success(service.confirm(code, version, body.path("previewId").asText()), RequestIdHolder.getRequestId(http));
    }
}
