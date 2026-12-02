package com.exchange.platform.analytics.controller;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.api.response.*;
import com.exchange.platform.analytics.service.AlertRuleService;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "提醒规则")
@RestController
@RequestMapping("/api/v1/analytics/alert-rules")
public class AlertRuleController {
    private final AlertRuleService service;
    public AlertRuleController(AlertRuleService service) { this.service = service; }

    @GetMapping
    public ApiResponse<PageResult<AlertRuleView>> getAlertRuleList(@ModelAttribute AlertRuleQueryRequest query, HttpServletRequest request) {
        return ApiResponse.success(service.getAlertRuleList(query), RequestIdHolder.getRequestId(request));
    }
    @GetMapping("/{ruleCode}")
    public ApiResponse<AlertRuleView> getAlertRule(@PathVariable String ruleCode, HttpServletRequest request) {
        return ApiResponse.success(service.getAlertRule(ruleCode), RequestIdHolder.getRequestId(request));
    }
    @PostMapping
    public ApiResponse<AlertRuleView> saveOrUpdateAlertRule(@Valid @RequestBody AlertRuleSaveRequest body, HttpServletRequest request) {
        return ApiResponse.success(service.saveOrUpdateAlertRule(body), RequestIdHolder.getRequestId(request));
    }
    @PostMapping("/{ruleCode}/status")
    public ApiResponse<AlertRuleView> updateAlertRuleStatus(@PathVariable String ruleCode,
            @RequestBody java.util.Map<String, CommonStatus> body, HttpServletRequest request) {
        return ApiResponse.success(service.updateAlertRuleStatus(ruleCode, body.get("status")), RequestIdHolder.getRequestId(request));
    }
    @DeleteMapping("/{ruleCode}")
    public ApiResponse<Void> deleteAlertRule(@PathVariable String ruleCode, HttpServletRequest request) {
        service.deleteAlertRule(ruleCode);
        return ApiResponse.success(null, RequestIdHolder.getRequestId(request));
    }
    @GetMapping("/{ruleCode}/targets")
    public ApiResponse<PageResult<AlertRuleTargetView>> getTargets(@PathVariable String ruleCode,
            @RequestParam(defaultValue = "1") Integer pageNo, @RequestParam(defaultValue = "20") Integer pageSize, HttpServletRequest request) {
        return ApiResponse.success(service.getTargets(ruleCode, pageNo, pageSize), RequestIdHolder.getRequestId(request));
    }
    @PostMapping("/{ruleCode}/targets")
    public ApiResponse<AlertRuleTargetView> addTarget(@PathVariable String ruleCode,
            @Valid @RequestBody AlertRuleTargetSaveRequest body, HttpServletRequest request) {
        return ApiResponse.success(service.addTarget(ruleCode, body), RequestIdHolder.getRequestId(request));
    }
    @DeleteMapping("/{ruleCode}/targets/{targetCode}")
    public ApiResponse<Long> removeTarget(@PathVariable String ruleCode, @PathVariable String targetCode,
            @RequestParam MarketAssetType targetType, HttpServletRequest request) {
        return ApiResponse.success(service.removeTarget(ruleCode, targetType, targetCode), RequestIdHolder.getRequestId(request));
    }
}
