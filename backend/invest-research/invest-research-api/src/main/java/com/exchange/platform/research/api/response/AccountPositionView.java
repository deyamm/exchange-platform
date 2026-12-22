package com.exchange.platform.research.api.response;

/** H当前实际持仓及估值日期；缺价通过valuationStatus明确表示。 */
public record AccountPositionView(String assetCode, String assetName, String quantity, String availableQuantity,
        String averageCost, String remainingCost, String realizedPnl, String fees, String marketPrice,
        String marketValue, String unrealizedPnl, String valuationDate, String valuationStatus) {
}
