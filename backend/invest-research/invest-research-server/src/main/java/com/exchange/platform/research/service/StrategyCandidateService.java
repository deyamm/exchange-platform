package com.exchange.platform.research.service;

import com.fasterxml.jackson.databind.JsonNode;

/** S-owned source-free checks and development resources. */
public interface StrategyCandidateService {
    /** Require the deployment capability on every protected operation. */
    void authorize(String supplied);

    /** Inspect bounded original bytes and retain a source-free observation. */
    JsonNode inspect(byte[] body);

    /** Read a retained inspection by original ID. */
    JsonNode original(String id);

    /** Read a versioned development resource without execution. */
    byte[] developmentResource(String kind);

}
