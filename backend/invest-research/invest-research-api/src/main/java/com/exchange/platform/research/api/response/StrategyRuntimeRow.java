package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Small list projection: no plan, result, state, code bytes or lease credentials in paginated rows. */
@Getter
@Setter
public class StrategyRuntimeRow {
    private String id;
    private String instanceId;
    private String strategyId;
    private String versionId;
    private String version;
    private String environment;
    private String executionObjectId;
    private String environmentAttemptId;
    private String eventId;
    private String eventType;
    private LocalDateTime logicalTime;
    private String status;
    private Integer attemptNo;
    private Integer attemptCount;
    private String runId;
    private String decisionId;
    private LocalDateTime recordedAt;
    private LocalDateTime finishedAt;
}
