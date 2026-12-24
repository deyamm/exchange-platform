package com.exchange.platform.research.service.support;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Draft-specific missing diagnostics reuse S-04 strict scalar rules without materializing defaults in raw values. */
public final class StrategyDraftRules {
    /** Static rule helper with no mutable global state. */
    private StrategyDraftRules() {
    }

    /** Checks entered values recursively; the temporary resolved view is used only for known business contradictions. */
    public static void validate(JsonNode values, JsonNode definitions, String path, String validator, ArrayNode missing) {
        try {
            ObjectNode resolved = object(values, definitions, path, missing);
            crossParameters(resolved, validator, missing, path);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(40001, invalid.getMessage());
        }
    }

    /** Publication resolves a separate effective object and rejects every remaining draft gap. */
    public static ObjectNode complete(JsonNode values, JsonNode definitions, String validator) {
        try {
            ArrayNode missing = JsonNodeFactory.instance.arrayNode();
            ObjectNode effective = object(values, definitions, "parameters", missing);
            crossParameters(effective, validator, missing, "parameters");
            require(missing.isEmpty(), "发布缺少必填参数或依赖:" + missing);
            return effective;
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(40001, invalid.getMessage());
        }
    }

    /** Unknown keys and explicit null are errors; absent required/dependency fields are diagnostic draft gaps. */
    private static ObjectNode object(JsonNode values, JsonNode definitions, String path, ArrayNode missing) {
        require(values.isObject(), path + ":须为对象");
        Set<String> allowed = new HashSet<>();
        definitions.forEach(definition -> allowed.add(definition.path("code").asText()));
        require(allowed.containsAll(StrategyDeclarationRules.keys(values)), path + ":包含未声明字段");
        ObjectNode resolved = JsonNodeFactory.instance.objectNode();
        for (JsonNode definition : definitions) {
            String code = definition.path("code").asText();
            if (values.has(code)) {
                resolved.set(code, resolve(values.get(code), definition, path + "." + code, missing));
            } else if ("DEFAULT".equals(definition.path("missingPolicy").asText())) {
                // Scratch only: never overwrite the saved raw draft with defaults.
                resolved.set(code, resolve(definition.path("defaultValue"), definition, path + "." + code, missing));
            } else if (definition.path("required").asBoolean() || "REJECT".equals(definition.path("missingPolicy").asText())) {
                gap(missing, path + "." + code);
            }
        }
        for (JsonNode definition : definitions) {
            if (resolved.has(definition.path("code").asText())) {
                for (JsonNode dependency : definition.path("dependsOn")) {
                    if (!resolved.has(dependency.asText())) {
                        gap(missing, path + "." + dependency.asText());
                    }
                }
            }
        }
        return resolved;
    }

    /** Lists and objects may remain incomplete, but every entered leaf obeys the immutable definition. */
    private static JsonNode resolve(JsonNode value, JsonNode definition, String path, ArrayNode missing) {
        String type = definition.path("type").asText();
        if ("OBJECT".equals(type)) {
            return object(value, definition.path("fields"), path, missing);
        }
        if ("LIST".equals(type)) {
            require(value.isArray() && value.size() >= definition.path("minLength").asInt(0)
                && value.size() <= definition.path("maxLength").asInt(1000), path + ":列表类型或长度非法");
            ArrayNode resolved = JsonNodeFactory.instance.arrayNode();
            for (int index = 0; index < value.size(); index++) {
                resolved.add(resolve(value.get(index), definition.path("items"), path + "[" + index + "]", missing));
            }
            return resolved;
        }
        StrategyDeclarationRules.value(value, definition, path);
        return value.deepCopy();
    }

    /** Contradictions with known operands are invalid even in a partial draft; missing operands remain diagnostic. */
    private static void crossParameters(ObjectNode values, String validator, ArrayNode missing, String path) {
        if ("exit-risk-config-v1".equals(validator) && values.has("min-exposure") && values.has("max-exposure")) {
            require(decimal(values, "min-exposure").compareTo(decimal(values, "max-exposure")) <= 0, "最低仓位不能高于最高仓位");
        }
        if ("position-config-v1".equals(validator)) {
            String method = values.path("allocation-method").asText();
            if ("FIXED".equals(method) && (!values.has("fixed-weights") || values.path("fixed-weights").isEmpty())) {
                gap(missing, path + ".fixed-weights");
            }
            if (Set.of("SCORE", "MARKET_CAP").contains(method) && !values.has("basis-metric")) {
                gap(missing, path + ".basis-metric");
            }
            BigDecimal total = BigDecimal.ZERO;
            Set<String> targets = new HashSet<>();
            for (JsonNode weight : values.path("fixed-weights")) {
                if (weight.has("target-code")) {
                    require(targets.add(weight.path("target-code").asText()), "固定分配标的重复");
                }
                if (weight.has("weight")) {
                    total = total.add(decimal(weight, "weight"));
                }
            }
            require(!values.has("target-exposure") || total.compareTo(decimal(values, "target-exposure")) <= 0,
                "固定权重合计超过配置仓位");
        }
        if ("composite-config-v1".equals(validator) && values.has("children")) {
            BigDecimal total = BigDecimal.ZERO;
            boolean complete = true;
            Set<String> identities = new HashSet<>();
            for (JsonNode child : values.path("children")) {
                if (child.has("strategy-code")) {
                    require(child.path("strategy-code").asText().matches("[a-z][a-z0-9-]{0,63}"), "子策略编码非法");
                }
                if (child.has("version")) {
                    require(child.path("version").asText().matches("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}"), "子策略必须指定固定版本");
                }
                if (child.has("strategy-code") && child.has("version")) {
                    require(identities.add(child.path("strategy-code").asText() + "@" + child.path("version").asText()), "子策略版本重复");
                }
                if (child.has("budget-weight")) {
                    total = total.add(decimal(child, "budget-weight"));
                } else {
                    complete = false;
                }
            }
            require(total.compareTo(BigDecimal.ONE) <= 0 && (!complete || total.signum() > 0), "子策略预算合计须大于0且不超过1");
        }
    }

    /** Parses validated decimal text without any floating point intermediate. */
    private static BigDecimal decimal(JsonNode node, String code) {
        return new BigDecimal(node.path(code).asText());
    }

    /** Keeps missing paths unique and separate from entered values. */
    private static void gap(ArrayNode missing, String path) {
        for (JsonNode item : missing) {
            if (path.equals(item.asText())) {
                return;
            }
        }
        missing.add(path);
    }

    /** Converts invalid entered data into a service-level rejection. */
    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
