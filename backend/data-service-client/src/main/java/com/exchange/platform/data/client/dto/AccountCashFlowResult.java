package com.exchange.platform.data.client.dto;

/** Python份额计算原结果，由H校验后与流水在同一事务保存。 */
public record AccountCashFlowResult(int schemaVersion, String calculationVersion, String businessTime,
        String cashAfter, String sharesAfter, String navBefore, int segment, boolean segmentEnded) {
}
