package com.exchange.platform.data.client.dto;

/** S受信目录身份或SQL原字节复核请求；不携带文件路径或可执行入口。 */
public record StrategyImplementationInspection(int schemaVersion, String implementationCode, String version,
        String artifactBase64, String expectedDigest) {
}
