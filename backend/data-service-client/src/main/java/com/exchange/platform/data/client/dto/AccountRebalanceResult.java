package com.exchange.platform.data.client.dto;

import java.util.List;

/** H数量计算原结果；仅表达方案，不表示已成交。 */
public record AccountRebalanceResult(
        int schemaVersion,
        String calculationVersion,
        String totalAssets,
        String cashAfter,
        List<Line> lines) {
    /** 目标数量、实际可提交数量和不足原因，按先卖后买排列。 */
    public record Line(
            String assetCode,
            String side,
            String quantity,
            String targetQuantity,
            String targetWeight,
            String reason) {}
}
