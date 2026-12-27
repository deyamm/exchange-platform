package com.exchange.platform.research.service.support;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.exchange.platform.research.service.PortfolioStrategyService;

/** P's consumer owns adoption; S's Runner never writes P configurations. */
@Component
@ConditionalOnProperty(name = "portfolio.strategy.consumer-enabled", havingValue = "true", matchIfMissing = true)
public class PortfolioStrategyJob {
    private final PortfolioStrategyService service;

    /** Reuse existing Spring scheduler and durable S originals, no new queue/framework. */
    public PortfolioStrategyJob(PortfolioStrategyService service) {
        this.service = service;
    }

    /** Bounded, idempotent catch-up after process/SQL interruption. */
    @Scheduled(fixedDelayString = "${portfolio.strategy.poll-ms:5000}")
    public void consume() {
        service.consume();
    }
}
