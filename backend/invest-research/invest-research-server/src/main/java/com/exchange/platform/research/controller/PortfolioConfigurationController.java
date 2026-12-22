package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.PortfolioVersionRequest;
import com.exchange.platform.research.api.response.PortfolioConfigurationStateView;
import com.exchange.platform.research.service.PortfolioConfigurationService;

/** 组合完整配置提交及原历史读取；客户端只能提供版本和配置身份。 */
@RestController
@RequestMapping("/api/v1/research/portfolios/{id}/configurations")
public class PortfolioConfigurationController {
    private final PortfolioConfigurationService service;

    public PortfolioConfigurationController(PortfolioConfigurationService service) { this.service = service; }

    /** 返回真实生效、待生效及有界历史页。 */
    @GetMapping
    public ApiResponse<PortfolioConfigurationStateView> state(@PathVariable String id,
            @RequestParam(defaultValue = "1") int pageNo, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest http) {
        return ApiResponse.success(service.state(id, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 首次发布与后续完整调仓共用同一入口；不能回填时间。 */
    @PostMapping
    public ApiResponse<PortfolioConfigurationStateView> submit(@PathVariable String id,
            @Valid @RequestBody PortfolioVersionRequest request, HttpServletRequest http) {
        return ApiResponse.success(service.submit(id, request.version()), RequestIdHolder.getRequestId(http));
    }

    /** 配置切换前显式撤销；已生效请求由事务服务拒绝。 */
    @PostMapping("/{configurationId}/cancel")
    public ApiResponse<PortfolioConfigurationStateView> cancel(@PathVariable String id,
            @PathVariable String configurationId, @Valid @RequestBody PortfolioVersionRequest request,
            HttpServletRequest http) {
        return ApiResponse.success(service.cancel(id, configurationId, request.version()), RequestIdHolder.getRequestId(http));
    }
}
