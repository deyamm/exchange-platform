package com.exchange.platform.research.service;

import com.exchange.platform.research.api.response.StrategyInstanceView;
import com.fasterxml.jackson.databind.JsonNode;

/** P's production runtime, adoption and original feedback boundary. No supplied investment state. */
public interface PortfolioStrategyService {
    /** Creates the one lifetime S instance using the original P binding and explicit schedule. */
    StrategyInstanceView create(String portfolioId, JsonNode arrangement);

    /** Read-only original binding; null means no instance has been established. */
    StrategyInstanceView instance(String portfolioId);

    /** Exact-revision pause/resume; pause cancels only still-pending strategy configurations. */
    StrategyInstanceView control(String portfolioId, long expectedRevision, boolean running);

    /** Considers a committed original decision once, retaining adopted/rejected/no-action evidence. */
    JsonNode adopt(String portfolioId, String decisionId);

    /** P original adoption page; no computation, source reads or adoption side effects. */
    JsonNode history(String portfolioId, int pageNo, int pageSize);

    /** Original prepared state/evidence by identity; source services may be offline. */
    JsonNode state(String portfolioId, String stateId);

    /** Atomic running-object archive; stops S before locking P, with remote calendar outside gate. */
    void archive(String portfolioId, long expectedVersion);

    /** Bounded production consumer of newly committed decisions. */
    void consume();
}
