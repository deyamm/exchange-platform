package com.exchange.platform.research.api.response;

/** Original fixed configuration and current local availability are separate observations; GET never executes code. */
public record PortfolioStrategyView(StrategyVersionView fixed, String strategyStatus,
        boolean artifactsRetained, String diagnostic) { }
