package com.exchange.platform.research.api.response;

/** 同一账户锁内核对现金、冻结与预留事实。 */
public record AccountReconciliationView(String cash, String ledgerCash, String frozen,
        String ledgerFrozen, String reserved, boolean consistent) {
}
