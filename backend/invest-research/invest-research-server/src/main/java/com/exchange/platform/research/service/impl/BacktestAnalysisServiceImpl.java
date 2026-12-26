package com.exchange.platform.research.service.impl;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.research.api.response.AccountReturnView;
import com.exchange.platform.research.entity.BacktestAnalysis;
import com.exchange.platform.research.entity.BacktestAttempt;
import com.exchange.platform.research.mapper.BacktestAnalysisMapper;
import com.exchange.platform.research.mapper.BacktestAttemptMapper;
import com.exchange.platform.research.service.*;
import com.exchange.platform.research.service.support.StrategyRunnerProtocol;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** B explicit pure calculation: capture under short locks, compute outside, recheck and append. */
@Service
public class BacktestAnalysisServiceImpl implements BacktestAnalysisService {
    private static final String VERSION = "b-analysis-v1";
    private final BacktestTaskService tasks;
    private final BacktestExecutionService executions;
    private final BacktestAttemptMapper attempts;
    private final BacktestAnalysisMapper analyses;
    private final AccountReturnService returns;
    private final HistoricalAccountFactsService facts;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final String riskFreeId;
    private final String riskFreeDaily;

    /** Rules are server-owned; absent risk-free configuration deliberately remains unavailable. */
    public BacktestAnalysisServiceImpl(BacktestTaskService tasks, BacktestExecutionService executions,
            BacktestAttemptMapper attempts, BacktestAnalysisMapper analyses, AccountReturnService returns,
            HistoricalAccountFactsService facts, DataServiceClient python, ObjectMapper json,
            PlatformTransactionManager manager,
            @Value("${investment.performance.risk-free-config-id:}") String riskFreeId,
            @Value("${investment.performance.risk-free-daily:}") String riskFreeDaily) {
        this.tasks = tasks;
        this.executions = executions;
        this.attempts = attempts;
        this.analyses = analyses;
        this.returns = returns;
        this.facts = facts;
        this.python = python;
        this.json = json;
        this.tx = new TransactionTemplate(manager);
        this.riskFreeId = riskFreeId;
        this.riskFreeDaily = riskFreeDaily;
    }

    /** No state transition or shared artifact gate is held across Python HTTP. */
    @Override
    public JsonNode form(String taskId, String attemptId) {
        executions.get(taskId, attemptId);
        BacktestAnalysis replay = analyses.success(attemptId);
        if (replay != null) {
            return view(replay);
        }
        BacktestAttempt admitted = requireSuccess(taskId, attemptId, false);
        ObjectNode input = null;
        try {
            input = tx.execute(status -> capture(taskId, attemptId));
            String encoded = encode(input);
            budget(encoded, 8, "原分析输入");
            JsonNode result = python.evaluateBacktestAnalysis(input);
            verify(input, result);
            budget(encode(result), 16, "原分析结果");
            String digest = StrategyRunnerProtocol.hash(input);
            ObjectNode captured = input;
            BacktestAnalysis saved = tx.execute(status -> {
                requireSuccess(taskId, attemptId, true);
                BacktestAnalysis existing = analyses.success(attemptId);
                if (existing != null) {
                    if (!digest.equals(existing.getInputDigest())) {
                        throw new BusinessException(40901, "同尝试原分析输入冲突，已保存结果不被覆盖");
                    }
                    return existing;
                }
                // Immutable H terminal facts must still match after the remote computation.
                if (!captured.equals(capture(taskId, attemptId))) {
                    throw new BusinessException(40901, "计算期间H原事实变化，未保存成功结果");
                }
                BacktestAnalysis row = row(admitted, "SUCCEEDED");
                row.setSuccessAttemptKey(attemptId);
                row.setInputDigest(digest);
                row.setInputJson(encoded);
                row.setResultJson(encode(result));
                analyses.insert(row);
                return row;
            });
            return view(saved);
        } catch (RuntimeException failure) {
            // A separate immutable diagnostic cannot consume the success uniqueness key.
            ObjectNode captured = input;
            tx.executeWithoutResult(status -> {
                BacktestAnalysis row = row(admitted, "FAILED");
                row.setDiagnostic(failure instanceof BusinessException ? failure.getMessage()
                        : "原分析计算/契约或持久化失败，未形成成功结果，可显式重试");
                if (captured != null && encode(captured).getBytes(StandardCharsets.UTF_8).length <= 8 * 1024 * 1024) {
                    row.setInputJson(encode(captured));
                    row.setInputDigest(StrategyRunnerProtocol.hash(captured));
                }
                analyses.insert(row);
            });
            if (failure instanceof BusinessException business) {
                throw business;
            }
            BusinessException unavailable = new BusinessException(50301, "原分析计算/契约或保存失败，已保留诊断，可显式重试");
            unavailable.initCause(failure);
            throw unavailable;
        }
    }

    /** Terminal attempt admission is checked on the server, not from a browser status. */
    private BacktestAttempt requireSuccess(String taskId, String attemptId, boolean lock) {
        if (lock) {
            attempts.lockTask(taskId);
        }
        BacktestAttempt row = lock ? attempts.lock(attemptId) : attempts.selectById(attemptId);
        if (row == null || !taskId.equals(row.getTaskId())) {
            throw new BusinessException(40401, "尝试不属于原任务");
        }
        if (!"SUCCEEDED".equals(row.getStatus()) || !Objects.equals(row.getCompletedDays(), row.getTotalDays())
                || row.getReturnId() == null || row.getAccountId() == null || row.getInstanceId() == null) {
            throw new BusinessException(40901, "只有完整成功尝试可生成正式绩效，失败或取消仅保留诊断");
        }
        return row;
    }

    /** Reuse H-owned original return plan and exact fills, never current data or target allocations. */
    private ObjectNode capture(String taskId, String attemptId) {
        BacktestAttempt row = requireSuccess(taskId, attemptId, true);
        JsonNode configuration = tasks.get(taskId).plan();
        JsonNode days = configuration.required("tradingDays");
        LocalDate end = LocalDate.parse(days.get(days.size() - 1).asText());
        AccountService.HistoricalContext context = new AccountService.HistoricalContext(taskId, attemptId,
                end.atTime(15, 0).atOffset(ZoneOffset.ofHours(8)));
        AccountReturnView original = returns.historical(context, row.getAccountId(), row.getReturnId());
        if (!"CURRENT".equals(original.status())) {
            throw new BusinessException(40901, "H原收益依据已变化，不能生成正式绩效");
        }
        JsonNode originalInput = tree(original.inputJson());
        if (!days.equals(originalInput.path("dates"))
                || days.size() != row.getTotalDays()
                || !configuration.path("environment").path("startDate").asText().equals(originalInput.path("startDate").asText())
                || !configuration.path("environment").path("endDate").asText().equals(originalInput.path("endDate").asText())
                || originalInput.path("origin").isMissingNode()
                || new java.math.BigDecimal(configuration.path("environment").path("initialCapital").asText())
                        .compareTo(new java.math.BigDecimal(originalInput.path("origin").path("capital").asText())) != 0) {
            throw new BusinessException(40901, "原INITIAL、日期或完整样本与B原计划不一致");
        }
        JsonNode ledger = facts.read(context, row.getAccountId());
        ObjectNode input = json.createObjectNode().put("schemaVersion", 1)
                .put("taskId", taskId).put("attemptId", attemptId).put("accountId", row.getAccountId())
                .put("returnId", row.getReturnId());
        ObjectNode rules = input.putObject("rules").put("annualTradingDays", 252)
                .put("standardDeviation", "SAMPLE").put("minimumReturns", 2)
                .put("riskFreeConfigId", riskFreeId.isBlank() ? null : riskFreeId)
                .put("riskFreeDaily", riskFreeDaily.isBlank() ? null : riskFreeDaily);
        ObjectNode execution = rules.putObject("execution");
        execution.set("environment", configuration.path("environment"));
        execution.set("dailyRules", configuration.path("rules"));
        input.set("returnsInput", originalInput);
        input.set("returnsResult", tree(original.resultJson()));
        input.set("orders", ledger.required("orders"));
        input.set("ledger", ledger.required("ledger"));
        return input;
    }

    /** Read only B and scoped task/attempt facts, without touching H or Python. */
    @Override
    public JsonNode latest(String taskId, String attemptId) {
        executions.get(taskId, attemptId);
        BacktestAnalysis row = analyses.success(attemptId);
        if (row == null) {
            row = analyses.latest(attemptId);
        }
        return row == null ? json.createObjectNode().put("status", "NOT_FORMED") : view(row);
    }

    /** Exact original computation identity, including failed diagnostics. */
    @Override
    public JsonNode get(String taskId, String attemptId, String id) {
        return view(scoped(taskId, attemptId, id));
    }

    /** Only documented fact collections can be paged; values never become SQL identifiers. */
    @Override
    public PageResult<JsonNode> facts(String taskId, String attemptId, String id, String kind,
            int pageNo, int pageSize, String assetCode, String tradeDate, String side) {
        if (pageNo < 1 || pageSize < 1 || pageSize > 100
                || !List.of("orders", "fills", "ledger", "positions", "assets").contains(kind)
                || assetCode != null && (assetCode.length() > 32 || !assetCode.matches("[A-Za-z0-9._-]+"))
                || side != null && !List.of("BUY", "SELL").contains(side)) {
            throw new BusinessException(40001, "原事实筛选或分页不合法");
        }
        if (tradeDate != null) {
            try {
                LocalDate.parse(tradeDate);
            } catch (java.time.format.DateTimeParseException invalid) {
                throw new BusinessException(40001, "原事实日期不合法");
            }
        }
        BacktestAnalysis row = scoped(taskId, attemptId, id);
        if (!"SUCCEEDED".equals(row.getStatus())) {
            throw new BusinessException(40901, "失败诊断不是正式分析");
        }
        JsonNode root = tree(List.of("orders", "ledger").contains(kind) ? row.getInputJson() : row.getResultJson());
        JsonNode source = root.path("assets".equals(kind) ? "points" : kind);
        List<JsonNode> matches = new ArrayList<>();
        for (JsonNode item : source) {
            String date = item.path("tradeDate").asText(item.path("effectiveDate")
                    .asText(item.path("businessTime").asText("")));
            date = date.substring(0, Math.min(10, date.length()));
            if ((assetCode == null || assetCode.equals(item.path("assetCode").asText()))
                    && (tradeDate == null || tradeDate.equals(date))
                    && (side == null || side.equals(item.path("side").asText()))) {
                matches.add(item);
            }
        }
        long offset = (long) (pageNo - 1) * pageSize;
        int first = (int) Math.min(offset, matches.size());
        int last = Math.min(first + pageSize, matches.size());
        return new PageResult<>(pageNo, pageSize, matches.size(), matches.subList(first, last));
    }

    /** Shared scope checks before serving an exact result or any result page. */
    private BacktestAnalysis scoped(String taskId, String attemptId, String id) {
        executions.get(taskId, attemptId);
        BacktestAnalysis row = analyses.selectById(id);
        if (row == null || !taskId.equals(row.getTaskId()) || !attemptId.equals(row.getAttemptId())) {
            throw new BusinessException(40401, "原分析不属于该任务或尝试");
        }
        return row;
    }

    /** Curves and summaries load together; large transaction/holding collections are paged. */
    private JsonNode view(BacktestAnalysis row) {
        ObjectNode value = json.createObjectNode().put("id", row.getId()).put("status", row.getStatus())
                .put("taskId", row.getTaskId()).put("attemptId", row.getAttemptId())
                .put("accountId", row.getAccountId()).put("returnId", row.getReturnId())
                .put("calculationVersion", row.getCalculationVersion()).put("inputDigest", row.getInputDigest())
                .put("diagnostic", row.getDiagnostic()).put("createdAt", row.getCreatedAt().atOffset(ZoneOffset.UTC)
                        .withOffsetSameInstant(ZoneOffset.ofHours(8)).toString());
        if (row.getResultJson() != null) {
            ObjectNode result = (ObjectNode) tree(row.getResultJson());
            result.remove(List.of("positions", "fills"));
            value.set("result", result);
        }
        return value;
    }

    /** Persisted compute identity is distinct from S worker attempt and B execution attempt. */
    private BacktestAnalysis row(BacktestAttempt attempt, String status) {
        BacktestAnalysis row = new BacktestAnalysis();
        row.setId(IdGenerator.generate("BPA"));
        row.setTaskId(attempt.getTaskId());
        row.setAttemptId(attempt.getId());
        row.setAccountId(attempt.getAccountId());
        row.setReturnId(attempt.getReturnId());
        row.setCalculationVersion(VERSION);
        row.setStatus(status);
        row.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC).truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
        return row;
    }

    /** Reject swapped identities, versions, rules, sample/curve shape and lossy numeric metrics. */
    private void verify(JsonNode input, JsonNode result) {
        if (result == null || result.path("schemaVersion").asInt() != 1
                || !VERSION.equals(result.path("calculationVersion").asText())
                || !input.path("rules").equals(result.path("rules"))) {
            throw new IllegalArgumentException("B analysis contract");
        }
        for (String key : List.of("taskId", "attemptId", "accountId", "returnId")) {
            if (!input.path(key).equals(result.path(key))) {
                throw new IllegalArgumentException("B analysis identity");
            }
        }
        JsonNode sources = input.path("returnsResult").path("points");
        JsonNode points = result.path("points");
        if (!points.isArray() || points.size() != sources.size()
                || !result.path("positions").isArray() || result.path("positions").size() > 100000
                || !result.path("fills").isArray() || result.path("fills").size() > 20000
                || !result.path("benchmark").equals(input.path("returnsResult").path("benchmark"))) {
            throw new IllegalArgumentException("B analysis samples");
        }
        for (int index = 0; index < sources.size(); index++) {
            JsonNode point = points.get(index);
            JsonNode source = sources.get(index);
            source.fieldNames().forEachRemaining(key -> {
                if (!source.path(key).equals(point.path(key))) {
                    throw new IllegalArgumentException("B original point");
                }
            });
            decimal(point.path("drawdown"));
            decimal(point.path("intervalReturn"));
        }
        for (String key : List.of("cumulativeReturn", "intervalReturn", "maxDrawdown", "annualizedReturn", "annualizedVolatility", "sharpe")) {
            JsonNode metric = result.path("metrics").path(key);
            if ("AVAILABLE".equals(metric.path("status").asText())) {
                decimal(metric.path("value"));
            } else if (!"UNAVAILABLE".equals(metric.path("status").asText()) || !metric.path("value").isNull()
                    || metric.path("reason").asText().isBlank()) {
                throw new IllegalArgumentException("B metric state");
            }
        }
        if (result.path("statistics").path("fillCount").asInt(-1) != result.path("fills").size()) {
            throw new IllegalArgumentException("B fill count");
        }
        verifyFacts(input, result);
    }

    /** Match returned transaction rows and totals to exact H originals without repeating formulas. */
    private void verifyFacts(JsonNode input, JsonNode result) {
        Map<String, JsonNode> filled = new HashMap<>();
        for (JsonNode order : input.path("orders")) {
            if ("FILLED".equals(order.path("status").asText())) {
                filled.put(order.path("id").asText(), order);
            }
        }
        if (filled.size() != result.path("fills").size()) {
            throw new IllegalArgumentException("B original fill samples");
        }
        Set<String> seen = new HashSet<>();
        for (JsonNode fill : result.path("fills")) {
            JsonNode source = filled.get(fill.path("orderId").asText());
            if (source == null || !seen.add(fill.path("orderId").asText())) {
                throw new IllegalArgumentException("B original fill identity");
            }
            for (String key : List.of("assetCode", "side", "quantity", "fee")) {
                if (!source.path(key).equals(fill.path(key))) {
                    throw new IllegalArgumentException("B original fill field");
                }
            }
            if (!source.path("effectiveDate").equals(fill.path("tradeDate"))
                    || !source.at("/calculation/plan/price").equals(fill.path("price"))) {
                throw new IllegalArgumentException("B original fill date/price");
            }
            for (String key : List.of("grossAmount", "cashDelta", "realizedPnl", "positionAfter")) {
                if (!source.path("calculation").path("result").path(key).equals(fill.path(key))) {
                    throw new IllegalArgumentException("B original fill amount");
                }
            }
        }
        JsonNode statistics = result.path("statistics");
        JsonNode points = input.at("/returnsResult/points");
        JsonNode last = points.get(points.size() - 1);
        for (String key : List.of("realizedPnl", "unrealizedPnl", "fees", "dividends", "investmentPnl", "reconciliationDifference")) {
            if (!last.path(key).equals(statistics.path(key))) {
                throw new IllegalArgumentException("B original profit/loss amount");
            }
        }
        if (!statistics.path("fillCount").isIntegralNumber()
                || !statistics.path("grossAmount").isTextual()
                || !statistics.path("grossAmount").asText().matches("[0-9]{1,38}\\.[0-9]{2}")) {
            throw new IllegalArgumentException("B fill count/amount");
        }
        int expectedPositions = 0;
        for (JsonNode snapshot : input.at("/returnsInput/snapshots")) {
            expectedPositions += snapshot.path("positions").size();
        }
        if (expectedPositions != result.path("positions").size()) {
            throw new IllegalArgumentException("B original position samples");
        }
    }

    /** Decimal text is preserved across HTTP and SQL; no floating point intermediates. */
    private void decimal(JsonNode value) {
        if (!value.isTextual() || !value.asText().matches("-?[0-9]{1,38}\\.[0-9]{18}")) {
            throw new IllegalArgumentException("B decimal text");
        }
    }

    /** UTF-8 budgets are checked without truncating original dates or rows. */
    private void budget(String value, int mib, String label) {
        if (value.getBytes(StandardCharsets.UTF_8).length > mib * 1024 * 1024) {
            throw new BusinessException(40901, label + "超过" + mib + "MiB边界，未裁剪或形成成功结果");
        }
    }

    /** JSON is a persisted typed boundary, never executable code. */
    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalStateException("B分析无法序列化", failure);
        }
    }

    /** Original JSON contains decimal text and does not need floating point conversion. */
    private JsonNode tree(String value) {
        try {
            return json.readTree(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalStateException("B原分析无法读取", failure);
        }
    }
}
