package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.service.StrategyCandidateService;
import com.fasterxml.jackson.databind.JsonNode;

/** Authorized personal-deployment checks; no G2 registration/upload-management workflow. */
@RestController
@RequestMapping("/api/v1/research/strategy-implementations")
public class StrategyCandidateController {
    private final StrategyCandidateService service;

    /** The service owns authorization policy, remote calls and observations. */
    public StrategyCandidateController(StrategyCandidateService service) {
        this.service = service;
    }

    /** Authenticate before reading a bounded body; do not log source or caller parameters. */
    @PostMapping("/candidate-checks")
    public ApiResponse<JsonNode> inspect(HttpServletRequest http) throws java.io.IOException {
        service.authorize(http.getHeader("X-Strategy-Check-Key"));
        byte[] body = http.getInputStream().readNBytes(196609);
        if (body.length > 196608) {
            throw new BusinessException(40001, "检查请求超限");
        }
        return ApiResponse.success(service.inspect(body), RequestIdHolder.getRequestId(http));
    }

    /** Original check metadata remains readable without the executor. */
    @GetMapping("/candidate-checks/{id}")
    public ApiResponse<JsonNode> original(@PathVariable String id, HttpServletRequest http) {
        service.authorize(http.getHeader("X-Strategy-Check-Key"));
        return ApiResponse.success(service.original(id), RequestIdHolder.getRequestId(http));
    }

    /** Server-owned local-development skeletons are not S-02 business templates. */
    @GetMapping("/development-resources/{kind}")
    public ResponseEntity<byte[]> download(@PathVariable String kind, HttpServletRequest http) {
        service.authorize(http.getHeader("X-Strategy-Check-Key"));
        byte[] content = service.developmentResource(kind);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/x-python"))
            .header("Content-Disposition", "attachment; filename=\"" + kind.toLowerCase(java.util.Locale.ROOT) + "_skeleton.py\"")
            .header("X-Strategy-Framework", "strategy-custom-v1").header("X-Strategy-SDK", "1.0.0").body(content);
    }
}
