package com.exchange.platform.research.service;

import java.time.LocalDateTime;
import com.exchange.platform.research.api.request.StrategyInstanceCreateRequest;
import com.exchange.platform.research.api.response.StrategyEventView;
import com.exchange.platform.research.api.response.StrategyInstanceView;

/** S durable control boundary. Computation remains in StrategyRunnerService; no asset ledger writes. */
public interface StrategyRuntimeService {
    /** Creates a stopped instance after executable-version and trusted environment admission. */
    StrategyInstanceView create(StrategyInstanceCreateRequest request);

    /** Starts/stops the fixed instance with a caller-observed revision. Stop invalidates current work. */
    StrategyInstanceView control(String instanceId, long expectedRevision, boolean running);

    /** Returns a saved control view without running calculation or reading market inputs. */
    StrategyInstanceView instance(String instanceId);

    /** Returns saved event control status without re-running calculation or dependency checks. */
    StrategyEventView event(String eventId);

    /** Manual product trigger uses the environment clock and the saved arrangement. */
    StrategyEventView manual(String instanceId, String eventType);

    /** Trusted scheduler/historical trigger; no product endpoint accepts arbitrary historical clock/source. */
    StrategyEventView trigger(String instanceId, String eventType, LocalDateTime logicalTime, String source);

    /** Cancellation is terminal for this logical event; it never removes the original attempts. */
    StrategyEventView cancel(String eventId);

    /** Explicit retry makes a failed event pending; the next claim creates a new worker attempt. */
    StrategyEventView retry(String eventId);

    /** Claims and computes at most one event synchronously outside database transactions. */
    void execute(String eventId);

    /** Generates bounded scheduled work and recovers expired leases after restart. */
    void tick();
}
