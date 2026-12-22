package com.exchange.platform.research.api.response;

import java.time.LocalDate;

/** 每日各自原子提交；部分日期已成功时明确停止位置和缺失诊断。 */
public record PortfolioValuationRunView(int calculatedDays, LocalDate latestDate,
        boolean complete, String diagnostic) { }
