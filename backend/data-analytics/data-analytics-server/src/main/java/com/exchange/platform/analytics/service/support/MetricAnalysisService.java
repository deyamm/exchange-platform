package com.exchange.platform.analytics.service.support;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import com.fasterxml.jackson.databind.*;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.analytics.mapper.MetricMapper;
import com.exchange.platform.analytics.service.MasterDataService;
import com.exchange.platform.analytics.utils.masterdata.MasterDataValidator;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.collection.api.enums.DatasetStatus;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 将共享时间表达式编译为受信的、有界的执行计划。 负责依赖、Dataset 时间能力和返回证据校验；数值计算与三态判断统一由 Python 执行。
 */
public final class MetricAnalysisService {
    public static final String VERSION = "temporal-v4-report-series";

    // 自动注册序列化模块、忽略空字段、使用可读的日期时间格式，并使用 BigDecimal 处理浮点数，降低精度损失
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules()
            .setSerializationInclusion(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    private final MetricMapper metrics;
    private final CollectionDatasetMetadataClient datasets;
    private final DataServiceClient client;
    private final MasterDataService masterData;

    public MetricAnalysisService(MetricMapper metrics, CollectionDatasetMetadataClient datasets,
            DataServiceClient client, MasterDataService masterData) {
        this.metrics = metrics;
        this.datasets = datasets;
        this.client = client;
        this.masterData = masterData;
    }

    /** 将对象统一转换成 Map；空值统一视为空的 LinkedHashMap。 */
    public static Map<String, Object> map(Object value) {
        return value == null ? new LinkedHashMap<>()
                : JSON.convertValue(value, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
                });
    }

    /** 使用统一序列化配置保存条件及计算证据。 */
    public static String json(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception ex) {
            throw new BusinessException(40001, "分析定义无法序列化");
        }
    }

    /** 从持久化定义恢复完整提醒条件。 */
    public static MetricConditionRequest readCondition(String value) {
        try {
            return JSON.readValue(value, MetricConditionRequest.class);
        } catch (Exception ex) {
            throw new BusinessException(40001, "提醒条件必须为完整V2结构");
        }
    }

    /** 将数值常量规范为十进制字符串，稳定条件比较与持久化表示。 */
    public static Map<String, Object> conditionDefinition(MetricConditionRequest condition) {
        Map<String, Object> result = map(condition);
        if (condition.right() != null && "CONSTANT".equals(condition.right().get("kind"))) {
            LinkedHashMap<String, Object> right = new LinkedHashMap<>(condition.right());
            right.put("value", decimalStrings(right.get("value")));
            result.put("right", right);
        }
        return result;
    }

    /** 为表达式附加语义摘要；实例 ID 不参与摘要，相同定义可共享计算缓存。 */
    private static Map<String, Object> compiledExpression(Object expression) {
        Map<String, Object> result = map(JSON.convertValue(expression, MetricExpressionRequest.class));
        LinkedHashMap<String, Object> semantic = new LinkedHashMap<>(result);
        semantic.remove("id");
        result.put("expressionKey", hash(semantic));
        return result;
    }

    /** 编译条件两侧表达式，并将常量转换为无浮点损失的传输形式。 */
    private static Map<String, Object> compiledGroup(MetricConditionGroupRequest group, Map<String, Map<String, Object>> registry) {
        return Map.of("conditions", group.conditions().stream().map(condition -> {
            Map<String, Object> result = map(condition);
            result.put("left", registry.get(condition.left().id()));
            if (condition.right() != null) {
                LinkedHashMap<String, Object> right = new LinkedHashMap<>(condition.right());
                if ("METRIC".equals(right.get("kind")))
                    right.put("expression", registry.get(map(right.get("expression")).get("id")));
                else
                    right.put("value", decimalStrings(right.get("value")));
                result.put("right", right);
            }
            return result;
        }).toList());
    }

    /** 递归处理集合常量，保留布尔、文本等非数值类型。 */
    private static Object decimalStrings(Object value) {
        if (value instanceof Number)
            return new java.math.BigDecimal(value.toString()).stripTrailingZeros().toPlainString();
        if (value instanceof Collection<?> values)
            return values.stream().map(MetricAnalysisService::decimalStrings).toList();
        return value;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> list(Object value) {
        return value == null ? List.of() : (List<Map<String, Object>>) value;
    }

    /** 递归排序映射键后生成 SHA-256，与 Python 的计划摘要规则对应。 */
    public static String hash(Object value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(JSON.writeValueAsString(sorted(value)).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object sorted(Object value) {
        if (value instanceof Map<?, ?> map) {
            TreeMap<String, Object> result = new TreeMap<String, Object>();
            map.forEach((k, v) -> result.put(String.valueOf(k), sorted(v)));
            return result;
        }
        if (value instanceof Collection<?> values)
            return values.stream().map(MetricAnalysisService::sorted).toList();
        return value;
    }

    /** 为统一取数接口构建不聚合、未指定采样周期的原值表达式。 */
    public static MetricExpressionRequest raw(String id, String code) {
        return new MetricExpressionRequest(id, code, null, Map.of("method", "NONE"));
    }

    /** 校验条件结构并按首次出现顺序收集需要的指标，包含比较右侧的指标表达式。 */
    public static List<String> dependencies(List<MetricExpressionRequest> expressions,
            List<MetricConditionGroupRequest> groups) {
        return compileDefinition(expressions, groups).codes();
    }

    public record Definition(List<String> codes, List<Map<String, Object>> expressions,
            Map<String, Map<String, Object>> registry, Set<String> conditionIds,
            List<MetricExpressionRequest> requestedExpressions, List<MetricConditionGroupRequest> groups) {}

    public static Definition compileDefinition(List<MetricExpressionRequest> expressions,
            List<MetricConditionGroupRequest> groups) {
        if (expressions == null)
            fail("分析表达式无效");
        groups = groups == null ? List.of() : groups;
        LinkedHashSet<String> result = new LinkedHashSet<>();
        ArrayList<Map<String, Object>> compiled = new ArrayList<>();
        for (MetricExpressionRequest exp : expressions)
            collectExpression(exp, result, compiled);
        HashSet<String> ids = new HashSet<>();
        for (MetricConditionGroupRequest group : groups) {
            if (group == null || group.conditions() == null || group.conditions().isEmpty())
                fail("条件组不能为空");
            for (int i = 0; i < group.conditions().size(); i++) {
                MetricConditionRequest c = group.conditions().get(i);
                if (c == null || c.id() == null || c.id().isBlank() || !ids.add(c.id()))
                    fail("条件ID必须唯一");
                collectExpression(c.left(), result, compiled);
                if (!Set.of("GT", "GTE", "LT", "LTE", "EQ", "NE", "IN", "NOT_IN", "IS_NULL", "IS_NOT_NULL")
                        .contains(Objects.toString(c.operator(), "")))
                    fail("条件操作符无效");
                if (i == group.conditions().size() - 1 ? c.nextOperator() != null
                        : !Set.of("AND", "OR").contains(Objects.toString(c.nextOperator(), "")))
                    fail("条件连接符无效");
                if (Set.of("IS_NULL", "IS_NOT_NULL").contains(c.operator())) {
                    if (c.right() != null)
                        fail("空值操作符不接受右操作数");
                } else {
                    Map<String, Object> r = c.right();
                    if (r == null)
                        fail("缺少比较值");
                    if ("METRIC".equals(r.get("kind"))) {
                        if (!r.keySet().equals(Set.of("kind", "expression"))
                                || Set.of("IN", "NOT_IN").contains(c.operator()))
                            fail("指标比较配置无效");
                        MetricExpressionRequest exp = JSON.convertValue(r.get("expression"), MetricExpressionRequest.class);
                        collectExpression(exp, result, compiled);
                    } else if (!"CONSTANT".equals(r.get("kind")) || !r.keySet().equals(Set.of("kind", "value"))
                            || r.get("value") == null)
                        fail("比较常量无效");
                    else if (Set.of("IN", "NOT_IN").contains(c.operator())
                            && (!(r.get("value") instanceof List<?> values) || values.isEmpty()))
                        fail("集合比较需要非空数组");
                    else if (Set.of("GT", "GTE", "LT", "LTE").contains(c.operator())
                            && "CONSTANT".equals(r.get("kind"))) {
                        try {
                            new java.math.BigDecimal(r.get("value").toString());
                        } catch (RuntimeException ex) {
                            fail("有序比较需要有限数值常量");
                        }
                    }
                }
                if (c.observation() != null) {
                    if (!c.observation().keySet().equals(Set.of("mode", "window"))
                            || !"ALL".equals(c.observation().get("mode")))
                        fail("只支持ALL观察");
                    validateWindow(map(c.observation().get("window")), true);
                }
            }
        }
        if (compiled.size() > 200 || ids.size() > 100)
            fail("表达式或条件数量超限");
        LinkedHashMap<String, Map<String, Object>> registry = new LinkedHashMap<>();
        for (Map<String, Object> exp : compiled) {
            Map<String, Object> previous = registry.putIfAbsent(exp.get("id").toString(), exp);
            if (previous != null && !previous.get("expressionKey").equals(exp.get("expressionKey")))
                fail("表达式ID冲突");
        }
        return new Definition(new ArrayList<>(result), compiled, registry, ids, expressions, groups);
    }

    private static void collectExpression(MetricExpressionRequest exp, Set<String> codes,
            List<Map<String, Object>> compiled) {
        validateExpression(exp);
        codes.add(exp.metricCode());
        compiled.add(compiledExpression(exp));
    }

    /** 根据聚合方法精确校验适用字段及采样/窗口口径。 */
    public static void validateExpression(MetricExpressionRequest exp) {
        if (exp == null || exp.metricCode() == null || exp.metricCode().isBlank() || exp.id() == null
                || exp.id().isBlank())
            fail("表达式ID和指标不能为空");
        if (exp.financial() != null && (!exp.financial().keySet().equals(Set.of("reportType", "valueMode"))
                || !Set.of("Q1", "H1", "Q3", "ANNUAL").contains(exp.financial().get("reportType"))
                || !Set.of("REPORTED", "QUARTER").contains(exp.financial().get("valueMode"))))
            fail("财务报告类型或取值口径无效");
        if (exp.displayLength() != null && (exp.displayLength() < 1 || exp.displayLength() > 10000))
            fail("展示长度需为1到10000的整数");
        Map<String, Object> a = exp.aggregation();
        if (a == null)
            fail("聚合方法不能为空");
        String method = Objects.toString(a.get("method"), "");
        if (!Set.of("NONE", "AVG", "SUM", "MIN", "MAX", "GEO_AVG", "CGR").contains(method))
            fail("聚合方法无效");
        HashSet<String> fields = new HashSet<>(Set.of("method"));
        if (!"NONE".equals(method)) {
            fields.add("window");
            validateWindow(map(a.get("window")), false);
        }
        if ("CGR".equals(method)) {
            fields.add("rateBasis");
            if (!Set.of("PER_PERIOD", "ANNUALIZED").contains(Objects.toString(a.get("rateBasis"), "")))
                fail("CGR需要每期/年化口径");
        }
        if ("GEO_AVG".equals(method)) {
            fields.add("geometricMode");
            if (!Set.of("VALUE", "GROWTH_FACTOR").contains(Objects.toString(a.get("geometricMode"), "")))
                fail("几何均值需要输入口径");
        }
        if (!a.keySet().equals(fields))
            fail("聚合参数缺少或不适用");
        if (exp.samplePeriod() != null) {
            LinkedHashMap<String, Object> sample = new LinkedHashMap<String, Object>(exp.samplePeriod());
            sample.put("length", 1);
            validateWindow(sample, true);
            if (!"NONE".equals(method)) {
                Map<String, Object> window = map(a.get("window"));
                if (!Objects.equals(window.get("unit"), sample.get("unit"))
                        || !Objects.equals(window.get("basis"), sample.get("basis")))
                    fail("采样周期与聚合窗口不一致");
            }
        }
    }

    /** 观察窗口不能采用跳过缺失日线的 TRADE_BAR 依据。 */
    public static void validateWindow(Map<String, Object> w, boolean observation) {
        if (!w.keySet().equals(Set.of("length", "unit", "basis")))
            fail("窗口必须提供长度、单位和周期依据");
        try {
            BigDecimal n = new java.math.BigDecimal(w.get("length").toString());
            if (n.scale() > 0 || n.intValueExact() < 1 || n.intValueExact() > 10000)
                fail("窗口长度需为1到10000的整数");
        } catch (RuntimeException ex) {
            fail("窗口长度需为1到10000的整数");
        }
        String unit = Objects.toString(w.get("unit"), ""), basis = Objects.toString(w.get("basis"), "");
        if (!Set.of("DAY", "TRADE_DAY", "WEEK", "MONTH", "QUARTER", "HALF_YEAR", "YEAR").contains(unit)
                || !Set.of("CALENDAR", "REPORT_PERIOD", "TRADE_BAR").contains(basis))
            fail("窗口周期无效");
        if ("REPORT_PERIOD".equals(basis) && !Set.of("QUARTER", "HALF_YEAR", "YEAR").contains(unit)
                || "TRADE_BAR".equals(basis) && (observation || !"TRADE_DAY".equals(unit)))
            fail("窗口周期与依据不匹配");
    }

    /** 同次执行的行级结果和公共元数据；空范围也保留编译时的展示定义。 */
    public record Evaluation(Map<String, Map<String, Object>> targets,
            Map<String, Object> displayMetadata, String executionId) {}

    /** 编译一次定义并分批执行，公共元数据不写回每个标的。 */
    public Evaluation evaluate(MarketAssetType type, List<String> targets,
            List<MetricExpressionRequest> expressions, List<MetricConditionGroupRequest> groups, String groupOperator,
            LocalDateTime asOf, Integer schemaVersion, String detailLevel) {
        return evaluate(type, targets, compileDefinition(expressions, groups), groupOperator, asOf, schemaVersion, detailLevel);
    }

    public Evaluation evaluate(MarketAssetType type, List<String> targets, Definition compiledDefinition,
            String groupOperator, LocalDateTime asOf, Integer schemaVersion, String detailLevel) {
        List<MetricExpressionRequest> expressions = compiledDefinition.requestedExpressions();
        List<MetricConditionGroupRequest> groups = compiledDefinition.groups();
        // 1. 验证请求参数
        if (!Integer.valueOf(2).equals(schemaVersion))
            fail("仅支持schemaVersion=2");
        if (type == null || targets == null || targets.stream().anyMatch(c -> c == null || c.isBlank())
                || expressions == null)
            fail("分析标的或表达式无效");
        if (!Set.of("AND", "OR").contains(Objects.toString(groupOperator, "")))
            fail("条件组连接符无效");
        if (!Set.of("SUMMARY", "FULL", "AUTO").contains(Objects.toString(detailLevel, "SUMMARY")))
            fail("证据级别无效");

        // 2. 收集指标依赖、验证条件结构、检查表达式ID冲突和数量上限
        List<String> codes = compiledDefinition.codes();
        if (codes.isEmpty() || codes.size() > 200)
            fail("指标依赖数量无效");
        List<Map<String, Object>> allExpressions = compiledDefinition.expressions();
        Set<String> identities = compiledDefinition.registry().keySet();
        // 3. 只从启用指标及 Dataset 元数据解析依赖，不接受请求中的物理表列。
        List<AppMetric> definitions = metrics.selectList(new LambdaQueryWrapper<AppMetric>().in(AppMetric::getMetricCode, codes));
        LinkedHashMap<String, AppMetric> catalog = new LinkedHashMap<String, AppMetric>();
        definitions.forEach(m -> catalog.put(m.getMetricCode(), m));
        for (String code : codes) {
            AppMetric m = catalog.get(code);
            if (m == null || m.getStatus() != CommonStatus.ENABLED || !type.getValue().equals(m.getTargetType()))
                fail("指标不存在、停用或类型不匹配：" + code);
        }
        // 指标对应数据集的信息
        Map<String, MetricDatasetExecutionView> bindings = datasets
                .getDatasetsForMetricExecution(definitions.stream().map(AppMetric::getDatasetCode).distinct().toList());
        // 4.
        ArrayList<Map<String, Object>> compiled = new ArrayList<Map<String, Object>>();
        HashMap<String, Map<String, Object>> marketMetrics = new HashMap<>();
        HashMap<String, String> expressionTypes = new HashMap<String, String>();
        Map<String, Object> displayDefinitions = new LinkedHashMap<>();
        for (MetricDatasetExecutionView b : bindings.values()) {
            if (b.getDatasetStatus() != DatasetStatus.ENABLED || b.getAssetType() != type || b.getFields() == null)
                fail("指标Dataset不可用");
            LinkedHashMap<String, Object> binding = new LinkedHashMap<String, Object>();
            binding.put("datasetCode", b.getDatasetCode());
            binding.put("storageType", b.getStorageType());
            binding.put("dataSourceCode", b.getDataSourceCode());
            binding.put("schemaName", b.getSchemaName());
            binding.put("tableName", b.getTableName());
            binding.put("targetCodeColumn", b.getTargetCodeColumn());
            binding.put("dataTimeColumn", b.getDataTimeColumn());
            Map<String, Object> caps = MetricCapabilityResolver.temporal(b);
            binding.put("temporal", caps);
            ArrayList<Map<String, Object>> fields = new ArrayList<Map<String, Object>>();
            for (AppMetric m : definitions)
                if (Objects.equals(m.getDatasetCode(), b.getDatasetCode())) {
                    String column = b.getFields().get(m.getFieldCode());
                    if (column == null)
                        fail("指标字段不存在：" + m.getMetricCode());
                    Map<String, Object> effective = MetricCapabilityResolver.resolve(m, b);
                    Map<String, Object> display = new LinkedHashMap<>();
                    display.put("metricCode", m.getMetricCode());
                    display.put("metricName", m.getMetricName());
                    display.put("semanticType", m.getSemanticType());
                    display.put("unit", m.getUnit());
                    display.put("targetType", m.getTargetType());
                    display.put("valueType", b.getFieldTypes().get(m.getFieldCode()));
                    displayDefinitions.put(m.getMetricCode(), display);
                    if (Boolean.TRUE.equals(caps.get("dailyClose")))
                        marketMetrics.put(m.getMetricCode(), effective);
                    for (Map<String, Object> exp : allExpressions)
                        if (m.getMetricCode().equals(exp.get("metricCode"))) {
                            assertCapabilities(exp, effective);
                            expressionTypes.put(exp.get("id").toString(), effective.get("dataType").toString());
                        }
                    for (MetricConditionGroupRequest group : groups)
                        for (MetricConditionRequest condition : group.conditions()) {
                            if (m.getMetricCode().equals(condition.left().metricCode()))
                                assertObservationPeriod(compiledDefinition.registry().get(condition.left().id()), condition.observation(), effective);
                            if (condition.right() != null && "METRIC".equals(condition.right().get("kind"))) {
                                Map<String, Object> right = map(condition.right().get("expression"));
                                if (m.getMetricCode().equals(right.get("metricCode")))
                                    assertObservationPeriod(right, condition.observation(), effective);
                            }
                        }
                    LinkedHashMap<String, Object> field = new LinkedHashMap<String, Object>();
                    field.put("metricCode", m.getMetricCode());
                    field.put("physicalColumn", column);
                    field.put("outputUnit",
                            Objects.toString(effective.get("outputUnit"), Objects.toString(m.getUnit(), "NUMBER")));
                    field.put("capabilities", effective);
                    fields.add(field);
                }
            binding.put("metrics", fields);
            compiled.add(binding);
        }
        if (compiled.stream().mapToInt(b -> list(b.get("metrics")).size()).sum() != codes.size())
            fail("Dataset依赖未完整解析");
        // 截至时间在整个执行中只确定一次，保证分批计算使用同一可见性边界。
        LinkedHashMap<String, Object> plan = new LinkedHashMap<String, Object>();
        plan.put("schemaVersion", 2);
        plan.put("executionId", UUID.randomUUID().toString());
        plan.put("targetType", type.getValue());
        plan.put("effectiveAsOfTime",
                (asOf == null ? LocalDateTime.now(java.time.ZoneId.of("Asia/Shanghai")) : asOf)
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSS")));
        plan.put("timezone", "Asia/Shanghai");
        plan.put("bindings", compiled);
        plan.put("expressions", expressions.stream().map(e -> compiledDefinition.registry().get(e.id())).toList());
        plan.put("conditionGroups", groups.stream().map(g -> compiledGroup(g, compiledDefinition.registry())).toList());
        plan.put("groupOperator", groupOperator);
        plan.put("detailLevel", detailLevel == null ? "AUTO" : detailLevel);
        CalendarWindow calendar = new CalendarWindow(LocalDateTime.parse(plan.get("effectiveAsOfTime").toString()));
        for (Map<String, Object> expression : allExpressions)
            if (marketMetrics.containsKey(expression.get("metricCode")))
                calendar.include(expression, null, false);
        for (MetricConditionGroupRequest group : groups)
            for (MetricConditionRequest condition : group.conditions()) {
                if (condition.observation() == null)
                    continue;
                Map<String, Object> left = map(condition.left());
                // Python 由左操作数决定观察轴是否包含当前未完成周期，两侧共用该轴。
                boolean partial = "PRICE".equals(map(marketMetrics.get(left.get("metricCode"))).get("semanticType"))
                        && !Set.of("NONE", "CGR").contains(map(left.get("aggregation")).get("method"));
                if (marketMetrics.containsKey(left.get("metricCode")))
                    calendar.include(left, condition.observation(), partial);
                if (condition.right() != null && "METRIC".equals(condition.right().get("kind"))) {
                    Map<String, Object> right = map(condition.right().get("expression"));
                    if (marketMetrics.containsKey(right.get("metricCode")))
                        calendar.include(right, condition.observation(), partial);
                }
            }
        // 每个 Dataset 持有可直接绑定到 SQL 的范围；日期规划在分批之前完成并参与摘要。
        for (Map<String, Object> binding : compiled) {
            binding.put("readRange", calendar.sourceRange(binding, allExpressions, groups));
        }
        if (!calendar.rows.isEmpty())
            plan.put("calendar", calendar.snapshot());
        // targetCodes 在摘要之后按批写入，使不同标的批次共享同一计划身份。
        plan.put("planHash", hash(plan));
        LinkedHashMap<String, Map<String, Object>> results = new LinkedHashMap<String, Map<String, Object>>();
        ArrayList<String> unique = new ArrayList<>(new LinkedHashSet<>(targets));
        Map<String, Object> sharedMetadata = new LinkedHashMap<>();
        Map<String, Object> sharedSeries = new LinkedHashMap<>();
        for (int i = 0; i < unique.size(); i += 200) {
            List<String> batch = unique.subList(i, Math.min(i + 200, unique.size()));
            plan.put("targetCodes", batch);
            // 同时核对协议版本、执行 ID、计划摘要、计算版本和未截断标记。
            Map<String, Object> response = client.evaluateMetricAnalysis(plan);
            if (response == null || !Integer.valueOf(2).equals(response.get("schemaVersion"))
                    || !Objects.equals(plan.get("executionId"), response.get("executionId"))
                    || !Objects.equals(plan.get("planHash"), response.get("planHash"))
                    || !VERSION.equals(response.get("calculationVersion"))
                    || !Boolean.TRUE.equals(response.get("complete"))
                    || !Boolean.FALSE.equals(response.get("truncated")))
                fail("Python分析结果身份或完整性校验失败");
            Map<String, Object> metadata = map(response.get("metadata"));
            Map<String, Object> expressionMetadata = map(metadata.get("expressions"));
            Map<String, Object> conditionMetadata = map(metadata.get("conditions"));
            if (!metadata.isEmpty()) {
                if (sharedMetadata.isEmpty())
                    sharedMetadata.putAll(metadata);
                sharedSeries.putAll(map(metadata.get("series")));
                if (!expressionMetadata.keySet().equals(identities))
                    fail("Python表达式元数据不完整");
                try {
                    if (!type.getValue().equals(response.get("targetType")))
                        fail("Python分析结果标的类型不一致");
                    if (!LocalDateTime.parse(plan.get("effectiveAsOfTime").toString()).equals(LocalDateTime.parse(Objects.toString(response.get("effectiveAsOfTime"), "")))){
                        fail("Python分析结果截至时间不一致");
                    }
                        
                } catch (java.time.format.DateTimeParseException exception) {
                    fail("Python分析结果截至时间无效");
                }
            }
            // 目标、表达式及条件必须完整对应请求，避免部分结果被误作成功执行。
            List<Map<String, Object>> rows = list(response.get("targets"));
            HashSet<String> seen = new HashSet<String>();
            for (Map<String, Object> row : rows) {
                String code = String.valueOf(row.get("targetCode"));
                if (!batch.contains(code) || !seen.add(code)
                        || !type.getValue().equals(metadata.isEmpty() ? row.get("targetType") : response.get("targetType"))
                        || !Set.of("TRUE", "FALSE", "UNKNOWN").contains(Objects.toString(row.get("groupTruth"), ""))
                        || !map(row.get("expressionValues")).keySet().equals(identities))
                    fail("Python返回目标或表达式不完整");
                Set<String> expectedConditions = compiledDefinition.conditionIds();
                Map<String, Object> proofs = map(row.get("conditionResults"));
                if (!proofs.keySet().equals(expectedConditions)
                        || !(row.get("inputFingerprint") instanceof String fingerprint) || fingerprint.isBlank())
                    fail("Python条件证据不完整");
                for (Map.Entry<String, Object> entry : proofs.entrySet()) {
                    Map<String, Object> proof = map(entry.getValue());
                    if (!Set.of("TRUE", "FALSE", "UNKNOWN").contains(Objects.toString(proof.get("truth"), ""))
                            || !(proof.get("expectedCount") instanceof Number)
                            || !(proof.get("validCount") instanceof Number))
                        fail("Python条件证据无效");
                    if (!metadata.isEmpty()) {
                        List<Map<String, Object>> points = list(map(row.get("observationPoints")).get(entry.getKey()));
                        if (!points.isEmpty() && !proof.containsKey("lastPointIndex"))
                            fail("Python条件观察点缺失");
                        for (String field : List.of("lastPointIndex", "failurePointIndex")) {
                            Object index = proof.get(field);
                            if (index != null && (!(index instanceof Integer n) || n < 0 || n >= points.size()))
                                fail("Python条件观察点引用无效");
                        }
                        Map<String, Object> definition = map(conditionMetadata.get(entry.getKey()));
                        if (!identities.contains(Objects.toString(definition.get("leftExpressionId"), ""))
                                || definition.containsKey("rightExpressionId")
                                        && !identities.contains(Objects.toString(definition.get("rightExpressionId"), "")))
                            fail("Python条件表达式引用无效");
                        for (Map<String, Object> point : points)
                            for (String side : List.of("left", "right")) {
                                Object ref = point.get(side + "ValueRef");
                                if (ref != null && !Objects.equals(ref, definition.get(side + "ExpressionId")))
                                    fail("Python观察点表达式引用无效");
                            }
                    }
                }
                for (Map.Entry<String, Object> entry : map(row.get("expressionValues")).entrySet()) {
                    Map<String, Object> value = map(entry.getValue());
                    Map<String, Object> definition = metadata.isEmpty() ? value
                            : map(expressionMetadata.get(entry.getKey()));
                    if (!Objects.equals(expressionTypes.get(entry.getKey()), definition.get("dataType"))) {
                        fail("Python结果类型与指标字段类型不一致");
                    }
                    String status = Objects.toString(value.get("status"), "");
                    if (!Set.of("VALID", "MISSING", "INVALID_NUMERIC_VALUE", "INVALID_GEOMETRIC_DOMAIN",
                            "INVALID_GROWTH_DOMAIN").contains(status) || definition.get("outputUnit") == null)
                        fail("Python表达式证据无效");
                    if ("VALID".equals(status)
                            && ("BOOLEAN".equals(definition.get("dataType")) ? !(value.get("value") instanceof Boolean)
                                    : !(value.get("value") instanceof String)))
                        fail("Python有效值必须通过字符串传输");
                    if ("VALID".equals(status) && "NUMBER".equals(definition.get("dataType"))) {
                        try {
                            new java.math.BigDecimal(value.get("value").toString());
                        } catch (RuntimeException ex) {
                            fail("Python有效数值必须为有限十进制数");
                        }
                    }
                }
                // 公共定义只保存在执行上下文中，行级结果使用表达式和序列 ID。
                row.put("targetType", type.getValue());
                row.put("executionId", plan.get("executionId"));
                row.put("effectiveAsOfTime", plan.get("effectiveAsOfTime"));
                row.put("calculationVersion", VERSION);
                row.put("planHash", plan.get("planHash"));
                results.put(code, row);
            }
            if (seen.size() != batch.size())
                fail("Python分析缺少标的结果");
        }
        sharedMetadata.put("series", sharedSeries);
        Map<String, Object> displayMetadata = new LinkedHashMap<>();
        displayMetadata.put("metrics", displayDefinitions);
        displayMetadata.put("metadata", sharedMetadata);
        displayMetadata.put("planHash", plan.get("planHash"));
        displayMetadata.put("calculationVersion", VERSION);
        displayMetadata.put("effectiveAsOfTime", plan.get("effectiveAsOfTime"));
        return new Evaluation(results, displayMetadata, plan.get("executionId").toString());
    }

    /** 复用主数据交易日历，为计算锚点和各 Dataset 的 SQL 读取范围规划日期。 */
    private final class CalendarWindow {
        private static final int MAX_DAYS = 25000;
        private final LocalDateTime asOf;
        private final TreeMap<LocalDate, Map<String, Object>> rows = new TreeMap<>();

        private CalendarWindow(LocalDateTime asOf) {
            this.asOf = asOf;
        }

        private void include(Map<String, Object> expression, Map<String, Object> observation, boolean partial) {
            Map<String, Object> aggregation = map(expression.get("aggregation"));
            Map<String, Object> period = map(expression.get("samplePeriod"));
            if (period.isEmpty())
                period = map(aggregation.get("window"));
            if (period.isEmpty() && observation != null)
                period = map(observation.get("window"));
            if (period.isEmpty())
                return; // 原值的读取范围在 sourceRange 中统一准备。
            String unit = period.get("unit").toString();
            int anchors = observation == null ? ((Number) expression.getOrDefault("displayLength", 1)).intValue()
                    : ((Number) map(observation.get("window")).get("length")).intValue();
            String method = aggregation.get("method").toString();
            int inputs = "NONE".equals(method) ? 1
                    : ((Number) map(aggregation.get("window")).get("length")).intValue() + ("CGR".equals(method) ? 1 : 0);
            LocalDate today = asOf.toLocalDate();
            if ("TRADE_DAY".equals(unit)) {
                // TRADE_BAR 的有效行情回溯仍由 Python 负责，日历只提供预期锚点。
                int count = anchors + ("TRADE_BAR".equals(period.get("basis")) ? 0 : inputs - 1);
                readDates(tradingStart(count), today);
                if ("CGR".equals(method) && "ANNUALIZED".equals(aggregation.get("rateBasis")))
                    readDates(LocalDate.of(today.getYear() - 1, 1, 1), LocalDate.of(today.getYear() - 1, 12, 31));
            } else {
                LocalDate current = periodStart(today, unit);
                LocalDate through = shift(current, unit, 1).minusDays(1);
                readDates(current, through);
                List<LocalDate> open = rows.subMap(current, true, through, true).entrySet().stream()
                        .filter(e -> Integer.valueOf(1).equals(e.getValue().get("is_open"))).map(Map.Entry::getKey).toList();
                boolean complete = !open.isEmpty() && ready(open.get(open.size() - 1));
                boolean started = open.stream().anyMatch(this::ready);
                // 单独展示的价格聚合可能因当前周期无行情而回退，保留上一完成周期的预热范围。
                LocalDate anchor = complete || observation != null && partial && started ? current : shift(current, unit, -1);
                readDates(shift(anchor, unit, -(anchors + inputs - 2)), through);
            }
        }

        /**
         * 合并同一 Dataset 所有表达式及观察窗口的最早依赖日期。
         * Python 只消费这些闭开区间，不再解释冗余期数或推算交易日期。
         */
        private Map<String, Object> sourceRange(Map<String, Object> binding,
                List<Map<String, Object>> expressions, List<MetricConditionGroupRequest> groups) {
            Map<String, Object> temporal = map(binding.get("temporal"));
            Set<String> metricCodes = new HashSet<>();
            for (Map<String, Object> metric : list(binding.get("metrics"))) {
                metricCodes.add(metric.get("metricCode").toString());
            }
            LocalDate start = null;
            for (Map<String, Object> expression : expressions) {
                if (metricCodes.contains(expression.get("metricCode"))) {
                    LocalDate required = sourceStart(expression, null, temporal);
                    start = start == null || required.isBefore(start) ? required : start;
                }
            }
            for (MetricConditionGroupRequest group : groups) {
                for (MetricConditionRequest condition : group.conditions()) {
                    if (condition.observation() == null) {
                        continue;
                    }
                    List<Map<String, Object>> operands = new ArrayList<>();
                    operands.add(map(condition.left()));
                    if (condition.right() != null && "METRIC".equals(condition.right().get("kind"))) {
                        operands.add(map(condition.right().get("expression")));
                    }
                    for (Map<String, Object> expression : operands) {
                        if (metricCodes.contains(expression.get("metricCode"))) {
                            LocalDate required = sourceStart(expression, condition.observation(), temporal);
                            start = start == null || required.isBefore(start) ? required : start;
                        }
                    }
                }
            }
            if (start == null) {
                throw new IllegalArgumentException("Dataset 没有可规划的表达式依赖");
            }
            LocalDate today = asOf.toLocalDate();
            // 日线在 17:30 前不读取当天；其他来源仍由可见时间过滤未发布数据。
            LocalDate end = Boolean.TRUE.equals(temporal.get("dailyClose")) && !ready(today)
                    ? today : today.plusDays(1);
            Map<String, Object> range = new LinkedHashMap<>();
            range.put("startInclusive", start.toString());
            range.put("endExclusive", end.toString());
            if (Boolean.TRUE.equals(temporal.get("availableDateOnly"))
                    && !Boolean.TRUE.equals(temporal.get("dailyClose"))) {
                range.put("availableBefore", today.toString());
            }
            // 停牌和稀疏原值才需要向更早历史回退；所有备用日期仍由 Java 一次冻结。
            List<Map<String, Object>> fallbacks = new ArrayList<>();
            for (int years : List.of(1, 5, 20)) {
                fallbacks.add(Map.of("startInclusive", start.minusYears(years).toString(),
                        "endExclusive", end.toString()));
            }
            range.put("fallbackRanges", fallbacks);
            return range;
        }

        /** 计算初始范围：输入窗口、连续观察/展示预热和来源适用的冗余量均在此处理。 */
        private LocalDate sourceStart(Map<String, Object> expression, Map<String, Object> observation,
                Map<String, Object> temporal) {
            Map<String, Object> aggregation = map(expression.get("aggregation"));
            String method = aggregation.get("method").toString();
            int anchors = observation == null
                    ? ((Number) expression.getOrDefault("displayLength", 1)).intValue()
                    : ((Number) map(observation.get("window")).get("length")).intValue();
            int inputs = "NONE".equals(method) ? 1
                    : ((Number) map(aggregation.get("window")).get("length")).intValue()
                            + ("CGR".equals(method) ? 1 : 0);
            int required = Math.addExact(anchors, inputs - 1);
            Map<String, Object> financial = map(expression.get("financial"));
            if (Boolean.TRUE.equals(temporal.get("financial"))) {
                String report = Objects.toString(financial.get("reportType"), "ANNUAL");
                LocalDate latest = reportEnd(report);
                // 同类财报逐年观察，额外保留一年；单季差分还需同年的上一季度报告。
                LocalDate start = latest.minusYears(required);
                if ("QUARTER".equals(financial.get("valueMode")) && !"Q1".equals(report)) {
                    start = start.minusMonths(3).with(java.time.temporal.TemporalAdjusters.lastDayOfMonth());
                }
                return start;
            }
            Map<String, Object> period = map(expression.get("samplePeriod"));
            if (period.isEmpty()) {
                period = map(aggregation.get("window"));
            }
            if (period.isEmpty() && observation != null) {
                period = map(observation.get("window"));
            }
            String sourceUnit = temporal.get("sourceUnit").toString();
            String unit = Objects.toString(period.get("unit"), sourceUnit);
            int interval = ((Number) temporal.get("sourceInterval")).intValue();
            if (Boolean.TRUE.equals(temporal.get("dailyClose")) && Set.of("DAY", "TRADE_DAY").contains(unit)) {
                // 主数据中的开市日决定起点，停牌标的在 Python 中按具体备用日期补读。
                return tradingStart(required + 20);
            }
            int margin = switch (unit) {
            case "DAY", "TRADE_DAY" -> 30;
            case "WEEK" -> 4;
            case "MONTH" -> 2;
            case "QUARTER", "HALF_YEAR", "YEAR" -> 1;
            default -> 1;
            };
            int periods = Math.multiplyExact(required + margin, interval);
            LocalDate today = asOf.toLocalDate();
            if (Set.of("DAY", "TRADE_DAY").contains(unit)) {
                return today.minusDays(periods);
            }
            if (Set.of("WEEK", "MONTH", "QUARTER", "HALF_YEAR", "YEAR").contains(unit)) {
                // 从本周期起点回溯，同时覆盖未完成周期及之前的完整周期。
                return shift(periodStart(today, unit), unit, -periods);
            }
            // 无采样轴的静态/不规则来源仅允许原值，按有界自然年范围寻找最新可见记录。
            return today.minusYears(periods);
        }

        /** 与执行端固定披露期限一致：同类财报按年观察，保留公告时间可见性过滤。 */
        private LocalDate reportEnd(String report) {
            int month = switch (report) {
            case "Q1" -> 3;
            case "H1" -> 6;
            case "Q3" -> 9;
            case "ANNUAL" -> 12;
            default -> throw new IllegalArgumentException("不支持的财报类型：" + report);
            };
            int year = asOf.getYear();
            while (true) {
                LocalDate deadline = switch (report) {
                case "Q1" -> LocalDate.of(year, 5, 1);
                case "H1" -> LocalDate.of(year, 9, 1);
                case "Q3" -> LocalDate.of(year, 11, 1);
                default -> LocalDate.of(year + 1, 5, 1);
                };
                if (!asOf.isBefore(deadline.atStartOfDay())) {
                    return LocalDate.of(year, month, 1)
                            .with(java.time.temporal.TemporalAdjusters.lastDayOfMonth());
                }
                year--;
            }
        }

        private boolean ready(LocalDate date) {
            return date.isBefore(asOf.toLocalDate()) || date.equals(asOf.toLocalDate())
                    && !asOf.toLocalTime().isBefore(java.time.LocalTime.of(17, 30));
        }

        /** 用真实开市标识及前一交易日链确定第 N 个交易日，不按工作日或固定倍数估算。 */
        private LocalDate tradingStart(int count) {
            LocalDate today = asOf.toLocalDate();
            readDates(today, today);
            Map<String, Object> row = rows.get(today);
            LocalDate end = Integer.valueOf(1).equals(row.get("is_open")) && ready(today) ? today
                    : (LocalDate) row.get("pretrade_date");
            LocalDate start = end.minusDays(count - 1L);
            while (true) {
                readDates(start, end);
                List<LocalDate> open = rows.subMap(start, true, end, true).entrySet().stream()
                        .filter(e -> Integer.valueOf(1).equals(e.getValue().get("is_open"))).map(Map.Entry::getKey).toList();
                if (open.size() >= count)
                    return open.get(open.size() - count);
                int remaining = count - open.size();
                // 尚缺 N 个开市日，至少还需 N 个自然日；跨长假直接使用前一交易日事实。
                start = ((LocalDate) rows.get(start).get("pretrade_date")).minusDays(remaining - 1L);
            }
        }

        /** 通用接口支持 IN 日期筛选，每次至多 200 天；请求内复用已读取日期。 */
        private void readDates(LocalDate start, LocalDate end) {
            LocalDate first = rows.isEmpty() || start.isBefore(rows.firstKey()) ? start : rows.firstKey();
            LocalDate last = rows.isEmpty() || end.isAfter(rows.lastKey()) ? end : rows.lastKey();
            if (java.time.temporal.ChronoUnit.DAYS.between(first, last) >= MAX_DAYS)
                fail("公共交易日历超过读取上限");
            ArrayList<Object> dates = new ArrayList<>();
            for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
                if (!rows.containsKey(date))
                    dates.add(date.toString());
                if (dates.size() == 200) {
                    queryDates(dates);
                    dates.clear();
                }
            }
            if (!dates.isEmpty())
                queryDates(dates);
        }

        private void queryDates(List<Object> dates) {
            PageResult<Map<String, Object>> result = masterData.queryPublished(new PublishedMasterDataQueryRequest(
                    MasterDataType.MARKET_TRADE_CAL, null, Map.of(), Map.of("cal_date", List.copyOf(dates)),
                    List.of(), "cal_date", true, 1, dates.size()));
            if (result == null || result.records() == null || result.records().size() != dates.size())
                fail("MARKET_TRADE_CAL 未完整覆盖所需日期：" + dates.get(0) + " 至 " + dates.get(dates.size() - 1));
            HashSet<String> seen = new HashSet<>();
            for (Map<String, Object> source : result.records()) {
                try {
                    LocalDate date = LocalDate.parse(source.get("cal_date").toString());
                    LocalDate previous = LocalDate.parse(source.get("pretrade_date").toString());
                    int open = new BigDecimal(source.get("is_open").toString()).intValueExact();
                    if (!dates.contains(date.toString()) || !seen.add(date.toString()) || !previous.isBefore(date)
                            || open != 0 && open != 1)
                        throw new IllegalArgumentException("日历日期、开市标识或前一交易日无效");
                    rows.put(date, Map.of("cal_date", date, "is_open", open, "pretrade_date", previous));
                } catch (RuntimeException ex) {
                    fail("MARKET_TRADE_CAL 记录无效：" + ex.getMessage());
                }
            }
        }

        private Map<String, Object> snapshot() {
            // Python 的既有校验要求连续自然日，合并多个窗口及年化区间后补齐中间日期。
            readDates(rows.firstKey(), rows.lastKey());
            try {
                MasterDataValidator.validateCalendar(new ArrayList<>(rows.values()));
            } catch (IllegalArgumentException ex) {
                fail(ex.getMessage());
            }
            return Map.of("typeCode", MasterDataType.MARKET_TRADE_CAL.name(), "rows", rows.values().stream()
                    .map(row -> Map.of("cal_date", row.get("cal_date").toString(), "is_open", row.get("is_open"),
                            "pretrade_date", row.get("pretrade_date").toString())).toList());
        }

        private LocalDate periodStart(LocalDate date, String unit) {
            return switch (unit) {
            case "WEEK" -> date.minusDays(date.getDayOfWeek().getValue() - 1);
            case "MONTH" -> date.withDayOfMonth(1);
            case "QUARTER" -> LocalDate.of(date.getYear(), (date.getMonthValue() - 1) / 3 * 3 + 1, 1);
            case "HALF_YEAR" -> LocalDate.of(date.getYear(), date.getMonthValue() <= 6 ? 1 : 7, 1);
            case "YEAR" -> LocalDate.of(date.getYear(), 1, 1);
            default -> throw new IllegalArgumentException("不支持的行情日历周期：" + unit);
            };
        }

        private LocalDate shift(LocalDate date, String unit, int count) {
            return "WEEK".equals(unit) ? date.plusWeeks(count) : date.plusMonths((long) count * switch (unit) {
            case "MONTH" -> 1;
            case "QUARTER" -> 3;
            case "HALF_YEAR" -> 6;
            case "YEAR" -> 12;
            default -> throw new IllegalArgumentException("不支持的行情日历周期：" + unit);
            });
        }
    }

    /** 校验服务端类型策略和合法周期配对，不再按细分业务语义禁止聚合。 */
    public static void assertCapabilities(Map<String, Object> expression, Map<String, Object> caps) {
        Map<String, Object> financial = map(expression.get("financial"));
        if (!financial.isEmpty()) {
            if (!Boolean.TRUE.equals(caps.get("financial"))
                    || !(caps.get("reportTypes") instanceof Collection<?> reports)
                    || !reports.contains(financial.get("reportType")))
                fail("来源不支持所选财务报告");
        }
        Map<String, Object> aggregation = map(expression.get("aggregation"));
        String method = Objects.toString(aggregation.get("method"), "");
        if (!(caps.get("methods") instanceof Collection<?> methods) || !methods.contains(method)) {
            fail("字段类型和指标语义不支持该聚合方法");
        }
        Map<String, Object> window = map(aggregation.get("window"));
        if (window.isEmpty()) {
            window = map(expression.get("samplePeriod"));
        }
        if (!window.isEmpty()) {
            assertPeriod(window, caps);
            if (!financial.isEmpty()
                    && (!"YEAR".equals(window.get("unit")) || !"REPORT_PERIOD".equals(window.get("basis"))))
                fail("财务指标按同类报告逐年计算");
        }
        if ("GEO_AVG".equals(method) && (!(caps.get("geometricModes") instanceof Collection<?> modes)
                || !modes.contains(aggregation.get("geometricMode")))) {
            fail("指标语义不支持该几何均值模式");
        }
    }

    /** 单位与依据必须属于同一合法配对，避免两个独立列表生成错误组合。 */
    private static void assertPeriod(Map<String, Object> window, Map<String, Object> caps) {
        if (list(caps.get("periods")).stream()
                .noneMatch(period -> Objects.equals(period.get("unit"), window.get("unit"))
                        && period.get("bases") instanceof Collection<?> bases && bases.contains(window.get("basis")))) {
            fail("数据集来源频率不支持该周期");
        }
    }

    /** 除聚合能力外，还需验证连续观察频率与表达式采样轴兼容。 */
    public static void assertObservation(Map<String, Object> expression, Map<String, Object> observation,
            Map<String, Object> caps) {
        assertCapabilities(expression, caps);
        assertObservationPeriod(expression, observation, caps);
    }

    private static void assertObservationPeriod(Map<String, Object> expression, Map<String, Object> observation,
            Map<String, Object> caps) {
        if (observation == null)
            return;
        Map<String, Object> window = map(observation.get("window"));
        assertPeriod(window, caps);
        Map<String, Object> sample = map(map(expression.get("aggregation")).get("window"));
        if (sample.isEmpty())
            sample = map(expression.get("samplePeriod"));
        if (!sample.isEmpty() && (!Objects.equals(sample.get("unit"), window.get("unit"))
                || !(Objects.equals(sample.get("basis"), window.get("basis"))
                        || "TRADE_BAR".equals(sample.get("basis")) && "CALENDAR".equals(window.get("basis")))))
            fail("观察与采样周期不一致");
    }

    /** 按表达式实例 ID 提取展示值，支持同一指标的多个聚合结果并存。 */
    public static Map<String, Object> values(Map<String, Object> result) {
        LinkedHashMap<String, Object> values = new LinkedHashMap<String, Object>();
        map(result.get("expressionValues")).forEach((id, v) -> values.put(id, map(v).get("value")));
        return values;
    }

    private static void fail(String message) {
        throw new BusinessException(40001, message);
    }
}
