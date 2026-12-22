package com.exchange.platform.research.api.request;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;

/** 编辑副本等权预览，不产生数据库写入。 */
public record PortfolioEqualWeightRequest(@NotNull @Positive Long version,
        @Min(1) @Max(500) int memberCount) {
}
