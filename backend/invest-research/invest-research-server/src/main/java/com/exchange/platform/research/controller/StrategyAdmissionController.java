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
import com.exchange.platform.research.service.StrategyAdmissionService;
import com.exchange.platform.research.service.StrategyCandidateService;
import com.exchange.platform.research.service.StrategyImplementationService;
import com.fasterxml.jackson.databind.JsonNode;

/** Capability-protected single-file endpoints; source is selected by the trusted HTTP route. */
@RestController
@RequestMapping("/api/v1/research/strategy-implementations")
public class StrategyAdmissionController {
    private final StrategyAdmissionService admissions;
    private final StrategyCandidateService candidates;
    private final StrategyImplementationService implementations;

    /** Controllers perform transport authorization/bounds; services own inspection and persistence. */
    public StrategyAdmissionController(StrategyAdmissionService admissions, StrategyCandidateService candidates,
            StrategyImplementationService implementations) {
        this.admissions = admissions;
        this.candidates = candidates;
        this.implementations = implementations;
    }

    /** The original single Python file is carried as bounded base64, never a local server path. */
    @PostMapping("/uploads")
    public ApiResponse<JsonNode> upload(HttpServletRequest http) throws java.io.IOException {
        return register(http, "UPLOAD");
    }

    /** Local development tools send bytes through the same gate; no module/path registration exists. */
    @PostMapping("/development-registrations")
    public ApiResponse<JsonNode> development(HttpServletRequest http) throws java.io.IOException {
        return register(http, "DEVELOPMENT");
    }

    /** Authorization precedes reading any candidate bytes; the service repeats protocol validation. */
    private ApiResponse<JsonNode> register(HttpServletRequest http, String source) throws java.io.IOException {
        candidates.authorize(http.getHeader("X-Strategy-Check-Key"));
        byte[] body = http.getInputStream().readNBytes(196609);
        if (body.length > 196608) {
            throw new BusinessException(40001, "单文件登记请求超限");
        }
        return ApiResponse.success(admissions.register(body, source), RequestIdHolder.getRequestId(http));
    }

    /** Local exact original read works with Python offline and cannot execute or repair source. */
    @GetMapping("/{code}/versions/{version}/content")
    public ResponseEntity<byte[]> content(@PathVariable String code, @PathVariable String version, HttpServletRequest http) {
        candidates.authorize(http.getHeader("X-Strategy-Check-Key"));
        String source = implementations.get(code, version).source();
        byte[] bytes = implementations.originalContent(code, version);
        String extension = "BUILTIN".equals(source) ? ".json" : ".py";
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header("Content-Disposition", "attachment; filename=\"" + code + "-" + version + extension + "\"")
            .header("X-Content-Type-Options", "nosniff").body(bytes);
    }
}
