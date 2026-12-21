package com.exchange.platform.research.api.response;

import com.exchange.platform.common.core.enums.MarketAssetType;

/** 当前组合创建功能的资产适用能力，不代表策略或账户能力。 */
public record PortfolioAssetCapabilityView(MarketAssetType assetType, String displayName,
        String calculationProperty, boolean portfolioSupported, String reason) {
}
