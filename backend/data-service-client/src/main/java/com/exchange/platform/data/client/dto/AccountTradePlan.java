package com.exchange.platform.data.client.dto;

/** H可信核算计划/结果，十进制以文本交换；不接受前端物理绑定。 */
public record AccountTradePlan(int schemaVersion, String side, String quantity, String price, String fee, String cashBefore, String positionBefore, String availableBefore, String averageCostBefore) {
}
