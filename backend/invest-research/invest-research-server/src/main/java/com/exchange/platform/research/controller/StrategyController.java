package com.exchange.platform.research.controller;

import java.util.Set;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.fasterxml.jackson.databind.JsonNode;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.StrategySaveRequest;
import com.exchange.platform.research.api.response.StrategyView;
import com.exchange.platform.research.service.StrategyIdentityService;

/** S-01 identity and S-03 draft endpoints; no release or runtime endpoint is exposed. */
@RestController
@RequestMapping("/api/v1/research/strategies")
public class StrategyController {
    private final StrategyIdentityService service;

    /** Delegates state and revision rules to the strategy service. */
    public StrategyController(StrategyIdentityService service) {
        this.service = service;
    }

    /** Creates an identity with a raw template-driven draft. */
    @PostMapping
    public ApiResponse<StrategyView> create(@RequestBody JsonNode request, HttpServletRequest http) {
        return ApiResponse.success(service.create(saveRequest(request, false)), RequestIdHolder.getRequestId(http));
    }

    /** Lists a bounded identity catalog. */
    @GetMapping
    public ApiResponse<PageResult<StrategyView>> list(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status, @RequestParam(required = false) String mode,
            @RequestParam(required = false) String styleTag, @RequestParam(required = false) String methodTag,
            @RequestParam(required = false) String templateCode, @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize, HttpServletRequest http) {
        return ApiResponse.success(service.list(keyword, status, mode, styleTag, methodTag, templateCode, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** Returns the stored original draft and revision. */
    @GetMapping("/{id}")
    public ApiResponse<StrategyView> get(@PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.get(id), RequestIdHolder.getRequestId(http));
    }

    /** Updates editable identity and draft using the caller's expected revision. */
    @PutMapping("/{id}")
    public ApiResponse<StrategyView> update(@PathVariable String id, @RequestBody JsonNode request,
            HttpServletRequest http) {
        return ApiResponse.success(service.update(id, saveRequest(request, true)), RequestIdHolder.getRequestId(http));
    }

    /** Copies an identity and its draft to a new stable code. */
    @PostMapping("/{id}/copies")
    public ApiResponse<StrategyView> copy(@PathVariable String id, @RequestBody JsonNode request, HttpServletRequest http) {
        if (!request.isObject() || !StrategyDeclarationRules.keys(request).equals(Set.of("code", "name"))
                || !request.path("code").isTextual() || !request.path("name").isTextual()) {
            throw new BusinessException(40001, "复制仅接受新编码和名称");
        }
        return ApiResponse.success(service.copy(id, request.path("code").asText(), request.path("name").asText()),
            RequestIdHolder.getRequestId(http));
    }

    /** Changes active status while retaining draft content. */
    @PostMapping("/{id}/status")
    public ApiResponse<StrategyView> status(@PathVariable String id, @RequestBody JsonNode request,
            HttpServletRequest http) {
        if (!request.isObject() || !StrategyDeclarationRules.keys(request).equals(Set.of("active"))
                || !request.path("active").isBoolean()) {
            throw new BusinessException(40001, "启停必须提供显式active布尔值");
        }
        return ApiResponse.success(service.setActive(id, request.path("active").asBoolean()), RequestIdHolder.getRequestId(http));
    }

    /** Strict external JSON prevents coercion and client-supplied owner/definition/implementation fields. */
    private static StrategySaveRequest saveRequest(JsonNode node, boolean update) {
        Set<String> allowed = Set.of("code", "name", "description", "styleTags", "methodTags", "draft", "expectedRevision");
        if (!node.isObject() || !allowed.containsAll(StrategyDeclarationRules.keys(node))
                || !node.path("code").isTextual() || !node.path("name").isTextual()
                || node.has("description") && !node.path("description").isTextual()
                || !node.path("styleTags").isArray() || node.has("methodTags") && !node.path("methodTags").isArray()
                || !node.path("draft").isObject() || node.has("expectedRevision")
                    && (!node.path("expectedRevision").isIntegralNumber() || !node.path("expectedRevision").canConvertToLong()
                        || node.path("expectedRevision").asLong() < 0)
                || update && !node.has("expectedRevision")) {
            throw new BusinessException(40001, "策略身份或草稿请求字段/类型不合法");
        }
        return new StrategySaveRequest(node.path("code").asText(), node.path("name").asText(),
            node.path("description").asText(""), node.path("styleTags"), node.get("methodTags"), node.path("draft"),
            node.has("expectedRevision") ? node.path("expectedRevision").asLong() : null);
    }
}
