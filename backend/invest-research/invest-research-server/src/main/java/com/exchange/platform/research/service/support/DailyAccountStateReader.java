package com.exchange.platform.research.service.support;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.AccountOrderService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Remote preparation holds only H; the S gate path reads local prepared originals with NOWAIT. */
@Component
public class DailyAccountStateReader {
    private final AccountMapper accounts;
    private final DailyStrategyBindingMapper bindings;
    private final DailyAccountStateMapper states;
    private final HistoricalAccountState actual;
    private final AccountOrderService trades;
    private final Clock clock;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final String owner;

    public DailyAccountStateReader(AccountMapper accounts, DailyStrategyBindingMapper bindings,
            DailyAccountStateMapper states, HistoricalAccountState actual, AccountOrderService trades,
            Clock clock, ObjectMapper json, PlatformTransactionManager manager,
            @Value("${account.owner-id:PERSONAL}") String owner) {
        this.accounts = accounts;
        this.bindings = bindings;
        this.states = states;
        this.actual = actual;
        this.trades = trades;
        this.clock = clock;
        this.json = json;
        this.tx = new TransactionTemplate(manager);
        this.owner = owner;
    }

    /** Trusted business clock; a product request never supplies time or investment state. */
    public LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), TradingDayWindow.ZONE).withNano(0);
    }

    /** Shared daily ownership guard; historical objects cannot enter this environment. */
    public Account account(String id, boolean lock) {
        Account a = lock ? StrategyArtifactLocks.available(() -> accounts.lockAvailable(id),
            "DAILY_STATE_BUSY：日常账户正在处理，请稍后重试") : accounts.selectById(id);
        if (a == null || !owner.equals(a.getOwnerId()) || !"DAILY".equals(a.getAccountType())) {
            throw new BusinessException(40401, "日常账户不存在");
        }
        return a;
    }

    /** One active binding, exact original scope and enabled strategy account. */
    public DailyStrategyBinding require(StrategyInstance i, boolean lock) {
        Account a = account(i.getExecutionObjectId(), lock);
        DailyStrategyBinding b = bindings.active(a.getId());
        if (b == null || !"DAILY_ACCOUNT".equals(i.getEnvironment())
                || !"STRATEGY".equals(a.getManagementMode()) || !"ENABLED".equals(a.getStatus())
                || !b.getId().equals(i.getEnvironmentAttemptId()) || !b.getStrategyId().equals(i.getStrategyId())
                || !b.getVersionId().equals(i.getVersionId())
                || !parse(b.getArrangementJson()).equals(parse(i.getArrangementJson()))
                || b.getInstanceId() != null && !b.getInstanceId().equals(i.getId())) {
            throw new BusinessException(40901, "日常策略绑定或账户状态已失效");
        }
        return b;
    }

    /** Synchronization applies due corporate actions before projecting actual quantities and cash. */
    public JsonNode prepare(StrategyInstance i, LocalDateTime time) {
        return tx.execute(status -> {
            DailyStrategyBinding b = require(i, true);
            logical(time);
            LocalDateTime captured = now();
            trades.synchronize(b.getAccountId());
            Account a = account(b.getAccountId(), false);
            DailyAccountState old = states.find(b.getId(), i.getId(), time, a.getVersion(), captureWindow(captured));
            if (old != null) {
                return parse(old.getStateJson());
            }
            JsonNode snapshot = actual.snapshot(a, captured.atOffset(ZoneOffset.ofHours(8)), a.getVersion());
            ((com.fasterxml.jackson.databind.node.ObjectNode) snapshot).put("asOf", time.toString());
            DailyAccountState state = new DailyAccountState();
            state.setId(IdGenerator.generate("HSTA"));
            state.setAccountId(a.getId());
            state.setBindingId(b.getId());
            state.setInstanceId(i.getId());
            state.setLogicalTime(time);
            state.setAccountVersion(a.getVersion());
            state.setCaptureWindow(captureWindow(captured));
            state.setStateJson(snapshot.toString());
            if (!sameWindow(captured, now())) {
                throw new BusinessException(40901, "H状态准备跨日期/权益/估值窗口，请重试");
            }
            state.setCapturedAt(captured);
            states.insert(state);
            // Both sides of S's structural state comparison must use persisted JSON numeric types.
            return parse(state.getStateJson());
        });
    }

    /** Called only under S -> H locking; no market, Python, or corporate-action calls here. */
    public JsonNode locked(StrategyInstance i, LocalDateTime time) {
        DailyStrategyBinding b = require(i, true);
        logical(time);
        Account a = account(b.getAccountId(), false);
        DailyAccountState state = states.find(b.getId(), i.getId(), time, a.getVersion(), captureWindow(now()));
        if (state == null || !sameWindow(state.getCapturedAt(), now())) {
            throw new BusinessException(40901, "H实际资产修订或日期/权益窗口已变化");
        }
        return parse(state.getStateJson());
    }

    /** Captures cannot cross an ex-date cutover or close while a worker is computing. */
    private boolean sameWindow(LocalDateTime left, LocalDateTime right) {
        return left.toLocalDate().equals(right.toLocalDate())
            && captureWindow(left) == captureWindow(right);
    }

    private int captureWindow(LocalDateTime time) {
        if (time.toLocalTime().isBefore(LocalTime.of(9, 15))) { return 0; }
        return time.toLocalTime().isBefore(LocalTime.of(15, 0)) ? 1 : 2;
    }

    private void logical(LocalDateTime time) {
        if (time == null || time.isAfter(now()) || !time.toLocalDate().equals(now().toLocalDate())) {
            throw new BusinessException(40901, "日常策略不得重建旧日或未来状态");
        }
    }

    public JsonNode parse(String text) {
        try {
            return text == null ? json.nullNode() : json.readTree(text);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
