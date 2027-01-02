package com.exchange.platform.research.api.response;

/** 日终维护状态，时间使用上海时区，不暴露内部账务JSON。 */
public record AccountDailyValuationView(String tradeDate, String cutoffAt, String status,
        Integer attempts, String diagnostic, String completedAt) {
}
