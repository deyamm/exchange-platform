package com.exchange.platform.research.service.support;

import java.time.LocalDateTime;
import com.exchange.platform.research.entity.StrategyInstance;
import com.fasterxml.jackson.databind.JsonNode;

/** Trusted environment boundary. Register only server-owned implementations, never HTTP supplied state. */
public interface StrategyEnvironmentAdapter {
    /** One mutually exclusive Runner environment; duplicate implementations are rejected. */
    String environment();

    /** Returns the trusted current logical clock, including the historical task/attempt clock. */
    LocalDateTime logicalTime(StrategyInstance instance);

    /** Validates object ownership, fixed binding, attempt, capabilities and data readiness before computation. */
    JsonNode read(StrategyInstance instance, LocalDateTime logicalTime);

    /**
     * Locks local environment facts in the same research transaction and returns the current read-only state.
     * Must reject stopped/rebound objects or invalid attempts and hold revision-changing writes until commit.
     * No HTTP/remote locks are allowed here. Future P/H adapters implement their own domain locks.
     * The S artifact gate is already held: reject occupied rows immediately if their owner can perform
     * remote work, so one environment cannot freeze unrelated S references or cleanup.
     */
    JsonNode lock(StrategyInstance instance, LocalDateTime logicalTime);

    /** Optional environment-owned first binding in the same S creation transaction. */
    default void created(StrategyInstance instance) {
    }

    /** Optional environment-owned pause effects; S instance/event locks precede local environment locks. */
    default void stopped(StrategyInstance instance) {
    }
}
