package com.exchange.platform.research.service.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.entity.Account;
import com.exchange.platform.research.entity.AccountAccountingState;
import com.exchange.platform.research.entity.AccountAction;
import com.exchange.platform.research.entity.AccountDay;
import com.exchange.platform.research.entity.AccountEvent;
import com.exchange.platform.research.entity.AccountOrder;
import com.exchange.platform.research.entity.AccountPosition;
import com.exchange.platform.research.mapper.AccountAccountingStateMapper;
import com.exchange.platform.research.mapper.AccountActionMapper;
import com.exchange.platform.research.mapper.AccountDayMapper;
import com.exchange.platform.research.mapper.AccountEventMapper;
import com.exchange.platform.research.mapper.AccountMapper;
import com.exchange.platform.research.mapper.AccountOrderMapper;
import com.exchange.platform.research.mapper.AccountPositionMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 在完整操作提交前记录账务和持仓，避免保存成交中间态。 */
@Component
public class AccountAccountingHistory {
    private final AccountDayMapper days;
    private final AccountMapper accounts;
    private final AccountPositionMapper positions;
    private final AccountEventMapper events;
    private final AccountOrderMapper orders;
    private final AccountActionMapper actions;
    private final AccountAccountingStateMapper states;
    private final DailyValuationSchedule schedule;
    private final ObjectMapper json;
    private final Clock clock;

    /** 只读取H账务，并在同一事务中保存依据。 */
    public AccountAccountingHistory(AccountDayMapper days, AccountMapper accounts, AccountPositionMapper positions,
            AccountEventMapper events, AccountOrderMapper orders, AccountActionMapper actions,
            AccountAccountingStateMapper states, DailyValuationSchedule schedule, ObjectMapper json, Clock clock) {
        this.days = days;
        this.accounts = accounts;
        this.positions = positions;
        this.events = events;
        this.orders = orders;
        this.actions = actions;
        this.states = states;
        this.schedule = schedule;
        this.json = json;
        this.clock = clock;
    }

    /** 多次资金和持仓变动在事务完成后共同落为完整状态。 */
    public void changed(String accountId, Instant submitted) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("账务历史必须随业务事务提交");
        }
        LocalDate effective = accountingDate(accountId, submitted);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                capture(accountId, effective);
            }
        });
    }

    /** 保存操作归属当天的截止设置，同日后续操作及重试继续使用该设置。 */
    public LocalDate accountingDate(String accountId, Instant submitted) {
        return schedule.accountingDate(submitted, date -> {
            AccountDay day = days.selectOne(new QueryWrapper<AccountDay>()
                    .eq("account_id", accountId).eq("trade_date", date));
            if (day == null) {
                day = new AccountDay();
                day.setId(IdGenerator.generate("HADY"));
                day.setAccountId(accountId);
                day.setTradeDate(date);
                day.setCutoffAt(LocalDateTime.ofInstant(schedule.cutoff(date), ZoneOffset.UTC));
                day.setStatus("WAITING");
                day.setAttempts(0);
                days.insert(day);
            }
            return day.getCutoffAt().toInstant(ZoneOffset.UTC);
        });
    }

    /** 到期交易按交易日保存，供任务晚执行时恢复当日账务。 */
    public void capture(String accountId, LocalDate effective) {
        Account account = accounts.selectById(accountId);
        if (account == null || !"DAILY".equals(account.getAccountType())) {
            return;
        }
        if (states.selectCount(new QueryWrapper<AccountAccountingState>().eq("account_id", accountId)
                .eq("account_version", account.getVersion())) != 0) {
            return;
        }
        List<AccountPosition> holdings = positions.selectList(new QueryWrapper<AccountPosition>()
                .eq("account_id", accountId).orderByAsc("asset_code").last("LIMIT 2001"));
        if (holdings.size() > 2000) {
            throw new IllegalStateException("持仓超过日终处理范围");
        }
        Map<String, Object> basis = new LinkedHashMap<>();
        basis.put("accountVersion", account.getVersion());
        basis.put("cash", account.getCash());
        basis.put("frozen", account.getFrozen());
        basis.put("shares", account.getShares());
        basis.put("segment", account.getSegment());
        basis.put("businessTime", account.getBusinessTime());
        basis.put("securitiesDate", account.getSecuritiesDate());
        basis.put("ledgerCount", events.selectCount(new QueryWrapper<AccountEvent>().eq("account_id", accountId)));
        basis.put("orderCount", orders.selectCount(new QueryWrapper<AccountOrder>().eq("account_id", accountId)));
        basis.put("actionCount", actions.selectCount(new QueryWrapper<AccountAction>().eq("account_id", accountId)));
        basis.put("holdings", holdings.stream().map(row -> Map.of("assetCode", row.getAssetCode(),
                "assetName", row.getAssetName(), "quantity", row.getQuantity(), "frozenQuantity", row.getFrozenQuantity(),
                "averageCost", row.getAverageCost(), "realizedPnl", row.getRealizedPnl(), "fees", row.getFees())).toList());
        AccountAccountingState state = new AccountAccountingState();
        state.setId(IdGenerator.generate("HAST"));
        state.setAccountId(accountId);
        state.setAccountVersion(account.getVersion());
        state.setEffectiveDate(effective);
        state.setSubmittedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        try {
            state.setBasisJson(json.writeValueAsString(basis));
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("账务依据保存失败", failure);
        }
        states.insert(state);
    }
}
