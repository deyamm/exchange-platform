package com.exchange.platform.data.client.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Python理论计算原输出；所有数值为比例或归一值的18位Decimal文本。 */
public record PortfolioValuationResult(int schemaVersion, String calculationVersion,
        LocalDate tradeDate, LocalDate previousDate, String configurationId,
        String previousNetValue, String netValue, String dailyReturn, String cashValue,
        String cashWeight, String equalNetValue, String equalReturn, boolean equalObservation,
        List<Position> members, Map<String, Object> evidence) {

    /** 理论成分状态；不是H账户数量、成本或成交。 */
    public record Position(String assetCode, String assetName, String configuredWeight,
            String beginValue, String endValue, String currentWeight, String dailyReturn,
            String previousClose, String referencePrice, String close, String theoreticalUnits) { }
}
