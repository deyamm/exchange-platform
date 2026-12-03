package com.exchange.platform.analytics.api.response;

import java.util.Map;

import lombok.Data;

@Data
public class RankingResultRowView {
    private long rank;
    private String targetCode;
    private String targetName;
    /** 按表达式实例 ID 保存排序键值，同一基础指标可以出现多次。 */
    private Map<String, Object> expressionValues;
    /** 本次执行的条件结论、窗口摘要及可选完整输入证据。 */
    private Map<String, Object> analysis;
}
