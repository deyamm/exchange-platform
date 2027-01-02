package com.exchange.platform.research.api.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;

/** 显式保存所选日终区间的收益；业务身份用于丢响应安全重试。 */
@JsonIgnoreProperties(ignoreUnknown = false)
public record AccountReturnRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}") String eventId,
        @NotNull LocalDate startDate, @NotNull LocalDate endDate,
        JsonNode expectedResult) {
    /** 服务端直接生成报告时无需页面结果核对。 */
    public AccountReturnRequest(String eventId, LocalDate startDate, LocalDate endDate) {
        this(eventId, startDate, endDate, null);
    }

    /** 全部账务、来源和归属字段只能由服务端生成。 */
    @JsonAnySetter
    public void rejectUnknown(String field, Object value) {
        throw new IllegalArgumentException("不支持的收益请求字段");
    }
}
