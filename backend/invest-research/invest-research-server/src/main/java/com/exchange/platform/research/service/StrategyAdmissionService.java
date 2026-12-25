package com.exchange.platform.research.service;

import com.fasterxml.jackson.databind.JsonNode;

/** Authorized single-source admission creates implementations and templates, never concrete strategies. */
public interface StrategyAdmissionService {
    /** The controller selects UPLOAD or DEVELOPMENT; the document cannot claim its own source. */
    JsonNode register(byte[] body, String source);
}
