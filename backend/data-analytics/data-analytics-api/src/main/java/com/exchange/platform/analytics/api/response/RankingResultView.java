package com.exchange.platform.analytics.api.response;

import java.util.List;

import lombok.Data;

@Data
public class RankingResultView {
    private AnalysisExecutionContextView execution;
    private String queryId;
    private Integer pageNo;
    private Integer pageSize;
    /** Top N 截取后的实际结果数。 */
    private long total;
    private List<RankingResultRowView> rows;
}
