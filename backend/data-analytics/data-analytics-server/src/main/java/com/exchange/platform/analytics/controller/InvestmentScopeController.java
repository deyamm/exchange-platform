package com.exchange.platform.analytics.controller;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.analytics.api.request.InvestmentScopeRequest;
import com.exchange.platform.analytics.api.response.InvestmentScopeView;
import com.exchange.platform.analytics.service.InvestmentScopeService;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;

/** 投资当前候选范围的受控只读HTTP入口。 */
@RestController
@RequestMapping("/api/v1/analytics/investment-scopes")
public class InvestmentScopeController {
    private final InvestmentScopeService service;

    /** 注入严格解析接口，控制器不访问来源数据库。 */
    public InvestmentScopeController(InvestmentScopeService service) {
        this.service = service;
    }

    /** 参数校验后返回完整去重成员及来源。 */
    @PostMapping("/resolve")
    public ApiResponse<InvestmentScopeView> resolve(
            @Valid @RequestBody InvestmentScopeRequest body, HttpServletRequest request) {
        return ApiResponse.success(service.resolve(body), RequestIdHolder.getRequestId(request));
    }
    /** 仅为本新增接口将畸形或未知配置字段转为400，保持旧控制器错误行为。 */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public org.springframework.http.ResponseEntity<ApiResponse<Void>> invalidRequest(HttpServletRequest request) {
        return org.springframework.http.ResponseEntity.badRequest().body(
                ApiResponse.fail(4001, "请求格式错误或包含不支持的范围字段", RequestIdHolder.getRequestId(request)));
    }

}
