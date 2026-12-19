package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.PortfolioBuildRequest;
import com.exchange.platform.research.api.response.PortfolioBuildConfirmationView;
import com.exchange.platform.research.api.response.PortfolioBuildPreviewView;
import com.exchange.platform.research.service.PortfolioBuildService;

/** 研究组合手工构建入口，确认只引用已保存预览，不接收客户端目标。 */
@RestController
@RequestMapping("/api/v1/research/portfolios/{id}/build-previews")
public class PortfolioBuildController {
    private final PortfolioBuildService service;

    /** 注入独立业务编排接口。 */
    public PortfolioBuildController(PortfolioBuildService service) {
        this.service = service;
    }

    /** 真实取数/计算并保存预览，不更新当前目标。 */
    @PostMapping
    public ApiResponse<PortfolioBuildPreviewView> preview(@PathVariable long id,
            @Valid @RequestBody PortfolioBuildRequest body, HttpServletRequest request) {
        return ApiResponse.success(service.preview(id, body), RequestIdHolder.getRequestId(request));
    }

    /** 返回原预览证据，停用后仍可回看。 */
    @GetMapping("/{previewId}")
    public ApiResponse<PortfolioBuildPreviewView> get(@PathVariable long id, @PathVariable String previewId,
            HttpServletRequest request) {
        return ApiResponse.success(service.getPreview(id, previewId), RequestIdHolder.getRequestId(request));
    }

    /** 显式确认无请求体；服务端自行复核成功状态、有效期和全部业务世代。 */
    @PostMapping("/{previewId}/confirm")
    public ApiResponse<PortfolioBuildConfirmationView> confirm(@PathVariable long id,
            @PathVariable String previewId, HttpServletRequest request) {
        return ApiResponse.success(service.confirm(id, previewId), RequestIdHolder.getRequestId(request));
    }
}
