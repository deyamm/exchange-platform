package com.exchange.platform.research.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.dto.StrategyRunnerResult;
import com.exchange.platform.research.api.request.StrategyInstanceCreateRequest;
import com.exchange.platform.research.api.response.StrategyEventView;
import com.exchange.platform.research.api.response.StrategyInstanceView;
import com.exchange.platform.research.api.response.StrategyVersionView;
import com.exchange.platform.research.entity.StrategyDecision;
import com.exchange.platform.research.entity.StrategyEvent;
import com.exchange.platform.research.entity.StrategyInstance;
import com.exchange.platform.research.entity.StrategyRun;
import com.exchange.platform.research.entity.StrategyVersion;
import com.exchange.platform.research.mapper.StrategyDecisionMapper;
import com.exchange.platform.research.mapper.StrategyEventMapper;
import com.exchange.platform.research.mapper.StrategyIdentityMapper;
import com.exchange.platform.research.mapper.StrategyInstanceMapper;
import com.exchange.platform.research.mapper.StrategyRunMapper;
import com.exchange.platform.research.mapper.StrategyVersionMapper;
import com.exchange.platform.research.service.StrategyRunnerService;
import com.exchange.platform.research.service.StrategyRuntimeService;
import com.exchange.platform.research.service.StrategyVersionService;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.exchange.platform.research.service.support.StrategyArtifactLocks;
import com.exchange.platform.research.service.support.StrategyEnvironmentAdapter;
import com.exchange.platform.research.service.support.StrategyRunnerProtocol;
import com.exchange.platform.research.service.support.TradingDayWindow;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Durable S event execution: local claims/commits around transaction-free G1 calculation. */
@Service
public class StrategyRuntimeServiceImpl implements StrategyRuntimeService {
    private static final Logger LOG = LoggerFactory.getLogger(StrategyRuntimeServiceImpl.class);
    private static final Set<String> ENVIRONMENTS = Set.of("INDEPENDENT_PORTFOLIO", "DAILY_ACCOUNT", "HISTORICAL_BACKTEST");
    private final StrategyInstanceMapper instances;
    private final StrategyEventMapper events;
    private final StrategyRunMapper runs;
    private final StrategyDecisionMapper decisions;
    private final StrategyVersionMapper versionRows;
    private final StrategyIdentityMapper identities;
    private final StrategyVersionService versions;
    private final StrategyRunnerService runner;
    private final PublishedTradingCalendar calendar;
    private final ObjectMapper json;
    private final TransactionTemplate transaction;
    private final Map<String, StrategyEnvironmentAdapter> adapters;
    private final int leaseSeconds;
    private String scanAfter = "";

    /** Uses only the existing research transaction manager and server-registered environment adapters. */
    public StrategyRuntimeServiceImpl(StrategyInstanceMapper instances, StrategyEventMapper events,
            StrategyRunMapper runs, StrategyDecisionMapper decisions, StrategyVersionMapper versionRows,
            StrategyIdentityMapper identities, StrategyVersionService versions, StrategyRunnerService runner,
            PublishedTradingCalendar calendar, ObjectMapper json, PlatformTransactionManager manager,
            List<StrategyEnvironmentAdapter> adapters, @Value("${strategy.runtime.lease-seconds:180}") int leaseSeconds) {
        this.instances = instances;
        this.events = events;
        this.runs = runs;
        this.decisions = decisions;
        this.versionRows = versionRows;
        this.identities = identities;
        this.versions = versions;
        this.runner = runner;
        this.calendar = calendar;
        this.json = json;
        this.transaction = new TransactionTemplate(manager);
        this.adapters = new TreeMap<>();
        for (StrategyEnvironmentAdapter adapter : adapters) {
            if (!ENVIRONMENTS.contains(adapter.environment()) || this.adapters.putIfAbsent(adapter.environment(), adapter) != null) {
                throw new IllegalStateException("策略环境适配器重复或非法");
            }
        }
        if (leaseSeconds < 30 || leaseSeconds > 600) {
            throw new IllegalArgumentException("策略租约须为30～600秒");
        }
        this.leaseSeconds = leaseSeconds;
    }

    /** Admits a fixed version and environment before saving the stopped binding. */
    @Override
    public StrategyInstanceView create(StrategyInstanceCreateRequest request) {
        if (request == null || !ENVIRONMENTS.contains(String.valueOf(request.environment()))) {
            throw invalid("执行环境非法");
        }
        identifier(request.executionObjectId());
        identifier(request.environmentAttemptId());
        StrategyVersionView version = versions.get(request.strategyId(), request.version());
        JsonNode arrangement = request.arrangement();
        validateArrangement(arrangement, version.snapshot().path("effective").path("events"));
        StrategyInstance instance = new StrategyInstance();
        instance.setId(IdGenerator.generate("SIN"));
        instance.setStrategyId(version.strategyId());
        instance.setVersionId(version.id());
        instance.setVersion(version.version());
        instance.setEnvironment(request.environment());
        instance.setExecutionObjectId(request.executionObjectId());
        instance.setEnvironmentAttemptId(request.environmentAttemptId());
        instance.setArrangementJson(arrangement.toString());
        instance.setStatus("STOPPED");
        instance.setRevision(0L);
        instance.setStateJson("{}");
        StrategyEnvironmentAdapter adapter = adapter(instance);
        LocalDateTime logical = adapter.logicalTime(instance);
        instance.setScheduleDate(logical.toLocalDate());
        JsonNode state = adapter.read(instance, logical);
        runner.validate(instance.getStrategyId(), instance.getVersion(), eventIdentity(instance, "admission", "DECISION", logical, 0));
        return transaction.execute(status -> {
            instances.lockArtifactGate();
            fixedIdentity(instance);
            requireSameState(state, adapter.lock(instance, logical));
            instance.setCreatedAt(instances.now());
            instance.setUpdatedAt(instance.getCreatedAt());
            instances.insert(instance);
            adapter.created(instance);
            return view(instance);
        });
    }

    /** Stop invalidates the active attempt immediately; restart preserves the isolated state chain. */
    @Override
    public StrategyInstanceView control(String id, long expectedRevision, boolean running) {
        StrategyInstance before = requireInstance(id);
        LocalDateTime logical = null;
        JsonNode state = null;
        if (running) {
            logical = adapter(before).logicalTime(before);
            state = adapter(before).read(before, logical);
            runner.validate(before.getStrategyId(), before.getVersion(), eventIdentity(before, "admission", "DECISION", logical, 0));
        }
        LocalDateTime admittedTime = logical;
        JsonNode admittedState = state;
        try {
            return transaction.execute(status -> {
                StrategyInstance instance = lockInstance(id);
                if (expectedRevision < 0 || instance.getRevision() != expectedRevision) {
                    throw conflict("实例修订已变化");
                }
                if ((running ? "RUNNING" : "STOPPED").equals(instance.getStatus())) {
                    return view(instance);
                }
                if (running) {
                    fixedIdentity(instance);
                    requireSameState(admittedState, adapter(instance).lock(instance, admittedTime));
                    instance.setStatus("RUNNING");
                    instance.setScheduleDate(admittedTime.toLocalDate());
                    if (instance.getRevision() > 0) {
                        instance.setScheduleNotBefore(admittedTime);
                    }
                    instance.setActiveObjectKey(StrategyRunnerProtocol.hash(json.createArrayNode()
                        .add(instance.getEnvironment()).add(instance.getExecutionObjectId())));
                } else {
                    cancelActive(instance, "实例停止");
                    events.cancelPending(id, instances.now());
                    instance.setStatus("STOPPED");
                    instance.setActiveObjectKey(null);
                    adapter(instance).stopped(instance);
                }
                instance.setRevision(instance.getRevision() + 1);
                save(instance);
                return view(instance);
            });
        } catch (DuplicateKeyException occupied) {
            throw conflict("执行对象已有有效策略实例");
        }
    }

    /** Reads only the saved control record. */
    @Override
    public StrategyInstanceView instance(String id) {
        return view(requireInstance(id));
    }

    /** Saved acceptance/status read; original result analysis belongs to G3. */
    @Override
    public StrategyEventView event(String id) {
        return view(requireEvent(id));
    }

    /** Manual requests use exactly the saved event time on the environment's logical day. */
    @Override
    public StrategyEventView manual(String id, String type) {
        StrategyInstance instance = requireInstance(id);
        if ("HISTORICAL_BACKTEST".equals(instance.getEnvironment())) {
            throw invalid("历史事件仅由受信任务时钟驱动");
        }
        LocalDateTime current = adapter(instance).logicalTime(instance);
        LocalDateTime logical = arrangedTime(instance, type, current.toLocalDate());
        return trigger(id, type, logical, "MANUAL");
    }

    /** Enqueues one stable logical event; all trigger sources share the same database unique key. */
    @Override
    public StrategyEventView trigger(String id, String type, LocalDateTime logical, String source) {
        StrategyInstance before = requireInstance(id);
        if (!Set.of("MANUAL", "SCHEDULED", "HISTORICAL").contains(String.valueOf(source)) || logical == null
                || !logical.equals(arrangedTime(before, type, logical.toLocalDate()))
                || logical.isAfter(adapter(before).logicalTime(before))
                || logical.toLocalDate().isBefore(before.getCreatedAt().toLocalDate())
                    && !"HISTORICAL_BACKTEST".equals(before.getEnvironment())
                || "HISTORICAL".equals(source) != "HISTORICAL_BACKTEST".equals(before.getEnvironment())
                    && !"MANUAL".equals(source)) {
            throw invalid("触发来源、逻辑时钟或固定运行安排不相容");
        }
        requireOpen(logical.toLocalDate());
        return transaction.execute(status -> {
            StrategyInstance instance = lockInstance(id);
            requireRunning(instance);
            StrategyEvent existing = events.logical(id, type, logical);
            if (existing != null) {
                return view(existing);
            }
            if (instance.getScheduleNotBefore() != null
                    && logical.isBefore(instance.getScheduleNotBefore())) {
                throw conflict("停止期间的已过安排不能在重启后补跑");
            }
            if (parse(instance.getStateJson()).has("asOf")
                    && logical.isBefore(LocalDateTime.parse(parse(instance.getStateJson()).path("asOf").asText()))) {
                throw conflict("逻辑事件早于已提交状态");
            }
            StrategyEvent event = new StrategyEvent();
            event.setId(IdGenerator.generate("SEV"));
            event.setInstanceId(id);
            event.setEventType(type);
            event.setLogicalTime(logical);
            event.setTriggerSource(source);
            event.setStatus("PENDING");
            event.setAttemptCount(0);
            event.setCreatedAt(instances.now());
            event.setUpdatedAt(event.getCreatedAt());
            events.insert(event);
            return view(event);
        });
    }

    /** Cancels pending/running work under the owning instance lock, retaining all original facts. */
    @Override
    public StrategyEventView cancel(String id) {
        StrategyEvent before = requireEvent(id);
        return transaction.execute(status -> {
            StrategyInstance instance = lockInstance(before.getInstanceId());
            StrategyEvent event = requireEvent(id);
            if (Set.of("PENDING", "RUNNING").contains(event.getStatus())) {
                if (id.equals(instance.getActiveEventId())) {
                    cancelActive(instance, "事件取消");
                    save(instance);
                } else {
                    event.setStatus("CANCELLED");
                    save(event);
                }
            } else if (!"CANCELLED".equals(event.getStatus())) {
                throw conflict("终态事件不可取消");
            }
            return view(requireEvent(id));
        });
    }

    /** Retry reopens only failures, never cancelled/successful events or another environment attempt. */
    @Override
    public StrategyEventView retry(String id) {
        StrategyEvent before = requireEvent(id);
        return transaction.execute(status -> {
            StrategyInstance instance = lockInstance(before.getInstanceId());
            requireRunning(instance);
            StrategyEvent event = requireEvent(id);
            if (!"FAILED".equals(event.getStatus())) {
                throw conflict("仅失败事件可重试");
            }
            event.setStatus("PENDING");
            save(event);
            return view(event);
        });
    }

    /** A worker owns one persisted attempt, then performs all remote reads/calculation outside transactions. */
    @Override
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public void execute(String id) {
        String instanceId = requireEvent(id).getInstanceId();
        Claim claim = transaction.execute(status -> claim(id, instanceId));
        if (claim == null) {
            return;
        }
        StrategyRunnerResult result = null;
        java.util.concurrent.atomic.AtomicReference<StrategyRunnerResult> received =
            new java.util.concurrent.atomic.AtomicReference<>();
        try {
            StrategyInstance instance = claim.instance();
            JsonNode fixed = transaction.execute(status -> {
                guard(claim);
                JsonNode identity = fixedIdentity(instance);
                claim.run().setIdentityJson(identity.toString());
                runs.updateById(claim.run());
                return identity;
            });
            JsonNode investment = adapter(instance).read(instance, claim.event().getLogicalTime()).deepCopy();
            ObjectNode event = eventIdentity(instance, id, claim.event().getEventType(), claim.event().getLogicalTime(),
                investment.path("revision").asLong(-1));
            event.put("actualTime", claim.run().getStartedAt().format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME));
            transaction.executeWithoutResult(status -> {
                guard(claim);
                claim.run().setInvestmentStateJson(investment.toString());
                claim.run().setEventJson(event.toString());
                runs.updateById(claim.run());
            });
            result = runner.evaluate(instance.getStrategyId(), instance.getVersion(), event, investment,
                parse(claim.run().getPriorStateJson()), plan -> transaction.executeWithoutResult(status -> {
                    guard(claim);
                    claim.run().setPlanJson(bounded(plan));
                    runs.updateById(claim.run());
                }), received::set);
            StrategyRunnerResult computed = result;
            transaction.executeWithoutResult(status -> commit(claim, fixed, investment, computed));
        } catch (RuntimeException failure) {
            // Commit SQL errors roll back first. A separate short transaction records failure, never a half decision.
            StrategyRunnerResult response = result == null ? received.get() : result;
            transaction.executeWithoutResult(status -> fail(claim, response, failure));
            LOG.warn("策略事件未提交 eventId={} runId={} cause={}", id, claim.run().getId(), failure.getClass().getSimpleName());
        }
    }

    /** Claims/reclaims under the instance lock; a late holder cannot commit after token/attempt replacement. */
    private Claim claim(String id, String instanceId) {
        StrategyInstance instance = lockInstance(instanceId);
        recover(instance);
        StrategyEvent event = requireEvent(id);
        if (!"RUNNING".equals(instance.getStatus())) {
            if ("PENDING".equals(event.getStatus())) {
                event.setStatus("CANCELLED");
                save(event);
            }
            return null;
        }
        if (!"PENDING".equals(event.getStatus()) || instance.getActiveEventId() != null
                || events.earlier(instance.getId(), id, event.getLogicalTime(), event.getEventType()) > 0) {
            return null;
        }
        LocalDateTime time = instances.now();
        StrategyRun run = new StrategyRun();
        run.setId(IdGenerator.generate("SRN"));
        run.setEventId(id);
        run.setAttemptNo(event.getAttemptCount() + 1);
        run.setLeaseToken(IdGenerator.generate("SLT"));
        run.setLeaseUntil(time.plusSeconds(leaseSeconds));
        run.setStatus("RUNNING");
        run.setInstanceRevision(instance.getRevision());
        run.setIdentityJson("{}");
        run.setEventJson(eventIdentity(instance, id, event.getEventType(), event.getLogicalTime(), 0).toString());
        run.setPriorStateJson(instance.getStateJson());
        run.setStartedAt(time);
        runs.insert(run);
        event.setStatus("RUNNING");
        event.setAttemptCount(run.getAttemptNo());
        event.setCurrentAttemptId(run.getId());
        save(event);
        instance.setActiveEventId(id);
        save(instance);
        return new Claim(instance, event, run);
    }

    /** All original facts and the next Runner state share this single effective Spring transaction. */
    private void commit(Claim claim, JsonNode fixed, JsonNode investment, StrategyRunnerResult result) {
        StrategyInstance instance = guard(claim);
        if (!fixed.equals(fixedIdentity(instance))) {
            throw conflict("固定版本或策略启停世代变化");
        }
        requireSameState(investment, adapter(instance).lock(instance, claim.event().getLogicalTime()));
        if (!Set.of("VALID", "HOLD", "NO_DECISION", "FAILED").contains(result.status())) {
            throw invalid("计算结果状态非法");
        }
        if ("FAILED".equals(result.status())) {
            fail(claim, result, invalid("Runner返回FAILED"));
            return;
        }
        StrategyRun run = runs.lock(claim.run().getId());
        String original = bounded(json.valueToTree(result));
        // Strategy/environment locks may have waited. Check the database lease again after all blocking admission work.
        guard(claim);
        StrategyDecision decision = new StrategyDecision();
        decision.setId(IdGenerator.generate("SDC"));
        decision.setEventId(claim.event().getId());
        decision.setRunId(run.getId());
        decision.setInstanceId(instance.getId());
        decision.setVersionId(instance.getVersionId());
        decision.setStatus(result.status());
        decision.setResultJson(original);
        decision.setCommittedAt(instances.now());
        decisions.insert(decision);
        run.setStatus("SUCCEEDED");
        run.setResultJson(original);
        run.setFinishedAt(decision.getCommittedAt());
        runs.updateById(run);
        StrategyEvent event = requireEvent(claim.event().getId());
        event.setStatus("SUCCEEDED");
        save(event);
        if (result.state() != null && !result.state().isNull()) {
            instance.setStateJson(bounded(result.state()));
        }
        instance.setActiveEventId(null);
        instance.setRevision(instance.getRevision() + 1);
        save(instance);
    }

    /** Fences status, current attempt/token, lease and instance revision before every retained input/commit write. */
    private StrategyInstance guard(Claim claim) {
        StrategyInstance instance = lockInstance(claim.instance().getId());
        StrategyEvent event = requireEvent(claim.event().getId());
        StrategyRun run = runs.lock(claim.run().getId());
        requireRunning(instance);
        if (!claim.event().getId().equals(instance.getActiveEventId())
                || instance.getRevision().longValue() != claim.run().getInstanceRevision().longValue()
                || !run.getId().equals(event.getCurrentAttemptId()) || !"RUNNING".equals(event.getStatus())
                || !"RUNNING".equals(run.getStatus()) || !claim.run().getLeaseToken().equals(run.getLeaseToken())
                || !run.getLeaseUntil().isAfter(instances.now())) {
            throw conflict("事件占用、租约或状态修订失效");
        }
        return instance;
    }

    /** Retains errors and late responses while preserving terminal cancellation/expiry of old attempts. */
    private void fail(Claim claim, StrategyRunnerResult result, RuntimeException failure) {
        StrategyInstance instance = lockInstance(claim.instance().getId());
        StrategyEvent event = requireEvent(claim.event().getId());
        StrategyRun run = runs.lock(claim.run().getId());
        boolean resultOmitted = false;
        if (result != null) {
            try {
                run.setResultJson(bounded(json.valueToTree(result)));
            } catch (BusinessException oversized) {
                // The same size limit must not fail the failure recorder and leave a permanently retried RUNNING event.
                resultOmitted = true;
            }
        }
        if ("RUNNING".equals(run.getStatus())) {
            run.setStatus(run.getLeaseUntil().isAfter(instances.now()) ? "FAILED" : "EXPIRED");
            run.setFinishedAt(instances.now());
            run.setDiagnosticJson(diagnostic(failure).toString());
        }
        if (resultOmitted) {
            ObjectNode diagnostic = run.getDiagnosticJson() == null ? diagnostic(failure)
                : (ObjectNode) parse(run.getDiagnosticJson());
            diagnostic.put("resultOmitted", true).put("reason", "原响应超过12MiB，未保存或采用配置");
            run.setDiagnosticJson(diagnostic.toString());
        }
        runs.updateById(run);
        if (run.getId().equals(event.getCurrentAttemptId()) && "RUNNING".equals(event.getStatus())) {
            event.setStatus("FAILED");
            save(event);
            instance.setActiveEventId(null);
            save(instance);
        }
    }

    /** Lease expiry has a retained terminal attempt and requeues the same event for a new worker attempt. */
    private void recover(StrategyInstance instance) {
        if (instance.getActiveEventId() == null) {
            return;
        }
        StrategyEvent event = requireEvent(instance.getActiveEventId());
        StrategyRun run = runs.lock(event.getCurrentAttemptId());
        if (!run.getLeaseUntil().isAfter(instances.now())) {
            run.setStatus("EXPIRED");
            run.setDiagnosticJson(diagnostic(conflict("运行租约到期，原尝试不可提交")).toString());
            run.setFinishedAt(instances.now());
            runs.updateById(run);
            event.setStatus("PENDING");
            save(event);
            instance.setActiveEventId(null);
            save(instance);
        }
    }

    /** Explicit stop/cancel is permanent for the occupied logical event, independent of remote HTTP cancellation. */
    private void cancelActive(StrategyInstance instance, String reason) {
        if (instance.getActiveEventId() != null) {
            StrategyEvent event = requireEvent(instance.getActiveEventId());
            StrategyRun run = runs.lock(event.getCurrentAttemptId());
            run.setStatus("CANCELLED");
            run.setFinishedAt(instances.now());
            run.setDiagnosticJson(diagnostic(conflict(reason)).toString());
            runs.updateById(run);
            event.setStatus("CANCELLED");
            save(event);
            instance.setActiveEventId(null);
        }
    }

    /** Local fixed snapshots, generations and retained byte identities are locked in deterministic order. */
    private JsonNode fixedIdentity(StrategyInstance instance) {
        List<String> ids = new ArrayList<>(versionRows.closure(instance.getVersionId()));
        ids.add(instance.getVersionId());
        ids.sort(String::compareTo);
        Map<String, StrategyVersion> fixed = new TreeMap<>();
        for (String id : ids) {
            StrategyVersion version = versionRows.selectById(id);
            if (version == null) {
                throw conflict("原固定版本缺失");
            }
            fixed.put(version.getStrategyId(), version);
        }
        ObjectNode result = json.createObjectNode();
        Map<String, JsonNode> references = new TreeMap<>();
        for (Map.Entry<String, StrategyVersion> entry : fixed.entrySet()) {
            JsonNode identity = parse(instances.identity(entry.getKey()));
            if (!"ACTIVE".equals(identity.path("status").asText())) {
                throw conflict("策略或固定子策略已停用");
            }
            result.set("strategy:" + entry.getKey(), identity);
        }
        for (String id : ids) {
            StrategyVersion version = versionRows.selectById(id);
            JsonNode snapshot = parse(version.getSnapshotJson());
            if (id.equals(instance.getVersionId()) && (!version.getStrategyId().equals(instance.getStrategyId())
                    || !version.getVersion().equals(instance.getVersion()))) {
                throw conflict("实例固定版本身份变化");
            }
            result.set("version:" + id, snapshot);
            for (JsonNode template : snapshot.path("templates")) {
                references.put(template.path("templateCode").asText() + "@" + template.path("version").asText(), template);
            }
        }
        for (JsonNode template : references.values()) {
            String digest = identities.lockReference(template.path("templateCode").asText(), template.path("version").asText());
            if (!template.path("implementationDigest").asText().equals(digest)) {
                throw conflict("原模板、实现或制品字节失效");
            }
        }
        return result;
    }

    /** Persistent per-instance day cursor replays missed scheduling after restart without duplicate logical events. */
    @Override
    public void tick() {
        List<StrategyInstance> batch = instances.running(scanAfter);
        scanAfter = batch.size() < 20 ? "" : batch.get(batch.size() - 1).getId();
        for (StrategyInstance instance : batch) {
            if ("HISTORICAL_BACKTEST".equals(instance.getEnvironment())) {
                continue;
            }
            try {
                schedule(instance);
            } catch (BusinessException failure) {
                LOG.warn("策略定时事件待恢复 instanceId={} code={}", instance.getId(), failure.getCode());
            }
        }
        for (StrategyEvent event : events.work()) {
            try {
                execute(event.getId());
            } catch (RuntimeException failure) {
                LOG.error("策略事件等待后续重试 eventId={} cause={}", event.getId(), failure.getClass().getSimpleName());
            }
        }
    }

    /** At most five missed calendar days per scan; holidays advance only with published calendar evidence. */
    private void schedule(StrategyInstance instance) {
        LocalDateTime current = adapter(instance).logicalTime(instance);
        JsonNode arrangement = parse(instance.getArrangementJson());
        LocalDate date = instance.getScheduleDate();
        for (int day = 0; day < 5 && !date.isAfter(current.toLocalDate()); day++, date = date.plusDays(1)) {
            Map<LocalDate, TradingDayWindow.Day> published = calendar.read(date, false);
            TradingDayWindow.Day trading = published.get(date);
            if (trading == null) {
                throw invalid("运行安排缺少交易日历");
            }
            LocalDateTime last = date.atStartOfDay();
            List<String> types = new ArrayList<>(StrategyDeclarationRules.keys(arrangement));
            types.sort(Comparator.comparing((String type) -> LocalTime.parse(arrangement.path(type).asText()))
                .thenComparing(type -> "EXIT_RISK".equals(type) ? 0 : 1));
            for (String type : types) {
                LocalDateTime time = arrangedTime(instance, type, date);
                if (time.isAfter(last)) {
                    last = time;
                }
                if (trading.open() && !time.isAfter(current)
                        && (instance.getScheduleNotBefore() == null
                            || !time.isBefore(instance.getScheduleNotBefore()))) {
                    trigger(instance.getId(), type, time, "SCHEDULED");
                }
            }
            if (last.isAfter(current)) {
                break;
            }
            LocalDate next = date.plusDays(1);
            transaction.executeWithoutResult(status -> {
                StrategyInstance locked = lockInstance(instance.getId());
                if ("RUNNING".equals(locked.getStatus()) && locked.getScheduleDate().isBefore(next)) {
                    locked.setScheduleDate(next);
                    save(locked);
                }
            });
        }
    }

    /** Requires all configured events, with fixed second-precision local times rather than caller cron/parameters. */
    private void validateArrangement(JsonNode arrangement, JsonNode configured) {
        if (arrangement == null || !arrangement.isObject() || configured.isEmpty()
                || !StrategyDeclarationRules.keys(arrangement).equals(StrategyDeclarationRules.keys(configured))) {
            throw invalid("运行安排须恰好覆盖原版本事件");
        }
        for (JsonNode value : arrangement) {
            if (!value.isTextual() || !value.asText().matches("[0-2][0-9]:[0-5][0-9]:[0-5][0-9]")) {
                throw invalid("运行时间须为上海本地HH:mm:ss");
            }
            try {
                LocalTime.parse(value.asText());
            } catch (java.time.DateTimeException failure) {
                throw invalid("运行时间非法");
            }
        }
    }

    /** Reuses published trading-day evidence; Monday-Friday is not a sufficient trading calendar. */
    private void requireOpen(LocalDate date) {
        TradingDayWindow.Day day = calendar.read(date, false).get(date);
        if (day == null || !day.open()) {
            throw invalid("逻辑事件不是已发布开市日");
        }
    }

    /** Event retry identities never replace the stable environment attempt used by G1 state isolation. */
    private ObjectNode eventIdentity(StrategyInstance instance, String event, String type, LocalDateTime logical, long revision) {
        LocalDateTime actual = instances.now();
        return json.createObjectNode().put("instanceId", instance.getId()).put("executionObjectId", instance.getExecutionObjectId())
            .put("environment", instance.getEnvironment()).put("versionId", instance.getVersionId()).put("eventId", event)
            .put("attemptId", instance.getEnvironmentAttemptId()).put("eventType", type)
            .put("logicalTime", logical.format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME))
            .put("actualTime", actual.format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME)).put("stateRevision", revision);
    }

    /** Resolves only a server-side adapter and fails closed for environments deferred to G4/D7. */
    private StrategyEnvironmentAdapter adapter(StrategyInstance instance) {
        StrategyEnvironmentAdapter adapter = adapters.get(instance.getEnvironment());
        if (adapter == null) {
            throw invalid("执行环境尚无受信适配器");
        }
        return adapter;
    }

    /** Binding identifiers are bounded opaque business values; no schema/table or investment facts are accepted. */
    private void identifier(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_.:-]{1,100}")) {
            throw invalid("执行对象或环境尝试身份非法");
        }
    }

    /** Finds the saved schedule time without allowing parameter/event overrides. */
    private LocalDateTime arrangedTime(StrategyInstance instance, String type, LocalDate date) {
        JsonNode arrangement = parse(instance.getArrangementJson());
        if (type == null || !arrangement.has(type)) {
            throw invalid("事件不属于固定版本运行安排");
        }
        return date.atTime(LocalTime.parse(arrangement.path(type).asText()));
    }

    /** Rejects environment changes even when a buggy adapter forgets to advance its numeric revision. */
    private void requireSameState(JsonNode expected, JsonNode actual) {
        if (expected == null || !expected.isObject() || !expected.equals(actual)) {
            throw conflict("执行对象绑定、投资状态修订或数据就绪变化");
        }
    }

    /** Requires a stored instance without fetching data or executing code. */
    private StrategyInstance requireInstance(String id) {
        StrategyInstance instance = instances.selectById(id);
        if (instance == null) {
            throw new BusinessException(40401, "策略实例不存在");
        }
        return instance;
    }

    /** Gate precedes instance/event/environment locks; busy H instances release the gate immediately. */
    private StrategyInstance lockInstance(String id) {
        instances.lockArtifactGate();
        StrategyInstance instance = StrategyArtifactLocks.available(() -> instances.lockAvailable(id));
        if (instance == null) {
            throw new BusinessException(40401, "策略实例不存在");
        }
        return instance;
    }

    /** Requires an original logical event. */
    private StrategyEvent requireEvent(String id) {
        StrategyEvent event = org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
            ? events.lock(id) : events.selectById(id);
        if (event == null) {
            throw new BusinessException(40401, "策略事件不存在");
        }
        return event;
    }

    /** Stopped instances cannot accept new events or commit late results. */
    private void requireRunning(StrategyInstance instance) {
        if (!"RUNNING".equals(instance.getStatus())) {
            throw conflict("策略实例已停止");
        }
    }

    /** Explicit SQL retains null release semantics and database wall time. */
    private void save(StrategyInstance instance) {
        instance.setUpdatedAt(instances.now());
        instances.save(instance);
    }

    /** Original event identity is never rewritten on retry. */
    private void save(StrategyEvent event) {
        event.setUpdatedAt(instances.now());
        events.updateById(event);
    }

    /** Stored evidence is parsed as original JSON; no fallback to current definitions. */
    private JsonNode parse(String content) {
        try {
            if (content == null) {
                throw new IllegalStateException("原运行事实缺失");
            }
            return json.readTree(content);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("原运行JSON损坏", failure);
        }
    }

    /** Leaves headroom below MySQL MEDIUMTEXT; oversized outputs must not create partial evidence. */
    private String bounded(JsonNode value) {
        String text = value.toString();
        if (text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 12 * 1024 * 1024) {
            throw invalid("运行原证据超过12MiB上限");
        }
        return text;
    }

    /** Public diagnostics never copy SQL, credentials or remote request bodies from arbitrary exceptions. */
    private ObjectNode diagnostic(RuntimeException failure) {
        return json.createObjectNode().put("code", failure instanceof BusinessException
            ? ((BusinessException) failure).getCode() : 50001).put("message", failure instanceof BusinessException
            ? failure.getMessage() : "执行或原子提交失败，未生成可采用决策").put("type", failure.getClass().getSimpleName());
    }

    /** Business validation failure. */
    private BusinessException invalid(String message) {
        return new BusinessException(40001, message);
    }

    /** Stale state/lease conflict. */
    private BusinessException conflict(String message) {
        return new BusinessException(40901, message);
    }

    /** Maps only saved instance control facts. */
    private StrategyInstanceView view(StrategyInstance instance) {
        return new StrategyInstanceView(instance.getId(), instance.getStrategyId(), instance.getVersionId(), instance.getVersion(),
            instance.getEnvironment(), instance.getExecutionObjectId(), instance.getEnvironmentAttemptId(),
            parse(instance.getArrangementJson()), instance.getStatus(), instance.getRevision());
    }

    /** Event acceptance is not a decision or adoption claim. */
    private StrategyEventView view(StrategyEvent event) {
        return new StrategyEventView(event.getId(), event.getInstanceId(), event.getEventType(), event.getLogicalTime(),
            event.getTriggerSource(), event.getStatus(), event.getAttemptCount(), event.getCurrentAttemptId());
    }

    /** Worker-owned immutable references; the database is re-read for every guard and final commit. */
    private record Claim(StrategyInstance instance, StrategyEvent event, StrategyRun run) {
    }
}
