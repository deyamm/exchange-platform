package com.exchange.platform.research.service;

import java.time.LocalDate;
import com.exchange.platform.common.core.page.PageResult;
import com.fasterxml.jackson.databind.JsonNode;

/** 保存和回看P分析记录；外部请求不能提供计算结果。 */
public interface PortfolioPerformanceReportService {
    /** 请求身份用于网络重试，不重取已保存的基准/当前行情。 */
    JsonNode create(String id, LocalDate from, LocalDate to, String endSnapshotId, String eventId, JsonNode expectedResult);
    /** 按已保存结果ID读取，无任何远程调用或状态重算。 */
    JsonNode get(String id, String reportId);
    /** 历史只列有界摘要，不加载全部结果JSON。 */
    PageResult<JsonNode> page(String id, int pageNo, int pageSize);
}
