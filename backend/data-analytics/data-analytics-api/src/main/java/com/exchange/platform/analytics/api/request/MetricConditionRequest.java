package com.exchange.platform.analytics.api.request;

import javax.validation.constraints.NotBlank;

/**
 * 单个指标筛选条件。IN/NOT_IN 使用数组，其他比较使用单值。
 * nextOperator 连接下一条件，组内 AND 优先于 OR；最后一项必须为空。
 */
public record MetricConditionRequest(
    @NotBlank String id,
    @javax.validation.Valid MetricExpressionRequest left,
    @NotBlank(message = "比较操作符不能为空") String operator,
    java.util.Map<String, Object> right,
    java.util.Map<String, Object> observation,
    String nextOperator
) {}
