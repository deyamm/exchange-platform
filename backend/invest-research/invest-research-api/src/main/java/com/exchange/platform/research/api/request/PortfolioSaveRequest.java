package com.exchange.platform.research.api.request;

import java.util.List;
import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Positive;
import javax.validation.constraints.Size;
import com.exchange.platform.common.core.enums.MarketAssetType;

/** 全量基础信息；新增时无版本，编辑时必须带已读取的版本。 */
public record PortfolioSaveRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String code,
        @NotBlank @Size(max = 100) String name,
        @Size(max = 1000) String description,
        @Size(max = 5) List<MarketAssetType> assetTypes,
        @Valid Benchmark benchmark,
        @Positive Long version,
        String portfolioType,
        String source,
        @Size(max = 40) String strategyId,
        @Size(max = 20) String strategyVersion) {

    /** Existing CUSTOM service callers retain the original constructor. */
    public PortfolioSaveRequest(String code, String name, String description, List<MarketAssetType> assetTypes,
            Benchmark benchmark, Long version, String portfolioType, String source) {
        this(code, name, description, assetTypes, benchmark, version, portfolioType, source, null, null);
    }

    /** Reject unrecognized overrides rather than silently accepting parameters or caller-created state. */
    @com.fasterxml.jackson.annotation.JsonAnySetter
    public void rejectUnknown(String field, com.fasterxml.jackson.databind.JsonNode value) {
        throw new IllegalArgumentException("未知组合字段：" + field);
    }

    /** 基准只接收完整指数身份，名称由已发布主数据解析。 */
    public record Benchmark(@javax.validation.constraints.NotNull MarketAssetType targetType,
            @NotBlank @Size(max = 64) String targetCode) {
    }
}
