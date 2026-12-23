package com.exchange.platform.research.api.response;

import java.util.List;

/** 原日终事实与当前有效性分开；详情全部来自持久化，不重新请求行情。 */
public record AccountSnapshotView(String id, String tradeDate, int revision, String previousId,
        String reason, long accountVersion, String cash, String frozen, String marketValue,
        String totalAssets, String formedAt, String status, String invalidatedBy,
        String basisJson, List<Position> positions) {
    /** 逐证券精确金额与原来源日期/证据；零持仓不伪造价格。 */
    public record Position(String assetCode, String assetName, String quantity, String frozenQuantity,
            String averageCost, String price, String marketValue, String sourceDate,
            String valuationStatus, String evidenceJson) {
    }
}
