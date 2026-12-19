package com.exchange.platform.research.api.response;

import java.time.LocalDateTime;

/**
 * 组合主档读模型；未产生的关联及配置版本使用 null，不用 revision 代替。
 */
public record PortfolioView(
        Long id,
        String portfolioCode,
        String portfolioName,
        String description,
        String category,
        String investmentObjective,
        BenchmarkView benchmark,
        String status,
        Long revision,
        Long strategyId,
        Long accountId,
        Long currentConfigVersion,
        String capabilityDescription,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    /**
     * 比较基准的完整指数身份及保存时的服务端名称快照。
     */
    public record BenchmarkView(String targetType, String targetCode, String targetName) {
    }
}
