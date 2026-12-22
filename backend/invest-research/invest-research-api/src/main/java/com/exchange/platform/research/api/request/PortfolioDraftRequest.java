package com.exchange.platform.research.api.request;

import java.math.BigDecimal;
import java.util.List;
import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;
import javax.validation.constraints.Size;
import com.exchange.platform.common.core.enums.MarketAssetType;

/** 草稿成分整体替换请求；比例统一使用百分数，避免前后端各自猜测单位。 */
public record PortfolioDraftRequest(
        @NotNull @Positive Long version,
        @NotNull @Size(max = 500) List<@Valid Member> members) {

    /** 资产名称由服务端已发布主数据解析，身份必须带类型和完整编码。 */
    public record Member(
            @NotNull MarketAssetType assetType,
            @NotBlank @Size(max = 64) String assetCode,
            @NotNull BigDecimal weightPercent) {
    }
}
