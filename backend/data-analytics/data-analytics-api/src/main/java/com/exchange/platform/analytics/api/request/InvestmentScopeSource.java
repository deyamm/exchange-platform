package com.exchange.platform.analytics.api.request;

import java.util.List;
import javax.validation.constraints.*;

/** 单一候选来源；BOARD必须明确申万一级维度，其余不接受行业维度。 */
public record InvestmentScopeSource(
        @NotBlank @Pattern(regexp = "ALL|MARKET|MANUAL|INDEX|BOARD|WATCH_GROUP") String kind,
        @NotNull @Size(max = 1000) List<@NotBlank @Size(max = 64) String> values,
        String publisherCode,
        Integer level) {
}
