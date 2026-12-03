package com.exchange.platform.analytics.api.request;
public record ComparisonRowRequest(String rowId, String rowType,
        MetricExpressionRequest expression, MetricConditionRequest condition) {}
