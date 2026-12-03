package com.exchange.platform.analytics.service.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.request.MetricQueryRequest;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.analytics.mapper.MetricMapper;
import com.exchange.platform.analytics.service.MetricValueQueryService;
import com.exchange.platform.analytics.service.support.CollectionDatasetMetadataClient;
import com.exchange.platform.collection.api.enums.DatasetStatus;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.DatasetMetricValueQuery;
import com.exchange.platform.data.client.dto.MetricFieldQuery;
import com.exchange.platform.data.client.dto.MetricValue;

/**
 * 负责 AppMetric 到 Dataset 的受控解析和按 Dataset 聚合；不直接访问物理数据表，
 * 也不会执行跨 Dataset JOIN。
 */
@Service
public class MetricValueQueryServiceImpl implements MetricValueQueryService {

    private static final Logger log = LoggerFactory.getLogger(MetricValueQueryServiceImpl.class);

    private final MetricMapper metricMapper;
    private final CollectionDatasetMetadataClient datasetMetadataClient;
    private final DataServiceClient dataServiceClient;
    private final com.exchange.platform.analytics.service.support.MetricAnalysisService analysis;

    public MetricValueQueryServiceImpl(MetricMapper metricMapper, CollectionDatasetMetadataClient datasetMetadataClient, DataServiceClient dataServiceClient) {
        this.metricMapper = metricMapper;
        this.datasetMetadataClient = datasetMetadataClient;
        this.dataServiceClient = dataServiceClient;
        this.analysis = new com.exchange.platform.analytics.service.support.MetricAnalysisService(metricMapper, datasetMetadataClient, dataServiceClient);
    }

    @Override
    public Map<String,Object> temporalCapabilities(String metricCode) {
        AppMetric metric = metricMapper.selectOne(new LambdaQueryWrapper<AppMetric>().eq(AppMetric::getMetricCode,metricCode));
        if(metric==null || metric.getStatus()!=CommonStatus.ENABLED) throw new BusinessException(40001,"指标不可用");
        var binding=datasetMetadataClient.getDatasetsForMetricExecution(List.of(metric.getDatasetCode())).get(metric.getDatasetCode());
        if(binding==null) throw new BusinessException(40001,"指标来源不可用");
        var caps=com.exchange.platform.analytics.service.support.MetricAnalysisService.map(binding.getTemporalCapabilities());
        var fields=com.exchange.platform.analytics.service.support.MetricAnalysisService.map(caps.get("fields"));
        caps=com.exchange.platform.analytics.service.support.MetricAnalysisService.effectiveCapabilities(caps,com.exchange.platform.analytics.service.support.MetricAnalysisService.map(fields.get(metric.getFieldCode())));
        var visible=new LinkedHashMap<String,Object>();
        for(String key:List.of("units","bases","methods","valueBasis","valueKind","outputUnit","growthChain","valueScale","defaultUnit","defaultBasis")) if(caps.containsKey(key)) visible.put(key,caps.get(key));
        visible.putIfAbsent("methods",List.of("NONE")); return visible;
    }

    @Override
    public Map<String,Map<String,Object>> evaluate(com.exchange.platform.common.core.enums.MarketAssetType type,
            List<String> targets, List<com.exchange.platform.analytics.api.request.MetricExpressionRequest> expressions,
            List<com.exchange.platform.analytics.api.request.MetricConditionGroupRequest> groups, String groupOperator,
            java.time.LocalDateTime asOf, Integer schemaVersion, String detailLevel, String endPeriod) {
        return analysis.evaluate(type, targets, expressions, groups, groupOperator, asOf, schemaVersion, detailLevel, endPeriod);
    }

    /**
     * 根据不同的应用指标，按数据集分组查询指标值；每个指标值对应一个标的的一个指标值，所以多个指标值会出现重复的标的。
     */
    @Override
    @Transactional(readOnly = true)
    public List<MetricValueView> queryMetricValues(MetricQueryRequest request) {
        var expressions = normalizeCodes(request.metricCodes(), "指标编码").stream()
            .map(code -> com.exchange.platform.analytics.service.support.MetricAnalysisService.raw(code, code)).toList();
        var results = evaluate(request.targetType(), normalizeCodes(request.targetCodes(), "标的编码"), expressions,
                List.of(), "AND", request.asOfTime(), 2, "SUMMARY", null);
        var values = new ArrayList<MetricValueView>();
        results.forEach((target, result) -> expressions.forEach(exp -> {
            var value = com.exchange.platform.analytics.service.support.MetricAnalysisService.map(
                com.exchange.platform.analytics.service.support.MetricAnalysisService.map(result.get("expressionValues")).get(exp.id()));
            var view = new MetricValueView(); view.setTargetType(request.targetType().getValue());
            view.setTargetCode(target); view.setMetricCode(exp.metricCode()); view.setValue(value.get("value"));
            view.setDataTime((String) value.get("periodKey")); values.add(view);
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
