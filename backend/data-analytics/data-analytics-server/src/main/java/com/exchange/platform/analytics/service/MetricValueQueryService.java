package com.exchange.platform.analytics.service;

import java.util.List;

import com.exchange.platform.analytics.api.request.MetricQueryRequest;
import com.exchange.platform.analytics.api.response.MetricValueView;

/** 面向后续筛选、排行和对比页面的统一指标读取入口。 */
public interface MetricValueQueryService {
    /** 查询编辑器可见的有效时间能力，不暴露 Dataset 物理定位。 */
    java.util.Map<String, Object> temporalCapabilities(String metricCode);
    /** 共享 V2 执行入口，按标的返回表达式值、条件三态结论及计算证据。 */
    java.util.Map<String, java.util.Map<String, Object>> evaluate(
            com.exchange.platform.common.core.enums.MarketAssetType type, java.util.List<String> targets,
            java.util.List<com.exchange.platform.analytics.api.request.MetricExpressionRequest> expressions,
            java.util.List<com.exchange.platform.analytics.api.request.MetricConditionGroupRequest> groups,
            String groupOperator, java.time.LocalDateTime asOf, Integer schemaVersion, String detailLevel,
            String endPeriod);
    /**
     * 根据不同的应用指标，按数据集分组查询指标值；每个指标值对应一个标的的一个指标值，所以多个指标值会出现重复的标的。
     */
    List<MetricValueView> queryMetricValues(MetricQueryRequest request);
}
