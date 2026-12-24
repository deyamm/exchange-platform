package com.exchange.platform.research.api.request;

/** Internal fixed-definition registration; public callers cannot provide arbitrary definitions. */
public record StrategyTemplateRegisterRequest(String templateCode, String version) {
}
