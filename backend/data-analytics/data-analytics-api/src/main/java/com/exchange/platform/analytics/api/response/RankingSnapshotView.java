package com.exchange.platform.analytics.api.response;

import java.time.LocalDateTime;

import lombok.Data;

import com.exchange.platform.analytics.api.request.RankingQueryRequest;

@Data
public class RankingSnapshotView {
    private String resultId;
    private Integer schemaVersion;
    private LocalDateTime savedAt;
    private java.util.Map<String, Object> viewState;
    private AnalysisExecutionContextView execution;
    private String trust;
    private LocalDateTime executedAt;
    private RankingQueryRequest request;
    private RankingResultView result;
}
