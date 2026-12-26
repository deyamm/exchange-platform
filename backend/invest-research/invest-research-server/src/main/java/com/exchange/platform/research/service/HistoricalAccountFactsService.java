package com.exchange.platform.research.service;

import com.fasterxml.jackson.databind.JsonNode;

/** H所属原事实适配，不在B重复建设委托/资金或成本账本。 */
public interface HistoricalAccountFactsService {
    /** 终结后有界原读；拒绝错task/attempt、活动账户和超限输入。 */
    JsonNode read(AccountService.HistoricalContext context, String accountId);
}
