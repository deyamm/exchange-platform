package com.exchange.platform.data.client.dto;

import com.fasterxml.jackson.databind.JsonNode;

/** S-04 bounded candidate bytes, with server-issued observation identity; no paths or executable entries. */
public record StrategyCandidateInspection(int schemaVersion, String checkId, String implementationCode,
        String version, String sourceBase64, String expectedDigest, JsonNode values) {
}
