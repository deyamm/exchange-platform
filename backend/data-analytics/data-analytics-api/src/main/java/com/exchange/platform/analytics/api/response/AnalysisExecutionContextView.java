package com.exchange.platform.analytics.api.response;
import java.time.LocalDateTime;
import java.util.Map;
import lombok.Data;

/** Frozen, server-authored execution provenance. */
@Data
public class AnalysisExecutionContextView {
    private int schemaVersion;
    private String executionId;
    private Object request;
    private LocalDateTime executedAt;
    private Map<String, Object> displayMetadata;
    private Map<String, Object> resolvedScope;
    private String trust = "VERIFIED";
}
