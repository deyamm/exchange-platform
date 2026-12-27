package com.exchange.platform.research.service.support;

import com.exchange.platform.research.service.DailyInvestmentService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** H consumes S originals and applies only explicitly AUTO arrangements. */
@Component
@ConditionalOnProperty(name = "account.daily.consumer-enabled", havingValue = "true", matchIfMissing = true)
public class DailyInvestmentJob {
    private final DailyInvestmentService service;

    public DailyInvestmentJob(DailyInvestmentService service) { this.service = service; }

    @Scheduled(fixedDelayString = "${account.daily.poll-ms:5000}")
    public void consume() { service.consume(); }
}
