package com.exchange.platform.research.service.support;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import com.fasterxml.jackson.databind.JsonNode;

/** Java独立复核Python固定声明；精确默认值和递归依赖不交给客户端判断。 */
public final class StrategyDeclarationRules {
    public static final String PROTOCOL = "strategy-declaration-v1";
    private static final long SAFE_INTEGER = 9007199254740991L;
    private static final Set<String> COMMON = Set.of("code", "name", "description", "type", "required",
        "missingPolicy", "defaultValue", "dependsOn");
    private static final Map<String, Set<String>> EXTRAS = Map.of(
        "STRING", Set.of("minLength", "maxLength"), "INTEGER", Set.of("min", "max"),
        "DECIMAL", Set.of("min", "max"), "BOOLEAN", Set.of(), "ENUM", Set.of("options"),
        "LIST", Set.of("items", "minLength", "maxLength"), "OBJECT", Set.of("fields"));

    /** 静态规则无需实例状态。 */
    private StrategyDeclarationRules() {
    }

    /** 独立校验字段集合、身份、阶段、逻辑协议、参数和依赖声明。 */
    public static void validate(JsonNode declaration, String code, String version) {
        validate(declaration, code, version, false);
    }

    /** Candidate checks are a separate trust mode; old BUILTIN validation cannot opt into it. */
    public static void validateCandidate(JsonNode declaration, String code, String version) {
        validate(declaration, code, version, true);
    }

    private static void validate(JsonNode declaration, String code, String version, boolean candidate) {
        check(declaration != null && declaration.isObject() && keys(declaration).equals(Set.of(
            "schemaVersion", "implementationCode", "version", "name", "source", "kind", "stage",
            "protocolVersion", "parameters", "environments", "events", "assetTypes", "dataDependencies",
            "runtimeDependencies", "inputContract", "outputContract", "validator")), "declaration", "字段缺失或未知");
        check(declaration.path("schemaVersion").isIntegralNumber() && declaration.path("schemaVersion").asInt() == 1,
            "schemaVersion", "未知声明版本");
        check(text(declaration, "implementationCode").equals(code) && text(declaration, "version").equals(version),
            "implementationCode", "身份或版本与制品不符");
        check(text(declaration, "source").equals(candidate ? "CANDIDATE" : "BUILTIN"), "source", "来源与受信调用不符");
        check(validText(declaration.path("name"), 1, 100), "name", "名称非法");
        String kind = text(declaration, "kind");
        String stage = declaration.path("stage").isNull() ? null : text(declaration, "stage");
        check(kind.equals("STAGE") && stage != null && Set.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK").contains(stage)
            || kind.equals("COMPLETE") && stage == null, "stage", "类型与唯一阶段不匹配");
        text(declaration, "protocolVersion");
        choices(declaration.path("environments"), Set.of("INDEPENDENT_PORTFOLIO", "DAILY_ACCOUNT", "HISTORICAL_BACKTEST"), "environments");
        choices(declaration.path("events"), Set.of("DECISION", "EXIT_RISK"), "events");
        choices(declaration.path("assetTypes"), Set.of("STOCK", "INDEX"), "assetTypes");
        String validator = kind.equals("COMPLETE")
            ? (code.equals("builtin-composite") ? "composite-config-v1" : "complete-config-v1")
            : switch (stage) {
                case "SELECTION" -> "selection-config-v2";
                case "TIMING" -> "timing-config-v1";
                case "POSITION" -> "position-config-v1";
                default -> "exit-risk-config-v1";
            };
        String declaredValidator = text(declaration, "validator");
        boolean legacySelection = kind.equals("STAGE") && "SELECTION".equals(stage)
            && declaredValidator.equals("selection-config-v1");
        check(candidate ? declaredValidator.equals("isolated-python-v1") : legacySelection || validator.equals(declaredValidator),
            "validator", "未知受控检查协议");
        String input = "SELECTION".equals(stage) ? "selection-input-v1" : "strategy-context-v1";
        String output = stage == null ? "investment-decision-v1" : Map.of("SELECTION", "candidates-v1",
            "TIMING", "entry-signal-v1", "POSITION", "target-weights-v1", "EXIT_RISK", "exit-signal-v1").get(stage);
        check(text(declaration, "inputContract").equals(input) && text(declaration, "outputContract").equals(output),
            "outputContract", "输入输出声明不匹配");
        definitions(declaration.path("parameters"), "parameters", 0);
        dependencies(declaration.path("runtimeDependencies"), true);
        dependencies(declaration.path("dataDependencies"), false);
    }

    /** 每层参数独立编码及依赖拓扑，列表项同样有固定定义。 */
    private static void definitions(JsonNode items, String path, int depth) {
        check(depth <= 8 && items.isArray() && items.size() <= 64, path, "参数结构超限");
        Map<String, JsonNode> byCode = new HashMap<>();
        int index = 0;
        for (JsonNode definition : items) {
            String here = path + "[" + index++ + "]";
            check(definition.isObject(), here, "定义须为对象");
            String kind = text(definition, "type");
            check(EXTRAS.containsKey(kind), here + ".type", "未知参数类型");
            Set<String> allowed = new HashSet<>(COMMON);
            allowed.addAll(EXTRAS.get(kind));
            check(allowed.containsAll(keys(definition)), here, "未知或不适用字段");
            String code = text(definition, "code");
            check(code.matches("[a-z][a-z0-9-]{0,63}") && !byCode.containsKey(code), here + ".code", "编码非法或重复");
            byCode.put(code, definition);
            check(validText(definition.path("name"), 1, 100), here + ".name", "名称非法");
            check(!definition.has("description") || validText(definition.path("description"), 0, 1000), here, "说明非法");
            check(definition.path("required").isBoolean(), here + ".required", "须明确必填性");
            String policy = text(definition, "missingPolicy");
            check(Set.of("REJECT", "DEFAULT", "OMIT").contains(policy), here, "未知缺省规则");
            check(!(definition.path("required").asBoolean() && policy.equals("OMIT")), here, "必填参数不可忽略");
            check(policy.equals("DEFAULT") == definition.has("defaultValue"), here + ".defaultValue", "默认值与缺省规则不一致");
            if (kind.equals("INTEGER") || kind.equals("DECIMAL")) {
                BigDecimal min = definition.has("min") ? number(definition.get("min"), kind, here) : null;
                BigDecimal max = definition.has("max") ? number(definition.get("max"), kind, here) : null;
                check(min == null || max == null || min.compareTo(max) <= 0, here, "数值范围倒置");
            }
            if (kind.equals("STRING") || kind.equals("LIST")) {
                for (String key : Set.of("minLength", "maxLength")) {
                    JsonNode bound = definition.path(key);
                    check(!definition.has(key) || bound.isIntegralNumber() && bound.canConvertToInt()
                        && bound.asInt() >= 0 && bound.asInt() <= 1000, here + "." + key, "长度约束非法");
                }
                check(definition.path("minLength").asInt(0) <= definition.path("maxLength").asInt(1000), here, "长度范围倒置");
            }
            if (kind.equals("ENUM")) {
                JsonNode options = definition.path("options");
                check(options.isArray() && !options.isEmpty() && options.size() <= 64, here, "选项非法");
                Set<String> seen = new HashSet<>();
                for (JsonNode option : options) {
                    check(validText(option, 0, 100) && seen.add(option.asText()), here, "选项非法或重复");
                }
            }
            if (kind.equals("LIST")) {
                definitions(com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode().add(definition.path("items")), here + ".items", depth + 1);
            }
            if (kind.equals("OBJECT")) {
                definitions(definition.path("fields"), here + ".fields", depth + 1);
            }
            if (definition.has("defaultValue")) {
                value(definition.get("defaultValue"), definition, here + ".defaultValue");
            }
        }
        for (Map.Entry<String, JsonNode> entry : byCode.entrySet()) {
            JsonNode deps = entry.getValue().path("dependsOn");
            if (deps.isMissingNode()) {
                continue;
            }
            check(deps.isArray() && deps.size() <= 64, path, "依赖须为有界列表");
            Set<String> seen = new HashSet<>();
            for (JsonNode dep : deps) {
                check(dep.isTextual() && byCode.containsKey(dep.asText()) && !dep.asText().equals(entry.getKey())
                    && seen.add(dep.asText()), path + "." + entry.getKey(), "未知、自身或重复依赖");
                check(!entry.getValue().has("defaultValue") || byCode.get(dep.asText()).has("defaultValue"), path, "默认值依赖无默认值参数");
            }
        }
        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();
        byCode.keySet().forEach(code -> visit(code, byCode, visiting, visited, path));
    }

    /** 三色遍历禁止传递依赖环，不凭参数排列假定已解析。 */
    private static void visit(String code, Map<String, JsonNode> definitions, Set<String> visiting,
            Set<String> visited, String path) {
        check(!visiting.contains(code), path + "." + code, "参数依赖成环");
        if (visited.contains(code)) {
            return;
        }
        visiting.add(code);
        definitions.get(code).path("dependsOn").forEach(dep -> visit(dep.asText(), definitions, visiting, visited, path));
        visiting.remove(code);
        visited.add(code);
    }

    /** 默认值按原类型验证，不将null/字符串数字或bool当作合法数值。 */
    public static void value(JsonNode value, JsonNode definition, String path) {
        String kind = text(definition, "type");
        switch (kind) {
            case "INTEGER", "DECIMAL" -> {
                BigDecimal actual = number(value, kind, path);
                check(!definition.has("min") || actual.compareTo(number(definition.get("min"), kind, path)) >= 0, path, "数值超出范围");
                check(!definition.has("max") || actual.compareTo(number(definition.get("max"), kind, path)) <= 0, path, "数值超出范围");
            }
            case "STRING", "ENUM" -> {
                check(value.isTextual(), path, "须为字符串");
                if (kind.equals("ENUM")) {
                    boolean found = false;
                    for (JsonNode option : definition.path("options")) {
                        found |= option.equals(value);
                    }
                    check(found, path, "不属于可选值");
                }
            }
            case "BOOLEAN" -> check(value.isBoolean(), path, "须为布尔值");
            case "LIST" -> {
                check(value.isArray() && value.size() <= 1000, path, "须为有界列表");
                for (int i = 0; i < value.size(); i++) {
                    value(value.get(i), definition.path("items"), path + "[" + i + "]");
                }
            }
            case "OBJECT" -> {
                check(value.isObject(), path, "须为对象");
                Map<String, JsonNode> fields = new HashMap<>();
                definition.path("fields").forEach(field -> fields.put(field.path("code").asText(), field));
                check(fields.keySet().containsAll(keys(value)), path, "对象包含未知字段");
                for (Map.Entry<String, JsonNode> entry : fields.entrySet()) {
                    if (value.has(entry.getKey())) {
                        for (JsonNode dep : entry.getValue().path("dependsOn")) {
                            check(value.has(dep.asText()), path, "依赖字段缺失");
                        }
                        value(value.get(entry.getKey()), entry.getValue(), path + "." + entry.getKey());
                    } else {
                        check(!entry.getValue().path("missingPolicy").asText().equals("REJECT"), path, "缺少字段");
                    }
                }
            }
            default -> throw new IllegalArgumentException(path + ":未知参数类型");
        }
        if (kind.equals("STRING") || kind.equals("LIST")) {
            int length = value.isTextual() ? value.asText().codePointCount(0, value.asText().length()) : value.size();
            check(length >= definition.path("minLength").asInt(0) && length <= definition.path("maxLength").asInt(1000), path, "长度超限");
        }
    }

    /** 按类型精确读取边界与默认值，整数限制为跨前端安全范围。 */
    private static BigDecimal number(JsonNode value, String kind, String path) {
        if (kind.equals("INTEGER")) {
            check(value.isIntegralNumber() && value.canConvertToLong() && value.asLong() >= -SAFE_INTEGER
                && value.asLong() <= SAFE_INTEGER, path, "须为安全整数");
        } else {
            check(value.isTextual() && value.asText().length() <= 128
                && value.asText().matches("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?"), path, "须为有限十进制文本");
        }
        return new BigDecimal(value.asText());
    }

    /** 固定运行依赖与受控逻辑数据依赖分开验证。 */
    private static void dependencies(JsonNode items, boolean runtime) {
        String path = runtime ? "runtimeDependencies" : "dataDependencies";
        check(items.isArray() && items.size() <= 64, path, "依赖须为有界列表");
        Set<String> seen = new HashSet<>();
        for (JsonNode dependency : items) {
            check(dependency.isObject() && keys(dependency).equals(runtime ? Set.of("name", "version")
                : Set.of("code", "required", "capability")), path, "依赖字段缺失或未知");
            String identity = text(dependency, runtime ? "name" : "code");
            check((runtime ? Set.of("python", "pydantic") : Set.of("market-assets", "metric-series", "historical-members"))
                .contains(identity) && seen.add(identity), path, "未知或重复依赖");
            if (runtime) {
                check(text(dependency, "version").matches("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}"), path, "依赖须固定精确版本");
            } else {
                check(dependency.path("required").isBoolean() && Set.of("CURRENT", "POINT_IN_TIME")
                    .contains(text(dependency, "capability")), path, "数据能力声明非法");
            }
        }
    }

    /** 非空且去重的受控能力枚举列表。 */
    private static void choices(JsonNode values, Set<String> allowed, String path) {
        check(values.isArray() && !values.isEmpty() && values.size() <= 64, path, "须为非空有界列表");
        Set<String> seen = new HashSet<>();
        for (JsonNode value : values) {
            check(value.isTextual() && allowed.contains(value.asText()) && seen.add(value.asText()), path, "未知或重复值");
        }
    }

    /** 拒绝缺失、null和隐式类型转换。 */
    private static String text(JsonNode node, String field) {
        check(node.path(field).isTextual(), field, "须为字符串");
        return node.path(field).asText();
    }

    /** 长度按Unicode码点与Python保持一致。 */
    private static boolean validText(JsonNode value, int min, int max) {
        if (!value.isTextual()) {
            return false;
        }
        int length = value.asText().codePointCount(0, value.asText().length());
        return length >= min && length <= max;
    }

    /** 提取字段集用于严格协议白名单。 */
    public static Set<String> keys(JsonNode value) {
        Set<String> keys = new HashSet<>();
        Iterator<String> fields = value.fieldNames();
        fields.forEachRemaining(keys::add);
        return keys;
    }

    /** 拒绝消息只含字段与受控文字，不拼接原值/路径。 */
    private static void check(boolean condition, String path, String message) {
        if (!condition) {
            throw new IllegalArgumentException(path + ":" + message);
        }
    }
}
