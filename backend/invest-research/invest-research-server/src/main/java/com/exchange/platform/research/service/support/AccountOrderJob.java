package com.exchange.platform.research.service.support;

import com.exchange.platform.research.service.AccountOrderService;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 09:15处理当日生效订单；账户内优先卖出，再处理买入。 */
@Component
public class AccountOrderJob {
    private final AccountOrderService orders;

    public AccountOrderJob(AccountOrderService orders) {
        this.orders = orders;
    }

    @Scheduled(cron = "0 15 9 * * MON-FRI", zone = "Asia/Shanghai")
    public void processAtCutover() {
        orders.processDueOrders();
    }

    /** 有诊断的PENDING委托保持可重试；依赖短暂失败后定期补做，不等到次日。 */
    @Scheduled(fixedDelayString = "${account.trade.retry-delay-ms:60000}")
    public void retryDeferredOrders() {
        orders.processDueOrders();
    }

    /** 重启后补做已过生效窗口的委托与权益，SQL事务和幂等身份负责安全重试。 */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverAfterStartup() {
        orders.processDueOrders();
    }
}
