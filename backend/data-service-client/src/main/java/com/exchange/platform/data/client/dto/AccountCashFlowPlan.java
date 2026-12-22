package com.exchange.platform.data.client.dto;

/** H事件前可信纯现金状态；时点带偏移，Decimal文本不经过浮点。 */
public record AccountCashFlowPlan(int schemaVersion, String valuationKind, String businessTime,
        String cashBefore, String securitiesValue, String sharesBefore, int segment, String direction, String amount) {
    /** G1调用兼容构造器：原现金账户证券估值为零。 */
    public AccountCashFlowPlan(int schemaVersion, String valuationKind, String businessTime,
            String cashBefore, String sharesBefore, int segment, String direction, String amount) {
        this(schemaVersion, valuationKind, businessTime, cashBefore, "0.00", sharesBefore, segment, direction, amount);
    }
}
