package com.exchange.platform.research.api.response;

import java.util.List;
import java.util.Map;

/** Counts apply to the same identity/time filters; latest rows are bounded and contain no large evidence. */
public record StrategyRuntimeOverview(Map<String, Long> instances, Map<String, Long> events,
        Map<String, Long> runs, Map<String, Long> decisions, List<StrategyRuntimeRow> recentEvents,
        List<StrategyRuntimeRow> recentDecisions) {
}
