package com.exchange.platform.research.api.request;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

/** H指定股票和方向的日级全量委托；不暴露账户余额或行情绑定。 */
public record AccountOrderRequest(@NotBlank @Size(max = 64) String eventId,
        @NotBlank @Size(max = 64) String assetCode, @NotBlank String side,
        @NotNull @Size(max = 40) @com.fasterxml.jackson.databind.annotation.JsonDeserialize(
            using = com.exchange.platform.research.api.support.AccountDecimalTextDeserializer.class) String quantity,
        @NotNull Long version, @Size(max = 64) String previewFingerprint) {
    public AccountOrderRequest(String eventId, String assetCode, String side, String quantity, Long version) {
        this(eventId, assetCode, side, quantity, version, null);
    }
    @com.fasterxml.jackson.annotation.JsonAnySetter
    public void rejectUnknown(String field, Object value) {
        throw new IllegalArgumentException("不支持的委托字段");
    }
}
