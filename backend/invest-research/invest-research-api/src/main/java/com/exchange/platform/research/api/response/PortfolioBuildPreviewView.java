package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;
import java.util.Map;
import com.exchange.platform.analytics.api.response.InvestmentScopeView;

/** 同次输入、行业和计算证据；预览不会更新任何当前目标引用。 */
public record PortfolioBuildPreviewView(
        String previewId, long portfolioId, long allocationRevision, long masterRevision,
        long baseTargetGeneration, LocalDateTime createdAt, LocalDateTime expiresAt,
        InvestmentScopeView resolvedScope, Map<String, Object> calculation) {
}
