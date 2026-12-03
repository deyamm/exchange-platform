package com.exchange.platform.analytics.api.request;

import javax.validation.constraints.NotBlank;

/**
 * 共享 V2 条件：左侧为表达式；右侧为 CONSTANT 常量或 METRIC 表达式。
 * IN/NOT_IN 使用常量数组，空值判断无右操作数；observation 可要求连续窗口全部满足。
 * nextOperator 连接下一条件，组内 AND 优先于 OR；最后一项必须为空。
 */
public record MetricConditionRequest(
        @NotBlank String id,
        @javax.validation.Valid MetricExpressionRequest left,
        @NotBlank(message = "比较操作符不能为空") String operator,
        java.util.Map<String, Object> right,
        java.util.Map<String, Object> observation,
        String nextOperator) {
}
