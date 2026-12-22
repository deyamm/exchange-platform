package com.exchange.platform.research.api.request;

import javax.validation.constraints.*;

/** H日常账户请求；无客户端可自证的owner/type/task权限字段。 */
public record AccountCreateRequest(@NotBlank @Size(max=64) String eventId, @NotBlank @Size(max=64) String code,
        @NotBlank @Size(max=100) String name, @Size(max=1000) String description,
        @NotNull @com.fasterxml.jackson.databind.annotation.JsonDeserialize(
            using = com.exchange.platform.research.api.support.AccountDecimalTextDeserializer.class) String initialCash, @Size(max=64) String benchmarkCode) {
    /** 未授权的账户类型/归属/可信余额字段不能被静默忽略为成功。 */
    @com.fasterxml.jackson.annotation.JsonAnySetter
    public void rejectUnknown(String field, Object value) {
        throw new IllegalArgumentException("不支持的账户请求字段");
    }
}
