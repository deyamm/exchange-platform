package com.exchange.platform.research.service.impl;

import java.util.*;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.BacktestAttemptView;
import com.exchange.platform.research.api.response.BacktestTaskView;
import com.exchange.platform.research.mapper.BacktestAttemptMapper;
import com.exchange.platform.research.mapper.BacktestResultMapper;
import com.exchange.platform.research.service.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** B read composition and annotations; all numerical cells come from persisted G4 results. */
@Service
public class BacktestResultServiceImpl implements BacktestResultService {
    private static final Set<String> TERMINAL = Set.of("SUCCEEDED", "FAILED", "CANCELLED");
    private final BacktestTaskService tasks;
    private final BacktestExecutionService executions;
    private final BacktestAnalysisService analyses;
    private final BacktestAttemptMapper attempts;
    private final BacktestResultMapper mapper;
    private final ObjectMapper json;
    private final TransactionTemplate tx;

    /** Existing scoped original services stay authoritative; no Python/market/Runner dependency. */
    public BacktestResultServiceImpl(BacktestTaskService tasks, BacktestExecutionService executions,
            BacktestAnalysisService analyses, BacktestAttemptMapper attempts, BacktestResultMapper mapper,
            ObjectMapper json, PlatformTransactionManager manager) {
        this.tasks = tasks;
        this.executions = executions;
        this.analyses = analyses;
        this.attempts = attempts;
        this.mapper = mapper;
        this.json = json;
        this.tx = new TransactionTemplate(manager);
    }

    /** Result list includes failed/cancelled diagnostic attempts, never running or configured tasks. */
    @Override
    public PageResult<JsonNode> list(int pageNo, int pageSize, String task, String status,
            String strategy, String version, String label, String automaticLabel) {
        if (pageNo < 1 || pageSize < 1 || pageSize > 100 || status != null && !TERMINAL.contains(status)) {
            throw invalid("结果分页或状态不合法");
        }
        for (String id : Arrays.asList(task, strategy, version)) {
            if (id != null && !id.matches("[A-Za-z0-9-]{1,40}")) {
                throw invalid("原身份筛选不合法");
            }
        }
        if (label != null) {
            label(label);
        }
        if (automaticLabel != null && (automaticLabel.isBlank() || automaticLabel.length() > 180
                || automaticLabel.codePoints().anyMatch(Character::isISOControl))) {
            throw invalid("自动标签筛选不合法");
        }
        List<JsonNode> rows = new ArrayList<>();
        for (String value : mapper.page(task, status, strategy, version, label, automaticLabel, pageSize, (long) (pageNo - 1) * pageSize)) {
            ObjectNode row = (ObjectNode) tree(value);
            row.set("userLabels", json.valueToTree(mapper.labels(row.path("attemptId").asText())));
            rows.add(row);
        }
        return new PageResult<>(pageNo, pageSize, mapper.count(task, status, strategy, version, label, automaticLabel), rows);
    }

    /** Uses the exact original attempt, with explicit absence of formal analysis. */
    @Override
    public JsonNode get(String task, String attempt) {
        BacktestAttemptView original = executions.get(task, attempt);
        if (!TERMINAL.contains(original.status())) {
            throw new BusinessException(40901, "执行尚未终结，请从执行进度查看");
        }
        BacktestTaskView configuration = tasks.get(task);
        ObjectNode result = json.createObjectNode().put("taskId", task).put("attemptId", attempt);
        result.set("configuration", json.valueToTree(configuration));
        result.set("attempt", json.valueToTree(original));
        result.set("analysis", analyses.latest(task, attempt));
        result.set("automaticLabels", automatic(configuration));
        result.set("annotation", tx.execute(status -> annotation(attempt)));
        result.put("evidencePath", "/api/v1/research/backtest-tasks/" + task + "/attempts/" + attempt + "/events");
        result.put("notice", "只读原记录；失败/取消及分析诊断不是成功绩效；完整事件按原尝试分页读取");
        return result;
    }

    /** Labels use exact trimmed NFC text, binary identity, bounded cardinality and optimistic replacement. */
    @Override
    public JsonNode labels(String task, String attempt, JsonNode request) {
        keys(request, Set.of("revision", "labels"));
        if (!request.path("revision").isIntegralNumber() || !request.path("revision").canConvertToLong()
                || request.path("revision").asLong() < 0 || !request.path("labels").isArray()
                || request.path("labels").size() > 20) {
            throw invalid("标签仅接受非负revision及最多20个标签");
        }
        SortedSet<String> desired = new TreeSet<>();
        for (JsonNode item : request.path("labels")) {
            if (!item.isTextual()) {
                throw invalid("标签必须是文本");
            }
            label(item.asText());
            if (!desired.add(item.asText())) {
                throw invalid("标签重复");
            }
        }
        return tx.execute(status -> {
            attempts.lockTask(task);
            BacktestAttemptView original = executions.get(task, attempt);
            if (!TERMINAL.contains(original.status())) {
                throw new BusinessException(40901, "仅终结尝试可维护结果标签");
            }
            Long stored = mapper.revision(attempt);
            long revision = stored == null ? 0 : stored;
            SortedSet<String> existing = new TreeSet<>(mapper.labels(attempt));
            // Replaying the same desired set is safe, even if the successful reply was lost.
            if (existing.equals(desired)) {
                return annotation(attempt);
            }
            if (revision != request.path("revision").asLong() || revision == Long.MAX_VALUE) {
                throw new BusinessException(40901, "标签已变化，请重新读取后维护");
            }
            mapper.revisionSave(task, attempt, revision + 1);
            mapper.deleteLabels(attempt);
            for (String value : desired) {
                mapper.insertLabel(attempt, value);
            }
            return annotation(attempt);
        });
    }

    /** Matrix admission pins all three original identities and never falls back to latest calculations. */
    @Override
    public JsonNode compare(JsonNode request) {
        keys(request, Set.of("results"));
        JsonNode selection = request.path("results");
        if (!selection.isArray() || selection.size() < 2 || selection.size() > 4) {
            throw invalid("请选择2至4个已有正式结果");
        }
        ArrayNode columns = json.createArrayNode();
        Set<String> seen = new HashSet<>();
        for (JsonNode identity : selection) {
            keys(identity, Set.of("taskId", "attemptId", "analysisId"));
            for (String field : List.of("taskId", "attemptId", "analysisId")) {
                if (!identity.path(field).isTextual() || !identity.path(field).asText().matches("[A-Za-z0-9-]{1,40}")) {
                    throw invalid("比较必须提供完整原身份");
                }
            }
            String task = identity.path("taskId").asText();
            String attempt = identity.path("attemptId").asText();
            BacktestAttemptView original = executions.get(task, attempt);
            JsonNode analysis = analyses.get(task, attempt, identity.path("analysisId").asText());
            if (!"SUCCEEDED".equals(original.status()) || original.completedDays() != original.totalDays()
                    || !"SUCCEEDED".equals(analysis.path("status").asText()) || !seen.add(attempt)) {
                throw new BusinessException(40901, "比较仅接受不同的完整成功尝试及其原成功分析");
            }
            BacktestTaskView configuration = tasks.get(task);
            ObjectNode column = columns.addObject();
            column.set("identity", identity);
            column.set("basis", basis(configuration, analysis));
            column.set("metrics", analysis.at("/result/metrics"));
            column.set("statistics", analysis.at("/result/statistics"));
            column.set("benchmark", analysis.at("/result/benchmark"));
            column.put("inputDigest", analysis.path("inputDigest").asText());
        }
        ObjectNode result = json.createObjectNode();
        result.set("columns", columns);
        ArrayNode differences = result.putArray("differences");
        for (String field : List.of("interval", "version", "parameters", "capital", "benchmark", "dailyRules",
                "calculationVersion", "metricRules", "samples", "availability")) {
            JsonNode first = columns.get(0).path("basis").path(field);
            boolean differs = false;
            for (JsonNode column : columns) {
                differs |= !first.equals(column.path("basis").path(field));
            }
            differences.addObject().put("dimension", field).put("different", differs);
        }
        result.put("notice", "原指标矩阵，不做排名、归一化或重算。口径不同请按各列依据解释；不可用不是0，同口径不保证数据完全相同。");
        return result;
    }

    /** Human-readable automatic tags are derived solely from the fixed plan, never current S metadata. */
    private ArrayNode automatic(BacktestTaskView task) {
        ArrayNode labels = json.createArrayNode();
        labels.add("策略:" + task.request().path("strategyId").asText());
        labels.add("版本:" + task.plan().path("versionId").asText());
        labels.add("区间:" + task.request().path("startDate").asText() + "~" + task.request().path("endDate").asText());
        labels.add("基准:" + task.request().path("benchmarkCode").asText("未配置"));
        labels.add("规则:" + task.plan().at("/rules/version").asText());
        return labels;
    }

    /** Keep version, effective/raw parameters, day/sample and risk/benchmark availability explicit. */
    private ObjectNode basis(BacktestTaskView task, JsonNode analysis) {
        JsonNode plan = task.plan();
        ObjectNode basis = json.createObjectNode();
        basis.putObject("interval").setAll(Map.of("startDate", task.request().path("startDate"),
                "endDate", task.request().path("endDate")));
        basis.set("version", plan.path("versionId"));
        ObjectNode parameters = basis.putObject("parameters");
        plan.path("versions").fields().forEachRemaining(entry -> {
            JsonNode snapshot = entry.getValue().path("snapshot");
            ObjectNode fixed = parameters.putObject(entry.getKey());
            for (String field : List.of("raw", "effective", "buildMode", "implementations", "templates", "metrics")) {
                fixed.set(field, snapshot.path(field));
            }
        });
        basis.set("capital", task.request().path("initialCapital"));
        basis.set("benchmark", plan.at("/environment/benchmark"));
        basis.set("dailyRules", plan.path("rules"));
        basis.set("calculationVersion", analysis.path("calculationVersion"));
        basis.set("metricRules", analysis.at("/result/rules"));
        basis.putObject("samples").put("dailyNavPoints", analysis.at("/result/points").size())
                .put("returnSamples", analysis.at("/result/points").size())
                .set("benchmarkDates", analysis.at("/result/benchmark/commonDates"));
        ObjectNode availability = basis.putObject("availability");
        analysis.at("/result/metrics").fields().forEachRemaining(entry -> {
            ObjectNode metric = availability.putObject(entry.getKey());
            metric.set("status", entry.getValue().path("status"));
            metric.set("reason", entry.getValue().path("reason"));
        });
        availability.set("benchmarkStatus", analysis.at("/result/benchmark/status"));
        availability.set("benchmarkDiagnostic", analysis.at("/result/benchmark/diagnostic"));
        return basis;
    }

    /** Revision and labels must be read in the same SQL snapshot/locked transaction. */
    private ObjectNode annotation(String attempt) {
        Long revision = mapper.revision(attempt);
        ObjectNode result = json.createObjectNode().put("revision", revision == null ? 0 : revision);
        result.set("labels", json.valueToTree(mapper.labels(attempt)));
        return result;
    }

    /** Explicit replacement payloads reject client automatic tags, metrics and arbitrary fields. */
    private void keys(JsonNode value, Set<String> expected) {
        Set<String> actual = new HashSet<>();
        if (value != null && value.isObject()) {
            value.fieldNames().forEachRemaining(actual::add);
        }
        if (!actual.equals(expected)) {
            throw invalid("请求字段不合法");
        }
    }

    /** Canonical label identity avoids invisible controls and accidental whitespace variants. */
    private void label(String value) {
        if (value.isBlank() || !value.equals(value.strip()) || value.codePointCount(0, value.length()) > 64
                || value.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT)
                || !java.text.Normalizer.isNormalized(value, java.text.Normalizer.Form.NFC)) {
            throw invalid("标签须为1至64个规范字符，不含首尾空白或控制字符");
        }
    }

    /** Parse only retained server JSON, preserving exact decimal strings. */
    private JsonNode tree(String value) {
        try {
            return json.readTree(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalStateException("原结果摘要无法读取", failure);
        }
    }

    /** Shared application input error semantics. */
    private BusinessException invalid(String message) {
        return new BusinessException(40001, message);
    }
}
