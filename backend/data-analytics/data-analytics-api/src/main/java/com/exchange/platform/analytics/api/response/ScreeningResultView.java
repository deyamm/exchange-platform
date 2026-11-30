package com.exchange.platform.analytics.api.response;

import java.util.List;

import lombok.Data;

/** 一次筛选结果的一页；total 是完整命中数，queryId 用于继续读取本次执行的缓存。 */
@Data
public class ScreeningResultView {
    private AnalysisExecutionContextView execution;
    private String queryId;
    private Integer pageNo;
    private Integer pageSize;
    private long total;
    private List<ScreeningResultRowView> rows;
}
