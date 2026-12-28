package com.exchange.platform.research.service;

import com.fasterxml.jackson.databind.JsonNode;

/** H所属只读原事实投影；P不访问H账表，也不触发H收益形成。 */
public interface DailyAccountAnalysisFactsService {
    /** 按原收益ID固定原输入、原输出和实际投资资金事件的证券归属。 */
    JsonNode read(String accountId, String returnId);
}
