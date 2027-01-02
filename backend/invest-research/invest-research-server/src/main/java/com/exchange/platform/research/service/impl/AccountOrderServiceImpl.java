package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.AccountActionPlan;
import com.exchange.platform.data.client.dto.AccountActionResult;
import com.exchange.platform.data.client.dto.AccountMarketResult;
import com.exchange.platform.data.client.dto.AccountTradePlan;
import com.exchange.platform.data.client.dto.AccountTradeResult;
import com.exchange.platform.research.api.request.AccountOrderRequest;
import com.exchange.platform.research.api.response.*;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.AccountOrderService;
import com.exchange.platform.research.service.AccountService;
import com.exchange.platform.research.service.support.*;
import com.exchange.platform.research.service.support.AccountAccountingHistory;
import com.exchange.platform.research.service.support.TradingDayWindow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.HexFormat;
import java.util.Map;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** H订单/持仓事务；账户行锁串行化同户现金、订单及数量成本。 */
@Service
public class AccountOrderServiceImpl implements AccountOrderService {
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private final AccountMapper accounts;
    private final AccountOrderMapper orders;
    private final AccountPositionMapper positions;
    private final AccountActionMapper actions;
    private final AccountExecutionMapper executions;
    private final AccountAccountingHistory accountingHistory;
    private final AccountSnapshotHeadMapper snapshotHeads;
    private final AccountService accountService;
    private final PortfolioMemberResolver stocks;
    private final AccountMarketData market;
    private final PublishedTradingCalendar calendars;
    private final TradingDayWindow window;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final Clock clock;
    private final String owner;
    private final TransactionTemplate transactions;
    private final BigDecimal fee;

    /** 注入H核算及同事务快照失效标记，不改变既有成交/权益算法。 */
    public AccountOrderServiceImpl(
            AccountMapper accounts,
            AccountOrderMapper orders,
            AccountPositionMapper positions,
            AccountActionMapper actions,
            AccountExecutionMapper executions,
            AccountSnapshotHeadMapper snapshotHeads,
            AccountAccountingHistory accountingHistory,
            AccountService accountService,
            PortfolioMemberResolver stocks,
            AccountMarketData market,
            PublishedTradingCalendar calendars,
            TradingDayWindow window,
            DataServiceClient python,
            ObjectMapper json,
            Clock clock,
            PlatformTransactionManager manager,
            @Value("${account.owner-id:PERSONAL}") String owner,
            @Value("${account.trade.fee:0.00}") String fee) {
        this.accounts = accounts;
        this.orders = orders;
        this.positions = positions;
        this.actions = actions;
        this.executions = executions;
        this.snapshotHeads = snapshotHeads;
        this.accountingHistory = accountingHistory;
        this.accountService = accountService;
        this.stocks = stocks;
        this.market = market;
        this.calendars = calendars;
        this.window = window;
        this.python = python;
        this.json = json;
        this.clock = clock;
        this.owner = owner;
        this.fee = new BigDecimal(fee);
        if (this.fee.signum() < 0 || this.fee.scale() > 2) {
            throw new IllegalArgumentException("invalid account trade fee");
        }
        this.transactions = new TransactionTemplate(manager);
    }

    @Override
    public AccountOrderPreviewView preview(String accountId, AccountOrderRequest request) {
        Account account = dailyAccount(accountId, false);
        manual(account);
        return preview(account, request, null);
    }

    private AccountOrderPreviewView preview(
            Account account,
            AccountOrderRequest request,
            AccountService.HistoricalContext context) {
        return preview(account, request, context, null);
    }

    /** 只有已采用的到期H方案可以指定原生效日；新请求一律严格下一窗口。 */
    private AccountOrderPreviewView preview(
            Account account,
            AccountOrderRequest request,
            AccountService.HistoricalContext context,
            LocalDate planDate) {
        String side = side(request.side());
        BigDecimal quantity = quantity(request.quantity(), side);
        String code = stockCode(request.assetCode());
        Instant submitted = instant(context);
        LocalDate today = submitted.atZone(TradingDayWindow.ZONE).toLocalDate();
        Map<
                        LocalDate,
                        TradingDayWindow.Day>
                calendar = calendars.read(today, true);
        LocalDate effective = planDate == null ? window.next(submitted, calendar) : planDate;
        TradingDayWindow.Day day =
                calendar.get(effective);
        if (day == null || day.previousTradingDate() == null) {
            throw new BusinessException(50301, "交易日历缺少前一交易日");
        }
        String name = stocks.resolveAt(MarketAssetType.STOCK, code, effective).assetName();
        Instant visible = submitted;
        AccountMarketResult quote =
                market.evaluate(code, effective, day.previousTradingDate(), visible, false);
        BigDecimal price = decimal(quote.referencePrice());
        BigDecimal required =
                "BUY".equals(side)
                        ? price.multiply(quantity)
                                .setScale(2, RoundingMode.HALF_EVEN)
                                .add(fee)
                        : ZERO;
        AccountPosition position = position(account.getId(), code);
        BigDecimal availableQuantity =
                position == null
                        ? ZERO
                        : position.getQuantity().subtract(position.getFrozenQuantity());
        if ("SELL".equals(side) && availableQuantity.compareTo(quantity) < 0) {
            throw new BusinessException(40001, "可卖持仓不足");
        }
        if (required.compareTo(buyingPower(account)) > 0) {
            throw new BusinessException(40001, "可用现金不足");
        }
        String priceText = quote.referencePrice();
        String requiredText = money(required);
        return new AccountOrderPreviewView(
                code,
                name,
                side,
                quantity.toPlainString(),
                effective.toString(),
                priceText,
                money(fee),
                requiredText,
                money(account.getCash().subtract(account.getFrozen())),
                availableQuantity.toPlainString(),
                previewFingerprint(
                        account.getVersion(),
                        code,
                        side,
                        quantity.toPlainString(),
                        effective.toString(),
                        priceText,
                        requiredText));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountOrderView submit(String accountId, AccountOrderRequest request) {
        return submit(accountId, request, null);
    }

    private AccountOrderView submit(
            String accountId,
            AccountOrderRequest request,
            AccountService.HistoricalContext context) {
        return submit(accountId, request, context, null);
    }

    /** 原委托身份、预留及成交算法共享，方案资格由显式受信入口复核。 */
    private AccountOrderView submit(
            String accountId,
            AccountOrderRequest request,
            AccountService.HistoricalContext context,
            LocalDate planDate) {
        Account account = executionAccount(accountId, true, context);
        if (context == null && planDate == null) {
            manual(account);
        }
        String eventId = identity(request.eventId());
        String payload =
                encode(
                        List.of(
                                stockCode(request.assetCode()),
                                side(request.side()),
                                quantity(request.quantity(), request.side())
                                        .stripTrailingZeros()
                                        .toPlainString()));
        // 当前读可观察并发先提交的原委托，避免重复创建第二个预留。
        AccountOrder existing =
                orders.selectOne(
                        new QueryWrapper<AccountOrder>()
                                .eq("account_id", accountId)
                                .eq("event_id", eventId));
        if (existing != null) {
            if (!payload.equals(existing.getPayload())) {
                throw new BusinessException(40901, "同一委托身份内容不同");
            }
            return view(existing);
        }
        if (!"ENABLED".equals(account.getStatus())) {
            throw new BusinessException(40901, "账户已停用");
        }
        synchronize(accountId, context);
        account = executionAccount(accountId, true, context);
        if (!"ENABLED".equals(account.getStatus())) {
            throw new BusinessException(40901, "账户已停用");
        }
        // synchronize may apply due orders/actions and advance the account version. Validate
        // against that locked, current state so an old preview cannot cross the cutover.
        if (request.version() == null || !request.version().equals(account.getVersion())) {
            throw new BusinessException(40902, "账户已变化，请刷新后重试");
        }
        AccountOrderPreviewView preview = preview(account, request, context, planDate);
        if (request.previewFingerprint() == null
                || !request.previewFingerprint().equals(preview.fingerprint())) {
            throw new BusinessException(40902, "行情或生效日已变化，请重新预览");
        }
        AccountOrder order = new AccountOrder();
        order.setId(IdGenerator.generate("HORD"));
        order.setAccountId(accountId);
        order.setEventId(eventId);
        order.setPayload(payload);
        order.setAssetCode(preview.assetCode());
        order.setAssetName(preview.assetName());
        order.setSide(preview.side());
        order.setQuantity(new BigDecimal(preview.quantity()));
        order.setStatus("PENDING");
        order.setEffectiveDate(LocalDate.parse(preview.effectiveDate()));
        BigDecimal reserved =
                new BigDecimal(preview.requiredCash())
                        .min(account.getCash().subtract(account.getFrozen()));
        order.setReservedCash(reserved);
        order.setFee(fee);
        order.setReferencePrice(new BigDecimal(preview.referencePrice()));
        order.setPreviewJson(encode(preview));
        order.setSubmittedAt(utc(instant(context)));
        try {
            orders.insert(order);
        } catch (DuplicateKeyException failure) {
            AccountOrder winner =
                    orders.selectOne(
                            new QueryWrapper<AccountOrder>()
                                    .eq("account_id", accountId)
                                    .eq("event_id", eventId));
            if (winner != null && payload.equals(winner.getPayload())) {
                return view(winner);
            }
            throw new BusinessException(40901, "委托身份已经使用");
        }
        if ("BUY".equals(order.getSide())) {
            if (reserved.signum() > 0) {
                reserve(
                        context,
                        accountId,
                        reservationEvent(eventId, "R"),
                        order.getId(),
                        money(reserved));
            }
        } else {
            AccountPosition holding = position(accountId, order.getAssetCode());
            holding.setFrozenQuantity(holding.getFrozenQuantity().add(order.getQuantity()));
            positions.updateById(holding);
        }
        bump(accountId, context);
        return view(order);
    }

    private String previewFingerprint(
            long version,
            String code,
            String side,
            String quantity,
            String effectiveDate,
            String price,
            String requiredCash) {
        String value =
                String.join(
                        "|",
                        Long.toString(version),
                        code,
                        side,
                        quantity,
                        effectiveDate,
                        price,
                        money(fee),
                        requiredCash);
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountOrderView cancel(String accountId, String eventId) {
        Account account = dailyAccount(accountId, true);
        manual(account);
        AccountOrder order =
                orders.selectOne(
                        new QueryWrapper<AccountOrder>()
                                .eq("account_id", accountId)
                                .eq("event_id", identity(eventId)));
        if (order == null) {
            throw new BusinessException(40401, "委托不存在");
        }
        if ("CANCELLED".equals(order.getStatus())) {
            return view(order);
        }
        if (!"PENDING".equals(order.getStatus())) {
            throw new BusinessException(40901, "委托已处理，不能取消");
        }
        if ("BUY".equals(order.getSide())) {
            if (order.getReservedCash().signum() > 0) {
                accountService.release(
                        accountId, reservationEvent(order.getEventId(), "C"), order.getId());
            }
        } else {
            AccountPosition position = position(accountId, order.getAssetCode());
            position.setFrozenQuantity(position.getFrozenQuantity().subtract(order.getQuantity()));
            positions.updateById(position);
        }
        if (!clock.instant().isBefore(window.cutover(order.getEffectiveDate()))) {
            throw new BusinessException(40901, "委托已到生效窗口，不能取消");
        }
        order.setStatus("CANCELLED");
        order.setProcessedAt(now());
        orders.updateById(order);
        bump(accountId);
        return view(order);
    }

    @Override
    public PageResult<AccountOrderView> orders(String accountId, int pageNo, int pageSize) {
        dailyAccount(accountId, false);
        paging(pageNo, pageSize);
        Page<AccountOrder> page =
                orders.selectPage(
                        new Page<>(pageNo, pageSize),
                        new QueryWrapper<AccountOrder>()
                                .eq("account_id", accountId)
                                .orderByDesc("submitted_at", "id"));
        return new PageResult<>(
                pageNo,
                pageSize,
                page.getTotal(),
                page.getRecords().stream().map(this::view).toList());
    }

    @Override
    public PageResult<AccountPositionView> positions(String accountId, int pageNo, int pageSize) {
        dailyAccount(accountId, false);
        paging(pageNo, pageSize);
        Page<AccountPosition> page =
                positions.selectPage(
                        new Page<>(pageNo, pageSize),
                        new QueryWrapper<AccountPosition>()
                                .eq("account_id", accountId)
                                .gt("quantity", ZERO)
                                .orderByAsc("asset_code"));
        if (page.getRecords().isEmpty()) {
            return new PageResult<>(pageNo, pageSize, page.getTotal(), List.of());
        }
        Instant visibleAt = clock.instant();
        ZonedDateTime local = visibleAt.atZone(TradingDayWindow.ZONE);
        LocalDate today = local.toLocalDate();
        boolean beforeCutover = local.toLocalTime().isBefore(LocalTime.of(9, 15));
        LocalDate anchor = beforeCutover ? today.minusDays(1) : today;
        Map<
                        LocalDate,
                        TradingDayWindow.Day>
                calendar = calendars.read(anchor, false);
        LocalDate effectiveDate = window.lastOnOrBefore(anchor, calendar);
        TradingDayWindow.Day day =
                calendar.get(effectiveDate);
        if (day == null || day.previousTradingDate() == null) {
            throw new BusinessException(50301, "持仓估值交易日链不完整");
        }
        boolean useClose =
                beforeCutover
                        || today.isAfter(effectiveDate)
                        || today.equals(effectiveDate)
                                && !local.toLocalTime().isBefore(LocalTime.of(15, 0));
        List<AccountPositionView> rows =
                page.getRecords().stream()
                        .map(
                                position -> {
                                    try {
                                        AccountMarketResult
                                                quote =
                                                        market.evaluate(
                                                                position.getAssetCode(),
                                                                effectiveDate,
                                                                day.previousTradingDate(),
                                                                visibleAt,
                                                                useClose);
                                        String price =
                                                useClose && quote.sourceDate().equals(effectiveDate)
                                                        ? quote.close()
                                                        : quote.referencePrice();
                                        BigDecimal value =
                                                position.getQuantity()
                                                        .multiply(decimal(price))
                                                        .setScale(
                                                                2,
                                                                RoundingMode.HALF_EVEN);
                                        BigDecimal cost =
                                                position.getQuantity()
                                                        .multiply(position.getAverageCost())
                                                        .setScale(
                                                                2,
                                                                RoundingMode.HALF_EVEN);
                                        return new AccountPositionView(
                                                position.getAssetCode(),
                                                position.getAssetName(),
                                                position.getQuantity().toPlainString(),
                                                position.getQuantity()
                                                        .subtract(position.getFrozenQuantity())
                                                        .toPlainString(),
                                                position.getAverageCost().toPlainString(),
                                                money(cost),
                                                money(position.getRealizedPnl()),
                                                money(position.getFees()),
                                                price,
                                                money(value),
                                                money(value.subtract(cost)),
                                                quote.sourceDate().toString(),
                                                quote.suspended()
                                                        ? "SUSPENDED_USING_LAST_CLOSE"
                                                        : "VALUED");
                                    } catch (RuntimeException failure) {
                                        return new AccountPositionView(
                                                position.getAssetCode(),
                                                position.getAssetName(),
                                                position.getQuantity().toPlainString(),
                                                position.getQuantity()
                                                        .subtract(position.getFrozenQuantity())
                                                        .toPlainString(),
                                                position.getAverageCost().toPlainString(),
                                                money(
                                                        position.getQuantity()
                                                                .multiply(
                                                                        position.getAverageCost())),
                                                money(position.getRealizedPnl()),
                                                money(position.getFees()),
                                                null,
                                                null,
                                                null,
                                                null,
                                                "MISSING_PRICE");
                                    }
                                })
                        .toList();
        return new PageResult<>(pageNo, pageSize, page.getTotal(), rows);
    }

    @Override
    public PageResult<AccountCorporateActionView> corporateActions(
            String accountId, int pageNo, int pageSize) {
        dailyAccount(accountId, false);
        paging(pageNo, pageSize);
        Page<AccountAction> page =
                actions.selectPage(
                        new Page<>(pageNo, pageSize),
                        new QueryWrapper<AccountAction>()
                                .eq("account_id", accountId)
                                .orderByDesc("ex_date", "created_at"));
        return new PageResult<>(
                pageNo,
                pageSize,
                page.getTotal(),
                page.getRecords().stream()
                        .map(
                                action ->
                                        new AccountCorporateActionView(
                                                action.getId(),
                                                action.getAssetCode(),
                                                action.getSourceKey(),
                                                action.getExDate().toString(),
                                                action.getSourceJson(),
                                                action.getResultJson(),
                                                iso(action.getCreatedAt())))
                        .toList());
    }

    @Override
    public int processDueOrders() {
        List<Account> candidates =
                accounts.selectList(
                        new QueryWrapper<Account>()
                                .eq("owner_id", owner)
                                .eq("account_type", "DAILY"));
        int filled = 0;
        for (Account account : candidates) {
            try {
                int before =
                        Math.toIntExact(
                                orders.selectCount(
                                        new QueryWrapper<AccountOrder>()
                                                .eq("account_id", account.getId())
                                                .eq("status", "FILLED")));
                transactions.executeWithoutResult(status -> synchronize(account.getId()));
                int after =
                        Math.toIntExact(
                                orders.selectCount(
                                        new QueryWrapper<AccountOrder>()
                                                .eq("account_id", account.getId())
                                                .eq("status", "FILLED")));
                filled += after - before;
            } catch (RuntimeException failure) {
                LoggerFactory.getLogger(getClass())
                        .warn(
                                "H account securities sync deferred for account {}: {}",
                                account.getId(),
                                failure.getMessage());
                String diagnostic =
                        failure.getMessage() == null
                                ? failure.getClass().getSimpleName()
                                : failure.getMessage();
                if (diagnostic.length() > 1000) {
                    diagnostic = diagnostic.substring(0, 1000);
                }
                String savedDiagnostic = diagnostic;
                String failedAccountId = account.getId();
                // The failed account transaction has rolled back. Save a visible, retryable
                // diagnostic separately; a later scheduler pass may still complete the order.
                transactions.executeWithoutResult(
                        status ->
                                orders.update(
                                        null,
                                        new UpdateWrapper<
                                                        AccountOrder>()
                                                .eq("account_id", failedAccountId)
                                                .eq("status", "PENDING")
                                                .set("diagnostic", savedDiagnostic)));
                transactions.executeWithoutResult(
                        status -> {
                            Account current = accounts.lockById(failedAccountId);
                            if (current == null) {
                                return;
                            }
                            current.setSecuritiesDiagnostic(savedDiagnostic);
                            accounts.replace(current);
                        });
            }
        }
        return filled;
    }

    /** 单账户行锁保护完整日顺序；调用本方法的外部事务也包含最终资金流。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void synchronize(String accountId) {
        synchronize(accountId, null);
    }

    /** 日终补算最多推进到目标交易日，不受重试当天影响。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void synchronizeThrough(String accountId, LocalDate through) {
        synchronize(accountId, null, through);
    }

    private void synchronize(String accountId, AccountService.HistoricalContext context) {
        synchronize(accountId, context, null);
    }

    private void synchronize(String accountId, AccountService.HistoricalContext context, LocalDate through) {
        Account account = executionAccount(accountId, true, context);
        if (account.getSecuritiesDiagnostic() != null) {
            account.setSecuritiesDiagnostic(null);
            accounts.replace(account);
        }
        List<AccountOrder> pending =
                orders.selectList(
                        new QueryWrapper<AccountOrder>()
                                .eq("account_id", accountId)
                                .eq("status", "PENDING")
                                .orderByAsc("effective_date", "submitted_at", "id"));
        if (pending.isEmpty()
                && positions.selectCount(
                                new QueryWrapper<AccountPosition>()
                                        .eq("account_id", accountId)
                                        .gt("quantity", ZERO))
                        == 0) {
            return;
        }
        LocalDate today = through == null ? instant(context).atZone(TradingDayWindow.ZONE).toLocalDate() : through;
        Map<LocalDate, TradingDayWindow.Day> days = calendars.read(today, false);
        LocalDate last = window.lastOnOrBefore(today, days);
        if (instant(context).isBefore(window.cutover(last))) {
            TradingDayWindow.Day day = days.get(last);
            if (day == null || day.previousTradingDate() == null) {
                throw new BusinessException(50301, "证券窗口日历不完整");
            }
            last = day.previousTradingDate();
        }
        LocalDate start =
                account.getSecuritiesDate() == null
                        ? null
                        : account.getSecuritiesDate().plusDays(1);
        for (AccountOrder order : pending) {
            if (start == null || order.getEffectiveDate().isBefore(start)) {
                start = order.getEffectiveDate();
            }
        }
        if (start == null || start.isAfter(last)) {
            return;
        }
        if (ChronoUnit.DAYS.between(start, last) >= TradingDayWindow.MAX_DAYS) {
            throw new BusinessException(50301, "证券补齐跨度超过已验证日历窗口");
        }
        for (LocalDate date = start; !date.isAfter(last); date = date.plusDays(1)) {
            TradingDayWindow.Day day =
                    days.get(date);
            if (day == null) {
                throw new BusinessException(50301, "证券补齐交易日历缺失");
            }
            if (!day.open()) {
                continue;
            }
            account = executionAccount(accountId, true, context);
            if (account.getSecuritiesDate() == null || date.isAfter(account.getSecuritiesDate())) {
                applyActions(account, date, day.previousTradingDate(), context);
            }
            final LocalDate processingDate = date;
            List<AccountOrder> batch =
                    pending.stream()
                            .filter(order -> processingDate.equals(order.getEffectiveDate()))
                            .sorted(
                                    Comparator.comparingInt(
                                                    (AccountOrder order) ->
                                                            "SELL".equals(order.getSide()) ? 0 : 1)
                                            .thenComparing(AccountOrder::getSubmittedAt)
                                            .thenComparing(AccountOrder::getId))
                            .toList();
            for (AccountOrder order : batch) {
                processOne(order.getId(), context);
            }
            account = executionAccount(accountId, true, context);
            account.setSecuritiesDate(date);
            accounts.replace(account);
            if (context == null) {
                accountingHistory.capture(accountId, date);
            }
        }
    }

    /** 对昨日已持有数量应用当日唯一事件，不向当日新买入持仓重复派发权益。 */
    private void applyActions(
            Account account,
            LocalDate date,
            LocalDate previousDate,
            AccountService.HistoricalContext context) {
        if (previousDate == null) {
            throw new BusinessException(50301, "公司行为缺少前一交易日");
        }
        List<AccountPosition> holdings =
                positions.selectList(
                        new QueryWrapper<AccountPosition>()
                                .eq("account_id", account.getId())
                                .gt("quantity", ZERO)
                                .orderByAsc("asset_code"));
        for (AccountPosition position : holdings) {
            AccountMarketResult quote =
                    market.evaluate(
                            position.getAssetCode(),
                            date,
                            previousDate,
                            window.cutover(date),
                            false);
            for (Map<String, Object> raw : quote.events()) {
                String sourceKey =
                        actionKey(
                                position.getAssetCode(), String.valueOf(raw.get("end_date")), date);
                AccountAction prior =
                        actions.selectOne(
                                new QueryWrapper<AccountAction>()
                                        .eq("account_id", account.getId())
                                        .eq("source_key", sourceKey));
                if (prior != null) {
                    if (!prior.getSourceJson().equals(encode(raw))) {
                        throw new BusinessException(40901, "已应用权益来源更正冲突");
                    }
                    continue;
                }
                BigDecimal dividendPerShare = decimal(String.valueOf(raw.get("cash_div_tax")));
                BigDecimal stockPerShare = decimal(String.valueOf(raw.get("stk_div")));
                BigDecimal priorClose =
                        decimal(quote.referencePrice())
                                .multiply(BigDecimal.ONE.add(stockPerShare))
                                .add(dividendPerShare)
                                .setScale(18, RoundingMode.HALF_EVEN);
                AccountActionPlan plan =
                        new AccountActionPlan(
                                1,
                                date,
                                position.getQuantity().toPlainString(),
                                position.getAverageCost().toPlainString(),
                                priorClose.toPlainString(),
                                String.valueOf(raw.get("cash_div_tax")),
                                String.valueOf(raw.get("stk_div")));
                AccountActionResult result = python.evaluateAccountAction(plan);
                if (result == null
                        || result.schemaVersion() != 1
                        || !"h-accounting-v1".equals(result.calculationVersion())) {
                    throw new BusinessException(50301, "公司行为计算版本无效");
                }
                BigDecimal expected =
                        position.getQuantity()
                                .multiply(decimal(String.valueOf(raw.get("cash_div_tax"))))
                                .setScale(2, RoundingMode.HALF_EVEN);
                BigDecimal ratio = BigDecimal.ONE.add(decimal(String.valueOf(raw.get("stk_div"))));
                BigDecimal expectedPosition =
                        position.getQuantity()
                                .multiply(ratio)
                                .setScale(18, RoundingMode.HALF_EVEN);
                BigDecimal expectedCost =
                        position.getAverageCost()
                                .divide(ratio, 18, RoundingMode.HALF_EVEN);
                BigDecimal expectedReference = decimal(quote.referencePrice());
                if (decimal(result.cashCredit()).compareTo(expected) != 0
                        || decimal(result.positionAfter()).compareTo(expectedPosition) != 0
                        || decimal(result.averageCostAfter()).compareTo(expectedCost) != 0
                        || decimal(result.referencePrice()).compareTo(expectedReference) != 0) {
                    throw new BusinessException(50301, "公司行为核算结果与输入事实不一致");
                }
                if (expected.signum() > 0) {
                    credit(
                            context,
                            account.getId(),
                            reservationEvent(sourceKey, "A"),
                            sourceKey,
                            money(expected),
                            "DIVIDEND");
                }
                position.setQuantity(decimal(result.positionAfter()));
                position.setAverageCost(decimal(result.averageCostAfter()));
                positions.updateById(position);
                AccountAction action = new AccountAction();
                action.setId(IdGenerator.generate("HACT"));
                action.setAccountId(account.getId());
                action.setAssetCode(position.getAssetCode());
                action.setSourceKey(sourceKey);
                action.setExDate(date);
                action.setSourceJson(encode(raw));
                action.setResultJson(
                        encode(Map.of("plan", plan, "result", result, "market", quote)));
                action.setCreatedAt(utc(instant(context)));
                actions.insert(action);
                bump(account.getId(), context);
            }
        }
    }

    private boolean processOne(String id, AccountService.HistoricalContext context) {
        AccountOrder order = orders.selectById(id);
        if (order == null || !"PENDING".equals(order.getStatus())) {
            return false;
        }
        Account account = executionAccount(order.getAccountId(), true, context);
        order = orders.selectById(id);
        if (!"PENDING".equals(order.getStatus())
                || instant(context).isBefore(window.cutover(order.getEffectiveDate()))) {
            return false;
        }
        if (!"ENABLED".equals(account.getStatus())) {
            reject(order, position(order.getAccountId(), order.getAssetCode()), context);
            return true;
        }
        Map<
                        LocalDate,
                        TradingDayWindow.Day>
                calendar = calendars.read(order.getEffectiveDate(), false);
        TradingDayWindow.Day day =
                calendar.get(order.getEffectiveDate());
        if (day == null || day.previousTradingDate() == null) {
            throw new BusinessException(50301, "交易日历缺少前一交易日");
        }
        AccountMarketResult quote =
                market.evaluate(
                        order.getAssetCode(),
                        order.getEffectiveDate(),
                        day.previousTradingDate(),
                        window.cutover(order.getEffectiveDate()),
                        false);
        if (context == null && "STRATEGY".equals(account.getManagementMode())
                && order.getEventId().startsWith("H09:")
                && new BigDecimal(quote.referencePrice()).compareTo(order.getReferencePrice()) != 0) {
            throw new BusinessException(40901, "方案成交参考价已变化，请重新预览");
        }
        AccountPosition position = position(order.getAccountId(), order.getAssetCode());
        boolean newPosition = position == null;
        BigDecimal quantityBefore = position == null ? ZERO : position.getQuantity();
        BigDecimal costBefore = position == null ? ZERO : position.getAverageCost();
        BigDecimal frozenBefore = position == null ? ZERO : position.getFrozenQuantity();
        BigDecimal available =
                account.getCash().subtract(account.getFrozen()).add(order.getReservedCash());
        AccountTradePlan plan =
                new AccountTradePlan(
                        1,
                        order.getSide(),
                        order.getQuantity().stripTrailingZeros().toPlainString(),
                        quote.referencePrice(),
                        money(order.getFee()),
                        money(account.getCash()),
                        quantityBefore.toPlainString(),
                        money(available),
                        costBefore.toPlainString());
        AccountTradeResult result;
        try {
            result = python.evaluateAccountTrade(plan);
            if (result == null
                    || result.schemaVersion() != 1
                    || !"h-accounting-v1".equals(result.calculationVersion())) {
                throw new IllegalArgumentException("invalid trade calculation result");
            }
            verifyTrade(plan, result);
        } catch (RuntimeException failure) {
            if (failure instanceof BusinessException business && business.getCode() == 50301
                    || failure instanceof FeignException remote && remote.status() != 422) {
                throw new BusinessException(50301, "成交核算服务暂不可用，委托保留待重试");
            }
            reject(order, position, context);
            return true;
        }
        String settlement = money(decimal(result.cashDelta()).abs());
        if ("BUY".equals(order.getSide())) {
            String reservation = order.getId();
            if (order.getReservedCash().compareTo(decimal(settlement)) < 0) {
                if (order.getReservedCash().signum() > 0) {
                    release(
                            context,
                            order.getAccountId(),
                            reservationEvent(order.getEventId(), "T"),
                            reservation);
                }
                reservation = order.getId() + "-F";
                reserve(
                        context,
                        order.getAccountId(),
                        reservationEvent(order.getEventId(), "F"),
                        reservation,
                        settlement);
            }
            settle(
                    context,
                    order.getAccountId(),
                    reservationEvent(order.getEventId(), "S"),
                    reservation,
                    settlement);
        } else {
            if (position == null || frozenBefore.compareTo(order.getQuantity()) < 0) {
                throw new IllegalStateException("卖出冻结份额丢失");
            }
            if (decimal(result.cashDelta()).signum() > 0) {
                credit(
                        context,
                        order.getAccountId(),
                        reservationEvent(order.getEventId(), "P"),
                        order.getId(),
                        settlement,
                        "TRADE_PROCEEDS");
            }
            position.setFrozenQuantity(frozenBefore.subtract(order.getQuantity()));
        }
        if (position == null) {
            position = new AccountPosition();
            position.setId(IdGenerator.generate("HPOS"));
            position.setAccountId(order.getAccountId());
            position.setAssetCode(order.getAssetCode());
            position.setAssetName(order.getAssetName());
            position.setFrozenQuantity(ZERO);
            position.setRealizedPnl(ZERO);
            position.setFees(ZERO);
            position.setQuantity(ZERO);
            position.setAverageCost(ZERO);
        }
        position.setQuantity(new BigDecimal(result.positionAfter()));
        position.setAverageCost(new BigDecimal(result.averageCostAfter()));
        position.setRealizedPnl(
                position.getRealizedPnl().add(new BigDecimal(result.realizedPnl())));
        position.setFees(position.getFees().add(order.getFee()));
        if (newPosition) {
            positions.insert(position);
        } else {
            positions.updateById(position);
        }
        account = executionAccount(order.getAccountId(), true, context);
        account.setValuationKind("SECURITIES");
        account.setSecuritiesDate(order.getEffectiveDate());
        if (accounts.replace(account) != 1) {
            throw new IllegalStateException("证券估值状态更新失败");
        }
        order.setStatus("FILLED");
        order.setDiagnostic(null);
        order.setReferencePrice(decimal(quote.referencePrice()));
        order.setResultJson(encode(Map.of("plan", plan, "result", result, "market", quote)));
        order.setProcessedAt(utc(instant(context)));
        orders.update(
                null,
                new UpdateWrapper<AccountOrder>()
                        .eq("id", order.getId())
                        .set("status", "FILLED")
                        .set("diagnostic", null)
                        .set("reference_price", order.getReferencePrice())
                        .set("result_json", order.getResultJson())
                        .set("processed_at", order.getProcessedAt()));
        return true;
    }

    private void reject(
            AccountOrder order,
            AccountPosition position,
            AccountService.HistoricalContext context) {
        if ("BUY".equals(order.getSide())) {
            if (order.getReservedCash().signum() > 0) {
                release(
                        context,
                        order.getAccountId(),
                        reservationEvent(order.getEventId(), "X"),
                        order.getId());
            }
        } else {
            if (position != null) {
                position.setFrozenQuantity(
                        position.getFrozenQuantity().subtract(order.getQuantity()));
                positions.updateById(position);
            }
        }
        order.setStatus("REJECTED");
        order.setDiagnostic("参考价、可用资产或计算服务未满足提交条件");
        order.setProcessedAt(utc(instant(context)));
        orders.updateById(order);
    }

    /** Java交叉核对Python十进制结果，错误响应不能改变账本或持仓。 */
    private void verifyTrade(AccountTradePlan plan, AccountTradeResult result) {
        BigDecimal quantity = decimal(plan.quantity());
        BigDecimal price = decimal(plan.price());
        BigDecimal feeValue = decimal(plan.fee());
        BigDecimal priorQuantity = decimal(plan.positionBefore());
        BigDecimal priorCost = decimal(plan.averageCostBefore());
        BigDecimal gross = quantity.multiply(price).setScale(2, RoundingMode.HALF_EVEN);
        BigDecimal delta;
        BigDecimal after;
        BigDecimal cost;
        BigDecimal realized;
        if ("BUY".equals(plan.side())) {
            delta = gross.add(feeValue).negate();
            after = priorQuantity.add(quantity).setScale(18, RoundingMode.HALF_EVEN);
            cost =
                    priorQuantity
                            .multiply(priorCost)
                            .add(gross)
                            .add(feeValue)
                            .divide(after, 18, RoundingMode.HALF_EVEN);
            realized = ZERO;
        } else {
            delta = gross.subtract(feeValue);
            after = priorQuantity.subtract(quantity).setScale(18, RoundingMode.HALF_EVEN);
            cost = after.signum() == 0 ? ZERO : priorCost;
            realized =
                    delta.subtract(quantity.multiply(priorCost))
                            .setScale(2, RoundingMode.HALF_EVEN);
        }
        if (decimal(result.grossAmount()).compareTo(gross) != 0
                || decimal(result.cashDelta()).compareTo(delta) != 0
                || decimal(result.positionAfter()).compareTo(after) != 0
                || decimal(result.averageCostAfter()).compareTo(cost) != 0
                || decimal(result.realizedPnl()).compareTo(realized) != 0) {
            throw new BusinessException(50301, "成交计算结果与输入事实不一致");
        }
    }

    private void paging(int pageNo, int pageSize) {
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(40001, "分页参数不合法");
        }
    }

    private AccountPosition position(String accountId, String code) {
        return positions.selectOne(
                new QueryWrapper<AccountPosition>()
                        .eq("account_id", accountId)
                        .eq("asset_code", code));
    }

    @Override
    /** 可信历史预览沿既有报价和校验，显式传入业务时点。 */
    public AccountOrderPreviewView historicalPreview(
            AccountService.HistoricalContext context, String id, AccountOrderRequest request) {
        Objects.requireNonNull(context);
        return preview(executionAccount(id, false, context), request, context);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    /** 历史委托复用原冻结及幂等事务，普通入口仍有日常守卫。 */
    public AccountOrderView historicalSubmit(
            AccountService.HistoricalContext context, String id, AccountOrderRequest request) {
        Objects.requireNonNull(context);
        return submit(id, request, context);
    }

    @Override
    /** 只为原已采用方案在到期窗口报价，不接受任意历史日期覆盖。 */
    public AccountOrderPreviewView historicalPlanPreview(
            AccountService.HistoricalContext context, String id, String executionId,
            AccountOrderRequest request) {
        Account account = executionAccount(id, false, context);
        return preview(account, request, context, duePlan(context, id, executionId, request));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    /** 账户锁内再次检查原方案，防止新的09:15请求借道当日成交。 */
    public AccountOrderView historicalPlanSubmit(
            AccountService.HistoricalContext context, String id, String executionId,
            AccountOrderRequest request) {
        executionAccount(id, true, context);
        return submit(id, request, context, duePlan(context, id, executionId, request));
    }

    /** 从H保存的采用事实证明本窗口已生效，不能仅凭调用方context放行。 */
    private LocalDate duePlan(AccountService.HistoricalContext context, String id,
            String executionId, AccountOrderRequest request) {
        AccountExecution plan = executions.selectById(executionId);
        if (plan == null || !id.equals(plan.getAccountId())
                || !context.attemptId().equals(plan.getAttemptId())
                || !"ADOPTED".equals(plan.getAdoptionStatus())
                || !"PENDING_WINDOW".equals(plan.getExecutionStatus())
                || plan.getEffectiveDate() == null
                || !context.businessTime().toInstant().equals(window.cutover(plan.getEffectiveDate()))
                || !plan.getDecisionTime().isBefore(plan.getEffectiveDate().atTime(9, 15))
                || !Objects.equals(request.eventId(),
                        "H09:" + executionId + ":" + request.assetCode() + ":" + request.side())) {
            throw new BusinessException(40901, "历史委托缺少本窗口有效的原采用方案");
        }
        return plan.getEffectiveDate();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    /** 历史权益及委托沿原事务同步，不修改全局时钟。 */
    public void historicalSynchronize(AccountService.HistoricalContext context, String id) {
        Objects.requireNonNull(context);
        synchronize(id, context);
    }

    /** 普通调用保留日常守卫，可信调用验证精确历史身份。 */
    private Account executionAccount(
            String id, boolean lock, AccountService.HistoricalContext context) {
        if (context == null) {
            return dailyAccount(id, lock);
        }
        Account account = lock ? accounts.lockById(id) : accounts.selectById(id);
        HistoricalAccountGuard.require(account, context, owner);
        return account;
    }

    /** 从显式历史上下文或原日常Clock取得本次时点。 */
    private Instant instant(AccountService.HistoricalContext context) {
        return context == null ? clock.instant() : context.businessTime().toInstant();
    }

    private LocalDateTime utc(Instant value) {
        return LocalDateTime.ofInstant(value, ZoneOffset.UTC);
    }

    private void reserve(
            AccountService.HistoricalContext c,
            String id,
            String event,
            String related,
            String amount) {
        if (c == null) {
            accountService.reserve(id, event, related, amount);
        } else {
            accountService.historicalFunds(c, id, "RESERVE", event, related, amount, null);
        }
    }

    private void release(
            AccountService.HistoricalContext c, String id, String event, String related) {
        if (c == null) {
            accountService.release(id, event, related);
        } else {
            accountService.historicalFunds(c, id, "RELEASE", event, related, null, null);
        }
    }

    private void settle(
            AccountService.HistoricalContext c,
            String id,
            String event,
            String related,
            String amount) {
        if (c == null) {
            accountService.settle(id, event, related, amount);
        } else {
            accountService.historicalFunds(c, id, "SETTLEMENT", event, related, amount, null);
        }
    }

    private void credit(
            AccountService.HistoricalContext c,
            String id,
            String event,
            String related,
            String amount,
            String type) {
        if (c == null) {
            accountService.creditSecurityCash(id, event, related, amount, type);
        } else {
            accountService.historicalFunds(c, id, "CREDIT", event, related, amount, type);
        }
    }

    /** H strategy plans are the sole trusted daily trade entry; product manual orders remain forbidden. */
    private void manual(Account account) {
        if (!"CUSTOM".equals(account.getManagementMode())) {
            throw new BusinessException(40901, "策略账户不允许自主买卖或取消策略委托");
        }
    }

    @Override
    public AccountOrderPreviewView dailyPlanPreview(String id, String executionId, AccountOrderRequest request) {
        return preview(dailyAccount(id, false), request, null, dailyPlan(id, executionId, request));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountOrderView dailyPlanSubmit(String id, String executionId, AccountOrderRequest request) {
        dailyAccount(id, true);
        return submit(id, request, null, dailyPlan(id, executionId, request));
    }

    /** A product cannot choose a date, original decision, scope, or order identity through this boundary. */
    private LocalDate dailyPlan(String id, String executionId, AccountOrderRequest request) {
        AccountExecution plan = executions.selectById(executionId);
        LocalDateTime time = LocalDateTime.ofInstant(clock.instant(), TradingDayWindow.ZONE);
        if (plan == null || !id.equals(plan.getAccountId())
                || !"STRATEGY".equals(dailyAccount(id, false).getManagementMode())
                || !"ADOPTED".equals(plan.getAdoptionStatus()) || !"READY".equals(plan.getExecutionStatus())
                || !time.toLocalDate().equals(plan.getEffectiveDate()) || time.toLocalTime().isBefore(LocalTime.of(9, 15))
                || !Objects.equals(request.eventId(), "H09:" + executionId + ":" + request.assetCode() + ":" + request.side())) {
            throw new BusinessException(40901, "日常委托缺少本日有效的原采用方案");
        }
        return plan.getEffectiveDate();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelStrategyOrders(String id) {
        cancelStrategyOrders(id, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelStrategyOrders(String id, String executionId) {
        dailyAccount(id, true);
        for (AccountOrder order : orders.selectList(new QueryWrapper<AccountOrder>().eq("account_id", id).eq("status", "PENDING"))) {
            if (executionId != null && !order.getEventId().startsWith("H09:" + executionId + ":")) { continue; }
            if ("BUY".equals(order.getSide()) && order.getReservedCash().signum() > 0) {
                accountService.release(id, reservationEvent(order.getEventId(), "C"), order.getId());
            } else if ("SELL".equals(order.getSide())) {
                AccountPosition p = position(id, order.getAssetCode());
                p.setFrozenQuantity(p.getFrozenQuantity().subtract(order.getQuantity()));
                positions.updateById(p);
            }
            order.setStatus("CANCELLED");
            order.setProcessedAt(now());
            orders.updateById(order);
            bump(id);
        }
    }

    private Account dailyAccount(String id, boolean lock) {
        Account account = lock ? accounts.lockById(id) : accounts.selectById(id);
        if (account == null
                || !owner.equals(account.getOwnerId())
                || !"DAILY".equals(account.getAccountType())
                || !Set.of("CUSTOM", "STRATEGY").contains(account.getManagementMode())) {
            throw new BusinessException(40401, "账户不存在或不属于当前日常范围");
        }
        return account;
    }

    private AccountOrderView view(AccountOrder order) {
        return new AccountOrderView(
                order.getId(),
                order.getEventId(),
                order.getAssetCode(),
                order.getAssetName(),
                order.getSide(),
                order.getQuantity().stripTrailingZeros().toPlainString(),
                order.getStatus(),
                order.getEffectiveDate().toString(),
                order.getReferencePrice().toPlainString(),
                money(order.getFee()),
                money(order.getReservedCash()),
                order.getDiagnostic(),
                iso(order.getSubmittedAt()),
                order.getProcessedAt() == null ? null : iso(order.getProcessedAt()));
    }

    private String side(String value) {
        if (!Set.of("BUY", "SELL").contains(value == null ? "" : value)) {
            throw new BusinessException(40001, "交易方向不合法");
        }
        return value;
    }

    private String stockCode(String value) {
        if (value == null || !value.matches("[0-9]{6}\\.(SH|SZ)")) {
            throw new BusinessException(40001, "请选择有效A股代码");
        }
        return value;
    }

    private BigDecimal quantity(String value, String side) {
        if (value == null
                || !value.matches("(?:0|[1-9][0-9]{0,11})(?:\\.[0-9]{1,18})?")
                || new BigDecimal(value).signum() <= 0) {
            throw new BusinessException(40001, "委托股数格式不合法");
        }
        BigDecimal quantity = new BigDecimal(value);
        if ("BUY".equals(side) && quantity.stripTrailingZeros().scale() > 0) {
            throw new BusinessException(40001, "买入须为整数股");
        }
        return quantity;
    }

    /** 待卖出回款可支持同日买入，实际执行仍校验已到帐可用现金。 */
    private BigDecimal buyingPower(Account account) {
        BigDecimal power = account.getCash().subtract(account.getFrozen());
        List<AccountOrder> pending =
                orders.selectList(
                        new QueryWrapper<AccountOrder>()
                                .eq("account_id", account.getId())
                                .eq("status", "PENDING"));
        for (AccountOrder order : pending) {
            BigDecimal gross =
                    order.getQuantity()
                            .multiply(order.getReferencePrice())
                            .setScale(2, RoundingMode.HALF_EVEN);
            if ("SELL".equals(order.getSide())) {
                power = power.add(gross.subtract(order.getFee()));
            } else {
                power = power.subtract(gross.add(order.getFee()).subtract(order.getReservedCash()));
            }
        }
        return power;
    }

    /** 股份冻结和纯权益也提升账户修订，防止迟到的管理写入覆盖状态。 */
    private void bump(String id) {
        bump(id, null);
    }

    private void bump(String id, AccountService.HistoricalContext context) {
        Account current = executionAccount(id, true, context);
        current.setVersion(current.getVersion() + 1);
        current.setUpdatedAt(now());
        accounts.replace(current);
        if (context == null) {
            snapshotHeads.invalidateState(id, accountingHistory.accountingDate(id, instant(context)),
                    "STATE:" + current.getVersion());
            accountingHistory.changed(id, instant(context));
        }
    }

    private String identity(String value) {
        if (value == null || !value.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}")) {
            throw new BusinessException(40001, "委托身份格式不合法");
        }
        return value;
    }

    private String reservationEvent(String event, String suffix) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest((event + ":" + suffix).getBytes(StandardCharsets.UTF_8));
            return "H" + HexFormat.of().formatHex(digest).substring(0, 63);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private String actionKey(String code, String endDate, LocalDate date) {
        return reservationEvent(code + ":" + endDate + ":" + date, "E");
    }

    private BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }

    private String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_EVEN).toPlainString();
    }

    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("无法保存H原响应", failure);
        }
    }

    private String iso(LocalDateTime time) {
        return time.atOffset(ZoneOffset.UTC)
                .withOffsetSameInstant(ZoneOffset.ofHours(8))
                .toString();
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(
                clock.instant().truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
    }
}
