package com.exchange.platform.analytics.api.request;

import javax.validation.constraints.NotBlank;

public record RankingResultSaveRequest(
        @NotBlank(message = "查询结果标识不能为空") String queryId) {
}
