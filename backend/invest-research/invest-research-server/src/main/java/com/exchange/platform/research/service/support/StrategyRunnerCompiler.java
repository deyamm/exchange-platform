package com.exchange.platform.research.service.support;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.springframework.stereotype.Component;
import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.client.MasterDataClient;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Compiles fixed logical dependencies into bounded reader plans, never evaluates market values. */
@Component
public class StrategyRunnerCompiler {
    private final MasterDataClient masterData;
    private final ObjectMapper json;

    /** All master data access remains behind A's published-data client. */
    public StrategyRunnerCompiler(MasterDataClient masterData, ObjectMapper json) {
        this.masterData = masterData;
        this.json = json;
    }

    /** Reads every stock row before filtering, with stable paging and an explicit hard refusal at the cap. */
    public ArrayNode assets(ArrayNode coverage, LocalDateTime logicalTime) {
        ArrayNode all = rows(MasterDataType.MARKET_ASSET_STOCK, "assetCode", Map.of(), Map.of(), 10000);
        ObjectNode source = StrategyRunnerSources.require(coverage, "MASTERDATA:MARKET_ASSET_STOCK");
        ArrayNode assets = json.createArrayNode();
        for (JsonNode raw : all) {
            ObjectNode asset = assets.addObject();
            for (String field : List.of("assetCode", "exchangeCode", "currencyCode", "listDate", "delistDate")) {
                if (!raw.hasNonNull(field) && !"delistDate".equals(field)) {
                    throw new BusinessException(40001, "股票身份或历史存续字段缺失:" + field);
                }
                if ("delistDate".equals(field) && !raw.hasNonNull(field)) {
                    asset.putNull(field);
                } else {
                    asset.set(field, raw.get(field));
                }
            }
        }
        if (!StrategyRunnerProtocol.hash(assets).equals(source.path("definitionHash").asText())) {
            throw new BusinessException(40001, "完整历史股票范围与已核验覆盖身份不一致");
        }
        return assets;
    }

    /** Calendar coverage is explicit and includes cached-state anchors, not machine current date. */
    public ObjectNode calendar(LocalDate start, LocalDate end) {
        List<Object> dates = new ArrayList<>();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            if (dates.size() >= 25000) {
                throw new BusinessException(40001, "运行日历范围超限");
            }
            dates.add(date.toString());
        }
        ArrayNode rows = rows(MasterDataType.MARKET_TRADE_CAL, "cal_date", Map.of(), Map.of("cal_date", dates), 25000);
        if (rows.size() != dates.size()) {
            throw new BusinessException(40001, "历史交易日历覆盖不完整");
        }
        ObjectNode result = json.createObjectNode().put("typeCode", "MARKET_TRADE_CAL");
        ArrayNode calendarRows = result.putArray("rows");
        for (JsonNode row : rows) {
            ObjectNode day = calendarRows.addObject();
            for (String field : List.of("cal_date", "is_open", "pretrade_date")) {
                day.set(field, row.path(field));
            }
        }
        return result;
    }

    /** Complete pagination rejects empty/missing batches, duplicate identities and changing totals. */
    private ArrayNode rows(MasterDataType type, String identity, Map<String, Object> equalsFilters,
            Map<String, List<Object>> inFilters, int cap) {
        ArrayNode result = json.createArrayNode();
        Set<String> identities = new HashSet<>();
        Long expectedTotal = null;
        String previous = null;
        for (int page = 1; ; page++) {
            ApiResponse<PageResult<Map<String, Object>>> response = masterData.publishedRows(
                new PublishedMasterDataQueryRequest(type, null, equalsFilters, inFilters, List.of(), identity, true, page, 200));
            if (response == null || response.code() != 0 || response.data() == null || response.data().records() == null) {
                throw new BusinessException(40001, "完整策略范围查询失败");
            }
            PageResult<Map<String, Object>> batch = response.data();
            if (expectedTotal == null) {
                expectedTotal = batch.total();
            }
            if (expectedTotal < 0 || expectedTotal > cap || batch.total() != expectedTotal
                    || batch.pageNo() != page || batch.pageSize() != 200
                    || batch.records().size() != Math.min(200L, expectedTotal - (page - 1L) * 200L)) {
                throw new BusinessException(40001, "完整策略范围超限、缺页或总数变化");
            }
            for (Map<String, Object> raw : batch.records()) {
                JsonNode row = json.valueToTree(raw);
                String key = row.path(identity).asText();
                if (key.isBlank() || !identities.add(key) || previous != null && previous.compareTo(key) >= 0) {
                    throw new BusinessException(40001, "完整策略范围重复、乱序或身份缺失");
                }
                previous = key;
                result.add(row);
            }
            if (result.size() == expectedTotal) {
                return result;
            }
        }
    }

    /** Compiles one raw scalar expression per frozen metric and batches all targets by 200. */
    public Inputs metricPlans(ObjectNode versions, ArrayNode assets, ArrayNode coverage,
            ObjectNode calendar, String executionId, LocalDateTime logicalTime, JsonNode event, JsonNode priorState) {
        Map<String, JsonNode> metrics = new TreeMap<>();
        Map<String, Integer> warmups = new TreeMap<>();
        Map<String, Set<String>> indexCodes = new TreeMap<>();
        activeInputs(versions, event.path("versionId").asText(), "root", event, priorState, calendar,
            logicalTime, metrics, warmups, indexCodes, new HashSet<>(), new int[1]);
        List<String> codes = new ArrayList<>();
        for (JsonNode asset : assets) {
            LocalDate listed = LocalDate.parse(asset.path("listDate").asText());
            LocalDate delisted = asset.path("delistDate").isNull() ? null : LocalDate.parse(asset.path("delistDate").asText());
            if (!listed.isAfter(logicalTime.toLocalDate()) && (delisted == null || delisted.isAfter(logicalTime.toLocalDate()))) {
                codes.add(asset.path("assetCode").asText());
            }
        }
        ArrayNode result = json.createArrayNode();
        for (Map.Entry<String, JsonNode> field : metrics.entrySet()) {
            String metricCode = field.getKey();
            JsonNode fixed = field.getValue();
            String targetType = fixed.path("definition").path("targetType").asText();
            if (!Set.of("STOCK", "INDEX").contains(targetType) || "INDEX".equals(targetType) && !indexCodes.containsKey(metricCode)) {
                throw new BusinessException(40001, "指标缺少固定参照身份或资产能力不相容:" + metricCode);
            }
            List<String> metricTargets = "INDEX".equals(targetType) ? new ArrayList<>(indexCodes.get(metricCode)) : codes;
            JsonNode binding = fixed.path("binding");
            String dataset = binding.path("datasetCode").asText();
            if (Set.of("DS_STOCK_ADJ_FACTOR", "DS_STOCK_BALANCE_SHEET", "DS_STOCK_INCOME", "DS_STOCK_CASHFLOW").contains(dataset)
                    || binding.path("fields").has("report_type")) {
                throw new BusinessException(40001, "来源需要尚未支持的类型化读取:" + dataset);
            }
            ObjectNode evidence = StrategyRunnerSources.require(coverage, "DATASET:" + dataset);
            if (!StrategyRunnerProtocol.hash(binding).equals(evidence.path("definitionHash").asText())) {
                throw new BusinessException(40001, "冻结Dataset来源与覆盖证据不匹配:" + dataset);
            }
            JsonNode sourceTime = fixed.path("temporal");
            if ("VISIBLE_REVISIONS".equals(evidence.path("revisionPolicy").asText())
                    && (!sourceTime.hasNonNull("versionColumn")
                        || sourceTime.path("availableTimeColumn").equals(sourceTime.path("periodColumn")))) {
                throw new BusinessException(40001, "修订来源缺少独立可见时间或版本元数据:" + dataset);
            }
            LocalDate start = LocalDate.parse(evidence.path("start").asText());
            for (int offset = 0; offset < metricTargets.size(); offset += 200) {
                ObjectNode plan = json.createObjectNode().put("schemaVersion", 2).put("executionId", executionId)
                    .put("targetType", targetType).put("effectiveAsOfTime", logicalTime.toString())
                    .put("timezone", "Asia/Shanghai").put("groupOperator", "AND").put("detailLevel", "SUMMARY");
                plan.set("calendar", calendar);
                plan.putArray("conditionGroups");
                ObjectNode expression = plan.putArray("expressions").addObject().put("id", "metric-" + metricCode)
                    .put("metricCode", metricCode);
                expression.putObject("aggregation").put("method", "NONE");
                if (warmups.getOrDefault(metricCode, 1) > 1) {
                    JsonNode period = fixed.path("capabilities").path("defaultPeriod");
                    if (!"TRADE_DAY".equals(period.path("unit").asText()) || !"CALENDAR".equals(period.path("basis").asText())) {
                        throw new BusinessException(40001, "择时日预热仅支持交易日历日线输入:" + metricCode);
                    }
                    expression.put("displayLength", warmups.get(metricCode));
                    expression.set("samplePeriod", fixed.path("capabilities").path("defaultPeriod"));
                }
                ObjectNode read = plan.putArray("bindings").addObject();
                for (String key : List.of("datasetCode", "storageType", "dataSourceCode", "schemaName", "tableName",
                        "targetCodeColumn", "dataTimeColumn")) {
                    read.set(key, binding.path(key));
                }
                ObjectNode temporal = fixed.path("temporal").deepCopy();
                if (temporal.path("financial").asBoolean()) {
                    if (!temporal.path("availableTimeColumn").asText().equals(binding.path("fields").path("ann_date").asText())) {
                        throw new BusinessException(40001, "财务输入须使用ann_date当天零点可见");
                    }
                    temporal.put("availableDateOnly", false);
                }
                read.set("temporal", temporal);
                read.putObject("readRange").put("startInclusive", start.toString())
                    .put("endExclusive", logicalTime.toLocalDate().plusDays(1).toString());
                ObjectNode metric = read.putArray("metrics").addObject().put("metricCode", metricCode)
                    .put("physicalColumn", binding.path("fields").path(fixed.path("definition").path("fieldCode").asText()).asText())
                    .put("outputUnit", fixed.path("capabilities").path("outputUnit").asText());
                metric.set("capabilities", fixed.path("capabilities"));
                plan.put("planHash", StrategyRunnerProtocol.hash(plan));
                plan.set("targetCodes", json.valueToTree(metricTargets.subList(offset, Math.min(offset + 200, metricTargets.size()))));
                result.add(plan);
                if (result.size() > 1000) {
                    throw new BusinessException(40001, "完整策略输入计划超过受控批次数量");
                }
            }
        }
        ArrayNode references = referenceAssets(indexCodes, coverage);
        return new Inputs(result, references);
    }

    /** Determines input requirements from exactly the fixed due event and child state paths. */
    private void activeInputs(ObjectNode versions, String versionId, String path, JsonNode event, JsonNode priorState,
            ObjectNode calendar, LocalDateTime now, Map<String, JsonNode> metrics, Map<String, Integer> warmups,
            Map<String, Set<String>> indexCodes, Set<String> visiting, int[] visits) {
        if (++visits[0] > 10000 || visiting.size() > 32 || !visiting.add(versionId)) {
            throw new BusinessException(40001, "固定子版本成环、过深或展开路径超限");
        }
        JsonNode fixed = versions.path(versionId).path("snapshot");
        JsonNode previous = priorState.path("nodes").path(path).path("events");
        String eventType = event.path("eventType").asText();
        if (!due(fixed, eventType, previous.path(eventType), now, calendar)) {
            visiting.remove(versionId);
            return;
        }
        Set<String> codes = new TreeSet<>();
        if ("STAGE".equals(fixed.path("effective").path("mode").asText())) {
            JsonNode stages = fixed.path("effective").path("stages");
            if ("DECISION".equals(eventType)) {
                for (String stage : List.of("SELECTION", "TIMING", "POSITION")) {
                    if (builtin(fixed, stage)) {
                        collectCodes(stages.path(stage).path("values"), codes);
                    }
                }
                Set<String> timingCodes = new TreeSet<>();
                JsonNode timing = stages.path("TIMING").path("values");
                if (builtin(fixed, "TIMING") && !timing.path("market-conditions").isEmpty()) {
                    JsonNode reference = timing.path("market-reference");
                    if (!reference.isObject()) {
                        throw new BusinessException(40001, "市场条件须有固定参照标的");
                    }
                    for (JsonNode condition : timing.path("market-conditions")) {
                        String code = condition.path("metric-code").asText();
                        if (!fixed.path("metrics").path(code).path("definition").path("targetType")
                                .equals(reference.path("target-type"))) {
                            throw new BusinessException(40001, "市场条件指标与参照资产类型不相容");
                        }
                        if ("INDEX".equals(reference.path("target-type").asText())) {
                            indexCodes.computeIfAbsent(code, ignored -> new TreeSet<>()).add(reference.path("target-code").asText());
                        }
                    }
                }
                if (builtin(fixed, "TIMING")) {
                    collectCodes(timing, timingCodes);
                }
                for (String code : timingCodes) {
                    warmups.merge(code, timing.path("lookback-days").asInt(), Math::max);
                }
            }
            if (builtin(fixed, "EXIT_RISK") && ("EXIT_RISK".equals(eventType) || due(fixed, "EXIT_RISK", previous.path("EXIT_RISK"), now, calendar))) {
                collectCodes(stages.path("EXIT_RISK").path("values"), codes);
            }
        } else if (builtin(fixed, "COMPLETE")) {
            collectCodes(fixed.path("effective").path("template").path("values"), codes);
        }
        for (String code : codes) {
            JsonNode metric = fixed.path("metrics").path(code);
            JsonNode original = metrics.putIfAbsent(code, metric);
            if (metric.isMissingNode() || original != null && !original.equals(metric)) {
                throw new BusinessException(40001, "固定指标依赖缺失或冲突:" + code);
            }
        }
        for (JsonNode child : fixed.path("closure")) {
            if (child.path("direct").asBoolean()) {
                String childId = child.path("id").asText();
                activeInputs(versions, childId, path + "/" + childId, event, priorState, calendar,
                    now, metrics, warmups, indexCodes, visiting, visits);
            }
        }
        visiting.remove(versionId);
    }

    /** Fixed index reference identities are read through A; they never enter the tradable stock universe. */
    private ArrayNode referenceAssets(Map<String, Set<String>> indexCodes, ArrayNode coverage) {
        Set<String> identities = new TreeSet<>();
        indexCodes.values().forEach(identities::addAll);
        ArrayNode references = json.createArrayNode();
        if (identities.isEmpty()) {
            return references;
        }
        ArrayNode raw = rows(MasterDataType.MARKET_ASSET_INDEX, "assetCode", Map.of(),
            Map.of("assetCode", new ArrayList<Object>(identities)), 200);
        if (raw.size() != identities.size()) {
            throw new BusinessException(40001, "固定指数参照身份缺失");
        }
        for (JsonNode row : raw) {
            ObjectNode reference = references.addObject();
            for (String field : List.of("assetCode", "publisherCode", "launchDate", "endDate")) {
                if (!row.hasNonNull(field) && !"endDate".equals(field)) {
                    throw new BusinessException(40001, "固定指数参照字段缺失:" + field);
                }
                if (row.hasNonNull(field)) {
                    reference.set(field, row.get(field));
                } else {
                    reference.putNull(field);
                }
            }
        }
        if (!StrategyRunnerProtocol.hash(references).equals(StrategyRunnerSources.require(coverage,
                "MASTERDATA:MARKET_ASSET_INDEX").path("definitionHash").asText())) {
            throw new BusinessException(40001, "指数参照与已核验来源覆盖不一致");
        }
        return references;
    }

    /** Plans and non-tradable reference identities form one trusted input slice. */
    public record Inputs(ArrayNode plans, ArrayNode referenceAssets) {
    }

    /** No automatic clock fallback: a first event is due; later events count actual open dates. */
    private boolean due(JsonNode fixed, String event, JsonNode previous, LocalDateTime now, ObjectNode calendar) {
        JsonNode schedule = fixed.path("effective").path("events").path(event);
        if (schedule.isMissingNode()) {
            return false;
        }
        if (previous.isMissingNode()) {
            return true;
        }
        LocalDateTime last = LocalDateTime.parse(previous.asText());
        if (last.isAfter(now)) {
            throw new BusinessException(40001, "策略状态晚于逻辑事件");
        }
        int count = 0;
        for (JsonNode day : calendar.path("rows")) {
            LocalDate date = LocalDate.parse(day.path("cal_date").asText());
            if (day.path("is_open").asInt() == 1 && date.isAfter(last.toLocalDate()) && !date.isAfter(now.toLocalDate())) {
                count++;
            }
        }
        return count >= schedule.path("interval").asInt();
    }

    /** G1 uses frozen logical metric vocabulary, never scans arbitrary SQL or executable source. */
    private void collectCodes(JsonNode node, Set<String> result) {
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (Set.of("metric-code", "basis-metric").contains(field.getKey()) && field.getValue().isTextual()) {
                    result.add(field.getValue().asText());
                } else {
                    collectCodes(field.getValue(), result);
                }
            }
        } else if (node.isArray()) {
            node.forEach(item -> collectCodes(item, result));
        }
    }

    /** A risk event and a not-due child must not fetch ordinary selection data. */
    public boolean suspensionRequired(ObjectNode versions, String versionId, String path, JsonNode event,
            JsonNode priorState, ObjectNode calendar, LocalDateTime now) {
        return suspensionRequired(versions, versionId, path, event, priorState, calendar, now, new int[1]);
    }

    /** Shared child versions can expand to many paths even in a small acyclic closure. */
    private boolean suspensionRequired(ObjectNode versions, String versionId, String path, JsonNode event,
            JsonNode priorState, ObjectNode calendar, LocalDateTime now, int[] visits) {
        if (++visits[0] > 10000) {
            throw new BusinessException(40001, "固定子状态展开路径超限");
        }
        JsonNode fixed = versions.path(versionId).path("snapshot");
        String eventType = event.path("eventType").asText();
        if (!"DECISION".equals(eventType) || !due(fixed, eventType,
                priorState.path("nodes").path(path).path("events").path(eventType), now, calendar)) {
            return false;
        }
        if ("STAGE".equals(fixed.path("effective").path("mode").asText())) {
            return builtin(fixed, "SELECTION") && !fixed.path("effective").path("stages").path("SELECTION").path("values").path("include-suspended").asBoolean();
        }
        for (JsonNode child : fixed.path("closure")) {
            if (child.path("direct").asBoolean() && suspensionRequired(versions, child.path("id").asText(),
                    path + "/" + child.path("id").asText(), event, priorState, calendar, now, visits)) {
                return true;
            }
        }
        return false;
    }
    /** User parameter names never become builtin metric, range or suspension semantics. */
    private boolean builtin(JsonNode fixed, String stage) {
        return !"isolated-python-v1".equals(fixed.path("implementations").path(stage).path("validator").asText());
    }

}
