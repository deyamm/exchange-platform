package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.*;
import com.exchange.platform.research.api.request.*;
import com.exchange.platform.research.api.response.StrategyInstanceView;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.*;
import com.exchange.platform.research.service.AccountService.HistoricalContext;
import com.exchange.platform.research.service.support.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

/**
 * History owns H adoption and execution. S locks always precede H; no reverse runtime call under H
 * lock.
 */
@Service
public class HistoricalInvestmentServiceImpl implements HistoricalInvestmentService {
    private final HistoricalAccountState state;
    private final HistoricalBindingMapper bindings;
    private final AccountExecutionMapper executions;
    private final AccountOrderMapper orders;
    private final StrategyInstanceMapper instances;
    private final StrategyDecisionMapper decisions;
    private final StrategyEventMapper events;
    private final StrategyRunMapper runs;
    private final StrategyRuntimeService runtime;
    private final StrategyVersionService versions;
    private final AccountOrderService trades;
    private final AccountMarketData market;
    private final PublishedTradingCalendar calendars;
    private final TradingDayWindow window;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final String fee;

    /** 注入H事实、S固定标识和纯计算边界；事务只覆盖本域SQL。 */
    public HistoricalInvestmentServiceImpl(
            HistoricalAccountState state,
            HistoricalBindingMapper bindings,
            AccountExecutionMapper executions,
            AccountOrderMapper orders,
            StrategyInstanceMapper instances,
            StrategyDecisionMapper decisions,
            StrategyEventMapper events,
            StrategyRunMapper runs,
            StrategyRuntimeService runtime,
            StrategyVersionService versions,
            AccountOrderService trades,
            AccountMarketData market,
            PublishedTradingCalendar calendars,
            TradingDayWindow window,
            DataServiceClient python,
            ObjectMapper json,
            PlatformTransactionManager manager,
            @Value("${account.trade.fee:0.00}") String fee) {
        this.state = state;
        this.bindings = bindings;
        this.executions = executions;
        this.orders = orders;
        this.instances = instances;
        this.decisions = decisions;
        this.events = events;
        this.runs = runs;
        this.runtime = runtime;
        this.versions = versions;
        this.trades = trades;
        this.market = market;
        this.calendars = calendars;
        this.window = window;
        this.python = python;
        this.json = json;
        this.tx = new TransactionTemplate(manager);
        this.fee = fee;
    }

    @Override
    /** 按永久绑定保留后再准入S，避免H持锁反向进入S。 */
    public StrategyInstanceView bind(
            HistoricalContext c, String id, String strategy, String version, JsonNode arrangement) {
        reserve(c, id, strategy, version, arrangement);
        return admit(c, id, strategy, version, arrangement);
    }

    /** Local fixed reservation can share B's short admission transaction; no market or Runner work. */
    @Override
    public void reserve(HistoricalContext c, String id, String strategy, String version, JsonNode arrangement) {
        local(c);
        com.exchange.platform.research.api.response.StrategyVersionView fixed =
                versions.get(strategy, version);
        tx.executeWithoutResult(
                status -> {
                    bindings.lockArtifactGate();
                    versions.requireRetained(fixed.id());
                    Account a = state.accountAvailable(c, id);
                    HistoricalBinding b = StrategyArtifactLocks.available(() -> bindings.lockAvailable(id));
                    if (b != null) {
                        if (!b.getStrategyId().equals(strategy)
                                || !b.getVersionId().equals(fixed.id())
                                || !parse(b.getArrangementJson()).equals(arrangement)
                                || !Boolean.TRUE.equals(b.getActive())) {
                            throw conflict("历史账户禁止更换固定策略、安排或失效尝试");
                        }
                        return;
                    }
                    b = new HistoricalBinding();
                    b.setAccountId(id);
                    b.setTaskId(c.taskId());
                    b.setAttemptId(c.attemptId());
                    b.setStrategyId(strategy);
                    b.setVersionId(fixed.id());
                    b.setVersion(version);
                    b.setArrangementJson(arrangement.toString());
                    b.setActive(true);
                    b.setLogicalTime(c.businessTime().toLocalDateTime());
                    b.setRevision(0L);
                    b.setAccountVersion(a.getVersion());
                    b.setStateJson("{}");
                    bindings.insert(b);
                });
    }

    /** Active reservation already fences cleanup. Market work must never hold the S gate. */
    private StrategyInstanceView admit(HistoricalContext c, String id, String strategy, String version, JsonNode arrangement) {
        tx.executeWithoutResult(status -> {
            state.account(c, id, true);
            HistoricalBinding reserved = state.binding(id, true);
            if (!Boolean.TRUE.equals(reserved.getActive())) {
                throw conflict("历史尝试已失效");
            }
            if ("{}".equals(reserved.getStateJson())) {
                state.refresh(reserved, c);
            }
        });
        // The H reservation is committed before entering S; a failed admission can be retried with
        // the same binding.
        HistoricalBinding b = state.binding(id, false);
        StrategyInstanceView i =
                b.getInstanceId() == null
                        ? runtime.create(
                                new StrategyInstanceCreateRequest(
                                        strategy,
                                        version,
                                        "HISTORICAL_BACKTEST",
                                        id,
                                        c.attemptId(),
                                        arrangement))
                        : runtime.instance(b.getInstanceId());
        if ("STOPPED".equals(i.status())) {
            i = runtime.control(i.id(), i.revision(), true);
        }
        return i;
    }

    /** {@inheritDoc} */
    @Override
    public JsonNode binding(HistoricalContext c, String id) {
        local(c);
        HistoricalBinding b = state.binding(id, false);
        if (!c.taskId().equals(b.getTaskId()) || !c.attemptId().equals(b.getAttemptId())) {
            throw conflict("历史尝试不匹配");
        }
        return json.valueToTree(b);
    }

    @Override
    /** 在S→H锁序下推进可信时钟，失败回滚后仅保存待执行诊断。 */
    public void advance(HistoricalContext c, String id) {
        local(c);
        HistoricalBinding original = state.binding(id, false);
        try {
            tx.executeWithoutResult(
                    status -> {
                        StrategyInstance i = lock(original);
                        Account a = state.account(c, id, true);
                        HistoricalBinding b = state.binding(id, true);
                        require(b, i, c);
                        if (i.getActiveEventId() != null) {
                            throw conflict("历史时钟不能越过运行中事件");
                        }
                        LocalDateTime time = c.businessTime().toLocalDateTime();
                        if (time.isBefore(b.getLogicalTime())) {
                            throw conflict("历史时钟不能倒退");
                        }
                        java.util.List<com.exchange.platform.research.entity.AccountExecution>
                                pending =
                                        executions.selectList(
                                                new QueryWrapper<AccountExecution>()
                                                        .eq("account_id", id)
                                                        .eq("execution_status", "PENDING_WINDOW")
                                                        .orderByAsc(
                                                                "effective_date",
                                                                "decision_time",
                                                                "id"));
                        for (AccountExecution e : pending) {
                            if (time.isAfter(e.getEffectiveDate().atTime(9, 15))) {
                                throw conflict("历史时钟必须先处理未完成方案的09:15窗口");
                            }
                        }
                        trades.historicalSynchronize(
                                c, id); // Applies actions before any sizing/confirmation.
                        b.setLogicalTime(time);
                        b.setRevision(b.getRevision() + 1);
                        bindings.updateById(b);
                        state.refresh(b, c);
                        for (AccountExecution e : pending) {
                            if (time.equals(e.getEffectiveDate().atTime(9, 15))) {
                                confirm(b, c, e);
                            }
                        }
                        state.refresh(b, c);
                    });
        } catch (RuntimeException failure) {
            // The whole attempted confirmation has rolled back. Retain only a diagnostic in a new
            // local transaction.
            tx.executeWithoutResult(
                    status -> {
                        StrategyInstance i = lock(original);
                        state.account(c, id, true);
                        HistoricalBinding b = state.binding(id, true);
                        require(b, i, c);
                        String reason =
                                failure instanceof BusinessException
                                        ? failure.getMessage()
                                        : "H_TRANSACTION_ROLLED_BACK";
                        if (reason == null) {
                            reason = "H_CONFIRMATION_FAILED";
                        }
                        if (reason.length() > 950) {
                            reason = reason.substring(0, 950);
                        }
                        for (AccountExecution e :
                                executions.selectList(
                                        new QueryWrapper<AccountExecution>()
                                                .eq("account_id", id)
                                                .eq("execution_status", "PENDING_WINDOW"))) {
                            e.setReason(reason);
                            e.setRevision(e.getRevision() + 1);
                            executions.updateById(e);
                        }
                    });
            throw failure;
        }
    }

    @Override
    /** 序列化采用并核对原成功尝试、固定标识和H修订。 */
    public JsonNode adopt(HistoricalContext c, String id, String decisionId) {
        local(c);
        HistoricalBinding original = state.binding(id, false);
        return tx.execute(
                status -> {
                    StrategyInstance i = lock(original);
                    state.account(c, id, true);
                    HistoricalBinding b = state.binding(id, true);
                    require(b, i, c);
                    StrategyDecision d = decisions.selectById(decisionId);
                    if (d == null
                            || !i.getId().equals(d.getInstanceId())
                            || !b.getVersionId().equals(d.getVersionId())) {
                        throw conflict("策略决策与账户、实例或固定版本不匹配");
                    }
                    AccountExecution old =
                            executions.selectOne(
                                    new QueryWrapper<AccountExecution>()
                                            .eq("decision_id", decisionId));
                    if (old != null) {
                        return view(old);
                    }
                    StrategyEvent event = events.selectById(d.getEventId());
                    StrategyRun run = runs.selectById(d.getRunId());
                    if (event == null
                            || run == null
                            || !"SUCCEEDED".equals(event.getStatus())
                            || !"SUCCEEDED".equals(run.getStatus())
                            || !run.getId().equals(event.getCurrentAttemptId())
                            || !i.getId().equals(event.getInstanceId())
                            || !event.getId().equals(run.getEventId())) {
                        throw conflict("策略决策没有有效事件提交");
                    }
                    AccountExecution e = new AccountExecution();
                    e.setId(IdGenerator.generate("HEXE"));
                    e.setAccountId(id);
                    e.setDecisionId(decisionId);
                    e.setInstanceId(i.getId());
                    e.setVersionId(b.getVersionId());
                    e.setAttemptId(b.getAttemptId());
                    e.setRevision(0L);
                    e.setDecisionTime(event.getLogicalTime());
                    e.setAdoptionStatus("REJECTED");
                    e.setExecutionStatus("NO_ACTION");
                    JsonNode config = parse(d.getResultJson()).path("configuration");
                    if (!config.isMissingNode() && !config.isNull()) {
                        e.setConfigurationJson(config.toString());
                    }
                    boolean sameState =
                            parse(run.getInvestmentStateJson()).equals(parse(b.getStateJson()));
                    if (run.getInstanceRevision() + 1 != i.getRevision()
                            || !event.getLogicalTime().equals(b.getLogicalTime())
                            || !c.businessTime().toLocalDateTime().equals(b.getLogicalTime())
                            || !sameState
                            || !Objects.equals(
                                    state.account(c, id, false).getVersion(),
                                    b.getAccountVersion())) {
                        e.setReason("STALE_DECISION_OR_ACCOUNT_REVISION");
                    } else {
                        if (!"VALID".equals(d.getStatus())) {
                            e.setAdoptionStatus(
                                    "HOLD".equals(d.getStatus()) ? "ADOPTED" : "REJECTED");
                            e.setReason(d.getStatus() + "_NO_ORDINARY_REBALANCE");
                        } else {
                            if (config.isNull() || config.isMissingNode()) {
                                e.setReason("MISSING_CONFIGURATION");
                            } else {
                                Set<String> codes = new TreeSet<>();
                                config.path("weights").fieldNames().forEachRemaining(codes::add);
                                StrategyRunnerProtocol.verifyConfiguration(config, codes);
                                for (String code : codes) {
                                    if (!code.matches("[0-9]{6}\\.(SH|SZ)")) {
                                        throw conflict("H只接受已支持的股票身份");
                                    }
                                }
                                LocalDate date = c.businessTime().toLocalDate();
                                java.util.Map<
                                                java.time.LocalDate,
                                                com.exchange.platform.research.service.support
                                                        .TradingDayWindow.Day>
                                        days = calendars.read(date, true);
                                LocalDate effective = window.next(c.businessTime().toInstant(), days);
                                e.setEffectiveDate(effective);
                                e.setAdoptionStatus("ADOPTED");
                                e.setExecutionStatus("PENDING_WINDOW");
                                e.setReason("WAITING_POST_ACTION_CONFIRMATION");
                            }
                        }
                    }
                    if ("PENDING_WINDOW".equals(e.getExecutionStatus())) {
                        for (AccountExecution pending :
                                executions.selectList(
                                        new QueryWrapper<AccountExecution>()
                                                .eq("account_id", id)
                                                .eq("execution_status", "PENDING_WINDOW"))) {
                            pending.setExecutionStatus("CANCELLED");
                            pending.setReason("SUPERSEDED_BY_ORIGINAL_DECISION:" + decisionId);
                            pending.setRevision(pending.getRevision() + 1);
                            executions.updateById(pending);
                        }
                    }
                    executions.insert(e);
                    if ("PENDING_WINDOW".equals(e.getExecutionStatus())
                            && c.businessTime()
                                    .toLocalDateTime()
                                    .equals(e.getEffectiveDate().atTime(9, 15))) {
                        confirm(b, c, e);
                    }
                    return view(e);
                });
    }

    /**
     * One transaction applies all sells, verifies their real fills, then permits buys from actual
     * credited cash.
     */
    private void confirm(HistoricalBinding b, HistoricalContext c, AccountExecution e) {
        Account a = state.account(c, b.getAccountId(), true);
        if (!c.businessTime().toLocalDateTime().equals(e.getEffectiveDate().atTime(9, 15))) {
            throw conflict("方案窗口过期");
        }
        trades.historicalSynchronize(c, a.getId());
        state.refresh(b, c);
        JsonNode config = parse(e.getConfigurationJson());
        Map<String, String> quantities = new TreeMap<>(),
                weights = new TreeMap<>(),
                prices = new TreeMap<>();
        state.holdings(a.getId())
                .forEach(p -> quantities.put(p.getAssetCode(), p.getQuantity().toPlainString()));
        config.path("weights")
                .fields()
                .forEachRemaining(entry -> weights.put(entry.getKey(), entry.getValue().asText()));
        Set<String> codes = new TreeSet<>(quantities.keySet());
        codes.addAll(weights.keySet());
        java.util.Map<
                        java.time.LocalDate,
                        com.exchange.platform.research.service.support.TradingDayWindow.Day>
                calendar = calendars.read(e.getEffectiveDate(), false);
        com.exchange.platform.research.service.support.TradingDayWindow.Day day =
                calendar.get(e.getEffectiveDate());
        if (day == null || !day.open() || day.previousTradingDate() == null) {
            throw conflict("方案生效日不是有效交易日");
        }
        ObjectNode marketEvidence = json.createObjectNode();
        for (String code : codes) {
            com.exchange.platform.data.client.dto.AccountMarketResult quote =
                    market.evaluate(
                            code,
                            e.getEffectiveDate(),
                            day.previousTradingDate(),
                            c.businessTime().toInstant(),
                            false);
            prices.put(code, quote.referencePrice());
            marketEvidence.set(code, json.valueToTree(quote));
        }
        a = state.account(c, b.getAccountId(), true);
        AccountRebalancePlan input =
                new AccountRebalancePlan(
                        1,
                        a.getCash().subtract(a.getFrozen()).toPlainString(),
                        fee,
                        quantities,
                        weights,
                        prices);
        AccountRebalanceResult plan = python.evaluateAccountRebalance(input);
        if (plan == null
                || plan.schemaVersion() != 1
                || !"h-rebalance-v1".equals(plan.calculationVersion())
                || plan.lines() == null
                || plan.lines().size() > codes.size()) {
            throw new BusinessException(50301, "H调仓数量计算协议无效");
        }
        ObjectNode original =
                json.createObjectNode()
                        .put("accountVersion", a.getVersion())
                        .put("effectiveDate", e.getEffectiveDate().toString());
        original.set("input", json.valueToTree(input));
        original.set("market", marketEvidence);
        original.set("sizing", json.valueToTree(plan));
        original.set("actualStateBefore", parse(b.getStateJson()));
        e.setPlanJson(original.toString());
        com.fasterxml.jackson.databind.node.ArrayNode refs = json.createArrayNode();
        boolean incomplete = false;
        boolean failedSale = false;
        boolean seenBuy = false;
        Set<String> lineKeys = new HashSet<>();
        for (AccountRebalanceResult.Line line : plan.lines()) {
            BigDecimal quantity = new BigDecimal(line.quantity());
            if (!codes.contains(line.assetCode())
                    || !Set.of("BUY", "SELL").contains(line.side())
                    || quantity.signum() < 0
                    || !lineKeys.add(line.assetCode())
                    || seenBuy && "SELL".equals(line.side())) {
                throw new BusinessException(50301, "H调仓数量或顺序协议无效");
            }
            if ("BUY".equals(line.side())) {
                seenBuy = true;
            }
            if (quantity.signum() == 0 || failedSale && "BUY".equals(line.side())) {
                incomplete = true;
                continue;
            }
            String key = "H09:" + e.getId() + ":" + line.assetCode() + ":" + line.side();
            Account current = state.account(c, a.getId(), true);
            AccountOrderRequest request =
                    new AccountOrderRequest(
                            key,
                            line.assetCode(),
                            line.side(),
                            quantity.stripTrailingZeros().toPlainString(),
                            current.getVersion());
            com.exchange.platform.research.api.response.AccountOrderPreviewView preview =
                    trades.historicalPlanPreview(c, a.getId(), e.getId(), request);
            com.exchange.platform.research.api.response.AccountOrderView order =
                    trades.historicalPlanSubmit(
                            c,
                            a.getId(),
                            e.getId(),
                            new AccountOrderRequest(
                                    key,
                                    line.assetCode(),
                                    line.side(),
                                    request.quantity(),
                                    current.getVersion(),
                                    preview.fingerprint()));
            trades.historicalSynchronize(c, a.getId());
            AccountOrder actual = orders.selectById(order.id());
            refs.addObject().put("orderId", order.id()).put("status", actual.getStatus());
            if (!"FILLED".equals(actual.getStatus())) {
                incomplete = true;
                if ("SELL".equals(line.side())) {
                    failedSale = true;
                }
            }
            if ("CASH_OR_FEE_LIMIT".equals(line.reason())) {
                incomplete = true;
            }
        }
        e.setExecutionStatus(incomplete ? "PARTIAL" : "COMPLETED");
        e.setRevision(e.getRevision() + 1);
        e.setReason(incomplete ? "CASH_FEE_OR_ORDER_REJECTION" : "ORIGINAL_H_TRADES_CONFIRMED");
        b.setRevision(b.getRevision() + 1);
        state.refresh(b, c);
        ObjectNode result = json.createObjectNode();
        result.set("orders", refs);
        result.set("actualState", parse(b.getStateJson()));
        result.put("investmentStateId", a.getId() + ":" + b.getRevision());
        e.setResultJson(result.toString());
        executions.updateById(e);
    }

    @Override
    /** 只读本历史尝试的原执行事实。 */
    public JsonNode execution(HistoricalContext c, String id, String executionId) {
        state.account(c, id, false);
        AccountExecution e = executions.selectById(executionId);
        if (e == null || !id.equals(e.getAccountId()) || !c.attemptId().equals(e.getAttemptId())) {
            throw conflict("方案不属于历史账户尝试");
        }
        return view(e);
    }

    /**
     * Trusted original fact resolver for feedback ORDER/TRADE references; no market access or new
     * calculation.
     */
    @Override
    public JsonNode originalOrder(HistoricalContext c, String id, String orderId) {
        state.account(c, id, false);
        AccountOrder order = orders.selectById(orderId);
        if (order == null || !id.equals(order.getAccountId())) {
            throw conflict("原委托不属于历史账户尝试");
        }
        ObjectNode node = json.valueToTree(order);
        node.set("preview", parse(order.getPreviewJson()));
        node.set("result", parse(order.getResultJson()));
        node.remove(List.of("previewJson", "resultJson"));
        return node;
    }

    @Override
    /** 先使S迟到提交失效，再取消H尚未确认方案。 */
    public void invalidate(HistoricalContext c, String id) {
        local(c);
        state.account(c, id, false);
        HistoricalBinding before = state.binding(id, false);
        if (!before.getTaskId().equals(c.taskId())
                || !before.getAttemptId().equals(c.attemptId())) {
            throw conflict("历史尝试不匹配");
        }
        // Stop S first, outside the H transaction, invalidating any in-flight lease before
        // releasing H ownership.
        if (before.getInstanceId() != null) {
            com.exchange.platform.research.api.response.StrategyInstanceView i =
                    runtime.instance(before.getInstanceId());
            runtime.control(i.id(), i.revision(), false);
        }
        tx.executeWithoutResult(
                status -> {
                    bindings.lockArtifactGate();
                    state.accountAvailable(c, id);
                    HistoricalBinding b = StrategyArtifactLocks.available(() -> bindings.lockAvailable(id));
                    if (b == null) {
                        throw conflict("历史策略绑定不存在");
                    }
                    b.setActive(false);
                    b.setRevision(b.getRevision() + 1);
                    bindings.updateById(b);
                    for (AccountExecution e :
                            executions.selectList(
                                    new QueryWrapper<AccountExecution>()
                                            .eq("account_id", id)
                                            .eq("execution_status", "PENDING_WINDOW"))) {
                        e.setExecutionStatus("CANCELLED");
                        e.setReason("HISTORICAL_ATTEMPT_INVALIDATED");
                        e.setRevision(e.getRevision() + 1);
                        executions.updateById(e);
                    }
                });
    }

    /** 先锁运行中S实例，之后才能进入H账户锁。 */
    private StrategyInstance lock(HistoricalBinding b) {
        if (b.getInstanceId() == null) {
            throw conflict("历史绑定尚未完成实例准入");
        }
        StrategyInstance i = instances.lock(b.getInstanceId());
        if (i == null || !"RUNNING".equals(i.getStatus())) {
            throw conflict("历史策略实例已停止");
        }
        return i;
    }

    private void require(HistoricalBinding b, StrategyInstance i, HistoricalContext c) {
        if (!Boolean.TRUE.equals(b.getActive())
                || !b.getTaskId().equals(c.taskId())
                || !b.getAttemptId().equals(c.attemptId())
                || !Objects.equals(i.getVersionId(), b.getVersionId())
                || !Objects.equals(i.getExecutionObjectId(), b.getAccountId())
                || !Objects.equals(i.getEnvironmentAttemptId(), b.getAttemptId())) {
            throw conflict("历史任务或实例身份已失效");
        }
    }

    private void local(HistoricalContext c) {
        if (c == null
                || c.businessTime() == null
                || !ZoneOffset.ofHours(8).equals(c.businessTime().getOffset())) {
            throw conflict("历史驱动须提供可信上海业务时点");
        }
    }

    private JsonNode view(AccountExecution e) {
        ObjectNode node = json.valueToTree(e);
        node.set("configuration", parse(e.getConfigurationJson()));
        node.set("plan", parse(e.getPlanJson()));
        node.set("result", parse(e.getResultJson()));
        node.remove(List.of("configurationJson", "planJson", "resultJson"));
        return node;
    }

    private JsonNode parse(String s) {
        try {
            return s == null ? json.nullNode() : json.readTree(s);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private BusinessException conflict(String message) {
        return new BusinessException(40901, message);
    }
}
