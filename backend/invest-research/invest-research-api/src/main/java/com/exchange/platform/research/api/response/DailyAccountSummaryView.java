package com.exchange.platform.research.api.response;

import java.util.List;

/** 聚合H原日终估值；未能证明同日有效估值的账户单列且不进入总额。 */
public record DailyAccountSummaryView(String tradeDate, String currency, String totalAssets,
        String cash, String securitiesValue, boolean complete, int selectedCount,
        List<Account> accounts, List<Position> positions, List<String> diagnostics) {
    public record Account(String accountId, String accountCode, String accountName,
            String status, String snapshotId, Integer revision, String accountVersion,
            String totalAssets, String cash, String marketValue, String diagnostic,
            String currency, String valuationDate, String currentVersion, String weight,
            String returnId, String returnStartDate, String returnEndDate, String netValue,
            String intervalReturn, String returnDiagnostic) {}
    public record Position(String assetCode, String assetName, int accountCount,
            String marketValue) {}
}
