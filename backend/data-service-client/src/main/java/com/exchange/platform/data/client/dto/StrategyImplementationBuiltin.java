package com.exchange.platform.data.client.dto;

/** 服务端受信内置目录中的固定身份；不携带内部检查请求字段。 */
public record StrategyImplementationBuiltin(String implementationCode, String version) {
}
