package com.exchange.platform.analytics.api.request;

import javax.validation.constraints.*;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.common.core.enums.MarketAssetType;

/**
 * 标签定义保存请求；校验名称、适用类型和颜色，具体标的描述由手工来源接口维护。
 */
public record TagSaveRequest(
        @NotBlank @Size(max = 64) String tagCode,
        @NotBlank @Size(max = 128) String tagName,
        @NotNull MarketAssetType targetType,
        @Size(max = 64) String category,
        @NotBlank @Pattern(regexp = "#[0-9A-Fa-f]{6}") String color,
        @Size(max = 1000) String description,
        @NotNull CommonStatus status) {
}
