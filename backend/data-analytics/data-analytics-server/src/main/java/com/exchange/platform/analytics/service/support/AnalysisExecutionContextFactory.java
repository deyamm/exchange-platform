package com.exchange.platform.analytics.service.support;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.stereotype.Component;
import com.exchange.platform.analytics.api.response.AnalysisExecutionContextView;
import com.exchange.platform.analytics.api.response.TargetScopeOptionView;
import com.exchange.platform.analytics.api.request.TargetScopeRequest;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.analytics.api.response.TargetScopeOptionsView;

/** Builds immutable metadata for the temporary result cache; execution never writes to the database. */
@Component
public class AnalysisExecutionContextFactory {
    private final AnalysisParameterCodec codec;
    private final MarketTargetService targets;
    public AnalysisExecutionContextFactory(AnalysisParameterCodec codec, MarketTargetService targets) {
        this.codec = codec;
        this.targets = targets;
    }

    public AnalysisExecutionContextView create(Object request, List<String> resolvedCodes,
            MetricAnalysisService.Evaluation evaluation) {
        Map<String, Object> params = codec.map(request);
        Map<String, Object> metadata = new LinkedHashMap<>(evaluation.displayMetadata());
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
                        "index", options.getIndex() == null ? List.<TargetScopeOptionView>of() : options.getIndex(),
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
                case "INDEX" -> "指数";
                case "WATCH_GROUP" -> "关注分组";
                case "INDEX_TYPE" -> "指数类型";
                default -> "发布方";
            });
        }
        AnalysisExecutionContextView context = new AnalysisExecutionContextView();
        context.setSchemaVersion(2);
        context.setExecutionId(evaluation.executionId());
        context.setExecutedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS));
        context.setRequest(request); context.setDisplayMetadata(metadata);
        context.setResolvedScope(Map.of("targetCodes", resolvedCodes, "count", resolvedCodes.size()));
        return context;
    }
}
