package com.exchange.platform.analytics.service.support;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.response.AnalysisExecutionContextView;
import com.exchange.platform.analytics.entity.AnalysisExecution;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.analytics.mapper.AnalysisExecutionMapper;
import com.exchange.platform.analytics.mapper.MetricMapper;
import com.exchange.platform.analytics.api.request.TargetScopeRequest;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;

/** The only producer of persistent execution IDs and timestamps. No remote computation runs in its write transaction. */
@Component
public class AnalysisExecutionStore {
    private final AnalysisExecutionMapper mapper;
    private final MetricMapper metrics;
    private final AnalysisParameterCodec codec;
    private final CollectionDatasetMetadataClient datasets;
    private final MarketTargetService targets;
    private final TransactionTemplate transaction;
    public AnalysisExecutionStore(AnalysisExecutionMapper mapper, MetricMapper metrics, AnalysisParameterCodec codec,
            CollectionDatasetMetadataClient datasets, MarketTargetService targets, PlatformTransactionManager manager) {
        this.mapper = mapper; this.metrics = metrics; this.codec = codec;
        this.datasets = datasets; this.targets = targets;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public AnalysisExecution create(ResultType type, Object request, Object payload, List<String> resolvedCodes,
            List<String> metricCodes, long count) {
        var params = codec.map(request);
        Map<String, Object> metadata = new LinkedHashMap<>();
        Map<String, Object> definitions = new LinkedHashMap<>();
        if (!metricCodes.isEmpty()) {
            var metricDefinitions = metrics.selectList(new LambdaQueryWrapper<AppMetric>().in(AppMetric::getMetricCode, metricCodes));
            var bindings = datasets.getDatasetsForMetricConfiguration(metricDefinitions.stream().map(AppMetric::getDatasetCode)
                    .filter(Objects::nonNull).distinct().toList());
            for (AppMetric metric : metricDefinitions) {
                Map<String, Object> definition = new LinkedHashMap<>();
                definition.put("metricCode", metric.getMetricCode()); definition.put("metricName", metric.getMetricName());
                definition.put("unit", metric.getUnit()); definition.put("targetType", metric.getTargetType());
                var binding = bindings.get(metric.getDatasetCode());
                if (binding != null && binding.getFields() != null) binding.getFields().stream()
                        .filter(field -> Objects.equals(field.getFieldCode(), metric.getFieldCode())).findFirst()
                        .ifPresent(field -> definition.put("valueType", field.getFieldType()));
                definitions.put(metric.getMetricCode(), definition);
            }
        }
        for (String code : metricCodes) definitions.putIfAbsent(code, Map.of("metricCode", code, "metricName", code + "（未记录）"));
        metadata.put("metrics", definitions); metadata.put("targetType", params.get("targetType"));
        metadata.put("targetScope", params.get("targetScope"));
        if (params.get("targetScope") != null) {
            var scope = codec.read(codec.write(params.get("targetScope")), TargetScopeRequest.class);
            if (!"ALL".equals(scope.scopeType())) {
                var options = targets.getScopeOptions(scope.targetType());
                if (options != null) {
                    Map<String, Object> selected = new LinkedHashMap<>();
                    var values = scope.scopeValues() == null ? List.<String>of() : scope.scopeValues();
                    var lists = Map.of("board", options.getBoard() == null ? List.<com.exchange.platform.analytics.api.response.TargetScopeOptionView>of() : options.getBoard(),
                            "watchGroup", options.getWatchGroup() == null ? List.<com.exchange.platform.analytics.api.response.TargetScopeOptionView>of() : options.getWatchGroup(),
                            "indexType", options.getIndexType() == null ? List.<com.exchange.platform.analytics.api.response.TargetScopeOptionView>of() : options.getIndexType(),
                            "publisher", options.getPublisher() == null ? List.<com.exchange.platform.analytics.api.response.TargetScopeOptionView>of() : options.getPublisher());
                    lists.forEach((key, items) -> selected.put(key, items.stream().filter(item -> values.contains(item.getCode())).toList()));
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
        var now = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS);
        AnalysisExecution execution = new AnalysisExecution().setExecutionId(UUID.randomUUID().toString().replace("-", ""))
                .setResultType(type.getValue()).setTargetType(String.valueOf(params.get("targetType"))).setSchemaVersion(2)
                .setResolvedScopeJson(codec.write(Map.of("targetCodes", resolvedCodes, "count", resolvedCodes.size())))
                .setDisplayMetadataJson(codec.write(metadata)).setResultPayloadJson(codec.write(payload))
                .setResultCount(count).setExecutedAt(now).setCreatedAt(now);
        codec.encodeRequest(execution, request);
        // Metadata HTTP reads and JSON encoding complete before the short write transaction.
        return transaction.execute(status -> { mapper.insert(execution); return execution; });
    }
    public AnalysisExecution find(ResultType type, String id) {
        if (id == null || !id.matches("[a-f0-9]{32}")) throw new BusinessException(40001, "查询结果标识无效");
        return mapper.selectOne(new LambdaQueryWrapper<AnalysisExecution>().eq(AnalysisExecution::getExecutionId, id)
                .eq(AnalysisExecution::getResultType, type.getValue()));
    }
    public AnalysisExecution require(ResultType type, String id) {
        AnalysisExecution execution = find(type, id);
        if (execution == null) throw new BusinessException(41001, "执行记录不存在，无法恢复本次结果");
        return execution;
    }
    public AnalysisExecutionContextView context(AnalysisExecution execution, Class<?> requestType) {
        AnalysisExecutionContextView view = new AnalysisExecutionContextView();
        view.setSchemaVersion(2); view.setExecutionId(execution.getExecutionId()); view.setExecutedAt(execution.getExecutedAt());
        view.setRequest(codec.request(execution, requestType)); view.setDisplayMetadata(codec.readMap(execution.getDisplayMetadataJson()));
        view.setResolvedScope(codec.readMap(execution.getResolvedScopeJson()));
        return view;
    }
    public <Q, R> AnalysisResultCache.CachedResult<Q, R> all(ResultType type, String id, Class<Q> requestType, Class<R> rowType) {
        var execution = require(type, id);
        return new AnalysisResultCache.CachedResult<>(codec.request(execution, requestType), execution.getExecutedAt(),
                execution.getResultCount(), codec.rows(execution, rowType));
    }
}
