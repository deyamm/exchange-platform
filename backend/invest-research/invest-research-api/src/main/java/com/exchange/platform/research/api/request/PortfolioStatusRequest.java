package com.exchange.platform.research.api.request;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.PositiveOrZero;

/**
 * 主档启停请求，与属性编辑共用 revision，防止状态覆盖并发修改。
 */
public record PortfolioStatusRequest(
        @NotBlank @Pattern(regexp = "ENABLED|DISABLED") String status,
        @NotNull @PositiveOrZero Long revision) {
}
