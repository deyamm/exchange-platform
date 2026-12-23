package com.exchange.platform.research.controller;

import java.util.List;
import java.util.Set;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.StrategyImplementationRegisterRequest;
import com.exchange.platform.research.api.response.StrategyImplementationView;
import com.exchange.platform.research.service.StrategyImplementationService;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.fasterxml.jackson.databind.JsonNode;

/** 最小受信登记及原版本目录；不提供路径、上传、执行或清理入口。 */
@RestController
@RequestMapping("/api/v1/research/strategy-implementations")
public class StrategyImplementationController {
    private final StrategyImplementationService service;

    /** 控制器只负责严格外部协议，事务由S服务拥有。 */
    public StrategyImplementationController(StrategyImplementationService service) {
        this.service = service;
    }

    /** 页面从服务端受信目录选择版本，不能自行指定来源。 */
    @GetMapping("/builtins")
    public ApiResponse<List<StrategyImplementationRegisterRequest>> builtins(HttpServletRequest http) {
        return ApiResponse.success(service.builtins(), RequestIdHolder.getRequestId(http));
    }

    /** 只允许两个字符串字段，避免ObjectMapper全局宽松转换扩大信任边界。 */
    @PostMapping
    public ApiResponse<StrategyImplementationView> register(@RequestBody JsonNode request, HttpServletRequest http) {
        if (!request.isObject() || !StrategyDeclarationRules.keys(request).equals(Set.of("implementationCode", "version"))
                || !request.path("implementationCode").isTextual() || !request.path("version").isTextual()) {
            throw new BusinessException(40001, "登记只接受implementationCode和version字符串");
        }
        return ApiResponse.success(service.register(new StrategyImplementationRegisterRequest(
            request.path("implementationCode").asText(), request.path("version").asText())), RequestIdHolder.getRequestId(http));
    }

    /** 标准有界分页，筛选字段全部由服务端白名单检查。 */
    @GetMapping
    public ApiResponse<PageResult<StrategyImplementationView>> page(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) String kind, @RequestParam(required = false) String stage,
            @RequestParam(required = false) String source, @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize, HttpServletRequest http) {
        return ApiResponse.success(service.page(keyword, kind, stage, source, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 历史原读不依赖Python或当前部署目录。 */
    @GetMapping("/{code}/versions/{version}")
    public ApiResponse<StrategyImplementationView> get(@PathVariable String code, @PathVariable String version, HttpServletRequest http) {
        return ApiResponse.success(service.get(code, version), RequestIdHolder.getRequestId(http));
    }

    /** 显式重新检查，不自动变更版本、补齐制品或启动运行。 */
    @PostMapping("/{code}/versions/{version}/checks")
    public ApiResponse<StrategyImplementationView> check(@PathVariable String code, @PathVariable String version, HttpServletRequest http) {
        return ApiResponse.success(service.check(code, version), RequestIdHolder.getRequestId(http));
    }
}
