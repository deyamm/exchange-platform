package com.exchange.platform.data.client.dto;

import java.util.List;
import com.fasterxml.jackson.databind.JsonNode;

/** S静态检查状态分层返回，调用方必须独立核对身份与原字节摘要。 */
public record StrategyImplementationInspectionResult(int schemaVersion, String checkerVersion,
        String implementationCode, String version, String digest, String artifactBase64,
        JsonNode declaration, String declarationStatus, String artifactStatus, String dependencyStatus,
        List<Diagnostic> diagnostics) {
    /** 字段级诊断，不返回本机路径、凭据或执行栈。 */
    public record Diagnostic(String code, String path, String message) {
    }
}
