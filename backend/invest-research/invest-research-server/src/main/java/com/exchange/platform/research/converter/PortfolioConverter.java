package com.exchange.platform.research.converter;

import com.exchange.platform.research.api.response.PortfolioView;
import com.exchange.platform.research.api.response.PortfolioView.BenchmarkView;
import com.exchange.platform.research.entity.Portfolio;

/**
 * 显式转换主档实体与对外视图，避免泄露持久化对象。
 */
public final class PortfolioConverter {

    /**
     * 静态转换工具不需要实例。
     */
    private PortfolioConverter() {
    }

    /**
     * 生成当前研究模式视图；尚未实现的关联及配置版本保持为空。
     */
    public static PortfolioView toView(Portfolio p) {
        // revision 仅用于主档并发控制，不能作为尚未产生的配置版本返回。
        return new PortfolioView(
                p.getId(),
                p.getPortfolioCode(),
                p.getPortfolioName(),
                p.getDescription(),
                p.getCategory(),
                p.getInvestmentObjective(),
                p.getBenchmarkCode() == null
                        ? null
                        : new BenchmarkView("INDEX", p.getBenchmarkCode(), p.getBenchmarkName()),
                p.getStatus(),
                p.getRevision(),
                null,
                null,
                null,
                "研究组合可独立维护；未关联策略和模拟账户，尚无资产配置版本及已确认目标。",
                p.getCreatedAt(),
                p.getUpdatedAt());
    }
}
