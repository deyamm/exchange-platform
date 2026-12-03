package com.exchange.platform.analytics.api.request;

import java.time.LocalDateTime;
import java.util.List;

import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;

import com.exchange.platform.common.core.enums.MarketAssetType;

/**
 * 条件筛选的完整执行请求。
 *
 * <p>sortMetricCode/sortDirection 只描述结果表列头状态，不是筛选条件的一部分。
 * groupOperator 连接条件组，组内通过每项 nextOperator 按 AND 优先于 OR 求值。</p>
 */
public record ScreeningQueryRequest(
    @NotNull(message = "标的类型不能为空") MarketAssetType targetType,
    @NotNull(message = "标的范围不能为空") @Valid TargetScopeRequest targetScope,
    LocalDateTime asOfTime,
    @NotEmpty(message = "至少需要一个条件组") List<@NotNull @Valid MetricConditionGroupRequest> conditionGroups,
    @NotBlank(message = "条件组连接符不能为空") String groupOperator,
    String sortMetricCode,
    String sortDirection,
    Integer schemaVersion,
    String detailLevel,
    String endPeriod
) {}
