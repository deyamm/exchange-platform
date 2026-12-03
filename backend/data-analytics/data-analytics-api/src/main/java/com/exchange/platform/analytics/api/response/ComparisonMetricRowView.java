package com.exchange.platform.analytics.api.response;

import java.util.Map;

import lombok.Data;

@Data
public class ComparisonMetricRowView {
    private String rowId;
    private String rowType;
    private String metricCode;
    /** 以标的编码为键保存各标的的完整分析证据。 */
    private Map<String, Object> analysis;
    private String metricName;
    private String unit;
    private Map<String, Object> values;
    private Map<String, String> dataTimes;
}
