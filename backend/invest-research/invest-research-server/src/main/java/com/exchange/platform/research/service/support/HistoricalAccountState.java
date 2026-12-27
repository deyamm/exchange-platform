package com.exchange.platform.research.service.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.AccountService.HistoricalContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

/**
 * H actual state snapshots. Market reads happen only on trusted preparation, never inside S commit
 * locks.
 */
@Component
public class HistoricalAccountState {
    private final AccountMapper accounts;
    private final AccountPositionMapper positions;
    private final HistoricalBindingMapper bindings;
    private final AccountOrderMapper orders;
    private final AccountMarketData market;
    private final PublishedTradingCalendar calendars;
    private final TradingDayWindow window;
    private final ObjectMapper json;
    private final String owner;

    /** 注入H原账、已发布日历和市场读取边界。 */
    public HistoricalAccountState(
            AccountMapper accounts,
            AccountPositionMapper positions,
            HistoricalBindingMapper bindings,
            AccountOrderMapper orders,
            AccountMarketData market,
            PublishedTradingCalendar calendars,
            TradingDayWindow window,
            ObjectMapper json,
            @Value("${account.owner-id:PERSONAL}") String owner) {
        this.accounts = accounts;
        this.positions = positions;
        this.bindings = bindings;
        this.orders = orders;
        this.market = market;
        this.calendars = calendars;
        this.window = window;
        this.json = json;
        this.owner = owner;
    }

    /** 沿原账户校验task/attempt、所有者和非倒退时点。 */
    public Account account(HistoricalContext context, String id, boolean lock) {
        Account a = lock ? accounts.lockById(id) : accounts.selectById(id);
        HistoricalAccountGuard.require(a, context, owner);
        return a;
    }

    /** S gate paths keep the original guard, but may not wait behind H remote transactions. */
    public Account accountAvailable(HistoricalContext context, String id) {
        Account a = StrategyArtifactLocks.available(() -> accounts.lockAvailable(id));
        HistoricalAccountGuard.require(a, context, owner);
        return a;
    }

    /** 由已保存绑定恢复受信历史上下文。 */
    public HistoricalContext context(HistoricalBinding b) {
        return new HistoricalContext(
                b.getTaskId(),
                b.getAttemptId(),
                b.getLogicalTime().atOffset(ZoneOffset.ofHours(8)));
    }

    /** 按账户读取或锁定永久历史绑定，缺失拒绝。 */
    public HistoricalBinding binding(String id, boolean lock) {
        HistoricalBinding b = lock ? bindings.lock(id) : bindings.selectById(id);
        if (b == null) {
            throw new BusinessException(40401, "历史策略绑定不存在");
        }
        return b;
    }

    /**
     * Caller holds the account lock. Prices and weights describe actual quantities after applied
     * actions/trades.
     */
    public JsonNode refresh(HistoricalBinding b, HistoricalContext context) {
        Account a = account(context, b.getAccountId(), true);
        JsonNode snapshot = snapshot(a, context.businessTime(), b.getRevision());
        b.setAccountVersion(a.getVersion());
        b.setStateJson(snapshot.toString());
        bindings.updateById(b);
        return snapshot;
    }

    /** Shared actual-H projection; the caller supplies only a trusted server or historical clock. */
    public JsonNode snapshot(Account a, OffsetDateTime time, long revision) {
        ObjectNode state =
                json.createObjectNode()
                        .put("executionObjectId", a.getId())
                        .put("asOf", time.toLocalDateTime().toString())
                        .put("revision", revision);
        ObjectNode holdings = state.putObject("holdings");
        java.util.List<com.exchange.platform.research.entity.AccountPosition> rows =
                holdings(a.getId());
        Map<String, BigDecimal> values = new TreeMap<>();
        BigDecimal total = a.getCash();
        LocalDate date = time.toLocalDate();
        if (!rows.isEmpty()) {
            java.util.Map<
                            java.time.LocalDate,
                            com.exchange.platform.research.service.support.TradingDayWindow.Day>
                    days = calendars.read(date, false);
            LocalDate effective = window.lastOnOrBefore(date, days);
            if (time.toInstant().isBefore(window.cutover(effective))) {
                effective = days.get(effective).previousTradingDate();
            }
            if (effective == null || days.get(effective) == null) {
                throw new BusinessException(50301, "历史估值日历缺失");
            }
            for (AccountPosition p : rows) {
                boolean close =
                        time.toLocalTime().isBefore(LocalTime.of(9, 15))
                                || date.isAfter(effective)
                                || !time
                                        .toLocalTime()
                                        .isBefore(LocalTime.of(15, 0));
                com.exchange.platform.data.client.dto.AccountMarketResult quote =
                        market.evaluate(
                                p.getAssetCode(),
                                effective,
                                days.get(effective).previousTradingDate(),
                                time.toInstant(),
                                close);
                String price =
                        close && quote.sourceDate().equals(effective)
                                ? quote.close()
                                : quote.referencePrice();
                BigDecimal value =
                        p.getQuantity()
                                .multiply(new BigDecimal(price))
                                .setScale(2, RoundingMode.HALF_EVEN);
                values.put(p.getAssetCode(), value);
                total = total.add(value);
            }
        }
        BigDecimal allocated = BigDecimal.ZERO;
        for (AccountPosition p : rows) {
            BigDecimal weight =
                    total.signum() == 0
                            ? BigDecimal.ZERO
                            : values.get(p.getAssetCode()).divide(total, 18, RoundingMode.DOWN);
            allocated = allocated.add(weight);
            // Cost/quantity are original H facts; holding duration comes from the earliest actual
            // fill, not last target.
            int days = holdingDays(p, time.toLocalDate());
            holdings.putObject(p.getAssetCode())
                    .put("weight", weight.toPlainString())
                    .put("holdingDays", days)
                    .put("quantity", p.getQuantity().toPlainString())
                    .put("cost", p.getAverageCost().toPlainString());
        }
        state.put("cashWeight", BigDecimal.ONE.subtract(allocated).toPlainString());
        state.put("availableAmount", a.getCash().subtract(a.getFrozen()).toPlainString());
        state.put(
                "netValue",
                a.getShares().signum() == 0
                        ? "1"
                        : total.divide(a.getShares(), 18, RoundingMode.HALF_EVEN).toPlainString());
        return state;
    }

    /** 读取实际正持仓，稳定按证券身份排列。 */
    public List<AccountPosition> holdings(String id) {
        return positions.selectList(
                new QueryWrapper<AccountPosition>()
                        .eq("account_id", id)
                        .gt("quantity", BigDecimal.ZERO)
                        .orderByAsc("asset_code"));
    }

    /** 沿原成交跨零恢复当前持有起点，缺失事实或日历拒绝。 */
    private int holdingDays(AccountPosition p, LocalDate date) {
        java.util.List<com.exchange.platform.research.entity.AccountOrder> history =
                orders.selectList(
                        new QueryWrapper<AccountOrder>()
                                .eq("account_id", p.getAccountId())
                                .eq("asset_code", p.getAssetCode())
                                .eq("status", "FILLED")
                                .orderByAsc("effective_date", "processed_at", "id"));
        LocalDate since = null;
        for (AccountOrder order : history) {
            try {
                JsonNode result = json.readTree(order.getResultJson());
                if ("BUY".equals(order.getSide())
                        && new BigDecimal(result.path("plan").path("positionBefore").asText())
                                        .signum()
                                == 0) {
                    since = order.getEffectiveDate();
                }
                if (new BigDecimal(result.path("result").path("positionAfter").asText()).signum()
                        == 0) {
                    since = null;
                }
            } catch (java.io.IOException | NumberFormatException failure) {
                throw new IllegalStateException("H原持仓取得日证据不完整", failure);
            }
        }
        if (since == null) {
            throw new BusinessException(50301, "H持仓缺少原取得事实");
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(since, date) > 24900) {
            throw new BusinessException(50301, "持有时长超过原回测计划读取边界");
        }
        if (!since.isBefore(date)) {
            return 0;
        }
        int count = 0;
        java.util.Map<
                        java.time.LocalDate,
                        com.exchange.platform.research.service.support.TradingDayWindow.Day>
                calendar = calendars.readRange(since.plusDays(1), date);
        for (LocalDate cursor = since.plusDays(1);
                !cursor.isAfter(date);
                cursor = cursor.plusDays(1)) {
            com.exchange.platform.research.service.support.TradingDayWindow.Day day =
                    calendar.get(cursor);
            if (day == null) {
                throw new BusinessException(50301, "持有时长日历不完整");
            }
            if (day.open()) {
                count++;
            }
        }
        return count;
    }

    /** S读/提交只验证本地原修订和时钟，不远程取数。 */
    public JsonNode read(StrategyInstance i, LocalDateTime time, boolean lock) {
        // No reverse S acquisition here: S holds instance/event/run/identity first, then H
        // account/binding.
        HistoricalBinding before = binding(i.getExecutionObjectId(), false);
        HistoricalContext c = context(before);
        Account a = lock ? accountAvailable(c, i.getExecutionObjectId()) : account(c, i.getExecutionObjectId(), false);
        HistoricalBinding b = lock
                ? StrategyArtifactLocks.available(() -> bindings.lockAvailable(i.getExecutionObjectId()))
                : binding(i.getExecutionObjectId(), false);
        if (b == null) {
            throw new BusinessException(40401, "历史策略绑定不存在");
        }
        if (!Boolean.TRUE.equals(b.getActive())
                || !i.getEnvironmentAttemptId().equals(b.getAttemptId())
                || !i.getStrategyId().equals(b.getStrategyId())
                || !i.getVersionId().equals(b.getVersionId())
                || !time.equals(b.getLogicalTime())
                || !Objects.equals(a.getVersion(), b.getAccountVersion())
                || b.getInstanceId() != null && !i.getId().equals(b.getInstanceId())) {
            throw new BusinessException(40901, "历史绑定、时钟或实际资产修订已变化");
        }
        if (lock && b.getInstanceId() == null) {
            b.setInstanceId(i.getId());
            bindings.updateById(b);
        }
        try {
            return json.readTree(b.getStateJson());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
