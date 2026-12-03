package com.exchange.platform.analytics.api.request;

import javax.validation.constraints.NotBlank;

/** 单个排行键；列表顺序即排序优先级。 */
public record RankingRuleRequest(
        @javax.validation.Valid MetricExpressionRequest expression,
        String sortDirection,
        Integer priority) {
}
