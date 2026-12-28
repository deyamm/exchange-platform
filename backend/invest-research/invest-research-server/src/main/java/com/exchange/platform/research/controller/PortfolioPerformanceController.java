package com.exchange.platform.research.controller;

import java.time.LocalDate;
import javax.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.service.PortfolioPerformanceService;
import com.fasterxml.jackson.databind.JsonNode;

/** 独立组合原净值表现及贡献；不触发估值或配置写入。 */
@RestController
@RequestMapping("/api/v1/research/portfolios/{id}/performance")
public class PortfolioPerformanceController {
    private final PortfolioPerformanceService service;
    private final com.exchange.platform.research.service.PortfolioPerformanceReportService reports;

    /** 只绑定日期/原ID，事实只能由Java读取。 */
    public PortfolioPerformanceController(PortfolioPerformanceService service,
            com.exchange.platform.research.service.PortfolioPerformanceReportService reports) {
        this.service = service;
        this.reports = reports;
    }

    /** 可选末端原快照ID追溯旧修订，缺日保留明确诊断。 */
    @GetMapping
    public ApiResponse<JsonNode> analyze(@PathVariable String id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String endSnapshotId, HttpServletRequest request) {
        return ApiResponse.success(service.analyze(id, fromDate, toDate, endSnapshotId),
            RequestIdHolder.getRequestId(request));
    }
    /** 保存一次正式分析；请求不包含页面自造数值。 */
    @org.springframework.web.bind.annotation.PostMapping
    public ApiResponse<JsonNode> create(@PathVariable String id,
            @org.springframework.web.bind.annotation.RequestBody ReportRequest input, HttpServletRequest request) {
        return ApiResponse.success(reports.create(id, input.fromDate(), input.toDate(),
            input.endSnapshotId(), input.eventId()), RequestIdHolder.getRequestId(request));
    }

    /** 原结果回看无需依赖当前基准/行情/计算服务。 */
    @GetMapping("/results/{reportId}")
    public ApiResponse<JsonNode> get(@PathVariable String id, @PathVariable String reportId, HttpServletRequest request) {
        return ApiResponse.success(reports.get(id, reportId), RequestIdHolder.getRequestId(request));
    }

    /** 默认20条，最大100条，只列有界历史摘要。 */
    @GetMapping("/results")
    public ApiResponse<com.exchange.platform.common.core.page.PageResult<JsonNode>> page(@PathVariable String id,
            @RequestParam(defaultValue = "1") int pageNo, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest request) {
        return ApiResponse.success(reports.page(id, pageNo, pageSize), RequestIdHolder.getRequestId(request));
    }

    /** 本地业务条件及幂等身份；原值只能由服务取得。 */
    public record ReportRequest(LocalDate fromDate, LocalDate toDate, String endSnapshotId, String eventId) {
        /** 拒绝客户端提交原数值、物理查询或未知条件。 */
        @com.fasterxml.jackson.annotation.JsonAnySetter
        public void rejectUnknown(String field, JsonNode value) {
            throw new IllegalArgumentException("未知分析字段：" + field);
        }
    }

}
