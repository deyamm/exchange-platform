package com.exchange.platform.research.api.request;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

/** 显式修订只重估被引用快照的原账务输入，原因不可省略。 */
public record AccountSnapshotCorrectionRequest(@NotBlank @Size(max = 64) String eventId,
        @NotBlank @Size(max = 500) String reason) {
    /** 不接受金额/持仓覆盖或调用方自证历史权限。 */
    @com.fasterxml.jackson.annotation.JsonAnySetter
    public void rejectUnknown(String field, Object value) {
        throw new IllegalArgumentException("不支持的快照更正字段");
    }
}
