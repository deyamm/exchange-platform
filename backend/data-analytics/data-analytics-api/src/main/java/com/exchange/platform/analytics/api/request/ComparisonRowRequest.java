package com.exchange.platform.analytics.api.request;
/** 对比行以 rowId 标识；VALUE 仅携带 expression，CONDITION 仅携带 condition。 */
public record ComparisonRowRequest(
        String rowId,
        String rowType,
        MetricExpressionRequest expression,
        MetricConditionRequest condition) {
}
