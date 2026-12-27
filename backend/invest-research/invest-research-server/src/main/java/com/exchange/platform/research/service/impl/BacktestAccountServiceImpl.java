package com.exchange.platform.research.service.impl;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.api.request.AccountCreateRequest;
import com.exchange.platform.research.api.request.AccountReturnRequest;
import com.exchange.platform.research.api.response.AccountReturnView;
import com.exchange.platform.research.api.response.AccountSnapshotView;
import com.exchange.platform.research.api.response.AccountView;
import com.exchange.platform.research.service.*;
import com.exchange.platform.research.service.AccountService.HistoricalContext;
import com.exchange.platform.research.service.support.StrategyRunnerProtocol;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.exchange.platform.research.mapper.BacktestAttemptMapper;

/** 只组织B尝试与H/S原关系；账本/净值/收益及实例状态仍由所属服务维护。 */
@Service
public class BacktestAccountServiceImpl implements BacktestAccountService {
    private final BacktestTaskService tasks;
    private final AccountService accounts;
    private final HistoricalInvestmentService investment;
    private final AccountSnapshotService snapshots;
    private final AccountReturnService returns;
    private final ObjectMapper json;
    private final BacktestAttemptMapper attempts;
    private final TransactionTemplate tx;
    private final java.math.BigDecimal tradeFee;

    /** 仅注入所属服务，不在B直接访问H/S持久化。 */
    public BacktestAccountServiceImpl(BacktestTaskService tasks, AccountService accounts,
            HistoricalInvestmentService investment, AccountSnapshotService snapshots,
            AccountReturnService returns, ObjectMapper json, BacktestAttemptMapper attempts,
            PlatformTransactionManager manager,
            @org.springframework.beans.factory.annotation.Value("${account.trade.fee:0.00}") String tradeFee) {
        this.tasks = tasks;
        this.accounts = accounts;
        this.investment = investment;
        this.snapshots = snapshots;
        this.returns = returns;
        this.json = json;
        this.attempts = attempts;
        this.tx = new TransactionTemplate(manager);
        this.tradeFee = new java.math.BigDecimal(tradeFee);
    }

    /** 单次调用固定原计划、受信身份及唯一H账户。 */
    private record Scope(JsonNode plan, HistoricalContext context, AccountView account) {
    }

    /** {@inheritDoc} */
    @Override
    public JsonNode initialize(String taskId, String attemptId) {
        JsonNode plan = plan(taskId, attemptId);
        // Recheck after restart and before any H/S writes, including explicit retries of old tasks.
        if (tradeFee.compareTo(new java.math.BigDecimal(plan.required("rules").required("commission").asText())) != 0) {
            throw new BusinessException(40901, "当前交易费用与回测原计划不兼容");
        }
        LocalDate first = LocalDate.parse(plan.required("tradingDays").get(0).asText());
        HistoricalContext context = new HistoricalContext(taskId, attemptId,
                first.atTime(9, 14).atOffset(ZoneOffset.ofHours(8)));
        JsonNode fixed = plan.path("versions").path(plan.path("versionId").asText());
        JsonNode benchmark = plan.path("environment").path("benchmark");
        AccountView.Benchmark originalBenchmark = benchmark.isNull() || benchmark.isMissingNode() ? null
                : json.convertValue(benchmark, AccountView.Benchmark.class);
        ObjectNode arrangement = json.createObjectNode();
        fixed.path("snapshot").path("effective").path("events").fieldNames()
                .forEachRemaining(type -> arrangement.put(type, "15:00:00"));
        AccountView existing = accounts.historicalAttempt(context);
        if (existing != null) {
            try {
                JsonNode binding = investment.binding(context, existing.id());
                if (!binding.path("active").asBoolean()) {
                    throw new BusinessException(40901, "历史尝试已终结，不可复活旧账户");
                }
                // 同身份只恢复原B计划，不接管其他受信调用留下的冲突账户或绑定。
                if (new java.math.BigDecimal(existing.initialCash()).compareTo(
                        new java.math.BigDecimal(plan.path("environment").required("initialCapital").asText())) != 0
                        || !java.util.Objects.equals(existing.benchmark(), originalBenchmark)
                        || !fixed.path("snapshot").path("identity").required("id").asText()
                                .equals(binding.path("strategyId").asText())
                        || !plan.required("versionId").asText().equals(binding.path("versionId").asText())
                        || !arrangement.toString().equals(binding.path("arrangementJson").asText())) {
                    throw new BusinessException(40901, "历史尝试已有关系与原B计划冲突");
                }
                if (!binding.path("instanceId").isNull() && !binding.path("instanceId").asText().isBlank()) {
                    return original(taskId, attemptId);
                }
            } catch (BusinessException missing) {
                if (missing.getCode() != 40401) {
                    throw missing;
                }
            }
        }
        String identity = "B"
                + StrategyRunnerProtocol.hash(json.createArrayNode().add(taskId).add(attemptId)).substring(0, 48);
        AccountView account = tx.execute(status -> {
            requireInitializing(taskId, attemptId);
            return accounts.initializeHistorical(context,
                new AccountCreateRequest(identity, identity, "历史回测账户", null,
                        plan.path("environment").required("initialCapital").asText(), null),
                originalBenchmark);
        });
        tx.executeWithoutResult(status -> {
            requireInitializing(taskId, attemptId);
            investment.reserve(context, account.id(), fixed.path("snapshot").path("identity").required("id").asText(),
                    fixed.required("version").asText(), arrangement);
        });
        investment.bind(context, account.id(), fixed.path("snapshot").path("identity").required("id").asText(),
                fixed.required("version").asText(), arrangement);
        return original(taskId, attemptId);
    }

    /** G2 direct trusted callers have no B row. Durable G3 callers must still own live work. */
    private void requireInitializing(String taskId, String attemptId) {
        attempts.lockTask(taskId);
        com.exchange.platform.research.entity.BacktestAttempt row = attempts.lock(attemptId);
        if (row != null && (!taskId.equals(row.getTaskId()) || !"RUNNING".equals(row.getStatus())
                || row.getLeaseUntil() == null || !row.getLeaseUntil().isAfter(attempts.now()))) {
            throw new BusinessException(40901, "B初始化尝试已取消或失效");
        }
    }

    /** {@inheritDoc} */
    @Override
    public JsonNode original(String taskId, String attemptId) {
        Scope scope = scope(taskId, attemptId, null);
        ObjectNode result = json.createObjectNode().put("taskId", taskId).put("attemptId", attemptId);
        result.set("account", json.valueToTree(scope.account()));
        result.set("binding", investment.binding(scope.context(), scope.account().id()));
        return result;
    }

    /** {@inheritDoc} */
    @Override
    public void advance(String taskId, String attemptId, OffsetDateTime time) {
        Scope scope = scope(taskId, attemptId, requireTime(time));
        investment.advance(scope.context(), scope.account().id());
    }

    /** {@inheritDoc} */
    @Override
    public JsonNode adopt(String taskId, String attemptId, OffsetDateTime time, String decisionId) {
        Scope scope = scope(taskId, attemptId, requireTime(time));
        return investment.adopt(scope.context(), scope.account().id(), decisionId);
    }

    /** {@inheritDoc} */
    @Override
    public AccountSnapshotView close(String taskId, String attemptId, OffsetDateTime time) {
        Scope scope = scope(taskId, attemptId, requireTime(time));
        if (!time.toLocalTime().equals(LocalTime.of(15, 0))) {
            throw new BusinessException(40001, "历史日终要求精确15:00逻辑时点");
        }
        investment.advance(scope.context(), scope.account().id());
        return snapshots.formHistorical(scope.context(), scope.account().id(), "CLOSE." + time.toLocalDate(),
                time.toLocalDate());
    }

    /** {@inheritDoc} */
    @Override
    public AccountReturnView returns(String taskId, String attemptId, OffsetDateTime time, String eventId) {
        Scope scope = scope(taskId, attemptId, requireTime(time));
        LocalDate first = LocalDate.parse(scope.plan().required("tradingDays").get(0).asText());
        return returns.calculateHistorical(scope.context(), scope.account().id(),
                new AccountReturnRequest(eventId, first, time.toLocalDate()));
    }

    /** {@inheritDoc} */
    @Override
    public void terminate(String taskId, String attemptId, OffsetDateTime time) {
        // G3 may fail between account creation, H reservation and S admission. Termination must
        // fence whatever was committed without trying to initialize missing dependencies again.
        plan(taskId, attemptId);
        HistoricalContext context = new HistoricalContext(taskId, attemptId, requireTime(time));
        AccountView account = accounts.historicalAttempt(context);
        if (account == null) {
            return;
        }
        try {
            investment.binding(context, account.id());
        } catch (BusinessException absent) {
            if (absent.getCode() == 40401) {
                return;
            }
            throw absent;
        }
        investment.invalidate(context, account.id());
    }

    /** 写调用必须显式提供业务时点，不将空值解释为初始化时点。 */
    private OffsetDateTime requireTime(OffsetDateTime time) {
        if (time == null) {
            throw new BusinessException(40001, "历史写调用必须提供业务时点");
        }
        return time;
    }

    /** 只读取B原不可变计划，尝试身份不承担G3运行状态机。 */
    private JsonNode plan(String taskId, String attemptId) {
        if (taskId == null || attemptId == null || !attemptId.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}")) {
            throw new BusinessException(40001, "历史尝试身份不合法");
        }
        return tasks.get(taskId).plan();
    }

    /** 所有写调用限定原任务区间和上海时区，原读使用初始身份。 */
    private Scope scope(String taskId, String attemptId, OffsetDateTime time) {
        JsonNode plan = plan(taskId, attemptId);
        OffsetDateTime initial = LocalDate.parse(plan.required("tradingDays").get(0).asText()).atTime(9, 14)
                .atOffset(ZoneOffset.ofHours(8));
        if (time != null && (!ZoneOffset.ofHours(8).equals(time.getOffset()) || time.isBefore(initial)
                || time.toLocalDate()
                        .isAfter(LocalDate.parse(plan.path("environment").required("endDate").asText())))) {
            throw new BusinessException(40001, "历史逻辑时点超出原任务区间或时区不匹配");
        }
        HistoricalContext context = new HistoricalContext(taskId, attemptId, time == null ? initial : time);
        AccountView account = accounts.historicalAttempt(context);
        if (account == null) {
            throw new BusinessException(40401, "历史尝试尚未初始化");
        }
        return new Scope(plan, context, account);
    }
}
