package com.exchange.platform.research.service;

import java.time.LocalDate;
import com.fasterxml.jackson.databind.JsonNode;

/** P-05独立组合只读分析；账户来源留D8/G3。 */
public interface PortfolioStructureService {
    /** 日期、分母与集中度数量显式指定；缺少必要原配置拒绝查询。 */
    JsonNode analyze(String id, LocalDate asOfDate, LocalDate fromDate,
        LocalDate toDate, String weightBasis, int topN);
}
