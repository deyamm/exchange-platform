package com.exchange.platform.research.service;

import com.exchange.platform.research.api.response.PortfolioConfigurationStateView;
import com.exchange.platform.research.entity.Portfolio;

/** P所属完整配置的提交、撤销、原记录查询及归档事实。 */
public interface PortfolioConfigurationService {
    /** 读取一致的有界历史页及生效/待生效配置，不修改配置状态。 */
    PortfolioConfigurationStateView state(String id, int pageNo, int pageSize);

    /** 当前已保存草稿通过复核后固化完整配置，主档版本递增一次。 */
    PortfolioConfigurationStateView submit(String id, long version);

    /** 切换前撤销指定配置；不恢复已替换项，主档版本递增一次。 */
    PortfolioConfigurationStateView cancel(String id, String configurationId, long version);

    /** Trusted P adopter only: validated S output and resolved original members, under the P lock. */
    String acceptStrategy(Portfolio portfolio, com.fasterxml.jackson.databind.JsonNode configuration,
        java.util.Map<String, com.exchange.platform.research.api.response.PortfolioTargetView> targets,
        java.time.LocalDate effective, java.time.Instant submitted);

    /** 调用方已持锁；冻结归档截止、取消未生效项，不生成估值。 */
    void prepareArchive(Portfolio portfolio);
}
