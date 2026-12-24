package com.exchange.platform.research.api.request;

import com.fasterxml.jackson.databind.JsonNode;

/** Identity fields and raw template-driven draft payload supplied for create/update/copy. */
public record StrategySaveRequest(String code, String name, String description, JsonNode styleTags, JsonNode methodTags,
        JsonNode draft, Long expectedRevision) { }
