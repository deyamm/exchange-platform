package com.exchange.platform.research.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.api.request.StrategyRuntimeQuery;
import com.exchange.platform.research.api.response.*;
import com.exchange.platform.research.entity.BacktestAttempt;
import com.exchange.platform.research.entity.BacktestEvent;
import com.exchange.platform.research.mapper.BacktestAttemptMapper;
import com.exchange.platform.research.mapper.BacktestEventMapper;
import com.exchange.platform.research.service.*;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.exchange.platform.research.service.support.StrategyRunnerCompiler;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** B durable historical clock. Remote H/S work runs outside B control transactions and artifact gate. */
@Service
public class BacktestExecutionServiceImpl implements BacktestExecutionService {
    private static final Set<String> TERMINAL = Set.of("SUCCEEDED", "FAILED", "CANCELLED");
    private final BacktestTaskService tasks;
    private final BacktestAccountService accounts;
    private final StrategyRuntimeService runtime;
    private final StrategyRuntimeQueryService originals;
    private final StrategyRunnerCompiler compiler;
    private final BacktestAttemptMapper attempts;
    private final BacktestEventMapper receipts;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final String worker = UUID.randomUUID().toString();
    private final AtomicBoolean busy = new AtomicBoolean();
    private final AtomicReference<String> activeAttempt = new AtomicReference<>();

    /** Uses the existing MySQL transaction manager, S runtime and G2 H adapter. */
    public BacktestExecutionServiceImpl(BacktestTaskService tasks, BacktestAccountService accounts,
            StrategyRuntimeService runtime, StrategyRuntimeQueryService originals, StrategyRunnerCompiler compiler,
            BacktestAttemptMapper attempts, BacktestEventMapper receipts, ObjectMapper json,
            PlatformTransactionManager manager) {
        this.tasks = tasks;
        this.accounts = accounts;
        this.runtime = runtime;
        this.originals = originals;
        this.compiler = compiler;
        this.attempts = attempts;
        this.receipts = receipts;
        this.json = json;
        tx = new TransactionTemplate(manager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** Idempotent acceptance only; no user-supplied environment, clock, account or strategy override. */
    @Override
    public BacktestAttemptView start(String taskId, JsonNode request) {
        BacktestTaskView task = tasks.get(taskId);
        Set<String> keys = request == null || !request.isObject() ? Set.of() : StrategyDeclarationRules.keys(request);
        if (!keys.contains("requestKey") || !Set.of("requestKey", "previousAttemptId").containsAll(keys)
                || !request.path("requestKey").isTextual()
                || !request.path("requestKey").asText().matches("[A-Za-z0-9-]{8,64}")
                || request.has("previousAttemptId") && (!request.path("previousAttemptId").isTextual()
                    || !request.path("previousAttemptId").asText().matches("[A-Za-z0-9-]{1,40}"))) {
            throw new BusinessException(40001, "启动仅接受requestKey及失败重试的原previousAttemptId");
        }
        return tx.execute(status -> {
            attempts.lockTask(taskId);
            String previous = request.path("previousAttemptId").asText(null);
            BacktestAttempt duplicate = attempts.byRequest(taskId, request.path("requestKey").asText());
            if (duplicate != null) {
                if (!Objects.equals(previous, duplicate.getPreviousAttemptId())) {
                    throw conflict("启动身份已用于另一前序尝试");
                }
                return view(duplicate);
            }
            BacktestAttempt last = attempts.latest(taskId);
            if (last == null ? previous != null : !last.getId().equals(previous)
                    || !Set.of("FAILED", "CANCELLED").contains(last.getStatus())) {
                throw conflict("任务已有尝试；仅可显式从最后失败或取消尝试重新开始");
            }
            BacktestAttempt row = new BacktestAttempt();
            row.setId(IdGenerator.generate("BTA"));
            row.setTaskId(taskId);
            row.setRequestKey(request.path("requestKey").asText());
            row.setPreviousAttemptId(previous);
            row.setAttemptNo(last == null ? 1 : last.getAttemptNo() + 1);
            row.setStatus("QUEUED");
            row.setActiveTaskKey(taskId);
            row.setCompletedDays(0);
            row.setTotalDays(task.plan().path("tradingDays").size());
            row.setLogicalTime(LocalDate.parse(task.plan().path("tradingDays").get(0).asText()).atTime(9, 14));
            row.setPhase("ACCEPTED");
            row.setDiagnosticJson("{}");
            row.setCreatedAt(attempts.now());
            attempts.insert(row);
            attempts.taskStatus(taskId, "QUEUED");
            receipt(row, "ACCEPTED", json.createObjectNode().put("planId", taskId));
            return view(row);
        });
    }

    /** The flag is durable first; in-flight S cancellation also fences late calculation commits. */
    @Override
    public BacktestAttemptView cancel(String taskId, String attemptId) {
        BacktestAttempt before = scoped(taskId, attemptId);
        BacktestAttempt row = tx.execute(status -> {
            attempts.lockTask(taskId);
            BacktestAttempt locked = attempts.lock(before.getId());
            if (!TERMINAL.contains(locked.getStatus()) && !"TERMINATING".equals(locked.getStatus())) {
                locked.setStatus("CANCEL_REQUESTED");
                if (locked.getWorkerToken() == null) {
                    locked.setLeaseUntil(attempts.now());
                }
                attempts.updateById(locked);
                attempts.taskStatus(taskId, "CANCEL_REQUESTED");
            }
            return locked;
        });
        if (row.getCurrentEventId() != null && "CANCEL_REQUESTED".equals(row.getStatus())) {
            try {
                runtime.cancel(row.getCurrentEventId());
            } catch (BusinessException completed) {
                if (completed.getCode() != 40901 || Set.of("PENDING", "RUNNING").contains(
                        runtime.event(row.getCurrentEventId()).status())) {
                    throw completed;
                }
            }
        }
        return get(taskId, attemptId);
    }

    /** {@inheritDoc} */
    @Override
    public BacktestAttemptView get(String taskId, String attemptId) {
        return view(scoped(taskId, attemptId));
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<BacktestAttemptView> list(String taskId, int pageNo, int pageSize) {
        tasks.get(taskId);
        page(pageNo, pageSize);
        Page<BacktestAttempt> result = attempts.selectPage(new Page<>(pageNo, pageSize),
                new QueryWrapper<BacktestAttempt>().eq("task_id", taskId).orderByDesc("attempt_no"));
        return new PageResult<>(pageNo, pageSize, result.getTotal(), result.getRecords().stream().map(this::view).toList());
    }

    /** Receipts expose no lease tokens and never resolve current market data. */
    @Override
    public PageResult<JsonNode> events(String taskId, String attemptId, int pageNo, int pageSize) {
        scoped(taskId, attemptId);
        page(pageNo, pageSize);
        Page<BacktestEvent> result = receipts.selectPage(new Page<>(pageNo, pageSize),
                new QueryWrapper<BacktestEvent>().eq("attempt_id", attemptId).orderByAsc("sequence_no"));
        List<JsonNode> rows = result.getRecords().stream().map(row -> {
            ObjectNode node = json.createObjectNode().put("id", row.getId()).put("sequenceNo", row.getSequenceNo())
                    .put("logicalTime", row.getLogicalTime().toString()).put("phase", row.getPhase())
                    .put("status", row.getStatus());
            node.set("evidence", parse(row.getEvidenceJson()));
            return (JsonNode) node;
        }).toList();
        return new PageResult<>(pageNo, pageSize, result.getTotal(), rows);
    }

    /** One worker per process; cross-process concurrency is fenced by row state, task lock and lease. */
    @Override
    public void work() {
        if (!busy.compareAndSet(false, true)) {
            return;
        }
        try {
            for (BacktestAttempt candidate : attempts.queued()) {
                BacktestAttempt claimed = tx.execute(status -> {
                    attempts.lockTask(candidate.getTaskId());
                    BacktestAttempt row = attempts.lock(candidate.getId());
                    if (!"QUEUED".equals(row.getStatus())) {
                        return null;
                    }
                    row.setStatus("RUNNING");
                    row.setWorkerToken(worker);
                    row.setLeaseUntil(attempts.now().plusSeconds(60));
                    attempts.updateById(row);
                    attempts.taskStatus(row.getTaskId(), "RUNNING");
                    return row;
                });
                if (claimed != null) {
                    activeAttempt.set(claimed.getId());
                    try {
                        execute(claimed);
                    } finally {
                        activeAttempt.set(null);
                    }
                }
            }
        } finally {
            busy.set(false);
        }
    }

    /** Independent from the execution thread, so long Runner calls do not expire a healthy lease. */
    @Override
    public void maintain() {
        String active = activeAttempt.get();
        if (active != null) {
            attempts.heartbeat(worker, active);
        }
        for (BacktestAttempt candidate : attempts.interrupted()) {
            BacktestAttempt row = tx.execute(status -> {
                attempts.lockTask(candidate.getTaskId());
                BacktestAttempt current = attempts.lock(candidate.getId());
                if ("TERMINATING".equals(current.getStatus())) {
                    return current;
                }
                if (!Set.of("RUNNING", "CANCEL_REQUESTED").contains(current.getStatus())
                        || current.getLeaseUntil() == null || current.getLeaseUntil().isAfter(attempts.now())) {
                    return null;
                }
                current.setOutcome("CANCEL_REQUESTED".equals(current.getStatus()) ? "CANCELLED" : "FAILED");
                current.setStatus("TERMINATING");
                current.setDiagnosticJson(diagnostic(current, "SERVICE_INTERRUPTED", "工作进程中断，旧尝试禁止续跑").toString());
                attempts.updateById(current);
                attempts.taskStatus(current.getTaskId(), "TERMINATING");
                return current;
            });
            if (row != null) {
                terminate(row);
            }
        }
    }

    /** Advances every original trading day; never synthesizes business state from target weights. */
    private void execute(BacktestAttempt attempt) {
        try {
            JsonNode plan = tasks.get(attempt.getTaskId()).plan();
            boundary(attempt, attempt.getLogicalTime(), "CALENDAR");
            JsonNode rows = plan.path("calendar").path("rows");
            LocalDate first = LocalDate.parse(rows.get(0).path("cal_date").asText());
            LocalDate last = LocalDate.parse(rows.get(rows.size() - 1).path("cal_date").asText());
            if (!compiler.calendar(first, last).equals(plan.path("calendar"))) {
                throw conflict("原日历与当前发布内容不一致，拒绝自动替换");
            }
            completed(attempt, json.createObjectNode().put("calendarHash", plan.path("calendarHash").asText()));
            boundary(attempt, attempt.getLogicalTime(), "INITIALIZE");
            JsonNode binding = accounts.initialize(attempt.getTaskId(), attempt.getId());
            attempt.setAccountId(binding.at("/account/id").asText());
            attempt.setInstanceId(binding.at("/binding/instanceId").asText());
            completed(attempt, binding);
            JsonNode events = plan.path("versions").path(plan.path("versionId").asText())
                    .path("snapshot").path("effective").path("events");
            List<String> types = new ArrayList<>(StrategyDeclarationRules.keys(events));
            types.sort(Comparator.comparingInt(type -> "EXIT_RISK".equals(type) ? 0 : 1));
            for (JsonNode value : plan.path("tradingDays")) {
                LocalDate date = LocalDate.parse(value.asText());
                boundary(attempt, date.atTime(9, 15), "OPEN");
                accounts.advance(attempt.getTaskId(), attempt.getId(), attempt.getLogicalTime().atOffset(ZoneOffset.ofHours(8)));
                completed(attempt, accounts.original(attempt.getTaskId(), attempt.getId()));
                boundary(attempt, date.atTime(15, 0), "CLOSE_CLOCK");
                accounts.advance(attempt.getTaskId(), attempt.getId(), attempt.getLogicalTime().atOffset(ZoneOffset.ofHours(8)));
                completed(attempt, accounts.original(attempt.getTaskId(), attempt.getId()));
                for (String type : types) {
                    strategy(attempt, type);
                }
                boundary(attempt, date.atTime(15, 0), "SNAPSHOT");
                AccountSnapshotView snapshot = accounts.close(attempt.getTaskId(), attempt.getId(),
                        attempt.getLogicalTime().atOffset(ZoneOffset.ofHours(8)));
                attempt.setCompletedDays(attempt.getCompletedDays() + 1);
                completed(attempt, json.createObjectNode().put("snapshotId", snapshot.id()));
            }
            boundary(attempt, attempt.getLogicalTime(), "RETURNS");
            if (!attempt.getCompletedDays().equals(attempt.getTotalDays())) {
                throw conflict("原区间日终不完整");
            }
            AccountReturnView result = accounts.returns(attempt.getTaskId(), attempt.getId(),
                    attempt.getLogicalTime().atOffset(ZoneOffset.ofHours(8)), "B.RETURN." + attempt.getId());
            attempt.setReturnId(result.id());
            completed(attempt, json.createObjectNode().put("returnId", result.id()));
            finish(attempt, "SUCCEEDED", null);
        } catch (RuntimeException failure) {
            finish(attempt, "FAILED", failure);
        }
    }

    /** S owns cadence, warm-up reads, fixed composite children, state and worker-attempt originals. */
    private void strategy(BacktestAttempt attempt, String type) {
        boundary(attempt, attempt.getLogicalTime(), type);
        StrategyEventView event = runtime.trigger(attempt.getInstanceId(), type, attempt.getLogicalTime(), "HISTORICAL");
        attempt.setCurrentEventId(event.id());
        completed(attempt, json.createObjectNode().put("strategyEventId", event.id()).put("accepted", true));
        boundary(attempt, attempt.getLogicalTime(), type);
        runtime.execute(event.id());
        StrategyEventView original = runtime.event(event.id());
        ObjectNode evidence = json.createObjectNode().put("strategyEventId", event.id())
                .put("strategyRunId", original.currentAttemptId()).put("strategyStatus", original.status());
        completed(attempt, evidence);
        StrategyRuntimeDetail originalRun = originals.detail("runs", original.currentAttemptId());
        if (!"SUCCEEDED".equals(original.status())) {
            throw conflict("S历史事件失败，strategyRunId=" + original.currentAttemptId()
                    + ";diagnostic=" + originalRun.diagnostic() + ";runner=" + originalRun.result().path("diagnostics"));
        }
        com.exchange.platform.research.service.support.StrategyHistoricalInputs.requireComplete(
                originalRun.plan(), originalRun.result());
        boundary(attempt, attempt.getLogicalTime(), "ADOPT_" + type);
        StrategyRuntimeQuery query = new StrategyRuntimeQuery();
        query.setInstanceId(attempt.getInstanceId());
        query.setEventId(event.id());
        PageResult<StrategyRuntimeRow> decisions = originals.list("decisions", query);
        if (decisions.total() != 1) {
            throw conflict("成功S事件未对应唯一策略决策");
        }
        String decision = decisions.records().get(0).getId();
        JsonNode adopted = accounts.adopt(attempt.getTaskId(), attempt.getId(),
                attempt.getLogicalTime().atOffset(ZoneOffset.ofHours(8)), decision);
        completed(attempt, json.createObjectNode().put("strategyEventId", event.id())
                .put("strategyRunId", original.currentAttemptId()).put("decisionId", decision).set("adoption", adopted));
    }

    /** Fence before every remote boundary; the persisted cursor is diagnostic, never a resume point. */
    private void boundary(BacktestAttempt local, LocalDateTime time, String phase) {
        tx.executeWithoutResult(status -> {
            BacktestAttempt current = owned(local);
            current.setLogicalTime(time);
            current.setPhase(phase);
            attempts.updateById(current);
            local.setLogicalTime(time);
            local.setPhase(phase);
            receipt(current, "STARTED", json.createObjectNode());
        });
    }

    /** Always retain a completed remote receipt, even when cancellation arrived during that operation. */
    private void completed(BacktestAttempt local, JsonNode evidence) {
        tx.executeWithoutResult(status -> {
            attempts.lockTask(local.getTaskId());
            BacktestAttempt current = attempts.lock(local.getId());
            if (!worker.equals(current.getWorkerToken()) || !Set.of("RUNNING", "CANCEL_REQUESTED").contains(current.getStatus())
                    || !current.getLeaseUntil().isAfter(attempts.now())) {
                throw conflict("B工作尝试已失效");
            }
            current.setAccountId(local.getAccountId());
            current.setInstanceId(local.getInstanceId());
            current.setCurrentEventId(local.getCurrentEventId());
            current.setCompletedDays(local.getCompletedDays());
            current.setReturnId(local.getReturnId());
            attempts.updateById(current);
            receipt(current, "COMPLETED", evidence);
        });
    }

    /** Switch to a retained termination phase before stopping H/S; cleanup errors retain the reservation. */
    private void finish(BacktestAttempt local, String outcome, RuntimeException failure) {
        BacktestAttempt ending = tx.execute(status -> {
            attempts.lockTask(local.getTaskId());
            BacktestAttempt row = attempts.lock(local.getId());
            if (!worker.equals(row.getWorkerToken()) || !Set.of("RUNNING", "CANCEL_REQUESTED").contains(row.getStatus())
                    || !row.getLeaseUntil().isAfter(attempts.now())) {
                return null;
            }
            row.setOutcome("CANCEL_REQUESTED".equals(row.getStatus()) ? "CANCELLED" : outcome);
            row.setDiagnosticJson(failure == null ? "{}" : diagnostic(row, "EXECUTION_FAILED", failure.getMessage()).toString());
            row.setStatus("TERMINATING");
            attempts.updateById(row);
            attempts.taskStatus(row.getTaskId(), "TERMINATING");
            return row;
        });
        if (ending != null) {
            terminate(ending);
        }
    }

    /** H/S termination is idempotent and independent of market/Runner availability. */
    private void terminate(BacktestAttempt row) {
        try {
            accounts.terminate(row.getTaskId(), row.getId(), row.getLogicalTime().atOffset(ZoneOffset.ofHours(8)));
            JsonNode binding;
            try {
                binding = accounts.original(row.getTaskId(), row.getId());
            } catch (BusinessException absent) {
                if (absent.getCode() != 40401) {
                    throw absent;
                }
                binding = json.createObjectNode();
            }
            JsonNode original = binding;
            tx.executeWithoutResult(status -> {
                attempts.lockTask(row.getTaskId());
                BacktestAttempt locked = attempts.lock(row.getId());
                if (!"TERMINATING".equals(locked.getStatus())) {
                    return;
                }
                locked.setStatus(locked.getOutcome());
                if (original.has("account")) {
                    locked.setAccountId(original.at("/account/id").asText());
                    locked.setInstanceId(original.at("/binding/instanceId").asText(null));
                }
                locked.setFinishedAt(attempts.now());
                attempts.updateById(locked);
                attempts.release(locked.getId());
                attempts.taskStatus(locked.getTaskId(), locked.getStatus());
                receipt(locked, locked.getStatus(), parse(locked.getDiagnosticJson()));
            });
        } catch (RuntimeException pending) {
            // Keep TERMINATING and active_task_key. A later maintenance scan retries only fencing, never execution.
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("B终结待重试 attempt={} cause={}",
                    row.getId(), pending.getClass().getSimpleName());
        }
    }

    /** Short B lock only, preserving global S gate and S→H lock ordering. */
    private BacktestAttempt owned(BacktestAttempt local) {
        attempts.lockTask(local.getTaskId());
        BacktestAttempt row = attempts.lock(local.getId());
        if (!worker.equals(row.getWorkerToken()) || !"RUNNING".equals(row.getStatus())
                || !row.getLeaseUntil().isAfter(attempts.now())) {
            throw conflict("B尝试已取消、终结或工作租约失效");
        }
        return row;
    }

    /** Exact task membership checked before any original/control operation. */
    private BacktestAttempt scoped(String taskId, String id) {
        tasks.get(taskId);
        if (id == null || !id.matches("[A-Za-z0-9-]{1,40}")) {
            throw new BusinessException(40001, "B尝试身份非法");
        }
        BacktestAttempt row = attempts.selectById(id);
        if (row == null || !taskId.equals(row.getTaskId())) {
            throw new BusinessException(40401, "B尝试不属于原任务");
        }
        return row;
    }

    /** Append under the owning task/attempt lock; a missing receipt fails the execution rather than hiding it. */
    private void receipt(BacktestAttempt row, String status, JsonNode evidence) {
        BacktestEvent event = new BacktestEvent();
        event.setId(IdGenerator.generate("BTE"));
        event.setAttemptId(row.getId());
        event.setSequenceNo(receipts.next(row.getId()));
        event.setLogicalTime(row.getLogicalTime());
        event.setPhase(row.getPhase());
        event.setStatus(status);
        event.setEvidenceJson(evidence.toString());
        event.setCreatedAt(attempts.now());
        receipts.insert(event);
    }

    /** Stable structured failure location; owned S/H originals carry full field/source evidence. */
    private ObjectNode diagnostic(BacktestAttempt row, String code, String reason) {
        return json.createObjectNode().put("code", code).put("date", row.getLogicalTime().toLocalDate().toString())
                .put("logicalTime", row.getLogicalTime().toString()).put("phase", row.getPhase())
                .put("strategyEventId", row.getCurrentEventId()).put("accountId", row.getAccountId())
                .put("reason", reason == null ? "执行未完成" : reason.substring(0, Math.min(reason.length(), 1000)));
    }

    /** Public status projection does not expose worker tokens or current leases. */
    private BacktestAttemptView view(BacktestAttempt row) {
        return new BacktestAttemptView(row.getId(), row.getTaskId(), row.getAttemptNo(), row.getStatus(),
                row.getCompletedDays(), row.getTotalDays(), row.getLogicalTime(), row.getPhase(), row.getAccountId(),
                row.getInstanceId(), row.getCurrentEventId(), row.getReturnId(), parse(row.getDiagnosticJson()),
                row.getCreatedAt(), row.getFinishedAt());
    }

    /** Corrupt originals are never silently reconstructed or recalculated. */
    private JsonNode parse(String value) {
        try {
            return json.readTree(value);
        } catch (java.io.IOException invalid) {
            throw new BusinessException(50001, "B原执行证据不可读取");
        }
    }

    /** All list endpoints are bounded independently of total historical length. */
    private void page(int number, int size) {
        if (number < 1 || number > 1000000 || size < 1 || size > 100) {
            throw new BusinessException(40001, "B分页范围非法");
        }
    }

    /** Distinguishes a business conflict from transport and server errors. */
    private BusinessException conflict(String reason) {
        return new BusinessException(40901, reason);
    }
}
