package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import com.fasterxml.jackson.databind.JsonNode;

/** Original B configuration and creation-time evidence; queries never refresh or execute it. */
public record BacktestTaskView(String id, String status, JsonNode request, JsonNode plan,
        JsonNode observation, LocalDateTime createdAt) {
}
