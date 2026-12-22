package com.exchange.platform.research.api.response;

/** 原资金流水，包括冻结/释放；份额依据保存后原读不重算。 */
public record AccountLedgerView(String id, String eventId, String eventType, String relatedId,
        String reason, String cashDelta, String frozenDelta, String cashBefore, String cashAfter,
        String sharesBefore, String sharesAfter, int segment, String businessTime, String calculationJson) {
}
