package com.exchange.platform.research.api.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import com.exchange.platform.common.core.enums.MarketAssetType;

/** 冻结配置只读模型；有效区间按交易日期半开，当前权重由G4快照提供。 */
public record PortfolioConfigurationView(String id, long sourceVersion, MarketAssetType assetType,
        Instant submittedAt, LocalDate effectiveDate, Instant effectiveAt, String status,
        Instant endedAt, String replacedBy, LocalDate validFrom, LocalDate validUntilExclusive,
        List<PortfolioDraftView.Member> members, String cashWeightPercent, boolean canCancel) {
}
