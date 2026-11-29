package com.exchange.platform.analytics.service;

import java.util.List;

import com.exchange.platform.analytics.api.request.MetricQueryRequest;
import com.exchange.platform.analytics.api.response.MetricValueView;

/** 面向后续筛选、排行和对比页面的统一指标读取入口。 */
public interface MetricValueQueryService {
    /**
     * 根据不同的应用指标，按数据集分组查询指标值；每个指标值对应一个标的的一个指标值，所以多个指标值会出现重复的标的。
     */
    List<MetricValueView> queryMetricValues(MetricQueryRequest request);
}
