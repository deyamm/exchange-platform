package com.exchange.platform.research.api.response;

/** 委托与成交的原事实查询视图。 */
public record AccountOrderView(String id, String eventId, String assetCode, String assetName,
        String side, String quantity, String status, String effectiveDate, String referencePrice,
        String fee, String reservedCash, String diagnostic, String submittedAt, String processedAt) {
}
