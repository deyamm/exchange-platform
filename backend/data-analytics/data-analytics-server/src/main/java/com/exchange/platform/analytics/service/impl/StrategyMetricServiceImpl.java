package com.exchange.platform.analytics.service.impl;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import org.springframework.stereotype.Service;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.analytics.mapper.MetricMapper;
import com.exchange.platform.analytics.service.StrategyMetricService;
import com.exchange.platform.analytics.service.support.MetricCapabilityResolver;
import com.exchange.platform.collection.api.enums.DatasetStatus;
import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Reuses CAP-04/06/08; no S facts, SQL compilation or market evaluation in A. */
@Service
public class StrategyMetricServiceImpl implements StrategyMetricService {
    private final MetricMapper metrics;
    private final CollectionDatasetMetadataClient datasets;
    private final ObjectMapper json;

    /** Uses existing A metadata and M execution-binding adapters. */
    public StrategyMetricServiceImpl(MetricMapper metrics, CollectionDatasetMetadataClient datasets, ObjectMapper json) {
        this.metrics = metrics;
        this.datasets = datasets;
        this.json = json;
    }

    /** Resolve twice around the M read to reject a concurrent metric-definition edit. */
    @Override
    public JsonNode resolve(List<String> codes) {
        if (codes == null || codes.isEmpty() || codes.size() > 200
                || codes.stream().anyMatch(code -> code == null || !code.matches("[A-Za-z0-9_.-]{1,100}"))) {
            throw new BusinessException(40001, "指标编码须为有界逻辑身份列表");
        }
        List<String> ordered = new TreeSet<>(codes).stream().toList();
        List<AppMetric> definitions = read(ordered);
        var bindings = datasets.getDatasetsForMetricExecution(definitions.stream().map(AppMetric::getDatasetCode).distinct().toList());
        ObjectNode result = json.createObjectNode();
        for (AppMetric metric : definitions) {
            var binding = bindings.get(metric.getDatasetCode());
            if (metric.getStatus() != CommonStatus.ENABLED || binding == null || binding.getDatasetStatus() != DatasetStatus.ENABLED
                    || binding.getDefinitionIdentity() == null
                    || !"ENABLED".equals(binding.getDefinitionIdentity().get("sourceStatus"))
                    || binding.getAssetType() == null || !binding.getAssetType().getValue().equals(metric.getTargetType())
                    || binding.getFields() == null || binding.getFields().get(metric.getFieldCode()) == null) {
                throw new BusinessException(40001, "指标或来源停用、缺失、资产不匹配");
            }
            Map<String, Object> capabilities = MetricCapabilityResolver.resolve(metric, binding);
            if (!Objects.equals(capabilities.get("dataType"), "NUMBER")) {
                throw new BusinessException(40001, "策略数值条件和分配只接受数值指标");
            }
            ObjectNode item = result.putObject(metric.getMetricCode());
            item.set("definition", json.valueToTree(metric));
            item.set("binding", json.valueToTree(binding));
            item.set("capabilities", json.valueToTree(capabilities));
            item.set("temporal", json.valueToTree(MetricCapabilityResolver.temporal(binding)));
            item.put("historicalCoverage", "UNVERIFIED");
        }
        if (!json.valueToTree(definitions).equals(json.valueToTree(read(ordered)))) {
            throw new BusinessException(40901, "指标定义解析期间变化，请重试");
        }
        return result;
    }

    /** Bounded exact lookup, deterministic ordering for semantic comparison. */
    private List<AppMetric> read(List<String> codes) {
        List<AppMetric> found = metrics.selectList(new LambdaQueryWrapper<AppMetric>().in(AppMetric::getMetricCode, codes)
            .orderByAsc(AppMetric::getMetricCode));
        if (found.size() != codes.size()) {
            throw new BusinessException(40001, "指标定义缺失");
        }
        return found;
    }
}
