package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.api.request.AccountSnapshotRequest;
import com.exchange.platform.research.api.response.AccountDailyValuationView;
import com.exchange.platform.research.entity.Account;
import com.exchange.platform.research.entity.AccountAccountingState;
import com.exchange.platform.research.entity.AccountDay;
import com.exchange.platform.research.entity.AccountSnapshotHead;
import com.exchange.platform.research.mapper.AccountAccountingStateMapper;
import com.exchange.platform.research.mapper.AccountDayMapper;
import com.exchange.platform.research.mapper.AccountMapper;
import com.exchange.platform.research.mapper.AccountSnapshotHeadMapper;
import com.exchange.platform.research.service.AccountDailyValuationService;
import com.exchange.platform.research.service.AccountOrderService;
import com.exchange.platform.research.service.AccountReturnService;
import com.exchange.platform.research.service.AccountSnapshotService;
import com.exchange.platform.research.service.support.DailyValuationSchedule;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.research.service.support.TradingDayWindow;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 截止、账务冻结和取价分别提交，重试不改变账务归属。 */
@Service
public class AccountDailyValuationServiceImpl implements AccountDailyValuationService {
    private final String owner;
    private final AccountMapper accounts;
    private final AccountDayMapper days;
    private final AccountAccountingStateMapper states;
    private final AccountSnapshotHeadMapper heads;
    private final AccountOrderService orders;
    private final AccountSnapshotService snapshots;
    private final AccountReturnService returns;
    private final DailyValuationSchedule schedule;
    private final PublishedTradingCalendar calendars;
    private final TransactionTemplate transactions;
    private final Clock clock;

    /** 复用账务、证券和快照入口，不维护另一套余额。 */
    public AccountDailyValuationServiceImpl(AccountMapper accounts, AccountDayMapper days,
            AccountAccountingStateMapper states, AccountSnapshotHeadMapper heads, AccountOrderService orders,
            AccountSnapshotService snapshots, AccountReturnService returns, DailyValuationSchedule schedule, PublishedTradingCalendar calendars,
            PlatformTransactionManager manager, Clock clock,
            @Value("${account.owner-id:PERSONAL}") String owner) {
        this.owner = owner;
        this.accounts = accounts;
        this.days = days;
        this.states = states;
        this.heads = heads;
        this.orders = orders;
        this.snapshots = snapshots;
        this.returns = returns;
        this.schedule = schedule;
        this.calendars = calendars;
        this.transactions = new TransactionTemplate(manager);
        this.clock = clock;
    }

    /** 查询不推进账务，也不获取账户写锁。 */
    @Override
    public AccountDailyValuationView status(String accountId) {
        authorize(accountId);
        AccountDay day = days.selectOne(new QueryWrapper<AccountDay>().eq("account_id", accountId)
                .le("cutoff_at", LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)).orderByDesc("trade_date").last("LIMIT 1"));
        if (day == null) {
            return null;
        }
        return new AccountDailyValuationView(
                day.getTradeDate().toString(), displayTime(day.getCutoffAt()), day.getStatus(), day.getAttempts(),
                day.getDiagnostic(), displayTime(day.getCompletedAt()));
    }

    /** 运维重试与定时维护共用唯一日记录。 */
    @Override
    public void retry(String accountId) {
        maintain(accountId, schedule.latestClosed(clock.instant()));
    }

    /** 与所有日常账户入口一致，服务端校验归属。 */
    private void authorize(String accountId) {
        Account account = accounts.selectById(accountId);
        if (account == null || !owner.equals(account.getOwnerId()) || !"DAILY".equals(account.getAccountType())) {
            throw new BusinessException(40401, "日常账户不存在");
        }
    }

    /** 存储为UTC，公开显示使用上海时间。 */
    private String displayTime(LocalDateTime time) {
        return time == null ? null : time.atOffset(ZoneOffset.UTC).withOffsetSameInstant(ZoneOffset.ofHours(8)).toString();
    }

    /** 每轮最多90个交易日，失败后停止该账户，下一轮从最早未完成日继续。 */
    @Override
    public void maintain(String accountId, LocalDate through) {
        authorize(accountId);
        if (through == null) {
            throw new BusinessException(40001, "日终截止交易日不能为空");
        }
        AccountAccountingState initial = states.selectOne(new QueryWrapper<AccountAccountingState>()
                .eq("account_id", accountId).orderByAsc("account_version").last("LIMIT 1"));
        if (initial == null || initial.getEffectiveDate().isAfter(through)) {
            return;
        }
        AccountDay pending = days.selectOne(new QueryWrapper<AccountDay>().eq("account_id", accountId)
                .ne("status", "COMPLETE").orderByAsc("trade_date").last("LIMIT 1"));
        AccountDay completed = days.selectOne(new QueryWrapper<AccountDay>().eq("account_id", accountId)
                .eq("status", "COMPLETE").orderByDesc("trade_date").last("LIMIT 1"));
        AccountSnapshotHead invalid = heads.selectOne(new QueryWrapper<AccountSnapshotHead>()
                .eq("account_id", accountId).isNotNull("invalidated_by").orderByAsc("trade_date").last("LIMIT 1"));
        LocalDate start = completed == null ? initial.getEffectiveDate() : completed.getTradeDate().plusDays(1);
        if (pending != null && pending.getTradeDate().isBefore(start)) {
            start = pending.getTradeDate();
        }
        if (invalid != null && invalid.getTradeDate().isBefore(start)) {
            start = invalid.getTradeDate();
        }
        // 已更正的最后一个快照也须更新同日展示结果。
        if (completed != null) {
            AccountSnapshotHead lastHead = heads.selectOne(new QueryWrapper<AccountSnapshotHead>()
                    .eq("account_id", accountId).eq("trade_date", completed.getTradeDate()));
            if (lastHead != null && !lastHead.getSnapshotId().equals(completed.getSnapshotId())
                    && completed.getTradeDate().isBefore(start)) {
                start = completed.getTradeDate();
            }
        }
        if (start.isAfter(through)) {
            return;
        }
        LocalDate last = through.isBefore(start.plusDays(369)) ? through : start.plusDays(369);
        Map<LocalDate, TradingDayWindow.Day> calendar = calendars.readRange(start, last);
        int count = 0;
        for (LocalDate date = start; !date.isAfter(last); date = date.plusDays(1)) {
            if (!calendar.get(date).open()) {
                continue;
            }
            AccountSnapshotHead head = heads.selectOne(new QueryWrapper<AccountSnapshotHead>()
                    .eq("account_id", accountId).eq("trade_date", date));
            AccountDay saved = day(accountId, date);
            if (head != null && head.getInvalidatedBy() == null && saved != null
                    && "COMPLETE".equals(saved.getStatus()) && head.getSnapshotId().equals(saved.getSnapshotId())) {
                continue;
            }
            if (++count > 90) {
                return;
            }
            final LocalDate target = date;
            // 即使证券推进失败，也保留第一次确定的日终截止时间。
            transactions.executeWithoutResult(status -> initialize(accountId, target));
            try {
                transactions.executeWithoutResult(status -> freeze(accountId, target));
                transactions.executeWithoutResult(status -> {
                    accounts.lockById(accountId);
                    AccountDay day = day(accountId, target);
                    snapshots.form(accountId, new AccountSnapshotRequest(
                            "DAILY:" + target + ":" + day.getAttempts(), target));
                    day.setResultJson(returns.query(accountId, target, target).resultJson());
                    day.setStatus("COMPLETE");
                    AccountSnapshotHead latest = heads.selectOne(new QueryWrapper<AccountSnapshotHead>()
                            .eq("account_id", accountId).eq("trade_date", target));
                    day.setSnapshotId(latest.getSnapshotId());
                    day.setDiagnostic(null);
                    day.setCompletedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
                    days.updateById(day);
                });
            } catch (RuntimeException failure) {
                transactions.executeWithoutResult(status -> {
                    accounts.lockById(accountId);
                    AccountDay day = day(accountId, target);
                    day.setStatus("WAITING");
                    String message = failure.getMessage() == null ? "日终处理失败" : failure.getMessage();
                    day.setDiagnostic(message.substring(0, Math.min(1000, message.length())));
                    days.updateById(day);
                });
                throw failure;
            }
        }
    }

    /** 主账户行锁串行化多实例首次建日，唯一键兜底。 */
    private void initialize(String accountId, LocalDate date) {
        Account account = accounts.lockById(accountId);
        if (account == null || !"DAILY".equals(account.getAccountType())) {
            throw new BusinessException(40401, "日常账户不存在");
        }
        AccountDay day = day(accountId, date);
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
        if (clock.instant().isBefore(day.getCutoffAt().toInstant(ZoneOffset.UTC))) {
            throw new BusinessException(40901, "尚未到日终截止时间");
        }
    }

    /** 在行情请求前提交账务依据；余额和份额不随重试重新截取。 */
    private void freeze(String accountId, LocalDate date) {
        accounts.lockById(accountId);
        AccountDay day = day(accountId, date);
        if (day.getBasisJson() == null) {
            orders.synchronizeThrough(accountId, date);
            AccountAccountingState state = states.selectOne(new QueryWrapper<AccountAccountingState>()
                    .eq("account_id", accountId).le("effective_date", date)
                    .orderByDesc("account_version").last("LIMIT 1"));
            if (state == null) {
                throw new BusinessException(40901, "缺少截止时点前的完整账务依据");
            }
            day.setBasisJson(state.getBasisJson());
        }
        day.setAttempts(day.getAttempts() + 1);
        days.updateById(day);
    }

    /** 按账户和交易日唯一查询。 */
    private AccountDay day(String accountId, LocalDate date) {
        return days.selectOne(new QueryWrapper<AccountDay>().eq("account_id", accountId).eq("trade_date", date));
    }
}
