package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.AccountCashFlowPlan;
import com.exchange.platform.data.client.dto.AccountCashFlowResult;
import com.exchange.platform.research.api.request.*;
import com.exchange.platform.research.api.response.*;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.AccountOrderService;
import com.exchange.platform.research.service.AccountService;
import com.exchange.platform.research.service.support.AccountAccountingHistory;
import com.exchange.platform.research.service.support.AccountBenchmarkResolver;
import com.exchange.platform.research.service.support.AccountMarketData;
import com.exchange.platform.research.service.support.HistoricalAccountGuard;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.research.service.support.TradingDayWindow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** H单账户本地事务；远端Python只有纯计算，无跨服务提交副作用。 */
@Service
@Transactional(readOnly = true)
public class AccountServiceImpl implements AccountService {
    private record SecuritiesValuation(BigDecimal value, List<Map<String, Object>> evidence) { }

    private static final BigDecimal MAX_CASH = new BigDecimal("9999999999999999.99");
    private final AccountAccountingHistory accountingHistory;
    private final AccountMapper accounts;
    private final AccountEventMapper events;
    private final AccountReservationMapper reservations;
    private final AccountOrderMapper orders;
    private final AccountPositionMapper positions;
    private final AccountSnapshotHeadMapper snapshotHeads;
    private final AccountBenchmarkResolver benchmarks;
    private final AccountMarketData market;
    private final PublishedTradingCalendar calendars;
    private final TradingDayWindow window;
    private final ObjectProvider<AccountOrderService> orderService;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final Clock clock;
    private final String owner;

    /** 注入H所属表与已有只读客户端；个人归属只能来自服务器配置。 */
    public AccountServiceImpl(AccountAccountingHistory accountingHistory,
            AccountMapper accounts, AccountEventMapper events,
            AccountReservationMapper reservations, AccountOrderMapper orders, AccountPositionMapper positions, AccountSnapshotHeadMapper snapshotHeads,
            AccountBenchmarkResolver benchmarks, AccountMarketData market,
            PublishedTradingCalendar calendars, TradingDayWindow window,
            ObjectProvider<AccountOrderService> orderService,
            DataServiceClient python, ObjectMapper json, Clock clock,
            @Value("${account.owner-id:PERSONAL}") String owner) {
        this.accountingHistory = accountingHistory;
        this.accounts = accounts;
        this.events = events;
        this.reservations = reservations;
        this.orders = orders;
        this.positions = positions;
        this.snapshotHeads = snapshotHeads;
        this.benchmarks = benchmarks;
        this.market = market;
        this.calendars = calendars;
        this.window = window;
        this.orderService = orderService;
        this.python = python;
        this.json = json;
        this.clock = clock;
        this.owner = text(owner, 64, true);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<AccountView> page(int pageNo, int pageSize) {
        paging(pageNo, pageSize);
        Page<Account> page = accounts.selectPage(new Page<>(pageNo, pageSize),
            daily().orderByDesc("created_at", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream().map(this::view).toList());
    }

    /** {@inheritDoc} */
    @Override
    public AccountView get(String id) {
        return view(dailyAccount(id, false));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView create(AccountCreateRequest request) {
        return createAccount(request, null);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView initializeHistorical(HistoricalContext context, AccountCreateRequest request) {
        validateContext(context);
        if (request.benchmarkCode() != null) {
            throw invalid("历史初始化本期不接入当前基准身份");
        }
        return createAccount(request, context, null);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView initializeHistorical(HistoricalContext context, AccountCreateRequest request,
            AccountView.Benchmark benchmark) {
        validateContext(context);
        if (request.benchmarkCode() != null || benchmark != null && (!"INDEX".equals(benchmark.targetType())
                || benchmark.targetCode() == null || benchmark.targetCode().isBlank()
                || benchmark.targetName() == null || benchmark.targetName().isBlank())) {
            throw invalid("历史初始化基准必须来自固定计划的指数身份");
        }
        return createAccount(request, context, benchmark);
    }

    /** {@inheritDoc} */
    @Override
    public AccountView historicalAttempt(HistoricalContext context) {
        validateContext(context);
        Account row = accounts.selectOne(new QueryWrapper<Account>().eq("owner_id", owner)
                .eq("account_type", "HISTORICAL").eq("task_id", context.taskId())
                .eq("attempt_id", context.attemptId()));
        return row == null ? null : view(row);
    }

    /** {@inheritDoc} */
    @Override
    public AccountView historical(HistoricalContext context, String id) {
        validateContext(context);
        Account account = accounts.selectById(id);
        if (account == null || !owner.equals(account.getOwnerId()) || !"HISTORICAL".equals(account.getAccountType())
                || !context.taskId().equals(account.getTaskId()) || !context.attemptId().equals(account.getAttemptId())) {
            throw missing();
        }
        return view(account);
    }

    /** 唯一键保护并发创建；冲突后当前读已保存结果，不二次入账。 */
    private AccountView createAccount(AccountCreateRequest request, HistoricalContext context) {
        return createAccount(request, context, null);
    }

    /** 唯一创建事务兼容固定历史基准；无基准时保留旧请求指纹。 */
    private AccountView createAccount(AccountCreateRequest request, HistoricalContext context, AccountView.Benchmark fixedBenchmark) {
        String eventId = identity(request.eventId());
        String code = identity(request.code()).toUpperCase(Locale.ROOT);
        String name = text(request.name(), 100, true);
        String description = text(request.description(), 1000, false);
        BigDecimal initial = money(request.initialCash(), false);
        String benchmark = text(request.benchmarkCode(), 64, false);
        String type = context == null ? "DAILY" : "HISTORICAL";
        List<Object> identity = Arrays.asList(code, name, description, decimal(initial), benchmark,
            context == null ? null : context.taskId(), context == null ? null : context.attemptId(),
            context == null ? null : context.businessTime().toInstant().toString(), fixedBenchmark);
        if (fixedBenchmark == null) {
            identity = identity.subList(0, identity.size() - 1);
        }
        String payload = encode(identity);
        // 先按业务身份当前读，使依赖失败不影响已成功请求的安全重试。
        Account existing = accounts.selectOne(new QueryWrapper<Account>().eq("owner_id", owner)
            .eq("account_type", type).eq("create_event_id", eventId));
        if (existing != null) {
            return creationReplay(existing, payload);
        }
        AccountView.Benchmark resolved = context == null ? benchmarks.resolve(benchmark) : fixedBenchmark;
        Account account = new Account();
        account.setId(IdGenerator.generate("ACCT"));
        account.setOwnerId(owner);
        account.setCode(code);
        account.setName(name);
        account.setDescription(description);
        account.setAccountType(type);
        account.setManagementMode(context == null ? "CUSTOM" : "STRATEGY");
        account.setTaskId(context == null ? null : context.taskId());
        account.setAttemptId(context == null ? null : context.attemptId());
        account.setCreateEventId(eventId);
        account.setCreatePayload(payload);
        account.setBenchmarkCode(resolved == null ? null : resolved.targetCode());
        account.setBenchmarkName(resolved == null ? null : resolved.targetName());
        account.setStatus("ENABLED");
        account.setCurrency("CNY");
        account.setInitialCash(initial);
        account.setCash(BigDecimal.ZERO);
        account.setFrozen(BigDecimal.ZERO);
        account.setShares(BigDecimal.ZERO);
        account.setSegment(0);
        account.setValuationKind("CASH_ONLY");
        account.setVersion(0L);
        LocalDateTime time = context == null ? now() : utc(context.businessTime().toInstant());
        account.setBusinessTime(time);
        account.setCreatedAt(now());
        account.setUpdatedAt(now());
        try {
            accounts.insert(account);
        } catch (DuplicateKeyException failure) {
            Account duplicate = accounts.lockCreation(owner, type, eventId);
            if (duplicate != null) {
                return creationReplay(duplicate, payload);
            }
            throw conflict("账户编码或历史任务尝试已存在");
        }
        return applyFlow(account, eventId, "INITIAL", initial, "初始资金", payload, time);
    }

    /** 创建幂等直接使用初始事件保存的原响应。 */
    private AccountView creationReplay(Account existing, String payload) {
        if (!payload.equals(existing.getCreatePayload())) {
            throw conflict("同一创建事件内容不同");
        }
        AccountEvent event = events.lockEvent(existing.getId(), existing.getCreateEventId());
        if (event == null) {
            throw new IllegalStateException("账户初始事实不完整");
        }
        return decode(event.getResultJson());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView update(String id, AccountUpdateRequest request) {
        Account account = dailyAccount(id, true);
        version(account, request.version());
        String name = text(request.name(), 100, true);
        String description = text(request.description(), 1000, false);
        AccountView.Benchmark benchmark = benchmarks.resolve(text(request.benchmarkCode(), 64, false));
        account.setName(name);
        account.setDescription(description);
        account.setBenchmarkCode(benchmark == null ? null : benchmark.targetCode());
        account.setBenchmarkName(benchmark == null ? null : benchmark.targetName());
        account.setVersion(account.getVersion() + 1);
        account.setUpdatedAt(now());
        accounts.replace(account);
        return view(account);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView status(String id, AccountStatusRequest request) {
        Account account = dailyAccount(id, true);
        version(account, request.version());
        if (request.enabled() == null) {
            throw invalid("账户状态不能为空");
        }
        if (!request.enabled() && "STRATEGY".equals(account.getManagementMode())
                && ordersActiveStrategy(id)) {
            throw conflict("停用账户前请先停止策略运行并处理原方案");
        }
        if (!request.enabled() && reservations.selectCount(new QueryWrapper<AccountReservation>()
                .eq("account_id", id).eq("status", "ACTIVE")) > 0) {
            throw conflict("请先处理未完成资金预留");
        }
        // 卖单只冻结证券数量，没有现金预留；账户锁内必须核对所有未完成委托。
        if (!request.enabled() && orders.selectCount(new QueryWrapper<AccountOrder>()
                .eq("account_id", id).eq("status", "PENDING")) > 0) {
            throw conflict("请先处理未完成委托");
        }
        account.setStatus(request.enabled() ? "ENABLED" : "DISABLED");
        touch(account, now());
        return view(account);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView cashFlow(String id, AccountCashFlowRequest request) {
        Account account = dailyAccount(id, true);
        String eventId = identity(request.eventId());
        String direction = request.direction();
        if (!Set.of("DEPOSIT", "WITHDRAW").contains(direction == null ? "" : direction)) {
            throw invalid("仅允许外部入金或出金");
        }
        BigDecimal amount = money(request.amount(), true);
        String reason = text(request.reason(), 500, true);
        String payload = encode(List.of(direction, decimal(amount), reason));
        AccountView replay = replay(id, eventId, payload);
        if (replay != null) {
            return replay;
        }
        enabled(account);
        LocalDateTime submitted = now();
        // 延迟取得证券服务避免构造依赖环；只在非重放的证券现金流前补齐本户到期事实。
        if ("SECURITIES".equals(account.getValuationKind())) {
            orderService.getObject().synchronize(id);
            account = dailyAccount(id, true);
        }
        if ("PENDING_SECURITIES".equals(account.getValuationKind())) {
            throw conflict("资金流前有效资产估值待确认，暂不能调整份额");
        }
        if (!Set.of("CASH_ONLY", "SECURITIES").contains(account.getValuationKind())) {
            throw conflict("资金流前账户估值状态无效");
        }
        if ("WITHDRAW".equals(direction) && amount.compareTo(available(account)) > 0) {
            throw invalid("可用资金不足");
        }
        if ("DEPOSIT".equals(direction) && account.getCash().add(amount).compareTo(MAX_CASH) > 0) {
            throw invalid("入金后现金余额超过金额上限");
        }
        return applyFlow(account, eventId, direction, amount, reason, payload, submitted);
    }

    /** 远程纯计算成功并完整校验后，同一事务落现金、份额和原依据。 */
    private AccountView applyFlow(Account account, String eventId, String direction, BigDecimal amount,
            String reason, String payload, LocalDateTime time) {
        BigDecimal before = account.getCash();
        BigDecimal shares = account.getShares();
        SecuritiesValuation valuation = "SECURITIES".equals(account.getValuationKind())
            ? securitiesValuation(account, time) : new SecuritiesValuation(BigDecimal.ZERO, List.of());
        BigDecimal securitiesValue = valuation.value();
        AccountCashFlowPlan plan = new AccountCashFlowPlan(1, account.getValuationKind(), iso(time), decimal(before),
            decimal(securitiesValue), shares.toPlainString(), account.getSegment(), direction, decimal(amount));
        AccountCashFlowResult result;
        try {
            result = python.evaluateAccountCashFlow(plan);
            if (result == null || result.schemaVersion() != 1 || !"h-cash-flow-v1".equals(result.calculationVersion())
                    || !OffsetDateTime.parse(result.businessTime()).toInstant().equals(time.toInstant(ZoneOffset.UTC))) {
                throw new IllegalArgumentException("invalid calculation contract");
            }
            BigDecimal after = money(result.cashAfter(), false);
            BigDecimal expected = "WITHDRAW".equals(direction) ? before.subtract(amount) : before.add(amount);
            if (after.compareTo(expected) != 0 || result.sharesAfter() == null
                    || !result.sharesAfter().matches("(?:0|[1-9][0-9]{0,19})(?:\\.[0-9]{1,18})?")) {
                throw new IllegalArgumentException("invalid calculation values");
            }
            BigDecimal afterShares = new BigDecimal(result.sharesAfter());
            BigDecimal assetsBefore = before.add(securitiesValue);
            BigDecimal assetsAfter = after.add(securitiesValue);
            int expectedSegment = account.getSegment() + (assetsBefore.signum() == 0 && assetsAfter.signum() > 0 ? 1 : 0);
            if (result.segment() != expectedSegment || afterShares.signum() == 0 != (assetsAfter.signum() == 0)
                    || result.segmentEnded() != (assetsAfter.signum() == 0 && account.getSegment() > 0)) {
                throw new IllegalArgumentException("invalid valuation segment");
            }
            account.setCash(after);
            account.setShares(afterShares);
            account.setSegment(result.segment());
        } catch (RuntimeException failure) {
            throw new BusinessException(50301, "资金份额计算暂不可用，未提交资金变动");
        }
        touch(account, time);
        return record(account, eventId, direction, null, payload, reason,
            account.getCash().subtract(before), BigDecimal.ZERO, before, shares,
            encode(Map.of("plan", plan, "result", result, "securitiesValue", decimal(securitiesValue),
                "securitiesEvidence", valuation.evidence())));
    }

    /** 用事件时点前可见日线价格汇总现金以外资产；任一持仓缺价即拒绝资金流。 */
    private SecuritiesValuation securitiesValuation(Account account, LocalDateTime time) {
        var holdings = positions.selectList(new QueryWrapper<AccountPosition>().eq("account_id", account.getId()).gt("quantity", BigDecimal.ZERO));
        if (holdings.isEmpty()) return new SecuritiesValuation(BigDecimal.ZERO, List.of());
        var localTime = time.toInstant(ZoneOffset.UTC).atZone(TradingDayWindow.ZONE);
        LocalDate localDate = localTime.toLocalDate();
        LocalDate anchor = localTime.toLocalTime().isBefore(LocalTime.of(9, 15)) ? localDate.minusDays(1) : localDate;
        var days = calendars.read(anchor, false);
        LocalDate effective = window.lastOnOrBefore(anchor, days);
        var day = days.get(effective);
        if (day == null || day.previousTradingDate() == null) throw new BusinessException(50301, "资金流估值交易日链不完整");
        BigDecimal total = BigDecimal.ZERO;
        List<Map<String, Object>> evidence = new ArrayList<>();
        for (AccountPosition position : holdings) {
            boolean closed = localDate.isAfter(effective) || !localTime.toLocalTime().isBefore(LocalTime.of(15, 0));
            var quote = market.evaluate(position.getAssetCode(), effective, day.previousTradingDate(), time.toInstant(ZoneOffset.UTC), closed);
            String price = closed && quote.sourceDate().equals(effective) ? quote.close() : quote.referencePrice();
            total = total.add(position.getQuantity().multiply(new BigDecimal(price)));
            evidence.add(Map.of("assetCode", position.getAssetCode(), "quantity", position.getQuantity().toPlainString(),
                "price", price, "sourceDate", quote.sourceDate().toString(), "market", quote));
        }
        return new SecuritiesValuation(total.setScale(2, RoundingMode.HALF_EVEN), List.copyOf(evidence));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView reserve(String id, String eventId, String reservationId, String amount) {
        return reserve(id, eventId, reservationId, amount, null);
    }

    /** 日常或可信历史共用的原资金预留事务体。 */
    private AccountView reserve(String id, String eventId, String reservationId, String amount, HistoricalContext context) {
        Account account = executionAccount(id, context);
        eventId = identity(eventId);
        reservationId = identity(reservationId);
        BigDecimal value = money(amount, true);
        String payload = encode(List.of("RESERVE", reservationId, decimal(value)));
        AccountView replay = replay(id, eventId, payload);
        if (replay != null) {
            return replay;
        }
        enabled(account);
        if (reservation(id, reservationId) != null) {
            throw conflict("预留身份已使用");
        }
        if (value.compareTo(available(account)) > 0) {
            throw invalid("可用资金不足");
        }
        AccountReservation reservation = new AccountReservation();
        reservation.setId(IdGenerator.generate("ARES"));
        reservation.setAccountId(id);
        reservation.setReservationId(reservationId);
        reservation.setAmount(value);
        reservation.setStatus("ACTIVE");
        reservation.setCreatedAt(now());
        reservation.setUpdatedAt(now());
        reservations.insert(reservation);
        account.setFrozen(account.getFrozen().add(value));
        touch(account, context == null ? now() : utc(context.businessTime().toInstant()));
        return record(account, eventId, "RESERVE", reservationId, payload, "资金预留", BigDecimal.ZERO,
            value, account.getCash(), account.getShares(), null);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView release(String id, String eventId, String reservationId) {
        return finishReservation(id, eventId, reservationId, null, null);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView settle(String id, String eventId, String reservationId, String amount) {
        return finishReservation(id, eventId, reservationId, money(amount, true), null);
    }

    /** H证券回款/权益现金在账户行锁和不可变流水中一次记账。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView creditSecurityCash(String id, String eventId, String relatedId, String amount, String eventType) {
        return creditSecurityCash(id, eventId, relatedId, amount, eventType, null);
    }

    /** 日常或可信历史共用的原证券回款事务体。 */
    private AccountView creditSecurityCash(String id, String eventId, String relatedId, String amount,
            String eventType, HistoricalContext context) {
        Account account = executionAccount(id, context);
        eventId = identity(eventId);
        relatedId = identity(relatedId);
        if (!Set.of("TRADE_PROCEEDS", "DIVIDEND").contains(eventType)) {
            throw invalid("不支持的证券现金事件");
        }
        BigDecimal value = money(amount, true);
        String payload = encode(List.of(eventType, relatedId, decimal(value)));
        AccountView replay = replay(id, eventId, payload);
        if (replay != null) return replay;
        enabled(account);
        BigDecimal before = account.getCash();
        if (before.add(value).compareTo(MAX_CASH) > 0) throw invalid("证券回款后现金超出上限");
        account.setCash(before.add(value));
        account.setValuationKind("SECURITIES");
        touch(account, context == null ? now() : utc(context.businessTime().toInstant()));
        return record(account, eventId, eventType, relatedId, payload, eventType,
            value, BigDecimal.ZERO, before, account.getShares(), null);
    }

    /** 预留只能从ACTIVE进入一次终态；实际扣款不等于份额赎回。 */
    private AccountView finishReservation(String id, String eventId, String reservationId, BigDecimal settlement, HistoricalContext context) {
        Account account = executionAccount(id, context);
        eventId = identity(eventId);
        reservationId = identity(reservationId);
        String kind = settlement == null ? "RELEASE" : "SETTLEMENT";
        String payload = encode(Arrays.asList(kind, reservationId, settlement == null ? null : decimal(settlement)));
        AccountView replay = replay(id, eventId, payload);
        if (replay != null) {
            return replay;
        }
        AccountReservation reservation = reservation(id, reservationId);
        if (reservation == null || !"ACTIVE".equals(reservation.getStatus())) {
            throw conflict("资金预留不存在或已经处理");
        }
        BigDecimal before = account.getCash();
        BigDecimal delta = settlement == null ? BigDecimal.ZERO : settlement.negate();
        if (settlement != null && settlement.compareTo(reservation.getAmount()) > 0) {
            throw invalid("实际扣款不能超过预留金额");
        }
        account.setCash(before.add(delta));
        account.setFrozen(account.getFrozen().subtract(reservation.getAmount()));
        if (settlement != null) {
            account.setValuationKind("PENDING_SECURITIES");
        }
        reservation.setStatus(settlement == null ? "RELEASED" : "SETTLED");
        reservation.setSettledAmount(settlement);
        reservation.setUpdatedAt(now());
        reservations.updateById(reservation);
        touch(account, context == null ? now() : utc(context.businessTime().toInstant()));
        return record(account, eventId, kind, reservationId, payload, settlement == null ? "释放资金预留" : "预留实际结算",
            delta, reservation.getAmount().negate(), before, account.getShares(), null);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<AccountLedgerView> ledger(String id, int pageNo, int pageSize) {
        dailyAccount(id, false);
        paging(pageNo, pageSize);
        Page<AccountEvent> page = events.selectPage(new Page<>(pageNo, pageSize),
            new QueryWrapper<AccountEvent>().eq("account_id", id).orderByDesc("created_at", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream().map(event ->
            new AccountLedgerView(event.getId(), event.getEventId(), event.getEventType(), event.getRelatedId(),
                event.getReason(), decimal(event.getCashDelta()), decimal(event.getFrozenDelta()),
                decimal(event.getCashBefore()), decimal(event.getCashAfter()), event.getSharesBefore().toPlainString(),
                event.getSharesAfter().toPlainString(), event.getSegment(), iso(event.getBusinessTime()),
                event.getCalculationJson())).toList());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountReconciliationView reconcile(String id) {
        return reconcileAccount(dailyAccount(id, true));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountReconciliationView reconcileHistorical(HistoricalContext context, String id) {
        return reconcileAccount(executionAccount(id, context));
    }

    /** 同一账户锁内共用原流水和预留对账，不建立历史副账。 */
    private AccountReconciliationView reconcileAccount(Account account) {
        String id = account.getId();
        // 聚合在持锁事务内读同一提交状态，避免分页截断或并发伪差异。
        Map<String, Object> sums = events.selectMaps(new QueryWrapper<AccountEvent>().eq("account_id", id)
            .select("COALESCE(SUM(cash_delta),0) AS cash", "COALESCE(SUM(frozen_delta),0) AS frozen")).get(0);
        Map<String, Object> reserved = reservations.selectMaps(new QueryWrapper<AccountReservation>()
            .eq("account_id", id).eq("status", "ACTIVE").select("COALESCE(SUM(amount),0) AS amount")).get(0);
        BigDecimal cash = new BigDecimal(sums.get("cash").toString());
        BigDecimal frozen = new BigDecimal(sums.get("frozen").toString());
        BigDecimal amount = new BigDecimal(reserved.get("amount").toString());
        return new AccountReconciliationView(decimal(account.getCash()), decimal(cash), decimal(account.getFrozen()),
            decimal(frozen), decimal(amount), cash.compareTo(account.getCash()) == 0
                && frozen.compareTo(account.getFrozen()) == 0 && amount.compareTo(frozen) == 0);
    }

    /** 将一次原子变动及其原响应写入不可变事件事实。 */
    private AccountView record(Account account, String eventId, String type, String relatedId, String payload,
            String reason, BigDecimal cashDelta, BigDecimal frozenDelta, BigDecimal before, BigDecimal shares,
            String calculation) {
        AccountView result = view(account);
        AccountEvent event = new AccountEvent();
        event.setId(IdGenerator.generate("AEVT"));
        event.setAccountId(account.getId());
        event.setEventId(eventId);
        event.setEventType(type);
        event.setRelatedId(relatedId);
        event.setPayload(payload);
        event.setReason(reason);
        event.setCashDelta(cashDelta);
        event.setFrozenDelta(frozenDelta);
        event.setCashBefore(before);
        event.setCashAfter(account.getCash());
        event.setSharesBefore(shares);
        event.setSharesAfter(account.getShares());
        event.setSegment(account.getSegment());
        event.setBusinessTime(account.getBusinessTime());
        if ("DAILY".equals(account.getAccountType())) {
            event.setEffectiveDate(accountingHistory.accountingDate(account.getId(),
                    account.getBusinessTime().toInstant(ZoneOffset.UTC)));
        }
        event.setCalculationJson(calculation);
        event.setResultJson(encode(result));
        event.setCreatedAt(now());
        events.insert(event);
        if ("DAILY".equals(account.getAccountType())) {
            accountingHistory.changed(account.getId(), account.getBusinessTime().toInstant(ZoneOffset.UTC));
        }
        return result;
    }

    /** 持有账户行锁后读取事件，同键异内容明确拒绝。 */
    private AccountView replay(String id, String eventId, String payload) {
        AccountEvent existing = event(id, eventId);
        if (existing == null) {
            return null;
        }
        if (!payload.equals(existing.getPayload())) {
            throw conflict("同一资金事件内容不同");
        }
        return decode(existing.getResultJson());
    }

    /** 按账户和事件双身份检索账务事实。 */
    private AccountEvent event(String id, String eventId) {
        return events.selectOne(new QueryWrapper<AccountEvent>().eq("account_id", id).eq("event_id", eventId));
    }

    /** 预留查询只能在本账户范围执行。 */
    private AccountReservation reservation(String id, String reservationId) {
        return reservations.selectOne(new QueryWrapper<AccountReservation>().eq("account_id", id)
            .eq("reservation_id", reservationId));
    }

    /** The history caller supplies all identity and time explicitly; no global or thread clock changes. */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountView historicalFunds(HistoricalContext context, String id, String operation, String eventId,
            String relatedId, String amount, String eventType) {
        validateContext(context);
        return switch (operation) {
            case "RESERVE" -> reserve(id, eventId, relatedId, amount, context);
            case "RELEASE" -> finishReservation(id, eventId, relatedId, null, context);
            case "SETTLEMENT" -> finishReservation(id, eventId, relatedId, money(amount, true), context);
            case "CREDIT" -> creditSecurityCash(id, eventId, relatedId, amount, eventType, context);
            default -> throw invalid("历史资金操作不受支持");
        };
    }

    /** 普通入口保留DAILY/CUSTOM，历史入口精确核验归属。 */
    private Account executionAccount(String id, HistoricalContext context) {
        if (context == null) {
            return dailyAccount(id, true);
        }
        Account account = accounts.lockById(id);
        HistoricalAccountGuard.require(account, context, owner);
        return account;
    }

    /** Only local read under H lock: start/resume must subsequently recheck this same account. */
    private boolean ordersActiveStrategy(String id) {
        return accounts.activeDailyStrategy(id) > 0;
    }

    /** 日常对象守卫覆盖所有入口；类型不能由客户端字段绕过。 */
    private Account dailyAccount(String id, boolean lock) {
        Account account = lock ? accounts.lockById(id) : accounts.selectById(id);
        if (account == null || !owner.equals(account.getOwnerId()) || !"DAILY".equals(account.getAccountType())
                || !Set.of("CUSTOM", "STRATEGY").contains(account.getManagementMode())) {
            throw missing();
        }
        return account;
    }

    /** 只查询本部署日常归属。 */
    private QueryWrapper<Account> daily() {
        return new QueryWrapper<Account>().eq("owner_id", owner).eq("account_type", "DAILY");
    }

    /** 每个成功变动提升状态修订；禁止业务时点倒退。 */
    private void touch(Account account, LocalDateTime time) {
        if (time.isBefore(account.getBusinessTime())) {
            throw conflict("业务时点不能早于当前账户事实");
        }
        account.setBusinessTime(time);
        account.setUpdatedAt(now());
        account.setVersion(account.getVersion() + 1);
        if (accounts.replace(account) != 1) {
            throw new IllegalStateException("账户状态提交失败");
        }
        // A later same-day fact cannot silently leave an earlier daily snapshot effective.
        if ("DAILY".equals(account.getAccountType())) {
            snapshotHeads.invalidateState(account.getId(), accountingHistory.accountingDate(account.getId(), time.toInstant(ZoneOffset.UTC)),
                "STATE:" + account.getVersion());
        }
    }

    /** 持久化对象转换成可公开读模型，不暴露创建载荷和内部身份。 */
    private AccountView view(Account account) {
        AccountView.Benchmark benchmark = account.getBenchmarkCode() == null ? null : new AccountView.Benchmark(
            "INDEX", account.getBenchmarkCode(), account.getBenchmarkName());
        return new AccountView(account.getId(), account.getCode(), account.getName(), account.getDescription(),
            account.getAccountType(), account.getManagementMode(), account.getStatus(), account.getCurrency(),
            decimal(account.getInitialCash()), decimal(account.getCash()), decimal(available(account)),
            decimal(account.getFrozen()), account.getShares().toPlainString(), account.getSegment(),
            account.getValuationKind(), account.getSecuritiesDiagnostic(), account.getVersion(), benchmark, iso(account.getBusinessTime()));
    }

    /** 可用现金不会将冻结当作资金支出。 */
    private BigDecimal available(Account account) {
        return account.getCash().subtract(account.getFrozen());
    }

    /** 精确文本金额，拒绝科学计数和超出契约精度。 */
    private BigDecimal money(String input, boolean positive) {
        if (input == null || !input.matches("(?:0|[1-9][0-9]{0,15})(?:\\.[0-9]{1,2})?")) {
            throw invalid("金额须为最多2位小数的非负人民币元文本");
        }
        BigDecimal amount = new BigDecimal(input);
        if (amount.compareTo(MAX_CASH) > 0 || positive && amount.signum() <= 0) {
            throw invalid("金额超出范围");
        }
        return amount;
    }

    /** 基础字符串归一化只在输入边界执行。 */
    private String text(String input, int max, boolean required) {
        String value = input == null ? null : input.trim();
        if (value != null && value.isEmpty()) {
            value = null;
        }
        if (required && value == null || value != null && value.length() > max) {
            throw invalid("必填字段缺失或长度超限");
        }
        return value;
    }

    /** 稳定业务身份限定为可审计的字母数字及常用分隔符。 */
    private String identity(String input) {
        String value = text(input, 64, true);
        if (!value.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}")) {
            throw invalid("业务身份格式不合法");
        }
        return value;
    }

    /** 可信历史调用必须显式提供任务、尝试和历史时点。 */
    private void validateContext(HistoricalContext context) {
        if (context == null || context.businessTime() == null) {
            throw invalid("缺少可信历史上下文");
        }
        identity(context.taskId());
        identity(context.attemptId());
    }

    /** 版本守卫在行锁内执行。 */
    private void version(Account account, long expected) {
        if (expected != account.getVersion()) {
            throw new BusinessException(40902, "账户已变化，请刷新后重试");
        }
    }

    /** 停用账户保留账务事实并拒绝新的资金操作。 */
    private void enabled(Account account) {
        if (!"ENABLED".equals(account.getStatus())) {
            throw conflict("账户已停用");
        }
    }

    /** 服务入口再次校验分页上界，避免内部调用无界读。 */
    private void paging(int page, int size) {
        if (page < 1 || page > 1000000 || size < 1 || size > 100) {
            throw invalid("分页范围不合法");
        }
    }

    /** 规范金额文本。 */
    private String decimal(BigDecimal value) {
        return value.setScale(2).toPlainString();
    }

    /** 服务器审计时点，毫秒对齐数据库。 */
    private LocalDateTime now() {
        return utc(clock.instant());
    }

    /** 数据库存储统一UTC。 */
    private LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant.truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
    }

    /** 新HTTP契约使用明确上海偏移。 */
    private String iso(LocalDateTime time) {
        return time.atOffset(ZoneOffset.UTC).withOffsetSameInstant(ZoneOffset.ofHours(8)).toString();
    }

    /** 保留规范化载荷及原响应；不使用请求号代替业务幂等。 */
    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("无法保存账户账务事实", failure);
        }
    }

    /** 重试返回持久化原响应，不重新执行任何数值计算。 */
    private AccountView decode(String value) {
        try {
            return json.readValue(value, AccountView.class);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("无法读取账户账务事实", failure);
        }
    }

    /** 统一非法业务输入。 */
    private BusinessException invalid(String message) {
        return new BusinessException(40001, message);
    }

    /** 统一幂等及状态冲突。 */
    private BusinessException conflict(String message) {
        return new BusinessException(40901, message);
    }

    /** 日常越界/不存在统一响应，不泄露历史身份。 */
    private BusinessException missing() {
        return new BusinessException(40401, "账户不存在或不属于当前日常范围");
    }
}
