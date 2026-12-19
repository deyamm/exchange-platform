package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.AssetAllocationRequest;
import com.exchange.platform.research.api.response.AssetAllocationView;
import com.exchange.platform.research.service.AssetAllocationService;

/** 研究组合当前资产配置接口，沿用research统一前缀和响应。 */
@RestController
@RequestMapping("/api/v1/research/portfolios/{id}/asset-allocation")
public class AssetAllocationController {
    private final AssetAllocationService service;

    /** 注入资产配置业务接口。 */
    public AssetAllocationController(AssetAllocationService service) {
        this.service = service;
    }

    /** 返回保存时的配置和范围，没有配置时为null。 */
    @GetMapping
    public ApiResponse<AssetAllocationView> get(@PathVariable long id, HttpServletRequest request) {
        return ApiResponse.success(service.get(id), RequestIdHolder.getRequestId(request));
    }

    /** 重新读取和校验范围，不保存。 */
    @PostMapping("/validate")
    public ApiResponse<AssetAllocationView> validate(@PathVariable long id,
            @Valid @RequestBody AssetAllocationRequest body, HttpServletRequest request) {
        return ApiResponse.success(service.validate(id, body), RequestIdHolder.getRequestId(request));
    }

    /** 使用配置revision保存，首次保存传0，随后使用读取到的revision。 */
    @PutMapping
    public ApiResponse<AssetAllocationView> save(@PathVariable long id,
            @Valid @RequestBody AssetAllocationRequest body, HttpServletRequest request) {
        return ApiResponse.success(service.save(id, body), RequestIdHolder.getRequestId(request));
    }
}
