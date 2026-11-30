package com.exchange.platform.analytics.api.request;
import java.util.Map;
import javax.validation.constraints.NotBlank;
public record RankingResultSaveRequest(@NotBlank String queryId, Map<String, Object> viewState) {
    public RankingResultSaveRequest(String queryId) { this(queryId, null); }
}
