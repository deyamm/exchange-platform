package com.exchange.platform.research.controller;

import com.exchange.platform.research.api.response.AccountPortfolioView;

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
import com.exchange.platform.research.api.request.PortfolioDraftRequest;
import com.exchange.platform.research.api.request.PortfolioEqualWeightRequest;
import com.exchange.platform.research.api.response.PortfolioDraftView;

/** 主档及草稿HTTP入口；参数绑定以外的业务判断由Service统一执行。 */
@Validated
@RestController
@RequestMapping("/api/v1/research/portfolios")
public class PortfolioController {
    private final PortfolioService service;

    /** 注入业务接口，不直接访问持久化。 */
    public PortfolioController(PortfolioService service) {
        this.service = service;
    }

    /** 拒绝未知主档字段或非法JSON类型，保持诊断有界且不回显请求内容。 */
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public org.springframework.http.ResponseEntity<ApiResponse<Void>> invalidJson(HttpServletRequest http) {
        return org.springframework.http.ResponseEntity.badRequest().body(ApiResponse.fail(40001,
            "组合请求字段或类型不合法，不接受未开放的覆盖字段", RequestIdHolder.getRequestId(http)));
    }

    /** 供前端展示实际组合能力。 */
    @GetMapping("/capabilities")
    public ApiResponse<List<PortfolioAssetCapabilityView>> capabilities(HttpServletRequest http) {
        return ApiResponse.success(service.capabilities(), RequestIdHolder.getRequestId(http));
    }

    /** 统一有界分页，独立主档及H日常账户各自保留原事实归属。 */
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

    /** H所属原资产投影，不触发交易、市场取数或日终/收益计算。 */
    @GetMapping("/{id}/account")
    public ApiResponse<AccountPortfolioView.Detail> account(
            @PathVariable String id, @RequestParam(defaultValue = "1") @Min(1) int pageNo,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize, HttpServletRequest http) {
        return ApiResponse.success(service.account(id, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** H-08按原日期汇总用户明确选择的DAILY账户；不包含P账户组合入口。 */
    @GetMapping("/accounts/summary")
    public ApiResponse<com.exchange.platform.research.api.response.DailyAccountSummaryView> summarizeAccounts(
            @RequestParam @Size(min = 1, max = 6499) String accountIds,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso =
                org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate tradeDate,
            HttpServletRequest http) {
        List<String> selected = java.util.Arrays.stream(accountIds.split(",", -1)).toList();
        if (selected.size() > 100 || selected.stream().anyMatch(id -> id.isBlank() || id.length() > 64)) {
            throw new com.exchange.platform.common.core.exception.BusinessException(40001, "所选账户身份不合法或超过100个");
        }
        return ApiResponse.success(service.summarizeAccounts(selected, tradeDate), RequestIdHolder.getRequestId(http));
    }

    /** Original fixed logic remains readable after strategy deactivation or artifact cleanup. */
    @GetMapping("/{id}/strategy")
    public ApiResponse<com.exchange.platform.research.api.response.PortfolioStrategyView> strategy(
            @PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.strategy(id), RequestIdHolder.getRequestId(http));
    }

    /** 创建新的独立组合主档。 */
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

    /** 读取真实草稿成员与派生现金；不混入生效配置。 */
    @GetMapping("/{id}/draft")
    public ApiResponse<PortfolioDraftView> draft(@PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.draft(id), RequestIdHolder.getRequestId(http));
    }

    /** 保存未发布草稿成员、顺序及权重。 */
    @PutMapping("/{id}/draft")
    public ApiResponse<PortfolioDraftView> saveDraft(@PathVariable String id,
            @Valid @RequestBody PortfolioDraftRequest request, HttpServletRequest http) {
        return ApiResponse.success(service.saveDraft(id, request), RequestIdHolder.getRequestId(http));
    }

    /** 只执行完整提交前校验，不产生发布或生效记录。 */
    @PostMapping("/{id}/draft/validate")
    public ApiResponse<PortfolioDraftView> validateDraft(@PathVariable String id,
            @Valid @RequestBody PortfolioVersionRequest request, HttpServletRequest http) {
        return ApiResponse.success(service.validateDraft(id, request.version()), RequestIdHolder.getRequestId(http));
    }

    /** 服务端执行稳定等权与尾差规则。 */
    @PostMapping("/{id}/draft/equal-weight")
    public ApiResponse<List<String>> equalWeightDraft(@PathVariable String id,
            @Valid @RequestBody PortfolioEqualWeightRequest request, HttpServletRequest http) {
        return ApiResponse.success(service.equalWeightDraft(id, request.version(), request.memberCount()), RequestIdHolder.getRequestId(http));
    }
}
