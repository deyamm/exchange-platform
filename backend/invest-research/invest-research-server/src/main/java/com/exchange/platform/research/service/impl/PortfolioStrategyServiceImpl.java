package com.exchange.platform.research.service.impl;

import com.exchange.platform.research.service.support.AccountPortfolioIdentity;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.api.request.StrategyInstanceCreateRequest;
import com.exchange.platform.research.api.response.PortfolioTargetView;
import com.exchange.platform.research.api.response.StrategyInstanceView;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.*;
import com.exchange.platform.research.service.support.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** P adopts committed S originals. Remote preparation never holds the shared artifact gate. */
@Service
public class PortfolioStrategyServiceImpl implements PortfolioStrategyService {
    private static final Logger LOG = LoggerFactory.getLogger(PortfolioStrategyServiceImpl.class);
    private final PortfolioMapper portfolios;
    private final PortfolioStrategyBindingMapper bindings;
    private final PortfolioStrategyStateMapper states;
    private final PortfolioAdoptionMapper adoptions;
    private final PortfolioConfigurationMapper configurations;
    private final PortfolioSnapshotMapper snapshots;
    private final StrategyInstanceMapper instances;
    private final StrategyDecisionMapper decisions;
    private final StrategyEventMapper events;
    private final StrategyRunMapper runs;
    private final StrategyRuntimeService runtime;
    private final StrategyVersionService versions;
    private final PortfolioConfigurationService allocation;
    private final PortfolioStrategyStateReader reader;
    private final PortfolioMemberResolver resolver;
    private final PublishedTradingCalendar calendar;
    private final TradingDayWindow window;
    private final Clock clock;
    private final ObjectMapper json;
    private final TransactionTemplate tx;

    /** Dependencies are existing P/S boundaries plus P-owned originals; there is no H/B requirement. */
    public PortfolioStrategyServiceImpl(PortfolioMapper portfolios, PortfolioStrategyBindingMapper bindings,
            PortfolioStrategyStateMapper states, PortfolioAdoptionMapper adoptions,
            PortfolioConfigurationMapper configurations, PortfolioSnapshotMapper snapshots,
            StrategyInstanceMapper instances, StrategyDecisionMapper decisions, StrategyEventMapper events,
            StrategyRunMapper runs, StrategyRuntimeService runtime, StrategyVersionService versions,
            PortfolioConfigurationService allocation, PortfolioStrategyStateReader reader,
            PortfolioMemberResolver resolver, PublishedTradingCalendar calendar, TradingDayWindow window,
            Clock clock, ObjectMapper json, PlatformTransactionManager manager) {
        this.portfolios = portfolios;
        this.bindings = bindings;
        this.states = states;
        this.adoptions = adoptions;
        this.configurations = configurations;
        this.snapshots = snapshots;
        this.instances = instances;
        this.decisions = decisions;
        this.events = events;
        this.runs = runs;
        this.runtime = runtime;
        this.versions = versions;
        this.allocation = allocation;
        this.reader = reader;
        this.resolver = resolver;
        this.calendar = calendar;
        this.window = window;
        this.clock = clock;
        this.json = json;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** The product chooses schedule only; P supplies all five scope identities. */
    @Override
    public StrategyInstanceView create(String id, JsonNode arrangement) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio p = require(id);
        writable(p);
        if (bindings.selectById(id) != null) {
            throw conflict("组合已有固定运行实例，请恢复原实例");
        }
        return runtime.create(new StrategyInstanceCreateRequest(p.getStrategyId(), p.getStrategyVersion(),
            "INDEPENDENT_PORTFOLIO", p.getId(), p.getId(), arrangement));
    }

    /** Original identity read has no data readiness or execution side effects. */
    @Override
    public StrategyInstanceView instance(String id) {
        AccountPortfolioIdentity.requireIndependent(id);
        require(id);
        PortfolioStrategyBinding binding = bindings.selectById(id);
        return binding == null ? null : runtime.instance(binding.getInstanceId());
    }

    /** Generic S controls also invoke the P pause hook, so they cannot bypass cancellation. */
    @Override
    public StrategyInstanceView control(String id, long revision, boolean running) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio p = require(id);
        writable(p);
        return runtime.control(binding(id).getInstanceId(), revision, running);
    }

    /** Actual submission time is read again after all source/identity preparation. */
    @Override
    public JsonNode adopt(String id, String decisionId) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio p = require(id);
        StrategyInstance i = instances.selectById(binding(id).getInstanceId());
        StrategyDecision decision = decisions.selectById(decisionId);
        scope(p, i, decision);
        PortfolioAdoption old = adopted(decisionId);
        if (old != null) {
            return view(old);
        }
        StrategyEvent event = events.selectById(decision.getEventId());
        StrategyRun run = runs.selectById(decision.getRunId());
        validOriginal(i, decision, event, run);
        JsonNode configuration = reader.parse(decision.getResultJson()).path("configuration");
        Map<String, PortfolioTargetView> targets = new TreeMap<>();
        Map<LocalDate, TradingDayWindow.Day> days = Map.of();
        LocalDate effective = null;
        String rejected = null;
        try {
            if ("VALID".equals(decision.getStatus())) {
                writable(p);
                TreeSet<String> codes = new TreeSet<>();
                configuration.path("weights").fieldNames().forEachRemaining(codes::add);
                StrategyRunnerProtocol.verifyConfiguration(configuration, codes);
                if (codes.size() > 500) {
                    throw conflict("P策略配置超过500成员的有界能力");
                }
                days = calendar.read(reader.now().toLocalDate(), true);
                effective = window.next(clock.instant(), days);
                for (String code : codes) {
                    targets.put(code, resolver.resolveAt(MarketAssetType.STOCK, code, effective));
                }
            }
        } catch (BusinessException unavailable) {
            rejected = unavailable.getMessage();
        }
        Map<LocalDate, TradingDayWindow.Day> preparedDays = days;
        LocalDate preparedEffective = effective;
        String preparationFailure = rejected;
        return tx.execute(status -> {
            instances.lockArtifactGate();
            StrategyInstance locked = StrategyArtifactLocks.available(() -> instances.lockAvailable(i.getId()), "组合正在修改，请稍后重试");
            PortfolioAdoption existing = adopted(decisionId);
            if (existing != null) {
                return view(existing);
            }
            // Retained/deactivation checks lock only local S originals before the environment row.
            String admissionFailure = preparationFailure;
            if (admissionFailure == null && "VALID".equals(decision.getStatus())) {
                try {
                    versions.requireActiveRetained(locked.getVersionId());
                } catch (BusinessException unavailable) {
                    admissionFailure = unavailable.getMessage();
                }
            }
            Portfolio current = StrategyArtifactLocks.available(() -> portfolios.lockNowait(id), "组合正在修改，请稍后重试");
            scope(current, locked, decision);
            validOriginal(locked, decision, events.selectById(event.getId()), runs.selectById(run.getId()));
            PortfolioAdoption adoption = new PortfolioAdoption();
            adoption.setId(IdGenerator.generate("PADP"));
            adoption.setPortfolioId(id);
            adoption.setInstanceId(locked.getId());
            adoption.setDecisionId(decisionId);
            adoption.setVersionId(decision.getVersionId());
            adoption.setAttemptId(locked.getEnvironmentAttemptId());
            adoption.setAdoptionStatus("REJECTED");
            adoption.setReason(admissionFailure == null ? "NOT_ADOPTABLE" : admissionFailure);
            Instant submitted = clock.instant();
            adoption.setSubmittedAt(LocalDateTime.ofInstant(submitted, ZoneOffset.UTC));
            if (!"RUNNING".equals(locked.getStatus()) || "ARCHIVED".equals(current.getStatus())) {
                adoption.setReason("PORTFOLIO_OR_INSTANCE_STOPPED");
            } else if (!"VALID".equals(decision.getStatus())) {
                adoption.setAdoptionStatus("HOLD".equals(decision.getStatus()) ? "NO_ACTION" : "REJECTED");
                adoption.setReason(decision.getStatus() + "_NO_ORDINARY_REBALANCE");
            } else if (admissionFailure == null) {
                if (run.getInstanceRevision() + 1 != locked.getRevision()) {
                    adoption.setReason("STALE_INSTANCE_REVISION");
                } else {
                    PortfolioStrategyState state = null;
                    try {
                        state = reader.locked(locked, event.getLogicalTime());
                        if (!reader.parse(state.getStateJson()).equals(reader.parse(run.getInvestmentStateJson()))) {
                            throw conflict("P_STATE_CHANGED");
                        }
                    } catch (BusinessException stale) {
                        adoption.setReason("STALE_P_STATE: " + stale.getMessage());
                    }
                    if (state != null && reader.parse(state.getStateJson()).equals(reader.parse(run.getInvestmentStateJson()))) {
                        adoption.setStateId(state.getId());
                        if (!window.next(submitted, preparedDays).equals(preparedEffective)) {
                            // The outside identity proof belongs to another effective date: no half configuration.
                            throw conflict("提交校验跨越09:15或日期，请重读后重试");
                        }
                        String configurationId = allocation.acceptStrategy(current, configuration, targets, preparedEffective, submitted);
                        adoption.setConfigurationId(configurationId);
                        adoption.setAdoptionStatus("ADOPTED");
                        adoption.setReason("WAITING_EFFECTIVE_WINDOW");
                    }
                }
            }
            adoptions.insert(adoption);
            return view(adoption);
        });
    }

    /** Bounded originals and dynamic lifecycle projection; reading cannot adopt or compute. */
    @Override
    public JsonNode history(String id, int pageNo, int pageSize) {
        AccountPortfolioIdentity.requireIndependent(id);
        require(id);
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(40001, "采用历史分页超出范围");
        }
        ObjectNode result = json.createObjectNode().put("pageNo", pageNo).put("pageSize", pageSize)
            .put("total", adoptions.selectCount(new QueryWrapper<PortfolioAdoption>().eq("portfolio_id", id)));
        result.set("records", json.valueToTree(adoptions.page(id, (pageNo - 1L) * pageSize, pageSize)
            .stream().map(this::view).toList()));
        return result;
    }

    /** Exact P ownership and original ID, even when current data/Runner is unavailable. */
    @Override
    public JsonNode state(String id, String stateId) {
        AccountPortfolioIdentity.requireIndependent(id);
        require(id);
        PortfolioStrategyState original = states.selectById(stateId);
        if (original == null || !id.equals(original.getPortfolioId())) {
            throw new BusinessException(40401, "P原状态不存在");
        }
        ObjectNode contents = json.createObjectNode();
        contents.set("state", reader.parse(original.getStateJson()));
        contents.set("evidence", reader.parse(original.getEvidenceJson()));
        ObjectNode result = json.createObjectNode().put("id", original.getId())
            .put("logicalTime", original.getLogicalTime().toString());
        result.set("original", contents);
        return result;
    }

    /** Remote cutoff selection precedes gate -> S instance -> P; all lifecycle writes share one transaction. */
    @Override
    public void archive(String id, long expectedVersion) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio observed = require(id);
        writable(observed);
        Instant before = clock.instant();
        LocalDate date = before.atZone(TradingDayWindow.ZONE).toLocalDate();
        boolean history = !configurations.history(id).isEmpty();
        LocalDate cutoff = history ? window.lastOnOrBefore(date, calendar.read(date, false)) : null;
        tx.executeWithoutResult(status -> {
            instances.lockArtifactGate();
            PortfolioStrategyBinding binding = bindings.selectById(id);
            long internal = 0;
            if (binding != null) {
                StrategyInstance instance = StrategyArtifactLocks.available(() -> instances.lockAvailable(binding.getInstanceId()), "组合正在修改，请稍后重试");
                internal = "RUNNING".equals(instance.getStatus()) ? 1 : 0;
                runtime.control(instance.getId(), instance.getRevision(), false);
            }
            Portfolio p = StrategyArtifactLocks.available(() -> portfolios.lockNowait(id), "组合正在修改，请稍后重试");
            // Pause's P revision is an internal effect of this same archive, not an external edit.
            if (observed.getVersion() != expectedVersion || p.getVersion() != expectedVersion + internal) {
                throw new BusinessException(40902, "组合已变更，请重载");
            }
            writable(p);
            Instant at = clock.instant();
            if (!date.equals(at.atZone(TradingDayWindow.ZONE).toLocalDate())) {
                throw conflict("归档跨业务日期，请重试");
            }
            LocalDateTime utc = LocalDateTime.ofInstant(at, ZoneOffset.UTC);
            boolean effective = false;
            for (PortfolioConfiguration c : configurations.history(id)) {
                if ("ACCEPTED".equals(c.getState())) {
                    if (c.getEffectiveAt().isAfter(utc)) {
                        if (configurations.endPending(c.getId(), "CANCELLED", utc, null) != 1) {
                            throw conflict("归档待生效配置变化");
                        }
                    } else {
                        effective = true;
                    }
                }
            }
            p.setArchivedAt(utc);
            p.setValuationCutoffDate(effective ? cutoff : null);
            p.setStatus("ARCHIVED");
            p.setUpdatedAt(utc);
            if (portfolios.replace(p) != 1) {
                throw new BusinessException(40902, "组合已变更");
            }
        });
    }

    /** P-owned bounded consumer; SQL failures leave the original decision available for retry. */
    @Override
    public void consume() {
        for (StrategyDecision decision : adoptions.pending()) {
            StrategyInstance instance = instances.selectById(decision.getInstanceId());
            try {
                adopt(instance.getExecutionObjectId(), decision.getId());
            } catch (RuntimeException failure) {
                LOG.warn("P策略采用等待重试 decisionId={} cause={}", decision.getId(), failure.getClass().getSimpleName());
            }
        }
    }

    /** S original identity checks are independent from the P processing outcome. */
    private void scope(Portfolio p, StrategyInstance i, StrategyDecision d) {
        if (p == null || i == null || d == null || !"STRATEGY".equals(p.getPortfolioType())
                || !"INDEPENDENT".equals(p.getSource()) || !p.getId().equals(i.getExecutionObjectId())
                || !"INDEPENDENT_PORTFOLIO".equals(i.getEnvironment()) || !p.getId().equals(i.getEnvironmentAttemptId())
                || !p.getStrategyVersionId().equals(d.getVersionId()) || !i.getId().equals(d.getInstanceId())
                || !i.getVersionId().equals(d.getVersionId())) {
            throw conflict("P决策Scope或固定版本不匹配");
        }
    }

    /** An arbitrary/late output cannot be passed off as the committed decision for the current event attempt. */
    private void validOriginal(StrategyInstance i, StrategyDecision d, StrategyEvent e, StrategyRun r) {
        if (e == null || r == null || !"SUCCEEDED".equals(e.getStatus()) || !"SUCCEEDED".equals(r.getStatus())
                || !i.getId().equals(e.getInstanceId()) || !e.getId().equals(r.getEventId())
                || !r.getId().equals(e.getCurrentAttemptId())
                || !d.getEventId().equals(e.getId()) || !d.getRunId().equals(r.getId())) {
            throw conflict("P采用需要原成功事件及当前尝试");
        }
    }

    /** One immutable original adoption per S decision. */
    private PortfolioAdoption adopted(String decisionId) {
        return adoptions.selectOne(new QueryWrapper<PortfolioAdoption>().eq("decision_id", decisionId));
    }

    /** Dynamic state uses only original configuration/snapshot rows, never recomputation. */
    public JsonNode view(PortfolioAdoption a) {
        ObjectNode result = (ObjectNode) json.valueToTree(a);
        String execution = "NO_ACTION";
        if (a.getConfigurationId() != null) {
            PortfolioConfiguration c = configurations.selectById(a.getConfigurationId());
            execution = !"ACCEPTED".equals(c.getState()) ? c.getState()
                : c.getEffectiveAt().isAfter(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)) ? "PENDING" : "EFFECTIVE";
            result.put("effectiveDate", c.getEffectiveDate().toString());
            result.put("effectiveAt", c.getEffectiveDate().atTime(9, 15).toString());
            result.put("endedAt", c.getEndedAt() == null ? null : c.getEndedAt().toInstant(ZoneOffset.UTC).toString());
            result.put("replacedBy", c.getReplacedBy());
            PortfolioSnapshot latest = snapshots.latest(a.getPortfolioId());
            if (latest != null && c.getId().equals(latest.getConfigurationId())) {
                result.put("snapshotId", latest.getId());
            }
        }
        result.put("executionStatus", execution);
        return result;
    }

    /** Existence reads are not state preparation. */
    private Portfolio require(String id) {
        Portfolio p = portfolios.selectById(id);
        if (p == null) {
            throw new BusinessException(40401, "组合不存在");
        }
        return p;
    }

    /** Fixed lifetime identity is never replaced on resume. */
    private PortfolioStrategyBinding binding(String id) {
        PortfolioStrategyBinding binding = bindings.selectById(id);
        if (binding == null) {
            throw conflict("组合尚未建立运行实例");
        }
        return binding;
    }

    /** Archived P cannot restart/adopt; existing original queries stay available. */
    private void writable(Portfolio p) {
        if (!"STRATEGY".equals(p.getPortfolioType()) || !"INDEPENDENT".equals(p.getSource())
                || "ARCHIVED".equals(p.getStatus())) {
            throw conflict("组合不允许策略运行或采用");
        }
    }

    /** Existing business conflict envelope. */
    private BusinessException conflict(String reason) {
        return new BusinessException(40901, reason);
    }
}
