package com.exchange.platform.research.api.request;

import java.time.LocalDate;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

/** 用户仅指定日快照日期和幂等身份；不能提交账务或价格。 */
public record AccountSnapshotRequest(@NotBlank @Size(max = 64) String eventId,
        @NotNull LocalDate tradeDate) {
    /** 禁止客户端伪造归属、版本输入和价格。 */
    @com.fasterxml.jackson.annotation.JsonAnySetter
    public void rejectUnknown(String field, Object value) {
        throw new IllegalArgumentException("不支持的快照请求字段");
    }
}
