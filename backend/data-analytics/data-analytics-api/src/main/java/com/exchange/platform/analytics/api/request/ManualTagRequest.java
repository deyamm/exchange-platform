package com.exchange.platform.analytics.api.request;

import java.time.LocalDateTime;
import java.util.List;
import javax.validation.Valid;
import javax.validation.constraints.*;
import com.exchange.platform.common.core.enums.MarketAssetType;

/**
 * 共享手工标签批量请求，最多 200 个标的；操作人由服务端认证主体填充。
 */
public record ManualTagRequest(
        @NotEmpty @Size(max = 200) List<@Valid Target> targets,
        @Size(max = 2000) String featureDescription,
        @Size(max = 10000) String judgementBasis,
        LocalDateTime reviewAt) {

    /**
     * 使用类型和编码共同标识标的，避免股票与指数同编码串用。
     */
    public record Target(
            @NotNull MarketAssetType targetType,
            @NotBlank @Size(max = 64) String targetCode) {
    }
}
