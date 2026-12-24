package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import com.fasterxml.jackson.databind.JsonNode;

/** Stored original, effective values and trusted dependencies; read never re-resolves them. */
public record StrategyVersionView(String id, String strategyId, String version, long draftRevision,
        JsonNode snapshot, LocalDateTime createdAt) { }
