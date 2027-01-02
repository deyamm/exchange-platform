package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;

/** P按日期查询账户分析，保存报告不回写H账务。 */
public interface AccountPortfolioAnalysisService {
    /** 保存日期区间分析，可核对页面已查询的结果。 */
    JsonNode create(String portfolioId, LocalDate from, LocalDate to, String eventId, JsonNode expectedResult);

    /** 日期查询不新增报告。 */
    JsonNode query(String portfolioId, LocalDate from, LocalDate to);

    /** 校验归属并读取完整记录，不调用计算服务。 */
    JsonNode get(String portfolioId, String reportId);

    /** 稳定分页读取账户记录摘要。 */
    PageResult<JsonNode> page(String portfolioId, int pageNo, int pageSize);
}
