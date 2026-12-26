package com.exchange.platform.research.service.support;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.annotation.PreDestroy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.exchange.platform.research.service.BacktestExecutionService;

/** Existing Spring poller plus one bounded worker; MySQL remains the durable control authority. */
@Component
@ConditionalOnProperty(name = "backtest.execution.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class BacktestExecutionScheduler {
    private final BacktestExecutionService service;
    private final AtomicBoolean submitted = new AtomicBoolean();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "backtest-execution");
        thread.setDaemon(true);
        return thread;
    });

    /** Scheduler contains no business state or independent strategy engine. */
    public BacktestExecutionScheduler(BacktestExecutionService service) {
        this.service = service;
    }

    /** Maintenance stays available while remote strategy work is running. */
    @Scheduled(fixedDelayString = "${backtest.execution.poll-ms:3000}")
    public void tick() {
        service.maintain();
        if (submitted.compareAndSet(false, true)) {
            worker.submit(() -> {
                try {
                    service.work();
                } finally {
                    submitted.set(false);
                }
            });
        }
    }

    /** Shutdown never marks in-flight work successful; its persisted lease will require termination. */
    @PreDestroy
    public void close() {
        worker.shutdownNow();
    }
}
