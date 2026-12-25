package com.exchange.platform.research.api.response;

import com.fasterxml.jackson.databind.JsonNode;

/** Original saved evidence; a retained result on a failed/expired run is not a committed decision. */
public record StrategyRuntimeDetail(StrategyRuntimeRow record, StrategyInstanceView instance,
        boolean productControlsSupported, JsonNode publication, JsonNode identity, JsonNode event,
        JsonNode investmentState, JsonNode priorState, JsonNode plan, JsonNode result, JsonNode diagnostic,
        String planAvailability, String resultAvailability) {
}
