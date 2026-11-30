package com.exchange.platform.analytics.api.request;
import java.util.Map;
import javax.validation.constraints.NotBlank;
public record ScreeningResultSaveRequest(@NotBlank String queryId, String sortMetricCode,
        String sortDirection, Map<String, Object> viewState) {
    public ScreeningResultSaveRequest(String queryId) { this(queryId, null, null, null); }
    public ScreeningResultSaveRequest(String queryId, String code, String direction) { this(queryId, code, direction, null); }
}
