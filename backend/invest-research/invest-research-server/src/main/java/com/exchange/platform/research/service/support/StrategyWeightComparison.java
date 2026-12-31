package com.exchange.platform.research.service.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.util.TreeSet;

/** Display-only absolute-weight subtraction. No valuation, performance or implied trade calculation. */
public final class StrategyWeightComparison {
    /** Pure display helper; no instance or business state. */
    private StrategyWeightComparison() {
    }

    /** Requires a complete, valid, explicitly dated saved projection; unknown never becomes zero. */
    public static JsonNode compare(ObjectMapper json, JsonNode target, JsonNode projection) {
        ObjectNode result = json.createObjectNode().put("status", "UNKNOWN")
            .put("unit", "ABSOLUTE_WEIGHT").put("reason", "决策目标或同一修订的完整估值不足，偏离未知");
        if (projection == null || !projection.path("comparable").asBoolean()
            || !projection.path("weights").isObject() || !target.path("weights").isObject()
            || !projection.path("asOf").isTextual()) {
            return result;
        }
        try {
            TreeSet<String> codes = new TreeSet<String>();
            target.path("weights").fieldNames().forEachRemaining(codes::add);
            projection.path("weights").fieldNames().forEachRemaining(codes::add);
            ArrayNode rows = json.createArrayNode();
            for (String code : codes) {
                BigDecimal desired = weight(target.path("weights").get(code));
                BigDecimal actual = weight(projection.path("weights").get(code));
                rows.addObject().put("assetCode", code).put("targetWeight", desired.toPlainString())
                    .put("actualWeight", actual.toPlainString()).put("difference", actual.subtract(desired).toPlainString());
            }
            BigDecimal desiredCash = required(target.get("cashWeight"));
            BigDecimal actualCash = required(projection.get("cashWeight"));
            rows.addObject().put("assetCode", "CASH").put("targetWeight", desiredCash.toPlainString())
                .put("actualWeight", actualCash.toPlainString()).put("difference", actualCash.subtract(desiredCash).toPlainString());
            result.put("status", "AVAILABLE").put("asOf", projection.path("asOf").asText())
                .put("reason", "决策目标与所示日期的当前持仓快照并列；实际减目标，不代表策略决策时点偏离或成交归因");
            result.set("rows", rows);
        } catch (IllegalArgumentException invalid) {
            // Invalid/missing explicit values are unknown; an absent member of a COMPLETE map is zero.
        }
        return result;
    }

    /** Only an absent member in an explicitly complete map represents zero. */
    private static BigDecimal weight(JsonNode node) {
        return node == null ? BigDecimal.ZERO : required(node);
    }

    /** Decimal strings retain exact weight precision; null and invalid ranges remain unknown. */
    private static BigDecimal required(JsonNode node) {
        if (node == null || !node.isTextual() || node.asText().length() > 100) {
            throw new IllegalArgumentException();
        }
        BigDecimal value = new BigDecimal(node.asText());
        if (value.signum() < 0 || value.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException();
        }
        return value;
    }
}
