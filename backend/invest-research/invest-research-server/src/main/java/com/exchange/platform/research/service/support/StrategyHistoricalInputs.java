package com.exchange.platform.research.service.support;

import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.Set;

/** B adoption admission over original Runner declarations/evidence; no second evaluator. */
public final class StrategyHistoricalInputs {
    /** Stateless admission utility. */
    private StrategyHistoricalInputs() {
    }

    /** Every required candidate/field/warm-up point must be complete before B accepts a decision. */
    public static void requireComplete(JsonNode plan, JsonNode result) {
        if (!"HISTORICAL_BACKTEST".equals(plan.path("event").path("environment").asText())
                || "FAILED".equals(result.path("status").asText())) {
            return;
        }
        for (JsonNode query : plan.path("metricPlans")) {
            Set<String> required = requiredTargets(plan, query);
            for (JsonNode target : query.path("targetCodes")) {
                if (!required.contains(target.asText())) {
                    continue;
                }
                JsonNode evidence = null;
                for (JsonNode row : result.path("evidence").path("metrics")) {
                    if (target.asText().equals(row.path("targetCode").asText())
                            && query.path("planHash").equals(row.path("planHash"))) {
                        evidence = row;
                        break;
                    }
                }
                for (JsonNode expression : query.path("expressions")) {
                    JsonNode value = evidence == null ? null : evidence.path("expressions").get(expression.path("id").asText());
                    int length = expression.path("displayLength").asInt(1);
                    boolean complete = value != null;
                    if (complete && value.has("displayPoints")) {
                        complete = value.path("displayPoints").size() == length;
                        for (JsonNode point : value.path("displayPoints")) {
                            complete &= valid(point);
                        }
                    } else {
                        complete &= length == 1 && valid(value);
                    }
                    if (!complete) {
                        String metric = expression.path("metricCode").asText();
                        String source = "UNKNOWN";
                        String field = "UNKNOWN";
                        for (JsonNode binding : query.path("bindings")) {
                            for (JsonNode item : binding.path("metrics")) {
                                if (metric.equals(item.path("metricCode").asText())) {
                                    source = binding.path("datasetCode").asText();
                                    field = item.path("physicalColumn").asText();
                                }
                            }
                        }
                        throw new BusinessException(40001, "历史必要输入缺失 date="
                                + plan.path("event").path("logicalTime").asText() + ";target=" + target.asText()
                                + ";source=" + source + ";field=" + field + ";metric=" + metric + ";warmup=" + length);
                    }
                }
            }
        }
    }

    /** Only explicit fixed universes can narrow a batch; absent/custom selection remains conservative. */
    private static Set<String> requiredTargets(JsonNode plan, JsonNode query) {
        Set<String> all = new HashSet<>();
        query.path("targetCodes").forEach(code -> all.add(code.asText()));
        if (!"STOCK".equals(query.path("targetType").asText())) {
            return all;
        }
        Set<String> required = new HashSet<>(StrategyDeclarationRules.keys(plan.path("investmentState").path("holdings")));
        boolean found = false;
        for (JsonNode expression : query.path("expressions")) {
            String metric = expression.path("metricCode").asText();
            for (JsonNode version : plan.path("versions")) {
                JsonNode snapshot = version.path("snapshot");
                if (!snapshot.path("metrics").has(metric)) {
                    continue;
                }
                found = true;
                JsonNode effective = snapshot.path("effective");
                String selection = "STAGE".equals(effective.path("mode").asText()) ? "SELECTION" : "COMPLETE";
                if ("isolated-python-v1".equals(snapshot.path("implementations").path(selection).path("validator").asText())) {
                    return all;
                }
                JsonNode universe = "STAGE".equals(effective.path("mode").asText())
                        ? effective.path("stages").path("SELECTION").path("values").path("universe")
                        : effective.path("template").path("values").path("universe");
                if (!universe.isArray() || universe.isEmpty()) {
                    return all;
                }
                universe.forEach(code -> required.add(code.asText()));
                JsonNode reference = effective.path("stages").path("TIMING").path("values").path("market-reference");
                if (reference.hasNonNull("target-code")) {
                    required.add(reference.path("target-code").asText());
                }
            }
        }
        return found ? required : all;
    }

    /** A missing/null value is never interpreted as zero, false or a reason to drop a candidate. */
    private static boolean valid(JsonNode value) {
        return value != null && "VALID".equals(value.path("status").asText()) && value.hasNonNull("value")
                && (!value.has("inputComplete") || value.path("inputComplete").asBoolean());
    }
}
