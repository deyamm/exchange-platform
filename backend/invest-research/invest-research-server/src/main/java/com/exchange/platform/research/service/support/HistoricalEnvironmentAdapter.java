package com.exchange.platform.research.service.support;

import com.exchange.platform.research.entity.StrategyInstance;
import com.fasterxml.jackson.databind.JsonNode;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Production S adapter: persisted task clock and original H state, no machine-time advance or
 * remote commit I/O.
 */
@Component
@ConditionalOnProperty(
        name = "account.history.adapter-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class HistoricalEnvironmentAdapter implements StrategyEnvironmentAdapter {
    private final HistoricalAccountState state;

    public HistoricalEnvironmentAdapter(HistoricalAccountState state) {
        this.state = state;
    }

    @Override
    public String environment() {
        return "HISTORICAL_BACKTEST";
    }

    @Override
    public LocalDateTime logicalTime(StrategyInstance i) {
        return state.binding(i.getExecutionObjectId(), false).getLogicalTime();
    }

    @Override
    public JsonNode read(StrategyInstance i, LocalDateTime time) {
        return state.read(i, time, false);
    }

    @Override
    public JsonNode lock(StrategyInstance i, LocalDateTime time) {
        return state.read(i, time, true);
    }
}
