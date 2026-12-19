package com.exchange.platform.research.api.request;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.PositiveOrZero;
import javax.validation.constraints.Size;

/**
 * 主档全量保存请求；更新必须携带读取时的 revision，null 基准表示清空。
 */
public record PortfolioSaveRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{0,63}") String portfolioCode,
        @NotBlank @Size(max = 128) String portfolioName,
        @Size(max = 1000) String description,
        @NotBlank @Pattern(regexp = "RESEARCH|STRATEGY_MODEL|SIMULATED_INVESTMENT") String category,
        @Size(max = 1000) String investmentObjective,
        @Size(max = 64) String benchmarkCode,
        @PositiveOrZero Long revision) {
}
