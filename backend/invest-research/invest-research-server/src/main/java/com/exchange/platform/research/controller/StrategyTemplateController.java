package com.exchange.platform.research.controller;

import java.util.List;
import java.util.Set;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.StrategyTemplateRegisterRequest;
import com.exchange.platform.research.api.response.StrategyTemplateView;
import com.exchange.platform.research.service.StrategyTemplateService;
import com.fasterxml.jackson.databind.JsonNode;

/** S-02固定内置模板目录；不接受客户端定义、来源或实现引用。 */
@RestController
@RequestMapping("/api/v1/research/strategy-templates")
public class StrategyTemplateController {
    private final StrategyTemplateService service;

    /** 控制器只适配HTTP，版本及事务规则属于服务。 */
    public StrategyTemplateController(StrategyTemplateService service) {
        this.service = service;
    }

    /** 目录候选不等于已登记可引用模板。 */
    @GetMapping("/builtins")
    public ApiResponse<List<StrategyTemplateRegisterRequest>> builtins(HttpServletRequest request) {
        return ApiResponse.success(service.builtins(), RequestIdHolder.getRequestId(request));
    }

    /** 仅按服务端目录中的精确身份登记，不让调用方提交定义。 */
    @PostMapping
    public ApiResponse<StrategyTemplateView> register(@RequestBody JsonNode request, HttpServletRequest http) {
        if (request == null || !request.isObject()
                || !Set.of("templateCode", "version").equals(fields(request))
                || !request.path("templateCode").isTextual() || !request.path("version").isTextual()) {
            throw new BusinessException(40001, "登记只接受templateCode和version字符串");
        }
        return ApiResponse.success(service.register(new StrategyTemplateRegisterRequest(
            request.path("templateCode").asText(), request.path("version").asText())), RequestIdHolder.getRequestId(http));
    }

    /** 所有筛选与分页上限由服务复核。 */
    @GetMapping
    public ApiResponse<PageResult<StrategyTemplateView>> page(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String kind, @RequestParam(required = false) String stage,
            @RequestParam(required = false) String source, @RequestParam(required = false) String capability,
            @RequestParam(defaultValue = "1") int pageNo, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest http) {
        return ApiResponse.success(service.page(keyword, kind, stage, source, capability, pageNo, pageSize),
            RequestIdHolder.getRequestId(http));
    }

    /** 原读不调用远程检查。 */
    @GetMapping("/{code}/versions/{version}")
    public ApiResponse<StrategyTemplateView> get(@PathVariable String code, @PathVariable String version, HttpServletRequest http) {
        return ApiResponse.success(service.get(code, version), RequestIdHolder.getRequestId(http));
    }

    /** 显式追加固定实现诊断，不改变模板内容。 */
    @PostMapping("/{code}/versions/{version}/checks")
    public ApiResponse<StrategyTemplateView> check(@PathVariable String code, @PathVariable String version, HttpServletRequest http) {
        return ApiResponse.success(service.check(code, version), RequestIdHolder.getRequestId(http));
    }

    /** 外部JSON拒绝未知字段及类型宽松转换。 */
    private static Set<String> fields(JsonNode node) {
        java.util.Set<String> result = new java.util.HashSet<>();
        node.fieldNames().forEachRemaining(result::add);
        return result;
    }
}
