package com.exchange.platform.analytics.api.request;

import java.util.List;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.Size;

/** Logical metric identities only; physical bindings are resolved by A and M. */
public record StrategyMetricResolveRequest(@NotEmpty @Size(max = 200) List<String> codes) { }
