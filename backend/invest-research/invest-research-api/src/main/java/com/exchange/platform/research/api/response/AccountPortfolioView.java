package com.exchange.platform.research.api.response;

import com.exchange.platform.common.core.page.PageResult;
import java.time.Instant;

/** H所属只读投影；当前账务、日终资产和已保存净值保留各自时点与原身份。 */
public record AccountPortfolioView(AccountView account, String strategyId, String strategyVersion,
        String strategyVersionId, int memberCount, AccountSnapshotView latestSnapshot,
        String netValue, String returnRate, String returnId, String valuationUnavailableReason,
        Instant createdAt, Instant updatedAt) {

    /** 当前数量/成本来自账本；市值/权重仅在同修订有效日终有依据时提供。 */
    public record Position(String assetCode, String assetName, String quantity, String frozenQuantity,
            String averageCost, String remainingCost, String realizedPnl, String fees,
            String marketValue, String weight) {
    }

    /** 持仓分页独立于日终历史分页；不在GET补取价格或同步权益/委托。 */
    public record Detail(AccountPortfolioView source, PageResult<Position> positions,
            String currentTotalAssets, String currentCashWeight, String valuationDate,
            String diagnostic) {
    }
}
