package com.exchange.platform.data.client.dto;

/** H事件前可信纯现金状态；时点带偏移，Decimal文本不经过浮点。 */
public record AccountCashFlowPlan(int schemaVersion, String valuationKind, String businessTime,
        String cashBefore, String sharesBefore, int segment, String direction, String amount) {
}
