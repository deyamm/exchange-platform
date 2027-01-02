package com.exchange.platform.research.api.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;

/** 按日期保存账户分析；页面结果仅用于一致性核对。 */
public record AccountAnalysisRequest(LocalDate fromDate, LocalDate toDate, String eventId, JsonNode expectedResult) {
    /** 不接受页面提交的资产/计算输入。 */
    @JsonAnySetter
    public void rejectUnknown(String field, Object value) {
        throw new IllegalArgumentException("未知账户分析字段");
    }
}
