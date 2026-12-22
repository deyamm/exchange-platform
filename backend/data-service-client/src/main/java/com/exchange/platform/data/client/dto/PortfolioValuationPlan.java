package com.exchange.platform.data.client.dto;

import java.time.LocalDate;
import java.util.List;

/** P-04一日受信计划；比例/净值用十进制字符串，读取绑定不向页面开放。 */
public record PortfolioValuationPlan(int schemaVersion, LocalDate tradeDate, LocalDate previousDate,
        String configurationId, String assetType, List<Member> members,
        PortfolioValuationResult previous, List<DatasetRowsQuery> reads) {

    /** 冻结的完整配置成员，包含零权重观察身份。 */
    public record Member(String assetCode, String assetName, String weight) { }
}
