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
     * 生成研究模式视图，配置版本仅取显式确认后的不可变引用。
     */
    public static PortfolioView toView(Portfolio p) {
        // revision 仅用于主档并发控制，与配置版本和目标世代分离。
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
                p.getCurrentConfigVersion(),
                "研究组合可独立维护；未关联策略和模拟账户，可手工预览并显式确认理论目标。",
                p.getCreatedAt(),
                p.getUpdatedAt());
    }
}
