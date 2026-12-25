package com.exchange.platform.data.client.dto;

import java.util.Map;

/** Post-action actual quantities and reference prices; all ratios are absolute Decimal text. */
public record AccountRebalancePlan(
        int schemaVersion,
        String cash,
        String fee,
        Map<String, String> quantities,
        Map<String, String> weights,
        Map<String, String> prices) {}
