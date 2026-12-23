package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import com.fasterxml.jackson.databind.JsonNode;

/** 固定定义和最近诊断分开；原字节不通过产品HTTP返回。 */
public record StrategyImplementationView(String implementationCode, String version, String name,
        String source, String kind, String stage, String digest, JsonNode declaration,
        String registrationStatus, String artifactStatus, String executionStatus,
        JsonNode registrationCheck, JsonNode latestCheck, LocalDateTime createdAt) {
}
