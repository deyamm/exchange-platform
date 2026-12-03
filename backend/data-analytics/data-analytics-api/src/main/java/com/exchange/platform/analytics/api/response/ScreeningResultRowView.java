package com.exchange.platform.analytics.api.response;

import java.util.Map;

import lombok.Data;

/** 结果表的一行；只含代码、名称和本次条件涉及的指标值，不返回数据时间列。 */
@Data
public class ScreeningResultRowView {
    private String targetCode;
    private String targetName;
    /** key 为表达式实例 ID；同一指标的不同窗口分别保留，null 表示无有效结果。 */
    private Map<String, Object> expressionValues;
    /** 本次执行的条件结论、窗口摘要及可选完整输入证据。 */
    private Map<String, Object> analysis;
}
