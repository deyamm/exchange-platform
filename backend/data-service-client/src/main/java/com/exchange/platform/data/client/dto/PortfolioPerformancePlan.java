package com.exchange.platform.data.client.dto;

import java.time.LocalDate;
import java.util.List;

/** P原日终链，明确前序及分类来源；不构造H账户输入。 */
public record PortfolioPerformancePlan(int schemaVersion, String portfolioId, String source,
        LocalDate fromDate, LocalDate toDate, String endSnapshotId,
        List<Snapshot> observations, Snapshot baseline, List<LocalDate> expectedDates,
        String calendarDiagnostic, AccountReturnPlan.Benchmark benchmark,
        String riskFreeConfigId, String riskFreeDaily) {

    /** current只表达原记录有效性，不改变历史数值。 */
    public record Snapshot(String snapshotId, int revision, String previousSnapshotId,
            boolean current, String assetType, PortfolioValuationResult result) { }
}
