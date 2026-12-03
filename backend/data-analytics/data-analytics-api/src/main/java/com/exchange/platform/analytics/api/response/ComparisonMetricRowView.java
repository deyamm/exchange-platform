package com.exchange.platform.analytics.api.response;

import java.util.Map;

import lombok.Data;

@Data
public class ComparisonMetricRowView {
    private String rowId;
    private String rowType;
    private String metricCode;
    private Map<String, Object> analysis;
    private String metricName;
    private String unit;
    private Map<String, Object> values;
    private Map<String, String> dataTimes;
}
