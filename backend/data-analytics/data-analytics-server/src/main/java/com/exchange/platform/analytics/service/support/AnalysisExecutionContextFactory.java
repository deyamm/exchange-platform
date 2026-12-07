package com.exchange.platform.analytics.service.support;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.stereotype.Component;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.response.AnalysisExecutionContextView;
import com.exchange.platform.analytics.api.response.TargetScopeOptionView;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.api.request.TargetScopeRequest;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.analytics.mapper.MetricMapper;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.analytics.api.response.TargetScopeOptionsView;
import com.exchange.platform.collection.api.response.execution.MetricDatasetConfigView;

/** Builds immutable metadata for the temporary result cache; execution never writes to the database. */
@Component
public class AnalysisExecutionContextFactory {
    private final MetricMapper metrics;
    private final AnalysisParameterCodec codec;
    private final CollectionDatasetMetadataClient datasets;
    private final MarketTargetService targets;
    public AnalysisExecutionContextFactory(MetricMapper metrics, AnalysisParameterCodec codec,
            CollectionDatasetMetadataClient datasets, MarketTargetService targets) {
        this.metrics = metrics;
        this.codec = codec;
        this.datasets = datasets;
        this.targets = targets;
    }
    /** 把同次分析的执行身份和计算元数据写入上下文，供分页、保存与回放共用。 */
    public static void attachEvaluation(AnalysisExecutionContextView context,
            Map<String, Map<String, Object>> results) {
        if (results.isEmpty())
            return;
        Map<String, Object> first = results.values().iterator().next();
        context.setExecutionId(Objects.toString(first.get("executionId"), context.getExecutionId()));
        LinkedHashMap<String, Object> metadata = new LinkedHashMap<>(context.getDisplayMetadata());
        for (String key : List.of("planHash", "calculationVersion", "effectiveAsOfTime", "evidence"))
            if (first.get(key) != null)
                metadata.put(key, first.get(key));
        context.setDisplayMetadata(metadata);
    }
    public AnalysisExecutionContextView create(Object request, List<String> resolvedCodes, List<String> metricCodes) {
        Map<String, Object> params = codec.map(request);
        Map<String, Object> metadata = new LinkedHashMap<>();
        Map<String, Object> definitions = new LinkedHashMap<>();
        if (!metricCodes.isEmpty()) {
            List<AppMetric> metricDefinitions = metrics.selectList(new LambdaQueryWrapper<AppMetric>().in(AppMetric::getMetricCode, metricCodes));
            Map<String, MetricDatasetConfigView> bindings = datasets.getDatasetsForMetricConfiguration(metricDefinitions.stream().map(AppMetric::getDatasetCode)
                    .filter(Objects::nonNull).distinct().toList());
            for (AppMetric metric : metricDefinitions) {
                Map<String, Object> definition = new LinkedHashMap<>();
                definition.put("metricCode", metric.getMetricCode()); definition.put("metricName", metric.getMetricName());
                definition.put("semanticType", metric.getSemanticType());
                definition.put("unit", metric.getUnit()); definition.put("targetType", metric.getTargetType());
                MetricDatasetConfigView binding = bindings.get(metric.getDatasetCode());
                if (binding != null && binding.getFields() != null) binding.getFields().stream()
                        .filter(field -> Objects.equals(field.getFieldCode(), metric.getFieldCode())).findFirst()
                        .ifPresent(field -> definition.put("valueType", field.getFieldType()));
                definitions.put(metric.getMetricCode(), definition);
            }
        }
        for (String code : metricCodes) 
            definitions.putIfAbsent(code, Map.of("metricCode", code, "metricName", code + "（未记录）"));
        metadata.put("metrics", definitions); 
        metadata.put("targetType", params.get("targetType"));
        metadata.put("targetScope", params.get("targetScope"));
        if (params.get("targetScope") != null) {
            TargetScopeRequest scope = codec.read(codec.write(params.get("targetScope")), TargetScopeRequest.class);
            if (!"ALL".equals(scope.scopeType())) {
                TargetScopeOptionsView options = targets.getScopeOptions(scope.targetType());
                if (options != null) {
                    Map<String, Object> selected = new LinkedHashMap<>();
                    List<String> values = scope.scopeValues() == null ? List.<String>of() : scope.scopeValues();
                    Map<String, List<TargetScopeOptionView>> lists = Map.of(
                        "board", options.getBoard() == null ? List.<TargetScopeOptionView>of() : options.getBoard(),
                        "watchGroup", options.getWatchGroup() == null ? List.<TargetScopeOptionView>of() : options.getWatchGroup(),
                        "indexType", options.getIndexType() == null ? List.<TargetScopeOptionView>of() : options.getIndexType(),
                        "publisher", options.getPublisher() == null ? List.<TargetScopeOptionView>of() : options.getPublisher());
                    lists.forEach(
                        (key, items) -> selected.put(key, items.stream().filter(item -> values.contains(item.getCode())).toList())
                    );
                    metadata.put("scopeOptions", selected);
                }
            }
            metadata.put("scopeName", switch (scope.scopeType()) {
                case "ALL" -> scope.targetType() == MarketAssetType.STOCK ? "全部股票" : "全部指数";
                case "BOARD" -> "板块";
                case "WATCH_GROUP" -> "关注分组";
                case "INDEX_TYPE" -> "指数类型";
                default -> "发布方";
            });
        }
        AnalysisExecutionContextView context = new AnalysisExecutionContextView();
        context.setSchemaVersion(2);
        context.setExecutionId(UUID.randomUUID().toString().replace("-", ""));
        context.setExecutedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS));
        context.setRequest(request); context.setDisplayMetadata(codec.readMap(codec.write(metadata)));
        context.setResolvedScope(Map.of("targetCodes", resolvedCodes, "count", resolvedCodes.size()));
        return context;
    }
}
