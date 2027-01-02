package com.exchange.platform.research.service.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.research.entity.Account;
import com.exchange.platform.research.mapper.AccountMapper;
import com.exchange.platform.research.service.AccountDailyValuationService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 自动日终与重试；纯现金、停用账户和暂停策略同样维护资产。 */
@Component
@ConditionalOnProperty(name = "account.valuation.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class AccountDailyValuationJob {
    private static final Logger LOG = LoggerFactory.getLogger(AccountDailyValuationJob.class);
    private final AccountMapper accounts;
    private final AccountDailyValuationService service;
    private final DailyValuationSchedule schedule;
    private final Clock clock;
    private final String owner;

    /** 使用现有调度设施，按账户隔离失败。 */
    public AccountDailyValuationJob(AccountMapper accounts, AccountDailyValuationService service,
            DailyValuationSchedule schedule, Clock clock, @Value("${account.owner-id:PERSONAL}") String owner) {
        this.accounts = accounts;
        this.service = service;
        this.schedule = schedule;
        this.clock = clock;
        this.owner = owner;
    }

    /** 启动后及每分钟补齐，不依赖恰好在17:30运行。 */
    @Scheduled(fixedDelayString = "${account.valuation.retry-ms:60000}")
    public void maintain() {
        LocalDate through;
        try {
            through = schedule.latestClosed(clock.instant());
        } catch (RuntimeException failure) {
            LOG.warn("日终日历暂不可用: {}", failure.getMessage());
            return;
        }
        String after = "";
        while (true) {
            List<Account> batch = accounts.selectList(new QueryWrapper<Account>().eq("owner_id", owner)
                    .eq("account_type", "DAILY").gt("id", after).orderByAsc("id").last("LIMIT 100"));
            for (Account account : batch) {
                try {
                    service.maintain(account.getId(), through);
                } catch (RuntimeException failure) {
                    LOG.warn("账户日终等待重试 accountId={}, reason={}", account.getId(), failure.getMessage());
                }
                after = account.getId();
            }
            if (batch.size() < 100) {
                return;
            }
        }
    }
}
