package com.exchange.platform.analytics.api.request;

/** 一个独立指标项目，可在表达式中指定聚合及展示长度。 */
public record ComparisonRowRequest(String rowId, MetricExpressionRequest expression) {
}
