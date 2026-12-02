package com.exchange.platform.analytics.api.request;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import com.exchange.platform.common.core.enums.MarketAssetType;

public record AlertRuleTargetSaveRequest(@NotNull MarketAssetType targetType,
    @NotBlank @Size(max = 64) String targetCode) {}
