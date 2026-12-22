package com.exchange.platform.research.api.response;

import com.exchange.platform.common.core.enums.MarketAssetType;

/** 当前已发布主数据中的可选成员身份。 */
public record PortfolioTargetView(MarketAssetType assetType, String assetCode, String assetName) {
}
