package com.exchange.platform.research.api.request;

import java.math.BigDecimal;
import java.util.List;
import javax.validation.Valid;
import javax.validation.constraints.*;
import com.exchange.platform.analytics.api.request.InvestmentScopeRequest;

/** 当前可编辑资产配置，比例为总资产的0～1值；revision不是不可变配置版本。 */
public record AssetAllocationRequest(
        @NotNull @Min(0) Long revision,
        @NotNull @Size(min = 1, max = 2) List<@NotNull @Pattern(regexp = "STOCK|CASH") String> assetTypes,
        @NotNull @Valid InvestmentScopeRequest scope,
        @NotNull @Valid Band stock,
        @NotNull @Valid Band cash,
        @NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 8) BigDecimal maxSingleWeight,
        @NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 8) BigDecimal maxIndustryWeight,
        @NotNull @Min(0) @Max(100000) Integer minHoldings,
        @NotNull @Min(0) @Max(100000) Integer maxHoldings,
        @NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 8) BigDecimal minCashWeight) {

    /** 新接口拒绝未支持字段，避免把后续指标准入等配置静默丢弃。 */
    @com.fasterxml.jackson.annotation.JsonAnySetter
    public void rejectUnknown(String name, Object value) {
        throw new IllegalArgumentException("不支持的配置字段：" + name);
    }

    /** 资产类别的目标和允许区间，不在保存时调整或归一化。 */
    public record Band(
            @NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 8) BigDecimal target,
            @NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 8) BigDecimal min,
            @NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 8) BigDecimal max) {
    }
}
