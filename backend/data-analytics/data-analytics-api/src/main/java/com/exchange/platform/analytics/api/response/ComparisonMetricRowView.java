package com.exchange.platform.analytics.api.response;

import java.util.Map;

import lombok.Data;

/** 一个指标项目在某个观察期的横向数值行。 */
@Data
public class ComparisonMetricRowView {
    private String periodKey;
    private Map<String, Object> details;
    private String rowId;
    private String metricCode;
    /** 以标的编码为键保存各标的的完整分析证据。 */
    private Map<String, Object> analysis;
    private String metricName;
    private String unit;
    private Map<String, Object> values;
    private Map<String, String> dataTimes;
}
