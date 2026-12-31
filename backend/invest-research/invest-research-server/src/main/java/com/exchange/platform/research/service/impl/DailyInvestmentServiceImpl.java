package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.*;
import com.exchange.platform.research.api.request.*;
import com.exchange.platform.research.api.response.*;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.*;
import com.exchange.platform.research.service.support.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Daily H owns binding/replacement, adoption and confirmation; S never trades or owns H assets. */
@Service
public class DailyInvestmentServiceImpl implements DailyInvestmentService {
    private final DailyAccountStateReader reader;
    private final DailyStrategyBindingMapper bindings;
    private final DailyAccountStateMapper states;
    private final AccountMapper accounts;
    private final AccountPositionMapper positions;
    private final AccountOrderMapper orders;
    private final AccountReservationMapper reservations;
    private final AccountExecutionMapper executions;
    private final StrategyInstanceMapper instances;
    private final StrategyDecisionMapper decisions;
    private final StrategyEventMapper events;
    private final StrategyRunMapper runs;
    private final StrategyRuntimeService runtime;
    private final StrategyVersionService versions;
    private final StrategyRunnerService runner;
    private final AccountOrderService trades;
    private final HistoricalAccountState actual;
    private final AccountMarketData market;
    private final PublishedTradingCalendar calendar;
    private final TradingDayWindow window;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final String fee;
    private String afterAccount = "";

    public DailyInvestmentServiceImpl(DailyAccountStateReader reader, DailyStrategyBindingMapper bindings,
            DailyAccountStateMapper states, AccountMapper accounts, AccountPositionMapper positions,
            AccountOrderMapper orders, AccountReservationMapper reservations, AccountExecutionMapper executions,
            StrategyInstanceMapper instances, StrategyDecisionMapper decisions, StrategyEventMapper events,
            StrategyRunMapper runs, StrategyRuntimeService runtime, StrategyVersionService versions,
            StrategyRunnerService runner, AccountOrderService trades, HistoricalAccountState actual,
            AccountMarketData market, PublishedTradingCalendar calendar, TradingDayWindow window,
            DataServiceClient python, ObjectMapper json, PlatformTransactionManager manager,
            @Value("${account.trade.fee:0.00}") String fee) {
        this.reader = reader;
        this.bindings = bindings;
        this.states = states;
        this.accounts = accounts;
        this.positions = positions;
        this.orders = orders;
        this.reservations = reservations;
        this.executions = executions;
        this.instances = instances;
        this.decisions = decisions;
        this.events = events;
        this.runs = runs;
        this.runtime = runtime;
        this.versions = versions;
        this.runner = runner;
        this.trades = trades;
        this.actual = actual;
        this.market = market;
        this.calendar = calendar;
        this.window = window;
        this.python = python;
        this.json = json;
        this.fee = fee;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** Preflight new fixed bytes/environment before stopping anything; mutation itself is local only. */
    @Override
    public JsonNode bind(String id, long expectedVersion, String strategy, String version,
            JsonNode arrangement, String confirmationMode) {
        reader.account(id, false);
        if (!Set.of("MANUAL", "AUTO").contains(String.valueOf(confirmationMode))) {
            throw invalid("确认方式须为MANUAL或AUTO");
        }
        StrategyVersionView fixed = versions.get(strategy, version);
        runner.inspectConfiguration(strategy, version, "DAILY_ACCOUNT");
        if (!fixed.snapshot().path("assetTypes").equals(json.valueToTree(List.of("STOCK")))) {
            throw invalid("策略账户只支持股票固定版本");
        }
        StrategyArrangementRules.validate(arrangement, fixed.snapshot().path("effective").path("events"));
        return tx.execute(status -> {
            bindings.lockArtifactGate();
            versions.requireActiveRetained(fixed.id());
            DailyStrategyBinding before = bindings.active(id);
            if (before != null && before.getInstanceId() != null) {
                StrategyArtifactLocks.available(() -> instances.lockAvailable(before.getInstanceId()));
            }
            Account a = reader.account(id, true);
            version(a, expectedVersion);
            if (!"ENABLED".equals(a.getStatus())) {
                throw conflict("停用账户不能绑定策略");
            }
            if (!"STRATEGY".equals(a.getManagementMode())) {
                empty(a);
            }
            if (before != null) {
                if (before.getInstanceId() != null) {
                    StrategyInstanceView old = runtime.instance(before.getInstanceId());
                    runtime.control(old.id(), old.revision(), false);
                }
                trades.cancelStrategyOrders(id);
                before.setEndedAt(reader.now());
                if (bindings.end(before) != 1) {
                    throw conflict("账户绑定已变化");
                }
            }
            DailyStrategyBinding b = new DailyStrategyBinding();
            b.setId(IdGenerator.generate("HDB"));
            b.setAccountId(id);
            b.setActiveAccountKey(id);
            b.setPreviousBindingId(before == null ? null : before.getId());
            b.setStrategyId(fixed.strategyId());
            b.setVersionId(fixed.id());
            b.setVersion(fixed.version());
            b.setArrangementJson(arrangement.toString());
            b.setConfirmationMode(confirmationMode);
            b.setCreatedAt(reader.now());
            bindings.insert(b);
            a = reader.account(id, false);
            a.setManagementMode("STRATEGY");
            bump(a);
            return bindingView(b);
        });
    }

    /** A committed reservation survives a remote admission failure and supports explicit safe retry. */
    @Override
    public StrategyInstanceView admit(String id) {
        reader.account(id, false);
        DailyStrategyBinding b = binding(id);
        if (b.getInstanceId() != null) {
            return runtime.instance(b.getInstanceId());
        }
        return runtime.create(new StrategyInstanceCreateRequest(b.getStrategyId(), b.getVersion(),
            "DAILY_ACCOUNT", id, b.getId(), reader.parse(b.getArrangementJson())));
    }

    @Override
    public StrategyInstanceView control(String id, long revision, boolean running) {
        reader.account(id, false);
        DailyStrategyBinding b = binding(id);
        if (b.getInstanceId() == null) {
            throw conflict("请先完成实例准入");
        }
        return runtime.control(b.getInstanceId(), revision, running);
    }

    /** Switching management mode has stricter preconditions than replacing a strategy with positions. */
    @Override
    public void custom(String id, long expectedVersion) {
        tx.executeWithoutResult(status -> {
            bindings.lockArtifactGate();
            DailyStrategyBinding b = bindings.active(id);
            if (b != null && b.getInstanceId() != null) {
                StrategyInstance i = StrategyArtifactLocks.available(() -> instances.lockAvailable(b.getInstanceId()));
                if (!"STOPPED".equals(i.getStatus())) {
                    throw conflict("方式切换前请停止活动实例");
                }
            }
            Account a = reader.account(id, true);
            version(a, expectedVersion);
            empty(a);
            if (b != null) {
                b.setEndedAt(reader.now());
                bindings.end(b);
            }
            a.setManagementMode("CUSTOM");
            bump(a);
        });
    }

    /** Product GETs return originals, and have no current-data readiness precondition. */
    @Override
    public JsonNode current(String id) {
        reader.account(id, false);
        DailyStrategyBinding b = bindings.active(id);
        return b == null ? json.nullNode() : bindingView(b);
    }

    @Override
    public JsonNode history(String id, int pageNo, int pageSize) {
        reader.account(id, false);
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw invalid("历史分页超出范围");
        }
        QueryWrapper<AccountExecution> query = new QueryWrapper<AccountExecution>().eq("account_id", id);
        ObjectNode result = json.createObjectNode().put("total", executions.selectCount(query));
        result.set("records", json.valueToTree(executions.selectList(query.orderByDesc("decision_time", "id")
            .last("LIMIT " + pageSize + " OFFSET " + ((pageNo - 1L) * pageSize))).stream().map(this::view).toList()));
        result.set("bindings", json.valueToTree(bindings.selectList(new QueryWrapper<DailyStrategyBinding>()
            .eq("account_id", id).orderByDesc("created_at", "id").last("LIMIT 100")).stream().map(this::bindingView).toList()));
        return result;
    }

    /** Only a successful original S event/attempt with the exact current H snapshot can be adopted. */
    @Override
    public JsonNode adopt(String id, String decisionId) {
        reader.account(id, false);
        AccountExecution existing = adopted(decisionId);
        if (existing != null) {
            if (!id.equals(existing.getAccountId())) { throw conflict("原采用不属于账户"); }
            return view(existing);
        }
        StrategyDecision d = decisions.selectById(decisionId);
        DailyStrategyBinding original = binding(id);
        scope(original, d);
        LocalDateTime prepared = reader.now();
        Map<LocalDate, TradingDayWindow.Day> days = "VALID".equals(d.getStatus())
            ? calendar.read(prepared.toLocalDate(), true) : Map.of();
        return tx.execute(status -> {
            bindings.lockArtifactGate();
            StrategyInstance i = StrategyArtifactLocks.available(() -> instances.lockAvailable(d.getInstanceId()));
            AccountExecution replay = adopted(decisionId);
            if (replay != null) { return view(replay); }
            versions.requireActiveRetained(d.getVersionId());
            DailyStrategyBinding b = reader.require(i, true);
            scope(b, d);
            StrategyEvent event = events.selectById(d.getEventId());
            StrategyRun run = runs.selectById(d.getRunId());
            if (event == null || run == null || !"SUCCEEDED".equals(event.getStatus()) || !"SUCCEEDED".equals(run.getStatus())
                    || !i.getId().equals(event.getInstanceId()) || !event.getId().equals(run.getEventId())
                    || !run.getId().equals(event.getCurrentAttemptId()) || !d.getRunId().equals(run.getId())) {
                throw conflict("采用必须关联原成功事件及当前尝试");
            }
            AccountExecution e = new AccountExecution();
            e.setId(IdGenerator.generate("HEXE"));
            e.setAccountId(id);
            e.setDecisionId(decisionId);
            e.setInstanceId(i.getId());
            e.setVersionId(b.getVersionId());
            e.setAttemptId(b.getId());
            e.setDecisionTime(event.getLogicalTime());
            e.setRevision(0L);
            e.setAdoptionStatus("REJECTED");
            e.setExecutionStatus("NO_ACTION");
            e.setReason("STALE_DECISION_OR_ACCOUNT_REVISION");
            boolean fresh = "RUNNING".equals(i.getStatus()) && run.getInstanceRevision() + 1 == i.getRevision();
            if (fresh) {
                try {
                    fresh = reader.locked(i, event.getLogicalTime()).equals(reader.parse(run.getInvestmentStateJson()));
                } catch (BusinessException stale) { fresh = false; }
            }
            if (fresh && !"VALID".equals(d.getStatus())) {
                e.setAdoptionStatus("HOLD".equals(d.getStatus()) ? "ADOPTED" : "REJECTED");
                e.setReason(d.getStatus() + "_NO_ORDINARY_REBALANCE");
            } else if (fresh) {
                JsonNode config = reader.parse(d.getResultJson()).path("configuration");
                TreeSet<String> codes = new TreeSet<>();
                config.path("weights").fieldNames().forEachRemaining(codes::add);
                StrategyRunnerProtocol.verifyConfiguration(config, codes);
                if (codes.size() > 500 || codes.stream().anyMatch(code -> !code.matches("[0-9]{6}\\.(SH|SZ)"))) {
                    throw invalid("H策略配置超出股票有界能力");
                }
                if (!prepared.toLocalDate().equals(reader.now().toLocalDate())) { throw conflict("采用跨业务日期"); }
                e.setConfigurationJson(config.toString());
                e.setEffectiveDate(window.next(reader.now().atOffset(ZoneOffset.ofHours(8)).toInstant(), days));
                e.setAdoptionStatus("ADOPTED");
                e.setExecutionStatus("PENDING_WINDOW");
                e.setReason("WAITING_POST_ACTION_PLAN");
                cancelPending(i.getId(), "SUPERSEDED_BY:" + decisionId);
            }
            executions.insert(e);
            return view(e);
        });
    }

    /** No S gate is held during market/quantity calls. S instance -> H lock serializes replacement. */
    @Override
    public JsonNode plan(String id, String executionId) {
        return plan(id, executionId, false);
    }

    /** A stale consumer scan must not regenerate a MANUAL preview already returned to the user. */
    private JsonNode plan(String id, String executionId, boolean pendingOnly) {
        AccountExecution observed = owned(id, executionId);
        return tx.execute(status -> {
            StrategyInstance i = instances.lock(observed.getInstanceId());
            AccountExecution e = owned(id, executionId);
            if (terminal(e) || pendingOnly && "READY".equals(e.getExecutionStatus())) { return view(e); }
            DailyStrategyBinding b = reader.require(i, true);
            requireExecutable(i, b, e);
            if (expire(e)) { return view(e); }
            due(e);
            trades.synchronize(id);
            ObjectNode prepared = preparePlan(b, e);
            e.setPlanJson(prepared.toString());
            e.setExecutionStatus("READY");
            e.setReason("WAITING_" + b.getConfirmationMode() + "_CONFIRMATION");
            e.setRevision(e.getRevision() + 1);
            executions.updateById(e);
            return view(e);
        });
    }

    /** A ready original is revalidated against current quantities, account revision, date and quotes. */
    @Override
    public JsonNode confirm(String id, String executionId, long expectedRevision) {
        AccountExecution observed = owned(id, executionId);
        return tx.execute(status -> {
            StrategyInstance i = instances.lock(observed.getInstanceId());
            AccountExecution e = owned(id, executionId);
            if (Set.of("COMPLETED", "PARTIAL").contains(e.getExecutionStatus())) { return view(e); }
            DailyStrategyBinding b = reader.require(i, true);
            if (e.getRevision() != expectedRevision || !"READY".equals(e.getExecutionStatus())) {
                throw conflict("方案修订已变化或尚未预览");
            }
            requireExecutable(i, b, e);
            if (expire(e)) { return view(e); }
            due(e);
            trades.synchronize(id);
            JsonNode old = reader.parse(e.getPlanJson());
            ObjectNode current = preparePlan(b, e);
            if (!old.path("input").equals(current.path("input"))
                    || old.path("accountVersion").asLong(-1) != current.path("accountVersion").asLong(-2)
                    || !old.path("bindingId").equals(current.path("bindingId"))) {
                throw conflict("账户修订或参考价已变化，请重新生成方案");
            }
            AccountRebalanceResult sizing = json.convertValue(current.path("sizing"), AccountRebalanceResult.class);
            ArrayNode refs = json.createArrayNode();
            boolean incomplete = false;
            boolean failedSale = false;
            for (AccountRebalanceResult.Line line : sizing.lines()) {
                if (new BigDecimal(line.quantity()).signum() == 0 || failedSale && "BUY".equals(line.side())) {
                    incomplete = true;
                    continue;
                }
                Account a = reader.account(id, false);
                String key = "H09:" + e.getId() + ":" + line.assetCode() + ":" + line.side();
                AccountOrderRequest request = new AccountOrderRequest(key, line.assetCode(), line.side(), line.quantity(), a.getVersion());
                AccountOrderPreviewView preview = trades.dailyPlanPreview(id, e.getId(), request);
                if (new BigDecimal(preview.referencePrice()).compareTo(new BigDecimal(
                        current.path("input").path("prices").path(line.assetCode()).asText())) != 0) {
                    throw conflict("确认期间参考价变化，请重新预览");
                }
                AccountOrderView order = trades.dailyPlanSubmit(id, e.getId(), new AccountOrderRequest(key,
                    line.assetCode(), line.side(), line.quantity(), a.getVersion(), preview.fingerprint()));
                trades.synchronize(id);
                AccountOrder filled = orders.selectById(order.id());
                refs.addObject().put("orderId", filled.getId()).put("status", filled.getStatus());
                if (!"FILLED".equals(filled.getStatus())) {
                    incomplete = true;
                    if ("SELL".equals(line.side())) { failedSale = true; }
                }
                if ("CASH_OR_FEE_LIMIT".equals(line.reason())) { incomplete = true; }
            }
            if (expired(e)) { throw conflict("确认跨业务日期，事务已回滚"); }
            e.setExecutionStatus(incomplete ? "PARTIAL" : "COMPLETED");
            e.setReason(incomplete ? "CASH_FEE_OR_ORDER_REJECTION" : "ORIGINAL_H_TRADES_CONFIRMED");
            e.setRevision(e.getRevision() + 1);
            Account a = reader.account(id, false);
            ObjectNode result = json.createObjectNode().put("investmentStateId", e.getId() + ":RESULT");
            result.set("orders", refs);
            result.set("actualState", actual.snapshot(a, reader.now().atOffset(ZoneOffset.ofHours(8)), a.getVersion()));
            e.setResultJson(result.toString());
            executions.updateById(e);
            return view(e);
        });
    }

    /** Cancelling a plan never reverses a confirmed fill or its original cash/position facts. */
    @Override
    public JsonNode cancel(String id, String executionId, long expectedRevision) {
        AccountExecution observed = owned(id, executionId);
        return tx.execute(status -> {
            instances.lock(observed.getInstanceId());
            reader.account(id, true);
            AccountExecution e = owned(id, executionId);
            if ("CANCELLED".equals(e.getExecutionStatus())) { return view(e); }
            if (e.getRevision() != expectedRevision || terminal(e)) { throw conflict("已确认或修订变化，不能取消"); }
            trades.cancelStrategyOrders(id, e.getId());
            e.setExecutionStatus("CANCELLED");
            e.setReason("USER_CANCELLED");
            e.setRevision(e.getRevision() + 1);
            executions.updateById(e);
            return view(e);
        });
    }

    @Override
    public JsonNode execution(String id, String executionId) { return view(owned(id, executionId)); }

    @Override
    public JsonNode state(String id, String stateId) {
        reader.account(id, false);
        if (stateId != null && stateId.endsWith(":RESULT")) {
            return reader.parse(owned(id, stateId.substring(0, stateId.length() - 7)).getResultJson()).path("actualState");
        }
        DailyAccountState state = states.selectById(stateId);
        if (state == null || !id.equals(state.getAccountId())) { throw conflict("原H状态不属于账户"); }
        return reader.parse(state.getStateJson());
    }

    /** Bounded catch-up uses original decisions only, never fabricates work for missing/failed S events. */
    @Override
    public void consume() {
        List<DailyStrategyBinding> batch = bindings.selectList(new QueryWrapper<DailyStrategyBinding>()
            .isNotNull("active_account_key").gt("id", afterAccount).orderByAsc("id").last("LIMIT 100"));
        afterAccount = batch.size() < 100 ? "" : batch.get(batch.size() - 1).getId();
        for (DailyStrategyBinding b : batch) {
            if (b.getInstanceId() == null) { continue; }
            try {
                for (StrategyDecision d : decisions.selectList(new QueryWrapper<StrategyDecision>()
                        .eq("instance_id", b.getInstanceId()).notInSql("id", "SELECT decision_id FROM research_account_execution")
                        .orderByAsc("id").last("LIMIT 20"))) {
                    adopt(b.getAccountId(), d.getId());
                }
                for (AccountExecution e : executions.selectList(new QueryWrapper<AccountExecution>()
                        .eq("instance_id", b.getInstanceId()).in("execution_status", "PENDING_WINDOW", "READY")
                        .le("effective_date", reader.now().toLocalDate()).orderByAsc("decision_time", "id").last("LIMIT 20"))) {
                    if (reader.now().toLocalTime().isBefore(LocalTime.of(9, 15))) { continue; }
                    JsonNode planned = "AUTO".equals(b.getConfirmationMode()) ? plan(b.getAccountId(), e.getId())
                        : "PENDING_WINDOW".equals(e.getExecutionStatus()) ? plan(b.getAccountId(), e.getId(), true) : view(e);
                    if ("AUTO".equals(b.getConfirmationMode()) && "READY".equals(planned.path("executionStatus").asText())) {
                        confirm(b.getAccountId(), e.getId(), planned.path("revision").asLong());
                    } else if ("READY".equals(planned.path("executionStatus").asText()) && expired(e)) {
                        plan(b.getAccountId(), e.getId());
                    }
                }
            } catch (RuntimeException failure) {
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("日常H执行等待重试 accountId={} cause={}",
                    b.getAccountId(), failure.getClass().getSimpleName());
                diagnostic(b, failure);
            }
        }
    }

    /** Failure writes no assets; only the still-current pending originals receive a bounded diagnostic. */
    private void diagnostic(DailyStrategyBinding b, RuntimeException failure) {
        String reason = failure instanceof BusinessException ? failure.getMessage() : "H_TRANSACTION_OR_DEPENDENCY_FAILED";
        String bounded = reason == null ? "H_DAILY_EXECUTION_FAILED" : reason.substring(0, Math.min(950, reason.length()));
        try {
            tx.executeWithoutResult(status -> {
                StrategyArtifactLocks.available(() -> instances.lockAvailable(b.getInstanceId()));
                reader.account(b.getAccountId(), true);
                DailyStrategyBinding current = bindings.active(b.getAccountId());
                if (current == null || !current.getId().equals(b.getId())) { return; }
                for (AccountExecution e : executions.selectList(new QueryWrapper<AccountExecution>()
                        .eq("instance_id", b.getInstanceId()).in("execution_status", "PENDING_WINDOW", "READY"))) {
                    if (!bounded.equals(e.getReason())) {
                        e.setReason(bounded);
                        e.setRevision(e.getRevision() + 1);
                        executions.updateById(e);
                    }
                }
            });
        } catch (RuntimeException busy) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("日常H诊断等待重试 accountId={}", b.getAccountId());
        }
    }

    /** Trusted pure sizing is shared with history; source quotes and original input remain in H. */
    private ObjectNode preparePlan(DailyStrategyBinding b, AccountExecution e) {
        Account a = reader.account(b.getAccountId(), false);
        TreeMap<String, String> quantities = new TreeMap<>(), weights = new TreeMap<>(), prices = new TreeMap<>();
        actual.holdings(a.getId()).forEach(p -> quantities.put(p.getAssetCode(), p.getQuantity().toPlainString()));
        reader.parse(e.getConfigurationJson()).path("weights").fields().forEachRemaining(v -> weights.put(v.getKey(), v.getValue().asText()));
        TreeSet<String> codes = new TreeSet<>(quantities.keySet());
        codes.addAll(weights.keySet());
        TradingDayWindow.Day day = calendar.read(e.getEffectiveDate(), false).get(e.getEffectiveDate());
        if (day == null || !day.open() || day.previousTradingDate() == null) { throw conflict("日常方案交易日历不完整"); }
        ObjectNode quotes = json.createObjectNode();
        for (String code : codes) {
            AccountMarketResult quote = market.evaluate(code, e.getEffectiveDate(), day.previousTradingDate(),
                reader.now().atOffset(ZoneOffset.ofHours(8)).toInstant(), false);
            prices.put(code, quote.referencePrice());
            quotes.set(code, json.valueToTree(quote));
        }
        AccountRebalancePlan input = new AccountRebalancePlan(1, a.getCash().subtract(a.getFrozen()).toPlainString(),
            fee, quantities, weights, prices);
        AccountRebalanceResult sizing = python.evaluateAccountRebalance(input);
        if (sizing == null || sizing.schemaVersion() != 1 || !"h-rebalance-v1".equals(sizing.calculationVersion())
                || sizing.lines() == null || sizing.lines().size() > codes.size()) { throw conflict("H数量计算协议无效"); }
        boolean seenBuy = false;
        Set<String> seen = new HashSet<>();
        for (AccountRebalanceResult.Line line : sizing.lines()) {
            if (!codes.contains(line.assetCode()) || !Set.of("BUY", "SELL").contains(line.side())
                    || new BigDecimal(line.quantity()).signum() < 0 || !seen.add(line.assetCode())
                    || seenBuy && "SELL".equals(line.side())) { throw conflict("H数量或先卖后买协议无效"); }
            seenBuy |= "BUY".equals(line.side());
        }
        ObjectNode plan = json.createObjectNode().put("accountVersion", a.getVersion()).put("bindingId", b.getId())
            .put("effectiveDate", e.getEffectiveDate().toString());
        plan.set("input", json.valueToTree(input));
        plan.set("market", quotes);
        plan.set("sizing", json.valueToTree(sizing));
        return plan;
    }

    private void empty(Account a) {
        String id = a.getId();
        if (positions.selectCount(new QueryWrapper<AccountPosition>().eq("account_id", id).gt("quantity", BigDecimal.ZERO)) > 0
                || orders.selectCount(new QueryWrapper<AccountOrder>().eq("account_id", id).eq("status", "PENDING")) > 0
                || reservations.selectCount(new QueryWrapper<AccountReservation>().eq("account_id", id).eq("status", "ACTIVE")) > 0
                || executions.selectCount(new QueryWrapper<AccountExecution>().eq("account_id", id).in("execution_status", "PENDING_WINDOW", "READY")) > 0) {
            throw conflict("管理方式切换要求无持仓、未完成委托、预留或活动任务");
        }
    }

    private void requireExecutable(StrategyInstance i, DailyStrategyBinding b, AccountExecution e) {
        if (!"RUNNING".equals(i.getStatus()) || !b.getId().equals(e.getAttemptId())
                || !b.getVersionId().equals(e.getVersionId()) || !"ADOPTED".equals(e.getAdoptionStatus())) {
            throw conflict("原方案运行关系已失效");
        }
    }

    private void due(AccountExecution e) {
        if (e.getEffectiveDate() == null || reader.now().toLocalDate().isBefore(e.getEffectiveDate())
                || reader.now().toLocalTime().isBefore(LocalTime.of(9, 15))) { throw conflict("方案尚未到权益后执行窗口"); }
    }

    private boolean expired(AccountExecution e) {
        return e.getEffectiveDate() != null && reader.now().toLocalDate().isAfter(e.getEffectiveDate());
    }

    private boolean expire(AccountExecution e) {
        if (!expired(e)) { return false; }
        e.setExecutionStatus("EXPIRED");
        e.setReason("DAILY_CONFIRMATION_DATE_OR_WINDOW_EXPIRED");
        e.setRevision(e.getRevision() + 1);
        executions.updateById(e);
        return true;
    }

    private boolean terminal(AccountExecution e) { return !Set.of("PENDING_WINDOW", "READY").contains(e.getExecutionStatus()); }

    private DailyStrategyBinding binding(String id) {
        DailyStrategyBinding b = bindings.active(id);
        if (b == null) { throw conflict("账户尚未绑定日常策略"); }
        return b;
    }

    private AccountExecution owned(String id, String executionId) {
        reader.account(id, false);
        AccountExecution e = executions.selectById(executionId);
        if (e == null || !id.equals(e.getAccountId())) { throw conflict("原方案不属于账户"); }
        return e;
    }

    private AccountExecution adopted(String id) {
        return executions.selectOne(new QueryWrapper<AccountExecution>().eq("decision_id", id));
    }

    private void scope(DailyStrategyBinding b, StrategyDecision d) {
        if (d == null || !Objects.equals(b.getInstanceId(), d.getInstanceId()) || !b.getVersionId().equals(d.getVersionId())) {
            throw conflict("账户策略决策关联信息或固定版本不匹配");
        }
    }

    private void cancelPending(String instance, String reason) {
        for (AccountExecution e : executions.selectList(new QueryWrapper<AccountExecution>().eq("instance_id", instance)
                .in("execution_status", "PENDING_WINDOW", "READY"))) {
            e.setExecutionStatus("CANCELLED");
            e.setReason(reason);
            e.setRevision(e.getRevision() + 1);
            executions.updateById(e);
        }
    }

    private JsonNode bindingView(DailyStrategyBinding b) {
        ObjectNode node = json.valueToTree(b);
        node.set("arrangement", reader.parse(b.getArrangementJson()));
        node.remove("arrangementJson");
        node.set("instance", b.getInstanceId() == null ? json.nullNode() : json.valueToTree(runtime.instance(b.getInstanceId())));
        return node;
    }

    private JsonNode view(AccountExecution e) {
        ObjectNode node = json.valueToTree(e);
        node.set("configuration", reader.parse(e.getConfigurationJson()));
        node.set("plan", reader.parse(e.getPlanJson()));
        node.set("result", reader.parse(e.getResultJson()));
        node.remove(List.of("configurationJson", "planJson", "resultJson"));
        return node;
    }

    private void version(Account a, long expected) {
        if (expected < 0 || a.getVersion() != expected) { throw conflict("账户修订已变化，请重载"); }
    }

    private void bump(Account a) {
        a.setVersion(a.getVersion() + 1);
        a.setUpdatedAt(LocalDateTime.ofInstant(reader.now().atOffset(ZoneOffset.ofHours(8)).toInstant(), ZoneOffset.UTC));
        accounts.replace(a);
    }

    private BusinessException conflict(String reason) { return new BusinessException(40901, reason); }
    private BusinessException invalid(String reason) { return new BusinessException(40001, reason); }
}
