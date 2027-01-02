package com.exchange.platform.research.service.support;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.exchange.platform.research.api.request.PortfolioValuationRequest;
import com.exchange.platform.research.entity.Portfolio;
import com.exchange.platform.research.mapper.PortfolioMapper;
import com.exchange.platform.research.service.PortfolioValuationService;

/** 收盘和权益来源更新后顺序补算；漏跑可从快照恢复，多实例由主档锁去重。 */
@Component
@ConditionalOnProperty(name = "portfolio.valuation.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class PortfolioValuationJob {
    private static final Logger LOG = LoggerFactory.getLogger(PortfolioValuationJob.class);
    private final PortfolioMapper portfolios;
    private final PortfolioValuationService service;
    private final Clock clock;
    private final DailyValuationSchedule schedule;

    /** 复用P日级服务与可信时钟，不维护第二份任务/估值状态。 */
    public PortfolioValuationJob(PortfolioMapper portfolios, PortfolioValuationService service, Clock clock, DailyValuationSchedule schedule) {
        this.portfolios = portfolios;
        this.service = service;
        this.clock = clock;
        this.schedule = schedule;
    }

    /** 每分钟检查已截止交易日，缺失数据在后续轮次重试。 */
    @Scheduled(fixedDelayString = "${portfolio.valuation.retry-ms:60000}")
    public void calculateClosedDays() {
        LocalDate through = schedule.latestClosed(clock.instant());
        String after = "";
        while (true) {
            List<Portfolio> batch = portfolios.valuationBatch(after);
            for (Portfolio portfolio : batch) {
                try {
                    service.calculate(portfolio.getId(), new PortfolioValuationRequest(through, null, null));
                } catch (RuntimeException failure) {
                    LOG.warn("P-04 valuation deferred portfolioId={}, reason={}", portfolio.getId(), failure.getMessage());
                }
                after = portfolio.getId();
            }
            if (batch.size() < 100) {
                return;
            }
        }
    }
}
