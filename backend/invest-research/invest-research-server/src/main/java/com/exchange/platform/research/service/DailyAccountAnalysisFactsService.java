package com.exchange.platform.research.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;

/** H所属只读账务事实投影；P不访问H账表，也不触发H收益形成。 */
public interface DailyAccountAnalysisFactsService {
    /** 按日期读取日常事实，不要求先保存收益报告。 */
    JsonNode read(String accountId, LocalDate start, LocalDate end);
}
