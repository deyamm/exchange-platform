package com.exchange.platform.research.service;

import com.fasterxml.jackson.databind.JsonNode;

/** S-owned digest-wide cleanup previews and confirmed deletion. */
public interface StrategyArtifactCleanupService {
    /** Preview all current shared references without deleting bytes. */
    JsonNode preview(String code, String version);

    /** Confirm the exact preview atomically and retain its audit. */
    JsonNode confirm(String code, String version, String id);

}
