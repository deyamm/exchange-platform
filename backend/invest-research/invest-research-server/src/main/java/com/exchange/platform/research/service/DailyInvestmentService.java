package com.exchange.platform.research.service;

import com.exchange.platform.research.api.response.StrategyInstanceView;
import com.fasterxml.jackson.databind.JsonNode;

/** H-owned daily strategy lifecycle, original plans and actual execution. */
public interface DailyInvestmentService {
    JsonNode bind(String accountId, long expectedVersion, String strategyId, String version,
        JsonNode arrangement, String confirmationMode);
    StrategyInstanceView admit(String accountId);
    StrategyInstanceView control(String accountId, long revision, boolean running);
    void custom(String accountId, long expectedVersion);
    JsonNode current(String accountId);
    JsonNode history(String accountId, int pageNo, int pageSize);
    JsonNode adopt(String accountId, String decisionId);
    JsonNode plan(String accountId, String executionId);
    JsonNode confirm(String accountId, String executionId, long expectedRevision);
    JsonNode cancel(String accountId, String executionId, long expectedRevision);
    JsonNode execution(String accountId, String executionId);
    JsonNode state(String accountId, String stateId);
    void consume();
}
