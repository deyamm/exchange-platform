package com.exchange.platform.research.controller;

import java.util.List;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.PortfolioCopyRequest;
import com.exchange.platform.research.api.request.PortfolioSaveRequest;
import com.exchange.platform.research.api.request.PortfolioVersionRequest;
import com.exchange.platform.research.api.response.PortfolioAssetCapabilityView;
import com.exchange.platform.research.api.response.PortfolioView;
import com.exchange.platform.research.service.PortfolioService;

/** G1主档HTTP入口；参数绑定以外的业务判断由Service统一执行。 */
@Validated
@RestController
@RequestMapping("/api/v1/research/portfolios")
public class PortfolioController {
    private final PortfolioService service;

    /** 注入业务接口，不直接访问持久化。 */
    public PortfolioController(PortfolioService service) {
        this.service = service;
    }

    /** 供前端展示实际组合能力。 */
    @GetMapping("/capabilities")
    public ApiResponse<List<PortfolioAssetCapabilityView>> capabilities(HttpServletRequest http) {
        return ApiResponse.success(service.capabilities(), RequestIdHolder.getRequestId(http));
    }

    /** 标准有界分页，不生成账户派生或策略来源占位数据。 */
    @GetMapping
    public ApiResponse<PageResult<PortfolioView>> page(
            @RequestParam(required = false) @Size(max = 100) String keyword,
            @RequestParam(required = false) String portfolioType,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) MarketAssetType assetType,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") @Min(1) int pageNo,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize, HttpServletRequest http) {
        return ApiResponse.success(service.page(keyword, portfolioType, source, assetType, status, pageNo, pageSize),
            RequestIdHolder.getRequestId(http));
    }

    /** 以稳定身份读取基础详情。 */
    @GetMapping("/{id}")
    public ApiResponse<PortfolioView> get(@PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.get(id), RequestIdHolder.getRequestId(http));
    }

    /** 创建新的独立自定义草稿。 */
    @PostMapping
    public ApiResponse<PortfolioView> create(@Valid @RequestBody PortfolioSaveRequest request, HttpServletRequest http) {
        return ApiResponse.success(service.create(request), RequestIdHolder.getRequestId(http));
    }

    /** 全量替换基础字段，空值语义见契约。 */
    @PutMapping("/{id}")
    public ApiResponse<PortfolioView> update(@PathVariable String id, @Valid @RequestBody PortfolioSaveRequest request,
            HttpServletRequest http) {
        return ApiResponse.success(service.update(id, request), RequestIdHolder.getRequestId(http));
    }

    /** 复制空主档为新身份。 */
    @PostMapping("/{id}/copy")
    public ApiResponse<PortfolioView> copy(@PathVariable String id, @Valid @RequestBody PortfolioCopyRequest request,
            HttpServletRequest http) {
        return ApiResponse.success(service.copy(id, request), RequestIdHolder.getRequestId(http));
    }

    /** 归档保留主档，生命周期校验在服务端执行。 */
    @PostMapping("/{id}/archive")
    public ApiResponse<PortfolioView> archive(@PathVariable String id, @Valid @RequestBody PortfolioVersionRequest request,
            HttpServletRequest http) {
        return ApiResponse.success(service.archive(id, request.version()), RequestIdHolder.getRequestId(http));
    }

    /** 仅删除未发布草稿。 */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id, @RequestParam @Min(1) long version, HttpServletRequest http) {
        service.delete(id, version);
        return ApiResponse.success(null, RequestIdHolder.getRequestId(http));
    }
}
