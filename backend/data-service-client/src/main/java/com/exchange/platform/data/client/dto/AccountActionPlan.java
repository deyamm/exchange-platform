package com.exchange.platform.data.client.dto;

/** H可信核算计划/结果，十进制以文本交换；不接受前端物理绑定。 */
public record AccountActionPlan(int schemaVersion, java.time.LocalDate exDate, String positionBefore, String averageCostBefore, String previousClose, String cashDividendPerShare, String stockDividendPerShare) {
}
