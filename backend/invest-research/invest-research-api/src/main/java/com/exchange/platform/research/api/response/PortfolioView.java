package com.exchange.platform.research.api.response;

import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;
import com.exchange.platform.common.core.enums.MarketAssetType;

/** 主档读模型；未知净值保留null，不把尚无的计算事实显示为零。 */
public record PortfolioView(String id, String code, String name, String description,
        String portfolioType, String source, List<MarketAssetType> assetTypes,
        String calculationProperty, Benchmark benchmark, String status, long version, String fixedAssetType,
        int memberCount, LocalDate latestNavDate, BigDecimal netValue, BigDecimal returnRate,
        String valuationUnavailableReason, Operations capabilities, String strategyId, String strategyVersion, String strategyVersionId, Instant createdAt, Instant updatedAt, String accountId) {

    /** 基准名称为保存时从已发布主数据解析的身份快照。 */
    public record Benchmark(MarketAssetType targetType, String targetCode, String targetName) {
    }

    /** 展示能力与写操作使用同一生命周期规则，前端不能据此绕过后端守卫。 */
    public record Operations(boolean canEdit, boolean canCopy, boolean canArchive, boolean canDelete) {
    }
}
