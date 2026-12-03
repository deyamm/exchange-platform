package com.exchange.platform.analytics.api.request;

import java.time.LocalDateTime;
import java.util.List;

import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;

import com.exchange.platform.common.core.enums.MarketAssetType;

public record ComparisonQueryRequest(
        @NotNull MarketAssetType targetType,
        @NotEmpty List<String> targetCodes,
        @NotEmpty List<ComparisonRowRequest> rows,
        LocalDateTime asOfTime,
        Integer schemaVersion,
        String detailLevel,
        String endPeriod) {
}
