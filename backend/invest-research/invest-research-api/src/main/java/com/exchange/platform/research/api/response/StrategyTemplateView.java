package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import com.fasterxml.jackson.databind.JsonNode;

/** A fixed S-02 template version and its explicit S-04 implementation reference. */
public record StrategyTemplateView(String templateCode, String version, String name, String description,
        String kind, String stage, String source, JsonNode parameters, JsonNode capabilities,
        String implementationCode, String implementationVersion, String implementationDigest,
        String availability, String diagnostic, LocalDateTime createdAt) {
}
