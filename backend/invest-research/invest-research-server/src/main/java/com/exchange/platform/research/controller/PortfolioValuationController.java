package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.PortfolioValuationRequest;
import com.exchange.platform.research.api.response.PortfolioSnapshotView;
import com.exchange.platform.research.api.response.PortfolioValuationRunView;
import com.exchange.platform.research.api.response.PortfolioValuationStateView;
import com.exchange.platform.research.service.PortfolioValuationService;

/** 日级补算/显式修订入口与原结果查询，不接收自定义计算数据。 */
@RestController
@RequestMapping("/api/v1/research/portfolios/{id}/valuations")
public class PortfolioValuationController {
    private final PortfolioValuationService service;

    /** 控制器只依赖本域服务接口。 */
    public PortfolioValuationController(PortfolioValuationService service) {
        this.service = service;
    }

    /** 有界分页回看。 */
    @GetMapping
    public ApiResponse<PortfolioValuationStateView> state(@PathVariable String id,
            @RequestParam(defaultValue = "1") int pageNo, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest http) {
        return ApiResponse.success(service.state(id, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 稳定原快照身份查询，包括旧修订。 */
    @GetMapping("/{snapshotId}")
    public ApiResponse<PortfolioSnapshotView> get(@PathVariable String id, @PathVariable String snapshotId,
            HttpServletRequest http) {
        return ApiResponse.success(service.get(id, snapshotId), RequestIdHolder.getRequestId(http));
    }

    /** 重复补算不重复收益；显式修订须引用当前原快照和原因。 */
    @PostMapping
    public ApiResponse<PortfolioValuationRunView> calculate(@PathVariable String id,
            @Valid @RequestBody PortfolioValuationRequest request, HttpServletRequest http) {
        return ApiResponse.success(service.calculate(id, request), RequestIdHolder.getRequestId(http));
    }
}
