package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.AccountAnalysisRequest;
import com.exchange.platform.research.service.AccountPortfolioAnalysisService;
import com.fasterxml.jackson.databind.JsonNode;

/** ACCOUNT分析显式消费已有H收益，GET只回看P原件。 */
@RestController
@RequestMapping("/api/v1/research/portfolios/{id}/account-analysis")
public class AccountPortfolioAnalysisController {
    private final AccountPortfolioAnalysisService service;

    /** 注入P所属分析编排，不直接访问H账。 */
    public AccountPortfolioAnalysisController(AccountPortfolioAnalysisService service) {
        this.service = service;
    }

    /** 显式请求保存所选原收益的账户分析。 */
    @PostMapping
    public ApiResponse<JsonNode> create(@PathVariable String id, @RequestBody AccountAnalysisRequest input,
            HttpServletRequest http) {
        return ApiResponse.success(service.create(id, input.returnId(), input.eventId()),
                RequestIdHolder.getRequestId(http));
    }

    /** 原件按ID回看不重新计算。 */
    @GetMapping("/results/{reportId}")
    public ApiResponse<JsonNode> get(@PathVariable String id, @PathVariable String reportId,
            HttpServletRequest http) {
        return ApiResponse.success(service.get(id, reportId), RequestIdHolder.getRequestId(http));
    }

    /** 有界读取当前账户的原件摘要。 */
    @GetMapping("/results")
    public ApiResponse<PageResult<JsonNode>> page(@PathVariable String id,
            @RequestParam(defaultValue = "1") int pageNo, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest http) {
        return ApiResponse.success(service.page(id, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 严格字段校验的解析失败按400返回，范围仅此新入口。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> invalidJson(HttpServletRequest http) {
        return ResponseEntity.badRequest().body(ApiResponse.fail(40001,
                "账户分析只接受原收益ID和事件ID", RequestIdHolder.getRequestId(http)));
    }
}
