package com.exchange.platform.research.service.support;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.entity.Account;
import com.exchange.platform.research.service.AccountService.HistoricalContext;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/** Exact trusted history boundary shared by funds and securities; never changes daily access. */
public final class HistoricalAccountGuard {
    private HistoricalAccountGuard() {}

    /** 拒绝普通账户、错task/attempt、停用及倒退的历史操作。 */
    public static void require(Account account, HistoricalContext context, String owner) {
        if (context == null
                || context.taskId() == null
                || context.attemptId() == null
                || context.businessTime() == null
                || account == null
                || !owner.equals(account.getOwnerId())
                || !"HISTORICAL".equals(account.getAccountType())
                || !"STRATEGY".equals(account.getManagementMode())
                || !context.taskId().equals(account.getTaskId())
                || !context.attemptId().equals(account.getAttemptId())) {
            throw new BusinessException(40401, "历史账户、任务或尝试不匹配");
        }
        if (!"ENABLED".equals(account.getStatus())
                || LocalDateTime.ofInstant(context.businessTime().toInstant(), ZoneOffset.UTC)
                        .isBefore(account.getBusinessTime())) {
            throw new BusinessException(40901, "历史账户停用或业务时点倒退");
        }
    }
}
