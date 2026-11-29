package com.exchange.platform.analytics.api.request;

import java.util.List;

import javax.validation.Valid;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;

/** 对应页面中的一个条件组，条件通过各自的 nextOperator 连接，不支持继续嵌套。 */
public record MetricConditionGroupRequest(
    @NotEmpty(message = "条件组至少需要一个条件") List<@NotNull @Valid MetricConditionRequest> conditions) {
}
