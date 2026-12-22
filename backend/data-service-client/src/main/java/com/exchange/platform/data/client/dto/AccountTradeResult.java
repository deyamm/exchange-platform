package com.exchange.platform.data.client.dto;

/** H可信核算计划/结果，十进制以文本交换；不接受前端物理绑定。 */
public record AccountTradeResult(int schemaVersion, String calculationVersion, String grossAmount, String cashDelta, String positionAfter, String averageCostAfter, String realizedPnl) {
}
