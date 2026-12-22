package com.exchange.platform.research.api.response;

import com.exchange.platform.common.core.page.PageResult;

/** 最近成功快照与完整原修订分页分列；失败不取代上次成功结果。 */
public record PortfolioValuationStateView(PortfolioSnapshotView latest,
        PageResult<PortfolioSnapshotView> history, Attempt lastAttempt) {
    /** 执行失败/未完成与最近成功估值分别展示。 */
    public record Attempt(java.time.LocalDate throughDate, java.time.Instant finishedAt,
            int calculatedDays, boolean complete, String diagnostic) { }
}
