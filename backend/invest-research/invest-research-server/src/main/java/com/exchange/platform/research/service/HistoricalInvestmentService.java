package com.exchange.platform.research.service;

import com.exchange.platform.research.api.response.StrategyInstanceView;
import com.exchange.platform.research.service.AccountService.HistoricalContext;
import com.fasterxml.jackson.databind.JsonNode;

/** Trusted process-local history driver; no controller, task creation or B orchestration. */
public interface HistoricalInvestmentService {
    /** 仅本地预留固定关系，无行情或Runner调用；供B与尝试状态短事务协作。 */
    void reserve(HistoricalContext context, String accountId, String strategyId, String version, JsonNode arrangement);

    /** 固定task/attempt、发布版本和安排，幂等返回唯一准入实例。 */
    StrategyInstanceView bind(
            HistoricalContext context,
            String accountId,
            String strategyId,
            String version,
            JsonNode arrangement);

    /** 沿可信历史时钟先处理权益和到期方案，再保存H实际状态。 */
    void advance(HistoricalContext context, String accountId);

    /** 原绑定只读；失效后仍可查询，不创建或恢复实例。 */
    JsonNode binding(HistoricalContext context, String accountId);

    /** 复核原S决策与实际资产修订，保存原采用、拒绝或方案。 */
    JsonNode adopt(HistoricalContext context, String accountId, String decisionId);

    /** 按精确历史身份读取原采用及执行结果，不重算。 */
    JsonNode execution(HistoricalContext context, String accountId, String executionId);

    /** 读取本历史账户的原委托和实际成交事实。 */
    JsonNode originalOrder(HistoricalContext context, String accountId, String orderId);

    /** 先停止S租约，再关闭H绑定并取消未确认方案。 */
    void invalidate(HistoricalContext context, String accountId);
}
