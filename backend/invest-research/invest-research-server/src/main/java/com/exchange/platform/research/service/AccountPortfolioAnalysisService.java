package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.fasterxml.jackson.databind.JsonNode;

/** P账户来源分析，H原收益必须已存在；保存P原件不回写H。 */
public interface AccountPortfolioAnalysisService {
    /** 显式消费指定H原收益并保存P分析原件。 */
    JsonNode create(String portfolioId, String returnId, String eventId);

    /** 校验归属并读取完整原件，不调用计算服务。 */
    JsonNode get(String portfolioId, String reportId);

    /** 稳定分页读取账户原件摘要。 */
    PageResult<JsonNode> page(String portfolioId, int pageNo, int pageSize);
}
