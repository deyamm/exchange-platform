package com.exchange.platform.analytics.controller;

import java.util.List;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.exchange.platform.analytics.api.request.MetricQueryRequest;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.analytics.service.MetricValueQueryService;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** 统一指标取数入口，不包含筛选、排行或提醒等业务计算。 */
@Tag(name = "分析MetricValue")
@RestController
@RequestMapping("/api/v1/analytics/metric-values")
public class MetricValueController {

    private static final Logger log = LoggerFactory.getLogger(MetricValueController.class);
    private final MetricValueQueryService metricValueQueryService;

    public MetricValueController(MetricValueQueryService metricValueQueryService) {
        this.metricValueQueryService = metricValueQueryService;
    }

    /** 返回指标可用的时间编辑能力，物理取数绑定由服务端保管。 */
    @org.springframework.web.bind.annotation.GetMapping("/{metricCode}/capabilities")
    public ApiResponse<java.util.Map<String, Object>> capabilities(
            @org.springframework.web.bind.annotation.PathVariable String metricCode, HttpServletRequest request) {
        return ApiResponse.success(metricValueQueryService.temporalCapabilities(metricCode),
                RequestIdHolder.getRequestId(request));
    }

    @Operation(summary = "批量查询统一指标值", description = "按指标配置和 Dataset 分组读取截至时间内的最新有效值")
    @PostMapping("/query")
    public ApiResponse<List<MetricValueView>> query(@Valid @RequestBody MetricQueryRequest body,
            HttpServletRequest request) {
        log.info("[Controller] Querying metric values with request: {}", body);
        String requestId = RequestIdHolder.getRequestId(request);
        return ApiResponse.success(metricValueQueryService.queryMetricValues(body), requestId);
    }
}
