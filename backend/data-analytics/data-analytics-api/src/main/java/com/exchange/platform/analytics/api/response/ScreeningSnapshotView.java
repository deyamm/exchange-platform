package com.exchange.platform.analytics.api.response;

import java.time.LocalDateTime;

import com.exchange.platform.analytics.api.request.ScreeningQueryRequest;

import lombok.Data;

/** 可回看的筛选快照，包含当次请求、命中结果和保存时间，不会触发重新计算。 */
@Data
public class ScreeningSnapshotView {
    private String resultId;
    private Integer schemaVersion;
    private LocalDateTime savedAt;
    private java.util.Map<String, Object> viewState;
    private AnalysisExecutionContextView execution;
    private String trust;
    private LocalDateTime executedAt;
    private ScreeningQueryRequest request;
    private ScreeningResultView result;
}
