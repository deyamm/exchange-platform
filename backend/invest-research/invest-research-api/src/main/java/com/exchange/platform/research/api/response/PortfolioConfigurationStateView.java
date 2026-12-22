package com.exchange.platform.research.api.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** 主档版本与配置视图在主档行锁下读取，历史不调用最新行情或主数据重算。 */
public record PortfolioConfigurationStateView(long version, Instant asOf,
        String fixedAssetType, String initialNetValue, LocalDate firstEffectiveDate,
        Instant archivedAt, LocalDate valuationCutoffDate,
        PortfolioConfigurationView effective, List<PortfolioConfigurationView> pending,
        List<PortfolioConfigurationView> history, long historyTotal, int pageNo, int pageSize) {
}
