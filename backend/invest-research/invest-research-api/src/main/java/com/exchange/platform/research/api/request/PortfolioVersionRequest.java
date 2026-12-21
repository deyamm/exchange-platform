package com.exchange.platform.research.api.request;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;

/** 生命周期动作必须确认用户读取的主档版本。 */
public record PortfolioVersionRequest(@NotNull @Positive Long version) {
}
