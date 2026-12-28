package com.exchange.platform.research.api.request;

/** 只允许引用H原收益，不接收页面资产或计算条件。 */
public record AccountAnalysisRequest(String returnId, String eventId) {
    /** 不接受页面提交的资产/计算输入。 */
    @com.fasterxml.jackson.annotation.JsonAnySetter
    public void rejectUnknown(String field, Object value) {
        throw new IllegalArgumentException("未知账户分析字段");
    }
}
