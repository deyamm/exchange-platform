package com.exchange.platform.research.service.support;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDateTime;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Production DAILY_ACCOUNT adapter; no P/B object or caller-uploaded state is used. */
@Component
@ConditionalOnProperty(name = "account.daily.adapter-enabled", havingValue = "true", matchIfMissing = true)
public class DailyEnvironmentAdapter implements StrategyEnvironmentAdapter {
    private final DailyAccountStateReader reader;
    private final DailyStrategyBindingMapper bindings;
    private final AccountExecutionMapper executions;

    public DailyEnvironmentAdapter(DailyAccountStateReader reader, DailyStrategyBindingMapper bindings,
            AccountExecutionMapper executions) {
        this.reader = reader;
        this.bindings = bindings;
        this.executions = executions;
    }

    @Override
    public String environment() { return "DAILY_ACCOUNT"; }

    @Override
    public LocalDateTime logicalTime(StrategyInstance i) { return reader.now(); }

    @Override
    public JsonNode read(StrategyInstance i, LocalDateTime time) { return reader.prepare(i, time); }

    @Override
    public JsonNode lock(StrategyInstance i, LocalDateTime time) { return reader.locked(i, time); }

    /** S creation and the binding instance pointer commit together, including generic S callers. */
    @Override
    public void created(StrategyInstance i) {
        DailyStrategyBinding b = reader.require(i, true);
        if (b.getInstanceId() != null) {
            throw new BusinessException(40901, "账户已有固定实例，请恢复或显式更换");
        }
        b.setInstanceId(i.getId());
        bindings.updateById(b);
    }

    /** Pausing from either H or generic S also cancels unexecuted original plans. */
    @Override
    public void stopped(StrategyInstance i) {
        reader.account(i.getExecutionObjectId(), true);
        for (AccountExecution e : executions.selectList(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<AccountExecution>()
                .eq("instance_id", i.getId()).in("execution_status", "PENDING_WINDOW", "READY"))) {
            e.setExecutionStatus("CANCELLED");
            e.setReason("DAILY_INSTANCE_STOPPED");
            e.setRevision(e.getRevision() + 1);
            executions.updateById(e);
        }
    }
}
