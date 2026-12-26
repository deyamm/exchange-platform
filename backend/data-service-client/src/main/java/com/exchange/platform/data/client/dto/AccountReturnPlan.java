package com.exchange.platform.data.client.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** H-07原资金版本及每日最新快照的可信有界输入，不由浏览器提供。 */
public record AccountReturnPlan(int schemaVersion, LocalDate startDate, LocalDate endDate,
        List<LocalDate> dates, List<Map<String, Object>> snapshots, List<Map<String, Object>> events,
        Benchmark benchmark, Map<String, Object> origin) {
    /** 原日常调用保留日终到日终语义。 */
    public AccountReturnPlan(int schemaVersion, LocalDate startDate, LocalDate endDate,
            List<LocalDate> dates, List<Map<String, Object>> snapshots, List<Map<String, Object>> events,
            Benchmark benchmark) {
        this(schemaVersion, startDate, endDate, dates, snapshots, events, benchmark, null);
    }
    /** 基准读取计划来自M的固定Dataset；未配置时不触发读取。 */
    public record Benchmark(String status, String code, String name, String diagnostic, List<DatasetRowsQuery> reads) {
    }
}
