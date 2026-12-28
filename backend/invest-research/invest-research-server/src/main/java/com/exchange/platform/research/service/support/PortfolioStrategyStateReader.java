package com.exchange.platform.research.service.support;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.PortfolioValuationPlan;
import com.exchange.platform.data.client.dto.PortfolioValuationResult;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** P prepares real theoretical state outside S locks, then fences only original local facts. */
@Component
public class PortfolioStrategyStateReader {
    private final PortfolioMapper portfolios;
    private final PortfolioStrategyBindingMapper bindings;
    private final PortfolioStrategyFactsMapper facts;
    private final PortfolioStrategyStateMapper states;
    private final PortfolioConfigurationMemberMapper members;
    private final PortfolioValuationData data;
    private final DataServiceClient python;
    private final PublishedTradingCalendar calendar;
    private final TradingDayWindow window;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate tx;

    /** The only remote work is preparation; all final locks stay local and short. */
    public PortfolioStrategyStateReader(PortfolioMapper portfolios, PortfolioStrategyBindingMapper bindings,
            PortfolioStrategyFactsMapper facts, PortfolioStrategyStateMapper states,
            PortfolioConfigurationMemberMapper members, PortfolioValuationData data, DataServiceClient python,
            PublishedTradingCalendar calendar, TradingDayWindow window, ObjectMapper json, Clock clock,
            PlatformTransactionManager manager) {
        this.portfolios = portfolios;
        this.bindings = bindings;
        this.facts = facts;
        this.states = states;
        this.members = members;
        this.data = data;
        this.python = python;
        this.calendar = calendar;
        this.window = window;
        this.json = json;
        this.clock = clock;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** Shanghai server time is the sole P business clock; product requests never supply it. */
    public LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), TradingDayWindow.ZONE).withNano(0);
    }

    /** Read fixed ownership, local current chain and both logical/current cutovers under P lock. */
    public Facts local(StrategyInstance instance, LocalDateTime logical) {
        Portfolio p = StrategyArtifactLocks.available(() -> portfolios.lockNowait(instance.getExecutionObjectId()), "组合正在修改，请稍后重试");
        require(p, instance);
        PortfolioStrategyBinding binding = bindings.selectById(p.getId());
        if (binding != null && !binding.getInstanceId().equals(instance.getId())) {
            throw conflict("组合已有固定运行实例");
        }
        if (logical == null || logical.isAfter(now())) {
            throw conflict("P逻辑时点超前");
        }
        List<PortfolioConfiguration> history = facts.configurations(p.getId());
        List<PortfolioSnapshot> chain = facts.snapshots(p.getId());
        if (history.size() > 10000 || chain.size() > 10000) {
            throw conflict("P状态原链超过本次有界读取能力");
        }
        PortfolioConfiguration effective = effective(history, logical);
        PortfolioConfiguration current = effective(history, now());
        if (!Objects.equals(effective == null ? null : effective.getId(), current == null ? null : current.getId())) {
            throw conflict("逻辑事件早于P当前已生效状态，不能回填旧配置");
        }
        PortfolioSnapshot latest = chain.isEmpty() ? null : chain.get(chain.size() - 1);
        if (latest != null && latest.getTradeDate().atTime(18, 0).isAfter(logical)) {
            throw conflict("P原快照晚于逻辑事件");
        }
        ObjectNode fingerprint = json.createObjectNode().put("portfolio", p.getId()).put("version", p.getVersion())
            .put("instance", instance.getId()).put("status", p.getStatus());
        fingerprint.set("configurations", json.valueToTree(history));
        fingerprint.set("snapshots", json.valueToTree(chain.stream().map(s -> List.of(s.getId(), s.getRevision())).toList()));
        fingerprint.put("effective", effective == null ? null : effective.getId());
        return new Facts(p, history, chain, effective, latest, StrategyRunnerProtocol.hash(fingerprint));
    }

    /** Builds and retains immutable source evidence; never holds a gate or P lock across HTTP. */
    public PortfolioStrategyState prepare(StrategyInstance instance, LocalDateTime logical) {
        Facts original = tx.execute(status -> local(instance, logical));
        PortfolioStrategyState existing = states.original(original.portfolio().getId(), logical, original.hash());
        if (existing != null) {
            return existing;
        }
        ObjectNode state = json.createObjectNode().put("executionObjectId", original.portfolio().getId())
            .put("asOf", logical.toString()).put("revision", Long.parseLong(original.hash().substring(0, 15), 16));
        ObjectNode evidence = json.createObjectNode().put("kind", "INITIAL_REFERENCE")
            .put("inputHash", original.hash());
        ObjectNode holdings = state.putObject("holdings");
        PortfolioValuationResult value = null;
        Map<LocalDate, TradingDayWindow.Day> days = Map.of();
        if (original.effective() == null) {
            if (original.latest() != null) {
                throw conflict("P配置与原快照链不一致");
            }
            // Explicit pre-publication theoretical reference. It is not a successful NAV/return fact.
            state.put("netValue", "1").put("cashWeight", "1");
        } else {
            LocalDate first = original.history().stream().filter(c -> "ACCEPTED".equals(c.getState()))
                .map(PortfolioConfiguration::getEffectiveDate).min(LocalDate::compareTo).orElseThrow();
            days = calendar.readRange(first.minusDays(10), logical.toLocalDate());
            TradingDayWindow.Day day = days.get(logical.toLocalDate());
            if (day == null) {
                throw conflict("缺少P状态交易日历");
            }
            LocalDate expected = window.lastOnOrBefore(logical.toLocalTime().isBefore(LocalTime.of(18, 0))
                ? logical.toLocalDate().minusDays(1) : logical.toLocalDate(), days);
            LocalDate latestDate = original.latest() == null ? null : original.latest().getTradeDate();
            if (!expected.isBefore(first) && !expected.equals(latestDate)
                    || expected.isBefore(first) && latestDate != null) {
                throw conflict("P-04原快照缺日或失效，须先顺序估值，不能补造空仓");
            }
            validateChain(original, days, first);
            PortfolioValuationResult previous = original.latest() == null ? null : result(original.latest());
            boolean opening = day.open() && !logical.toLocalTime().isBefore(LocalTime.of(9, 15))
                && (latestDate == null || latestDate.isBefore(day.date()));
            if (opening) {
                PortfolioValuationPlan full = data.plan(original.effective(), members.members(original.effective().getId()),
                    day.date(), day.previousTradingDate(), previous);
                PortfolioValuationPlan plan = new PortfolioValuationPlan(full.schemaVersion(), full.tradeDate(),
                    full.previousDate(), full.configurationId(), full.assetType(), full.members(), full.previous(),
                    full.reads().stream().filter(read -> full.previousDate().toString()
                        .equals(String.valueOf(read.filters().get("trade_date")))).toList());
                try {
                    value = python.preparePortfolioOpen(plan);
                } catch (RuntimeException unavailable) {
                    throw new BusinessException(50301, "P开盘参考状态/权益来源未就绪，未执行策略");
                }
                if (value == null || value.schemaVersion() != 1 || !"p-theory-v1".equals(value.calculationVersion())
                        || !day.date().equals(value.tradeDate()) || !day.previousTradingDate().equals(value.previousDate())
                        || !original.effective().getId().equals(value.configurationId())
                        || value.evidence() == null || !"OPEN_REFERENCE".equals(value.evidence().get("phase"))) {
                    throw conflict("P开盘参考响应身份不一致");
                }
                evidence.set("openingInput", json.valueToTree(plan));
                evidence.put("kind", "OPEN_REFERENCE");
            } else {
                if (previous == null || !original.effective().getId().equals(previous.configurationId())) {
                    throw conflict("P有效配置尚无对应原状态");
                }
                value = previous;
                evidence.put("kind", "CLOSE_SNAPSHOT");
                state.put("asOf", original.latest().getTradeDate().atTime(18, 0).toString());
            }
            state.put("netValue", value.netValue());
            BigDecimal netValue = new BigDecimal(value.netValue());
            if (netValue.signum() <= 0) {
                throw conflict("P理论状态净值非法");
            }
            BigDecimal total = BigDecimal.ZERO;
            BigDecimal totalValue = new BigDecimal(value.cashValue());
            if (totalValue.signum() < 0) {
                throw conflict("P理论状态现金非法");
            }
            ObjectNode details = evidence.putObject("holdings");
            for (PortfolioValuationResult.Position position : value.members()) {
                BigDecimal endValue = new BigDecimal(position.endValue());
                if (endValue.signum() < 0) {
                    throw conflict("P理论状态成分价值非法");
                }
                totalValue = totalValue.add(endValue);
                // Like H's Runner projection, round down from original values so independently
                // HALF_EVEN-rounded snapshot weights cannot sum above one. Originals stay intact.
                BigDecimal weight = endValue.divide(netValue, 18, RoundingMode.DOWN);
                if (weight.signum() > 0) {
                    ObjectNode detail = holding(position, original, days, logical.toLocalDate());
                    holdings.putObject(position.assetCode()).put("weight", weight.toPlainString())
                        .put("holdingDays", detail.path("holdingDays").asInt());
                    details.set(position.assetCode(), detail);
                    total = total.add(weight);
                }
            }
            if (total.compareTo(BigDecimal.ONE) > 0 || totalValue.compareTo(netValue) != 0) {
                throw conflict("P理论状态权重或净值非法");
            }
            state.put("cashWeight", BigDecimal.ONE.subtract(total).toPlainString());
            evidence.set("valuation", json.valueToTree(value));
            evidence.put("configurationId", original.effective().getId());
            evidence.put("snapshotId", original.latest() == null ? null : original.latest().getId());
            evidence.set("snapshotChain", json.valueToTree(original.chain().stream().map(PortfolioSnapshot::getId).toList()));
        }
        PortfolioStrategyState prepared = new PortfolioStrategyState();
        prepared.setId(IdGenerator.generate("PSTA"));
        prepared.setPortfolioId(instance.getExecutionObjectId());
        prepared.setLogicalTime(logical);
        prepared.setInputHash(original.hash());
        prepared.setStateJson(state.toString());
        prepared.setEvidenceJson(evidence.toString());
        if (prepared.getStateJson().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 1024 * 1024
                || prepared.getEvidenceJson().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 8 * 1024 * 1024) {
            throw conflict("P原状态证据超过有界保存能力");
        }
        prepared.setCreatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        return tx.execute(status -> {
            Facts current = local(instance, logical);
            if (!original.hash().equals(current.hash())) {
                throw conflict("P状态准备期间原事实变化，请重试");
            }
            PortfolioStrategyState same = states.original(prepared.getPortfolioId(), logical, current.hash());
            if (same != null) {
                return same;
            }
            states.insert(prepared);
            return prepared;
        });
    }

    /** Final S/P fence only reads local originals; no source lookup or re-evaluation. */
    public PortfolioStrategyState locked(StrategyInstance instance, LocalDateTime logical) {
        Facts current = local(instance, logical);
        PortfolioStrategyState prepared = states.original(instance.getExecutionObjectId(), logical, current.hash());
        if (prepared == null) {
            throw conflict("P受信状态修订变化或尚未就绪");
        }
        return prepared;
    }

    /** A permanent binding and the G1 immutable version are mandatory, even for generic S calls. */
    private void require(Portfolio p, StrategyInstance i) {
        if (p == null || !"INDEPENDENT".equals(p.getSource()) || !"STRATEGY".equals(p.getPortfolioType())
                || "ARCHIVED".equals(p.getStatus()) || !"STOCK".equals(p.getAssetTypes())
                || !p.getStrategyVersionId().equals(i.getVersionId()) || !p.getStrategyId().equals(i.getStrategyId())
                || !p.getStrategyVersion().equals(i.getVersion()) || !p.getId().equals(i.getEnvironmentAttemptId())
                || !"INDEPENDENT_PORTFOLIO".equals(i.getEnvironment())) {
            throw conflict("P运行身份、固定版本或生命周期不匹配");
        }
    }

    /** Latest ACCEPTED configuration at the requested Shanghai cutover; pending is never actual. */
    private PortfolioConfiguration effective(List<PortfolioConfiguration> history, LocalDateTime at) {
        LocalDateTime utc = at.atOffset(ZoneOffset.ofHours(8)).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
        return history.stream().filter(c -> "ACCEPTED".equals(c.getState()) && !c.getEffectiveAt().isAfter(utc))
            .reduce((a, b) -> b).orElse(null);
    }

    /** Original chain identities and the published previous-day relation must both reconcile. */
    private void validateChain(Facts f, Map<LocalDate, TradingDayWindow.Day> days, LocalDate first) {
        PortfolioSnapshot previous = null;
        for (PortfolioSnapshot snapshot : f.chain()) {
            TradingDayWindow.Day day = days.get(snapshot.getTradeDate());
            if (day == null || !day.open() || previous == null && !first.equals(day.date())
                    || previous != null && (!previous.getId().equals(snapshot.getPreviousSnapshotId())
                        || !previous.getTradeDate().equals(day.previousTradingDate()))) {
                throw conflict("P有效原快照链断裂，须修订或补算");
            }
            previous = snapshot;
        }
    }

    /** Continuous holding age and configuration allocation batches come only from actual P originals. */
    private ObjectNode holding(PortfolioValuationResult.Position position, Facts f,
            Map<LocalDate, TradingDayWindow.Day> days, LocalDate on) {
        LocalDate since = null;
        String batch = null;
        LocalDate batchDate = null;
        BigDecimal reference = BigDecimal.ONE;
        for (PortfolioSnapshot snapshot : f.chain()) {
            PortfolioValuationResult.Position old = result(snapshot).members().stream()
                .filter(p -> p.assetCode().equals(position.assetCode()) && new BigDecimal(p.currentWeight()).signum() > 0)
                .findFirst().orElse(null);
            if (old == null) {
                since = null;
                batch = null;
                reference = BigDecimal.ONE;
                continue;
            }
            if (since == null) {
                since = snapshot.getTradeDate();
            }
            if (!snapshot.getConfigurationId().equals(batch)) {
                batch = snapshot.getConfigurationId();
                batchDate = snapshot.getTradeDate();
                reference = BigDecimal.ONE;
            }
            reference = reference.multiply(BigDecimal.ONE.add(new BigDecimal(old.dailyReturn())));
        }
        if (since == null) {
            since = f.effective().getEffectiveDate();
        }
        if (!f.effective().getId().equals(batch)) {
            batch = f.effective().getId();
            batchDate = f.effective().getEffectiveDate();
            reference = BigDecimal.ONE;
        }
        LocalDate acquired = since;
        int count = (int) days.values().stream().filter(d -> d.open() && d.date().isAfter(acquired)
            && !d.date().isAfter(on)).count();
        return json.createObjectNode().put("holdingSince", since.toString()).put("holdingDays", count)
            .put("batchConfigurationId", batch).put("batchEffectiveDate", batchDate.toString())
            .put("componentValue", position.endValue()).put("theoreticalUnits", position.theoreticalUnits())
            .put("referenceReturn", reference.subtract(BigDecimal.ONE).setScale(18, java.math.RoundingMode.HALF_EVEN).toPlainString())
            .put("referenceBasis", "NORMAL_DAILY_RETURN_SINCE_ALLOCATION");
    }

    /** Parse retained P originals without source fallback. */
    public JsonNode parse(String value) {
        try {
            return json.readTree(value);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("P原状态JSON损坏", failure);
        }
    }

    /** Decode the exact original valuation, never reconstruct it from targets. */
    private PortfolioValuationResult result(PortfolioSnapshot row) {
        try {
            return json.readValue(row.getResultJson(), PortfolioValuationResult.class);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("P原快照损坏", failure);
        }
    }

    /** State changes are retryable conflicts, never successful all-cash fallbacks. */
    private BusinessException conflict(String reason) {
        return new BusinessException(40901, reason);
    }

    /** Local immutable references captured before remote preparation. */
    public record Facts(Portfolio portfolio, List<PortfolioConfiguration> history, List<PortfolioSnapshot> chain,
            PortfolioConfiguration effective, PortfolioSnapshot latest, String hash) { }
}
