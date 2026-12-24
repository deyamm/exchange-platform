package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import com.fasterxml.jackson.databind.JsonNode;

/** Strategy identity with its editable raw draft and server-generated diagnostics. */
public record StrategyView(String id, String code, String name, String description, JsonNode styleTags, JsonNode methodTags,
        String status, String mode, long revision, JsonNode draft, JsonNode validation, JsonNode references, LocalDateTime updatedAt) { }
