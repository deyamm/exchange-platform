package com.exchange.platform.research.controller;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import javax.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.StrategyRuntimeQuery;
import com.exchange.platform.research.api.response.StrategyFeedbackView;
import com.exchange.platform.research.api.response.StrategyRuntimeDetail;
import com.exchange.platform.research.api.response.StrategyRuntimeOverview;
import com.exchange.platform.research.api.response.StrategyRuntimeRow;
import com.exchange.platform.research.service.StrategyRuntimeQueryService;

/** Read-only original facts; existing G2 control routes keep their exact behavior. */
@RestController
@RequestMapping("/api/v1/research/strategy-runtime/queries")
public class StrategyRuntimeQueryController {
    private final StrategyRuntimeQueryService service;

    /** Uses the original-query boundary, which does not depend on Runner. */
    public StrategyRuntimeQueryController(StrategyRuntimeQueryService service) {
        this.service = service;
    }

    /** Status counts and recent original events/decisions by strategy, fixed version and instance. */
    @GetMapping("/overview")
    public ApiResponse<StrategyRuntimeOverview> overview(@ModelAttribute StrategyRuntimeQuery query, HttpServletRequest http) {
        localTimes(http);
        return ApiResponse.success(service.overview(query), RequestIdHolder.getRequestId(http));
    }

    /** Lists instances/events/runs/decisions with bounded pagination. */
    @GetMapping("/{kind}")
    public ApiResponse<PageResult<StrategyRuntimeRow>> list(@PathVariable String kind,
            @ModelAttribute StrategyRuntimeQuery query, HttpServletRequest http) {
        localTimes(http);
        return ApiResponse.success(service.list(kind, query), RequestIdHolder.getRequestId(http));
    }

    /** A detail id always identifies one original fact; it never means latest run. */
    @GetMapping("/{kind}/{id}")
    public ApiResponse<StrategyRuntimeDetail> detail(@PathVariable String kind, @PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.detail(kind, id), RequestIdHolder.getRequestId(http));
    }

    /** An unavailable environment does not prevent the separate S original-detail read. */
    @GetMapping("/decisions/{id}/feedback")
    public ApiResponse<StrategyFeedbackView> feedback(@PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.feedback(id), RequestIdHolder.getRequestId(http));
    }

    /** ISO_DATE_TIME binding can discard an offset; raw input must explicitly remain Shanghai local time. */
    private void localTimes(HttpServletRequest http) {
        for (String field : java.util.List.of("from", "until")) {
            String value = http.getParameter(field);
            if (value != null && !value.isBlank()) {
                try {
                    LocalDateTime.parse(value);
                } catch (DateTimeParseException invalid) {
                    throw new BusinessException(40001, "查询时间必须为上海本地时间，不含Z或时区偏移");
                }
            }
        }
    }
}
