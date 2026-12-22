package com.exchange.platform.data.client.dto;

/** H可信核算计划/结果，十进制以文本交换；不接受前端物理绑定。 */
public record AccountMarketResult(int schemaVersion, String calculationVersion, String assetCode, java.time.LocalDate effectiveDate, java.time.LocalDate sourceDate, String close, String referencePrice, boolean suspended, java.util.List<java.util.Map<String,Object>> events, java.util.Map<String,Object> evidence) {
}
