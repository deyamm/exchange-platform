package com.exchange.platform.research.service.support;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.TreeSet;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.dto.StrategyRunnerResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Canonical wire identity and independent result checks, without repeating investment algorithms. */
public final class StrategyRunnerProtocol {
    public static final String VERSION = "strategy-runner-v1";

    /** No mutable helper instances. */
    private StrategyRunnerProtocol() {
    }

    /** Matches Python's sorted compact UTF-8 JSON digest, including nested object keys. */
    public static String hash(JsonNode value) {
        try {
            byte[] bytes = canonical(value).toString().getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** Sorts keys recursively without changing array order, number representation or text. */
    private static JsonNode canonical(JsonNode node) {
        if (node.isObject()) {
            ObjectNode result = JsonNodeFactory.instance.objectNode();
            Set<String> names = new TreeSet<>();
            node.fieldNames().forEachRemaining(names::add);
            names.forEach(name -> result.set(name, canonical(node.get(name))));
            return result;
        }
        if (node.isArray()) {
            ArrayNode result = JsonNodeFactory.instance.arrayNode();
            node.forEach(item -> result.add(canonical(item)));
            return result;
        }
        return node;
    }

    /** Rejects binary numbers and excess precision before comparing exact ratios. */
    public static BigDecimal decimal(JsonNode node) {
        if (!node.isTextual() || !node.asText().matches("-?(0|[1-9][0-9]*)(\\.[0-9]+)?")
                || node.asText().length() > 128) {
            throw new BusinessException(50201, "Runner须返回精确十进制文本");
        }
        BigDecimal value = new BigDecimal(node.asText());
        if (value.scale() > 18) {
            throw new BusinessException(50201, "Runner权重精度超限");
        }
        return value;
    }

    /** Verifies response identity and platform invariants outside Python's algorithm boundary. */
    public static void verify(StrategyRunnerResult result, ObjectNode plan, Set<String> targets) {
        if (result == null || result.schemaVersion() != 1 || !VERSION.equals(result.calculationVersion())
                || !plan.path("executionId").asText().equals(result.executionId())
                || !plan.path("planHash").asText().equals(result.planHash())
                || !plan.path("event").path("eventId").asText().equals(result.eventId())
                || !plan.path("event").path("versionId").asText().equals(result.versionId())
                || !plan.path("event").path("logicalTime").asText().equals(result.logicalTime())
                || !Set.of("VALID", "HOLD", "NO_DECISION", "FAILED").contains(result.status())
                || result.evidence() == null || !result.evidence().isObject()
                || result.diagnostics() == null || !result.diagnostics().isArray()) {
            throw new BusinessException(50201, "Runner响应身份、时点或协议不一致");
        }
        boolean available = result.configuration() != null && !result.configuration().isNull();
        if (Set.of("FAILED", "NO_DECISION").contains(result.status())) {
            if (available || result.state() != null && !result.state().isNull() || result.diagnostics().isEmpty()) {
                throw new BusinessException(50201, "Runner失败不得携带配置或新状态");
            }
            return;
        }
        if ("VALID".equals(result.status()) && !available || !result.diagnostics().isEmpty()) {
            throw new BusinessException(50201, "Runner输出状态与配置不一致");
        }
        if (available) {
            verifyConfiguration(result.configuration(), targets);
            verifyStage(result, plan);
            if (result.state() == null || !result.state().isObject()) {
                throw new BusinessException(50201, "Runner有效计算缺少隔离状态");
            }
            JsonNode state = result.state();
            JsonNode event = plan.path("event");
            for (String key : Set.of("instanceId", "versionId", "environment", "executionObjectId", "attemptId")) {
                if (!event.path(key).equals(state.path("identity").path(key))) {
                    throw new BusinessException(50201, "Runner返回其他实例或尝试的状态");
                }
            }
            if (!event.path("logicalTime").asText().equals(state.path("asOf").asText())
                    || state.path("revision").asLong(-1) != plan.path("priorState").path("revision").asLong(0) + 1
                    || !result.configuration().path("weights").equals(state.path("nodes").path("root")
                        .path("configuration").path("weights"))) {
                throw new BusinessException(50201, "Runner状态修订或原配置不一致");
            }
        } else if (!"HOLD".equals(result.status()) || result.state() != null && !result.state().isNull()
                && !result.state().equals(plan.path("priorState"))) {
            throw new BusinessException(50201, "未到期事件不得推进状态");
        }
    }

    /** Rechecks declared stage hard limits and entry/exit precedence in the trusted Java layer. */
    private static void verifyStage(StrategyRunnerResult result, ObjectNode plan) {
        JsonNode event = plan.path("event");
        JsonNode snapshot = plan.path("versions").path(event.path("versionId").asText()).path("snapshot");
        if (!"STAGE".equals(snapshot.path("effective").path("mode").asText())) {
            return;
        }
        JsonNode stages = snapshot.path("effective").path("stages");
        JsonNode risk = stages.path("EXIT_RISK").path("values");
        JsonNode configuration = result.configuration();
        BigDecimal exposure = decimal(configuration.path("exposure"));
        BigDecimal cash = decimal(configuration.path("cashWeight"));
        boolean builtinRisk = !"isolated-python-v1".equals(snapshot.path("implementations").path("EXIT_RISK").path("validator").asText());
        boolean builtinSelection = !"isolated-python-v1".equals(snapshot.path("implementations").path("SELECTION").path("validator").asText());
        int count = 0;
        for (JsonNode weight : configuration.path("weights")) {
            BigDecimal value = decimal(weight);
            if (value.signum() > 0) {
                count++;
            }
            if (builtinRisk && value.compareTo(decimal(risk.path("max-target-weight"))) > 0) {
                throw new BusinessException(50201, "Runner违反固定集中度约束");
            }
        }
        if (builtinRisk && (exposure.compareTo(decimal(risk.path("min-exposure"))) < 0
                || exposure.compareTo(decimal(risk.path("max-exposure"))) > 0
                || cash.compareTo(decimal(risk.path("min-cash-weight"))) < 0 || count > risk.path("max-targets").asInt())) {
            throw new BusinessException(50201, "Runner违反固定仓位、现金或数量约束");
        }
        JsonNode evidence = result.evidence().path("calculation");
        Set<String> exits = new TreeSet<>();
        evidence.path("EXIT_RISK").path("exited").forEach(code -> exits.add(code.asText()));
        Set<String> entries = new TreeSet<>();
        evidence.path("TIMING").path("entryAllowed").forEach(code -> entries.add(code.asText()));
        Set<String> candidates = new TreeSet<>();
        evidence.path("SELECTION").path("candidates").forEach(code -> candidates.add(code.asText()));
        JsonNode selection = stages.path("SELECTION").path("values");
        if (builtinSelection && candidates.size() > selection.path("max-candidates").asInt() || !candidates.containsAll(entries)) {
            throw new BusinessException(50201, "Runner阶段依据与候选限制不一致");
        }
        java.util.Iterator<java.util.Map.Entry<String, JsonNode>> weights = configuration.path("weights").fields();
        while (weights.hasNext()) {
            java.util.Map.Entry<String, JsonNode> weight = weights.next();
            String code = weight.getKey();
            BigDecimal actual = plan.path("investmentState").path("holdings").has(code)
                ? decimal(plan.path("investmentState").path("holdings").path(code).path("weight")) : BigDecimal.ZERO;
            if (exits.contains(code) && decimal(weight.getValue()).signum() > 0
                    || decimal(weight.getValue()).compareTo(actual) > 0
                        && (!"DECISION".equals(event.path("eventType").asText()) || !entries.contains(code))) {
                throw new BusinessException(50201, "Runner退出或禁止入场优先级不一致");
            }
            if (builtinSelection && decimal(weight.getValue()).compareTo(actual) > 0) {
                Set<String> excluded = new TreeSet<>();
                selection.path("excluded-targets").forEach(item -> excluded.add(item.asText()));
                Set<String> universe = new TreeSet<>();
                selection.path("universe").forEach(item -> universe.add(item.asText()));
                Set<String> markets = new TreeSet<>();
                selection.path("markets").forEach(item -> markets.add(item.asText()));
                String market = null;
                for (JsonNode asset : plan.path("assets")) {
                    if (code.equals(asset.path("assetCode").asText())) {
                        market = asset.path("exchangeCode").asText();
                    }
                }
                if (excluded.contains(code) || !universe.isEmpty() && !universe.contains(code) || !markets.contains(market)) {
                    throw new BusinessException(50201, "Runner新增资格违反固定市场或范围限制");
                }
            }
        }
    }

    /** Full implementations get only these base rules; stage algorithms enforce their additional limits. */
    public static void verifyConfiguration(JsonNode configuration, Set<String> targets) {
        if (!configuration.isObject() || !StrategyDeclarationRules.keys(configuration).equals(
                Set.of("weights", "exposure", "cashWeight", "allCash")) || !configuration.path("weights").isObject()) {
            throw new BusinessException(50201, "Runner配置结构非法");
        }
        BigDecimal total = BigDecimal.ZERO;
        java.util.Iterator<java.util.Map.Entry<String, JsonNode>> weights = configuration.path("weights").fields();
        while (weights.hasNext()) {
            java.util.Map.Entry<String, JsonNode> entry = weights.next();
            BigDecimal weight = decimal(entry.getValue());
            if (!targets.contains(entry.getKey()) || weight.signum() < 0 || weight.compareTo(BigDecimal.ONE) > 0) {
                throw new BusinessException(50201, "Runner标的身份或权重非法");
            }
            total = total.add(weight);
        }
        if (total.compareTo(BigDecimal.ONE) > 0 || total.compareTo(decimal(configuration.path("exposure"))) != 0
                || BigDecimal.ONE.subtract(total).compareTo(decimal(configuration.path("cashWeight"))) != 0
                || !configuration.path("allCash").isBoolean()
                || configuration.path("allCash").asBoolean() != (total.signum() == 0)) {
            throw new BusinessException(50201, "Runner证券仓位、现金或全现金语义不一致");
        }
    }
}
