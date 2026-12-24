package com.exchange.platform.research.controller;

import java.util.Set;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.service.StrategyVersionService;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.fasterxml.jackson.databind.JsonNode;

/** Immutable versions have distinct publish, read, check and draft-creation actions. */
@RestController
@RequestMapping("/api/v1/research/strategies/{id}/versions")
public class StrategyVersionController {
    private final StrategyVersionService service;
    /** Injects S-owned lifecycle rules. */
    public StrategyVersionController(StrategyVersionService service) { this.service = service; }

    /** Publishes the persisted revision, never unsaved browser input. */
    @PostMapping
    public ApiResponse<?> publish(@PathVariable String id, @RequestBody JsonNode body, HttpServletRequest request) {
        fields(body, Set.of("version", "expectedRevision"));
        text(body, "version");
        return ok(service.publish(id, body.path("version").asText(), revision(body)), request);
    }

    /** Bounded original history listing. */
    @GetMapping
    public ApiResponse<?> list(@PathVariable String id, @RequestParam(defaultValue="1") int pageNo,
            @RequestParam(defaultValue="20") int pageSize, HttpServletRequest request) {
        return ok(service.list(id, pageNo, pageSize), request);
    }

    /** Comparison uses only the two stored originals. */
    @GetMapping("/compare")
    public ApiResponse<?> compare(@PathVariable String id, @RequestParam String left, @RequestParam String right, HttpServletRequest request) {
        return ok(service.compare(id, left, right), request);
    }

    /** Original read has no external dependency. */
    @GetMapping("/{version}")
    public ApiResponse<?> get(@PathVariable String id, @PathVariable String version, HttpServletRequest request) {
        return ok(service.get(id, version), request);
    }

    /** Explicit fresh observation leaves all version bytes unchanged. */
    @PostMapping("/{version}/check")
    public ApiResponse<?> check(@PathVariable String id, @PathVariable String version,
            @RequestParam(required=false) String environment, @RequestParam(required=false) String asOf, HttpServletRequest request) {
        return ok(service.check(id, version, environment, asOf), request);
    }

    /** Requires the current draft revision before replacing it with historical raw values. */
    @PostMapping("/{version}/draft")
    public ApiResponse<?> restore(@PathVariable String id, @PathVariable String version, @RequestBody JsonNode body, HttpServletRequest request) {
        fields(body, Set.of("expectedRevision"));
        return ok(service.restore(id, version, revision(body)), request);
    }

    /** A historical copy starts a new identity without inheriting history or runtime facts. */
    @PostMapping("/{version}/copies")
    public ApiResponse<?> copy(@PathVariable String id, @PathVariable String version, @RequestBody JsonNode body, HttpServletRequest request) {
        fields(body, Set.of("code", "name")); text(body, "code"); text(body, "name");
        return ok(service.copy(id, version, body.path("code").asText(), body.path("name").asText()), request);
    }

    private void fields(JsonNode body, Set<String> expected) {
        if (!body.isObject() || !StrategyDeclarationRules.keys(body).equals(expected)) {
            throw new BusinessException(40001, "版本请求存在缺失或未知字段");
        }
    }
    private void text(JsonNode body, String key) {
        if (!body.path(key).isTextual()) { throw new BusinessException(40001, "版本请求字段须为文本"); }
    }
    private long revision(JsonNode body) {
        JsonNode value = body.path("expectedRevision");
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.asLong() < 0) {
            throw new BusinessException(40001, "必须提供合法草稿修订");
        }
        return value.asLong();
    }
    private ApiResponse<?> ok(Object result, HttpServletRequest request) {
        return ApiResponse.success(result, RequestIdHolder.getRequestId(request));
    }
}
