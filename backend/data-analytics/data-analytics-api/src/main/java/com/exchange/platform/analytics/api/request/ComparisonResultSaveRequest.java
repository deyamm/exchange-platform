package com.exchange.platform.analytics.api.request;
import java.util.Map;
import javax.validation.constraints.NotBlank;
public record ComparisonResultSaveRequest(@NotBlank String queryId, Map<String, Object> viewState) {
    public ComparisonResultSaveRequest(String queryId) { this(queryId, null); }
}
