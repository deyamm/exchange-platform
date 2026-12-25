package com.exchange.platform.research.service.support;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.exchange.platform.research.service.StrategyRuntimeService;

/** Existing Spring polling only; reliable work/leases live in MySQL, not this process. */
@Component
@ConditionalOnProperty(name = "strategy.runtime.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class StrategyRuntimeScheduler {
    private final StrategyRuntimeService service;

    /** Multiple research processes are safe because claims and commits are database fenced. */
    public StrategyRuntimeScheduler(StrategyRuntimeService service) {
        this.service = service;
    }

    /** Bounded polling resumes pending/expired work after a restart. */
    @Scheduled(fixedDelayString = "${strategy.runtime.poll-ms:5000}")
    public void tick() {
        service.tick();
    }
}
