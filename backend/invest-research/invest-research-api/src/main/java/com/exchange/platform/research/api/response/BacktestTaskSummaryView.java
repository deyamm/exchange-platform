package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import com.fasterxml.jackson.databind.JsonNode;

/** Bounded list projection; large fixed closures/calendar remain in the original detail only. */
public record BacktestTaskSummaryView(String id, String status, JsonNode request, LocalDateTime createdAt) {
}
