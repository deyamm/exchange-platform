package com.exchange.platform.research.service.impl;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.api.response.BacktestTaskView;
import com.exchange.platform.research.api.response.BacktestTaskSummaryView;
import com.exchange.platform.research.api.response.StrategyVersionView;
import com.exchange.platform.research.entity.BacktestTask;
import com.exchange.platform.research.mapper.BacktestTaskMapper;
import com.exchange.platform.research.service.BacktestTaskService;
import com.exchange.platform.research.service.StrategyRunnerService;
import com.exchange.platform.research.service.StrategyVersionService;
import com.exchange.platform.research.service.support.AccountBenchmarkResolver;
import com.exchange.platform.research.service.support.BacktestTaskRules;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.research.service.support.StrategyRunnerCompiler;
import com.exchange.platform.research.service.support.StrategyRunnerProtocol;
import com.exchange.platform.research.service.support.StrategyRunnerSources;
import com.exchange.platform.research.service.support.TradingDayWindow;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** B freezes configuration; S resolves fixed strategy facts, H will own future attempt accounts. */
@Service
public class BacktestTaskServiceImpl implements BacktestTaskService {
    private final BacktestTaskMapper tasks;
    private final StrategyVersionService versions;
    private final StrategyRunnerService runner;
    private final StrategyRunnerCompiler compiler;
    private final PublishedTradingCalendar calendars;
    private final TradingDayWindow windows;
    private final AccountBenchmarkResolver benchmarks;
    private final StrategyRunnerSources sources;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final java.math.BigDecimal tradeFee;

    /** Reuses research transactions and owned S/H-neutral read adapters; no new infrastructure. */
    public BacktestTaskServiceImpl(BacktestTaskMapper tasks, StrategyVersionService versions,
            StrategyRunnerService runner, StrategyRunnerCompiler compiler, PublishedTradingCalendar calendars,
            TradingDayWindow windows, AccountBenchmarkResolver benchmarks, StrategyRunnerSources sources,
            ObjectMapper json, Clock clock, PlatformTransactionManager manager,
            @org.springframework.beans.factory.annotation.Value("${account.trade.fee:0.00}") String tradeFee) {
        this.tasks = tasks;
        this.versions = versions;
        this.runner = runner;
        this.compiler = compiler;
        this.calendars = calendars;
        this.windows = windows;
        this.benchmarks = benchmarks;
        this.sources = sources;
        this.json = json;
        this.clock = clock;
        this.tradeFee = new java.math.BigDecimal(tradeFee);
        transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** Remote/static work precedes the short gate transaction; idempotent original reads need no services. */
    @Override
    public BacktestTaskView create(JsonNode request) {
        validateInput(request);
        String key = request.path("requestKey").asText();
        BacktestTask existing = tasks.byRequest(key);
        if (existing != null) {
            return replay(existing, request);
        }
        Prepared prepared = prepare(request);
        // A new task is admitted only after all save-time checks; replay above remains an offline read.
        if (!prepared.observation().path("dependenciesAvailable").asBoolean()) {
            throw new BusinessException(50301,
                    prepared.observation().path("diagnostics").path(0).asText("回测依赖不可用，请稍后重试"));
        }
        return transaction.execute(status -> {
            tasks.lockArtifactGate();
            BacktestTask duplicate = tasks.byRequest(key);
            if (duplicate != null) {
                return replay(duplicate, request);
            }
            // Local immutable snapshots and actual retained bytes are rechecked under the cleanup gate.
            versions.requireRetained(prepared.root().id());
            for (JsonNode entry : prepared.plan().path("versions")) {
                JsonNode original = entry.path("snapshot");
                StrategyVersionView current = versions.get(original.path("identity").path("id").asText(),
                        entry.path("version").asText());
                if (!current.id().equals(entry.path("versionId").asText()) || !current.snapshot().equals(original)) {
                    throw new BusinessException(40901, "固定策略闭包变化，配置未保存");
                }
            }
            BacktestTask row = new BacktestTask();
            row.setId(IdGenerator.generate("BTT"));
            row.setRequestKey(key);
            row.setRequestJson(request.toString());
            row.setStrategyId(prepared.root().strategyId());
            row.setVersionId(prepared.root().id());
            row.setStatus("CONFIGURED");
            row.setPlanJson(prepared.plan().toString());
            row.setObservationJson(prepared.observation().toString());
            row.setCreatedAt(now());
            tasks.insert(row);
            for (JsonNode entry : prepared.plan().path("versions")) {
                Set<String> digests = new TreeSet<>();
                entry.path("snapshot").path("templates")
                        .forEach(t -> digests.add(t.path("implementationDigest").asText()));
                for (String digest : digests) {
                    tasks.reference(row.getId(), entry.path("versionId").asText(), digest);
                }
            }
            return view(row);
        });
    }

    /** Previews the same static plan without inserting a task or durable reference. */
    @Override
    public JsonNode validate(JsonNode request) {
        validateInput(request);
        Prepared prepared = prepare(request);
        ObjectNode response = json.createObjectNode();
        response.set("plan", prepared.plan());
        response.set("observation", prepared.observation());
        return response;
    }

    /** GETs read only the saved B facts and never re-resolve market data, parameters or availability. */
    @Override
    public BacktestTaskView get(String id) {
        return view(require(id));
    }

    /** Bounded original-task pagination in deterministic creation order. */
    @Override
    public PageResult<BacktestTaskSummaryView> list(int pageNo, int pageSize) {
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(40001, "回测分页条件非法");
        }
        Page<BacktestTask> page = tasks.selectPage(new Page<>(pageNo, pageSize),
                new QueryWrapper<BacktestTask>().select("id", "status", "request_json", "created_at")
                        .orderByDesc("created_at", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream()
                .map(row -> new BacktestTaskSummaryView(row.getId(), row.getStatus(), parse(row.getRequestJson()),
                        row.getCreatedAt()))
                .toList());
    }

    /** Explicit current observation does not overwrite the original plan or original admission evidence. */
    @Override
    public JsonNode check(String id) {
        BacktestTask original = require(id);
        try {
            Prepared current = prepare(parse(original.getRequestJson()));
            ObjectNode result = current.observation().deepCopy();
            result.put("matchesOriginalPlan", current.plan().equals(parse(original.getPlanJson())));
            return result;
        } catch (BusinessException unavailable) {
            ObjectNode result = observation(false);
            result.put("configurationValid", true);
            result.putArray("diagnostics").add(unavailable.getMessage());
            return result;
        }
    }

    /** Retains the exact closure and declaration inputs without making a synthetic Runner invocation. */
    private Prepared prepare(JsonNode request) {
        // D6 fixes zero commission in the original plan; deployment settings cannot override it.
        if (tradeFee.signum() != 0) {
            throw new BusinessException(40901, "当前交易费用与回测固定零费用规则不兼容");
        }
        String strategy = request.path("strategyId").asText();
        String version = request.path("version").asText();
        StrategyVersionView root = versions.get(strategy, version);
        JsonNode fixed = runner.inspectConfiguration(strategy, version, "HISTORICAL_BACKTEST");
        ObjectNode plan = json.createObjectNode().put("schemaVersion", 1).put("versionId", root.id());
        ObjectNode retained = plan.putObject("versions");
        Set<String> actualClosure = new TreeSet<>();
        fixed.fields().forEachRemaining(item -> {
            JsonNode entry = item.getValue();
            ObjectNode saved = retained.putObject(item.getKey()).put("versionId", item.getKey());
            String identity = entry.path("snapshot").path("identity").path("id").asText();
            String number = item.getKey().equals(root.id()) ? version : childVersion(root.snapshot(), item.getKey());
            if (identity.isBlank()) {
                throw new BusinessException(40901, "固定版本身份缺失");
            }
            saved.put("version", number);
            saved.set("snapshot", entry.path("snapshot").deepCopy());
            if (!item.getKey().equals(root.id())) {
                actualClosure.add(item.getKey());
            }
        });
        Set<String> expectedClosure = new TreeSet<>();
        root.snapshot().path("closure").forEach(child -> expectedClosure.add(child.path("id").asText()));
        if (!actualClosure.equals(expectedClosure)) {
            throw new BusinessException(40901, "固定版本闭包不完整");
        }
        ArrayNode requirements = plan.putArray("inputRequirements");
        for (JsonNode entry : retained) {
            JsonNode snapshot = entry.path("snapshot");
            ObjectNode requirement = requirements.addObject().put("versionId", entry.path("versionId").asText());
            requirement.set("declarations", snapshot.path("implementations").deepCopy());
            requirement.set("metrics", snapshot.path("metrics").deepCopy());
            requirement.set("events", snapshot.path("effective").path("events").deepCopy());
            int lookback = snapshot.path("effective").path("stages").path("TIMING")
                    .path("values").path("lookback-days").asInt(1);
            requirement.put("declaredTimingLookbackTradingDays", lookback);
            requirement.put("warmupStatus", "UNVERIFIED");
        }
        LocalDate start = BacktestTaskRules.date(request, "startDate");
        LocalDate end = BacktestTaskRules.date(request, "endDate");
        LocalDate previous = windows.lastOnOrBefore(start.minusDays(1), calendars.read(start.minusDays(1), false));
        LocalDate following = windows.next(windows.cutover(end), calendars.read(end, true));
        ObjectNode calendar;
        try {
            calendar = compiler.calendar(previous, following);
        } catch (feign.FeignException unavailable) {
            throw new BusinessException(50301, "已发布历史日历服务不可用，配置未保存");
        }
        validateCalendar(calendar, previous, following);
        plan.set("calendar", calendar);
        plan.put("calendarHash", StrategyRunnerProtocol.hash(calendar));
        ArrayNode tradingDays = plan.putArray("tradingDays");
        calendar.path("rows").forEach(day -> {
            LocalDate date = LocalDate.parse(day.path("cal_date").asText());
            if (!date.isBefore(start) && !date.isAfter(end) && "1".equals(day.path("is_open").asText())) {
                tradingDays.add(date.toString());
            }
        });
        if (tradingDays.isEmpty()) {
            throw new BusinessException(40001, "请求区间没有交易日，未改动原日期");
        }
        ObjectNode environment = plan.putObject("environment").put("type", "HISTORICAL_BACKTEST")
                .put("startDate", start.toString()).put("endDate", end.toString())
                .put("initialCapital", request.path("initialCapital").asText()).put("currency", "CNY");
        environment.set("benchmark",
                json.valueToTree(benchmarks.resolve(request.path("benchmarkCode").asText(null), start, end)));
        environment.put("benchmarkReturnBasis", request.has("benchmarkCode") ? "UNVERIFIED" : "NOT_CONFIGURED");
        plan.putObject("rules").put("version", "backtest-daily-v1").put("timezone", "Asia/Shanghai")
                .put("cutover", "09:15").put("endpointPolicy", "INCLUSIVE_TRADING_DAYS_WITHIN_REQUEST")
                .put("executionPrice", "PREVIOUS_CLOSE_OR_EX_RIGHTS_REFERENCE")
                .put("commission", "0").put("tax", "0").put("slippage", "0")
                .put("fillPolicy", "FULL_FILL_IF_VALID").put("initialHoldings", "EMPTY")
                .put("calculationVersion", StrategyRunnerProtocol.VERSION);
        ObjectNode observed = observation(true);
        ArrayNode diagnostics = observed.putArray("diagnostics");
        ObjectNode coverage = observed.putObject("sourceCoverage");
        try {
            JsonNode first = sources.read(start.atStartOfDay());
            JsonNode last = sources.read(end.atStartOfDay());
            if (!first.equals(last)) {
                throw new BusinessException(40901, "来源证据在检查期间发生变化");
            }
            coverage.put("status", "DECLARED_ONLY");
            coverage.set("evidence", first.deepCopy());
        } catch (BusinessException unavailable) {
            coverage.put("status", "UNAVAILABLE");
            observed.put("dependenciesAvailable", false);
            diagnostics.add(unavailable.getMessage());
        }
        diagnostics.add("配置检查不证明整段历史数据就绪；执行时逐事件核验成员、披露、行情、权益及预热，必要数据缺失即终止并保留诊断");
        observed.put("warmupCoverage", "UNVERIFIED").put("historicalContentCoverage", "UNVERIFIED");
        return new Prepared(root, plan, observed);
    }

    /** Resolves the original root closure identity, never a current latest version. */
    private String childVersion(JsonNode root, String id) {
        for (JsonNode child : root.path("closure")) {
            if (id.equals(child.path("id").asText())) {
                return child.path("version").asText();
            }
        }
        throw new BusinessException(40901, "固定闭包包含未声明子版本");
    }

    /** Checks natural-day completeness and every pretrade edge, never substituting weekdays. */
    private void validateCalendar(JsonNode calendar, LocalDate start, LocalDate end) {
        LocalDate expected = start;
        LocalDate previousTrading = null;
        for (JsonNode day : calendar.path("rows")) {
            LocalDate date;
            LocalDate prior;
            try {
                date = LocalDate.parse(day.path("cal_date").asText());
                prior = LocalDate.parse(day.path("pretrade_date").asText());
            } catch (java.time.DateTimeException invalid) {
                throw new BusinessException(40001, "历史日历日期或前交易日缺失");
            }
            String open = day.path("is_open").asText();
            if (!expected.equals(date) || !("0".equals(open) || "1".equals(open)) || !prior.isBefore(date)
                    || previousTrading != null && !Objects.equals(previousTrading, prior)) {
                throw new BusinessException(40001, "历史日历缺日或前交易日链错误：" + expected);
            }
            if ("1".equals(open)) {
                previousTrading = date;
            } else if (previousTrading == null) {
                previousTrading = prior;
            }
            expected = expected.plusDays(1);
        }
        if (!expected.equals(end.plusDays(1))) {
            throw new BusinessException(40001, "历史日历边界不完整");
        }
    }

    /** A successful configuration check still cannot establish historical execution readiness. */
    private ObjectNode observation(boolean available) {
        return json.createObjectNode().put("configurationValid", available).put("dependenciesAvailable", available)
                .put("historicalExecutionReady", false).put("checkedAt", now().toString());
    }

    /** An uncertain repeat returns the immutable original; changed content conflicts. */
    private BacktestTaskView replay(BacktestTask original, JsonNode request) {
        if (!parse(original.getRequestJson()).equals(request)) {
            throw new BusinessException(40901, "创建身份已用于另一份回测配置");
        }
        return view(original);
    }

    /** Uses the business timezone rather than the server process default. */
    private void validateInput(JsonNode request) {
        BacktestTaskRules.validate(request, LocalDate.now(clock.withZone(TradingDayWindow.ZONE)));
    }

    /** Validate B identity before loading the original; absence is explicit. */
    private BacktestTask require(String id) {
        if (id == null || !id.matches("[A-Za-z0-9-]{1,40}")) {
            throw new BusinessException(40001, "回测任务身份非法");
        }
        BacktestTask row = tasks.selectById(id);
        if (row == null) {
            throw new BusinessException(40401, "回测任务不存在");
        }
        return row;
    }

    /** Separates immutable persistence JSON from the public read model. */
    private BacktestTaskView view(BacktestTask row) {
        return new BacktestTaskView(row.getId(), row.getStatus(), parse(row.getRequestJson()),
                parse(row.getPlanJson()), parse(row.getObservationJson()), row.getCreatedAt());
    }

    /** Corrupt persisted facts fail closed without silently reconstructing them. */
    private JsonNode parse(String value) {
        try {
            return json.readTree(value);
        } catch (java.io.IOException invalid) {
            throw new BusinessException(50001, "回测原配置不可读取");
        }
    }

    /** Actual observation/creation time remains separate from logical historical dates. */
    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), TradingDayWindow.ZONE).truncatedTo(ChronoUnit.MICROS);
    }

    /** Static material kept outside the gate transaction until local reference admission. */
    private record Prepared(StrategyVersionView root, ObjectNode plan, ObjectNode observation) {
    }
}
