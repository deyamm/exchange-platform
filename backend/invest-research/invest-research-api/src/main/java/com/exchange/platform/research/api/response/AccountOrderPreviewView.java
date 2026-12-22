package com.exchange.platform.research.api.response;

/** 委托参考价及占用预览，不构成成交事实。 */
public record AccountOrderPreviewView(String assetCode, String assetName, String side, String quantity,
        String effectiveDate, String referencePrice, String fee, String requiredCash,
        String availableCash, String availableQuantity, String fingerprint) {
}
