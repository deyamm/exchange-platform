package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.PortfolioSaveRequest;
import com.exchange.platform.research.api.request.PortfolioStatusRequest;
import com.exchange.platform.research.api.response.PortfolioView;
import com.exchange.platform.research.service.PortfolioService;

/**
 * 研究组合主档 HTTP 入口，负责参数绑定、校验和统一响应。
 */
@RestController
@RequestMapping("/api/v1/research/portfolios")
public class PortfolioController {

    private final PortfolioService service;

    /**
     * 通过业务接口注入主档服务。
     */
    public PortfolioController(PortfolioService service) {
        this.service = service;
    }

    /**
     * 按可选业务条件分页查询组合主档。
     */
    @GetMapping
    public ApiResponse<PageResult<PortfolioView>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest request) {
        return ApiResponse.success(
                service.list(keyword, category, status, pageNo, pageSize),
                RequestIdHolder.getRequestId(request));
    }

    /**
     * 查询指定稳定主键的主档详情。
     */
    @GetMapping("/{id}")
    public ApiResponse<PortfolioView> get(@PathVariable long id, HttpServletRequest request) {
        return ApiResponse.success(service.get(id), RequestIdHolder.getRequestId(request));
    }

    /**
     * 校验请求字段后创建研究组合。
     */
    @PostMapping
    public ApiResponse<PortfolioView> create(
            @Valid @RequestBody PortfolioSaveRequest body,
            HttpServletRequest request) {
        return ApiResponse.success(service.create(body), RequestIdHolder.getRequestId(request));
    }

    /**
     * 使用读取时的 revision 完整更新主档。
     */
    @PutMapping("/{id}")
    public ApiResponse<PortfolioView> update(
            @PathVariable long id,
            @Valid @RequestBody PortfolioSaveRequest body,
            HttpServletRequest request) {
        return ApiResponse.success(service.update(id, body), RequestIdHolder.getRequestId(request));
    }

    /**
     * 使用读取时的 revision 启停组合，保留主档记录。
     */
    @PutMapping("/{id}/status")
    public ApiResponse<PortfolioView> status(
            @PathVariable long id,
            @Valid @RequestBody PortfolioStatusRequest body,
            HttpServletRequest request) {
        return ApiResponse.success(service.changeStatus(id, body), RequestIdHolder.getRequestId(request));
    }
}
