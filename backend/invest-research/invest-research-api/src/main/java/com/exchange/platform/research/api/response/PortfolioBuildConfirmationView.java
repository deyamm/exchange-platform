package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;

/** 不可变确认回执；重复确认同一预览返回同一组身份。 */
public record PortfolioBuildConfirmationView(
        long targetId, String previewId, long portfolioId, long assetConfigVersion,
        long buildConfigVersion, long generation, LocalDateTime confirmedAt) {
}
