package com.exchange.platform.analytics.controller;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;

import com.exchange.platform.analytics.api.request.RankingQueryRequest;
import com.exchange.platform.analytics.api.request.RankingResultSaveRequest;
import com.exchange.platform.analytics.api.response.RankingResultView;
import com.exchange.platform.analytics.api.response.RankingSnapshotView;
import com.exchange.platform.analytics.service.RankingService;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;

@Tag(name = "分析Ranking")
@RestController
@RequestMapping("/api/v1/analytics/ranking")
public class RankingController {

    private static final Logger log = LoggerFactory.getLogger(RankingController.class);
    private final RankingService rankingService;
    public RankingController(RankingService rankingService) { this.rankingService = rankingService; }

    @PostMapping("/query")
    public ApiResponse<RankingResultView> query(@Valid @RequestBody RankingQueryRequest body,
            @RequestParam(defaultValue = "1") int pageNo, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest request) {
        log.info("[Controller] Executing ranking query with request: {}", body);
        return ApiResponse.success(rankingService.execute(body, pageNo, pageSize), RequestIdHolder.getRequestId(request));
    }

    @GetMapping("/queries/{queryId}/rows")
    public ApiResponse<RankingResultView> page(@PathVariable String queryId,
            @RequestParam(defaultValue = "1") int pageNo, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest request) {
        return ApiResponse.success(rankingService.getResultPage(queryId, pageNo, pageSize), RequestIdHolder.getRequestId(request));
    }

    @PostMapping("/results")
    public ApiResponse<RankingSnapshotView> save(@Valid @RequestBody RankingResultSaveRequest body, HttpServletRequest request) {
        log.info("[Controller] Saving ranking result with request: {}", body);
        return ApiResponse.success(rankingService.saveResult(body), RequestIdHolder.getRequestId(request));
    }

    @GetMapping("/results/{resultId}")
    public ApiResponse<RankingSnapshotView> get(@PathVariable String resultId,
            @RequestParam(defaultValue = "1") int pageNo, @RequestParam(defaultValue = "20") int pageSize,
            HttpServletRequest request) {
        return ApiResponse.success(rankingService.getSavedResult(resultId, pageNo, pageSize), RequestIdHolder.getRequestId(request));
    }
}
