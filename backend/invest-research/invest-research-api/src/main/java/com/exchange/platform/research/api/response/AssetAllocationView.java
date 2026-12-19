package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import com.exchange.platform.research.api.request.AssetAllocationRequest;
import com.exchange.platform.analytics.api.response.InvestmentScopeView;

/** 当前配置和保存时实际范围证据；读取不重新解析，不生成目标或不可变版本。 */
public record AssetAllocationView(
        long portfolioId, long revision, AssetAllocationRequest configuration,
        InvestmentScopeView resolvedScope, LocalDateTime updatedAt) {
}
