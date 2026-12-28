package com.exchange.platform.data.client.dto;

import java.time.LocalDate;
import java.util.List;

/** P-05受信原事实计划；权重为十进制字符串，不包含H/S/B状态。 */
public record PortfolioStructurePlan(int schemaVersion, String portfolioId, String source,
        LocalDate asOfDate, LocalDate fromDate, LocalDate toDate, String weightBasis, int topN,
        String configurationId, LocalDate effectiveDate, String assetType,
        List<PortfolioValuationPlan.Member> members, Snapshot snapshot, List<Snapshot> observations,
        List<LocalDate> expectedDates, String calendarDiagnostic, List<Classification> classifications) {

    /** 原快照引用与结果同行读取；不使用页面提供的序列。 */
    public record Snapshot(String snapshotId, int revision, PortfolioValuationResult result) { }

    /** 分类必须说明对应日期和证据；null表示缺乏当时依据。 */
    public record Classification(String assetCode, LocalDate basisDate, String evidence,
            String market, String industry, List<String> boards) { }
}
