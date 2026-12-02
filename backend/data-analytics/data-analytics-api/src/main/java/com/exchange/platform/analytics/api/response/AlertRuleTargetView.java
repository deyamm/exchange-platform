package com.exchange.platform.analytics.api.response;

import java.time.LocalDateTime;
import com.exchange.platform.common.core.enums.MarketAssetType;

public record AlertRuleTargetView(Long id, MarketAssetType targetType, String targetCode,
    String targetName, LocalDateTime createdAt, long targetCount) {}
