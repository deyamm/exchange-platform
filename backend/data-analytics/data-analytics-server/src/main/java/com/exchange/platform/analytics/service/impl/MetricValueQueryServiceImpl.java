package com.exchange.platform.analytics.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.request.MetricConditionGroupRequest;
import com.exchange.platform.analytics.api.request.MetricExpressionRequest;
import com.exchange.platform.analytics.api.request.MetricQueryRequest;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.analytics.mapper.MetricMapper;
import com.exchange.platform.analytics.service.MetricValueQueryService;
import com.exchange.platform.analytics.service.support.MetricAnalysisService;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;

/**
 * 负责 AppMetric 到 Dataset 的受控解析和按 Dataset 聚合；不直接访问物理数据表， 也不会执行跨 Dataset JOIN。
 */
@Service
public class MetricValueQueryServiceImpl implements MetricValueQueryService {

    private static final Logger log = LoggerFactory.getLogger(MetricValueQueryServiceImpl.class);

    private final MetricMapper metricMapper;
    private final CollectionDatasetMetadataClient datasetMetadataClient;
    private final MetricAnalysisService analysis;
    private final com.exchange.platform.analytics.service.MasterDataService masterData;

    public MetricValueQueryServiceImpl(MetricMapper metricMapper, CollectionDatasetMetadataClient datasetMetadataClient,
            DataServiceClient dataServiceClient, com.exchange.platform.analytics.service.MasterDataService masterData) {
        this.masterData = masterData;
        this.metricMapper = metricMapper;
        this.datasetMetadataClient = datasetMetadataClient;
        this.analysis = new MetricAnalysisService(metricMapper, datasetMetadataClient, dataServiceClient, masterData);
    }

    /** 合并 Dataset 与字段时间能力，仅返回编辑器需要的公开选项和数值口径。 */
    @Override
    public Map<String, Object> temporalCapabilities(String metricCode) {
        AppMetric metric = metricMapper
                .selectOne(new LambdaQueryWrapper<AppMetric>().eq(AppMetric::getMetricCode, metricCode));
        if (metric == null || metric.getStatus() != CommonStatus.ENABLED)
            throw new BusinessException(40001, "指标不可用");
        MetricDatasetExecutionView binding = datasetMetadataClient.getDatasetsForMetricExecution(List.of(metric.getDatasetCode()))
                .get(metric.getDatasetCode());
        if (binding == null)
            throw new BusinessException(40001, "指标来源不可用");
        Map<String, Object> capabilities = com.exchange.platform.analytics.service.support.MetricCapabilityResolver.resolve(metric,
                binding);
        if (binding.getTemporalMetadata() != null && "MARKET".equals(binding.getTemporalMetadata().getCategory())
                && "DAY".equals(binding.getTemporalMetadata().getUnit())
                && masterData.publishedTypes(null).stream().noneMatch(view -> view
                        .typeCode() == com.exchange.platform.analytics.api.enums.MasterDataType.MARKET_TRADE_CAL)) {
            capabilities.put("periods", List.of());
            capabilities.remove("defaultPeriod");
        }
        return capabilities;
    }

    @Override
    public Map<String, Map<String, Object>> evaluate(MarketAssetType type, List<String> targets,
            List<MetricExpressionRequest> expressions, List<MetricConditionGroupRequest> groups, String groupOperator,
            java.time.LocalDateTime asOf, Integer schemaVersion, String detailLevel) {
        return analysis.evaluate(type, targets, expressions, groups, groupOperator, asOf, schemaVersion, detailLevel);
    }

    /**
     * 根据不同的应用指标，按数据集分组查询指标值；每个指标值对应一个标的的一个指标值，所以多个指标值会出现重复的标的。
     */
    @Override
    @Transactional(readOnly = true)
    public List<MetricValueView> queryMetricValues(MetricQueryRequest request) {
        // 普通指标查询也走共享计算路径，保持截至时间及版本可见性语义一致。
        List<MetricExpressionRequest> expressions = normalizeCodes(request.metricCodes(), "指标编码").stream()
                .map(code -> MetricAnalysisService.raw(code, code)).toList();
        Map<String, Map<String, Object>> results = evaluate(request.targetType(), normalizeCodes(request.targetCodes(), "标的编码"), expressions,
                List.of(), "AND", request.asOfTime(), 2, "SUMMARY");
        ArrayList<MetricValueView> values = new ArrayList<MetricValueView>();
        results.forEach((target, result) -> expressions.forEach(exp -> {
            Map<String, Object> value = MetricAnalysisService
                    .map(MetricAnalysisService.map(result.get("expressionValues")).get(exp.id()));
            MetricValueView view = new MetricValueView();
            view.setTargetType(request.targetType().getValue());
            view.setTargetCode(target);
            view.setMetricCode(exp.metricCode());
            view.setValue(value.get("value"));
            view.setDataTime((String) value.get("periodKey"));
            values.add(view);
        }));
        return values;
    }

    private List<String> normalizeCodes(List<String> codes, String label) {
        if (codes == null) {
            throw new BusinessException(40001, label + "不能为空");
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String code : codes) {
            if (!StringUtils.hasText(code)) {
                throw new BusinessException(40001, label + "不能为空");
            }
            unique.add(code.trim());
        }
        if (unique.isEmpty()) {
            throw new BusinessException(40001, label + "不能为空");
        }
        return new ArrayList<>(unique);
    }

}
