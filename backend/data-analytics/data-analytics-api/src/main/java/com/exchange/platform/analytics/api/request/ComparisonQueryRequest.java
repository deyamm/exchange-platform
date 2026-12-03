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
        // SUMMARY 保存摘要证据，FULL 额外保存完整输入和逐期观察点。
        String detailLevel,
        // 可选的固定结束周期，与数据可见性的 asOfTime 分开约束。
        String endPeriod) {
}
