package com.exchange.platform.data.client.dto;

/** H可信核算计划/结果，十进制以文本交换；不接受前端物理绑定。 */
public record AccountMarketPlan(int schemaVersion, String assetCode, java.time.LocalDate effectiveDate, String visibleAt, String purpose, java.util.List<DatasetRowsQuery> reads) {
}
